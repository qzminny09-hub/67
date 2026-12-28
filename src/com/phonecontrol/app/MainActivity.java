package com.phonecontrol.app;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.WallpaperManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.DateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    static final int BG = Color.rgb(15, 24, 27), CARD = Color.rgb(27, 41, 45);
    static final int INK = Color.rgb(238, 244, 242), DIM = Color.rgb(157, 176, 172), ACCENT = Color.rgb(90, 209, 179);

    interface Job<T> { T run() throws Exception; }
    interface Done<T> { void accept(T value); }
    interface Act { void run() throws Exception; }

    static final class Row {
        final String title, sub;
        final Runnable tap, hold;
        Row(String title, String sub, Runnable tap, Runnable hold) {
            this.title = title; this.sub = sub; this.tap = tap; this.hold = hold;
        }
    }

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ArrayDeque<Runnable> stack = new ArrayDeque<>();
    private int page;
    private boolean refreshOnResume, unsaved, first = true;
    private File clip;
    private boolean cut;
    private String appFilter = "", keyFilter = "";
    private Shell shell;

    // ---------- Navigation ----------

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        go(this::home);
    }

    @Override protected void onResume() {
        super.onResume();
        if (!first && refreshOnResume) refresh();
        first = false;
    }

    @Override protected void onDestroy() {
        if (shell != null) shell.stop();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (unsaved) {
            confirm("Discard changes?", "This file has changes you haven't saved.", "Discard", () -> {
                unsaved = false;
                onBackPressed();
            });
        } else if (stack.size() > 1) {
            stack.pop();
            refresh();
        } else {
            super.onBackPressed();
        }
    }

    private void go(Runnable screen) { stack.push(screen); screen.run(); }
    private void refresh() { stack.peek().run(); }

    // ---------- Home and access ----------

    private int tab;
    private boolean modsOpen;

    private void home() {
        if (tab == 1) { mods(); return; }
        LinearLayout b = scrollPage("Phone Control", true);
        label(b, "ACCESS");
        access(b, "All files", hasFiles(), this::askFiles);
        access(b, "Change system settings", Settings.System.canWrite(this), this::askSettings);
        access(b, "Protected settings (needs a computer once)", hasSecure(), this::secureHelp);
        label(b, "TOOLS");
        card(b, "Files", "Browse, edit, copy, move, rename and delete", () -> go(this::places));
        card(b, "Quick settings", "Brightness, volume, text size, rotation", () -> go(this::quick));
        card(b, "Apps", "Open, uninstall, disable or save an APK", () -> go(this::apps));
        card(b, "Settings editor", "Every stored system setting, by name", () -> go(this::tables));
        card(b, "Terminal", "Run commands, with root if your phone has it", () -> go(this::terminal));
        card(b, "Device info", "Model, storage and memory", () -> go(this::info));
    }

    private void mods() {
        LinearLayout b = scrollPage("Mods", true);
        if (ModService.on == null) {
            card(b, "1.  Turn on the Mods button", "Opens Accessibility. Pick Phone Control Mods, then switch it on. "
                    + "It draws over the screen but can't read it.", () -> open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
            card(b, "2.  Only if the switch is blocked", "Opens App info. Tap the three dots, then Allow restricted settings, "
                    + "and try step 1 again.", () -> open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, self())));
        } else {
            note(b, "The button is in your bottom bar. Tap it or swipe up on it. Hold and drag to move it along.");
        }
        ModPanel p = new ModPanel(this, modsOpen, () -> { modsOpen = true; refresh(); });
        b.addView(p, new LinearLayout.LayoutParams(-1, -2));
        if (modsOpen) {
            label(b, "PASSCODE");
            card(b, "Change passcode", "4 digits", () -> ask("New 4-digit passcode", "", n -> {
                if (!n.matches("[0-9]{4}")) { toast("Use exactly 4 digits"); return; }
                Mods.prefs(this).edit().putString("code", n).apply();
                toast("Passcode changed");
            }));
        }
    }

    private void tabs(LinearLayout b) {
        LinearLayout t = new LinearLayout(this);
        t.setPadding(0, dp(8), 0, dp(8));
        String[] n = {"Tools", "Mods"};
        for (int i = 0; i < n.length; i++) {
            int at = i;
            TextView x = text(n[i], 15, tab == i ? BG : DIM);
            x.setGravity(Gravity.CENTER);
            x.setTypeface(Typeface.DEFAULT_BOLD);
            x.setBackground(Look.tap(tab == i ? ACCENT : BG, dp(24)));
            x.setSelected(tab == i);
            x.setOnClickListener(v -> { tab = at; refresh(); });
            t.addView(x, new LinearLayout.LayoutParams(0, dp(48), 1));
        }
        b.addView(t);
    }

    private void access(LinearLayout b, String name, boolean on, Runnable ask) {
        card(b, (on ? "✓  " : "○  ") + name, on ? "Allowed" : "Tap to allow", ask);
    }

    private boolean hasFiles() {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        return checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean hasSecure() {
        return checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED;
    }

    private void askFiles() {
        if (Build.VERSION.SDK_INT < 30) {
            requestPermissions(new String[] {Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    Manifest.permission.READ_EXTERNAL_STORAGE}, 1);
            return;
        }
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, self()));
        } catch (Exception e) {
            open(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
        }
    }

    private void askSettings() { open(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, self())); }
    private Uri self() { return Uri.parse("package:" + getPackageName()); }

    @Override public void onRequestPermissionsResult(int code, String[] names, int[] results) { refresh(); }

    private void secureHelp() {
        String cmd = "pm grant " + getPackageName() + " " + Manifest.permission.WRITE_SECURE_SETTINGS;
        new AlertDialog.Builder(this).setTitle("Protected settings")
                .setMessage("Android has no switch for this one. With USB debugging on and the phone plugged into a "
                        + "computer that has adb, run:\n\nadb shell " + cmd
                        + "\n\nIf your phone is rooted, you can do it here instead.")
                .setPositiveButton("Copy command", (d, w) -> copyText("adb shell " + cmd))
                .setNeutralButton("Use root", (d, w) -> root(cmd))
                .setNegativeButton("Close", null).show();
    }

    // ---------- Files ----------

    private void places() {
        LinearLayout b = scrollPage("Files", true);
        if (!hasFiles()) card(b, "Allow file access", "Needed to see and edit your files", this::askFiles);
        File main = Environment.getExternalStorageDirectory();
        card(b, "Internal storage", main.getPath(), () -> go(() -> files(main)));
        for (File f : getExternalFilesDirs(null)) {
            if (f == null) continue;
            int i = f.getPath().indexOf("/Android/");
            if (i <= 0) continue;
            File vol = new File(f.getPath().substring(0, i));
            if (!vol.equals(main)) card(b, "SD card or USB", vol.getPath(), () -> go(() -> files(vol)));
        }
        card(b, "System root", "/  (mostly locked by Android)", () -> go(() -> files(new File("/"))));
    }

    private void files(File dir) {
        LinearLayout b = page(dir.getName().isEmpty() ? "/" : dir.getName(), false);
        note(b, dir.getPath() + "\nHold a folder for its options.");
        LinearLayout bar = bar(b);
        button(bar, "New folder", () -> ask("New folder", "", n -> attempt(() -> {
            if (!new File(dir, FileOps.checkName(n)).mkdir()) throw new IOException("Can't create that folder");
            refresh();
        })));
        button(bar, "New file", () -> ask("New file", "", n -> attempt(() -> {
            if (!new File(dir, FileOps.checkName(n)).createNewFile()) throw new IOException("That file already exists");
            refresh();
        })));
        if (clip != null) button(bar, cut ? "Move here" : "Paste here", () -> paste(dir));
        ListView list = list(b);
        background(() -> {
            File[] all = dir.listFiles();
            if (all == null) throw new IOException("Android doesn't let this app read this folder");
            Arrays.sort(all, (x, y) -> x.isDirectory() != y.isDirectory() ? (x.isDirectory() ? -1 : 1)
                    : x.getName().compareToIgnoreCase(y.getName()));
            DateFormat df = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT);
            List<Row> rows = new ArrayList<>();
            for (File f : all) {
                boolean d = f.isDirectory();
                rows.add(new Row((d ? "📁  " : "📄  ") + f.getName(),
                        (d ? "" : FileOps.size(f.length()) + "  ·  ") + df.format(new Date(f.lastModified())),
                        d ? () -> go(() -> files(f)) : () -> fileMenu(f), () -> fileMenu(f)));
            }
            return rows;
        }, rows -> fill(list, rows));
    }

    private void fileMenu(File f) {
        List<String> names = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        if (f.isFile()) {
            String mime = ShareProvider.mime(f.getName());
            names.add("Open with another app"); acts.add(() -> send(f, Intent.ACTION_VIEW, mime));
            names.add("Edit as text"); acts.add(() -> openEditor(f));
            names.add("Share"); acts.add(() -> send(f, Intent.ACTION_SEND, mime));
            if (mime.startsWith("image/")) { names.add("Set as wallpaper"); acts.add(() -> wallpaper(f)); }
        }
        names.add("Copy"); acts.add(() -> { clip = f; cut = false; refresh(); toast("Open the destination, then tap Paste here"); });
        names.add("Move"); acts.add(() -> { clip = f; cut = true; refresh(); toast("Open the destination, then tap Move here"); });
        names.add("Rename"); acts.add(() -> ask("Rename", f.getName(), n -> attempt(() -> {
            String to = FileOps.checkName(n);
            if (to.equals(f.getName())) return;
            FileOps.move(f, new File(f.getParentFile(), to));
            refresh();
        })));
        names.add("Copy path"); acts.add(() -> copyText(f.getPath()));
        names.add("Delete"); acts.add(() -> confirm("Delete " + f.getName() + "?",
                (f.isDirectory() ? "The folder and everything in it" : "This file")
                        + " will be deleted for good. There is no recycle bin.", "Delete", () -> {
                    toast("Deleting…");
                    work(() -> { FileOps.delete(f); return null; }, "Deleted");
                }));
        menu(f.getName(), names, acts);
    }

    private void paste(File dir) {
        File from = clip;
        boolean move = cut;
        clip = null;
        toast(move ? "Moving…" : "Copying…");
        work(() -> {
            File to = new File(dir, from.getName());
            if (move) FileOps.move(from, to); else FileOps.copy(from, to);
            return null;
        }, move ? "Moved" : "Copied");
        refresh();
    }

    private void send(File f, String action, String mime) {
        Uri u = ShareProvider.uriFor(f);
        Intent i = new Intent(action);
        if (Intent.ACTION_SEND.equals(action)) i.setType(mime).putExtra(Intent.EXTRA_STREAM, u);
        else i.setDataAndType(u, mime);
        i.setClipData(ClipData.newRawUri(f.getName(), u));
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        open(Intent.createChooser(i, f.getName()));
    }

    private void wallpaper(File f) {
        work(() -> {
            try (InputStream in = new FileInputStream(f)) { WallpaperManager.getInstance(this).setStream(in); }
            return null;
        }, "Wallpaper set");
    }

    private void openEditor(File f) {
        background(() -> {
            String s = FileOps.readText(f);
            if (s == null) throw new IOException("This isn't a plain text file, so editing it here would damage it");
            return s;
        }, s -> go(() -> editor(f, s)));
    }

    private void editor(File f, String text) {
        LinearLayout b = page(f.getName(), false);
        reloadable = false; // a reload would put the old text back
        EditText e = new EditText(this);
        e.setSaveEnabled(false);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setText(text);
        e.setTextColor(INK);
        e.setTextSize(14);
        e.setTypeface(Typeface.MONOSPACE);
        e.setGravity(Gravity.TOP);
        e.setBackgroundColor(CARD);
        e.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout bar = bar(b);
        button(bar, "Save", () -> attempt(() -> {
            FileOps.writeText(f, e.getText().toString());
            unsaved = false;
            toast("Saved");
        }));
        b.addView(e, new LinearLayout.LayoutParams(-1, 0, 1));
        onText(e, s -> unsaved = true);
    }

    // ---------- Quick settings ----------

    private void quick() {
        LinearLayout b = scrollPage("Quick settings", true);
        if (Settings.System.canWrite(this)) {
            label(b, "SCREEN");
            slider(b, "Brightness", Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128), 1, 255, v -> {
                Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE, 0);
                Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, v);
            });
            boolean rot = Settings.System.getInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0) == 1;
            card(b, "Auto-rotate", rot ? "On" : "Off", () -> attempt(() -> {
                Settings.System.putInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, rot ? 0 : 1);
                refresh();
            }));
            int ms = Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_OFF_TIMEOUT, 30000);
            card(b, "Screen turns off after", ms < 60000 ? ms / 1000 + " seconds" : ms / 60000 + " minutes", () -> {
                String[] n = {"15 seconds", "30 seconds", "1 minute", "5 minutes", "10 minutes", "30 minutes"};
                int[] v = {15000, 30000, 60000, 300000, 600000, 1800000};
                new AlertDialog.Builder(this).setTitle("Screen turns off after").setItems(n, (d, w) -> attempt(() -> {
                    Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_OFF_TIMEOUT, v[w]);
                    refresh();
                })).show();
            });
            float fs = Settings.System.getFloat(getContentResolver(), Settings.System.FONT_SCALE, 1f);
            card(b, "Text size", Math.round(fs * 100) + "%", () -> {
                String[] n = {"85%", "100%", "115%", "130%", "150%"};
                float[] v = {.85f, 1f, 1.15f, 1.3f, 1.5f};
                new AlertDialog.Builder(this).setTitle("Text size").setItems(n, (d, w) -> attempt(() -> {
                    Settings.System.putFloat(getContentResolver(), Settings.System.FONT_SCALE, v[w]);
                    refresh();
                })).show();
            });
        } else {
            card(b, "Allow changing settings", "Needed for brightness, rotation and text size", this::askSettings);
        }
        label(b, "VOLUME");
        volume(b, "Media", AudioManager.STREAM_MUSIC);
        volume(b, "Ringtone", AudioManager.STREAM_RING);
        volume(b, "Notifications", AudioManager.STREAM_NOTIFICATION);
        volume(b, "Alarm", AudioManager.STREAM_ALARM);
        label(b, "ANDROID SCREENS");
        String[][] s = {{"Wi-Fi", Settings.ACTION_WIFI_SETTINGS}, {"Bluetooth", Settings.ACTION_BLUETOOTH_SETTINGS},
                {"Display", Settings.ACTION_DISPLAY_SETTINGS}, {"Sound", Settings.ACTION_SOUND_SETTINGS},
                {"Default apps", Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS},
                {"Developer options", Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS}, {"All settings", Settings.ACTION_SETTINGS}};
        for (String[] x : s) card(b, x[0], "Open", () -> open(new Intent(x[1])));
    }

    private void volume(LinearLayout b, String name, int stream) {
        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        slider(b, name, am.getStreamVolume(stream), 0, am.getStreamMaxVolume(stream), v -> am.setStreamVolume(stream, v, 0));
    }

    private void slider(LinearLayout b, String name, int value, int min, int max, Done<Integer> set) {
        TextView t = text(name, 16, INK);
        t.setPadding(0, dp(10), 0, 0);
        b.addView(t);
        SeekBar s = new SeekBar(this);
        s.setContentDescription(name);
        s.setMax(max - min);
        s.setProgress(value - min);
        s.setPadding(dp(16), dp(12), dp(16), dp(12));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar x, int p, boolean user) {
                if (user) attempt(() -> set.accept(p + min));
            }
            @Override public void onStartTrackingTouch(SeekBar x) { }
            @Override public void onStopTrackingTouch(SeekBar x) { }
        });
        b.addView(s, new LinearLayout.LayoutParams(-1, -2));
    }

    // ---------- Apps ----------

    private void apps() {
        LinearLayout b = page("Apps", true);
        EditText q = search(b, "Search apps", appFilter);
        ListView list = list(b);
        PackageManager pm = getPackageManager();
        background(() -> {
            List<String[]> out = new ArrayList<>();
            for (ApplicationInfo a : pm.getInstalledApplications(0))
                out.add(new String[] {String.valueOf(a.loadLabel(pm)), a.packageName,
                        ((a.flags & ApplicationInfo.FLAG_SYSTEM) != 0 ? "System app" : "Installed by you") + (a.enabled ? "" : ", disabled")});
            Collections.sort(out, (x, y) -> x[0].compareToIgnoreCase(y[0]));
            return out;
        }, all -> {
            Done<String> show = f -> {
                appFilter = f;
                List<Row> rows = new ArrayList<>();
                for (String[] a : all)
                    if (has(a[0], f) || has(a[1], f))
                        rows.add(new Row(a[0], a[1] + "\n" + a[2], () -> appMenu(a[0], a[1]), null));
                fill(list, rows);
            };
            show.accept(q.getText().toString());
            onText(q, show);
        });
    }

    private void appMenu(String name, String pkg) {
        List<String> n = new ArrayList<>();
        List<Runnable> a = new ArrayList<>();
        Uri u = Uri.parse("package:" + pkg);
        Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
        if (launch != null) { n.add("Open"); a.add(() -> open(launch)); }
        n.add("App info, permissions and force stop"); a.add(() -> open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, u)));
        n.add("Uninstall"); a.add(() -> open(new Intent(Intent.ACTION_DELETE, u)));
        n.add("Save APK to Downloads"); a.add(() -> saveApk(pkg));
        n.add("Disable (root)"); a.add(() -> confirm("Disable " + name + "?",
                "Disabling a system app that Android relies on can stop the phone from starting properly.", "Disable",
                () -> root("pm disable-user --user 0 " + Shell.quote(pkg))));
        n.add("Enable (root)"); a.add(() -> root("pm enable " + Shell.quote(pkg)));
        n.add("Copy package name"); a.add(() -> copyText(pkg));
        menu(name, n, a);
    }

    private void saveApk(String pkg) {
        toast("Saving…");
        work(() -> {
            ApplicationInfo i = getPackageManager().getApplicationInfo(pkg, 0);
            File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), pkg);
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Can't write to Downloads. Allow file access first.");
            List<String> parts = new ArrayList<>();
            parts.add(i.sourceDir);
            if (i.splitSourceDirs != null) parts.addAll(Arrays.asList(i.splitSourceDirs));
            for (String p : parts) FileOps.copy(new File(p), new File(dir, new File(p).getName()));
            return null;
        }, "Saved in Downloads/" + pkg);
    }

    // ---------- Settings editor ----------

    private void tables() {
        LinearLayout b = scrollPage("Settings editor", false);
        note(b, "Write down a value before you change it. A wrong one can make the phone misbehave.");
        card(b, "System", "Display, sound and similar", () -> openTable("system"));
        card(b, "Secure", "Needs protected settings access or root to change", () -> openTable("secure"));
        card(b, "Global", "Needs protected settings access or root to change", () -> openTable("global"));
    }

    private void openTable(String t) { keyFilter = ""; go(() -> table(t)); }

    private void table(String t) {
        LinearLayout b = page("Settings: " + t, false);
        EditText q = search(b, "Search settings", keyFilter);
        LinearLayout bar = bar(b);
        button(bar, "Add setting", () -> ask("Setting name", "", k -> {
            if (!k.trim().isEmpty()) editSetting(t, k.trim(), "");
        }));
        ListView list = list(b);
        background(() -> {
            List<String[]> out = new ArrayList<>();
            try (Cursor c = getContentResolver().query(Uri.parse("content://settings/" + t),
                    new String[] {"name", "value"}, null, null, null)) {
                while (c != null && c.moveToNext())
                    out.add(new String[] {String.valueOf(c.getString(0)), c.getString(1) == null ? "" : c.getString(1)});
            }
            Collections.sort(out, (x, y) -> x[0].compareToIgnoreCase(y[0]));
            return out;
        }, all -> {
            Done<String> show = f -> {
                keyFilter = f;
                List<Row> rows = new ArrayList<>();
                for (String[] s : all)
                    if (has(s[0], f) || has(s[1], f))
                        rows.add(new Row(s[0], s[1].length() > 200 ? s[1].substring(0, 200) + "…" : s[1],
                                () -> editSetting(t, s[0], s[1]), () -> copyText(s[0] + "=" + s[1])));
                fill(list, rows);
            };
            show.accept(q.getText().toString());
            onText(q, show);
        });
    }

    private void editSetting(String t, String key, String old) {
        ask(key, old, v -> {
            if (v.equals(old) && !old.isEmpty()) return;
            confirm("Change " + key + "?", "From: " + old + "\nTo: " + v, "Change", () -> {
                try {
                    boolean ok = t.equals("system") ? Settings.System.putString(getContentResolver(), key, v)
                            : t.equals("secure") ? Settings.Secure.putString(getContentResolver(), key, v)
                            : Settings.Global.putString(getContentResolver(), key, v);
                    if (!ok) throw new IOException("Android refused the change");
                    toast("Changed");
                    refresh();
                } catch (Exception e) {
                    confirm("Android blocked this change", String.valueOf(e.getMessage()), "Try with root",
                            () -> root("settings put " + t + " " + Shell.quote(key) + " " + Shell.quote(v)));
                }
            });
        });
    }

    // ---------- Terminal ----------

    private void terminal() {
        LinearLayout b = page("Terminal", false);
        reloadable = false;
        EditText in = field("Command, for example: getprop", "");
        b.addView(in);
        CheckBox root = new CheckBox(this);
        root.setText("Run as root (rooted phones only)");
        root.setTextColor(INK);
        b.addView(root);
        LinearLayout bar = bar(b);
        TextView out = text("", 13, INK);
        out.setTypeface(Typeface.MONOSPACE);
        out.setTextIsSelectable(true);
        button(bar, "Run", () -> {
            String cmd = in.getText().toString().trim();
            if (cmd.isEmpty()) return;
            if (shell != null) { toast("Stop the running command first"); return; }
            Shell s = new Shell();
            shell = s;
            out.setText("$ " + cmd + "\nRunning…");
            boolean su = root.isChecked();
            new Thread(() -> {
                String r;
                try {
                    Shell.Result x = s.run(cmd, su);
                    r = x.out + "\n[exit " + x.code + "]";
                } catch (Exception e) {
                    r = su ? "No root access on this phone, or it was refused." : String.valueOf(e.getMessage());
                }
                String text = "$ " + cmd + "\n" + r;
                ui.post(() -> { shell = null; out.setText(text); });
            }).start();
        });
        button(bar, "Stop", () -> { if (shell != null) shell.stop(); });
        button(bar, "Copy output", () -> copyText(out.getText().toString()));
        ScrollView sv = new ScrollView(this);
        sv.addView(out);
        b.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    private void root(String cmd) {
        toast("Asking for root…");
        work(() -> {
            Shell.Result r;
            try { r = new Shell().run(cmd, true); }
            catch (IOException e) { throw new IOException("This phone isn't rooted, so this can't be done"); }
            if (r.code != 0) throw new IOException(r.out.trim().isEmpty() ? "Root access was refused" : r.out.trim());
            return null;
        }, "Done");
    }

    // ---------- Device info ----------

    private void info() {
        LinearLayout b = scrollPage("Device info", true);
        StatFs s = new StatFs(Environment.getDataDirectory().getPath());
        ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
        ((ActivityManager) getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(m);
        String[][] r = {{"Model", Build.MANUFACTURER + " " + Build.MODEL},
                {"Android", Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")"},
                {"Security patch", Build.VERSION.SECURITY_PATCH}, {"Build", Build.DISPLAY},
                {"Processor type", Build.SUPPORTED_ABIS[0]},
                {"Storage free", FileOps.size(s.getAvailableBytes()) + " of " + FileOps.size(s.getTotalBytes())},
                {"Memory free", FileOps.size(m.availMem) + " of " + FileOps.size(m.totalMem)}};
        for (String[] x : r) card(b, x[0], x[1], () -> copyText(x[1]));
    }

    // ---------- Helpers ----------

    private <T> void background(Job<T> job, Done<T> done) {
        int at = page;
        new Thread(() -> {
            try {
                T v = job.run();
                ui.post(() -> { if (at == page && !isDestroyed()) done.accept(v); });
            } catch (Exception e) {
                ui.post(() -> { if (at == page) error(e); });
            }
        }).start();
    }

    /** Runs a change, reports the result wherever the user is, and reloads a list that is showing. */
    private void work(Job<Object> job, String ok) {
        new Thread(() -> {
            Exception bad = null;
            try { job.run(); } catch (Exception e) { bad = e; }
            Exception err = bad;
            ui.post(() -> {
                if (isDestroyed()) return;
                if (err == null) toast(ok); else error(err);
                if (!unsaved && reloadable) refresh();
            });
        }).start();
    }

    private boolean reloadable;

    private void attempt(Act a) { try { a.run(); } catch (Exception e) { error(e); } }
    private void open(Intent i) { try { startActivity(i); } catch (Exception e) { toast("Nothing on this phone can open that"); } }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    private void error(Exception e) {
        if (isFinishing() || isDestroyed()) return;
        new AlertDialog.Builder(this).setTitle("That didn't work")
                .setMessage(e.getMessage() == null ? e.toString() : e.getMessage()).setPositiveButton("OK", null).show();
    }

    private void confirm(String title, String msg, String yes, Runnable r) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(msg)
                .setPositiveButton(yes, (d, w) -> r.run()).setNegativeButton("Cancel", null).show();
    }

    private void ask(String title, String value, Done<String> ok) {
        EditText e = field("", value);
        new AlertDialog.Builder(this).setTitle(title).setView(e)
                .setPositiveButton("OK", (d, w) -> ok.accept(e.getText().toString())).setNegativeButton("Cancel", null).show();
    }

    private void menu(String title, List<String> names, List<Runnable> acts) {
        new AlertDialog.Builder(this).setTitle(title)
                .setItems(names.toArray(new String[0]), (d, w) -> acts.get(w).run()).show();
    }

    private void copyText(String s) {
        ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("text", s));
        toast("Copied");
    }

    private static boolean has(String s, String f) {
        return s.toLowerCase(Locale.ROOT).contains(f.trim().toLowerCase(Locale.ROOT));
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private TextView text(String s, int size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    private LinearLayout page(String title, boolean reload) {
        page++;
        refreshOnResume = reload;
        reloadable = true;
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setBackgroundColor(BG);
        b.setPadding(dp(16), dp(8), dp(16), 0);
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        if (stack.size() > 1) {
            TextView back = text("←", 26, ACCENT);
            back.setContentDescription("Back");
            back.setGravity(Gravity.CENTER);
            back.setOnClickListener(v -> onBackPressed());
            head.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        }
        TextView t = text(title, 22, INK);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setSingleLine(true);
        t.setPadding(0, dp(10), 0, dp(10));
        head.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        b.addView(head);
        setContentView(b);
        return b;
    }

    private LinearLayout scrollPage(String title, boolean reload) {
        LinearLayout b = page(title, reload);
        ScrollView s = new ScrollView(this);
        LinearLayout in = new LinearLayout(this);
        in.setOrientation(LinearLayout.VERTICAL);
        in.setPadding(0, 0, 0, dp(24));
        s.addView(in);
        b.addView(s, new LinearLayout.LayoutParams(-1, 0, 1));
        if (stack.size() == 1) tabs(b);
        return in;
    }

    private void label(LinearLayout b, String s) {
        TextView t = text(s, 12, ACCENT);
        t.setPadding(0, dp(18), 0, dp(6));
        b.addView(t);
    }

    private void note(LinearLayout b, String s) {
        TextView t = text(s, 13, DIM);
        t.setPadding(0, 0, 0, dp(8));
        b.addView(t);
    }

    private LinearLayout twoLines(String title, String sub) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(14), dp(12), dp(14), dp(12));
        c.addView(text(title, 16, INK));
        c.addView(text(sub, 13, DIM));
        return c;
    }

    private void card(LinearLayout b, String title, String sub, Runnable tap) {
        LinearLayout c = twoLines(title, sub);
        c.setBackground(Look.tap(CARD, dp(16)));
        c.setOnClickListener(v -> tap.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.bottomMargin = dp(8);
        b.addView(c, p);
    }

    private LinearLayout bar(LinearLayout b) {
        LinearLayout r = new LinearLayout(this);
        b.addView(r);
        return r;
    }

    private void button(LinearLayout bar, String s, Runnable r) {
        Button x = new Button(this);
        x.setText(s);
        x.setAllCaps(false);
        x.setTextColor(INK);
        x.setStateListAnimator(null);
        x.setBackground(Look.tap(Color.rgb(42, 63, 68), dp(24)));
        x.setOnClickListener(v -> r.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(48), 1);
        p.setMargins(dp(3), dp(4), dp(3), dp(8));
        bar.addView(x, p);
    }

    private EditText field(String hint, String value) {
        EditText e = new EditText(this);
        e.setSaveEnabled(false);
        e.setHint(hint);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setText(value);
        return e;
    }

    private EditText search(LinearLayout b, String hint, String value) {
        EditText e = field(hint, value);
        b.addView(e);
        return e;
    }

    private void onText(EditText e, Done<String> f) {
        e.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int c, int n) { }
            @Override public void onTextChanged(CharSequence s, int a, int c, int n) { }
            @Override public void afterTextChanged(Editable s) { f.accept(s.toString()); }
        });
    }

    private ListView list(LinearLayout b) {
        ListView l = new ListView(this);
        b.addView(l, new LinearLayout.LayoutParams(-1, 0, 1));
        return l;
    }

    private void fill(ListView l, List<Row> rows) {
        l.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return rows.size(); }
            @Override public Object getItem(int i) { return rows.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View old, ViewGroup parent) {
                if (old == null) return twoLines(rows.get(i).title, rows.get(i).sub);
                ((TextView) ((LinearLayout) old).getChildAt(0)).setText(rows.get(i).title);
                ((TextView) ((LinearLayout) old).getChildAt(1)).setText(rows.get(i).sub);
                return old;
            }
        });
        l.setOnItemClickListener((a, v, i, id) -> rows.get(i).tap.run());
        l.setOnItemLongClickListener((a, v, i, id) -> {
            Runnable h = rows.get(i).hold;
            if (h != null) h.run();
            return h != null;
        });
    }
}
