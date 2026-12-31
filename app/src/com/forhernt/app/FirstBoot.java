package com.forhernt.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** What the user chose for the first Windows start: trimming and wallpaper. */
final class FirstBoot {
    static final String OPTIMIZE = "firstboot.optimize";
    static final String BLOAT = "firstboot.bloat";
    static final String SERVICES = "firstboot.services";
    static final String VISUALS = "firstboot.visuals";
    static final String WALLPAPER = "firstboot.wallpaper";
    static final String NATIVENT = "nativent";
    static final String WINDOWS = "windows";

    private FirstBoot() { }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences("app", Context.MODE_PRIVATE);
    }

    static boolean optimize(Context ctx) {
        return prefs(ctx).getBoolean(OPTIMIZE, true);
    }

    static boolean bloat(Context ctx) {
        return prefs(ctx).getBoolean(BLOAT, true);
    }

    static boolean services(Context ctx) {
        return prefs(ctx).getBoolean(SERVICES, true);
    }

    static boolean visuals(Context ctx) {
        return prefs(ctx).getBoolean(VISUALS, true);
    }

    static String wallpaper(Context ctx) {
        String chosen = prefs(ctx).getString(WALLPAPER, NATIVENT);
        return WINDOWS.equals(chosen) ? WINDOWS : NATIVENT;
    }

    static void save(Context ctx, boolean optimize, boolean bloat, boolean services, boolean visuals, String wallpaper) {
        prefs(ctx).edit()
                .putBoolean(OPTIMIZE, optimize)
                .putBoolean(BLOAT, bloat)
                .putBoolean(SERVICES, services)
                .putBoolean(VISUALS, visuals)
                .putString(WALLPAPER, WINDOWS.equals(wallpaper) ? WINDOWS : NATIVENT)
                .apply();
    }

    /** Writes setup.ini into the Windows root; firstboot.bat reads it once on the first start. */
    static void write(Context ctx, File root) {
        if (!root.isDirectory()) return;
        File dir = new File(root, "ProgramData/NativeNT");
        if (!dir.isDirectory() && !dir.mkdirs()) return;
        String text = "optimize=" + bit(optimize(ctx)) + "\n"
                + "bloat=" + bit(bloat(ctx)) + "\n"
                + "services=" + bit(services(ctx)) + "\n"
                + "visuals=" + bit(visuals(ctx)) + "\n"
                + "wallpaper=" + wallpaper(ctx) + "\n";
        try {
            Files.write(new File(dir, "setup.ini").toPath(), text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
        }
    }

    private static int bit(boolean on) {
        return on ? 1 : 0;
    }
}
