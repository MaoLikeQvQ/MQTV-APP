import com.fongmi.android.tv.quality.PlaybackQualitySession;

public final class PlaybackQualitySessionTest {
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        PlaybackQualitySession canceled = new PlaybackQualitySession(100);
        canceled.buffering(true, 200);
        var cancellation = canceled.finish(1000);
        require(!cancellation.reportable(), "An abandoned startup is not a source failure");
        require(cancellation.startupMs() == -1 && cancellation.bufferMs() == 0, "Startup is not rebuffering");

        PlaybackQualitySession failure = new PlaybackQualitySession(0);
        failure.error(15000);
        var failed = failure.finish(15100);
        require(failed.reportable() && failed.error() && !failed.success(), "A genuine startup error must be reportable");

        PlaybackQualitySession session = new PlaybackQualitySession(100);
        session.buffering(true, 200);
        session.buffering(false, 500);
        session.playing(true, 600);
        session.playing(true, 1000);
        session.playing(false, 10600);
        session.buffering(true, 10600);
        session.buffering(true, 11000);
        session.buffering(false, 12600);
        session.playing(true, 12600);
        session.pause(17600);
        session.playing(false, 17600);
        session.buffering(true, 18000);
        session.resume(22600);
        session.playing(true, 22600);
        session.seek(25600);
        session.buffering(true, 25600);
        session.buffering(true, 40000);
        session.playing(true, 45600);
        session.playing(false, 50600);
        session.buffering(true, 50600);
        session.playing(true, 51600);
        var snapshot = session.finish(53600);
        require(snapshot.success() && !snapshot.error(), "Successful startup must be retained");
        require(snapshot.startupMs() == 500, "Startup is measured to the first actual playing event");
        require(snapshot.watchMs() == 25000, "Watch time excludes pauses, buffering and seek waits");
        require(snapshot.bufferMs() == 3000 && snapshot.bufferCount() == 2, "Only genuine rebuffering counts, repeated events do not duplicate it");
        require(snapshot.durationMs() == 53500, "Attempt duration includes all elapsed observation time");
        session.playing(true, 60000);
        require(session.finish(70000).equals(snapshot), "Finishing is idempotent and freezes the measurement");

        PlaybackQualitySession lateError = new PlaybackQualitySession(0);
        lateError.playing(true, 1000);
        lateError.error(5000);
        var interrupted = lateError.finish(6000);
        require(interrupted.success() && interrupted.error() && interrupted.watchMs() == 4000,
                "An error after startup must not rewrite successful startup evidence");

        PlaybackQualitySession monotonic = new PlaybackQualitySession(1000);
        monotonic.playing(true, 1100);
        monotonic.playing(false, 1050);
        require(monotonic.finish(1200).watchMs() == 0, "Out-of-order callbacks must not create negative time");
        System.out.println("PlaybackQualitySessionTest passed");
    }
}
