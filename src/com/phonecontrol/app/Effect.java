package com.phonecontrol.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.view.View;
import java.util.Random;

/** Effects drawn over everything. Touches pass straight through them. */
class Effect extends View {
    private static final String CODE = "01<>[]{}#$%&*+=;:?ABCDEFXYZ";
    private final Mods mode;
    private final float d;
    private final Random rnd = new Random();
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path cracks = new Path();
    private float[][] q = {};
    private long last;
    private float time;

    Effect(Context c, Mods mode) {
        super(c);
        this.mode = mode;
        d = c.getResources().getDisplayMetrics().density;
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        int n = mode == Mods.SNOW ? 110 : mode == Mods.MATRIX ? (int) (w / (16 * d)) + 1
                : mode == Mods.BUGS ? 9 : mode == Mods.FIREWORKS ? 5 : 0;
        q = new float[n][8];
        for (int i = 0; i < n; i++) {
            q[i][0] = rnd.nextFloat() * w;
            q[i][1] = rnd.nextFloat() * h;
            q[i][2] = rnd.nextFloat();
            q[i][3] = rnd.nextFloat() * 6.28f;
            if (mode == Mods.FIREWORKS) burst(q[i], w, h, -i * .7f);
        }
        if (mode == Mods.CRACK) crack(w, h);
    }

    private void burst(float[] b, int w, int h, float start) {
        b[0] = w * (.15f + rnd.nextFloat() * .7f);
        b[1] = h * (.1f + rnd.nextFloat() * .45f);
        b[2] = rnd.nextInt(360);
        b[4] = start;
        b[5] = rnd.nextInt(10000);
    }

    private void crack(int w, int h) {
        cracks.reset();
        float cx = w * (.3f + rnd.nextFloat() * .4f), cy = h * (.3f + rnd.nextFloat() * .3f);
        int arms = 15;
        float[][] ring = new float[arms][];
        for (int i = 0; i < arms; i++) {
            float a = (i + rnd.nextFloat() * .6f) * 6.283f / arms, r = 0, x = cx, y = cy, end = Math.max(w, h) * (.35f + rnd.nextFloat() * .7f);
            float[] at = new float[8];
            int k = 0;
            cracks.moveTo(x, y);
            while (r < end) {
                float s = (18 + rnd.nextFloat() * 34) * d;
                r += s;
                a += (rnd.nextFloat() - .5f) * .28f;
                x += Math.cos(a) * s;
                y += Math.sin(a) * s;
                cracks.lineTo(x, y);
                if (k < 8) { at[k++] = x; at[k++] = y; }
            }
            ring[i] = at;
        }
        for (int i = 0; i < arms; i++)
            for (int k = 0; k < 8; k += 2) {
                float[] a = ring[i], b = ring[(i + 1) % arms];
                if (rnd.nextFloat() < .25f || a[k] == 0 || b[k] == 0) continue;
                cracks.moveTo(a[k], a[k + 1]);
                cracks.lineTo(b[k], b[k + 1]);
            }
    }

