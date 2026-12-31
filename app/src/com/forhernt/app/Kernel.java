package com.forhernt.app;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.SystemClock;
import android.system.Os;
import android.system.OsConstants;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Runs the user-mode NT kernel, as a child of the app.
 *
 * pocketnt ships as lib/arm64-v8a/libpocketnt.so so that Android installs it into the
 * app's native library directory, the one place an app may execute its own files from.
 * What runs here is the session host: one desktop that every program shares, served on an
 * abstract socket that {@link Link} connects to and starts programs through.
 */
final class Kernel {
    static final String TAG = "ForHerNT";

    private final Context ctx;
    private Process proc;
    private String socket;
    private volatile boolean driveD;
    private volatile UsbOpticalBridge usbBridge;
    private volatile Integer exit;
    private String why = "?";      // the last session's last words
    static final int LOGS = 3;     // of sessions that are kept      // how the last session's process ended, null while it runs
    private volatile long began, seen;  // when it was started, and when its desktop was seen

    Kernel(Context ctx) {
        this.ctx = ctx.getApplicationContext();
    }

    File binary() {
        return new File(ctx.getApplicationInfo().nativeLibraryDir, "libpocketnt.so");
    }

    File root() {
        return new File(ctx.getFilesDir(), "rootfs");
    }

    /** Where a root is made before it takes the place of the one there. */
    File newRoot() {
        return new File(ctx.getFilesDir(), "rootfs.importing");
    }

    /** A root made on a computer, pushed here with adb. */
    File importTar() {
        return new File(ctx.getExternalFilesDir(null), "rootfs.tar");
    }

    private File oldRoot() {
        return new File(ctx.getFilesDir(), "rootfs.old");
    }

    /** Puts a new root in place. The user's own files come along from the one there was. */
    void replaceRoot(File made) throws IOException {
        if (!new File(made, "Windows/System32/ntdll.dll").isFile()) throw new IOException("ntdll.dll");
        deleteTree(oldRoot());
        if (root().exists() && !root().renameTo(oldRoot())) throw new IOException("rename " + root());
        if (!made.renameTo(root())) throw new IOException("rename " + made);
        tidy();
        updatePrograms();
        WindowsDocuments.changed(ctx);
    }

    /** Finishes what replaceRoot() began, at the next start if the app ended in between. */
    void tidy() {
        File old = oldRoot();
        if (!old.exists()) return;
        if (!installed()) {
            if (!root().exists() && !old.renameTo(root())) Log.i(TAG, "the old root is lost");
            return;
        }
        for (String name : new String[] {"Desktop", "Documents", "Downloads", "Pictures", "Music", "Videos", "Shared"}) {
            File from = new File(old, "Users/user/" + name), to = new File(root(), "Users/user/" + name);
            File[] files = from.listFiles();
            if (files == null) continue;
            to.mkdirs();
            for (File f : files) {
                File there = new File(to, f.getName());
                if (!there.exists() && !f.renameTo(there)) {
                    Log.i(TAG, "not kept: " + f);
                    return;  // the old root stays, with the files
                }
            }
        }
        new Thread(() -> deleteTree(old), "pocketnt-tidy").start();
    }

