package com.kb.home;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** White line glyphs for the control row, drawn on a 24-unit grid. */
public class GlyphDrawable extends Drawable {

    private final String name;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public GlyphDrawable(String name) {
        this.name = name;
        paint.setColor(0xEBFFFFFF);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        float s = Math.min(b.width(), b.height()) / 24f;
        canvas.save();
        canvas.translate(b.left + (b.width() - 24 * s) / 2, b.top + (b.height() - 24 * s) / 2);
        canvas.scale(s, s);
        paint.setStrokeWidth(1.8f);

        switch (name) {
            case "input": {
                canvas.drawRoundRect(new RectF(3, 4, 21, 16), 2, 2, paint);
                canvas.drawLine(8, 20, 16, 20, paint);
                canvas.drawLine(12, 16, 12, 20, paint);
                Path arrow = new Path();
                arrow.moveTo(8, 10); arrow.lineTo(15, 10);
                arrow.moveTo(12, 7); arrow.lineTo(15, 10); arrow.lineTo(12, 13);
                canvas.drawPath(arrow, paint);
                break;
            }
            case "amazon": { // the smile with its arrow tip: to Amazon's own home screen
                Path smile = new Path();
                smile.moveTo(3, 9); smile.cubicTo(8, 17.5f, 16, 17.5f, 20.5f, 11);
                smile.moveTo(16.2f, 10.2f); smile.lineTo(21, 10); smile.lineTo(19.6f, 14.6f);
                canvas.drawPath(smile, paint);
                break;
            }
            case "keystone": {
                Path trap = new Path();
                trap.moveTo(6, 6); trap.lineTo(18, 6); trap.lineTo(22, 18); trap.lineTo(2, 18); trap.close();
                canvas.drawPath(trap, paint);
                canvas.drawLine(12, 9, 12, 15, paint);
                break;
            }
            case "mirror": {
                canvas.drawRoundRect(new RectF(2.5f, 8, 9, 20), 1.5f, 1.5f, paint);
                canvas.drawRoundRect(new RectF(12, 4, 21.5f, 15), 1.5f, 1.5f, paint);
                Path arc = new Path();
                arc.moveTo(9, 6); arc.quadTo(10.5f, 3.5f, 12.5f, 2.5f);
                canvas.drawPath(arc, paint);
                break;
            }
            case "projector": {
                canvas.drawRoundRect(new RectF(2, 8, 22, 18), 2.5f, 2.5f, paint);
                canvas.drawCircle(15.5f, 13, 3, paint);
                canvas.drawLine(5.5f, 11, 9, 11, paint);
                canvas.drawLine(6, 18, 6, 20, paint);
                canvas.drawLine(18, 18, 18, 20, paint);
                break;
            }
            case "apps": {
                float[] cx = {8, 16, 8, 16}, cy = {8, 8, 16, 16};
                for (int i = 0; i < 4; i++)
                    canvas.drawRoundRect(new RectF(cx[i] - 4, cy[i] - 4, cx[i] + 4, cy[i] + 4), 1.5f, 1.5f, paint);
                break;
            }
            case "wallpaper": {
                canvas.drawRoundRect(new RectF(2.5f, 4, 21.5f, 20), 2.5f, 2.5f, paint);
                Path hills = new Path();
                hills.moveTo(3, 17.5f); hills.lineTo(9, 11); hills.lineTo(13, 15); hills.lineTo(16, 12.5f); hills.lineTo(21, 17.5f);
                canvas.drawPath(hills, paint);
                canvas.drawCircle(16, 8.5f, 1.6f, paint);
                break;
            }
            case "sun": {
                sun(canvas, 12, 12, 4, 6.5f, 9);
                break;
            }
            case "sunset":
            case "sunrise": {
                // Half a sun on the horizon, with an arrow down for setting and up for rising.
                canvas.drawLine(2.5f, 19, 21.5f, 19, paint);
                canvas.drawArc(new RectF(7.5f, 14.5f, 16.5f, 23.5f), 180, 180, false, paint);
                canvas.drawLine(4, 14.5f, 5.3f, 15.2f, paint);
                canvas.drawLine(20, 14.5f, 18.7f, 15.2f, paint);
                boolean down = "sunset".equals(name);
                float tip = down ? 10.5f : 3, tail = down ? 3 : 10.5f, wing = down ? 7.5f : 6;
                Path arrow = new Path();
                arrow.moveTo(12, tail); arrow.lineTo(12, tip);
                arrow.moveTo(9, wing); arrow.lineTo(12, tip); arrow.lineTo(15, wing);
                canvas.drawPath(arrow, paint);
                break;
            }
            case "shuffle": {
                Path arrows = new Path();
                arrows.moveTo(3, 7); arrows.lineTo(7, 7); arrows.lineTo(15, 17); arrows.lineTo(20.5f, 17);
                arrows.moveTo(18, 14.5f); arrows.lineTo(20.5f, 17); arrows.lineTo(18, 19.5f);
                arrows.moveTo(3, 17); arrows.lineTo(7, 17); arrows.lineTo(9.3f, 14.1f);
                arrows.moveTo(12.7f, 9.9f); arrows.lineTo(15, 7); arrows.lineTo(20.5f, 7);
                arrows.moveTo(18, 4.5f); arrows.lineTo(20.5f, 7); arrows.lineTo(18, 9.5f);
                canvas.drawPath(arrows, paint);
                break;
            }
            case "moon": {
                Path disc = new Path(), bite = new Path(), moon = new Path();
                disc.addCircle(11, 13, 8, Path.Direction.CW);
                bite.addCircle(16.5f, 8, 7, Path.Direction.CW);
                moon.op(disc, bite, Path.Op.DIFFERENCE);
                canvas.drawPath(moon, paint);
                break;
            }
            case "cloud": {
                canvas.drawPath(cloud(0, 0), paint);
                break;
            }
            case "partly": {
                Path cloud = cloud(-1.5f, 2.5f), disc = new Path(), sun = new Path();
                disc.addCircle(16.5f, 8, 3.2f, Path.Direction.CW);
                sun.op(disc, cloud, Path.Op.DIFFERENCE); // the sun shows only where the cloud is not
                canvas.drawPath(sun, paint);
                canvas.drawLine(16.5f, 1.5f, 16.5f, 2.8f, paint);
                canvas.drawLine(21.7f, 8, 23, 8, paint);
                canvas.drawLine(20.2f, 4.3f, 21.1f, 3.4f, paint);
                canvas.drawLine(12.8f, 4.3f, 11.9f, 3.4f, paint);
                canvas.drawPath(cloud, paint);
                break;
            }
            case "rain": {
                canvas.drawPath(cloud(0, -3), paint);
                for (float x = 8.5f; x <= 16.5f; x += 4) canvas.drawLine(x, 18.5f, x - 1.2f, 21.5f, paint);
                break;
            }
            case "storm": {
                canvas.drawPath(cloud(0, -3), paint);
                Path bolt = new Path();
                bolt.moveTo(13, 16.5f); bolt.lineTo(10.5f, 19.5f); bolt.lineTo(13.5f, 19.5f); bolt.lineTo(11.5f, 22.5f);
                canvas.drawPath(bolt, paint);
                break;
            }
            case "snow": {
                canvas.drawPath(cloud(0, -3), paint);
                paint.setStyle(Paint.Style.FILL);
                for (float x = 8; x <= 16; x += 4) canvas.drawCircle(x, 20, 1.1f, paint);
                paint.setStyle(Paint.Style.STROKE);
                break;
            }
            case "fog": {
                canvas.drawLine(4, 8, 20, 8, paint);
                canvas.drawLine(6.5f, 12, 21, 12, paint);
                canvas.drawLine(3, 16, 17.5f, 16, paint);
                canvas.drawLine(7, 20, 19, 20, paint);
                break;
            }
            default: { // settings: gear
                canvas.drawCircle(12, 12, 3, paint);
                canvas.drawCircle(12, 12, 6.5f, paint);
                paint.setStrokeWidth(2.6f);
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI / 4 * i;
                    float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
                    canvas.drawLine(12 + 7 * cos, 12 + 7 * sin, 12 + 9.5f * cos, 12 + 9.5f * sin, paint);
                }
                break;
            }
        }
        canvas.restore();
    }

    private void sun(Canvas canvas, float cx, float cy, float r, float from, float to) {
        canvas.drawCircle(cx, cy, r, paint);
        for (int i = 0; i < 8; i++) {
            double a = Math.PI / 4 * i;
            float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
            canvas.drawLine(cx + from * cos, cy + from * sin, cx + to * cos, cy + to * sin, paint);
        }
    }

    /** One outline around three overlapping puffs on a flat base. */
    private static Path cloud(float dx, float dy) {
        Path cloud = new Path(), part = new Path();
        cloud.addCircle(7.5f, 15, 4, Path.Direction.CW);
        part.addCircle(12.5f, 11.5f, 5, Path.Direction.CW);
        cloud.op(part, Path.Op.UNION);
        part.reset();
        part.addCircle(17.5f, 15, 4, Path.Direction.CW);
        cloud.op(part, Path.Op.UNION);
        part.reset();
        part.addRect(7.5f, 14, 17.5f, 19, Path.Direction.CW);
        cloud.op(part, Path.Op.UNION);
        cloud.offset(dx, dy);
        return cloud;
    }

    @Override
    public int getIntrinsicWidth() {
        return 96;
    }

    @Override
    public int getIntrinsicHeight() {
        return 96;
    }

    @Override
    public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
        paint.setColorFilter(cf);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
