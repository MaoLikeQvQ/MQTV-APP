import com.fongmi.android.tv.player.PlaybackPreset;
import com.fongmi.android.tv.player.PlaybackWindow;
import com.fongmi.android.tv.player.PlaybackWindow.State;

public final class PlaybackPresetTest {
    private static final String CMS = "https://cms.example/api";
    private static final String MEDIA = "https://cdn.example/episode.MP4?token=sample";

    private static void check(boolean value, String label) {
        if (!value) throw new AssertionError(label);
    }

    public static void main(String[] args) {
        long mib = 1024L * 1024;
        check(PlaybackPreset.DISK_THREADS == 2 && PlaybackPreset.DISK_DURATION_MS == 60_000, "preset");
        check(PlaybackPreset.cacheBudget(0, mib * 1024) == mib * 256, "disk cap");
        check(PlaybackPreset.cacheBudget(0, mib * 192) == mib * 32, "shrink under pressure");
        check(PlaybackPreset.cacheBudget(0, mib * 32) == 0, "no headroom");
        check(!PlaybackPreset.canWriteAhead(mib * 32), "skip writes");
        readOnlyMedia();
        deadline();
        lateFrame();
        progress();
        rebuffer();
        seekBuffering();
        System.out.println("PASS: storage limits, direct prefetch, recovery deadlines, pause, rebuffer, progress and cancellation");
    }

    private static void readOnlyMedia() {
        check(PlaybackPreset.directMedia(1, CMS, "", MEDIA, false), "direct MP4");
        check(PlaybackPreset.directMedia(0, CMS, "", "https://cdn.example/video.m3u8", false), "direct HLS");
        for (int type : new int[]{-1, 2, 3, 4}) {
            check(!PlaybackPreset.directMedia(type, CMS, "", MEDIA, false), "untrusted type " + type);
        }
        check(!PlaybackPreset.directMedia(1, CMS, "", MEDIA, true), "cloud drive site");
        check(!PlaybackPreset.directMedia(1, "csp_Custom", "", MEDIA, false), "plugin");
        check(!PlaybackPreset.directMedia(0, CMS, "parse:custom", MEDIA, false), "parser");
        for (String url : new String[]{"uc-native:id", "quark-native:id", "https://pan.quark.cn/s/01.mp4",
                "https://drive.uc.cn/s/1.m3u8", "proxy://video.mp4", "https://cdn.example/play?id=a.mp4",
                "https://invalid host/file.mp4", "https:///file.mp4"}) {
            check(!PlaybackPreset.directMedia(1, CMS, "", url, false), "unsafe next URL " + url);
        }
    }

    private static void deadline() {
        PlaybackWindow window = new PlaybackWindow();
        window.beginAttempt(0);
        check(window.observe(5_000, 0, true, false, false) == State.RETRY, "local timeout");
        window.beginAttempt(5_000);
        window.beginAttempt(10_000);
        window.beginAttempt(19_999);
        check(window.observe(20_000, 0, true, false, false) == State.EXPIRED, "no timeout extension");
        window.stop();
        check(!window.active() && !window.expired(120_000), "stop cancels old deadlines");
    }

    private static void lateFrame() {
        PlaybackWindow window = new PlaybackWindow();
        window.beginAttempt(0);
        window.firstFrame();
        check(window.observe(4_800, 0, true, true, false) == State.WAITING, "first frame");
        check(window.observe(5_050, 250, true, true, false) == State.WAITING, "confirm a late frame");
        check(window.observe(5_300, 500, true, true, false) == State.STABLE, "keep advancing decoder");
        window.beginAttempt(6_000);
        window.firstFrame();
        window.observe(10_800, 5, true, true, false);
        check(window.observe(11_050, 5, true, true, false) == State.RETRY, "no extension for frozen frame");
        window.beginAttempt(25_900);
        window.firstFrame();
        window.observe(25_950, 0, true, true, false);
        check(window.observe(26_000, 50, true, true, false) == State.EXPIRED, "round remains bounded");
    }