    static void deleteTree(File f) {
        if (!Files.isSymbolicLink(f.toPath())) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) deleteTree(k);
        }
        f.delete();
    }

    File log() {
        return log(0);
    }

    /** The log of the session that runs or ran last (0), or of one before it. */
    File log(int ago) {
        return new File(ctx.getFilesDir(), ago == 0 ? "pocketnt.log" : "pocketnt." + ago + ".log");
    }

    /** Begins a new log. Who comes to report a problem has often started Windows again since, so some old ones stay. */
    private void nextLog() {
        for (int i = LOGS - 1; i > 0; i--) if (log(i - 1).isFile() && !log(i - 1).renameTo(log(i))) log(i).delete();
        log().delete();
        note(Brand.NAME + " " + Updates.version(ctx) + (Gpu.unfit() ? ", without the GPU" : ""));
    }

    /** A line of the app's own in the log. */
    private void note(String what) {
        try {
            Files.write(log().toPath(), String.format(java.util.Locale.ROOT, "[app] %s, %.3f in this log: %s\n",
                    java.time.Instant.now(), SystemClock.uptimeMillis() % 10_000_000 / 1000.0, what).getBytes(java.nio.charset.StandardCharsets.UTF_8), java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (IOException e) {
            Log.i(TAG, "log: " + e);
        }
    }

    boolean installed() {
        return new File(root(), "Windows/System32/ntdll.dll").isFile();
    }

    /** Puts the app's own Windows programs, wallpaper and Office installer into the root, where they are missing or out of date. */
    void updatePrograms() {
        // The folder Android and Windows share, which C:/Users/user/Shared and the Start menu shortcut lead to.
        if (installed()) new File(root(), "Users/user/Shared").mkdirs();
        String[][] ours = {
            {"pntshell.exe", "System32/pntshell.exe"}, {"pntd3d.dll", "System32/pntd3d.dll"}, {"pntaudio.dll", "System32/pntaudio.dll"},
            {"pntd3d64.dll", "System32/pntd3d64.dll"}, {"pntaudio64.dll", "System32/pntaudio64.dll"},
            {"pntsxs.dll", "System32/pntsxs.dll"}, {"pntsxs64.dll", "System32/pntsxs64.dll"},
            {"pntui.dll", "System32/pntui.dll"}, {"pntui64.dll", "System32/pntui64.dll"},
            {"pntgl.dll", "System32/pntgl.dll"}, {"pntgl64.dll", "System32/pntgl64.dll"},
            // The phone's camera as a Windows camera: the source Windows' frame server loads and its registrar.
            {"pntcam.dll", "System32/pntcam.dll"}, {"pntcam64.dll", "System32/pntcam64.dll"}, {"pntcam.exe", "System32/pntcam.exe"},
            // Where 32-bit programs look for the same names.
            {"pntshell.exe", "SysWOW64/pntshell.exe"}, {"pntd3d32.dll", "SysWOW64/pntd3d.dll"}, {"pntaudio32.dll", "SysWOW64/pntaudio.dll"},
            {"pntsxs32.dll", "SysWOW64/pntsxs.dll"}, {"pntui32.dll", "SysWOW64/pntui.dll"}, {"pntgl32.dll", "SysWOW64/pntgl.dll"},
            {"pntcam32.dll", "SysWOW64/pntcam.dll"},
            // Monochrome desktop picture; also the fallback in shell/wallpaper.cpp.
            {"forhernt-wallpaper.jpg", "Web/Wallpaper/Windows/img0.jpg"},
            // Microsoft Office LTSC 2021 installer and the speed-up script on the desktop; their scripts live in ProgramData.
            {"office-install.bat", "Users/user/Desktop/Install Office.bat"},
            {"office-install.ps1", "ProgramData/ForHerNT/Office/install.ps1"},
            {"office-default.xml", "ProgramData/ForHerNT/Office/office-default.xml"},
            {"speedup.bat", "Users/user/Desktop/Speed Up Windows.bat"},
            {"speedup.ps1", "ProgramData/ForHerNT/speedup.ps1"},
        };
        File stamp = new File(root(), ".forhernt-assets");
        String version = "";
        try {
            android.content.pm.PackageInfo info = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            version = info.getLongVersionCode() + ":" + info.lastUpdateTime;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            Log.i(TAG, "assets: " + e);
        }
        boolean current = !version.isEmpty() && version.equals(readText(stamp));
        if (current) {
            for (String[] one : ours) {
                File to = new File(root(), "Windows/" + one[1]);
                if (wanted(one[0], to) && !to.isFile()) {
                    current = false;
                    break;
                }
            }
        }
        if (current) return;
        boolean complete = !version.isEmpty();
        for (String[] one : ours) {
            String name = one[0];
            File to = new File(root(), "Windows/" + one[1]), part = new File(to.getPath() + ".new");
            File dir = to.getParentFile();
            // e.g. SysWOW64 in a Lite root stays absent; the wallpaper's and Office files' folders are made if the image lacks them.
            if (!dir.isDirectory() && !(creates(name) && dir.mkdirs())) continue;
            try (InputStream in = ctx.getAssets().open(name)) {
                byte[] now = readAll(in);
                if (to.isFile() && Arrays.equals(now, Files.readAllBytes(to.toPath()))) continue;
                Files.write(part.toPath(), now);
                if (!part.renameTo(to)) throw new IOException("rename " + part);
                Log.i(TAG, "updated " + name);
            } catch (IOException e) {
                complete = false;
                Log.i(TAG, "not updated: " + e);  // the APK may have been built without them
            }
        }
        if (complete) {
            // Older versions left a Customize Office.bat and its script; Office LTSC 2021 needs neither.
            new File(root(), "Windows/Users/user/Desktop/Customize Office.bat").delete();
            new File(root(), "Windows/ProgramData/ForHerNT/Office/customize.ps1").delete();
            try {
                File next = new File(stamp.getPath() + ".new");
                Files.write(next.toPath(), version.getBytes(StandardCharsets.UTF_8));
                if (!next.renameTo(stamp)) stamp.delete();
            } catch (IOException e) {
                Log.i(TAG, "assets stamp: " + e);
            }
        }
    }

    /** Assets whose folder the app makes itself: the wallpaper, the Office files and the speed-up script. */
    private static boolean creates(String name) {
        return name.equals("forhernt-wallpaper.jpg") || name.startsWith("office-") || name.startsWith("speedup.");
    }

    /** Whether this file belongs in the root: its folder exists, or it is one whose folder can be made. */
    private static boolean wanted(String name, File to) {
        return to.getParentFile().isDirectory() || creates(name);
    }

    private static String readText(File f) {
        try {
            return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).trim();
        } catch (IOException e) {
            return "";
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        byte[] part = new byte[1 << 16];
        for (int n; (n = in.read(part)) > 0; ) all.write(part, 0, n);
        return all.toByteArray();
    }

    synchronized boolean running() {
        return proc != null && proc.isAlive();
    }

    void setUsbBridge(UsbOpticalBridge bridge) {
        UsbOpticalBridge old;
        synchronized (this) {
            if (usbBridge == bridge) return;
            old = usbBridge;
            usbBridge = bridge;
        }
        // Close outside the Kernel lock so UI calls (running(), socket()) never block on USB timeouts.
        if (old != null) old.close();
    }

    synchronized UsbOpticalBridge usbBridge() {
        return usbBridge;
    }

    /** The abstract socket the running session is served on. */
    synchronized String socket() {
        return socket;
    }

    static long pageSize() {
        return Os.sysconf(OsConstants._SC_PAGESIZE);
    }

    /** Why this phone cannot run Windows at all, null if nothing is known against it. */
    static String unfit(Context ctx) {
        // Windows' files and programs count on pages of 4 KB.
        return pageSize() == 4096 ? null : ctx.getString(R.string.unfit_pages, pageSize() / 1024);
    }

    /**
     * Starts a session with a display of the given size and DPI, ending one that runs. `ended` runs when its process has ended by
     * itself, on a thread of its own.
     */
    synchronized void start(int width, int height, int dpi, Runnable ended) throws IOException {
        stop();
        String unfit = unfit(ctx);
        if (unfit != null) throw new IOException(unfit);
        nextLog();
        updatePrograms();
        socket = "pocketnt." + android.os.Process.myPid() + "." + System.nanoTime();
        List<String> cmd = new ArrayList<>();
        cmd.add(binary().getAbsolutePath());
        cmd.add("--root");
        cmd.add(root().getAbsolutePath());
        driveD = Older.mayUseFiles(ctx);
        if (driveD) {
            cmd.add("--drive");
            cmd.add("D=" + WindowsFiles.storage() + "=" + ctx.getString(R.string.phone));
        }
        if (usbBridge != null && usbBridge.running()) {
            cmd.add("--usb-drive");
            cmd.add("E=" + usbBridge.socketName());
        }
        cmd.add("--log");
        cmd.add(log().getAbsolutePath());
        cmd.add("-v");
        cmd.add("--no-console");
        cmd.add("--session");
        cmd.add(socket);
        ProcessBuilder pb = new ProcessBuilder(cmd)
                .directory(ctx.getFilesDir())
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.appendTo(log()));
        pb.environment().put("TMPDIR", ctx.getCacheDir().getAbsolutePath());
        pb.environment().put("POCKETNT_SCREEN_SIZE", width + "x" + height);
        pb.environment().put("POCKETNT_PRIVATE_GROUP", "1");
        pb.environment().put("POCKETNT_DPI", String.valueOf(dpi));
        pb.environment().put("POCKETNT_LOG_LIMIT", "2000000");
        pb.environment().put("POCKETNT_SERVICES", Services.setting(ctx));
        pb.environment().put("POCKETNT_KEYBOARD_EXTRA", KeyboardLayouts.setting(ctx));
        pb.environment().put("POCKETNT_CTRL_SHIFT_LAYOUT", KeyboardLayouts.switchWithCtrlShift(ctx) ? "1" : "0");
        pb.environment().put("POCKETNT_LOGTIME", "1");
        if (Gpu.unfit()) pb.environment().put("POCKETNT_GPU", "0");
        if (Gpu.old()) pb.environment().put("POCKETNT_GPU_OLD", "1");
        if ((ctx.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) {  // files/environment: NAME=value lines, for tests
            File more = new File(ctx.getFilesDir(), "environment");
            if (more.exists())
                for (String line : new String(Files.readAllBytes(more.toPath()), StandardCharsets.UTF_8).split("\n"))
                    if (line.indexOf('=') > 0) pb.environment().put(line.substring(0, line.indexOf('=')), line.substring(line.indexOf('=') + 1).trim());
        }
        exit = null;
        seen = 0;
        began = SystemClock.elapsedRealtime();
        Process p = proc = pb.start();
        new Thread(() -> {
            try {
                int code = p.waitFor();
                synchronized (this) {
                    if (proc != p) return;  // we ended it
                    why = lastLine();
                    exit = code;
                    note("ended with " + code);
                    notifyAll();
                }
                Log.i(TAG, "the session ended with " + code);
                ended.run();
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }, "pocketnt-watch").start();
        Log.i(TAG, "started " + cmd);
    }

    /** The desktop can be seen. */
    void hasDesktop() {
        if (seen != 0) return;
        seen = SystemClock.elapsedRealtime();
        note("the desktop is seen");
    }

    boolean desktopSeen() {
        return seen != 0;
    }

    /** The session's connection broke: gives its process a moment to end, so that it is known how. */
    synchronized void awaitExit() {
        try {
            if (proc != null && exit == null) wait(1000);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    /** Whether Android ended the last session, or whoever else may. */
    boolean wasKilled() {
        Integer code = exit;
        return code != null && code == 128 + OsConstants.SIGKILL && root().getUsableSpace() >= 100_000_000;
    }

    /** Why the last session ended when nobody wanted it to, in words that help. */
    String why() {
        Integer code = exit;
        if (root().getUsableSpace() < 100_000_000) return ctx.getString(R.string.lost_space);
        if (code == null) return ctx.getString(R.string.lost_about);
        if (code == 128 + OsConstants.SIGKILL) return ctx.getString(R.string.lost_killed);
        if (code == 128 + OsConstants.SIGSYS) return ctx.getString(R.string.lost_forbidden);
        if (code == 127) return ctx.getString(R.string.lost_fatal, why);
        if (code > 128) return ctx.getString(R.string.lost_crashed, code - 128);
        return ctx.getString(R.string.lost_about);
    }

    /** The kernel's last words, when it could not go on. */
    private String lastLine() {
        try {
            String[] lines = new String(Files.readAllBytes(log().toPath()), java.nio.charset.StandardCharsets.UTF_8).trim().split("\n");
            String last = Report.plain(lines[lines.length - 1]);
            return last.substring(0, Math.min(last.length(), 200));
        } catch (IOException e) {
            return "?";
        }
    }

    /** How the last session went, for a report. */
    String story() {
        if (began == 0) return "none yet";
        return (seen == 0 ? "no desktop seen" : "desktop after " + (seen - began) / 100 / 10.0 + " s")
                + (exit != null ? ", ended with " + exit : running() ? ", runs" : ", was ended")
                + (Gpu.unfit() ? ", without the GPU" : "");
    }

    /** Whether the running session has the phone's storage as drive D:. */
    boolean hasDriveD() {
        return driveD;
    }

    /** Waits for a session that is ending by itself, then tidies up. */
    synchronized void finish() {
        try {
            if (proc != null) proc.waitFor(5, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        stop();
    }

    synchronized void stop() {
        if (proc == null) return;
        proc.destroy();
        try {
            if (!proc.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)) proc.destroyForcibly();
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        proc = null;
        killStrays();
    }

    /** Ends kernel processes left behind by an app process that died. */
    void killStrays() {
        List<String> ours = Arrays.asList(binary().getAbsolutePath(),
                new File(binary().getParentFile(), "libpntsetup.so").getAbsolutePath());
        File[] procs = new File("/proc").listFiles();
        if (procs == null) return;
        int self = android.os.Process.myPid();
        for (File p : procs) {
            int pid;
            try {
                pid = Integer.parseInt(p.getName());
            } catch (NumberFormatException e) {
                continue;
            }
            if (pid == self) continue;
            try {
                String exe = new File(p, "exe").getCanonicalPath();
                if (ours.contains(exe)) android.os.Process.killProcess(pid);
            } catch (IOException | SecurityException ignored) {
            }
        }
    }
}
