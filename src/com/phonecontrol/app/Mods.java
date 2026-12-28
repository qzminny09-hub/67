package com.phonecontrol.app;

import android.content.Context;
import android.content.SharedPreferences;

/** The list of mods. The order here is the order on screen. */
enum Mods {
    GRAVITY("🍎", "App gravity"), FLOAT("🪐", "Zero gravity"), HOLE("🕳️", "Black hole"), BALLS("🎾", "Ball pit"),
    SNOW("❄️", "Snow"), MATRIX("💻", "Code rain"), FIREWORKS("🎆", "Fireworks"), EDGE("🌈", "Edge glow"),
    BUGS("🐞", "Bugs"), CRACK("💥", "Cracked screen"), WARM("🌙", "Night tint"), DIM("🔅", "Extra dim"),
    FLIP("🙃", "Upside down"), ROTATE("🔄", "Rotate any app"), BIGTEXT("🔎", "Big text"), WALLPAPER("🎨", "New wallpaper"),
    TORCH("🔦", "Shake for torch"), STATS("📊", "Live stats"), AWAKE("☕", "Stay awake"), SHOT("📸", "Screenshot");

    static final String[] GROUPS = {"PHYSICS", "EFFECTS", null, "SCREEN", "TOOLS"};
    final String icon, label;

    Mods(String icon, String label) { this.icon = icon; this.label = label; }

    boolean physics() { return ordinal() < 4; }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("mods", Context.MODE_PRIVATE); }
}
