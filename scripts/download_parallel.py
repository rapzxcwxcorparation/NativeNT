#!/usr/bin/env python3
"""Downloads one file over several connections at once, like Mister Download Manager.

    download_parallel.py URL SIZE OUT

Ranges of 8 MiB are fetched by up to 8 connections at once, each writing straight at its offset in OUT.
OUT.parts records finished chunks and the cursor inside unfinished ones, so an interrupted run continues
where it stopped. OUT.progress holds the bytes down for setup windows. Servers without byte ranges get
one ordinary request. Uses only the Python standard library.
"""
import http.client
import json
import os
import re
import sys
import threading
import time
import urllib.error
import urllib.request

CONNECTIONS = 8
CHUNK = 8 << 20
BUFFER = 256 << 10
ATTEMPTS = 6
RETRIES = 4
RANGE = re.compile(r"^bytes (\d+)-(\d+)/(\d+)$", re.IGNORECASE)


class Gone(Exception):
    """The server says the file is not there."""


class NoRanges(Exception):
    """The server answered a range request with the whole file."""


class Failed(Exception):
    """The download did not finish."""


class AttemptFailed(Exception):
    """One connection or one attempt broke; the state kept so far can try again."""


def _request(url, start=None, end=None, validator=None):
    headers = {"User-Agent": "Android", "Accept-Encoding": "identity"}
    if start is not None:
        headers["Range"] = "bytes=%d-%d" % (start, end)
        if validator:
            headers["If-Range"] = validator
    return urllib.request.Request(url, headers=headers)


def _validator(resp):
    tag = resp.headers.get("ETag")
    if tag and not tag.startswith("W/"):
        return tag
    return resp.headers.get("Last-Modified") or ""


def probe(url, size):
    """Returns (validator, final_url); raises Gone, NoRanges or AttemptFailed."""
    try:
        with urllib.request.urlopen(_request(url, 0, 0), timeout=30) as resp:
            if resp.status == 200:
                raise NoRanges()
            if resp.status != 206:
                raise AttemptFailed("status %s" % resp.status)
            match = RANGE.match(resp.headers.get("Content-Range", "").strip())
            if not match or [int(x) for x in match.groups()] != [0, 0, size]:
                raise AttemptFailed("range %r" % resp.headers.get("Content-Range"))
            length = resp.headers.get("Content-Length")
            if length is not None and int(length) != 1:
                raise AttemptFailed("length %s" % length)
            resp.read(1)
            return _validator(resp), resp.geturl()
    except urllib.error.HTTPError as e:
        if e.code in (403, 404, 410):
            raise Gone(str(e))
        raise AttemptFailed("status %d" % e.code)
    except (urllib.error.URLError, OSError, ValueError) as e:
        raise AttemptFailed(str(e))


def _probe_retry(url, size):
    for attempt in range(ATTEMPTS):
        try:
            return probe(url, size)
        except Gone:
            raise
        except AttemptFailed as e:
            if attempt == ATTEMPTS - 1:
                raise Failed(str(e))
            time.sleep(min(15, 2 * (attempt + 1)))


