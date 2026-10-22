"""Local-only configuration fixture; only its first request succeeds."""
from http.server import BaseHTTPRequestHandler, HTTPServer
import json

class Handler(BaseHTTPRequestHandler):
    count = 0
    def do_GET(self):
        Handler.count += 1
        ok = Handler.count == 1
        self.send_response(200 if ok else 503)
        self.send_header('Content-Type', 'application/json')
        self.end_headers()
        self.wfile.write(json.dumps({'sites': [{'key': 'fixture', 'name': 'Fixture', 'type': 1, 'api': 'https://example.org/api'}]} if ok else {'error': 'unavailable'}).encode())

HTTPServer(('127.0.0.1', 18749), Handler).serve_forever()