    private static void seekBuffering() {
        PlaybackWindow window = new PlaybackWindow();
        window.beginAttempt(0);
        window.firstFrame();
        window.observe(100, 100, true, true, false);
        check(window.observe(600, 600, true, true, false) == State.STABLE, "ready before seek");
        window.beginRebuffer(1_000, true);
        window.seek(1_000);
        check(window.observe(6_100, 25_000, true, false, false) == State.WAITING, "wait for a slow seek");
        check(window.observe(16_000, 25_000, true, false, false) == State.RETRY, "keep a decoder retry");
        window.beginAttempt(16_000);
        window.firstFrame();
        window.seek(19_000);
        check(window.observe(21_000, 45_000, true, false, false) == State.EXPIRED, "seek cannot extend the round");
    }

    private static void rebuffer() {
        PlaybackWindow window = new PlaybackWindow();
        window.beginAttempt(0);
        check(!window.beginRebuffer(50, true), "initial buffering cannot reset the deadline");
        window.firstFrame();
        window.observe(100, 100, true, true, false);
        check(window.observe(600, 600, true, true, false) == State.STABLE, "video was playing");

        long later = 30 * 60_000;
        check(!window.beginRebuffer(later, false) && !window.active(), "seek while paused");
        check(window.beginRebuffer(later + 60_000, true), "resume while buffering");
        check(!window.beginRebuffer(later + 60_200, true), "duplicate buffering ignored");
        window.observe(later + 60_500, 5000, true, true, false);
        window.resetProgress();
        check(window.observe(later + 61_000, 90000, true, true, false) == State.WAITING, "seek jump is not progress");
        check(window.observe(later + 61_500, 90500, true, true, false) == State.STABLE, "no second frame event");
        check(!window.active() && window.stable(), "rebuffer timer stopped");

        later += 120_000;
        check(window.beginRebuffer(later, true), "another stall after stable playback");
        check(window.observe(later + 1_000, 0, false, false, false) == State.PAUSED, "pause during rebuffer");
        check(window.observe(later + 31_000, 0, true, false, false) == State.WAITING, "resume after long pause");
        check(!window.beginRebuffer(later + 34_999, true), "repeat event cannot extend timeout");
        check(window.observe(later + 35_000, 0, true, false, false) == State.RETRY, "stalled playback must retry");
        window.beginAttempt(later + 35_000);
        window.observe(later + 35_100, 500, true, true, false);
        check(window.observe(later + 35_700, 1100, true, true, false) == State.WAITING, "rebuilt decoder needs a new frame");
        check(window.observe(later + 50_000, 0, true, false, false) == State.EXPIRED, "rebuild preserves overall deadline");
        window.stop();
        check(!window.beginRebuffer(later + 60_000, true), "late event after stop");
    }

    private static void progress() {
        PlaybackWindow window = new PlaybackWindow();
        window.beginAttempt(0);
        check(window.observe(900, 900, true, true, false) == State.WAITING, "no video frame");
        window.firstFrame();
        check(window.observe(1_000, 900, true, true, false) == State.WAITING, "ready");
        check(window.observe(2_000, 900, true, true, false) == State.WAITING, "frozen position");
        check(window.observe(2_600, 1500, true, true, false) == State.STABLE, "stable playback");
        check(!window.active(), "initial timer stopped");
        long later = 30 * 60_000;
        window.beginAttempt(later);
        check(!window.expired(later + 19_999) && window.expired(later + 20_000), "fault after 30 min");
        check(window.observe(later + 1_000, 0, false, false, false) == State.PAUSED, "pause");
        check(window.observe(later + 61_000, 0, true, true, true) == State.WAITING, "paused time excluded");
        window.resetProgress();
        check(window.observe(later + 62_000, 100_000, true, true, true) == State.WAITING, "seek is not progress");
        check(window.observe(later + 62_600, 100_600, true, true, true) == State.STABLE, "audio-only");
    }
}