class State:
    def __init__(self, url, size, validator):
        self.url = url
        self.size = size
        self.validator = validator or ""
        self.chunk = CHUNK
        self.count = (size + CHUNK - 1) // CHUNK
        self.done = set()
        self.cursor = {}
        self.claimed = set()
        self.lock = threading.Lock()
        self.done_bytes = 0

    def start(self, i):
        return i * self.chunk

    def end(self, i):
        return min(self.size, self.start(i) + self.chunk)

    @classmethod
    def path(cls, out):
        return out + ".parts"

    @classmethod
    def load(cls, out, url, size, validator):
        try:
            with open(cls.path(out), "r", encoding="utf-8") as f:
                data = json.load(f)
        except (OSError, ValueError):
            return None
        if not isinstance(data, dict):
            return None
        if (data.get("version") != 1 or data.get("url") != url or data.get("size") != size
                or data.get("chunk") != CHUNK or data.get("validator", "") != (validator or "")):
            return None
        done = data.get("done")
        cursor = data.get("cursor")
        if not isinstance(done, list) or not isinstance(cursor, dict):
            return None
        st = cls(url, size, validator)
        try:
            for i in done:
                if not isinstance(i, int) or not 0 <= i < st.count:
                    return None
                st.done.add(i)
            for key, at in cursor.items():
                i = int(key)
                if i in st.done or not 0 <= i < st.count or not st.start(i) <= at <= st.end(i):
                    return None
                st.cursor[i] = at
        except (TypeError, ValueError):
            return None
        st.done_bytes = sum(st.end(i) - st.start(i) for i in st.done)
        st.done_bytes += sum(at - st.start(i) for i, at in st.cursor.items())
        return st

    def adopt_prefix(self, prefix):
        prefix = max(0, min(prefix, self.size))
        for i in range(self.count):
            s, e = self.start(i), self.end(i)
            if e <= prefix:
                self.done.add(i)
                self.done_bytes += e - s
            elif s < prefix:
                self.cursor[i] = prefix
                self.done_bytes += prefix - s

    def snapshot(self):
        with self.lock:
            return {
                "version": 1, "url": self.url, "size": self.size, "chunk": self.chunk,
                "validator": self.validator, "done": sorted(self.done),
                "cursor": {str(i): at for i, at in self.cursor.items()},
            }

    def save(self, out):
        data = self.snapshot()
        tmp = self.path(out) + ".tmp"
        with open(tmp, "w", encoding="utf-8") as f:
            json.dump(data, f, separators=(",", ":"))
        os.replace(tmp, self.path(out))

    def done_now(self):
        with self.lock:
            return self.done_bytes


def _write_all(handle, at, data):
    handle.seek(at)
    view = memoryview(data)
    while view:
        n = handle.write(view)
        if not n:
            raise OSError("short disk write")
        view = view[n:]


def _fetch_chunk(out, state, idx, final_url, stop, failure):
    start, end = state.start(idx), state.end(idx)
    with state.lock:
        at = state.cursor.get(idx, start)
    failures = 0
    try:
        with open(out, "r+b", buffering=0) as handle:
            while at < end:
                if stop.is_set():
                    return
                error = None
                try:
                    with urllib.request.urlopen(_request(final_url, at, end - 1, state.validator), timeout=30) as resp:
                        if resp.status == 200:
                            raise NoRanges()
                        if resp.status != 206:
                            raise AttemptFailed("status %s" % resp.status)
                        match = RANGE.match(resp.headers.get("Content-Range", "").strip())
                        if not match or [int(x) for x in match.groups()] != [at, end - 1, state.size]:
                            raise AttemptFailed("range %r" % resp.headers.get("Content-Range"))
                        length = resp.headers.get("Content-Length")
                        if length is not None and int(length) != end - at:
                            raise AttemptFailed("length %s" % length)
                        while at < end:
                            if stop.is_set():
                                return
                            data = resp.read(min(BUFFER, end - at))
                            if not data:
                                raise AttemptFailed("short range")
                            _write_all(handle, at, data)
                            at += len(data)
                            failures = 0
                            with state.lock:
                                state.cursor[idx] = at
                                state.done_bytes += len(data)
                except (Gone, NoRanges):
                    raise
                except urllib.error.HTTPError as e:
                    if e.code in (403, 404, 410):
                        raise Gone(str(e))
                    error = AttemptFailed("status %d" % e.code)
                except (AttemptFailed, urllib.error.URLError, http.client.HTTPException, OSError, ValueError) as e:
                    error = AttemptFailed(str(e))
                if error is not None:
                    if stop.is_set():
                        return
                    failures += 1
                    if failures >= RETRIES:
                        raise error
                    time.sleep(min(4, 0.5 * (2 ** (failures - 1))))
        with state.lock:
            if idx not in state.done:
                state.done.add(idx)
                state.cursor.pop(idx, None)
            state.claimed.discard(idx)
    except BaseException as e:
        failure.append(e)
        stop.set()


