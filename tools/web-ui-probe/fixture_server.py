"""Local CMS/video fixture for real Android player-control integration tests.

Bind only to loopback; adb reverse exposes it inside the isolated emulator.
"""
import argparse
import json
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import urlparse, parse_qs

parser = argparse.ArgumentParser()
parser.add_argument('--video', required=True, type=Path)
parser.add_argument('--port', type=int, default=18763)
args = parser.parse_args()
video = args.video.read_bytes()
base = f'http://127.0.0.1:{args.port}'

class Handler(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def do_GET(self):
        path = urlparse(self.path)
        params = parse_qs(path.query)
        if path.path == '/traffic':
            # A real, paced transfer for the app-UID speed sampler; never a supplied speed value.
            chunk = bytes(64 * 1024)
            self.send_response(200)
            self.send_header('Content-Length', str(len(chunk) * 50))
            self.end_headers()
            for _ in range(50):
                self.wfile.write(chunk)
                self.wfile.flush()
                time.sleep(.1)
            return
        if path.path == '/video.mp4':
            start, end = 0, len(video) - 1
            partial = self.headers.get('Range', '')
            if partial.startswith('bytes='):
                lower, _, upper = partial[6:].partition('-')
                start = int(lower or 0)
                end = min(int(upper) if upper else end, end)
            self.send_response(206 if partial else 200)
            self.send_header('Content-Type', 'video/mp4')
            self.send_header('Accept-Ranges', 'bytes')
            self.send_header('Content-Length', str(end - start + 1))
            if partial:
                self.send_header('Content-Range', f'bytes {start}-{end}/{len(video)}')
            self.end_headers()
            self.wfile.write(video[start:end + 1])
            return
        if path.path == '/live.m3u':
            body = f'#EXTM3U\n#EXTINF:-1 group-title="测试分组",测试频道\n{base}/video.mp4\n'.encode()
            self.send_response(200)
            self.send_header('Content-Type', 'audio/x-mpegurl; charset=utf-8')
            self.send_header('Content-Length', str(len(body)))
            self.end_headers()
            self.wfile.write(body)
            return
        if path.path == '/config':
            result = {'sites': [{'key': 'control_a', 'name': '线路甲', 'type': 1, 'api': base + '/a/api'},
                                {'key': 'control_b', 'name': '线路乙', 'type': 1, 'api': base + '/b/api'}]}
        elif path.path in ['/a/api', '/b/api']:
            key = 'control_a' if path.path.startswith('/a') else 'control_b'
            play = '#'.join(f'第{i}集${base}/video.mp4?episode={i}&source={key}' for i in range(1, 13))
            item = {'vod_id': key + '_1', 'vod_name': '控件对接测试', 'vod_pic': base + '/poster.jpg',
                    'vod_remarks': '12集', 'type_name': '电影', 'vod_content': '本地可解码视频，仅用于验证原生播放控件。',
                    'vod_play_from': 'mp4$$$mp4备用', 'vod_play_url': play + '$$$' + play}
            result = {'code': 1, 'page': 1, 'pagecount': 1, 'limit': 20, 'total': 1, 'list': [item],
                      'class': [{'type_id': '1', 'type_name': '电影'}, {'type_id': '2', 'type_name': '动漫'}, {'type_id': '3', 'type_name': '综艺'}]}
        elif path.path == '/poster.jpg':
            poster = Path(__file__).resolve().parents[2] / 'web-ui/public/posters/natsume.jpg'
            self.send_response(200)
            self.send_header('Content-Type', 'image/jpeg')
            self.end_headers()
            self.wfile.write(poster.read_bytes())
            return
        else:
            self.send_error(404)
            return
        body = json.dumps(result, ensure_ascii=False).encode()
        self.send_response(200)
        self.send_header('Content-Type', 'application/json; charset=utf-8')
        self.send_header('Content-Length', str(len(body)))
        self.end_headers()
        self.wfile.write(body)

ThreadingHTTPServer(('127.0.0.1', args.port), Handler).serve_forever()
