package com.forhernt.app;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

/**
 * The Windows images NativeNT is made for: Microsoft's own, in one file for each language, and Tiny11 for Arm.
 * The app keeps its copy in the phone's Download/NativeNT, where the user sees it and where it outlives the app.
 */
final class WindowsImage {
    static final String VERSION = "26H2", EDITION = "Professional";
    static final String FOLDER = Environment.DIRECTORY_DOWNLOADS + "/NativeNT";
    static final String STOCK = "stock", TINY = "tiny11";
    private static final String SERVER = "http://dl.delivery.mp.microsoft.com/filestreamingservice/files/",
            BUILD_26H2 = "26300.10251.261209-2346.26h2_ge_release_svc_refresh_CLIENTCONSUMER_RET_A64FRE_";

    /**
     * Tiny11 for Arm: Windows 11 Pro 25H2 (build 26200) made smaller by NTDEV, uploaded to archive.org as tiny11_25H2_Oct25_arm64.iso.
     * archive.org lists the SHA-1 and MD5 of that file; its size is the same for everyone.
     */
    static final WindowsImage TINY11 = new WindowsImage("25H2", TINY, "en", "English", "Tiny11-25H2-Arm64-English",
            "https://archive.org/download/tiny11_25H2/tiny11_25H2_Oct25_arm64.iso", ".iso", 5554755584L, null,
            "8cc7db18c182917e6feb69ae442354bf43fca02c", "11d5d5c930a7cf8b4836d9f23e30e50d", "0638524ba261ce9617b6e6420f94a115dc6babb7");

