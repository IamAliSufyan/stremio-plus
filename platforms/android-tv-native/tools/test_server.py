#!/usr/bin/env python3
"""Local stand-in for Stremio's account server, two addons, PNGs, and test media."""
import argparse, hashlib, json, os, re, struct, threading, time, urllib.parse, zlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

STORE, LOCK = {}, threading.Lock()
MOVIES = [f"tstm{i}" for i in range(1, 9)]
NAMES = ["One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight"]
MOVIE_URLS = {"tstm1": "/media/stereo.mp4", "tstm2": "/media/surround.mp4", "tstm3": "/fail/403",
              "tstm4": "/fail/404", "tstm5": "/slow/stereo.mp4", "tstm6": "/drop/stereo.mp4"}
SEASONS = [(0, 2), (1, 12), (2, 5), (3, 1), (4, 35)]


def make_png(w, h, r, g, b):
    def chunk(t, d):
        return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xFFFFFFFF)
    raw = (b"\x00" + bytes([r, g, b]) * w) * h
    ihdr = struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr) + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b"")


def build_catalog(base):
    metas = [{"id": m, "type": "movie", "name": f"Test Movie {NAMES[i]}", "runtime": "45 min",
              "imdbRating": f"{7.2 + i * 0.2:.1f}", "releaseInfo": str(2018 + i), "genres": ["Drama", "Sci-Fi"],
              "description": f"Made-up test movie {NAMES[i]} for local playback.",
              "poster": f"{base}/pic/{m}.png", "background": f"{base}/pic/{m}-bg.png?w=640&h=360"}
             for i, m in enumerate(MOVIES)]
    metas[4]["logo"] = f"{base}/pic/{metas[4]['id']}-logo.png?w=500&h=120"    # the only title with a logo: a plain bar
    # One title with everything the title page can show: people, a trailer and a synopsis too long for three lines.
    metas[2].update(director=["Made-up Director"], cast=[f"Test Person {n}" for n in ("One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight")],
                    trailers=[{"source": "test-trailer", "type": "Trailer"}],
                    description="A long made-up synopsis that does not fit on the title page. " * 24 + "The end.")
    videos = []
    for s, count in SEASONS:
        for e in range(1, count + 1):
            vid = f"tsts1:{s}:{e}"
            yr = "2099" if (s == 2 and e == count) else str(2020 + s)
            v = {"id": vid, "name": f"Special {e}" if s == 0 else f"Episode {e}", "season": s, "episode": e,
                 "released": f"{yr}-01-{e:02d}T00:00:00.000Z",
                 "overview": f"First sentence for {vid}. Second sentence describes the test plot.",
                 "thumbnail": f"{base}/pic/ep-{s}-{e}.png?w=320&h=180"}
            if not (s == 1 and e == 2):
                v["rating"] = "0" if (e % 4 == 0) else "8.6"
            videos.append(v)
    show = {"id": "tsts1", "type": "series", "name": "Test Show", "runtime": "45 min", "imdbRating": "8.6",
            "releaseInfo": "2020-2024", "genres": ["Drama", "Mystery"],
            "description": "Made-up test series with specials and future episodes.",
            "poster": f"{base}/pic/tsts1.png", "background": f"{base}/pic/tsts1-bg.png?w=640&h=360", "videos": videos}
    return metas, show


