#!/bin/sh
set -eu
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
python3 tools/apk-delta.py "$1" "$2" "$out"
javac -d "$out" app/src/main/java/com/fongmi/android/tv/update/ApkDelta.java tools/tests/ApkDeltaTest.java
for device in Phone Tablet TV; do
    set -- "$1" "$2" "$out/MQTV-$device-"*.mqd
    hash=$(shasum -a 256 "$3" | cut -d' ' -f1)
    java -cp "$out" ApkDeltaTest "$1/MQTV-$device-"*.apk "$3" "$2/MQTV-$device-"*.apk "$out/result.apk" "$hash"
done
