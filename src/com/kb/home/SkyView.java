package com.kb.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The Ambient wallpaper on screen. {@link Sky} paints a still picture for the minute and the weather; this view
 * fades from one picture to the next and draws what moves on top: drifting cloud, falling rain and snow, lightning.
 *
 * Kept light for a 1 GB TV: pictures are painted at half size on a background thread, at most once a minute;
 * rain and snow redraw 25 times a second, drifting cloud 8 times, and a clear sky does not redraw at all.
 * Nothing runs while the view is hidden or the launcher is in the background.
 */
final class SkyView extends View {

    private static final long FADE_MS = 3000, FIRST_FADE_MS = 700;
    private static final int FAST_MS = 40, SLOW_MS = 125;
    private static final int DROPS = 220, FLAKES = 90;

    // Per Weather kind: CLEAR, PARTLY, CLOUDY, RAIN, STORM, FOG, SNOW.
    private static final float[] CLOUD = {0f, 0.45f, 0.9f, 0.8f, 1f, 0.35f, 0.8f};
    private static final float[] RAIN = {0f, 0f, 0f, 0.7f, 1f, 0f, 0f};
    private static final float[] SNOW = {0f, 0f, 0f, 0f, 0f, 0f, 1f};

    private final ExecutorService painter = Executors.newSingleThreadExecutor();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF whole = new RectF(), band = new RectF();
    private final Random random = new Random();

    private Bitmap from, to, clouds, moonFace;
    private float moonX, moonY, moonWant, moon, moonPhase = -1f;
    private long fadeStart, fadeMs;
    private int minute = -1, kind = -1, rise, set, request;
    private boolean running;
    private long last;

    // What the weather calls for, and where the picture has eased to so far.
    private float cloudWant, rainWant, snowWant, cloud, rain, snow;
    private boolean storm;
    private float drift;

    private float[] drops, lines, flakes;
    private final Path bolt = new Path();
    private long strikeAt, nextStrike;

    private final Runnable frame = this::invalidate;

    SkyView(Context context) {
        super(context);
    }

    /** Move to the sky for this minute and weather. Cheap to call often: it repaints only when something changed. */
    void show(int minuteOfDay, Weather weather) {
        show(minuteOfDay, weather, FADE_MS);
    }

    /** As {@link #show(int, Weather)} with a chosen fade, for a sweep through the day that steps several times a second. */
    void show(int minuteOfDay, Weather weather, long fade) {
        int k = weather != null ? weather.kind : Weather.CLEAR;
        int r = weather != null ? weather.sunrise : 0, s = weather != null ? weather.sunset : 0;
        if (to != null && minuteOfDay == minute && k == kind && r == rise && s == set) return;
        minute = minuteOfDay;
        kind = k;
        rise = r;
        set = s;
        cloudWant = CLOUD[k];
        rainWant = RAIN[k];
        snowWant = SNOW[k];
        storm = k == Weather.STORM;

        int w = getWidth() > 0 ? getWidth() : getResources().getDisplayMetrics().widthPixels;
        int h = getHeight() > 0 ? getHeight() : getResources().getDisplayMetrics().heightPixels;
        // The moon's face is drawn here at full size, over the half-size picture, so it stays sharp.
        float[] place = Sky.moonPlace(w, h, minuteOfDay, weather);
        int size = Math.round(place[2] * 2f) + 2;
        if (place[3] > 0f && (moonFace == null || moonFace.getWidth() != size || Math.abs(place[4] - moonPhase) > 0.004f)) {
            if (moonFace != null) moonFace.recycle();
            moonFace = Sky.moonFace(size, place[4]);
            moonPhase = place[4];
        }
        if (place[3] > 0f) {
            moonX = place[0];
            moonY = place[1];
        }
        moonWant = place[3];

        final int id = ++request;
        painter.execute(() -> {
            Bitmap next = Sky.backdrop(w / 2, h / 2, minuteOfDay, weather);
            post(() -> {
                if (id != request) { // a newer sky was asked for meanwhile
                    next.recycle();
                    return;
                }
                if (from != null) from.recycle();
                from = to;
                to = next;
                fadeStart = SystemClock.uptimeMillis();
                fadeMs = from == null ? Math.min(fade, FIRST_FADE_MS) : fade;
                invalidate();
            });
        });
        invalidate();
    }

    /** Stop drawing and give the pictures back; the next {@link #show} starts fresh. */
    void release() {
        request++;
        if (from != null) from.recycle();
        if (to != null) to.recycle();
        if (clouds != null) clouds.recycle();
        if (moonFace != null) moonFace.recycle();
        from = to = clouds = moonFace = null;
        moon = 0f;
        minute = kind = -1;
        cloud = rain = snow = 0f;
    }

