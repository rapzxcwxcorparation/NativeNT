package com.forhernt.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** What the user chose for the first Windows start: trimming, wallpaper and Tiny11 programs, with their install progress. */
final class FirstBoot {
    static final String OPTIMIZE = "firstboot.optimize";
    static final String BLOAT = "firstboot.bloat";
    static final String SERVICES = "firstboot.services";
    static final String VISUALS = "firstboot.visuals";
    static final String WALLPAPER = "firstboot.wallpaper";
    static final String PROGRAMS = "firstboot.programs";
    static final String NATIVENT = "nativent";
    static final String WINDOWS = "windows";
    /** The 15 wallpapers offered in setup: NativeNT, 13 more monochrome designs, Windows 11 default. */
    static final String[] WALLPAPERS = {"nativent", "w02", "w03", "w04", "w05", "w06", "w07",
            "w08", "w09", "w10", "w11", "w12", "w13", "w14", "windows"};
    static final String[] ALL_PROGRAMS = {"libreoffice", "chrome", "7zip", "vlc", "notepadpp", "everything"};
    static final String DEFAULT_PROGRAMS = "libreoffice,chrome,7zip";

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
        for (String id : WALLPAPERS) if (id.equals(chosen)) return id;
        return NATIVENT;
    }

    /** Programs for Tiny11 to install on the first Windows start, as comma-separated ids; empty for a stock image. */
    static String programs(Context ctx) {
        if (!WindowsImage.TINY.equals(prefs(ctx).getString("windows image", ""))) return "";
        return cleanPrograms(prefs(ctx).getString(PROGRAMS, DEFAULT_PROGRAMS));
    }

    static boolean hasProgram(Context ctx, String id) {
        for (String one : programs(ctx).split(",")) if (one.equals(id)) return true;
        return false;
    }

    static void savePrograms(Context ctx, String programs) {
        prefs(ctx).edit().putString(PROGRAMS, cleanPrograms(programs)).apply();
    }

    private static String cleanPrograms(String raw) {
        if (raw == null) return "";
        StringBuilder kept = new StringBuilder();
        for (String id : ALL_PROGRAMS) {
            for (String part : raw.split(",")) {
                if (!id.equals(part.trim())) continue;
                if (kept.length() > 0) kept.append(',');
                kept.append(id);
                break;
            }
        }
        return kept.toString();
    }

    static void save(Context ctx, boolean optimize, boolean bloat, boolean services, boolean visuals, String wallpaper) {
        String chosen = NATIVENT;
        for (String id : WALLPAPERS) if (id.equals(wallpaper)) chosen = id;
        prefs(ctx).edit()
                .putBoolean(OPTIMIZE, optimize)
                .putBoolean(BLOAT, bloat)
                .putBoolean(SERVICES, services)
                .putBoolean(VISUALS, visuals)
                .putString(WALLPAPER, chosen)
                .apply();
    }

    /** What the first-start program installer is doing, as its progress file says: active while it installs, with the line to show. */
    static final class Install {
        final boolean active;
        final String message;

        Install(boolean active, String message) {
            this.active = active;
            this.message = message;
        }
    }

    private static final Install IDLE = new Install(false, null);

    /** Reads ProgramData/NativeNT/programs.status, written by the shell and firstboot-programs.ps1 before the desktop opens. */
    static Install install(Context ctx, File root) {
        String text;
        try {
            text = new String(Files.readAllBytes(new File(root, "ProgramData/NativeNT/programs.status").toPath()),
                    StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            return IDLE;
        }
        String state = "", program = "";
        int index = 0, total = 0;
        for (String line : text.split("\n")) {
            int at = line.indexOf('=');
            if (at <= 0) continue;
            String key = line.substring(0, at).trim(), value = line.substring(at + 1).trim();
            if (key.equals("state")) state = value;
            else if (key.equals("program")) program = value;
            else if (key.equals("index")) index = number(value);
            else if (key.equals("total")) total = number(value);
        }
        if (ctx == null) return new Install(active(state), null);
        switch (state) {
            case "starting":
                return new Install(true, ctx.getString(R.string.start_prepare));
            case "download":
                return new Install(true, ctx.getString(R.string.start_download, programName(program), index, total));
            case "verify":
                return new Install(true, ctx.getString(R.string.start_verify, programName(program), index, total));
            case "install":
                return new Install(true, ctx.getString(R.string.start_install, programName(program), index, total));
            default:
                return IDLE;
        }
    }

    static boolean installing(File root) {
        return install(null, root).active;
    }

    private static boolean active(String state) {
        return state.equals("starting") || state.equals("download") || state.equals("verify") || state.equals("install");
    }

    private static int number(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String programName(String id) {
        switch (id) {
            case "libreoffice": return "LibreOffice";
            case "chrome": return "Google Chrome";
            case "7zip": return "7-Zip";
            case "vlc": return "VLC";
            case "notepadpp": return "Notepad++";
            case "everything": return "Everything";
            default: return id;
        }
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
                + "wallpaper=" + wallpaper(ctx) + "\n"
                + "programs=" + programs(ctx) + "\n";
        try {
            Files.write(new File(dir, "setup.ini").toPath(), text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
        }
    }

    private static int bit(boolean on) {
        return on ? 1 : 0;
    }
}