def _write_progress(path, done):
    try:
        tmp = path + ".tmp"
        with open(tmp, "w", encoding="ascii") as f:
            f.write(str(done))
        os.replace(tmp, path)
    except OSError:
        pass


def _terminal_progress(done, total):
    if not sys.stderr.isatty():
        return
    sys.stderr.write("\rDownloading: %.0f of %.0f MB (%.0f%%)" % (done / 1e6, total / 1e6, 100.0 * done / total))
    sys.stderr.flush()


def _run(out, state, final_url, progress_path, connections):
    """One attempt over the unfinished chunks. Raises Gone, NoRanges or AttemptFailed."""
    stop = threading.Event()
    failure = []
    threads = []
    with state.lock:
        state.claimed.clear()

    def worker():
        try:
            while not stop.is_set():
                with state.lock:
                    idx = next((i for i in range(state.count) if i not in state.done and i not in state.claimed), None)
                    if idx is None:
                        return
                    state.claimed.add(idx)
                _fetch_chunk(out, state, idx, final_url, stop, failure)
                if stop.is_set() or failure:
                    return
        except BaseException as e:
            failure.append(e)
            stop.set()

    for n in range(min(connections, state.count - len(state.done))):
        t = threading.Thread(target=worker, name="forhernt-download-%d" % (n + 1), daemon=True)
        t.start()
        threads.append(t)

    last_save = time.monotonic()
    try:
        while True:
            if failure:
                break
            if not any(t.is_alive() for t in threads):
                break
            now = time.monotonic()
            if progress_path:
                _write_progress(progress_path, state.done_now())
            _terminal_progress(state.done_now(), state.size)
            if now - last_save >= 0.5:
                state.save(out)
                last_save = now
            time.sleep(0.1)
    except KeyboardInterrupt:
        stop.set()
        for t in threads:
            t.join()
        state.save(out)
        raise
    finally:
        stop.set()
        for t in threads:
            t.join()
        state.save(out)
        if progress_path:
            _write_progress(progress_path, state.done_now())
        if sys.stderr.isatty():
            sys.stderr.write("\n")
            sys.stderr.flush()
    if failure:
        e = failure[0]
        if isinstance(e, (Gone, NoRanges)):
            raise e
        raise AttemptFailed(str(e))
    if len(state.done) != state.count:
        raise AttemptFailed("download incomplete")


def _single_stream(url, size, out, progress_path):
    """One ordinary request, for servers without byte ranges."""
    tmp = out + ".single"
    try:
        with urllib.request.urlopen(_request(url), timeout=60) as resp:
            if resp.status != 200:
                raise AttemptFailed("status %s" % resp.status)
            done = 0
            last = 0.0
            with open(tmp, "wb") as f:
                while True:
                    data = resp.read(BUFFER)
                    if not data:
                        break
                    f.write(data)
                    done += len(data)
                    if time.monotonic() - last >= 0.25:
                        last = time.monotonic()
                        if progress_path:
                            _write_progress(progress_path, done)
                        _terminal_progress(done, size)
            if done != size:
                raise AttemptFailed("got %d bytes, expected %d" % (done, size))
        os.replace(tmp, out)
        if sys.stderr.isatty():
            sys.stderr.write("\n")
            sys.stderr.flush()
    except urllib.error.HTTPError as e:
        try:
            os.remove(tmp)
        except OSError:
            pass
        if e.code in (403, 404, 410):
            raise Gone(str(e))
        raise AttemptFailed("status %d" % e.code)
    except Gone:
        try:
            os.remove(tmp)
        except OSError:
            pass
        raise
    except (urllib.error.URLError, http.client.HTTPException, OSError) as e:
        try:
            os.remove(tmp)
        except OSError:
            pass
        raise AttemptFailed(str(e))