    @Override protected void onDraw(Canvas c) {
        long now = System.nanoTime();
        float dt = last == 0 ? 0 : Math.min(.05f, (now - last) / 1e9f);
        last = now;
        time += dt;
        int w = getWidth(), h = getHeight();
        p.setStyle(Paint.Style.FILL);
        switch (mode) {
            case WARM: c.drawColor(0x48FF7A14); return;
            case DIM: c.drawColor(0xA6000000); return;
            case CRACK:
                p.setStyle(Paint.Style.STROKE);
                p.setColor(0x90000000);
                p.setStrokeWidth(3 * d);
                c.drawPath(cracks, p);
                p.setColor(0xE6F2F6F8);
                p.setStrokeWidth(1.2f * d);
                c.drawPath(cracks, p);
                return;
            case SNOW:
                for (float[] s : q) {
                    s[1] += (40 + s[2] * 80) * d * dt;
                    s[0] += Math.sin(time + s[3]) * 14 * d * dt;
                    if (s[1] > h + 10 * d) { s[1] = -10 * d; s[0] = rnd.nextFloat() * w; }
                    float r = (1.6f + s[2] * 3.2f) * d;
                    p.setColor(0x40405060);
                    c.drawCircle(s[0], s[1], r + d, p);
                    p.setColor(0xF0FFFFFF);
                    c.drawCircle(s[0], s[1], r, p);
                }
                break;
            case MATRIX:
                p.setTypeface(Typeface.MONOSPACE);
                p.setTextSize(15 * d);
                for (int i = 0; i < q.length; i++) {
                    q[i][1] += (110 + q[i][2] * 170) * d * dt;
                    if (q[i][1] > h + 280 * d) q[i][1] = -rnd.nextFloat() * 200 * d;
                    int head = (int) (q[i][1] / (17 * d));
                    for (int k = 0; k < 16; k++) {
                        p.setColor(k == 0 ? 0xF0E6FFEE : Color.argb(225 - k * 13, 60, 225, 120));
                        int ch = Math.abs((head - k) * 31 + i * 17 + (k == 0 ? (int) (time * 12) : 0)) % CODE.length();
                        c.drawText(CODE, ch, ch + 1, i * 16 * d, (head - k) * 17 * d, p);
                    }
                }
                break;
            case FIREWORKS:
                for (float[] b : q) {
                    b[4] += dt;
                    if (b[4] > 2.2f) burst(b, w, h, -rnd.nextFloat());
                    if (b[4] < 0) continue;
                    float t = b[4], fade = 1 - t / 2.2f, spread = (1 - (float) Math.exp(-2.4f * t)) * 135 * d;
                    Random r = new Random((long) b[5]);
                    for (int i = 0; i < 54; i++) {
                        float a = r.nextFloat() * 6.283f, s = spread * (.35f + r.nextFloat() * .65f);
                        p.setColor(Color.HSVToColor((int) (240 * fade), new float[] {(b[2] + r.nextInt(50)) % 360, .65f, 1}));
                        c.drawCircle(b[0] + (float) Math.cos(a) * s, b[1] + (float) Math.sin(a) * s + 38 * d * t * t, (1 + 2 * fade) * d, p);
                    }
                }
                break;
            case EDGE:
                p.setStyle(Paint.Style.STROKE);
                float hue = time * 40 % 360;
                for (int i = 0; i < 4; i++) {
                    p.setStrokeWidth((4 + i * 6) * d);
                    p.setColor(Color.HSVToColor(230 - i * 60, new float[] {hue, .75f, 1}));
                    c.drawRoundRect(0, 0, w, h, 34 * d, 34 * d, p);
                }
                break;
            case BUGS:
                for (float[] b : q) {
                    b[3] += (float) Math.sin(time * 1.7f + b[2] * 40) * 1.6f * dt;
                    float v = Math.sin(time * .9f + b[2] * 20) > -.4f ? (45 + b[2] * 60) * d : 0;
                    b[0] += Math.cos(b[3]) * v * dt;
                    b[1] += Math.sin(b[3]) * v * dt;
                    b[6] += v * dt / (5 * d);
                    float m = 20 * d;
                    b[0] = b[0] < -m ? w + m : b[0] > w + m ? -m : b[0];
                    b[1] = b[1] < -m ? h + m : b[1] > h + m ? -m : b[1];
                    c.save();
                    c.translate(b[0], b[1]);
                    c.rotate((float) Math.toDegrees(b[3]));
                    c.scale(.8f + b[2] * .6f, .8f + b[2] * .6f);
                    p.setColor(0xFF15100E);
                    p.setStrokeWidth(1.4f * d);
                    for (int i = -1; i <= 1; i++) {
                        float g = (float) Math.sin(b[6] + i * 2) * 3 * d;
                        c.drawLine(i * 4 * d, 0, i * 6 * d + g, 11 * d, p);
                        c.drawLine(i * 4 * d, 0, i * 6 * d - g, -11 * d, p);
                    }
                    c.drawCircle(9 * d, 0, 4 * d, p);
                    c.drawOval(-9 * d, -7 * d, 9 * d, 7 * d, p);
                    p.setColor(0xFFC8372D);
                    c.drawOval(-8 * d, -6 * d, 7 * d, 6 * d, p);
                    p.setColor(0xFF15100E);
                    c.drawLine(-8 * d, 0, 7 * d, 0, p);
                    for (int i = 0; i < 4; i++) c.drawCircle((i < 2 ? -4 : 2) * d, (i % 2 == 0 ? 3 : -3) * d, 1.4f * d, p);
                    c.restore();
                }
                break;
            default: return;
        }
        postInvalidateOnAnimation();
    }
}
