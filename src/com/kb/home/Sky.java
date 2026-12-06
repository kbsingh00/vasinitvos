package com.kb.home;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;

import java.util.Random;

/**
 * The still part of the Ambient wallpaper: a sky over a calm sea, painted from the time of day and the weather.
 * Night, dawn, day and dusk are colour keyframes around sunrise and sunset, blended in between. The sun
 * crosses the sky and sinks into the sea at sunset; the moon takes over at night. Weather greys and darkens it.
 * Everything that moves (cloud, rain, snow, lightning, the fade from one picture to the next) is {@link SkyView}.
 */
final class Sky {

    /** Where the sea meets the sky, as a share of the height: above the app row, so a sunset is never behind it. */
    static final float HORIZON = 0.6f;

    // top, bottom, glow. Dawn and dusk lean rose and plum, never orange.
    private static final int[] NIGHT = {0xFF05070F, 0xFF131B36, 0xFF34407A};
    private static final int[] DAWN = {0xFF1B1E4B, 0xFFA8648C, 0xFFE7A3B8};
    private static final int[] DAY = {0xFF2F7FCB, 0xFF86C5F2, 0xFFEAF6FF}; // a bright sunny-day blue
    private static final int[] DUSK = {0xFF1A1440, 0xFF8A4884, 0xFFE08DB0};

    /** What the sea is darkened toward: a deep blue, so a sunny day's water is blue rather than grey. */
    private static final int SEA_DEEP = 0xFF06213F;

    private static final int SUN_HIGH = 0xFFFFE680, SUN_LOW = 0xFFFF8A80, MOON = 0xFFE4E8F2;

    /** Share of grey mixed in, and brightness kept, per Weather kind. */
    static final float[] GREY = {0f, 0.15f, 0.45f, 0.6f, 0.7f, 0.6f, 0.5f};
    private static final float[] LIGHT = {1f, 1f, 0.92f, 0.78f, 0.6f, 1.05f, 1.1f};

    static Bitmap render(int w, int h, int minuteOfDay, Weather weather) {
        return render(w, h, minuteOfDay, weather, phaseFor(weather), true);
    }

    /** The same picture without the moon's face, for {@link SkyView}, which draws the face itself at full sharpness. */
    static Bitmap backdrop(int w, int h, int minuteOfDay, Weather weather) {
        return render(w, h, minuteOfDay, weather, phaseFor(weather), false);
    }

    /** The phase to draw: a preview's, else the weather service's for today, else worked out from the date. */
    static float phaseFor(Weather weather) {
        if (previewPhase >= 0f) return previewPhase;
        return weather != null && weather.moonPhase >= 0f ? weather.moonPhase : moonPhase(System.currentTimeMillis());
    }

    /** Where the moon's face goes on a w by h screen: x, y, radius, opacity (0 when it is down or hidden), phase. */
    static float[] moonPlace(int w, int h, int minuteOfDay, Weather weather) {
        int kind = weather != null ? weather.kind : Weather.CLEAR;
        int rise = weather != null ? weather.sunrise : 6 * 60, set = weather != null ? weather.sunset : 18 * 60;
        float phase = phaseFor(weather), horizon = h * HORIZON;
        float t = moonProgress(minuteOfDay, weather, rise, phase);
        boolean up = t > -0.05f && t < 1.05f;
        float alt = (float) Math.sin(Math.PI * t);
        float shows = clamp01(1f - GREY[kind] * 1.6f) * (1f - 0.62f * daylight(minuteOfDay, rise, set));
        return new float[]{w * (0.46f + 0.42f * t), horizon - alt * (horizon - h * 0.17f), h * 0.05f, up ? shows : 0f, phase};
    }

    /** A phase to show instead of tonight's, for previews; negative for none. */
    static volatile float previewPhase = -1f;

    /** Synodic month, and a known new moon (6 January 2000, 18:14 UTC), both in milliseconds. */
    private static final double MOON_MONTH = 29.530588853 * 86400000.0, NEW_MOON = 947182440000.0;

