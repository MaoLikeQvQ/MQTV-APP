"""Build an inert, same-debug-signer APK fixture; never install this candidate."""
import os, pathlib, subprocess, tempfile
sdk=pathlib.Path(os.environ.get('ANDROID_HOME',str(pathlib.Path.home()/'Library/Android/sdk')))
out=pathlib.Path('/tmp/tv-app-update-candidate.apk')
with tempfile.TemporaryDirectory(prefix='tv-update-candidate-') as work:
    root=pathlib.Path(work); assets=root/'assets'; assets.mkdir(); (assets/'payload.bin').write_bytes(os.urandom(1024*1024))
    (root/'AndroidManifest.xml').write_text('<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.fongmi.android.tv" android:versionCode="602" android:versionName="6.0.2"><uses-sdk android:minSdkVersion="24" android:targetSdkVersion="36"/><application android:label="Update fixture - do not install"/></manifest>')
    subprocess.run([str(sdk/'build-tools/36.0.0/aapt'),'package','-f','-M',str(root/'AndroidManifest.xml'),'-A',str(assets),'-I',str(sdk/'platforms/android-36/android.jar'),'-F',str(root/'unsigned.apk')],check=True)
    subprocess.run([str(sdk/'build-tools/36.0.0/zipalign'),'-f','4',str(root/'unsigned.apk'),str(root/'aligned.apk')],check=True)
    subprocess.run([str(sdk/'build-tools/36.0.0/apksigner'),'sign','--ks',str(pathlib.Path.home()/'.android/debug.keystore'),'--ks-key-alias','androiddebugkey','--ks-pass','pass:android','--out',str(out),str(root/'aligned.apk')],check=True)
print(out)