def build_streams(base, addon2, vid):
    if vid == "tsts1:1:7":
        return []
    lbl = vid.replace(":", ".")
    if addon2:
        return [{"name": "Slow 720p", "title": f"{lbl}.Slow.720p.mkv\n👤 40 💾 900 MB",
                 "url": f"{base}/media/surround.mp4", "behaviorHints": {"bingeGroup": "test-720p"}}]
    p = MOVIE_URLS.get(vid, "/media/stereo.mp4")
    if vid == "tsts1:1:5":
        return [{"name": "Test 720p", "title": f"{lbl}.720p.mkv\n👤 85 💾 800 MB",
                 "url": f"{base}{p}", "behaviorHints": {"bingeGroup": "test-720p"}}]
    return [
        {"name": "Test 1080p", "title": f"{lbl}.1080p.mkv\n👤 120 💾 1.4 GB", "url": f"{base}{p}", "behaviorHints": {"bingeGroup": "test-1080p"}},
        {"name": "Test 720p", "title": f"{lbl}.720p.mkv\n👤 85 💾 800 MB", "url": f"{base}{p}", "behaviorHints": {"bingeGroup": "test-720p"}},
        {"name": "Test 4K", "title": f"{lbl}.2160p.mkv\n👤 15 💾 8.2 GB", "url": f"{base}{p}", "behaviorHints": {"bingeGroup": "test-4k"}},
    ]


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        print(f"{self.command} {self.path} -> {args[1] if len(args) > 1 else ''}", flush=True)

    def send_bytes(self, code, ctype, data, extra=None):
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(data)))
        for k, v in (extra or {}).items():
            self.send_header(k, v)
        self.end_headers()
        if self.command != "HEAD" and data:
            self.wfile.write(data)

    def send_json(self, obj, code=200): self.send_bytes(code, "application/json", json.dumps(obj).encode())
    def base_url(self): return f"http://127.0.0.1:{self.server.server_port}"
    def do_HEAD(self): self.do_GET()

    def manifests(self):
        m1 = {"id": "test.catalog", "version": "1.0.0", "name": "Test Catalog", "types": ["movie", "series"],
              "resources": ["catalog", "meta", "stream"], "idPrefixes": ["tst"],
              "catalogs": [{"type": "movie", "id": "test-movies", "name": "Test Movies", "extra": [{"name": "search"}], "extraSupported": ["search"]},
                           {"type": "series", "id": "test-shows", "name": "Test Shows", "extra": [{"name": "search"}], "extraSupported": ["search"]}]}
        m2 = {"id": "test.streams", "version": "1.0.0", "name": "Test Streams", "types": ["movie", "series"],
              "resources": ["stream"], "idPrefixes": ["tst"], "catalogs": []}
        return m1, m2

    def do_POST(self):
        path = urllib.parse.urlparse(self.path).path
        n = int(self.headers.get("Content-Length", "0"))
        data = json.loads(self.rfile.read(n).decode()) if n else {}
        if path == "/api/addonCollectionGet":
            b, (m1, m2) = self.base_url(), self.manifests()
            self.send_json({"result": {"addons": [
                {"transportUrl": f"{b}/addon/manifest.json", "manifest": m1},
                {"transportUrl": f"{b}/addon2/manifest.json", "manifest": m2},
            ], "lastModified": "2026-01-01T00:00:00.000Z"}})
        elif path == "/api/datastoreGet":
            time.sleep(self.server.delay)
            with LOCK:
                items = list(STORE.values()) if data.get("all") else [STORE[i] for i in data.get("ids", []) if i in STORE]
            self.send_json({"result": items})
        elif path == "/api/datastorePut":
            with LOCK:
                for it in data.get("changes", []):
                    if "_id" in it:
                        STORE[it["_id"]] = it
            self.send_json({"result": {"success": True}})
        elif path == "/seed" and isinstance(data, list):
            with LOCK:
                for it in data:
                    if "_id" in it:
                        STORE[it["_id"]] = it
            self.send_json({"seeded": len(data)})
        else:
            self.send_json({"error": "not found"}, 404)

    def do_GET(self):
        parsed = urllib.parse.urlparse(self.path)
        path = urllib.parse.unquote(parsed.path)
        qs = urllib.parse.parse_qs(parsed.query)
        if path == "/dump":
            with LOCK:
                return self.send_json(list(STORE.values()))
        if path.startswith("/pic/") and path.endswith(".png"):
            w = max(1, min(1920, int(qs.get("w", [300])[0])))
            h = max(1, min(1080, int(qs.get("h", [450])[0])))
            d = hashlib.md5(path.encode()).digest()
            return self.send_bytes(200, "image/png", make_png(w, h, 40 + d[0] % 180, 40 + d[1] % 180, 40 + d[2] % 180))
        if path.startswith("/fail/"):
            code = int(path.rsplit("/", 1)[-1]) if path.rsplit("/", 1)[-1].isdigit() else 404
            return self.send_bytes(code, "text/plain", b"")
        for prefix in ("/media/", "/slow/", "/drop/"):
            if path.startswith(prefix):
                return self.serve_media(prefix.strip("/"), path[len(prefix):])
        if path.startswith("/addon/") or path.startswith("/addon2/"):
            return self.serve_addon(path)
        self.send_json({"error": "not found"}, 404)

    def serve_addon(self, path):
        parts = [p for p in path.split("/") if p]
        is_a2 = parts[0] == "addon2"
        m1, m2 = self.manifests()
        if len(parts) == 2 and parts[1] == "manifest.json":
            return self.send_json(m2 if is_a2 else m1)
        if len(parts) >= 4:
            res, mtype = parts[1], parts[2]
            item_id = parts[3][:-5] if parts[3].endswith(".json") else parts[3]
            extra = urllib.parse.parse_qs(parts[4][:-5]) if len(parts) > 4 else {}
            query = extra.get("search", [""])[0].lower()
            movies, show = build_catalog(self.base_url())
            if res in ("catalog", "meta"):
                time.sleep(self.server.delay)
            if res == "catalog" and not is_a2:
                if mtype == "movie" and item_id == "test-movies":
                    return self.send_json({"metas": [m for m in movies if query in m["name"].lower()]})
                if mtype == "series" and item_id == "test-shows":
                    return self.send_json({"metas": [{k: v for k, v in show.items() if k != "videos"}] if query in show["name"].lower() else []})
            elif res == "meta" and not is_a2:
                if mtype == "movie":
                    m = next((x for x in movies if x["id"] == item_id), None)
                    if m:
                        return self.send_json({"meta": m})
                elif mtype == "series" and item_id == "tsts1":
                    return self.send_json({"meta": show})
            elif res == "stream":
                if is_a2:
                    time.sleep(2)
                return self.send_json({"streams": build_streams(self.base_url(), is_a2, item_id)})
        self.send_json({"error": "not found"}, 404)

    def serve_media(self, mode, rel):
        fpath = os.path.join(self.server.media_dir, os.path.basename(rel))
        if not os.path.isfile(fpath): return self.send_bytes(404, "text/plain", b"")
        size, rng, status = os.path.getsize(fpath), self.headers.get("Range"), 200
        start, end = 0, size - 1
        if rng:
            m = re.match(r"bytes=(\d+)-(\d*)$", rng.strip())
            start = int(m.group(1)) if m else size
            end = min(int(m.group(2)), size - 1) if (m and m.group(2)) else size - 1
            if not m or start >= size or start > end:
                return self.send_bytes(416, "text/plain", b"", {"Content-Range": f"bytes */{size}"})
            status = 206
        length = end - start + 1
        self.send_response(status)
        for k, v in [("Content-Type", "video/mp4"), ("Accept-Ranges", "bytes"), ("Content-Length", str(length))]:
            self.send_header(k, v)
        if status == 206: self.send_header("Content-Range", f"bytes {start}-{end}/{size}")
        self.end_headers()
        if self.command == "HEAD": return
        limit, sent = (length // 2 if (mode == "drop" and start == 0) else length), 0
        with open(fpath, "rb") as f:
            f.seek(start)
            while sent < limit:
                chunk = f.read(min(32768, limit - sent))
                if not chunk: break
                self.wfile.write(chunk)
                self.wfile.flush()
                sent += len(chunk)
                if mode == "slow": time.sleep(len(chunk) / 204800.0)
        if mode == "drop" and limit < length: self.close_connection = True


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--port", type=int, default=11999)
    p.add_argument("--media", default=".")
    p.add_argument("--delay", type=float, default=0, help="seconds to hold back catalogs, details and the library")
    args = p.parse_args()
    srv = ThreadingHTTPServer(("127.0.0.1", args.port), Handler)
    srv.delay = args.delay
    srv.media_dir = os.path.abspath(args.media)
    print(f"Listening on http://127.0.0.1:{args.port} (media={srv.media_dir})", flush=True)
    srv.serve_forever()


if __name__ == "__main__":
    main()
