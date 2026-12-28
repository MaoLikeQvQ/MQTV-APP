import com.fongmi.android.tv.utils.PlaybackKeyEvents;

public final class PlaybackKeyEventsTest {
    private static final int CENTER = 23;
    private static final int RIGHT = 22;

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        PlaybackKeyEvents keys = new PlaybackKeyEvents();
        require(!keys.up(CENTER, 1, 10), "orphan release");
        require(keys.down(CENTER, 1, 20, 0), "initial press");
        require(!keys.up(CENTER, 2, 20), "different remote");
        require(!keys.up(RIGHT, 1, 20), "different key");
        require(keys.up(CENTER, 1, 27), "remote reported release time as downTime");
        require(!keys.up(CENTER, 1, 28), "duplicate release");

        keys.down(RIGHT, 1, 40, 0);
        keys.down(RIGHT, 1, 60, 0);
        require(!keys.up(RIGHT, 1, 40), "previous press ended a newer seek");
        require(keys.down(RIGHT, 1, 60, 1), "hold repeat");
        require(keys.up(RIGHT, 1, 60), "matching seek release");
        keys.down(CENTER, 1, 80, 0);
        keys.reset();
        require(!keys.down(CENTER, 1, 80, 1), "repeat after losing focus");
        require(!keys.up(CENTER, 1, 80), "release after losing focus");
        System.out.println("PASS: TV playback key pairing, remote identity, stale releases and focus reset");
    }
}
