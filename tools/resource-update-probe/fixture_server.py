"""Loopback only. Each probe run sees an initial pool, a replacement and then an outage."""
from http.server import BaseHTTPRequestHandler, HTTPServer
from urllib.parse import urlsplit
import json


class Handler(BaseHTTPRequestHandler):
    attempts = {}

    def do_GET(self):
        path = urlsplit(self.path).path
        if path == "/empty":
            data = {"count": 0, "sites": []}
        elif path == "/subscription":
            attempt = self.attempts.get(self.path, 0) + 1
            self.attempts[self.path] = attempt
            if attempt > 2:
                self.send_error(503, "fixture outage")
                return
            key = "first" if attempt == 1 else "second"
            data = {"version": attempt, "sites": [
                {"key": key, "name": key, "type": 1, "api": "http://127.0.0.1:18749/cms"}
            ]}
        else:
            self.send_error(404)
            return
        body = json.dumps(data).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)


if __name__ == "__main__":
    HTTPServer(("127.0.0.1", 18749), Handler).serve_forever()
