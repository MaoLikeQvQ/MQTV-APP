"""Verify preload defaults and saved thread choices with an isolated preference store."""
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]


class PreloadSettingsTest(unittest.TestCase):
    def test_default_and_saved_values(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            prefers = root / "com/github/catvod/utils/Prefers.java"
            prefers.parent.mkdir(parents=True)
            prefers.write_text("""
package com.github.catvod.utils;
public class Prefers {
  private static final java.util.Map<String,Object> values = new java.util.HashMap<>();
  public static boolean getBoolean(String key) { return (boolean) values.getOrDefault(key, false); }
  public static int getInt(String key, int fallback) { return (int) values.getOrDefault(key, fallback); }
  public static void put(String key, Object value) { values.put(key, value); }
}
""")
            test = root / "PreloadSettingsCheck.java"
            test.write_text("""
import com.fongmi.android.tv.setting.PreloadSetting;
public class PreloadSettingsCheck {
  private static void check(boolean value) { if (!value) throw new AssertionError(); }
  public static void main(String[] args) {
    check(!PreloadSetting.isEnabled());
    check(PreloadSetting.getThreads() == 2);
    PreloadSetting.putThreads(1);
    check(PreloadSetting.getThreads() == 1);
    PreloadSetting.putThreads(10);
    check(PreloadSetting.getThreads() == 10);
    PreloadSetting.putThreads(100);
    check(PreloadSetting.getThreads() == 10);
  }
}
""")
            java_home = os.environ.get("JAVA_HOME")
            javac = str(Path(java_home) / "bin/javac") if java_home else "javac"
            java = str(Path(java_home) / "bin/java") if java_home else "java"
            subprocess.run([javac, "-d", str(root), str(prefers), str(test), str(ROOT /
                "app/src/main/java/com/fongmi/android/tv/setting/PreloadSetting.java")], check=True)
            subprocess.run([java, "-cp", str(root), "PreloadSettingsCheck"], check=True)


if __name__ == "__main__":
    unittest.main()
