package com.phonecontrol.app;

import android.accessibilityservice.AccessibilityButtonController;
import android.accessibilityservice.AccessibilityService;
import android.app.ActivityManager;
import android.app.KeyguardManager;
import android.app.WallpaperManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.EnumMap;
import java.util.Map;
import java.util.Random;

/** Owns the bottom-bar button, the pop-up menu and every running mod. It reads nothing from the screen. */
public class ModService extends AccessibilityService implements SensorEventListener {
    static ModService on;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Map<Mods, View> running = new EnumMap<>(Mods.class);
    private WindowManager wm;
    private View button, menu;
    private WindowManager.LayoutParams buttonAt;
    private boolean torchArmed, torchLit;
    private String torchId;
    private long shakeAt, torchAt, wallpaperAsk;
    private int shakes;
    private AccessibilityButtonController.AccessibilityButtonCallback barButton;

    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { closeMenu(); stopPhysics(); }
    };

    // ---------- Life ----------

    @Override protected void onServiceConnected() {
        on = this;
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        registerReceiver(screenOff, new IntentFilter(Intent.ACTION_SCREEN_OFF));
        showButton();
        barButton = new AccessibilityButtonController.AccessibilityButtonCallback() {
            @Override public void onClicked(AccessibilityButtonController c) { openMenu(); }
        };
        getAccessibilityButtonController().registerAccessibilityButtonCallback(barButton);
    }

    @Override public boolean onUnbind(Intent i) {
        if (on == this) {
            allOff();
            closeMenu();
            drop(button);
            button = null;
            unregisterReceiver(screenOff);
            on = null;
        }
        return super.onUnbind(i);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) { }
    @Override public void onInterrupt() { }

    @Override public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        if (button != null) showButton();
    }

    // ---------- Windows ----------

    private int dp(float v) { return Look.dp(this, v); }

    private WindowManager.LayoutParams window(int w, int h, int extraFlags) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(w, h,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED | extraFlags, PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.LEFT;
        if (Build.VERSION.SDK_INT >= 30) {
            p.setFitInsetsTypes(0);
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        } else if (Build.VERSION.SDK_INT >= 28) {
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        return p;
    }

    private static final int THROUGH = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;

    private void drop(View v) {
        if (v == null) return;
        try { wm.removeViewImmediate(v); } catch (IllegalArgumentException gone) { }
    }

    private int system(String name, String type, int fallback) {
        int id = getResources().getIdentifier(name, type, "android");
        if (id == 0) return fallback;
        return type.equals("dimen") ? getResources().getDimensionPixelSize(id) : getResources().getInteger(id);
    }

    // ---------- The bottom-bar button ----------

    private void showButton() {
        drop(button);
        boolean gestures = system("config_navBarInteractionMode", "integer", 0) == 2;
        int bar = system("navigation_bar_height", "dimen", dp(48));
        DisplayMetrics m = new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(m);
        int size = dp(48);
        TextView dot = Look.text(this, "M", 15, MainActivity.BG);
        dot.setGravity(Gravity.CENTER);
        dot.setTypeface(Typeface.DEFAULT_BOLD);
        dot.setBackground(Look.round(MainActivity.ACCENT, dp(11)));
        FrameLayout f = new FrameLayout(this);
        f.addView(dot, new FrameLayout.LayoutParams(dp(32), dp(32), Gravity.CENTER));
        f.setContentDescription("Mods menu");
        buttonAt = window(size, size, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        buttonAt.x = Math.round(Mods.prefs(this).getFloat("x", .97f) * (m.widthPixels - size));
        // With swipe navigation the very bottom belongs to Android, so sit just above it.
        buttonAt.y = m.heightPixels - (gestures ? bar + size : Math.max(size, (bar + size) / 2));
        f.setOnTouchListener(new Drag(m.widthPixels - size));
        f.setOnClickListener(v -> openMenu());
        button = f;
        if (menu != null) f.setVisibility(View.GONE);
        wm.addView(f, buttonAt);
    }

    private final class Drag implements View.OnTouchListener {
        private final int max;
        private float x, y;
        private int startX;
        private boolean moving, used;
        private final Runnable hold = () -> {
            moving = true;
            if (button != null) button.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        };

        Drag(int max) { this.max = max; }

        @Override public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    x = e.getRawX(); y = e.getRawY(); startX = buttonAt.x;
                    moving = used = false;
                    ui.postDelayed(hold, 400);
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (moving) {
                        buttonAt.x = Math.max(0, Math.min(max, startX + Math.round(e.getRawX() - x)));
                        wm.updateViewLayout(v, buttonAt);
                    } else if (!used && y - e.getRawY() > dp(20)) {
                        used = true;
                        ui.removeCallbacks(hold);
                        openMenu();
                    }
                    break;
                case MotionEvent.ACTION_UP:
                    ui.removeCallbacks(hold);
                    if (moving) Mods.prefs(ModService.this).edit().putFloat("x", buttonAt.x / (float) Math.max(1, max)).apply();
                    else if (!used) v.performClick();
                    break;
                case MotionEvent.ACTION_CANCEL:
                    ui.removeCallbacks(hold);
            }
            return true;
        }
    }

    // ---------- The menu ----------

    void openMenu() {
        if (menu != null) return;
        if (((KeyguardManager) getSystemService(KEYGUARD_SERVICE)).isKeyguardLocked()) return;
        stopPhysics();
        FrameLayout back = new FrameLayout(this) {
            @Override public boolean dispatchKeyEvent(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    if (e.getAction() == KeyEvent.ACTION_UP) closeMenu();
                    return true;
                }
                return super.dispatchKeyEvent(e);
            }
        };
        back.setBackgroundColor(0x99000000);
        back.setOnClickListener(v -> closeMenu());
        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setClickable(true);
        android.graphics.drawable.GradientDrawable g = Look.round(MainActivity.BG, 0);
        float r = dp(28);
        g.setCornerRadii(new float[] {r, r, r, r, 0, 0, 0, 0});
        sheet.setBackground(g);
        sheet.setPadding(dp(14), dp(10), dp(14), dp(12) + system("navigation_bar_height", "dimen", dp(48)));
        View grip = new View(this);
        grip.setBackground(Look.round(0xFF3A5157, dp(2)));
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(dp(40), dp(4));
        gp.gravity = Gravity.CENTER_HORIZONTAL;
        gp.bottomMargin = dp(8);
        sheet.addView(grip, gp);
        sheet.addView(new ModPanel(this, false, () -> { }), new LinearLayout.LayoutParams(-1, -2));
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(sheet);
        DisplayMetrics m = new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(m);
        back.addView(scroll, new FrameLayout.LayoutParams(Math.min(m.widthPixels, dp(480)), -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        menu = back;
        if (button != null) button.setVisibility(View.GONE);
        wm.addView(back, window(-1, -1, 0));
        scroll.setTranslationY(dp(420));
        scroll.animate().translationY(0).setDuration(230).start();
    }

    private void closeMenu() {
        drop(menu);
        menu = null;
        if (button != null) button.setVisibility(View.VISIBLE);
    }

    /** Newer windows sit on top, so put the button back above a mod that was just added. */
    private void raise() {
        if (button != null) { drop(button); wm.addView(button, buttonAt); }
    }

    // ---------- Mods ----------

    boolean isOn(Mods m) {
        if (m == Mods.TORCH) return torchArmed;
        if (m == Mods.BIGTEXT) return Mods.prefs(this).contains("textWas");
        return running.containsKey(m);
    }

    void toggle(Mods m) {
        try {
            if (m == Mods.SHOT) shot();
            else if (m == Mods.WALLPAPER) wallpaper();
            else if (m == Mods.BIGTEXT) bigText(!isOn(m));
            else if (m == Mods.TORCH) torch(!torchArmed);
            else if (running.containsKey(m)) drop(running.remove(m));
            else start(m);
        } catch (Exception e) {
            say("That mod doesn't work on this phone");
        }
    }

    void allOff() {
        for (View v : running.values()) drop(v);
        running.clear();
        torch(false);
        if (isOn(Mods.BIGTEXT)) bigText(false);
    }

    private void start(Mods m) {
        View v;
        WindowManager.LayoutParams p = window(-1, -1, THROUGH);
        if (m.physics()) {
            closeMenu();
            stopPhysics();
            performGlobalAction(GLOBAL_ACTION_HOME);
            v = new Physics(this, m, this::stopPhysics);
            p = window(-1, -1, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else if (m == Mods.FLIP || m == Mods.ROTATE) {
            drop(running.remove(m == Mods.FLIP ? Mods.ROTATE : Mods.FLIP));
            v = new View(this);
            p = window(1, 1, THROUGH);
            p.screenOrientation = m == Mods.FLIP ? ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT
                    : ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR;
        } else if (m == Mods.AWAKE) {
            v = new View(this);
            p = window(1, 1, THROUGH | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else if (m == Mods.STATS) {
            v = stats();
            p = window(-2, -2, THROUGH);
            p.gravity = Gravity.TOP | Gravity.RIGHT;
            p.x = dp(12);
            p.y = system("status_bar_height", "dimen", dp(28)) + dp(8);
        } else {
            v = new Effect(this, m);
        }
        wm.addView(v, p);
        running.put(m, v);
        if (!m.physics()) raise();
    }

    private void stopPhysics() {
        for (Mods m : Mods.values()) if (m.physics()) drop(running.remove(m));
    }

    private View stats() {
        TextView t = Look.text(this, "", 12, 0xFFEEF4F2);
        t.setTypeface(Typeface.MONOSPACE);
        t.setPadding(dp(10), dp(6), dp(10), dp(6));
        t.setBackground(Look.round(0xD00F181B, dp(10)));
        Runnable tick = new Runnable() {
            @Override public void run() {
                if (running.get(Mods.STATS) != t && t.getText().length() > 0) return;
                Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
                ((ActivityManager) getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(m);
                String s = "Memory   " + Math.round(100 - 100.0 * m.availMem / m.totalMem) + "% used";
                if (b != null) s = "Battery  " + b.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) + "%\nTemp     "
                        + b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f + "°C\n" + s;
                t.setText(s);
                ui.postDelayed(this, 2000);
            }
        };
        tick.run();
        return t;
    }

    private void bigText(boolean big) {
        if (!Settings.System.canWrite(this)) {
            say("Allow Change system settings in Phone Control first");
            return;
        }
        if (big) {
            float was = Settings.System.getFloat(getContentResolver(), Settings.System.FONT_SCALE, 1f);
            Mods.prefs(this).edit().putFloat("textWas", was).apply();
            Settings.System.putFloat(getContentResolver(), Settings.System.FONT_SCALE, 1.5f);
        } else {
            Settings.System.putFloat(getContentResolver(), Settings.System.FONT_SCALE, Mods.prefs(this).getFloat("textWas", 1f));
            Mods.prefs(this).edit().remove("textWas").apply();
        }
    }

    private void shot() {
        if (Build.VERSION.SDK_INT < 28) { say("Needs Android 9 or newer"); return; }
        closeMenu();
        ui.postDelayed(() -> performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT), 500);
    }

    private void wallpaper() {
        long now = SystemClock.elapsedRealtime();
        if (now - wallpaperAsk > 5000) {
            wallpaperAsk = now;
            say("This replaces your home wallpaper. Tap again to do it.");
            return;
        }
        wallpaperAsk = 0;
        DisplayMetrics m = new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(m);
        int w = Math.min(m.widthPixels, m.heightPixels), h = Math.max(m.widthPixels, m.heightPixels);
        new Thread(() -> {
            String result = "New wallpaper set";
            try { WallpaperManager.getInstance(this).setBitmap(paintWallpaper(w, h), null, true, WallpaperManager.FLAG_SYSTEM); }
            catch (Exception | OutOfMemoryError e) { result = "Couldn't set the wallpaper"; }
            String r = result;
            ui.post(() -> say(r));
        }).start();
    }

    /** Layered hills under a sun, in colours picked at random each time. */
    private static Bitmap paintWallpaper(int w, int h) {
        Random r = new Random();
        float hue = r.nextInt(360);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        c.drawColor(Color.HSVToColor(new float[] {hue, .28f, .95f}));
        p.setColor(Color.HSVToColor(new float[] {(hue + 35) % 360, .5f, 1f}));
        c.drawCircle(w * (.25f + r.nextFloat() * .5f), h * .34f, w * .17f, p);
        for (int i = 0; i < 6; i++) {
            float base = h * (.42f + i * .095f), a = r.nextFloat() * 6, k = 1.2f + r.nextFloat() * 1.6f, amp = h * (.02f + r.nextFloat() * .035f);
            android.graphics.Path q = new android.graphics.Path();
            q.moveTo(0, h);
            for (int x = 0; x <= w; x += 6)
                q.lineTo(x, base + amp * (float) (Math.sin(a + k * 6.28 * x / w) + .4 * Math.sin(a * 3 + k * 14 * x / w)));
            q.lineTo(w + 6, h);
            q.close();
            p.setColor(Color.HSVToColor(new float[] {(hue + i * 7) % 360, .35f + i * .09f, .82f - i * .125f}));
            c.drawPath(q, p);
        }
        return b;
    }

    // ---------- Shake for torch ----------

    private final CameraManager.TorchCallback torchState = new CameraManager.TorchCallback() {
        @Override public void onTorchModeChanged(String id, boolean lit) { if (id.equals(torchId)) torchLit = lit; }
    };

    private void torch(boolean arm) {
        if (arm == torchArmed) return;
        CameraManager cam = (CameraManager) getSystemService(CAMERA_SERVICE);
        SensorManager sm = (SensorManager) getSystemService(SENSOR_SERVICE);
        try {
            if (arm) {
                torchId = null;
                for (String id : cam.getCameraIdList()) {
                    CameraCharacteristics ch = cam.getCameraCharacteristics(id);
                    if (Boolean.TRUE.equals(ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE))) { torchId = id; break; }
                }
                Sensor s = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
                if (torchId == null || s == null) { say("This phone has no torch or motion sensor"); return; }
                cam.registerTorchCallback(torchState, ui);
                sm.registerListener(this, s, SensorManager.SENSOR_DELAY_UI);
                say("Shake the phone twice to switch the torch");
            } else {
                sm.unregisterListener(this);
                cam.unregisterTorchCallback(torchState);
                if (torchLit) cam.setTorchMode(torchId, false);
                torchLit = false;
            }
            torchArmed = arm;
        } catch (Exception e) {
            say("The torch isn't available right now");
        }
    }

    @Override public void onSensorChanged(SensorEvent e) {
        float[] v = e.values;
        if (Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]) < 24) return;
        long now = SystemClock.elapsedRealtime();
        if (now - torchAt < 1000 || now - shakeAt < 120) return;
        shakes = now - shakeAt < 700 ? shakes + 1 : 1;
        shakeAt = now;
        if (shakes < 2) return;
        shakes = 0;
        torchAt = now;
        try { ((CameraManager) getSystemService(CAMERA_SERVICE)).setTorchMode(torchId, !torchLit); }
        catch (Exception busy) { say("The camera is using the torch"); }
    }

    @Override public void onAccuracyChanged(Sensor s, int a) { }

    private void say(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }
}