def download(url, size, out, connections=CONNECTIONS, show_progress=True):
    """Downloads url to out, resuming if OUT.parts fits. Raises Gone or Failed."""
    if size <= 0:
        raise ValueError("size must be positive")
    folder = os.path.dirname(os.path.abspath(out))
    if folder:
        os.makedirs(folder, exist_ok=True)
    progress_path = out + ".progress" if show_progress else None
    state_path = State.path(out)
    try:
        validator, final_url = _probe_retry(url, size)
        ranges = True
    except NoRanges:
        ranges = False
        validator = final_url = None
    if not ranges:
        if os.path.exists(state_path):
            try:
                os.remove(state_path)
            except OSError:
                pass
            open(out, "wb").close()
        for attempt in range(ATTEMPTS):
            try:
                _single_stream(url, size, out, progress_path)
                break
            except Gone:
                raise
            except AttemptFailed as e:
                if attempt == ATTEMPTS - 1:
                    raise Failed(str(e))
                time.sleep(min(15, 2 * (attempt + 1)))
    else:
        state = State.load(out, url, size, validator)
        if state is None:
            old_state = os.path.exists(state_path)
            state = State(url, size, validator)
            if old_state:
                open(out, "wb").close()
            else:
                try:
                    have = os.path.getsize(out)
                except OSError:
                    have = 0
                if have > size:
                    have = 0
                if have > 0:
                    state.adopt_prefix(have)
                else:
                    open(out, "wb").close()
        elif os.path.exists(out) and os.path.getsize(out) == 0 and state.done_bytes > 0:
            state = State(url, size, validator)
            open(out, "wb").close()
        elif not os.path.exists(out):
            open(out, "wb").close()
        state.save(out)
        for attempt in range(ATTEMPTS):
            if attempt:
                time.sleep(min(15, 2 * attempt))
                try:
                    new_validator, new_url = probe(url, size)
                except Gone:
                    raise
                except NoRanges:
                    try:
                        os.remove(state_path)
                    except OSError:
                        pass
                    open(out, "wb").close()
                    try:
                        _single_stream(url, size, out, progress_path)
                        break
                    except Gone:
                        raise
                    except AttemptFailed as e:
                        if attempt == ATTEMPTS - 1:
                            raise Failed(str(e))
                        continue
                except AttemptFailed as e:
                    if attempt == ATTEMPTS - 1:
                        raise Failed(str(e))
                    continue
                if new_validator != validator:
                    validator, final_url = new_validator, new_url
                    state = State(url, size, validator)
                    open(out, "wb").close()
                    state.save(out)
                else:
                    final_url = new_url
            try:
                _run(out, state, final_url, progress_path, max(1, int(connections)))
                break
            except Gone:
                raise
            except NoRanges:
                try:
                    os.remove(state_path)
                except OSError:
                    pass
                open(out, "wb").close()
                try:
                    _single_stream(url, size, out, progress_path)
                    break
                except Gone:
                    raise
                except AttemptFailed as e:
                    if attempt == ATTEMPTS - 1:
                        raise Failed(str(e))
                continue
            except AttemptFailed as e:
                if attempt == ATTEMPTS - 1:
                    raise Failed(str(e))
        if not os.path.exists(out) or os.path.getsize(out) != size:
            raise Failed("download incomplete")
        try:
            os.remove(state_path)
        except OSError:
            pass
    if progress_path and os.path.exists(progress_path):
        try:
            os.remove(progress_path)
        except OSError:
            pass


def main(argv):
    if len(argv) != 4:
        print("usage: download_parallel.py URL SIZE OUT", file=sys.stderr)
        return 2
    url, out = argv[1], argv[3]
    try:
        size = int(argv[2])
    except ValueError:
        print("download_parallel.py: SIZE is not a number: %r" % argv[2], file=sys.stderr)
        return 2
    try:
        download(url, size, out)
    except Gone as e:
        print("download: the file is no longer there: %s" % e, file=sys.stderr)
        return 1
    except Failed as e:
        print("download: %s" % e, file=sys.stderr)
        return 1
    except (OSError, ValueError) as e:
        print("download: %s" % e, file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
