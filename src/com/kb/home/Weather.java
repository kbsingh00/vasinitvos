package com.kb.home;

import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Current weather for a fixed place (set in {@link Place}), from two keyless HTTPS calls: wttr.in for the sun and
 * moon times, Open-Meteo for the temperature and the kind of sky. Nothing about the device itself is sent. The last reading is kept in prefs so the home
 * screen has it at boot; a reading older than {@link #STALE_MS} counts as no reading.
 */
final class Weather {

    static final int CLEAR = 0, PARTLY = 1, CLOUDY = 2, RAIN = 3, STORM = 4, FOG = 5, SNOW = 6;

    static final long STALE_MS = 3 * 60 * 60 * 1000L;
    /**
     * The place's time zone. The clock and every sunrise, sunset and moon time are shown in it, whatever the
     * device is set to: a Fire TV Stick's own zone is overwritten from its Amazon account at boot.
     */
    static final String ZONE = Place.ZONE;
    private static final String URL = "https://wttr.in/" + Place.QUERY + "?format=j1";

    final int tempC;
    final int kind;
    /** Minutes after local midnight; sunriseNext is tomorrow's. */
    final int sunrise, sunset, sunriseNext;
    /** The place the service resolved, which the reading and the sun times are for. */
    final String area;
    final long at;
    /** Today's moonrise and moonset in minutes after local midnight, -1 when there is none today or it is unknown. */
    final int moonrise, moonset;
    /** The moon's place in its cycle (0 new, 0.5 full) as the service reports it, negative when unknown. */
    final float moonPhase;

    private Weather(int tempC, int kind, int sunrise, int sunset, int sunriseNext, String area, long at) {
        this(tempC, kind, sunrise, sunset, sunriseNext, area, at, -1, -1, -1f);
    }

    private Weather(int tempC, int kind, int sunrise, int sunset, int sunriseNext, String area, long at,
                    int moonrise, int moonset, float moonPhase) {
        this.moonrise = moonrise;
        this.moonset = moonset;
        this.moonPhase = moonPhase;
        this.tempC = tempC;
        this.kind = kind;
        this.sunrise = sunrise;
        this.sunset = sunset;
        this.sunriseNext = sunriseNext;
        this.area = area;
        this.at = at;
    }

    /** Minutes from the given minute of day until sunset, negative once it has passed. */
    int untilSunset(int minute) {
        return sunset - minute;
    }

    /** Minutes until the next sunrise: today's before it happens, tomorrow's after. */
    int untilSunrise(int minute) {
        return minute < sunrise ? sunrise - minute : 1440 - minute + sunriseNext;
    }

    /** The sunrise that {@link #untilSunrise} counts down to. */
    int nextSunrise(int minute) {
        return minute < sunrise ? sunrise : sunriseNext;
    }

    /** A stand-in reading for previewing a sky: 6:15 sunrise, 17:50 sunset. */
    static Weather preview(int kind) {
        return new Weather(23, Math.max(CLEAR, Math.min(SNOW, kind)), 6 * 60 + 15, 17 * 60 + 50, 6 * 60 + 16,
                "Preview", System.currentTimeMillis());
    }

    boolean fresh() {
        // A negative age means the clock moved: a device that boots before it has the real time (a Fire TV Stick
        // starts weeks in the past) must not take an old reading for a new one.
        long age = System.currentTimeMillis() - at;
        return age >= 0 && age < STALE_MS;
    }

    /** Blocking; call off the main thread. Null when the service is unreachable or the reply is unusable. */
    static Weather fetch() {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(URL).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            c.setRequestProperty("User-Agent", "curl/8"); // the service answers browsers with HTML
            if (c.getResponseCode() != 200) return null;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] buf = new byte[8192];
                for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            }
            JSONObject root = new JSONObject(out.toString("UTF-8"));
            JSONObject now = root.getJSONArray("current_condition").getJSONObject(0);
            org.json.JSONArray days = root.getJSONArray("weather");
            JSONObject astro = days.getJSONObject(0).getJSONArray("astronomy").getJSONObject(0);
            int sunrise = minutes(astro.getString("sunrise"), 6 * 60);
            int sunriseNext = days.length() > 1
                    ? minutes(days.getJSONObject(1).getJSONArray("astronomy").getJSONObject(0).getString("sunrise"), sunrise)
                    : sunrise;
            String area = Place.NAME; // the service names its nearest grid point, not the place asked for
            int sunset = minutes(astro.getString("sunset"), 18 * 60);
            int temp = Integer.parseInt(now.getString("temp_C"));
            int kind = kindOf(Integer.parseInt(now.getString("weatherCode")));
            int[] sky = sky(sunrise, sunset); // the better judge of what the sky looks like; this one's stays as the fallback
            if (sky != null) {
                temp = sky[0];
                kind = sky[1];
            }
            return new Weather(
                    temp,
                    kind,
                    sunrise,
                    sunset,
                    sunriseNext,
                    area,
                    System.currentTimeMillis(),
                    minutes(astro.optString("moonrise"), -1),
                    minutes(astro.optString("moonset"), -1),
                    phase(astro.optString("moon_illumination"), astro.optString("moon_phase")));
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static final String SKY_URL = "https://api.open-meteo.com/v1/forecast?latitude=" + Place.LATITUDE + "&longitude=" + Place.LONGITUDE
            + "&current=temperature_2m,weather_code,cloud_cover,cloud_cover_low,cloud_cover_mid"
            + "&hourly=sunshine_duration&forecast_days=1&timezone=auto";

    /**
     * Temperature and kind of sky from Open-Meteo, or null if it cannot be reached. wttr.in calls a sky "cloudy"
     * from total cloud cover, which counts thin high cloud the sun shines straight through; this goes by whether
     * the sun is actually out (seconds of sunshine in the hour), and by low and middle cloud when it cannot be.
     */
    private static int[] sky(int sunrise, int sunset) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(SKY_URL).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            if (c.getResponseCode() != 200) return null;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] buf = new byte[8192];
                for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            }
            JSONObject root = new JSONObject(out.toString("UTF-8"));
            JSONObject now = root.getJSONObject("current");
            int temp = (int) Math.round(now.getDouble("temperature_2m"));
            int code = now.getInt("weather_code");
            if (code >= 95) return new int[]{temp, STORM};
            if ((code >= 71 && code <= 77) || code == 85 || code == 86) return new int[]{temp, SNOW};
            if (code >= 51) return new int[]{temp, RAIN};
            if (code == 45 || code == 48) return new int[]{temp, FOG};

            String time = now.getString("time"); // "2026-11-14T15:45", local
            int hour = Integer.parseInt(time.substring(11, 13)), minute = hour * 60 + Integer.parseInt(time.substring(14, 16));
            org.json.JSONArray sunshine = root.getJSONObject("hourly").getJSONArray("sunshine_duration");
            // Each value is the sunshine in the hour ending then. Only a full hour of daylight can be judged by it.
            boolean fullDaylight = minute >= sunrise + 60 && minute <= sunset - 60 && hour + 1 < sunshine.length();
            int lowCloud = Math.max(now.optInt("cloud_cover_low", 0), now.optInt("cloud_cover_mid", 0) / 2);
            if (fullDaylight) {
                double sun = sunshine.getDouble(hour + 1);
                if (sun >= 3000) return new int[]{temp, lowCloud < 60 ? CLEAR : PARTLY};
                return new int[]{temp, sun >= 1200 ? PARTLY : CLOUDY};
            }
            int cloud = Math.max(lowCloud, now.optInt("cloud_cover", 0) / 2);
            return new int[]{temp, cloud < 30 ? CLEAR : cloud < 65 ? PARTLY : CLOUDY};
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    void save(SharedPreferences prefs) {
        prefs.edit().putInt("w_temp", tempC).putInt("w_kind", kind)
                .putInt("w_rise", sunrise).putInt("w_set", sunset).putInt("w_rise2", sunriseNext)
                .putString("w_area", area).putLong("w_at", at)
                .putInt("w_mrise", moonrise).putInt("w_mset", moonset).putFloat("w_mphase", moonPhase).apply();
    }

    static Weather load(SharedPreferences prefs) {
        long at = prefs.getLong("w_at", 0);
        if (at == 0) return null;
        return new Weather(prefs.getInt("w_temp", 0), prefs.getInt("w_kind", CLEAR),
                prefs.getInt("w_rise", 6 * 60), prefs.getInt("w_set", 18 * 60),
                prefs.getInt("w_rise2", prefs.getInt("w_rise", 6 * 60)), prefs.getString("w_area", ""), at,
                prefs.getInt("w_mrise", -1), prefs.getInt("w_mset", -1), prefs.getFloat("w_mphase", -1f));
    }

    /** World Weather Online condition codes, as wttr.in reports them. */
    private static int kindOf(int code) {
        switch (code) {
            case 113: return CLEAR;
            case 116: return PARTLY;
            case 119: case 122: return CLOUDY;
            case 143: case 248: case 260: return FOG;
            case 200: case 386: case 389: case 392: case 395: return STORM;
            case 179: case 227: case 230: case 323: case 326: case 329: case 332: case 335: case 338:
            case 368: case 371: return SNOW;
            default: return RAIN; // every remaining code is drizzle, rain, sleet or showers
        }
    }

    /** Lit share in percent plus "Waxing ..." or "Waning ..." to a place in the cycle; negative when unusable. */
    private static float phase(String illumination, String name) {
        try {
            float lit = Math.max(0f, Math.min(1f, Integer.parseInt(illumination.trim()) / 100f));
            float half = (float) (Math.acos(1 - 2 * lit) / (2 * Math.PI)); // 0 new .. 0.5 full
            String n = name.toLowerCase();
            return n.contains("waning") || n.contains("last") || n.contains("third") ? 1f - half : half;
        } catch (RuntimeException e) {
            return -1f;
        }
    }

    /** "06:17 AM" to minutes after midnight. */
    private static int minutes(String clock, int fallback) {
        try {
            String[] parts = clock.trim().split("[: ]");
            int h = Integer.parseInt(parts[0]) % 12, m = Integer.parseInt(parts[1]);
            if (parts[2].equalsIgnoreCase("PM")) h += 12;
            return h * 60 + m;
        } catch (RuntimeException e) {
            return fallback;
        }
    }
}
