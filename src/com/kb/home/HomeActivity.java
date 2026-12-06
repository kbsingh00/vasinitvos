package com.kb.home;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Home screen: a wallpaper (picked from assets/walls), a big Urbanist clock, a row of app logos, and a
 * gear that opens the projector controls. Wallpapers are pre-rendered, so nothing animates at rest.
 */
public class HomeActivity extends Activity {

    /** Apps that always lead the row, in this order. */
    private static final List<String> PINNED = Arrays.asList(
            "org.smarttube.slim",
            "org.smarttube.stable",
            "com.google.android.youtube.tv",
            "com.amazon.firetv.youtube",
            "com.netflix.ninja",
            "com.amazon.amazonvideo.livingroom",
            "com.amazon.firebat");

    /** Apps shown with our own tile art, and SmartTube under the name YouTube. */
    private static final Map<String, Object[]> RENAMED = new HashMap<>();

    static {
        RENAMED.put("org.smarttube.slim", new Object[]{"YouTube", R.drawable.youtube_banner}); // our slimmed build
        RENAMED.put("org.smarttube.stable", new Object[]{"YouTube", R.drawable.youtube_banner});
        // YouTube, Netflix and Prime Video show their own banners.
        // Fire TV's own builds of the same two apps.
        RENAMED.put("com.amazon.firetv.youtube", new Object[]{"YouTube", R.drawable.youtube_banner});
        RENAMED.put("com.amazon.firebat", new Object[]{"Prime Video", R.drawable.prime_banner});
        RENAMED.put("gamepass.fire.tv", new Object[]{"Xbox", R.drawable.xbox_banner}); // ships no TV banner of its own
    }

    private static final String STOCK_FIRE = "com.amazon.tv.launcher";

    /** Label, package, activity, glyph. Shown only when the activity exists and is enabled. */
    private static final String[][] CONTROLS = {
            {"Input", "com.droidlogic.android.tv", "com.android.tv.TvActivity", "input"},
            {"Keystone", "com.droidlogic.keystone", "com.droidlogic.keystone.keyStoneControlActivity", "keystone"},
            {"Projector", "com.droidlogic.tv.settings", "com.droidlogic.tv.settings.more.MorePrefFragmentActivity", "projector"},
            {"Mirror", "com.droidlogic.miracast", "com.droidlogic.miracast.WiFiDirectMainActivity", "mirror"},
            {"System", "com.android.tv.settings", "com.android.tv.settings.MainSettings", "settings"},
            // Fire TV: Amazon's settings live inside its launcher package.
            {"System", STOCK_FIRE, STOCK_FIRE + ".ui.SettingsActivity", "settings"},
    };

    /** Vendor and system packages that never show in the app row. */
    private static final Set<String> HIDDEN = new HashSet<>(Arrays.asList(
            "com.kb.home",
            "com.android.tv.settings",
            "com.android.settings",
            "com.example.virtualkey"));

    private static final float DIM = 0.5f;
    private static final String DEFAULT_WALL = "01-dusk.jpg";
    /** The sky painted from weather and time of day; first in the picker. */
    private static final String DYNAMIC_WALL = "dynamic";
    /** A wallpaper setting, not a picture: rotates through the cartoon group only, never the plain ones. */
    private static final String SHUFFLE_WALL = "shuffle";
    private static final String CARTOON_DIR = "walls-cartoon", CARTOON_PREFIX = "cartoon/";
    private static final long SHUFFLE_EVERY_MS = 15 * 60 * 1000L;
    private static final long TICK_MS = 5 * 60 * 1000L;
    private static final long WEATHER_EVERY_MS = 30 * 60 * 1000L;

