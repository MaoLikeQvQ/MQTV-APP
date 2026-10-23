"""Isolated emulator fixture; APK must never be installed as it intentionally has no UI."""
import argparse, hashlib, json, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import urlparse
parser = argparse.ArgumentParser()
parser.add_argument('--apk', required=True, type=Path)
parser.add_argument('--port', type=int, default=18761)
parser.add_argument('--kbps', type=int, default=40)
args = parser.parse_args()
data = args.apk.read_bytes()
class Handler(BaseHTTPRequestHandler):
    def do_GET(self):
        path = urlparse(self.path).path
        if path == '/api/update':
            body = json.dumps(dict(updateAvailable=True, versionCode=602, versionName='6.0.2 fixture', notes='测试更新说明\n关闭弹窗仍继续下载，完成后可稍后安装。', downloadUrl='/candidate.apk', size=len(data), sha256=hashlib.sha256(data).hexdigest())).encode()
            self.send_response(200); self.send_header('Content-Type','application/json'); self.send_header('Content-Length',str(len(body))); self.end_headers(); self.wfile.write(body)
        elif path == '/candidate.apk':
            self.send_response(200); self.send_header('Content-Type','application/vnd.android.package-archive'); self.send_header('Content-Length',str(len(data))); self.end_headers()
            try:
                for offset in range(0,len(data),8192):
                    self.wfile.write(data[offset:offset+8192]); self.wfile.flush(); time.sleep(8/args.kbps)
            except (BrokenPipeError, ConnectionResetError): pass
        else: self.send_error(404)
ThreadingHTTPServer(('127.0.0.1',args.port), Handler).serve_forever()
