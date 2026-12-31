"""Loopback-only /warehouse (valid nested depots), /cycle (invalid) and CMS endpoints."""
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse
import json
import threading
import time

BASE = "http://127.0.0.1:18746"
counts = {}
lock = threading.Lock()


def site(key, api, searchable=1):
    return dict(key=key, name=key, type=1, api=BASE + api, searchable=searchable)


def repository(label, sites):
    return {"sites": sites, "flags": [label + "flag"],
            "headers": [{"host": "127.0.0.1", "header": {"X-Repository": label}}]}


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def do_GET(self):
        target = urlparse(self.path)
        path = target.path
        query = parse_qs(target.query)
        if path == "/warehouse":
            data = {"urls": ["/home", "/pool", "/nested", "/extra"]}
        elif path == "/nested":
            data = {"urls": [{"name": "extra", "url": "./extra"}]}
        elif path == "/cycle":
            data = {"urls": ["/cycle"]}
        elif path == "/home":
            data = repository("home", [site("same", "/cms/home")])
        elif path == "/pool":
            # Same key duplicated inside one repository. Distinct keys remain separate identities.
            sites = [site(str(index), "/cms/" + str(index)) for index in range(100)]
            sites += [site("0", "/cms/0"), site("disabled", "/cms/disabled", 0)]
            data = repository("pool", sites)
        elif path == "/extra":
            data = repository("extra", [site("same", "/cms/extra"), site("other", "/cms/other")])
        elif path == "/stats":
            with lock:
                data = dict(counts)
        elif path.startswith("/cms/"):
            owner = {"/cms/home": "home", "/cms/extra": "extra", "/cms/other": "extra"}.get(path, "pool")
            if self.headers.get("X-Repository") != owner:
                self.send_error(403, "missing or incorrect repository header")
                return
            word = query.get("wd", ["fixture"])[0]
            if "wd" in query:
                with lock:
                    key = path + "|" + word
                    counts[key] = counts.get(key, 0) + 1
                time.sleep(0.03)
            data = {"page": 1, "pagecount": 1, "total": 1, "list": [
                {"vod_id": "hit", "vod_name": "fixture " + word, "vod_pic": "", "type_name": "电影",
                 "vod_play_from": "direct", "vod_play_url": "第1集$" + BASE + "/fixture.mp4"}
            ]}
        else:
            self.send_error(404)
            return
        body = json.dumps(data, ensure_ascii=False).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)


if __name__ == "__main__":
    ThreadingHTTPServer(("127.0.0.1", 18746), Handler).serve_forever()