    /** Another one takes a line here, from Microsoft's catalogue (docs/windows-image.md), and a run of scripts/test_language.sh. */
    static final WindowsImage[] ALL = {
            new WindowsImage(VERSION, BUILD_26H2, "en", "English", "English", "a59019b7-e04b-4a43-8182-4b30dbd9e1f2", "en-us", 6439436127L,
                    "72a1aa95966f4b077f97a048dcdbdc09166a9bb0b8a43effd384f3976783c77a", "215df904092c17b0163b94b1d229f285fd09c092"),
            new WindowsImage(VERSION, BUILD_26H2, "zh", "简体中文", "Chinese-Simplified", "46ffa33a-ee7f-4ca7-83c8-1505e8816c76", "zh-cn", 6661209114L,
                    "b67c917daca0104ec1c01e35048f569026539d7f4ed082997d9200b7b055a795", "4d15dd8ad1ef6b996fe770ef08284e8205508275"),
            new WindowsImage(VERSION, BUILD_26H2, "cs", "Čeština", "Czech", "d92b1ee1-4bbe-4281-b9b6-004e64028c81", "cs-cz", 6340174013L,
                    "e974ab13e42a1ede215644d3866fb3496e52dc906269337e0bc3b2af6393d08e", null),
            new WindowsImage(VERSION, BUILD_26H2, "de", "Deutsch", "German", "a5341bd8-e05a-461c-931a-7191a97b8cff", "de-de", 6469342677L,
                    "f3edbd771e9999ba9ad546b6f67d8064c3f1275866fad9bdcbcd770a0b09d082", null),
            new WindowsImage(VERSION, BUILD_26H2, "es", "Español", "Spanish", "c28d1a93-6df8-48e5-b904-a8d0d7d6aa4f", "es-es", 6472373109L,
                    "ac16534403a3ffd83823090d0eed03b4f7db6ee8ea6d0fe9c90bb344603a97ac", "174cd1b8e1a9ed4d38221850d11f448d3180c656"),
            new WindowsImage(VERSION, BUILD_26H2, "fr", "Français", "French", "5957d0b6-ace4-4fb7-91d8-030be41ec3dc", "fr-fr", 6489542634L,
                    "a5df3a17177b51e7448dd14daa98b5a2e471bd10355f49e9c50106ebb4e72323", null),
            new WindowsImage(VERSION, BUILD_26H2, "it", "Italiano", "Italian", "b493fa05-4ff4-48d3-8b3c-c64d9caabaf0", "it-it", 6374838915L,
                    "5ec780825ed3d7b1380c446d849beb4ace7f30486cdb645ff1c678322e99c582", null),
            new WindowsImage(VERSION, BUILD_26H2, "nl", "Nederlands", "Dutch", "221af3d8-60f4-4b57-ab72-0d2ac96f2302", "nl-nl", 6336109980L,
                    "cfc6595e4ca10a4e924056151dc30236b07361fc2a5505eb24ec4515656740b8", null),
            new WindowsImage(VERSION, BUILD_26H2, "pl", "Polski", "Polish", "1cfacdf1-461a-46dc-85e5-3525163417a0", "pl-pl", 6369858361L,
                    "65fbe204df1e8ae1a985dc5d989757803cbfbac5c073ada3e1bf1a1a7d8c23c4", null),
            new WindowsImage(VERSION, BUILD_26H2, "pt", "Português (Brasil)", "Portuguese-Brazil", "a88db6c5-2f70-4f5e-8d0f-ac2d045622e4", "pt-br", 6418435708L,
                    "703d180e7926c5f8925437f409908ed5168343c4369187a2a384d568e7796f4b", null),
            new WindowsImage(VERSION, BUILD_26H2, "ro", "Română", "Romanian", "bad3e093-79e6-4e07-bb73-f28bc27b1e5f", "ro-ro", 6292128484L,
                    "33364f7b034f7ea403fd6fd42314ff755196d8c352dfa008063e2d08ce4857be", null),
            new WindowsImage(VERSION, BUILD_26H2, "tr", "Türkçe", "Turkish", "79dc69d6-8580-4965-b023-f091077d6696", "tr-tr", 6351591531L,
                    "a89b36e5f53dbf3a81fa53f565be3b677870065ec876894d2a651bdb7cfe4896", null),
            new WindowsImage(VERSION, BUILD_26H2, "ru", "Русский", "Russian", "be2c279f-ab4e-424e-8e25-4267630d575b", "ru-ru", 6404653397L,
                    "d9d61be7bc21bfd3150a61bbbaf0207acd4320783191d7ae966bb611f0c8cee4", null),
            new WindowsImage(VERSION, BUILD_26H2, "uk", "Українська", "Ukrainian", "9d89dfaf-70d5-461e-b036-18877d0acb77", "uk-ua", 6338432100L,
                    "eaa6eeb71b622603cbf01f8aa12fe6e94c74a848b26137a08ce9ca955300adb3", null),
            new WindowsImage(VERSION, BUILD_26H2, "th", "ไทย", "Thai", "2a1acf89-fc64-4fcf-a79d-6752d9fc0dd5", "th-th", 6351661769L,
                    "f66209077f76c5a3bc8bffffb0e2a4bf5f677ef52e0ff93580c6ebbe1fd63bd0", null),
            new WindowsImage(VERSION, BUILD_26H2, "ar", "العربية", "Arabic", "de43fd8e-d02d-4b22-be2e-6fa35c8bc643", "ar-sa", 6404823326L,
                    "718d317583ab6503a5bb588c8a299886cc4dc0e3358687e8f08dc6d822d994b6", null),
            new WindowsImage(VERSION, BUILD_26H2, "ja", "日本語", "Japanese", "bafa0a96-ff13-47cd-bc61-bae4222b259c", "ja-jp", 6563094951L,
                    "03da463568f6b75b148de76ea78956222dcb8ad4bffd6c3e7d9118537a699f95", null),
            new WindowsImage(VERSION, BUILD_26H2, "ko", "한국어", "Korean", "9c068c8a-3956-42f8-a3cd-fdcab3b80e42", "ko-kr", 6378238619L,
                    "23a47a31e87698c77409a1d4f1fa5d564be7099dc898ad6e6e3cd630301ae62c", null),
            new WindowsImage(VERSION, BUILD_26H2, "zh-Hant", "繁體中文", "Chinese-Traditional", "b5ffe614-0f60-46e5-9374-e6ebfe4873c2", "zh-tw", 6558194981L,
                    "982b22a43059c6800b8026e8b1ca1942b3a97663843d2fab0ee23151b690e757", null),
    };

