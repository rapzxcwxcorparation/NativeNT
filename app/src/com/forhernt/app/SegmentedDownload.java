package com.forhernt.app;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Multi-connection downloader in the manner of Mister Download Manager: eight HTTP range requests at once, fixed
 * chunks handed to whichever connection is free, every connection writing directly at its offset in one file, and a
 * small state file for a crash-safe resume. No joining step and no second copy on disk.
 */
final class SegmentedDownload {
    static final int CONNECTIONS = 8;
    static final int CHUNK = 8 << 20;  // 8 MiB: big enough for few requests, small enough for a fast tail
    private static final int BUFFER = 256 << 10, MAGIC = 0x46484431, VERSION = 1;

    interface Sink {
        void write(long at, byte[] b, int off, int len) throws IOException;
        void truncate(long length) throws IOException;
        void sync() throws IOException;
    }

    interface Progress {
        /** False ends the download. */
        boolean at(long done, long total);
    }

    static final class Gone extends IOException {
        Gone() {
            super("gone");
        }
    }

    /** Writing failed: the disk's fault, not the network's. */
    static final class Full extends IOException {
        Full(Throwable cause) {
            super(String.valueOf(cause.getMessage()), cause);
        }
    }

    /** The server answered a range request with the whole file. */
    static final class NoRanges extends IOException {
        NoRanges() {
            super("ranges not supported");
        }
    }

    private SegmentedDownload() { }

