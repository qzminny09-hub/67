package com.phonecontrol.app;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Your app icons (or balls) as loose objects you can tilt, throw and tap to open. */
class Physics extends View implements SensorEventListener {
    static final class Body {
        float x, y, vx, vy, r, turn;
        Bitmap icon;
        int color;
        Intent open;
    }

    private final Mods mode;
    private final Runnable stop;
    private final List<Body> bodies = new ArrayList<>();
    private List<Body> waiting;
    private final Random rnd = new Random();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF stopBox = new RectF();
    private final RectF box = new RectF();
    private final float d;
    private final SensorManager sensors;
    private final WindowManager wm;
    private float gx, gy = 9.8f, holeX, holeY, lastX, lastY, downX, downY;
    private long last, downAt, moveAt;
    private Body held;
    private boolean pressingStop, movingHole;

    Physics(Context c, Mods mode, Runnable stop) {
        super(c);
        this.mode = mode;
        this.stop = stop;
        d = c.getResources().getDisplayMetrics().density;
        sensors = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
        new Thread(() -> {
            List<Body> made = mode == Mods.BALLS ? balls() : icons();
            post(() -> { waiting = made; place(); });
        }).start();
    }

    private List<Body> balls() {
        int[] cols = {0xFF5AD1B3, 0xFFF2C14E, 0xFFF78154, 0xFF4D9DE0, 0xFFE15554, 0xFFF4F7F6};
        List<Body> l = new ArrayList<>();
        for (int i = 0; i < 45; i++) {
            Body b = new Body();
            b.r = (14 + rnd.nextInt(16)) * d;
            b.color = cols[i % cols.length];
            l.add(b);
        }
        return l;
    }

    private List<Body> icons() {
        PackageManager pm = getContext().getPackageManager();
        List<ResolveInfo> apps = new ArrayList<>(pm.queryIntentActivities(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0));
        Collections.shuffle(apps);
        List<Body> l = new ArrayList<>();
        int px = Math.round(54 * d);
        for (ResolveInfo a : apps) {
            if (l.size() == 30) break;
            try {
                Intent open = pm.getLaunchIntentForPackage(a.activityInfo.packageName);
                if (open == null) continue;
                Drawable icon = a.loadIcon(pm);
                Body b = new Body();
                b.icon = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
                icon.setBounds(0, 0, px, px);
                icon.draw(new Canvas(b.icon));
                b.r = px / 2f;
                b.open = open;
                l.add(b);
            } catch (Exception ignored) { }
        }
        return l;
    }

    private void place() {
        if (waiting == null || getWidth() == 0) return;
        float w = getWidth(), h = getHeight();
        for (Body b : waiting) {
            b.x = b.r + rnd.nextFloat() * (w - 2 * b.r);
            b.y = mode == Mods.GRAVITY || mode == Mods.BALLS ? b.r + rnd.nextFloat() * h * .55f : b.r + rnd.nextFloat() * (h - 2 * b.r);
            b.vx = (rnd.nextFloat() - .5f) * 500 * d;
            b.vy = (rnd.nextFloat() - .5f) * 500 * d;
            b.turn = rnd.nextInt(360);
            bodies.add(b);
        }
        waiting = null;
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        holeX = w / 2f;
        holeY = h / 2f;
        stopBox.set(w / 2f - 56 * d, 48 * d, w / 2f + 56 * d, 96 * d);
        place();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        Sensor s = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (s != null) sensors.registerListener(this, s, SensorManager.SENSOR_DELAY_GAME);
    }

    @Override protected void onDetachedFromWindow() {
        sensors.unregisterListener(this);
        super.onDetachedFromWindow();
    }

    @Override public void onSensorChanged(SensorEvent e) {
        float x = e.values[0], y = e.values[1];
        switch (wm.getDefaultDisplay().getRotation()) {
            case 1: gx = y; gy = x; break;
            case 2: gx = x; gy = -y; break;
            case 3: gx = -y; gy = -x; break;
            default: gx = -x; gy = y;
        }
    }

    @Override public void onAccuracyChanged(Sensor s, int a) { }

