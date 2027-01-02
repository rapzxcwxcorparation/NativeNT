package com.forhernt.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.app.ProgressDialog;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.util.Log;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Whether there is a newer NativeNT. At most once a day the app asks GitHub for the address of the latest release, which
 * ends in its version. If that is newer, it reads what has changed, and shows it. The update is downloaded and handed to
 * Android's installer from inside the app; Android asks and takes only one with the same signature. It can be turned off.
 */
final class Updates {
    private static final String REPO = Brand.REPO;
    static final String PAGE = Brand.RELEASES;
    private static final int MOST_NOTES = 1 << 20;
    private static final Pattern TAG = Pattern.compile("/releases/tag/v(\\d+(?:\\.\\d+)*)$");
    private static final long DAY = 24 * 3600 * 1000L;
    private static final String ACTION_STATUS = "com.forhernt.app.action.UPDATE_STATUS";
    private static final String APK_NAME = "NativeNT-update.apk";
    private static volatile boolean busy;
    private static String waiting;  // version the user asked for while Android's install permission was missing
    private static BroadcastReceiver receiver;
    private static Activity receiverOwner;

    /** For development: these are the versions, not those of the app and on the web. */
    static String pretendCurrent, pretendLatest;

    private Updates() { }

    static String version(Context ctx) {
        if (pretendCurrent != null) return pretendCurrent;
        try {
            return ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences("app", Context.MODE_PRIVATE);
    }

    private static boolean on(Context ctx) {
        return prefs(ctx).getBoolean("look for updates", true);
    }

    /** A newer version that is known of, also one that the user did not want yet; null if there is none. */
    static String known(Context ctx) {
        String latest = prefs(ctx).getString("latest version", null);
        return latest != null && newer(latest, version(ctx)) ? latest : null;
    }

    /** Once a day, and only heard of if there is one. */
    static void look(Activity a) {
        long now = System.currentTimeMillis(), last = prefs(a).getLong("looked for updates", 0);
        if (!on(a) || busy || now >= last && now - last < DAY) return;
        new File(a.getCacheDir(), APK_NAME).delete();
        ask(a, (latest, news) -> {
            if (latest == null) return;  // another time
            prefs(a).edit().putLong("looked for updates", now).apply();
            if (newer(latest, version(a)) && !latest.equals(prefs(a).getString("skipped update", null))) offer(a, latest, news, true);
        });
    }

    /** The user wants to know. */
    static void lookNow(Activity a) {
        if (busy) return;
        Toast.makeText(a, R.string.update_looking, Toast.LENGTH_SHORT).show();
        ask(a, (latest, news) -> {
            if (latest != null && newer(latest, version(a))) {
                offer(a, latest, news, false);
                return;
            }
            boolean on = on(a);
            new AlertDialog.Builder(a).setTitle(latest == null ? R.string.update_unknown : R.string.update_none)
                    .setMessage(a.getString(R.string.update_yours, version(a)) + "\n"
                            + a.getString(on ? R.string.update_is_on : R.string.update_is_off))
                    .setNeutralButton(on ? R.string.update_turn_off : R.string.update_turn_on, (d, w) -> turn(a, !on))
                    .setPositiveButton(R.string.close, null).show();
        });
    }

    private static void turn(Activity a, boolean on) {
        prefs(a).edit().putBoolean("look for updates", on).apply();
        Toast.makeText(a, on ? R.string.update_is_on : R.string.update_is_off, Toast.LENGTH_LONG).show();
    }

    private static void offer(Activity a, String latest, CharSequence news, boolean byItself) {
        SpannableStringBuilder text = new SpannableStringBuilder(a.getString(R.string.update_about, version(a)));
        if (Session.get(a).running()) text.append(' ').append(a.getString(R.string.update_save));
        text.append("\n\n").append(news != null ? news : a.getString(R.string.update_no_news));
        AlertDialog.Builder b = new AlertDialog.Builder(a).setTitle(a.getString(R.string.update_title, latest)).setMessage(text)
                .setPositiveButton(R.string.update_now, (d, w) -> get(a, latest))
                .setNegativeButton(R.string.later, null);
        if (byItself) b.setNeutralButton(R.string.update_skip, (d, w) -> prefs(a).edit().putString("skipped update", latest).apply());
        else b.setNeutralButton(R.string.update_get, (d, w) -> Help.open(a, PAGE));
        b.show();
    }

    /**
     * The app downloads the APK and hands it to Android's installer, which asks the user and takes only a build with the
     * same signature. Without Android's permission to install from NativeNT, the user turns it on once in Settings.
     */
    private static void get(Activity a, String latest) {
        if (busy) return;
        if (!a.getPackageManager().canRequestPackageInstalls()) {
            waiting = latest;
            new AlertDialog.Builder(a).setTitle(R.string.update_allow_title).setMessage(R.string.update_allow_about)
                    .setPositiveButton(R.string.update_allow_open, (d, w) -> allow(a))
                    .setNegativeButton(R.string.later, (d, w) -> waiting = null).show();
            return;
        }
        download(a, latest);
    }

    /** After the user comes back from Android's install permission page, continue the update asked for before it. */
    static void resumed(Activity a) {
        String latest = waiting;
        if (latest == null || busy) return;
        waiting = null;
        if (a.getPackageManager().canRequestPackageInstalls()) get(a, latest);
    }

    private static void allow(Activity a) {
        Uri app = Uri.parse("package:" + a.getPackageName());
        try {
            a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, app));
        } catch (ActivityNotFoundException e) {
            try {
                a.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app));
            } catch (ActivityNotFoundException ignored) {
                waiting = null;
            }
        }
    }

    @SuppressWarnings("deprecation")  // ProgressDialog is what the rest of the app uses for downloads.
    private static void download(Activity a, String latest) {
        busy = true;
        File to = new File(a.getCacheDir(), APK_NAME);
        to.delete();
        ProgressDialog shown = new ProgressDialog(a);
        shown.setTitle(a.getString(R.string.update_download_title, latest));
        shown.setMessage(a.getString(R.string.update_downloading));
        shown.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        shown.setIndeterminate(true);
        shown.setProgressNumberFormat("%1d / %2d MB");
        shown.setCancelable(false);
        AtomicBoolean cancelled = new AtomicBoolean();
        shown.setButton(AlertDialog.BUTTON_NEGATIVE, a.getString(R.string.cancel), (d, w) -> cancelled.set(true));
        shown.show();
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            String wrong = null;
            boolean kept = false;
            try {
                Apk apk = release(latest);
                long[] lastMb = {-1};
                Download.get(a, apk.url, apk.sha256, to, (done, all) -> {
                    if (all > 0) {
                        int max = (int) Math.max(1, all >> 20), mb = (int) Math.min(max, done >> 20);
                        if (lastMb[0] != mb) {
                            lastMb[0] = mb;
                            main.post(() -> {
                                if (a.isDestroyed() || !shown.isShowing()) return;
                                if (shown.isIndeterminate()) {
                                    shown.setIndeterminate(false);
                                    shown.setMax(max);
                                }
                                shown.setProgress(mb);
                            });
                        }
                    }
                    return !cancelled.get() && !a.isDestroyed() && !a.isFinishing();
                });
                if (cancelled.get() || a.isDestroyed() || a.isFinishing()) throw new IOException("cancelled");
                PackageInfo info = a.getPackageManager().getPackageArchiveInfo(to.getAbsolutePath(), 0);
                if (info == null || !a.getPackageName().equals(info.packageName)
                        || info.versionName == null || !newer(info.versionName, version(a))) {
                    throw new IOException(a.getString(R.string.update_bad_file));
                }
                kept = true;
            } catch (IOException | RuntimeException e) {
                wrong = e.getMessage() != null ? e.getMessage() : e.toString();
            }
            final String why = wrong;
            final boolean ok = kept && !cancelled.get() && !a.isDestroyed() && !a.isFinishing();
            a.runOnUiThread(() -> {
                if (a.isDestroyed() || a.isFinishing()) {
                    busy = false;
                    to.delete();
                    return;
                }
                shown.dismiss();
                busy = false;
                if (cancelled.get()) {
                    to.delete();
                    return;
                }
                if (!ok) {
                    to.delete();
                    new AlertDialog.Builder(a).setTitle(R.string.update_download_failed)
                            .setMessage(why != null ? why : a.getString(R.string.update_bad_file))
                            .setPositiveButton(R.string.net_retry, (d, w) -> get(a, latest))
                            .setNegativeButton(R.string.close, null).show();
                    return;
                }
                install(a, latest, to);
            });
        }, "pocketnt-update").start();
    }

    /** Where the APK is and, when GitHub's release says so, its SHA-256 so a cut download is refused. */
    private static final class Apk {
        final String url, sha256;

        Apk(String url, String sha256) {
            this.url = url;
            this.sha256 = sha256;
        }
    }

    private static Apk release(String latest) {
        String name = Brand.APK_PREFIX + latest + ".apk";
        String url = Brand.SOURCE + "/releases/download/v" + latest + "/" + name, sha = null;
        try {
            JSONObject release = new JSONObject(read("https://api.github.com/repos/" + REPO + "/releases/tags/v" + latest));
            JSONArray assets = release.optJSONArray("assets");
            if (assets != null) for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.getJSONObject(i);
                if (!name.equals(asset.optString("name"))) continue;
                String digest = asset.optString("digest", "");
                if (digest.startsWith("sha256:") && digest.length() == 7 + 64) sha = digest.substring(7).toLowerCase(Locale.ROOT);
                String found = asset.optString("browser_download_url", "");
                if (found.startsWith("https://github.com/")) url = found;
                break;
            }
        } catch (IOException | JSONException e) {
            Log.i(Kernel.TAG, "updates: " + e);
        }
        return new Apk(url, sha);
    }

    /** Stages the APK in a PackageInstaller session; Android then shows its confirmation and replaces the app. */
    private static void install(Activity a, String latest, File apk) {
        PackageInstaller installer = a.getPackageManager().getPackageInstaller();
        int id;
        try {
            PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                    PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            params.setSize(apk.length());
            id = installer.createSession(params);
        } catch (IOException | RuntimeException e) {
            installFailed(a, latest, apk, e);
            return;
        }
        boolean committed = false;
        try {
            try (PackageInstaller.Session session = installer.openSession(id)) {
                try (InputStream in = new FileInputStream(apk);
                     OutputStream out = session.openWrite("NativeNT.apk", 0, apk.length())) {
                    byte[] buffer = new byte[1 << 16];
                    for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
                    session.fsync(out);
                }
                listen(a);
                Intent status = new Intent(ACTION_STATUS).setPackage(a.getPackageName());
                int flags = PendingIntent.FLAG_UPDATE_CURRENT;
                if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;  // installer adds its result extras
                PendingIntent pending = PendingIntent.getBroadcast(a, 0, status, flags);
                session.commit(pending.getIntentSender());
                committed = true;
            }
        } catch (IOException | RuntimeException e) {
            if (!committed) {
                stop(a);
                installFailed(a, latest, apk, e);
                return;
            }
            Log.i(Kernel.TAG, "updates: after commit: " + e);
        } finally {
            if (!committed) {
                try {
                    installer.abandonSession(id);
                } catch (RuntimeException ignored) {
                }
            }
        }
        apk.delete();
        Toast.makeText(a, R.string.update_installing, Toast.LENGTH_SHORT).show();
    }

    private static void installFailed(Activity a, String latest, File apk, Exception e) {
        apk.delete();
        String why = e.getMessage() != null ? e.getMessage() : e.toString();
        if (a.isDestroyed() || a.isFinishing()) return;
        AlertDialog.Builder b = new AlertDialog.Builder(a).setTitle(R.string.update_failed_title)
                .setMessage(a.getString(R.string.update_failed, why))
                .setNegativeButton(R.string.close, null);
        if (latest != null) b.setPositiveButton(R.string.net_retry, (d, w) -> get(a, latest));
        b.show();
    }

    private static void listen(Activity a) {
        stop(null);
        final Activity owner = a;
        BroadcastReceiver r = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                status(owner, intent);
            }
        };
        IntentFilter filter = new IntentFilter(ACTION_STATUS);
        if (Build.VERSION.SDK_INT >= 33) a.registerReceiver(r, filter, Context.RECEIVER_NOT_EXPORTED);
        else a.registerReceiver(r, filter);
        receiver = r;
        receiverOwner = owner;
    }

    /** Stops listening for the installer's answer; null stops whatever activity was listening. */
    static void stop(Activity a) {
        if (receiver == null || (a != null && receiverOwner != a)) return;
        try {
            receiverOwner.unregisterReceiver(receiver);
        } catch (IllegalArgumentException ignored) {
        }
        receiver = null;
        receiverOwner = null;
    }

    private static void status(Activity a, Intent intent) {
        int code = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (code == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm == null || a.isDestroyed()) {
                stop(a);
                return;
            }
            try {
                if (a.isFinishing()) confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                a.startActivity(confirm);
            } catch (RuntimeException e) {
                stop(a);
                installFailed(a, null, new File(a.getCacheDir(), APK_NAME), e);
            }
            return;
        }
        stop(a);
        if (code == PackageInstaller.STATUS_SUCCESS) {
            Toast.makeText(a, R.string.update_installed, Toast.LENGTH_LONG).show();
            return;
        }
        String message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        if (message == null || message.trim().isEmpty()) message = "status " + code;
        String why = message;
        if (a.isDestroyed() || a.isFinishing()) return;
        new AlertDialog.Builder(a).setTitle(R.string.update_failed_title)
                .setMessage(a.getString(R.string.update_failed, why))
                .setPositiveButton(R.string.close, null).show();
    }

    private interface Answer {
        /** The latest version, null if it is not known, and what is new if it is newer and that could be read. */
        void is(String latest, CharSequence news);
    }

    /** The answer comes on the main thread, and only while the activity is there. */
    private static void ask(Activity a, Answer then) {
        new Thread(() -> {
            String latest = pretendLatest != null ? pretendLatest : latest(), mine = version(a);
            CharSequence news = latest != null && newer(latest, mine) ? news(latest, mine) : null;
            if (latest != null) prefs(a).edit().putString("latest version", latest).apply();
            a.runOnUiThread(() -> {
                if (!a.isDestroyed() && !a.isFinishing()) then.is(latest, news);
            });
        }, "pocketnt-updates").start();
    }

    /**
     * What is new since `mine`, also in versions between: from the changelog as it was at the latest release. Some networks do
     * not reach the server that has it; then what GitHub's API says of the latest one, which it does 60 times an hour.
     */
    private static CharSequence news(String latest, String mine) {
        String since = null;
        try {
            String log = read("https://raw.githubusercontent.com/" + REPO + "/v" + latest + "/CHANGELOG.md");
            StringBuilder b = new StringBuilder();
            boolean in = false;
            for (String line : log.split("\n")) {
                if (line.startsWith("## ")) in = newer(line.substring(3).trim(), mine);
                if (in) b.append(line).append('\n');
            }
            since = b.toString();
        } catch (IOException e) {
            Log.i(Kernel.TAG, "updates: " + e);
        }
        if (since == null || since.isEmpty()) {
            try {
                since = new JSONObject(read("https://api.github.com/repos/" + REPO + "/releases/tags/v" + latest)).getString("body");
            } catch (IOException | JSONException e) {
                Log.i(Kernel.TAG, "updates: " + e);
                return null;
            }
        }
        return plain(since);
    }

    private static final Pattern LINK = Pattern.compile("\\[([^\\]]*)]\\([^)]*\\)");
    private static final Pattern STRONG = Pattern.compile("\\*\\*(.+?)\\*\\*");

    /** The little Markdown our changelog has, for a dialog: headings, lists and strong text. */
    private static CharSequence plain(String markdown) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        // A line that goes on belongs to the one before.
        String text = markdown.replace("\r", "").replaceAll("(?<=[^\n])\n(?! *[-#]|\n) *", " ");
        boolean list = false;
        for (String line : text.split("\n+")) {
            line = LINK.matcher(line).replaceAll("$1").replace("`", "").trim();
            if (line.isEmpty()) continue;
            boolean item = line.startsWith("- ");
            if (line.startsWith("#")) line = "**" + line.replaceFirst("^#+ *", "") + "**";
            if (item) line = "\u2022 " + line.substring(2);
            if (out.length() > 0) out.append(item && list ? "\n" : "\n\n");
            list = item;
            Matcher m = STRONG.matcher(line);
            int at = 0;
            while (m.find()) {
                out.append(single(line.substring(at, m.start())));
                out.append(single(m.group(1)), new StyleSpan(Typeface.BOLD), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                at = m.end();
            }
            out.append(single(line.substring(at)));
        }
        return out;
    }

    private static String single(String s) {
        return s.replaceAll("\\*([^*]+)\\*", "$1");
    }

    static String read(String address) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
        try {
            c.setRequestProperty("User-Agent", Brand.NAME);
            c.setConnectTimeout(10000);
            c.setReadTimeout(10000);
            if (c.getResponseCode() != 200) throw new IOException(c.getURL().getHost() + ": " + c.getResponseCode());
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream all = new ByteArrayOutputStream();
                byte[] b = new byte[1 << 14];
                for (int n; all.size() < MOST_NOTES && (n = in.read(b)) > 0; ) all.write(b, 0, n);
                return all.toString("UTF-8");
            }
        } finally {
            c.disconnect();
        }
    }

    private static String latest() {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(PAGE).openConnection();
            c.setInstanceFollowRedirects(false);  // where it leads is the answer
            c.setRequestMethod("HEAD");
            c.setRequestProperty("User-Agent", Brand.NAME);
            c.setConnectTimeout(10000);
            c.setReadTimeout(10000);
            c.getResponseCode();
            Matcher m = TAG.matcher(String.valueOf(c.getHeaderField("Location")));
            return m.find() ? m.group(1) : null;
        } catch (IOException e) {
            Log.i(Kernel.TAG, "updates: " + e);
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    static boolean newer(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int d = Integer.compare(number(x, i), number(y, i));
            if (d != 0) return d > 0;
        }
        return false;
    }

    private static int number(String[] parts, int i) {
        try {
            return i < parts.length ? Integer.parseInt(parts[i]) : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
