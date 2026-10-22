from http.server import BaseHTTPRequestHandler, HTTPServer
from urllib.parse import urlparse, parse_qs
import json
class Handler(BaseHTTPRequestHandler):
    count = 0
    fail = False
    def do_GET(self):
        path = urlparse(self.path)
        if path.path == '/config':
            body = {'sites': [{'key': 'page_fixture', 'name': 'Pages', 'type': 1, 'api': 'http://127.0.0.1:18751/api'}]}
        elif path.path == '/fail':
            Handler.fail = True
            body = {}
        elif path.path == '/stats':
            body = {'requests': Handler.count}
        else:
            Handler.count += 1
            params = parse_qs(path.query)
            body = {'class': [{'type_id': '1', 'type_name': 'Movies'}], 'list': [{'vod_id': '1', 'vod_name': 'Page-' + str(Handler.count)}], 'page': 1, 'pagecount': 3}
            if Handler.fail:
                self.send_response(503); self.end_headers(); self.wfile.write(b'not JSON'); return
        self.send_response(200); self.send_header('Content-Type', 'application/json'); self.end_headers()
        self.wfile.write(json.dumps(body).encode())
HTTPServer(('127.0.0.1', 18751), Handler).serve_forever()