    private void step(float dt) {
        float w = getWidth(), h = getHeight();
        float bounce = mode == Mods.FLOAT ? .98f : mode == Mods.BALLS ? .75f : .45f;
        for (Body b : bodies) {
            if (b == held) continue;
            if (mode == Mods.GRAVITY || mode == Mods.BALLS) {
                b.vx += gx * 200 * d * dt;
                b.vy += gy * 200 * d * dt;
            } else if (mode == Mods.HOLE) {
                float dx = holeX - b.x, dy = holeY - b.y, r = Math.max(1, (float) Math.hypot(dx, dy));
                float pull = 1100 * d;
                b.vx += (dx / r * pull - dy / r * pull * .55f) * dt;
                b.vy += (dy / r * pull + dx / r * pull * .55f) * dt;
                b.vx *= 1 - .9f * dt;
                b.vy *= 1 - .9f * dt;
                if (r < 26 * d) { // swallowed: comes back in from an edge
                    b.x = rnd.nextBoolean() ? b.r : w - b.r;
                    b.y = b.r + rnd.nextFloat() * (h - 2 * b.r);
                    b.vx = b.vy = 0;
                    continue;
                }
            }
            float v = (float) Math.hypot(b.vx, b.vy), max = 3000 * d;
            if (v > max) { b.vx *= max / v; b.vy *= max / v; }
            b.x += b.vx * dt;
            b.y += b.vy * dt;
            b.turn += b.vx / b.r * 57f * dt * .6f;
            if (b.x < b.r) { b.x = b.r; b.vx = Math.abs(b.vx) * bounce; }
            if (b.x > w - b.r) { b.x = w - b.r; b.vx = -Math.abs(b.vx) * bounce; }
            if (b.y < b.r) { b.y = b.r; b.vy = Math.abs(b.vy) * bounce; }
            if (b.y > h - b.r) { b.y = h - b.r; b.vy = -Math.abs(b.vy) * bounce; b.vx *= 1 - 2 * dt; }
        }
        if (mode == Mods.HOLE) return;
        for (int i = 0; i < bodies.size(); i++) {
            Body a = bodies.get(i);
            for (int j = i + 1; j < bodies.size(); j++) {
                Body b = bodies.get(j);
                float dx = b.x - a.x, dy = b.y - a.y, min = a.r + b.r, q = dx * dx + dy * dy;
                if (q >= min * min || q < .01f) continue;
                float r = (float) Math.sqrt(q), nx = dx / r, ny = dy / r, push = (min - r) / 2;
                if (a != held) { a.x -= nx * push; a.y -= ny * push; }
                if (b != held) { b.x += nx * push; b.y += ny * push; }
                float rel = (b.vx - a.vx) * nx + (b.vy - a.vy) * ny;
                if (rel > 0) continue;
                float k = -(1 + bounce) * rel / 2;
                if (a != held) { a.vx -= k * nx; a.vy -= k * ny; }
                if (b != held) { b.vx += k * nx; b.vy += k * ny; }
            }
        }
    }

    @Override protected void onDraw(Canvas c) {
        long now = System.nanoTime();
        float dt = last == 0 ? 0 : Math.min(.033f, (now - last) / 1e9f);
        last = now;
        for (int i = 0; i < 4; i++) step(dt / 4);
        c.drawColor(0xC00B1214);
        if (mode == Mods.HOLE) {
            paint.setStyle(Paint.Style.STROKE);
            for (int i = 0; i < 5; i++) {
                paint.setStrokeWidth((6 - i) * d);
                paint.setColor(Color.argb(200 - i * 38, 247, 160 - i * 12, 84));
                c.drawCircle(holeX, holeY, (34 + i * 8) * d, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.BLACK);
            c.drawCircle(holeX, holeY, 34 * d, paint);
        }
        for (Body b : bodies) {
            float s = 1;
            if (mode == Mods.HOLE) s = Math.min(1, (float) Math.hypot(b.x - holeX, b.y - holeY) / (130 * d));
            c.save();
            c.translate(b.x, b.y);
            c.rotate(b.turn);
            c.scale(s, s);
            paint.setStyle(Paint.Style.FILL);
            if (b.icon != null) {
                paint.setColor(-1);
                box.set(-b.r, -b.r, b.r, b.r);
                c.drawBitmap(b.icon, null, box, paint);
            } else {
                paint.setColor(b.color);
                c.drawCircle(0, 0, b.r, paint);
                paint.setColor(0x55FFFFFF);
                c.drawCircle(-b.r * .3f, -b.r * .35f, b.r * .28f, paint);
            }
            c.restore();
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(MainActivity.ACCENT);
        c.drawRoundRect(stopBox, 24 * d, 24 * d, paint);
        paint.setColor(MainActivity.BG);
        paint.setTextSize(17 * d);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setFakeBoldText(true);
        c.drawText("✕  Stop", stopBox.centerX(), stopBox.centerY() + 6 * d, paint);
        postInvalidateOnAnimation();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        long t = e.getEventTime();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = lastX = x; downY = lastY = y; downAt = moveAt = t;
                pressingStop = stopBox.contains(x, y);
                held = null;
                movingHole = false;
                if (pressingStop) break;
                for (Body b : bodies)
                    if (Math.hypot(b.x - x, b.y - y) < b.r * 1.25f) held = b;
                if (held != null) held.vx = held.vy = 0;
                else if (mode == Mods.HOLE) { movingHole = true; holeX = x; holeY = y; }
                break;
            case MotionEvent.ACTION_MOVE:
                float dt = Math.max(1, t - moveAt) / 1000f;
                if (held != null) {
                    held.x = x; held.y = y;
                    held.vx = held.vx * .4f + (x - lastX) / dt * .6f;
                    held.vy = held.vy * .4f + (y - lastY) / dt * .6f;
                } else if (movingHole) { holeX = x; holeY = y; }
                lastX = x; lastY = y; moveAt = t;
                break;
            case MotionEvent.ACTION_UP:
                Body b = held;
                held = null;
                if (pressingStop && stopBox.contains(x, y)) { stop.run(); break; }
                if (b != null && t - moveAt > 120) b.vx = b.vy = 0;
                if (b != null && b.open != null && t - downAt < 250 && Math.hypot(x - downX, y - downY) < 12 * d) {
                    try { getContext().startActivity(b.open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); stop.run(); }
                    catch (Exception ignored) { }
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                held = null;
        }
        return true;
    }
}