    final String version;   // as Microsoft calls it; for Tiny11 the Windows version it is made of
    final String flavor;    // STOCK or TINY
    final String language;  // of Android's locales that prefer it; zh is Simplified Chinese
    final String name;      // of the language, in the language itself
    final String url;
    final long size;
    final String x86;       // the number `pntsetup add ... x86` has for its 32-bit part; null where every Windows was installed with that
    private final String stem, ext, sha256, sha1, md5;

    private WindowsImage(String version, String build, String language, String name, String file, String id, String culture, long size,
                         String sha256, String x86) {
        this(version, STOCK, language, name, "Windows11-" + version + "-Arm64-" + file,
                SERVER + id + "/" + build + culture + ".esd", ".esd", size, sha256, null, null, x86);
    }

    private WindowsImage(String version, String flavor, String language, String name, String stem, String url, String ext, long size,
                         String sha256, String sha1, String md5, String x86) {
        this.version = version;
        this.flavor = flavor;
        this.language = language;
        this.name = name;
        this.url = url;
        this.size = size;
        this.stem = stem;
        this.ext = ext;
        this.sha256 = sha256;
        this.sha1 = sha1;
        this.md5 = md5;
        this.x86 = x86;
    }

    /** The one with this many bytes, which differ for all of them; null for a file that is none of them. */
    static WindowsImage ofSize(long size) {
        if (size == TINY11.size) return TINY11;
        for (WindowsImage i : ALL) if (i.size == size) return i;
        return null;
    }

    /** The one in this language, or else the English one. */
    static WindowsImage of(String language) {
        for (WindowsImage i : ALL) if (i.language.equals(language)) return i;
        return ALL[0];
    }

    /** The one for somebody who reads this. */
    static WindowsImage of(Locale l) {
        return of(Language.script(l).equals("Hant") ? "zh-Hant" : l.getLanguage());
    }

    /** For the user: "26H2, English", or "Tiny11 25H2, English". */
    @Override public String toString() {
        return (flavor == TINY ? "Tiny11 " : "") + version + ", " + name;
    }

    // ---- The copy on the phone ----

    /** The whole file, null if it is not there. */
    Uri here(Context ctx) {
        Uri u = find(ctx, false);
        if (u != null && sizeOf(ctx, u) == size) return u;
        File f = local();
        return f != null ? Uri.fromFile(f) : null;
    }