    void setRunning(boolean on) {
        running = on;
        last = 0;
        if (on) invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        long now = SystemClock.uptimeMillis();
        float dt = last == 0 ? 0f : Math.min(0.15f, (now - last) / 1000f);
        last = now;
        whole.set(0, 0, w, h);

        // The picture, and the next one fading in over it.
        float fade = to == null ? 1f : Sky.clamp01((now - fadeStart) / (float) fadeMs);
        boolean fading = to != null && fade < 1f;
        paint.setAlpha(255);
        if (from != null && fading) canvas.drawBitmap(from, null, whole, paint);
        if (to != null) {
            paint.setAlpha(Math.round(255 * fade * fade * (3f - 2f * fade)));
            canvas.drawBitmap(to, null, whole, paint);
            paint.setAlpha(255);
        }
        if (!fading && from != null) {
            from.recycle();
            from = null;
        }

        // Weather eases in and out rather than switching.
        cloud = toward(cloud, cloudWant, dt * 0.35f);
        rain = toward(rain, rainWant, dt * 0.4f);
        snow = toward(snow, snowWant, dt * 0.4f);
        moon = toward(moon, moonWant, dt * 0.5f);
        boolean easing = cloud != cloudWant || rain != rainWant || snow != snowWant || moon != moonWant;

        if (moon > 0.01f && moonFace != null && to != null) {
            canvas.save();
            canvas.clipRect(0, 0, w, h * Sky.HORIZON); // the sea hides a moon that is rising or setting
            paint.setAlpha(Math.round(255 * moon * (fading && from == null ? fade : 1f)));
            canvas.drawBitmap(moonFace, moonX - moonFace.getWidth() / 2f, moonY - moonFace.getHeight() / 2f, paint);
            paint.setAlpha(255);
            canvas.restore();
        }

        if (cloud > 0.01f) drawClouds(canvas, w, h, dt);
        if (snow > 0.01f) drawSnow(canvas, w, h, dt);
        if (rain > 0.01f) drawRain(canvas, w, h, dt);
        boolean flashing = storm && rain > 0.5f && drawLightning(canvas, w, h, now);

        if (!running || getVisibility() != VISIBLE) return;
        // One pending frame at most: without the remove, every outside invalidate would start a second loop.
        removeCallbacks(frame);
        if (rain > 0.01f || snow > 0.01f || fading || easing || flashing) postDelayed(frame, FAST_MS);
        else if (cloud > 0.01f) postDelayed(frame, SLOW_MS);
        // A clear sky is a still picture: nothing more to draw until the next show().
    }

    private static float toward(float value, float want, float step) {
        return value < want ? Math.min(want, value + step) : Math.max(want, value - step);
    }

    // ---- Cloud: one small soft bitmap, wrapped sideways and drawn as two layers drifting at different speeds ----

    private void drawClouds(Canvas canvas, int w, int h, float dt) {
        if (clouds == null) clouds = paintClouds(w / 4, (int) (h * Sky.HORIZON) / 4);
        drift += dt;
        float top = h * Sky.HORIZON;
        paint.setAlpha(Math.round(255 * Math.min(1f, cloud)));
        for (int layer = 0; layer < 2; layer++) {
            float width = w * (layer == 0 ? 1f : 1.5f);
            float x = -((drift * (layer == 0 ? 5f : 9f) + layer * w * 0.4f) % width);
            for (; x < w; x += width) {
                band.set(x, layer == 0 ? 0 : -top * 0.08f, x + width, layer == 0 ? top : top * 1.05f);
                canvas.drawBitmap(clouds, null, band, paint);
            }
        }
        paint.setAlpha(255);
    }

    private static Bitmap paintClouds(int w, int h) {
        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        Random r = new Random(3);
        for (int i = 0; i < 9; i++) {
            float cx = r.nextFloat() * w, cy = h * (0.08f + 0.5f * r.nextFloat());
            float radius = w * (0.14f + 0.12f * r.nextFloat());
            for (int wrap = -1; wrap <= 1; wrap++) { // so the left edge continues the right one
                RadialGradient puff = new RadialGradient(0, 0, radius,
                        new int[]{Sky.withAlpha(Color.WHITE, 0.13f), Sky.withAlpha(Color.WHITE, 0f)}, null, Shader.TileMode.CLAMP);
                Matrix wide = new Matrix();
                wide.setScale(1f, 0.4f); // clouds are wide, not round
                wide.postTranslate(cx + wrap * w, cy);
                puff.setLocalMatrix(wide);
                p.setShader(puff);
                canvas.drawRect(0, 0, w, h, p);
            }
        }
        return bitmap;
    }

    // ---- Rain: slanted streaks, all in one drawLines call ----

