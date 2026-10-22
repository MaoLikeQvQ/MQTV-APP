"""Run: python3 tools/tests/test_source_quality.py (offline)."""
import runpy
from pathlib import Path

m = runpy.run_path(str(Path(__file__).resolve().parents[1] / "check-source-quality.py"))
parse = m["parse_list"]
assert parse(b'{"list":[{"vod_id":1,"vod_name":"test"}]}', 1)[0]["vod_id"] == 1
video = parse(b'<rss><list><video><id>2</id><name>test</name><dl><dd flag="m3u8">E1$https://a.test/a.m3u8</dd></dl></video></list></rss>', 0)[0]
assert video["vod_id"] == "2"
assert m["candidate_media"](video)[0][2] == "https://a.test/a.m3u8"
try:
    parse(b'{"msg":"not a list"}', 1)
    raise AssertionError("Must reject non-CMS JSON")
except ValueError:
    pass

probe = m["media_probe"]
g = probe.__globals__
responses = [
    ({"http": 200, "curlCode": 0}, b'#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=100\na.m3u8\n', 'https://a.test/master.m3u8'),
    ({"http": 200, "curlCode": 0}, b'#EXTM3U\n#EXTINF:4,\na.ts\n', 'https://a.test/a.m3u8'),
    ({"http": 206, "curlCode": 0}, (b'G' + b'\0' * 187) * 3, 'https://a.test/a.ts'),
]
requested = []


def fake_fetch(url, *_args, **_kwargs):
    requested.append(url)
    return responses.pop(0)


g["fetch"] = fake_fetch
assert probe('https://a.test/master.m3u8')["status"] == "media_bytes_verified"
assert requested == ['https://a.test/master.m3u8', 'https://a.test/a.m3u8', 'https://a.test/a.ts']
g["fetch"] = lambda url, *_a, **_k: ({"http": 200, "curlCode": 0}, b'<html>login</html>', url)
assert probe('https://a.test/test')["status"] == "html_instead_of_media"
g["fetch"] = lambda url, *_a, **_k: ({"http": 200, "curlCode": 0}, b'not media', url)
assert probe('https://a.test/test')["status"] == "unrecognized_or_encrypted_bytes"

check = m["check_cms"]
g = check.__globals__
g["media_probe"] = lambda *_a, **_k: {"status": "media_bytes_verified"}
fake_video = {"vod_id": "id", "vod_name": "海贼王 庆余年", "vod_play_url": "E1$https://a.test/a.m3u8"}


def cms_response(_site, **params):
    items = [] if params.get("wd") == m["NEGATIVE"] else [fake_video]
    return {"http": 200, "validList": True}, items


g["request_list"] = cms_response
assert check({"key": "a", "name": "a"})["tier"] == "strong_sample_candidate"
g["request_list"] = lambda *_a, **_k: ({"http": 200, "validList": True}, [fake_video])
assert check({"key": "a", "name": "a"})["tier"] == "search_ignores_keyword"
jar = runpy.run_path(str(Path(__file__).resolve().parents[1] / "check-jar-quality.py"))
assert not jar["movie_candidate"]({"name": "推送", "api": "csp_PushAgent"})
assert not jar["movie_candidate"]({"name": "配置中心", "api": "csp_Config"})
assert jar["movie_candidate"]({"name": "热播影视", "api": "csp_AppRJ"})
assert jar["sample_order"]({"name": "热播影视"}) < jar["sample_order"]({"name": "玩偶4K网盘"})
assert jar["jar_id"]("https://one/a.jar;md5;" + "A" * 32) == jar["jar_id"]("https://two/a.jar;md5;" + "a" * 32)
print("PASS: CMS JSON/XML, HLS traversal, media signatures, negative-control classification, JAR sample selection")