    /**
     * In Download/NativeNT under the name the app gives it. After the app was removed and put back, MediaStore no
     * longer lets it see the file it once wrote; where the phone lets the app read its files, this finds it again.
     */
    private File local() {
        File f = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "NativeNT/" + stem + ext);
        return f.isFile() && f.length() == size ? f : null;
    }

    /** Where the file chooser starts: at the file in Download/NativeNT when it is there, else at that folder. */
    Uri pickStart() {
        String id = "primary:" + FOLDER;
        if (local() != null) id += "/" + stem + ext;
        return DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", id);
    }

    /** How much of an unfinished download there is. */
    long part(Context ctx) {
        Uri u = find(ctx, true);
        if (u == null) return 0;
        long have = Math.max(0, sizeOf(ctx, u));
        long saved = SegmentedDownload.State.savedDone(stateFile(ctx), url, size);
        if (saved >= 0) return Math.min(size, saved);
        if (saved == -2) return 0;  // state of the multi-connection download is damaged; it starts anew
        return Math.min(have, size);  // an older download over one connection, or one just begun
    }

    private File stateFile(Context ctx) {
        return new File(new File(ctx.getFilesDir(), "windows-download"), stem + ".state");
    }

    void delete(Context ctx) {
        for (boolean pending : new boolean[] {false, true}) {
            Uri u = find(ctx, pending);
            if (u != null) delete(ctx, u);
        }
        stateFile(ctx).delete();
    }

    static void delete(Context ctx, Uri u) {
        if (!"content".equals(u.getScheme())) {
            String path = u.getPath();
            if (path != null) new File(path).delete();
            return;
        }
        try {
            ctx.getContentResolver().delete(u, null, null);
        } catch (SecurityException e) {  // of an app that was removed since, as this one once
            Log.i(Kernel.TAG, "not deleted: " + e);
        }
    }

    private Uri find(Context ctx, boolean pending) {
        Uri all = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        Bundle query = new Bundle();
        query.putString(ContentResolver.QUERY_ARG_SQL_SELECTION, "relative_path=? AND _display_name LIKE ? AND is_pending=?");
        query.putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,
                new String[] {FOLDER + "/", stem + "%", pending ? "1" : "0"});
        query.putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE);
        try (Cursor c = ctx.getContentResolver().query(all, new String[] {MediaStore.MediaColumns._ID}, query, null)) {
            while (c != null && c.moveToNext()) {
                Uri u = ContentUris.withAppendedId(all, c.getLong(0));
                if (sizeOf(ctx, u) >= 0) return u;
            }
        }
        return null;
    }

    /** -1 for a file that is gone, or that Android does not let us read: it throws IllegalStateException for one in the trash. */
    static long sizeOf(Context ctx, Uri u) {
        try (ParcelFileDescriptor f = ctx.getContentResolver().openFileDescriptor(u, "r")) {
            return f == null ? -1 : f.getStatSize();
        } catch (IOException | RuntimeException e) {
            return -1;
        }
    }

    // ---- The download ----

    /** Microsoft's server does not have the file. */
    static final class Gone extends IOException {
    }

    static final class NoConnection extends IOException {
    }

    static final class Damaged extends IOException {
    }

    interface Progress {
        /** False ends the work. */
        boolean at(long done, long total, boolean waiting);
    }

    /** For so long without anything new it tries again by itself. */
    private static final long PATIENCE = 30 * 60_000_000_000L;

    /** Writes straight into a range of the one file, whichever thread calls. */
    private static final class ChannelSink implements SegmentedDownload.Sink {
        private final FileChannel channel;

        ChannelSink(FileChannel channel) {
            this.channel = channel;
        }

        @Override public void write(long at, byte[] b, int off, int len) throws IOException {
            try {
                ByteBuffer buffer = ByteBuffer.wrap(b, off, len);
                long position = at;
                while (buffer.hasRemaining()) {
                    int n = channel.write(buffer, position);
                    if (n <= 0) throw new IOException("write returned " + n);
                    position += n;
                }
            } catch (IOException e) {
                throw new SegmentedDownload.Full(e);
            }
        }

        @Override public void truncate(long length) throws IOException {
            try {
                channel.truncate(length);
            } catch (IOException e) {
                throw new SegmentedDownload.Full(e);
            }
        }

        @Override public void sync() throws IOException {
            try {
                channel.force(true);
            } catch (IOException e) {
                throw new SegmentedDownload.Full(e);
            }
        }
    }

    /** Downloads what is missing. The file stays pending, which other apps do not see, until it is checked. */
    Uri download(Context ctx, Flow flow, Progress progress) throws IOException, InterruptedException {
        Uri file = find(ctx, true);
        if (file == null) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, stem + ext);
            v.put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream");
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, FOLDER);
            v.put(MediaStore.MediaColumns.IS_PENDING, 1);
            file = ctx.getContentResolver().insert(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v);
            if (file == null) throw new IOException(FOLDER);
        }
        File stateFile = stateFile(ctx);
        try (ParcelFileDescriptor f = ctx.getContentResolver().openFileDescriptor(file, "rw")) {
            if (f == null) throw new IOException(FOLDER);
            FileOutputStream stream = new FileOutputStream(f.getFileDescriptor());
            ChannelSink sink = new ChannelSink(stream.getChannel());
            boolean hadState = stateFile.isFile();
            long have = Math.max(0, f.getStatSize());
            if (have > size) {
                sink.truncate(0);
                have = 0;
                stateFile.delete();
                hadState = false;
            }
            long startAt = SegmentedDownload.State.savedDone(stateFile, url, size);
            if (startAt < 0) startAt = Math.min(have, size);
            String validator;
            long probed = System.nanoTime();
            for (int probeFails = 0; ; probeFails++) {
                if (!progress.at(startAt, size, false)) throw new InterruptedException();
                try {
                    if (!flow.paid && Flow.metered(ctx)) throw new IOException("metered");
                    validator = SegmentedDownload.probe(url, size);
                    break;
                } catch (SegmentedDownload.NoRanges e) {
                    // A server that does not serve ranges gets the old single connection, from a prefix it already gave.
                    stateFile.delete();
                    long at = hadState ? 0 : Math.min(have, size);
                    if (hadState) sink.truncate(0);
                    sequential(ctx, f, flow, progress, at);
                    f.getFileDescriptor().sync();
                    return file;
                } catch (SegmentedDownload.Gone e) {
                    throw new Gone();
                } catch (IOException e) {
                    Log.i(Kernel.TAG, "download: " + e);
                    if (System.nanoTime() - probed > PATIENCE) throw new NoConnection();
                    waitForNetwork(ctx, flow, progress, startAt, probeFails);
                }
            }
            SegmentedDownload.State state = SegmentedDownload.State.load(stateFile, url, size, validator);
            if (state != null && have == 0 && state.done() > 0) state = null;  // a new pending file beside an old state
            if (state == null) {
                state = SegmentedDownload.State.fresh(url, size, validator);
                if (hadState) sink.truncate(0);
                else if (have > 0) state.adoptPrefix(Math.min(have, size));
            }
            boolean fallback = false;
            long moved = System.nanoTime();
            for (int fails = 0; !state.complete(); fails++) {
                if (!progress.at(state.done(), size, false)) throw new InterruptedException();
                long before = state.done();
                try {
                    // Away from the Wi-Fi it began with, the mobile network would take over, unasked.
                    if (!flow.paid && Flow.metered(ctx)) throw new IOException("metered");
                    SegmentedDownload.run(state, sink, stateFile, (done, total) -> progress.at(done, total, false));
                } catch (SegmentedDownload.Gone e) {
                    throw new Gone();
                } catch (SegmentedDownload.Full e) {
                    throw new Full(e);
                } catch (SegmentedDownload.NoRanges e) {
                    fallback = true;
                    break;
                } catch (IOException e) {
                    Log.i(Kernel.TAG, "download: " + e);
                }
                if (state.done() > before) {
                    moved = System.nanoTime();
                    fails = 0;
                }
                if (state.complete()) break;
                if (System.nanoTime() - moved > PATIENCE) throw new NoConnection();
                waitForNetwork(ctx, flow, progress, state.done(), fails);
            }
            if (fallback) {
                stateFile.delete();
                sink.truncate(0);
                sequential(ctx, f, flow, progress, 0);
            } else {
                sink.sync();
                stateFile.delete();
            }
            f.getFileDescriptor().sync();
        }
        return file;
    }

    /** The first version: one connection from where the file ends, for servers without byte ranges and as fallback. */
    private void sequential(Context ctx, ParcelFileDescriptor f, Flow flow, Progress progress, long at) throws IOException, InterruptedException {
        long moved = System.nanoTime();
        for (int fails = 0; at < size; fails++) {
            if (!progress.at(at, size, false)) throw new InterruptedException();
            final long before = at;
            try {
                // Away from the Wi-Fi it began with, the mobile network would take over, unasked.
                if (!flow.paid && Flow.metered(ctx)) throw new IOException("metered");
                at = fetch(f, at, progress);
            } catch (Gone | Full e) {
                throw e;
            } catch (IOException e) {
                Log.i(Kernel.TAG, "download: " + e);
                at = Math.min(f.getStatSize(), size);
            }
            if (at > before) {
                moved = System.nanoTime();
                fails = 0;
            }
            if (at >= size) break;
            if (System.nanoTime() - moved > PATIENCE) throw new NoConnection();
            waitForNetwork(ctx, flow, progress, at, fails);
        }
    }

    /** 3 seconds, then longer, up to 30; at once when there is a connection again, or the user says so. */
    private void waitForNetwork(Context ctx, Flow flow, Progress progress, long at, int fails) throws InterruptedException {
        boolean online = Flow.online(ctx);
        for (int i = 0, n = Math.min(150, 15 << Math.min(fails, 4)); i < n && !flow.now; i++) {
            if (!progress.at(at, size, true)) throw new InterruptedException();
            Thread.sleep(200);
            if (i % 5 == 4 && online != (online = Flow.online(ctx)) && online) break;
        }
        flow.now = false;
    }

    /** Writing failed: not the connection's fault. */
    private static final class Full extends IOException {
        Full(Throwable cause) {
            super(cause.getMessage(), cause);
        }
    }

    private long fetch(ParcelFileDescriptor f, long at, Progress progress) throws IOException, InterruptedException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(15000);
            c.setReadTimeout(15000);
            c.setRequestProperty("User-Agent", "Android");
            c.setRequestProperty("Accept-Encoding", "identity");
            if (at > 0) c.setRequestProperty("Range", "bytes=" + at + "-");
            int code = c.getResponseCode();
            if (code == 403 || code == 404 || code == 410) throw new Gone();
            if (code == 200) at = 0;
            else if (code != 206) throw new IOException("status " + code);
            // A network's sign-in page would answer too, with something else.
            if (c.getContentLengthLong() != size - at) throw new IOException("length " + c.getContentLengthLong());
            try {
                Os.ftruncate(f.getFileDescriptor(), at);
                Os.lseek(f.getFileDescriptor(), at, OsConstants.SEEK_SET);
            } catch (ErrnoException e) {
                throw new Full(e);
            }
            try (InputStream in = c.getInputStream()) {
                FileOutputStream out = new FileOutputStream(f.getFileDescriptor());
                byte[] b = new byte[1 << 18];
                for (int n; at < size && (n = in.read(b, 0, (int) Math.min(b.length, size - at))) > 0; ) {
                    try {
                        out.write(b, 0, n);
                    } catch (IOException e) {
                        throw new Full(e);
                    }
                    at += n;
                    if (!progress.at(at, size, false)) throw new InterruptedException();
                }
            }
            return at;
        } finally {
            c.disconnect();
        }
    }

    /** Some of its bytes, which are not checked: that is up to who reads the image. */
    byte[] piece(long at, int n) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(15000);
        c.setRequestProperty("User-Agent", "Android");
        c.setRequestProperty("Accept-Encoding", "identity");
        c.setRequestProperty("Range", "bytes=" + at + "-" + (at + n - 1));
        int code = c.getResponseCode();
        if (code == 403 || code == 404 || code == 410) throw new Gone();
        if (code != 206 || c.getContentLengthLong() != n) throw new IOException("status " + code + ", length " + c.getContentLengthLong());
        byte[] b = new byte[n];
        try (InputStream in = c.getInputStream()) {  // read to its end, the connection serves the next one too
            new java.io.DataInputStream(in).readFully(b);
        }
        return b;
    }

    /**
     * A file from elsewhere can be anything: only these very bytes will do. Microsoft's images are checked against the
     * SHA-256 in the list; Tiny11, which comes over HTTPS, against the SHA-1 and MD5 archive.org lists beside it.
     */
    void check(Context ctx, Uri file, Progress progress) throws IOException, InterruptedException {
        MessageDigest d, m;
        try {
            d = MessageDigest.getInstance(sha256 != null ? "SHA-256" : "SHA-1");
            m = sha256 == null ? MessageDigest.getInstance("MD5") : null;
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
        try (ParcelFileDescriptor f = ctx.getContentResolver().openFileDescriptor(file, "r")) {
            if (f == null) throw new IOException();
            FileInputStream in = new FileInputStream(f.getFileDescriptor());
            byte[] b = new byte[1 << 20];
            long at = 0;
            for (int n; (n = in.read(b)) > 0; ) {
                d.update(b, 0, n);
                if (m != null) m.update(b, 0, n);
                at += n;
                if (!progress.at(at, size, false)) throw new InterruptedException();
            }
        }
        if (!hex(d.digest()).equals(sha256 != null ? sha256 : sha1)) throw new Damaged();
        if (m != null && !hex(m.digest()).equals(md5)) throw new Damaged();
    }

    private static String hex(byte[] bytes) {
        StringBuilder hex = new StringBuilder();
        for (byte x : bytes) hex.append(String.format("%02x", x));
        return hex.toString();
    }

    /** From here on it is a file like any other in the folder. */
    static void publish(Context ctx, Uri file) {
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.IS_PENDING, 0);
        ctx.getContentResolver().update(file, v, null, null);
    }
}
