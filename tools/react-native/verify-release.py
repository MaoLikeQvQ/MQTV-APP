"""Verify the four signed release artifacts and their exact packaged React bundle."""
import hashlib
import json
import re
import subprocess
import zipfile
from pathlib import Path

root = Path(__file__).resolve().parents[2]
sdk = Path('/Users/maolike/Library/Android/sdk/build-tools/37.0.0')
expected = '1b195a17fa1167e906e023b1ec1a27cad0677284c502f0b7f52aa49ca14322a6'
assets = {str(path.relative_to(root / 'web-ui/dist')): path.read_bytes() for path in (root / 'web-ui/dist').rglob('*') if path.is_file()}
results = []
for flavor, label in [('mobile', '手机版'), ('leanback', '电视版')]:
    for abi, bits in [('armeabi_v7a', '32位'), ('arm64_v8a', '64位')]:
        export_abi = abi.replace('_', '-')
        path = root / f'Release/apk/{flavor}/晴雨影视-6.0.3-{export_abi}.apk'
        badging = subprocess.check_output([str(sdk / 'aapt2'), 'dump', 'badging', str(path)], text=True)
        manifest = subprocess.check_output([str(sdk / 'aapt2'), 'dump', 'xmltree', str(path), '--file', 'AndroidManifest.xml'], text=True)
        certs = subprocess.check_output([str(sdk / 'apksigner'), 'verify', '--print-certs', str(path)], text=True)
        cert = re.search(r'certificate SHA-256 digest: ([0-9a-f]+)', certs).group(1)
        assert cert == expected, path
        assert "versionCode='603'" in badging and "versionName='6.0.3'" in badging
        assert "application-label:'晴雨影视'" in badging
        assert 'application-debuggable' not in badging
        assert 'com.fongmi.android.tv.webui.NativeAppActivity' in badging
        assert 'com.fongmi.android.tv.probe' not in manifest
        live_manifest = manifest.split('com.fongmi.android.tv.ui.activity.LiveActivity', 1)[1].split('E: activity', 1)[0]
        assert re.search(r'android:exported[^\n]*=false', live_manifest), 'Live selection activity must be internal'
        subprocess.check_call([str(sdk / 'zipalign'), '-c', '-P', '16', '4', str(path)], stdout=subprocess.DEVNULL)
        with zipfile.ZipFile(path) as archive:
            for name, content in assets.items():
                assert archive.read('assets/webui/' + name) == content, (path, name)
            native = [name for name in archive.namelist() if name.startswith('lib/') and name.endswith('.so')]
            abis = {name.split('/')[1] for name in native}
            assert abis == {abi.replace('_', '-')}, (path, abis)
            for name in native:
                header = archive.read(name)[:5]
                assert header[:4] == b'\x7fELF' and header[4] == (1 if bits == '32位' else 2), (path, name)
        results.append({'source': str(path), 'fileName': f'晴雨影视-6.0.3-{label}-{bits}.apk', 'applicationLabel': '晴雨影视', 'versionCode': 603, 'versionName': '6.0.3', 'flavor': flavor, 'nativeAbis': sorted(abis), 'nativeLibraryCount': len(native), 'elfClassVerified': True, 'debuggable': False, 'noProbeActivity': True, 'reactLauncherVerified': True, 'liveSelectionInternal': True, 'signatureVerified': True, 'certificateSHA256': cert, 'zipalignVerified': True, 'webAssetsMatched': len(assets), 'sizeMiB': round(path.stat().st_size / 1048576, 1), 'sha256': hashlib.sha256(path.read_bytes()).hexdigest()})
print(json.dumps(results, ensure_ascii=False, indent=2))
