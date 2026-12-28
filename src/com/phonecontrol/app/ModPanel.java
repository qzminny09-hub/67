package com.phonecontrol.app;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Passcode pad first, then the grid of mods. Used by the app tab and by the pop-up menu. */
class ModPanel extends LinearLayout {
    private static int misses;
    private static long lockedUntil;
    private final Runnable unlocked;
    private final StringBuilder typed = new StringBuilder();

    ModPanel(Context c, boolean open, Runnable unlocked) {
        super(c);
        this.unlocked = unlocked;
        setOrientation(VERTICAL);
        if (open) grid(); else pad();
    }

    private int dp(float v) { return Look.dp(getContext(), v); }

    private void pad() {
        removeAllViews();
        setGravity(Gravity.CENTER_HORIZONTAL);
        TextView title = Look.text(getContext(), "Enter passcode", 18, MainActivity.INK);
        title.setPadding(0, dp(12), 0, dp(14));
        addView(title, new LayoutParams(-2, -2));
        LinearLayout dots = new LinearLayout(getContext());
        for (int i = 0; i < 4; i++) {
            LayoutParams p = new LayoutParams(dp(14), dp(14));
            p.setMargins(dp(8), 0, dp(8), dp(18));
            dots.addView(new View(getContext()), p);
        }
        addView(dots, new LayoutParams(-2, -2));
        paint(dots);
        String[] keys = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "", "0", "⌫"};
        LinearLayout row = null;
        for (int i = 0; i < keys.length; i++) {
            if (i % 3 == 0) { row = new LinearLayout(getContext()); addView(row, new LayoutParams(-2, -2)); }
            String k = keys[i];
            TextView b = Look.text(getContext(), k, 24, MainActivity.INK);
            b.setGravity(Gravity.CENTER);
            LayoutParams p = new LayoutParams(dp(68), dp(60));
            p.setMargins(dp(7), dp(5), dp(7), dp(5));
            row.addView(b, p);
            if (k.isEmpty()) { b.setVisibility(INVISIBLE); continue; }
            b.setBackground(Look.tap(0xFF2A3F44, dp(30)));
            if (i == 11) b.setContentDescription("Delete digit");
            b.setOnClickListener(v -> press(k, v, dots, title));
        }
    }

    private void press(String k, View v, LinearLayout dots, TextView title) {
        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        long wait = lockedUntil - SystemClock.elapsedRealtime();
        if (wait > 0) { title.setText("Try again in " + (wait / 1000 + 1) + " seconds"); return; }
        if (k.equals("⌫")) { if (typed.length() > 0) typed.setLength(typed.length() - 1); }
        else if (typed.length() < 4) typed.append(k);
        paint(dots);
        if (typed.length() < 4) return;
        boolean ok = typed.toString().equals(Mods.prefs(getContext()).getString("code", "2112"));
        typed.setLength(0);
        if (ok) {
            misses = 0;
            grid();
            unlocked.run();
            return;
        }
        if (++misses >= 5) { misses = 0; lockedUntil = SystemClock.elapsedRealtime() + 30000; }
        title.setText("Wrong passcode");
        ObjectAnimator.ofFloat(dots, "translationX", 0, dp(12), -dp(12), dp(8), -dp(8), 0).setDuration(320).start();
        postDelayed(() -> paint(dots), 320);
    }

    private void paint(LinearLayout dots) {
        for (int i = 0; i < 4; i++)
            dots.getChildAt(i).setBackground(Look.round(i < typed.length() ? MainActivity.ACCENT : 0xFF3A5157, dp(7)));
    }

    void grid() {
        removeAllViews();
        ModService s = ModService.on;
        LinearLayout row = null;
        for (Mods m : Mods.values()) {
            int i = m.ordinal();
            if (i % 4 == 0) {
                String g = Mods.GROUPS[i / 4];
                if (g != null) {
                    TextView t = Look.text(getContext(), g, 12, MainActivity.ACCENT);
                    t.setPadding(dp(4), dp(10), 0, dp(6));
                    addView(t, new LayoutParams(-1, -2));
                }
                row = new LinearLayout(getContext());
                row.setBaselineAligned(false);
                addView(row, new LayoutParams(-1, -2));
            }
            row.addView(tile(m, s != null && s.isOn(m)), new LayoutParams(0, dp(86), 1));
        }
        TextView off = Look.text(getContext(), "Turn all mods off", 15, MainActivity.INK);
        off.setGravity(Gravity.CENTER);
        off.setBackground(Look.tap(0xFF2A3F44, dp(24)));
        off.setOnClickListener(v -> { if (ModService.on != null) { ModService.on.allOff(); grid(); } });
        LayoutParams p = new LayoutParams(-1, dp(48));
        p.setMargins(dp(4), dp(12), dp(4), dp(4));
        addView(off, p);
    }

    private View tile(Mods m, boolean on) {
        LinearLayout t = new LinearLayout(getContext());
        t.setOrientation(VERTICAL);
        t.setGravity(Gravity.CENTER);
        TextView icon = Look.text(getContext(), m.icon, 24, MainActivity.INK);
        TextView name = Look.text(getContext(), m.label, 12, on ? MainActivity.BG : MainActivity.INK);
        icon.setGravity(Gravity.CENTER);
        name.setGravity(Gravity.CENTER);
        name.setMaxLines(2);
        if (on) name.setTypeface(Typeface.DEFAULT_BOLD);
        t.addView(icon);
        t.addView(name);
        t.setPadding(dp(3), dp(4), dp(3), dp(4));
        t.setBackground(Look.tap(on ? MainActivity.ACCENT : 0xFF24373C, dp(18)));
        t.setContentDescription(m.label + (on ? ", on" : ", off"));
        t.setOnClickListener(v -> {
            ModService s = ModService.on;
            if (s == null) {
                Toast.makeText(getContext(), "Turn on the Mods button first (step 1 in the Mods tab)", Toast.LENGTH_LONG).show();
                return;
            }
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            s.toggle(m);
            grid();
        });
        LinearLayout pad = new LinearLayout(getContext());
        pad.setPadding(dp(4), dp(4), dp(4), dp(4));
        pad.addView(t, new LayoutParams(-1, -1));
        return pad;
    }
}