    /** Where the moon is in its cycle: 0 new, 0.25 first quarter, 0.5 full, 0.75 last quarter. */
    static float moonPhase(long timeMillis) {
        double cycles = (timeMillis - NEW_MOON) / MOON_MONTH;
        return (float) (cycles - Math.floor(cycles));
    }

    private static Bitmap render(int w, int h, int minuteOfDay, Weather weather, float phase, boolean face) {
        int kind = weather != null ? weather.kind : Weather.CLEAR;
        int rise = weather != null ? weather.sunrise : 6 * 60;
        int set = weather != null ? weather.sunset : 18 * 60;

        float day = daylight(minuteOfDay, rise, set);           // 0 night .. 1 full day
        float edge = twilight(minuteOfDay, rise, set);           // 0 none .. 1 at sunrise or sunset
        int[] twi = minuteOfDay < (rise + set) / 2 ? DAWN : DUSK;
        int[] sky = new int[3];
        for (int i = 0; i < 3; i++) {
            int base = mix(NIGHT[i], DAY[i], day);
            sky[i] = weathered(mix(base, twi[i], edge), kind);
        }
        float horizon = h * HORIZON;

        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);

        paint.setShader(new LinearGradient(0, 0, 0, horizon, sky[0], sky[1], Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, paint);
        paint.setShader(null);

        if (starlight(minuteOfDay, weather) > 0f) stars(canvas, paint, w, horizon, new Random(11), starlight(minuteOfDay, weather));

        float shows = clamp01(1f - GREY[kind] * 1.6f);           // how much of a disc gets through the cloud
        float clear = 1f - GREY[kind];

        // The sun: rises right of the clock, sets near the right edge, and goes from yellow to coral as it gets low.
        float sunT = (minuteOfDay - rise) / (float) Math.max(1, set - rise);
        boolean sunUp = sunT > -0.12f && sunT < 1.12f;
        float sunAlt = (float) Math.sin(Math.PI * sunT);         // 1 overhead, 0 on the horizon, negative below it
        float low = 1f - clamp01(sunAlt / 0.4f);
        float sunX = w * (0.46f + 0.42f * sunT), sunY = horizon - sunAlt * (horizon - h * 0.13f);
        float sunR = h * 0.042f * (1f + 0.3f * low);
        int sunColor = mix(SUN_HIGH, SUN_LOW, low);

        // The moon: up between its real rise and set, so sometimes by day (pale) and some nights not at all.
        float moonT = moonProgress(minuteOfDay, weather, rise, phase);
        boolean moonUp = moonT > -0.05f && moonT < 1.05f;
        float moonAlt = (float) Math.sin(Math.PI * moonT);
        float moonX = w * (0.46f + 0.42f * moonT), moonY = horizon - moonAlt * (horizon - h * 0.17f);
        float moonR = h * 0.05f;
        float lit = 0.5f * (1f - (float) Math.cos(2 * Math.PI * phase)); // share of the moon's face in sunlight
        float moonShows = shows * (1f - 0.62f * day);

        // A wide glow around whichever is the light in the sky.
        if (sunUp || moonUp) {
            float gx = sunUp ? sunX : moonX, gy = Math.min(sunUp ? sunY : moonY, horizon);
            float strength = sunUp ? 1f : 0.25f + 0.75f * lit;
            paint.setShader(new RadialGradient(gx, gy, w * 0.55f,
                    new int[]{withAlpha(sky[2], (0.5f * clear + 0.08f) * strength), withAlpha(sky[2], 0.16f * clear * strength), withAlpha(sky[2], 0f)},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, horizon, paint);
        }

        // Sunrise and sunset: a band of colour lying along the horizon under the sun.
        if (edge > 0f) {
            RadialGradient band = new RadialGradient(0, 0, w * 0.6f,
                    new int[]{withAlpha(weathered(twi[2], kind), 0.6f * edge * (1f - GREY[kind] * 0.8f)), withAlpha(twi[2], 0f)},
                    null, Shader.TileMode.CLAMP);
            Matrix flat = new Matrix();
            flat.setScale(1f, 0.3f);
            flat.postTranslate(sunX, horizon);
            band.setLocalMatrix(flat);
            paint.setShader(band);
            canvas.drawRect(0, 0, w, horizon, paint);
        }

        canvas.save();
        canvas.clipRect(0, 0, w, horizon);                       // the sea hides whatever has set
        if (moonUp && moonShows > 0f) {
            paint.setShader(new RadialGradient(moonX, moonY, moonR * 3f,
                    new int[]{withAlpha(MOON, 0.2f * lit * moonShows * (1f - day)), withAlpha(MOON, 0f)}, null, Shader.TileMode.CLAMP));
            canvas.drawCircle(moonX, moonY, moonR * 3f, paint);
            paint.setShader(null);
            if (face) {
                paint.setAlpha(Math.round(255 * moonShows));
                Bitmap disc = moonFace(Math.round(moonR * 2f) + 2, phase);
                canvas.drawBitmap(disc, moonX - disc.getWidth() / 2f, moonY - disc.getHeight() / 2f, paint);
                disc.recycle();
                paint.setAlpha(255);
            }
        }
        if (sunUp && shows > 0f) {
            paint.setShader(new RadialGradient(sunX, sunY, sunR * 3.2f,
                    new int[]{withAlpha(sunColor, 0.4f * shows), withAlpha(sunColor, 0f)}, null, Shader.TileMode.CLAMP));
            canvas.drawCircle(sunX, sunY, sunR * 3.2f, paint);
            paint.setShader(new RadialGradient(sunX, sunY, sunR,
                    new int[]{withAlpha(sunColor, shows), withAlpha(sunColor, shows), withAlpha(sunColor, 0f)},
                    new float[]{0f, 0.9f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(sunX, sunY, sunR, paint);
        }
        canvas.restore();
        paint.setShader(null);

        // The sea: the sky's own colours, darker, with the sun and moon laid across it.
        paint.setShader(new LinearGradient(0, horizon, 0, h,
                mix(sky[1], SEA_DEEP, 0.38f + 0.14f * day), mix(sky[0], Color.BLACK, 0.45f - 0.08f * day), Shader.TileMode.CLAMP));
        canvas.drawRect(0, horizon, w, h, paint);
        paint.setShader(new LinearGradient(0, horizon, 0, horizon + h * 0.05f,
                withAlpha(sky[2], 0.22f), withAlpha(sky[2], 0f), Shader.TileMode.CLAMP));
        canvas.drawRect(0, horizon, w, horizon + h * 0.05f, paint);
        paint.setShader(null);
        if (sunUp) glint(canvas, paint, h, horizon, sunX, sunR, sunColor, shows * clamp01((sunAlt + 0.1f) / 0.2f));
        if (moonUp) glint(canvas, paint, h, horizon, moonX, moonR * 0.85f, MOON,
                shows * (1f - day) * (0.1f + 0.9f * lit) * clamp01((moonAlt + 0.1f) / 0.2f));

        if (kind == Weather.FOG) fog(canvas, paint, w, h);

        // Keep the clock corner and the app row readable whatever the sky is doing.
        paint.setShader(new LinearGradient(0, 0, 0, h,
                new int[]{withAlpha(Color.BLACK, 0.2f - 0.06f * day), 0x00000000, 0x40000000}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, paint);
        return bitmap;
    }

    /** A column of light on the water under the sun or moon, broken into ripples. */
    private static void glint(Canvas canvas, Paint paint, int h, float horizon, float x, float r, int color, float strength) {
        if (strength <= 0f) return;
        RadialGradient path = new RadialGradient(0, 0, r * 2.6f,
                new int[]{withAlpha(color, 0.5f * strength), withAlpha(color, 0f)}, null, Shader.TileMode.CLAMP);
        Matrix tall = new Matrix();
        tall.setScale(1f, 3.4f);
        tall.postTranslate(x, horizon);
        path.setLocalMatrix(tall);
        paint.setShader(path);
        canvas.drawRect(x - r * 3f, horizon, x + r * 3f, h, paint);
        paint.setShader(null);
        paint.setStrokeWidth(Math.max(1f, h / 360f));
        paint.setStrokeCap(Paint.Cap.ROUND);
        Random random = new Random(5);
        for (int i = 0; i < 16; i++) {
            float depth = random.nextFloat();                    // 0 at the horizon, 1 nearest
            float ry = horizon + h * (0.012f + 0.3f * depth);
            float half = r * (0.5f + 1.5f * random.nextFloat()) * (1f - 0.6f * depth);
            float rx = x + (random.nextFloat() - 0.5f) * r * 1.6f;
            paint.setColor(withAlpha(color, (0.5f - 0.35f * depth) * strength));
            canvas.drawLine(rx - half, ry, rx + half, ry, paint);
        }
        paint.setColor(Color.WHITE);
    }

    /**
     * How far the moon is through its crossing: 0 at moonrise, 1 at moonset, outside that when it is down.
     * Uses the day's real times; a set earlier than the rise means the moon up now rose yesterday or sets
     * tomorrow, about 50 minutes later each day. With no times, the phase gives them: a new moon rises with
     * the sun, a full moon twelve hours after it.
     */
    private static float moonProgress(int minute, Weather weather, int sunrise, float phase) {
        float up = weather != null ? weather.moonrise : -1, down = weather != null ? weather.moonset : -1;
        if (previewPhase >= 0f || (up < 0 && down < 0)) {
            up = (sunrise + phase * 1440f) % 1440f;
            down = up + 745f;
            if (minute < up - 70f) { // still under yesterday's moon, or between the two
                up -= 1440f;
                down -= 1440f;
            }
        } else {
            if (up < 0) up = down - 745f;
            if (down < 0) down = up + 745f;
            if (down < up) {
                if (minute <= down + 70f) up -= 1440f + 50f;     // the moon that rose yesterday
                else down += 1440f + 50f;                         // the moon that sets tomorrow
            }
        }
        return (minute - up) / Math.max(1f, down - up);
    }

    /** The moon's dark seas on the face we see: x, y, radius in moon radii, and how dark. A bright crater last. */
    private static final float[][] SEAS = {
            {-0.34f, -0.46f, 0.44f, 0.3f}, {-0.64f, -0.04f, 0.42f, 0.26f}, {0.18f, -0.42f, 0.3f, 0.3f},
            {0.42f, -0.14f, 0.32f, 0.3f}, {0.72f, -0.3f, 0.15f, 0.32f}, {0.62f, 0.12f, 0.22f, 0.26f},
            {0.4f, 0.3f, 0.16f, 0.24f}, {-0.2f, 0.34f, 0.34f, 0.22f}, {-0.52f, 0.4f, 0.2f, 0.24f},
            {-0.42f, 0.1f, 0.3f, 0.16f}, {-0.08f, 0.76f, 0.1f, -0.22f}};

    /**
     * The moon as it looks tonight, shaded as a ball lit from one side: the sunlit part bright with its seas,
     * fading across a soft terminator into nothing, so the dark part is simply sky. Waxing is lit on the right.
     */
    static Bitmap moonFace(int size, float phase) {
        int[] pixels = new int[size * size];
        float c = size / 2f, r = c - 1f;
        float lx = (float) Math.sin(2 * Math.PI * phase), lz = (float) -Math.cos(2 * Math.PI * phase);
        for (int j = 0; j < size; j++) {
            for (int i = 0; i < size; i++) {
                float x = (i + 0.5f - c) / r, y = (j + 0.5f - c) / r;
                float d = (float) Math.sqrt(x * x + y * y);
                float cover = clamp01((1f - d) * r + 0.5f);       // soft one-pixel limb
                if (cover <= 0f) continue;
                float z = (float) Math.sqrt(Math.max(0f, 1f - x * x - y * y));
                float ramp = clamp01((x * lx + z * lz) / (0.12f + 0.5f * Math.abs(lx))); // widest at the quarters
                float light = ramp * ramp * (3f - 2f * ramp);    // a soft terminator, full brightness right up to the limb
                if (light <= 0f) continue;
                float albedo = 1f;
                for (float[] sea : SEAS) {
                    float near = 1f - (float) Math.hypot(x - sea[0], y - sea[1]) / sea[2];
                    if (near > 0f) albedo -= sea[3] * near * near * (3f - 2f * near) * 1.5f; // soft-edged, so seas merge
                }
                albedo = Math.max(0.6f, Math.min(1.12f, albedo)) * (0.8f + 0.2f * light);
                pixels[j * size + i] = Color.argb(clamp(255 * light * cover),
                        clamp(Color.red(MOON) * albedo), clamp(Color.green(MOON) * albedo), clamp(Color.blue(MOON) * albedo));
            }
        }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888);
    }

    /** How strongly stars show: 1 on a clear night, 0 by day or under cloud. */
    static float starlight(int minuteOfDay, Weather weather) {
        int kind = weather != null ? weather.kind : Weather.CLEAR;
        if (kind != Weather.CLEAR && kind != Weather.PARTLY) return 0f;
        float day = daylight(minuteOfDay, weather != null ? weather.sunrise : 6 * 60, weather != null ? weather.sunset : 18 * 60);
        return day < 0.3f ? 1f - day / 0.3f : 0f;
    }

    /** 0 at night, 1 in full day, ramping over 75 minutes after sunrise and before sunset. */
    private static float daylight(int minute, int rise, int set) {
        float up = (minute - rise) / 75f, down = (set - minute) / 75f;
        return clamp01(Math.min(up, down));
    }

    /** 1 at sunrise and at sunset, fading to 0 eighty minutes either side. */
    private static float twilight(int minute, int rise, int set) {
        float near = Math.min(Math.abs(minute - rise), Math.abs(minute - set));
        return Math.max(0f, 1f - near / 80f);
    }

    private static int weathered(int color, int kind) {
        int r = Color.red(color), g = Color.green(color), b = Color.blue(color);
        float lum = 0.3f * r + 0.59f * g + 0.11f * b;
        int grey = Color.rgb(clamp(lum * 0.95f), clamp(lum), clamp(lum * 1.1f)); // a cool grey
        int mixed = mix(color, grey, GREY[kind]);
        float light = LIGHT[kind];
        return Color.rgb(clamp(Color.red(mixed) * light), clamp(Color.green(mixed) * light), clamp(Color.blue(mixed) * light));
    }

    private static void stars(Canvas canvas, Paint paint, int w, float horizon, Random random, float strength) {
        for (int i = 0; i < 90; i++) {
            float x = random.nextFloat() * w, y = random.nextFloat() * horizon * 0.92f;
            paint.setColor(withAlpha(Color.WHITE, (0.25f + 0.55f * random.nextFloat()) * strength));
            canvas.drawCircle(x, y, horizon / 430f * (0.7f + random.nextFloat() * 0.9f), paint);
        }
    }

    private static void fog(Canvas canvas, Paint paint, int w, int h) {
        paint.setShader(new LinearGradient(0, h * 0.25f, 0, h,
                new int[]{withAlpha(Color.WHITE, 0f), withAlpha(Color.WHITE, 0.16f), withAlpha(Color.WHITE, 0.06f)},
                new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, paint);
        paint.setShader(null);
    }

    static int mix(int a, int b, float t) {
        return Color.rgb(
                clamp(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                clamp(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                clamp(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    static int withAlpha(int color, float alpha) {
        return (color & 0x00FFFFFF) | (clamp(alpha * 255f) << 24);
    }

    static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    private static int clamp(float v) {
        return Math.max(0, Math.min(255, Math.round(v)));
    }
}