    private void drawRain(Canvas canvas, int w, int h, float dt) {
        if (drops == null) {
            drops = new float[DROPS * 4]; // x, y, length, speed
            lines = new float[DROPS * 4];
            for (int i = 0; i < DROPS; i++) newDrop(i, w, h, true);
        }
        int count = Math.round(DROPS * Math.min(1f, rain));
        for (int i = 0; i < count; i++) {
            int d = i * 4;
            float fall = drops[d + 3] * dt;
            drops[d] -= fall * 0.22f;
            drops[d + 1] += fall;
            if (drops[d + 1] > h) newDrop(i, w, h, false);
            lines[d] = drops[d];
            lines[d + 1] = drops[d + 1];
            lines[d + 2] = drops[d] - drops[d + 2] * 0.22f;
            lines[d + 3] = drops[d + 1] + drops[d + 2];
        }
        paint.setColor(Sky.withAlpha(Color.WHITE, 0.26f));
        paint.setStrokeWidth(Math.max(1f, h / 720f * 1.5f));
        canvas.drawLines(lines, 0, count * 4, paint);
        paint.setColor(Color.WHITE);
    }

    private void newDrop(int i, int w, int h, boolean anywhere) {
        int d = i * 4;
        drops[d + 2] = h * (0.025f + 0.035f * random.nextFloat());
        drops[d] = random.nextFloat() * w * 1.2f;
        drops[d + 1] = anywhere ? random.nextFloat() * h : -drops[d + 2] - random.nextFloat() * h * 0.2f;
        drops[d + 3] = h * (1.1f + 0.7f * random.nextFloat()); // screen heights per second
    }

    // ---- Snow: slow flakes with a little sideways sway ----

    private void drawSnow(Canvas canvas, int w, int h, float dt) {
        if (flakes == null) {
            flakes = new float[FLAKES * 4]; // x, y, radius, phase
            for (int i = 0; i < FLAKES; i++) {
                flakes[i * 4] = random.nextFloat() * w;
                flakes[i * 4 + 1] = random.nextFloat() * h;
                flakes[i * 4 + 2] = h / 720f * (1.2f + 2f * random.nextFloat());
                flakes[i * 4 + 3] = random.nextFloat() * 6.28f;
            }
        }
        paint.setColor(Sky.withAlpha(Color.WHITE, 0.55f * Math.min(1f, snow)));
        for (int i = 0; i < FLAKES; i++) {
            int f = i * 4;
            flakes[f + 3] += dt;
            flakes[f + 1] += h * (0.035f + 0.012f * flakes[f + 2]) * dt;
            flakes[f] += (float) Math.sin(flakes[f + 3]) * h * 0.012f * dt;
            if (flakes[f + 1] > h) {
                flakes[f + 1] = -4;
                flakes[f] = random.nextFloat() * w;
            }
            canvas.drawCircle(flakes[f], flakes[f + 1], flakes[f + 2], paint);
        }
        paint.setColor(Color.WHITE);
    }

    // ---- Lightning: every few seconds in a storm, a forked bolt and two quick flashes of the whole sky ----

    /** True while a strike is on screen. */
    private boolean drawLightning(Canvas canvas, int w, int h, long now) {
        if (nextStrike == 0) nextStrike = now + 2500 + random.nextInt(4000);
        if (now >= nextStrike) {
            strikeAt = now;
            nextStrike = now + 5000 + random.nextInt(9000);
            forkBolt(w, h);
        }
        long age = now - strikeAt;
        if (strikeAt == 0 || age > 650) return false;
        // Bright, a dip, bright again, then a slow fall: how lightning actually flickers.
        float flash = age < 70 ? 0.28f : age < 130 ? 0.07f : age < 210 ? 0.2f : 0.2f * (1f - (age - 210) / 440f);
        canvas.drawColor(Sky.withAlpha(0xFFDCE6FF, flash));
        if (age < 260) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(Sky.withAlpha(0xFFBFD0FF, 0.3f));
            paint.setStrokeWidth(h / 720f * 9f);
            canvas.drawPath(bolt, paint);
            paint.setColor(Color.WHITE);
            paint.setStrokeWidth(h / 720f * 2.4f);
            canvas.drawPath(bolt, paint);
            paint.setStyle(Paint.Style.FILL);
        }
        return true;
    }

    private void forkBolt(int w, int h) {
        bolt.rewind();
        float x = w * (0.4f + 0.55f * random.nextFloat()), y = 0;
        float end = h * Sky.HORIZON * (0.75f + 0.25f * random.nextFloat());
        bolt.moveTo(x, y);
        float forkX = 0, forkY = 0;
        while (y < end) {
            y += h * (0.03f + 0.05f * random.nextFloat());
            x += w * (random.nextFloat() - 0.5f) * 0.06f;
            bolt.lineTo(x, y);
            if (forkY == 0 && y > end * 0.4f) {
                forkX = x;
                forkY = y;
            }
        }
        bolt.moveTo(forkX, forkY); // one side branch
        float side = random.nextBoolean() ? 1f : -1f;
        for (int i = 0; i < 3; i++) {
            forkX += side * w * (0.015f + 0.02f * random.nextFloat());
            forkY += h * (0.03f + 0.03f * random.nextFloat());
            bolt.lineTo(forkX, forkY);
        }
    }
}
