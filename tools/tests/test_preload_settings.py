"""TV Next owns read-ahead budgets; auto-next is independent of legacy tuning knobs."""
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]


class PreloadSettingsTest(unittest.TestCase):
    def test_runtime_preset_ignores_but_preserves_legacy_settings(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            prefers = root / "com/github/catvod/utils/Prefers.java"
            prefers.parent.mkdir(parents=True)
            prefers.write_text("""
package com.github.catvod.utils;
public class Prefers {
  private static final java.util.Map<String,Object> values = new java.util.HashMap<>();
  public static boolean getBoolean(String key) { return (boolean) values.getOrDefault(key, false); }
  public static boolean getBoolean(String key, boolean fallback) { return (boolean) values.getOrDefault(key, fallback); }
  public static int getInt(String key) { return getInt(key, 0); }
  public static int getInt(String key, int fallback) { return (int) values.getOrDefault(key, fallback); }
  public static void put(String key, Object value) { values.put(key, value); }
}
""")
            decode = root / "DecodeSetting.java"
            decode.write_text("""
package com.fongmi.android.tv.setting;
public final class DecodeSetting {
  public static boolean isTunnel() { return false; }
  public static void putTunnel(boolean enabled) {}
}
""")
            test = root / "PreloadSettingsCheck.java"
            test.write_text("""
import com.fongmi.android.tv.player.PlaybackPreset;
import com.fongmi.android.tv.setting.PlayerSetting;
import com.github.catvod.utils.Prefers;
public class PreloadSettingsCheck {
  private static void check(boolean value) { if (!value) throw new AssertionError(); }
  public static void main(String[] args) {
    long mib = 1024L * 1024;
    check(PlayerSetting.isAutoNext());
    for (int legacy : new int[]{1, 10}) {
      Prefers.put("preload", legacy == 1);
      Prefers.put("preload_next_episode", legacy == 1);
      Prefers.put("preload_threads", legacy);
      Prefers.put("preload_size", 4096);
      Prefers.put("preload_time", 120);
      for (boolean enabled : new boolean[]{false, true}) {
        PlayerSetting.putAutoNext(enabled);
        check(PlayerSetting.isAutoNext() == enabled);
        check(PlaybackPreset.DISK_THREADS == 2);
        check(PlaybackPreset.DISK_DURATION_MS == 60000L);
        check(PlaybackPreset.cacheBudget(0, 2048 * mib) == 256 * mib);
        check(PlaybackPreset.cacheBudget(0, 96 * mib) == 0);
        check(Prefers.getInt("preload_threads") == legacy);
        check(Prefers.getInt("preload_time") == 120);
        check(Prefers.getInt("preload_size") == 4096);
        check(Prefers.getBoolean("preload") == (legacy == 1));
        check(Prefers.getBoolean("preload_next_episode") == (legacy == 1));
      }
    }
  }
}
""")
            java_home = os.environ.get("JAVA_HOME")
            javac = str(Path(java_home) / "bin/javac") if java_home else "javac"
            java = str(Path(java_home) / "bin/java") if java_home else "java"
            source = ROOT / "core/tv-core/src/main/java/com/fongmi/android/tv"
            subprocess.run([javac, "-encoding", "UTF-8", "-d", root, prefers, decode, test,
                            source / "setting/PlayerSetting.java",
                            source / "player/PlaybackPreset.java",
                            source / "api/policy/SourcePolicy.java"], check=True)
            subprocess.run([java, "-cp", str(root), "PreloadSettingsCheck"], check=True)


if __name__ == "__main__":
    unittest.main()