    private PackageManager pm;
    private float density;
    private FrameLayout home;
    private LinearLayout appRow;
    private View gear, scrim, stock;
    private LinearLayout panel;
    private View appScroll;
    private ImageView wallpaper;
    private SkyView sky;
    private TextClock clock, meridiem;
    private Bitmap wallBitmap;
    private LinearLayout picker, cartoonPicker;
    private View pickerScroll;
    private FrameLayout root;
    private View appsScroll;
    private LinearLayout appsList;
    private Typeface urbanist;
    private SharedPreferences prefs;
    private ImageView weatherIcon;
    private TextView weatherTemp;
    private LinearLayout weatherRow;
    private ImageView sunIcon;
    private TextView sunTime, weatherPlace;
    private Weather weather;
    private long weatherTriedAt;
    private volatile int weatherRetries;
    private boolean showing;
    private String shownWall;
    private int previewMinute = -1, previewKind;
    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());

    /** Every five minutes while home is showing: refresh the weather when due, move the sky on, shuffle when due. */
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            long now = System.currentTimeMillis();
            if (now - weatherTriedAt >= WEATHER_EVERY_MS) {
                weatherTriedAt = now;
                new Thread(() -> {
                    Weather fetched = Weather.fetch();
                    // No answer (typically just after boot, before the network or the real time is there): try again
                    // in 20 seconds a few times instead of waiting out the half hour with nothing or something old.
                    if (fetched == null && weatherRetries++ < 6) handler.post(() -> {
                        if (!showing) return; // the tick only runs while home is on screen
                        weatherTriedAt = 0;
                        handler.removeCallbacks(tick);
                        handler.postDelayed(tick, 20 * 1000L);
                    });
                    if (fetched != null) weatherRetries = 0;
                    if (fetched != null) handler.post(() -> {
                        weather = fetched;
                        fetched.save(prefs);
                        showWeather();
                        if (DYNAMIC_WALL.equals(shownWall)) showWall(DYNAMIC_WALL);
                    });
                }).start();
            }
            showWeather(); // drops a reading that has gone stale
            if (DYNAMIC_WALL.equals(shownWall)) showWall(DYNAMIC_WALL);
            if (SHUFFLE_WALL.equals(shownWall) && pickerScroll.getVisibility() != View.VISIBLE) {
                String before = prefs.getString("shuffle_now", null);
                if (!shuffled(true).equals(before)) showWall(SHUFFLE_WALL);
            }
            handler.postDelayed(this, TICK_MS);
        }
    };

    /** Moves the Ambient sky on with the clock; a no-op unless the minute or the weather changed. */
    private static final long SKY_MS = 20 * 1000L;
    private final Runnable skyTick = new Runnable() {
        @Override
        public void run() {
            if (DYNAMIC_WALL.equals(shownWall)) sky.show(minuteOfDay(), reading());
            handler.postDelayed(this, SKY_MS);
        }
    };

    private final BroadcastReceiver packagesChanged = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            populateApps();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        pm = getPackageManager();
        density = getResources().getDisplayMetrics().density;
        prefs = getSharedPreferences("home", MODE_PRIVATE);
        urbanist = Typeface.createFromAsset(getAssets(), "fonts/Urbanist-Regular.ttf");
        weather = Weather.load(prefs);
        setContentView(buildLayout());
        showWeather();
        showWall(prefs.getString("wall", DEFAULT_WALL));
        populateApps();

        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_PACKAGE_ADDED);
        filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        filter.addAction(Intent.ACTION_PACKAGE_CHANGED);
        filter.addDataScheme("package");
        registerReceiver(packagesChanged, filter);
    }

    @Override
    protected void onDestroy() {
        unregisterReceiver(packagesChanged);
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        HomeKeyService.allowStock(false);
        showing = true;
        handler.removeCallbacks(tick);
        handler.post(tick);
        sky.setRunning(true);
        handler.removeCallbacks(skyTick);
        handler.postDelayed(skyTick, SKY_MS);
    }

    @Override
    protected void onPause() {
        showing = false;
        handler.removeCallbacks(tick);
        handler.removeCallbacks(skyTick);
        handler.removeCallbacks(sweep);
        sky.setRunning(false);
        super.onPause();
    }

    /**
     * Preview of any sky: `am start -n com.kb.home/.HomeActivity --ei minute 370 --ei kind 3`
     * (minute of day, Weather kind). Any start without the extras, such as the Home key, ends it.
     */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        previewMinute = intent.getIntExtra("minute", -1);
        previewKind = intent.getIntExtra("kind", Weather.CLEAR);
        int moon = intent.getIntExtra("moon", -1); // percent through the cycle: 0 new, 25 first quarter, 50 full
        Sky.previewPhase = moon >= 0 ? (moon % 100) / 100f : -1f;
        sky.release(); // so a changed phase repaints even at the same minute
        // A preview is of the Ambient sky, whichever wallpaper is chosen; ending it puts the chosen one back.
        if (intent.getBooleanExtra("stock", false) && stock != null) { // same as pressing the small button: `--ez stock true`
            openStockHome();
            return;
        }
        handler.removeCallbacks(sweep);
        int seconds = intent.getIntExtra("sweep", 0);
        if (seconds > 0) { // a whole day in that many seconds, from the given minute or 4 AM
            if (previewMinute < 0) previewMinute = 4 * 60;
            sweepAt = previewMinute;
            sweepStep = 1440f * SWEEP_MS / (seconds * 1000f);
            sweepLeft = 1440f;
            handler.postDelayed(sweep, SWEEP_MS);
        }
        showWall(previewMinute >= 0 ? DYNAMIC_WALL : prefs.getString("wall", DEFAULT_WALL));
        showPreviewClock();
    }

    /**
     * A time-lapse of the Ambient sky: `am start -n com.kb.home/.HomeActivity --ei sweep 60 --ei kind 0`
     * runs one day in 60 seconds, then holds. The clock shows the previewed time while any preview is on.
     */
    private static final long SWEEP_MS = 200;
    private float sweepAt, sweepStep, sweepLeft;
    private final Runnable sweep = new Runnable() {
        @Override
        public void run() {
            sweepAt = (sweepAt + sweepStep) % 1440f;
            sweepLeft -= sweepStep;
            previewMinute = (int) sweepAt;
            sky.show(previewMinute, reading(), SWEEP_MS);
            showWeather();
            showPreviewClock();
            if (sweepLeft > 0) handler.postDelayed(this, SWEEP_MS);
        }
    };

    private void showPreviewClock() {
        boolean preview = previewMinute >= 0;
        String time = preview ? "'" + clock12(previewMinute).replace(" AM", "").replace(" PM", "") + "'" : "h:mm";
        String half = preview ? (previewMinute < 720 ? "'AM'" : "'PM'") : "a";
        clock.setFormat12Hour(time);
        clock.setFormat24Hour(time);
        meridiem.setFormat12Hour(half);
        meridiem.setFormat24Hour(half);
    }

    /** The reading in force: the preview's, else the last one if still fresh, else none. */
    private Weather reading() {
        if (previewMinute >= 0) return Weather.preview(previewKind);
        return weather != null && weather.fresh() ? weather : null;
    }

    /** Glyph, temperature, the coming sunset or sunrise, and the place under the clock; hidden when there is no reading under three hours old. */
    private void showWeather() {
        Weather weather = reading();
        if (weather == null) {
            weatherRow.setVisibility(View.GONE);
            weatherPlace.setVisibility(View.GONE);
            return;
        }
        int minute = minuteOfDay();
        weatherIcon.setImageDrawable(new GlyphDrawable(weatherGlyph(weather, minute)));
        weatherTemp.setText(weather.tempC + "\u00b0");
        weatherRow.setVisibility(View.VISIBLE);

        // Sunset in its last three hours, sunrise in the six hours before it; otherwise neither.
        int toSet = weather.untilSunset(minute), toRise = weather.untilSunrise(minute);
        String glyph = toSet > 0 && toSet <= SUNSET_WINDOW ? "sunset" : toRise > 0 && toRise <= SUNRISE_WINDOW ? "sunrise" : null;
        if (glyph != null) {
            sunIcon.setImageDrawable(new GlyphDrawable(glyph));
            sunTime.setText(clock12("sunset".equals(glyph) ? weather.sunset : weather.nextSunrise(minute)));
        }
        sunIcon.setVisibility(glyph != null ? View.VISIBLE : View.GONE);
        sunTime.setVisibility(glyph != null ? View.VISIBLE : View.GONE);

        weatherPlace.setText(weather.area);
        weatherPlace.setVisibility(weather.area.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private static final int SUNSET_WINDOW = 3 * 60, SUNRISE_WINDOW = 6 * 60;

    /** Minutes after midnight as "5:51 PM". */
    private static String clock12(int minutes) {
        int h = minutes / 60 % 24, m = minutes % 60;
        return (h % 12 == 0 ? 12 : h % 12) + ":" + (m < 10 ? "0" : "") + m + (h < 12 ? " AM" : " PM");
    }

    private static String weatherGlyph(Weather w, int minute) {
        boolean night = minute < w.sunrise || minute > w.sunset;
        switch (w.kind) {
            case Weather.CLEAR: return night ? "moon" : "sun";
            case Weather.PARTLY: return night ? "cloud" : "partly";
            case Weather.RAIN: return "rain";
            case Weather.STORM: return "storm";
            case Weather.FOG: return "fog";
            case Weather.SNOW: return "snow";
            default: return "cloud";
        }
    }

    private int minuteOfDay() {
        if (previewMinute >= 0) return previewMinute;
        java.util.Calendar c = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone(Weather.ZONE));
        return c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE);
    }

    @Override
    public void onBackPressed() {
        // Home is the bottom of the stack; Back only closes an open overlay.
        if (appsScroll.getVisibility() == View.VISIBLE) closeApps();
        else if (pickerScroll.getVisibility() == View.VISIBLE) closePicker(false);
        else if (panel.getVisibility() == View.VISIBLE) closePanel();
    }

    // ---- Layout ----

    private View buildLayout() {
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        wallpaper = new ImageView(this);
        wallpaper.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(wallpaper, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        sky = new SkyView(this); // the Ambient wallpaper; shown over the still one while it is chosen
        sky.setVisibility(View.GONE);
        root.addView(sky, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        home = new FrameLayout(this);
        home.setClipChildren(false);
        root.addView(home, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Sized against a 540dp-tall screen so the clock keeps clear air above the app row on any panel.
        float fit = getResources().getDisplayMetrics().heightPixels / density / 540f;
        clock = clockText("h:mm", 104 * fit);
        meridiem = clockText("a", 30 * fit);
        meridiem.setAllCaps(true);
        meridiem.setAlpha(0.8f);
        meridiem.setPadding(dp(12), 0, 0, 0);
        LinearLayout time = new LinearLayout(this); // baseline-aligned, so AM/PM sits on the digits' line
        time.addView(clock);
        time.addView(meridiem);

        weatherIcon = new ImageView(this);
        weatherTemp = new TextView(this);
        weatherTemp.setTextColor(0xF2FFFFFF);
        weatherTemp.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30 * fit);
        weatherTemp.setTypeface(urbanist);
        weatherTemp.setIncludeFontPadding(false);
        weatherRow = new LinearLayout(this);
        weatherRow.setGravity(Gravity.CENTER_VERTICAL);
        weatherRow.setAlpha(0.85f);
        weatherRow.setPadding(dp(6), dp(18), 0, 0);
        weatherRow.addView(weatherIcon, new LinearLayout.LayoutParams(dp(30 * fit), dp(30 * fit)));
        LinearLayout.LayoutParams tempLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tempLp.setMarginStart(dp(12));
        weatherRow.addView(weatherTemp, tempLp);
        // The coming sunset or sunrise, beside the temperature; shown only when it is near.
        sunIcon = new ImageView(this);
        LinearLayout.LayoutParams sunIconLp = new LinearLayout.LayoutParams(dp(30 * fit), dp(30 * fit));
        sunIconLp.setMarginStart(dp(36));
        weatherRow.addView(sunIcon, sunIconLp);
        sunTime = new TextView(this);
        sunTime.setTextColor(0xF2FFFFFF);
        sunTime.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30 * fit);
        sunTime.setTypeface(urbanist);
        sunTime.setIncludeFontPadding(false);
        weatherRow.addView(sunTime, tempLp);
        weatherRow.setVisibility(View.GONE); // until there is a reading

        weatherPlace = new TextView(this);
        weatherPlace.setTextColor(0xF2FFFFFF);
        weatherPlace.setAlpha(0.55f);
        weatherPlace.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15 * fit);
        weatherPlace.setTypeface(urbanist);
        weatherPlace.setIncludeFontPadding(false);
        weatherPlace.setPadding(dp(8), dp(8), 0, 0);
        weatherPlace.setVisibility(View.GONE);

        LinearLayout corner = new LinearLayout(this);
        corner.setOrientation(LinearLayout.VERTICAL);
        corner.addView(time);
        corner.addView(weatherRow);
        corner.addView(weatherPlace);
        FrameLayout.LayoutParams clockLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        clockLp.setMargins(dp(88), dp(64 * fit), 0, 0);
        home.addView(corner, clockLp);

        gear = glyphButton("settings", dp(26));
        gear.setOnClickListener(v -> openPanel());
        FrameLayout.LayoutParams gearLp = new FrameLayout.LayoutParams(dp(52), dp(52), Gravity.TOP | Gravity.END);
        gearLp.setMargins(0, dp(36), dp(52), 0);
        home.addView(gear, gearLp);

        if (installed(STOCK_FIRE)) { // Fire TV: a small way out to Amazon's home screen, left of the gear
            stock = glyphButton("amazon", dp(24));
            stock.setId(View.generateViewId());
            stock.setContentDescription("Fire TV home");
            stock.setOnClickListener(v -> openStockHome());
            FrameLayout.LayoutParams stockLp = new FrameLayout.LayoutParams(dp(44), dp(52), Gravity.TOP | Gravity.END);
            stockLp.setMargins(0, dp(36), dp(52 + 52), 0);
            home.addView(stock, stockLp);
            gear.setNextFocusLeftId(stock.getId());
        }

        appRow = new LinearLayout(this);
        appRow.setOrientation(LinearLayout.HORIZONTAL);
        appRow.setGravity(Gravity.CENTER_VERTICAL);
        appRow.setClipChildren(false);
        appRow.setClipToPadding(false);
        appRow.setPadding(dp(88), dp(20), dp(88), dp(20));
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setClipChildren(false);
        scroll.setClipToPadding(false);
        scroll.setFocusable(false);
        scroll.addView(appRow);
        FrameLayout.LayoutParams rowLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        rowLp.bottomMargin = dp(60);
        home.addView(scroll, rowLp);
        appScroll = scroll;

        // Behind the gear menu and the app list: darkens the right side so white text reads on any wallpaper.
        scrim = new View(this);
        scrim.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0x00000000, 0x66000000, 0xD9000000}));
        scrim.setAlpha(0f);
        root.addView(scrim, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        panel = buildPanel();
        panel.setVisibility(View.GONE);
        root.addView(panel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END));

        // Wallpaper picker: the cartoon group (shuffle first) above the plain row.
        cartoonPicker = pickerRow();
        picker = pickerRow();
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setClipChildren(false);
        rows.setClipToPadding(false);
        rows.addView(scrollOf(cartoonPicker));
        rows.addView(scrollOf(picker));
        rows.setVisibility(View.GONE);
        FrameLayout.LayoutParams pickLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        pickLp.bottomMargin = dp(36);
        root.addView(rows, pickLp);
        pickerScroll = rows;

        // All-apps list (this firmware hides the Settings > Apps screen; each row opens the app's own info page).
        appsList = new LinearLayout(this);
        appsList.setOrientation(LinearLayout.VERTICAL);
        appsList.setGravity(Gravity.END);
        appsList.setPadding(dp(40), dp(72), dp(52), dp(72));
        ScrollView appsSv = new ScrollView(this);
        appsSv.setVerticalScrollBarEnabled(false);
        appsSv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        appsSv.addView(appsList);
        appsSv.setVisibility(View.GONE);
        root.addView(appsSv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.TOP | Gravity.END));
        appsScroll = appsSv;
        return root;
    }

    private LinearLayout pickerRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setClipChildren(false);
        row.setClipToPadding(false);
        row.setPadding(dp(88), dp(14), dp(88), dp(14));
        return row;
    }

    private HorizontalScrollView scrollOf(LinearLayout row) {
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setClipChildren(false);
        scroll.setClipToPadding(false);
        scroll.setFocusable(false);
        scroll.addView(row);
        return scroll;
    }

    /** 12-hour whatever the system setting, since the two parts are separate views. */
    private TextClock clockText(String format, float sp) {
        TextClock text = new TextClock(this);
        text.setFormat12Hour(format);
        text.setFormat24Hour(format);
        text.setTimeZone(Weather.ZONE); // the place's time, not the device's: see Weather.ZONE
        text.setTextColor(0xF2FFFFFF);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        text.setTypeface(urbanist);
        text.setIncludeFontPadding(false);
        return text;
    }

    /** Projector controls: a right-aligned list under the gear, glyph after the name. */
    private LinearLayout buildPanel() {
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setGravity(Gravity.END);
        list.setPadding(dp(40), dp(110), dp(52), dp(40));
        return list;
    }

    private void fillPanel() {
        panel.removeAllViews();
        // TVs without the projector's input app: the system input list, when something provides it.
        if (!installed("com.droidlogic.android.tv") && pm.resolveActivity(new Intent(VIEW_INPUTS), 0) != null) {
            panel.addView(panelItem("Input", "input", this::openSources));
        }
        for (String[] c : CONTROLS) {
            ComponentName cn = new ComponentName(c[1], c[2]);
            try {
                ActivityInfo ai = pm.getActivityInfo(cn, 0);
                if (!ai.enabled || !ai.applicationInfo.enabled) continue;
                if ("settings".equals(c[3])) {
                    panel.addView(panelItem("Apps", "apps", this::openApps));
                    panel.addView(panelItem("Wallpaper", "wallpaper", this::openPicker));
                }
                panel.addView(panelItem(c[0], c[3], STOCK_FIRE.equals(c[1]) ? this::openFireSettings : () -> launch(cn)));
            } catch (PackageManager.NameNotFoundException ignored) {
                // Not on this build.
            }
        }
    }

    private View panelItem(String label, String glyph, Runnable action) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.HORIZONTAL);
        item.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        item.setPadding(dp(12), dp(14), 0, dp(14));
        item.setFocusable(true);
        item.setAlpha(DIM);

        TextView name = new TextView(this);
        name.setText(label);
        name.setTextColor(Color.WHITE);
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        name.setTypeface(urbanist);
        item.addView(name);

        ImageView icon = new ImageView(this);
        icon.setImageDrawable(new GlyphDrawable(glyph));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(26), dp(26));
        iconLp.setMarginStart(dp(18));
        item.addView(icon, iconLp);

        item.setOnFocusChangeListener((v, focused) ->
                v.animate().alpha(focused ? 1f : DIM).translationX(focused ? -dp(6) : 0).setDuration(140).start());
        item.setOnClickListener(v -> {
            closePanel();
            action.run();
        });
        return item;
    }

    private void openPanel() {
        fillPanel();
        if (panel.getChildCount() == 0) return;
        home.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        home.animate().alpha(0.12f).setDuration(160).start();
        scrim.animate().alpha(1f).setDuration(160).start();
        panel.setVisibility(View.VISIBLE);
        panel.getChildAt(0).requestFocus();
    }

    private void closePanel() {
        panel.setVisibility(View.GONE);
        scrim.animate().alpha(0f).setDuration(160).start();
        home.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        home.animate().alpha(1f).setDuration(160).start();
        gear.requestFocus();
    }

    // ---- Apps ----

    /** Lists every installed app; opening one jumps to its system info page (Disable / Force stop). */
    private void openApps() {
        appsList.removeAllViews();
        List<ApplicationInfo> apps = pm.getInstalledApplications(PackageManager.MATCH_DISABLED_COMPONENTS);
        Collections.sort(apps, (a, b) ->
                String.valueOf(a.loadLabel(pm)).compareToIgnoreCase(String.valueOf(b.loadLabel(pm))));
        for (ApplicationInfo ai : apps) {
            if (ai.packageName.equals(getPackageName())) continue;
            appsList.addView(appInfoRow(ai));
        }
        home.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        home.animate().alpha(0.12f).setDuration(160).start();
        scrim.animate().alpha(1f).setDuration(160).start();
        appsScroll.setVisibility(View.VISIBLE);
        if (appsList.getChildCount() > 0) appsList.getChildAt(0).requestFocus();
    }

    private void closeApps() {
        appsScroll.setVisibility(View.GONE);
        appsList.removeAllViews();
        scrim.animate().alpha(0f).setDuration(160).start();
        home.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        home.animate().alpha(1f).setDuration(160).start();
        gear.requestFocus();
    }

    private View appInfoRow(ApplicationInfo ai) {
        String label = String.valueOf(ai.loadLabel(pm));
        TextView row = new TextView(this);
        row.setText(ai.enabled ? label : label + ", off");
        row.setTextColor(Color.WHITE);
        row.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        row.setTypeface(urbanist);
        row.setGravity(Gravity.END);
        row.setMaxLines(1);
        row.setPadding(dp(12), dp(10), 0, dp(10));
        row.setFocusable(true);
        row.setAlpha(DIM);
        row.setOnFocusChangeListener((v, f) ->
                v.animate().alpha(f ? 1f : DIM).translationX(f ? -dp(6) : 0).setDuration(120).start());
        row.setOnClickListener(v -> openAppInfo(ai.packageName));
        return row;
    }

    // ---- Wallpaper ----

    /**
     * Two rows of swatches: the cartoon group with its shuffle switch, then Ambient and the plain ones.
     * Moving across previews each wallpaper, Select keeps it, Back restores.
     */
    private void openPicker() {
        String current = prefs.getString("wall", DEFAULT_WALL);
        picker.removeAllViews();
        cartoonPicker.removeAllViews();
        View shuffle = shuffleSwatch(SHUFFLE_WALL.equals(current));
        cartoonPicker.addView(shuffle);
        View currentSwatch = SHUFFLE_WALL.equals(current) ? shuffle : null;
        for (String file : assetNames(CARTOON_DIR)) {
            String name = CARTOON_PREFIX + file;
            View swatch = swatch(name);
            cartoonPicker.addView(swatch);
            if (name.equals(current)) currentSwatch = swatch;
        }
        List<String> names = new ArrayList<>();
        names.add(DYNAMIC_WALL);
        names.addAll(Arrays.asList(assetNames("walls")));
        for (String name : names) {
            View swatch = swatch(name);
            picker.addView(swatch);
            if (name.equals(current)) currentSwatch = swatch;
        }
        home.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        appScroll.setVisibility(View.INVISIBLE);
        pickerScroll.setVisibility(View.VISIBLE);
        (currentSwatch != null ? currentSwatch : picker.getChildAt(0)).requestFocus();
    }

    /** First in the cartoon row. Select turns shuffle on: a different cartoon wallpaper every 15 minutes. */
    private View shuffleSwatch(boolean on) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setCornerRadius(dp(10));
        bg.setColor(0x33FFFFFF);
        tile.setBackground(bg);
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(new GlyphDrawable("shuffle"));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(30), dp(30));
        iconLp.gravity = Gravity.CENTER_HORIZONTAL;
        tile.addView(icon, iconLp);
        if (on) {
            TextView state = new TextView(this);
            state.setText("on");
            state.setTextColor(Color.WHITE);
            state.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            state.setTypeface(urbanist);
            state.setIncludeFontPadding(false);
            state.setPadding(0, dp(4), 0, 0);
            LinearLayout.LayoutParams stateLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            stateLp.gravity = Gravity.CENTER_HORIZONTAL;
            tile.addView(state, stateLp);
        }
        tile.setFocusable(true);
        tile.setAlpha(0.7f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(144), dp(81));
        lp.setMarginEnd(dp(20));
        tile.setLayoutParams(lp);
        tile.setOnFocusChangeListener((v, focused) -> {
            v.animate().scaleX(focused ? 1.15f : 1f).scaleY(focused ? 1.15f : 1f)
                    .alpha(focused ? 1f : 0.7f).setDuration(140).start();
            if (focused) showWall(SHUFFLE_WALL);
        });
        tile.setOnClickListener(v -> {
            prefs.edit().putString("wall", SHUFFLE_WALL).apply();
            closePicker(true);
        });
        return tile;
    }

    /** The cartoon wallpaper shuffle is on now; a new one, never the same twice running, once it is due. */
    private String shuffled(boolean advanceIfDue) {
        String now = prefs.getString("shuffle_now", null);
        boolean due = System.currentTimeMillis() - prefs.getLong("shuffle_at", 0) >= SHUFFLE_EVERY_MS;
        if (now == null || (advanceIfDue && due)) {
            String[] all = assetNames(CARTOON_DIR);
            if (all.length == 0) return DEFAULT_WALL;
            String next;
            do {
                next = CARTOON_PREFIX + all[new java.util.Random().nextInt(all.length)];
            } while (all.length > 1 && next.equals(now));
            now = next;
            prefs.edit().putString("shuffle_now", now).putLong("shuffle_at", System.currentTimeMillis()).apply();
        }
        return now;
    }

    private void closePicker(boolean keep) {
        if (!keep) showWall(prefs.getString("wall", DEFAULT_WALL));
        pickerScroll.setVisibility(View.GONE);
        picker.removeAllViews(); // drop the thumbnails
        cartoonPicker.removeAllViews();
        appScroll.setVisibility(View.VISIBLE);
        home.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        gear.requestFocus();
    }

    private View swatch(String name) {
        final int radius = dp(10);
        ImageView thumb = new ImageView(this);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.setImageBitmap(DYNAMIC_WALL.equals(name) ? ambientThumb() : decodeWall(name, 8));
        thumb.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        thumb.setClipToOutline(true);
        thumb.setFocusable(true);
        thumb.setAlpha(0.7f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(144), dp(81));
        lp.setMarginEnd(dp(20));
        thumb.setLayoutParams(lp);
        thumb.setOnFocusChangeListener((v, focused) -> {
            v.animate().scaleX(focused ? 1.15f : 1f).scaleY(focused ? 1.15f : 1f)
                    .alpha(focused ? 1f : 0.7f).setDuration(140).start();
            if (focused) showWall(name);
        });
        thumb.setOnClickListener(v -> {
            prefs.edit().putString("wall", name).apply();
            closePicker(true);
        });
        return thumb;
    }

    /** The Ambient swatch: the sky as it is now, with its name on it, since it never looks the same twice. */
    private Bitmap ambientThumb() {
        Bitmap thumb = Sky.render(576, 324, minuteOfDay(), reading());
        android.graphics.Paint text = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        text.setTypeface(urbanist);
        text.setColor(Color.WHITE);
        text.setTextSize(76);
        text.setTextAlign(android.graphics.Paint.Align.CENTER);
        text.setShadowLayer(18, 0, 2, 0x66000000);
        new android.graphics.Canvas(thumb).drawText("Ambient", 288, 162 - (text.ascent() + text.descent()) / 2, text);
        return thumb;
    }

    private void showWall(String name) {
        if (DYNAMIC_WALL.equals(name)) {
            shownWall = name;
            sky.setVisibility(View.VISIBLE);
            sky.show(minuteOfDay(), reading());
            return;
        }
        Bitmap next = decodeWall(SHUFFLE_WALL.equals(name) ? shuffled(false) : name, 1);
        if (next == null) return;
        shownWall = name;
        sky.setVisibility(View.GONE);
        sky.release();
        wallpaper.setImageBitmap(next);
        if (wallBitmap != null) wallBitmap.recycle(); // 1280x720 each; only one kept in memory
        wallBitmap = next;
    }

    private String[] assetNames(String dir) {
        try {
            String[] names = getAssets().list(dir);
            Arrays.sort(names);
            return names;
        } catch (IOException e) {
            return new String[0];
        }
    }

    private Bitmap decodeWall(String name, int sample) {
        if (DYNAMIC_WALL.equals(name)) {
            return Sky.render(1280 / sample, 720 / sample, minuteOfDay(), reading());
        }
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        String path = name.startsWith(CARTOON_PREFIX) ? CARTOON_DIR + "/" + name.substring(CARTOON_PREFIX.length()) : "walls/" + name;
        try (InputStream in = getAssets().open(path)) {
            return BitmapFactory.decodeStream(in, null, o);
        } catch (IOException e) {
            return null;
        }
    }

    // ---- Apps ----

    private void populateApps() {
        appRow.removeAllViews();
        String hdmi = hdmiInput();
        for (ResolveInfo ri : launchableApps()) {
            if (hdmi != null && rank(ri.activityInfo.packageName) == PINNED.size()) { // straight after the pinned apps
                appRow.addView(hdmiTile(hdmi));
                hdmi = null;
            }
            appRow.addView(appTile(ri));
        }
        if (hdmi != null) appRow.addView(hdmiTile(hdmi));
        View first = appRow.getChildCount() > 0 ? appRow.getChildAt(0) : gear;
        if (first != gear) { // Down from the gear lands on the first app, not whichever tile is nearest
            first.setId(View.generateViewId());
            gear.setNextFocusDownId(first.getId());
            if (stock != null) stock.setNextFocusDownId(first.getId());
        }
        if (panel.getVisibility() != View.VISIBLE) first.requestFocus();
    }

    /** One entry per package: leanback activity if there is one, else the phone launcher activity. */
    private List<ResolveInfo> launchableApps() {
        Map<String, ResolveInfo> byPackage = new LinkedHashMap<>();
        for (String category : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            Intent intent = new Intent(Intent.ACTION_MAIN).addCategory(category);
            for (ResolveInfo ri : pm.queryIntentActivities(intent, 0)) {
                String pkg = ri.activityInfo.packageName;
                if (HIDDEN.contains(pkg) || isVendor(pkg) || byPackage.containsKey(pkg) || pkg.equals(getPackageName())) continue;
                // Preinstalled apps only count with a TV entry; their phone-launcher entries are factory and test screens.
                boolean system = (ri.activityInfo.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                if (system && !Intent.CATEGORY_LEANBACK_LAUNCHER.equals(category)) continue;
                byPackage.put(pkg, ri);
            }
        }
        List<ResolveInfo> apps = new ArrayList<>(byPackage.values());
        Collections.sort(apps, (a, b) -> {
            int pa = rank(a.activityInfo.packageName), pb = rank(b.activityInfo.packageName);
            if (pa != pb) return pa - pb;
            return String.valueOf(a.loadLabel(pm)).compareToIgnoreCase(String.valueOf(b.loadLabel(pm)));
        });
        return apps;
    }

    private static boolean isVendor(String pkg) {
        return pkg.startsWith("com.droidlogic") || pkg.startsWith("com.hysd")
                || pkg.startsWith("com.stellamore") || pkg.startsWith("com.stm")
                || TCL_HELPERS.contains(pkg);
    }

    /** TCL TV screens reached another way: by their own remote keys, or as TV and Media Player in the Input list. */
    private static final Set<String> TCL_HELPERS = new HashSet<>(Arrays.asList(
            "com.tcl.partnercustomizer",
            "com.tcl.suspension",
            "com.tcl.t_solo",
            "com.tcl.smartalexa",
            "com.tcl.tv",
            "com.tcl.ui_mediaCenter",
            // Fire TV system screens that carry a TV-launcher entry: troubleshooting, Alexa smart home, Luna, stubs.
            "com.amazon.firetv.troubleshooting",
            "com.amazon.smarthomemapviewapp",
            "com.amazon.spiderpork",
            "com.amazon.tv.earlyaccess",
            "com.amazon.whasettings"));

    private static int rank(String pkg) {
        int i = PINNED.indexOf(pkg);
        return i < 0 ? PINNED.size() : i;
    }

    /**
     * Renamed apps show their own logo on black. Others show their TV banner as a rounded card, or
     * their icon with the name under it. Unfocused tiles sit dimmed; focus brings them up to full.
     */
    private View appTile(ResolveInfo ri) {
        ActivityInfo ai = ri.activityInfo;
        ComponentName cn = new ComponentName(ai.packageName, ai.name);
        Object[] renamed = RENAMED.get(ai.packageName);

        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setFocusable(true);
        LinearLayout.LayoutParams tileLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(140));
        tileLp.setMarginEnd(dp(32));
        tile.setLayoutParams(tileLp);

        ImageView art = new ImageView(this);
        art.setScaleType(ImageView.ScaleType.FIT_CENTER);
        // Renamed apps use their own banner image; others use their TV banner. Both as a rounded card.
        Drawable banner = renamed != null ? getDrawable((Integer) renamed[1]) : ai.loadBanner(pm);
        if (banner != null) {
            final int radius = dp(14);
            art.setImageDrawable(banner);
            art.setScaleType(ImageView.ScaleType.CENTER_CROP);
            art.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
                }
            });
            art.setClipToOutline(true);
            art.setBackground(glass());
            tile.setTag(ring(art));
            tile.addView(art, new LinearLayout.LayoutParams(dp(192), dp(108)));
        } else {
            // No TV banner: the app's icon and name on a glass card the same size as the banners.
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER);
            card.setBackground(glass());
            tile.setTag(ring(card));
            art.setImageDrawable(ai.loadIcon(pm));
            card.addView(art, new LinearLayout.LayoutParams(dp(46), dp(46)));
            TextView name = new TextView(this);
            name.setText(ri.loadLabel(pm));
            name.setTextColor(Color.WHITE);
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
            name.setTypeface(urbanist);
            name.setMaxLines(2);
            name.setMaxWidth(dp(104));
            name.setPadding(dp(12), 0, 0, 0);
            card.addView(name);
            tile.addView(card, new LinearLayout.LayoutParams(dp(192), dp(108)));
        }

        tile.setOnFocusChangeListener(this::tileFocus);
        tile.setOnClickListener(v -> launch(cn));
        tile.setOnLongClickListener(v -> {
            openAppInfo(cn.getPackageName());
            return true;
        });
        tile.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_MENU && event.getAction() == KeyEvent.ACTION_UP) {
                openAppInfo(cn.getPackageName());
                return true;
            }
            return false;
        });
        return tile;
    }

    private void tileFocus(View v, boolean focused) {
        // Grow from the left edge so the row stays aligned with the clock.
        v.setPivotX(0);
        v.setPivotY(v.getHeight() / 2f);
        // Every tile keeps its full colour. The focused one lifts toward you and gains a bright edge; its glass stays clear.
        float scale = focused ? 1.1f : 1f; // grows 19dp, inside the 32dp gap
        if (v.getTag() instanceof android.graphics.drawable.GradientDrawable) {
            android.graphics.drawable.GradientDrawable card = (android.graphics.drawable.GradientDrawable) v.getTag();
            android.animation.ValueAnimator light = android.animation.ValueAnimator.ofFloat(focused ? 0f : 1f, focused ? 1f : 0f);
            light.setDuration(180);
            light.addUpdateListener(a -> {
                float t = (Float) a.getAnimatedValue();
                card.setStroke(Math.max(1, Math.round(dp(1) + dp(1.5f) * t)), blend(GLASS_EDGE, GLASS_EDGE_LIT, t));
            });
            light.start();
        }
        v.animate().scaleX(scale).scaleY(scale).translationY(focused ? -dp(8) : 0)
                .setDuration(180).setInterpolator(new DecelerateInterpolator()).start();
        // At either end, scroll until the row's side margin shows, so an end tile never sits cut at the screen edge.
        if (focused) v.post(() -> {
            int i = appRow.indexOfChild(v);
            // Between the ends, leave room for the focused tile's growth and a sliver of its neighbour.
            int left = i == 0 ? dp(88) : dp(28), right = i == appRow.getChildCount() - 1 ? dp(88) : dp(48);
            if (left + right > 0) v.requestRectangleOnScreen(
                    new android.graphics.Rect(-left, 0, v.getWidth() + right, v.getHeight()));
        });
    }

    // ---- WirePlay: whatever is on the projector's HDMI port, shown as one more tile ----

    private static final String LIVE_TV = "com.droidlogic.android.tv";

    /** The projector's HDMI input id, or null on a device without the droidlogic input app or an HDMI input. */
    private String hdmiInput() {
        if (!installed(LIVE_TV)) return null;
        android.media.tv.TvInputManager inputs =
                (android.media.tv.TvInputManager) getSystemService(Context.TV_INPUT_SERVICE);
        if (inputs == null) return null;
        for (android.media.tv.TvInputInfo info : inputs.getTvInputList()) {
            if (info.getType() == android.media.tv.TvInputInfo.TYPE_HDMI && info.isPassthroughInput()) return info.getId();
        }
        return null;
    }

    /** A card like the app banners. Opening it switches the picture straight to the HDMI input. */
    private View hdmiTile(String inputId) {
        ImageView tile = new ImageView(this);
        tile.setImageResource(R.drawable.plug_banner);
        tile.setBackground(glass());
        tile.setTag(ring(tile));
        tile.setScaleType(ImageView.ScaleType.CENTER_CROP);
        tile.setContentDescription("WirePlay");
        final int radius = dp(14);
        tile.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        tile.setClipToOutline(true);
        tile.setFocusable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(192), dp(108));
        lp.gravity = Gravity.CENTER_VERTICAL;
        lp.setMarginEnd(dp(32));
        tile.setLayoutParams(lp);
        tile.setOnFocusChangeListener(this::tileFocus);
        tile.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, android.media.tv.TvContract.buildChannelUriForPassthroughInput(inputId))
                        .setPackage(LIVE_TV).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (RuntimeException e) {
                openSources();
            }
        });
        return tile;
    }

    /** The card under a tile's art: a light tint and a hairline edge, so the wallpaper's colour shows through. */
    private static final int GLASS = 0x33000000, GLASS_EDGE = 0x2EFFFFFF, GLASS_EDGE_LIT = 0xF2FFFFFF;

    private static int blend(int a, int b, float t) {
        return (Integer) new android.animation.ArgbEvaluator().evaluate(t, a, b);
    }

    private Drawable glass() {
        android.graphics.drawable.GradientDrawable card = new android.graphics.drawable.GradientDrawable();
        card.setColor(GLASS);
        card.setCornerRadius(dp(14));
        return card;
    }

    /**
     * The tile's edge: a hairline at rest, the bright outline when selected. Drawn over the art, not under it,
     * so it shows on solid banners as well as on glass ones.
     */
    private android.graphics.drawable.GradientDrawable ring(View over) {
        android.graphics.drawable.GradientDrawable ring = new android.graphics.drawable.GradientDrawable();
        ring.setColor(Color.TRANSPARENT);
        ring.setStroke(Math.max(1, dp(1)), GLASS_EDGE);
        ring.setCornerRadius(dp(14));
        if (android.os.Build.VERSION.SDK_INT >= 23) over.setForeground(ring);
        return ring;
    }

    private View glyphButton(String glyph, int size) {
        FrameLayout button = new FrameLayout(this);
        button.setFocusable(true);
        button.setAlpha(DIM);
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(new GlyphDrawable(glyph));
        button.addView(icon, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
        button.setOnFocusChangeListener((v, focused) -> {
            float scale = focused ? 1.2f : 1f;
            v.animate().scaleX(scale).scaleY(scale).alpha(focused ? 1f : DIM).setDuration(160).start();
        });
        return button;
    }

    // ---- Actions ----

    /** The remote's Source key arrives as the vendor code 410 (HAIER_SOURCE_ATV), which only the stock launcher handled. */
    private static final int KEY_VENDOR_SOURCE = 410;

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        if (code == KEY_VENDOR_SOURCE || code == KeyEvent.KEYCODE_TV_INPUT) {
            if (event.getAction() == KeyEvent.ACTION_UP) openSources();
            return true;
        }
        boolean handled = super.dispatchKeyEvent(event);
        // Names any remote key nothing handles, so `logcat -s KbHome` can identify it.
        if (!handled && event.getAction() == KeyEvent.ACTION_DOWN) {
            android.util.Log.i("KbHome", "unhandled key " + code + " scan " + event.getScanCode());
        }
        return handled;
    }

    private static final String VIEW_INPUTS = "com.android.tv.action.VIEW_INPUTS";

    /** The system's Signal Source list, the same one KEYCODE_TV_INPUT opens: the projector's own, else whatever the TV provides. */
    private void openSources() {
        Intent inputs = new Intent(VIEW_INPUTS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(new Intent(inputs)
                    .setClassName("com.droidlogic.tv.settings", "com.droidlogic.tv.settings.TvSourceActivity"));
            return;
        } catch (RuntimeException ignored) {
            // Not the projector.
        }
        try {
            startActivity(inputs);
        } catch (RuntimeException e) {
            launch(new ComponentName("com.droidlogic.android.tv", "com.android.tv.TvActivity"));
        }
    }

    private boolean installed(String pkg) {
        try {
            pm.getApplicationInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /**
     * Fire TV settings. Started by action, as the system does it: started by name, Amazon's settings screen
     * passes through its home screen, which the Home-button service would bounce straight back here. The
     * short grace covers any flash of that home screen on the way.
     */
    private void openFireSettings() {
        HomeKeyService.graceUntil = android.os.SystemClock.uptimeMillis() + 4000;
        try {
            startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            launch(new ComponentName(STOCK_FIRE, STOCK_FIRE + ".ui.SettingsActivity"));
        }
    }

    /** Amazon's own home screen, on purpose: the Home-button service leaves it alone until this launcher shows again. */
    private void openStockHome() {
        HomeKeyService.allowStock(true);
        launch(new ComponentName(STOCK_FIRE, STOCK_FIRE + ".ui.HomeActivity_vNext"));
    }

    private void launch(ComponentName cn) {
        Intent intent = new Intent(Intent.ACTION_MAIN)
                .setComponent(cn)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            startActivity(intent);
        } catch (Exception e) {
            Intent fallback = pm.getLeanbackLaunchIntentForPackage(cn.getPackageName());
            if (fallback == null) fallback = pm.getLaunchIntentForPackage(cn.getPackageName());
            if (fallback != null) startActivity(fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
    }

    private void openAppInfo(String pkg) {
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ignored) {
            // Some TV settings builds lack the app details screen.
        }
    }

    private int dp(float v) {
        return Math.round(v * density);
    }
}