    /** Checks that the server serves byte ranges of this exact file and returns its validator, or null. */
    static String probe(String url, long size) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(15000);
            c.setReadTimeout(20000);
            c.setRequestProperty("User-Agent", "Android");
            c.setRequestProperty("Accept-Encoding", "identity");
            c.setRequestProperty("Range", "bytes=0-0");
            int code = c.getResponseCode();
            if (code == 403 || code == 404 || code == 410) throw new Gone();
            if (code == 200) throw new NoRanges();
            if (code != 206) throw new IOException("status " + code);
            long[] range = contentRange(c.getHeaderField("Content-Range"));
            if (range == null || range[0] != 0 || range[1] != 0 || range[2] != size)
                throw new IOException("range " + c.getHeaderField("Content-Range"));
            long length = c.getContentLengthLong();
            if (length >= 0 && length != 1) throw new IOException("length " + length);
            try (InputStream in = c.getInputStream()) {
                if (in.read() < 0) throw new IOException("empty range");
            }
            return validator(c);
        } finally {
            c.disconnect();
        }
    }

    private static String validator(HttpURLConnection c) {
        String tag = c.getHeaderField("ETag");
        if (tag != null && !tag.isEmpty() && !tag.startsWith("W/")) return tag;
        String modified = c.getHeaderField("Last-Modified");
        return modified == null || modified.isEmpty() ? null : modified;
    }

    /** Bytes from-to/total of a Content-Range header, or null. */
    private static long[] contentRange(String value) {
        if (value == null || !value.startsWith("bytes ")) return null;
        String body = value.substring(6).trim();
        int dash = body.indexOf('-'), slash = body.indexOf('/');
        if (dash < 0 || slash < dash) return null;
        try {
            return new long[] {Long.parseLong(body.substring(0, dash).trim()), Long.parseLong(body.substring(dash + 1, slash).trim()),
                    Long.parseLong(body.substring(slash + 1).trim())};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** What is known of a download between attempts and runs. */
    static final class State {
        final String url, validator;
        final long size;
        final int chunk, count;
        final boolean[] done, claimed;
        final long[] cursor;
        private long doneBytes;

        private State(String url, long size, String validator) {
            this.url = url;
            this.size = size;
            this.validator = validator == null ? "" : validator;
            this.chunk = CHUNK;
            this.count = (int) ((size + chunk - 1) / chunk);
            this.done = new boolean[count];
            this.claimed = new boolean[count];
            this.cursor = new long[count];
            for (int i = 0; i < count; i++) cursor[i] = start(i);
        }

        long start(int i) {
            return (long) i * chunk;
        }

        static State fresh(String url, long size, String validator) {
            return new State(url, size, validator);
        }

        long end(int i) {
            return Math.min(size, start(i) + chunk);
        }

        synchronized long done() {
            return doneBytes;
        }

        synchronized boolean complete() {
            return doneBytes == size;
        }

        synchronized int unfinished() {
            int n = 0;
            for (boolean d : done) if (!d) n++;
            return n;
        }

        synchronized int claim() {
            for (int i = 0; i < count; i++) {
                if (!done[i] && !claimed[i]) {
                    claimed[i] = true;
                    return i;
                }
            }
            return -1;
        }

        synchronized void clearClaims() {
            java.util.Arrays.fill(claimed, false);
        }

        synchronized long cursor(int i) {
            return cursor[i];
        }

        synchronized void advance(int i, long at) {
            long end = end(i);
            if (at > end) at = end;
            if (at > cursor[i]) {
                doneBytes += at - cursor[i];
                cursor[i] = at;
                if (at == end) done[i] = true;
            }
        }

        synchronized void finish(int i) {
            long end = end(i);
            if (!done[i]) {
                if (end > cursor[i]) doneBytes += end - cursor[i];
                cursor[i] = end;
                done[i] = true;
            }
            claimed[i] = false;
        }

        /** Keeps a contiguous prefix made by the old single-connection download. */
        synchronized void adoptPrefix(long prefix) {
            doneBytes = 0;
            for (int i = 0; i < count; i++) {
                long s = start(i), e = end(i);
                if (e <= prefix) {
                    cursor[i] = e;
                    done[i] = true;
                    doneBytes += e - s;
                } else if (s < prefix) {
                    cursor[i] = prefix;
                    done[i] = false;
                    doneBytes += prefix - s;
                } else {
                    cursor[i] = s;
                    done[i] = false;
                }
                claimed[i] = false;
            }
        }

        private synchronized byte[] encode() throws IOException {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream(256);
            try (DataOutputStream out = new DataOutputStream(bytes)) {
                out.writeInt(MAGIC);
                out.writeInt(VERSION);
                out.writeUTF(url);
                out.writeLong(size);
                out.writeInt(chunk);
                out.writeUTF(validator);
                out.writeInt(count);
                int left = 0;
                for (int i = 0; i < count; i++) if (!done[i]) left++;
                out.writeInt(left);
                for (int i = 0; i < count; i++) {
                    if (done[i]) continue;
                    out.writeInt(i);
                    out.writeLong(cursor[i]);
                }
            }
            return bytes.toByteArray();
        }

        void save(File file) throws Full {
            final byte[] bytes;
            try {
                bytes = encode();
            } catch (IOException e) {
                throw new Full(e);
            }
            File dir = file.getParentFile();
            if (dir != null) dir.mkdirs();
            File tmp = new File(file.getPath() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(bytes);
            } catch (IOException e) {
                tmp.delete();
                throw new Full(e);
            }
            if (!tmp.renameTo(file)) {
                file.delete();
                if (!tmp.renameTo(file)) {
                    tmp.delete();
                    throw new Full(new IOException("cannot save " + file));
                }
            }
        }

        private static State read(File file, String url, long size, String validator, boolean checkValidator, boolean needCursor) throws IOException {
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(file)))) {
                if (in.readInt() != MAGIC || in.readInt() != VERSION) return null;
                String savedUrl = in.readUTF();
                if (!savedUrl.equals(url) || in.readLong() != size || in.readInt() != CHUNK) return null;
                String savedValidator = in.readUTF();
                if (checkValidator && !Objects.equals(savedValidator, validator == null ? "" : validator)) return null;
                int n = in.readInt(), expected = (int) ((size + CHUNK - 1) / CHUNK);
                if (n != expected) return null;
                State state = new State(url, size, savedValidator);
                int left = in.readInt();
                if (left < 0 || left > n) return null;
                boolean[] seen = new boolean[n];
                for (int k = 0; k < left; k++) {
                    int i = in.readInt();
                    long at = in.readLong();
                    if (i < 0 || i >= n || seen[i]) return null;
                    seen[i] = true;
                    if (at < state.start(i) || at > state.end(i)) return null;
                    state.cursor[i] = at;
                }
                if (needCursor) {
                    for (int i = 0; i < n; i++) {
                        long s = state.start(i), e = state.end(i);
                        if (!seen[i]) {
                            state.cursor[i] = e;
                            state.done[i] = true;
                            state.doneBytes += e - s;
                        } else {
                            state.doneBytes += state.cursor[i] - s;
                        }
                    }
                }
                return state;
            } catch (EOFException e) {
                return null;
            }
        }

        /** A saved state for this exact file and server version, or null to start anew. */
        static State load(File file, String url, long size, String validator) {
            if (!file.isFile()) return null;
            try {
                return read(file, url, size, validator, true, true);
            } catch (IOException e) {
                return null;
            }
        }

        /** Bytes the state file says are already down: -1 without a state file, -2 for one that cannot be used. */
        static long savedDone(File file, String url, long size) {
            if (!file.isFile()) return -1;
            try {
                State state = read(file, url, size, null, false, true);
                return state == null ? -2 : state.doneBytes;
            } catch (IOException e) {
                return -2;
            }
        }
    }

    private static final class Active {
        private final List<HttpURLConnection> all = new ArrayList<>();
        private boolean closed;

        synchronized boolean add(HttpURLConnection c) {
            if (closed) return false;
            all.add(c);
            return true;
        }

        synchronized void remove(HttpURLConnection c) {
            all.remove(c);
        }

        void closeAll() {
            HttpURLConnection[] copy;
            synchronized (this) {
                closed = true;
                copy = all.toArray(new HttpURLConnection[0]);
            }
            for (HttpURLConnection c : copy) {
                try {
                    c.disconnect();
                } catch (RuntimeException ignored) {
                }
            }
        }
    }

    private static void fetch(State st, int idx, Sink sink, Active active, AtomicBoolean stop) throws IOException {
        long from = st.cursor(idx), end = st.end(idx);
        if (from >= end) return;
        HttpURLConnection c = (HttpURLConnection) new URL(st.url).openConnection();
        if (!active.add(c)) {
            c.disconnect();
            return;
        }
        try {
            c.setConnectTimeout(15000);
            c.setReadTimeout(20000);
            c.setRequestProperty("User-Agent", "Android");
            c.setRequestProperty("Accept-Encoding", "identity");
            c.setRequestProperty("Range", "bytes=" + from + "-" + (end - 1));
            if (!st.validator.isEmpty()) c.setRequestProperty("If-Range", st.validator);
            int code = c.getResponseCode();
            if (code == 403 || code == 404 || code == 410) throw new Gone();
            if (code == 200) throw new NoRanges();
            if (code != 206) throw new IOException("status " + code);
            long[] range = contentRange(c.getHeaderField("Content-Range"));
            if (range == null || range[0] != from || range[1] != end - 1 || range[2] != st.size)
                throw new IOException("range " + c.getHeaderField("Content-Range"));
            long length = c.getContentLengthLong();
            if (length >= 0 && length != end - from) throw new IOException("length " + length);
            try (InputStream in = c.getInputStream()) {
                byte[] buffer = new byte[BUFFER];
                long at = from;
                while (at < end) {
                    if (stop.get()) return;
                    int n = in.read(buffer, 0, (int) Math.min(buffer.length, end - at));
                    if (n < 0) throw new IOException("short range");
                    if (n == 0) continue;
                    sink.write(at, buffer, 0, n);
                    at += n;
                    st.advance(idx, at);
                }
            }
        } finally {
            active.remove(c);
            c.disconnect();
        }
    }

    /** Downloads all unfinished chunks over up to CONNECTIONS connections, saving state as it goes. */
    static void run(State st, Sink sink, File stateFile, Progress progress) throws IOException, InterruptedException {
        st.clearClaims();
        final int workers = Math.min(CONNECTIONS, st.unfinished());
        if (workers <= 0) return;
        final Active active = new Active();
        final AtomicBoolean stop = new AtomicBoolean();
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread[] threads = new Thread[workers];
        for (int i = 0; i < workers; i++) {
            final int number = i + 1;
            threads[i] = new Thread(() -> {
                try {
                    while (!stop.get()) {
                        int idx = st.claim();
                        if (idx < 0) return;
                        fetch(st, idx, sink, active, stop);
                        if (stop.get()) return;
                        if (st.cursor(idx) < st.end(idx)) throw new IOException("incomplete range");
                        st.finish(idx);
                    }
                } catch (Throwable t) {
                    failure.compareAndSet(null, t);
                    stop.set(true);
                    active.closeAll();
                }
            }, "nativent-download-" + number);
            threads[i].setDaemon(true);
            threads[i].start();
        }
        boolean cancelled = false, interrupted = false;
        long lastSave = System.nanoTime();
        try {
            while (true) {
                if (!progress.at(st.done(), st.size)) {
                    cancelled = true;
                    break;
                }
                if (failure.get() != null) break;
                boolean alive = false;
                for (Thread t : threads) if (t.isAlive()) {
                    alive = true;
                    break;
                }
                if (!alive) break;
                long now = System.nanoTime();
                if (now - lastSave >= 500_000_000L) {
                    st.save(stateFile);
                    lastSave = now;
                }
                try {
                    Thread.sleep(100);
                } catch (InterruptedException e) {
                    interrupted = true;
                    break;
                }
            }
        } finally {
            stop.set(true);
            active.closeAll();
            for (Thread t : threads) {
                while (t.isAlive()) {
                    try {
                        t.join();
                    } catch (InterruptedException e) {
                        interrupted = true;
                    }
                }
            }
            try {
                st.save(stateFile);
            } catch (Full e) {
                if (failure.get() == null) failure.set(e);
            }
        }
        if (interrupted || cancelled) throw new InterruptedException();
        Throwable t = failure.get();
        if (t != null) {
            if (t instanceof Gone) throw (Gone) t;
            if (t instanceof NoRanges) throw (NoRanges) t;
            if (t instanceof Full) throw (Full) t;
            if (t instanceof IOException) throw (IOException) t;
            if (t instanceof RuntimeException) throw (RuntimeException) t;
            if (t instanceof Error) throw (Error) t;
            throw new IOException(t);
        }
        if (!st.complete()) throw new IOException("download incomplete");
        sink.sync();
    }
}
