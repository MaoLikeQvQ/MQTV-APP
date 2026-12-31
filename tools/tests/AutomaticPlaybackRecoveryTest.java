import com.fongmi.android.tv.player.AutomaticPlaybackRecovery;
import com.fongmi.android.tv.player.AutomaticPlaybackRecovery.Mode;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class AutomaticPlaybackRecoveryTest {
    private static final Mode EXO_HARD = new Mode(false, false);
    private static final Mode EXO_SOFT = new Mode(false, true);
    private static final Mode MPV_HARD = new Mode(true, false);
    private static final Mode MPV_SOFT = new Mode(true, true);
    private static final List<Mode> MODES = List.of(EXO_HARD, EXO_SOFT, MPV_HARD, MPV_SOFT);

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        decodeErrorsPreferAnotherDecoder();
        formatErrorsPreferAnotherEngine();
        attemptsAreFiniteAndUnique();
        unavailableMpvIsNeverSelected();
        softwareOnlyMpvIsTriedOnce();
        formatRetryIsBoundedPerMode();
        resumeAtRequestedPosition();
        newRequestResetsAllBudgets();
        System.out.println("PASS: decoder priority, engine priority, finite unique attempts, MPV restrictions, per-mode format retry, resume position, request reset");
    }

    private static void decodeErrorsPreferAnotherDecoder() {
        for (Mode initial : MODES) {
            AutomaticPlaybackRecovery recovery = new AutomaticPlaybackRecovery();
            Mode next = recovery.next(initial, true, true);
            require(new Mode(initial.mpv(), !initial.software()).equals(next),
                    "decode error must first try the other decoder in the current engine: " + initial);
        }
        AutomaticPlaybackRecovery recovery = new AutomaticPlaybackRecovery();
        require(EXO_SOFT.equals(recovery.next(EXO_HARD, true, true)), "EXO hardware failure must try EXO software");
        require(MPV_HARD.equals(recovery.next(EXO_SOFT, true, true)), "exhausted EXO decoders must try MPV hardware");
        require(MPV_SOFT.equals(recovery.next(MPV_HARD, true, true)), "MPV hardware failure must try MPV software");
        require(recovery.next(MPV_SOFT, true, true) == null, "all four decoder choices must eventually be exhausted");
    }

    private static void formatErrorsPreferAnotherEngine() {
        for (Mode initial : MODES) {
            AutomaticPlaybackRecovery recovery = new AutomaticPlaybackRecovery();
            Mode next = recovery.next(initial, true, false);
            require(new Mode(!initial.mpv(), initial.software()).equals(next),
                    "format failure must first try the other engine with the same decoder: " + initial);
        }
    }

    private static void attemptsAreFiniteAndUnique() {
        for (Mode initial : MODES) {
            for (boolean decodeError : new boolean[]{false, true}) {
                AutomaticPlaybackRecovery recovery = new AutomaticPlaybackRecovery();
                Set<Mode> seen = new HashSet<>();
                Mode current = initial;
                for (int count = 0; count < 5 && current != null; count++) {
                    require(seen.add(current), "a failed engine/decoder combination must not be revisited: " + current);
                    current = recovery.next(current, true, decodeError);
                }
                require(current == null && seen.equals(new HashSet<>(MODES)),
                        "each of the four available combinations must be attempted once, then terminate");
                require(recovery.next(initial, true, decodeError) == null,
                        "repeated error callbacks after exhaustion must not reopen attempts");
            }
        }
    }

    private static void unavailableMpvIsNeverSelected() {
        for (Mode initial : MODES) {
            for (boolean decodeError : new boolean[]{false, true}) {
                AutomaticPlaybackRecovery recovery = new AutomaticPlaybackRecovery();
                Set<Mode> seen = new HashSet<>();
                if (!initial.mpv()) seen.add(initial);
                Mode next = recovery.next(initial, false, decodeError);
                for (int count = 0; count < 3 && next != null; count++) {
                    require(!next.mpv(), "DRM/SMB or unavailable MPV must never select MPV");
                    require(seen.add(next), "EXO-only recovery must not repeat an attempted decoder");
                    next = recovery.next(next, false, decodeError);
                }
                require(next == null && seen.equals(Set.of(EXO_HARD, EXO_SOFT)),
                        "EXO-only recovery must exhaust both EXO decoders and stop");
            }
        }
    }

    private static void softwareOnlyMpvIsTriedOnce() {
        AutomaticPlaybackRecovery recovery = new AutomaticPlaybackRecovery();
        require(EXO_SOFT.equals(recovery.next(EXO_HARD, true, false, true)), "keep Exo soft fallback");
        require(MPV_SOFT.equals(recovery.next(EXO_SOFT, true, false, true)), "skip incompatible MPV hardware");
        require(recovery.next(MPV_SOFT, true, false, true) == null, "never re-enter blocked hardware");
        recovery.reset();
        require(MPV_SOFT.equals(recovery.next(EXO_HARD, true, false, false)), "format fallback must also skip incompatible hardware");
    }

    private static void formatRetryIsBoundedPerMode() {
        AutomaticPlaybackRecovery recovery = new AutomaticPlaybackRecovery();
        for (Mode mode : MODES) {
            require(recovery.retryFormat(mode), "each combination gets one internal format correction");
            require(!recovery.retryFormat(mode), "a repeated format failure must continue recovery instead of looping");
        }
        recovery.next(EXO_HARD, true, false);
        require(!recovery.retryFormat(EXO_HARD), "switching engines must not restore an old combination's format budget");
    }

    private static void resumeAtRequestedPosition() {
        AutomaticPlaybackRecovery recovery = new AutomaticPlaybackRecovery();
        recovery.setPosition(120_000);
        require(recovery.resumePosition(0) == 120_000, "first frame error must not discard requested progress");
        recovery.recordProgress(137);
        require(recovery.resumePosition(250) == 120_000, "brief decoder progress must not erase the requested position");
        require(recovery.resumePosition(178_000) == 178_000, "current position wins");
        require(recovery.resumePosition(-1) == 178_000, "failed format correction must retain progress");
        recovery.setPosition(15_000);
        require(recovery.resumePosition(100) == 15_000, "a backwards seek must replace the old checkpoint");
        recovery.setPosition(0);
        require(recovery.resumePosition(0) == 0, "user seek to the beginning must win");
        recovery.setPosition(60_000);
        recovery.reset();
        require(recovery.resumePosition(0) == 0, "do not leak position across episodes");
    }

    private static void newRequestResetsAllBudgets() {
        AutomaticPlaybackRecovery recovery = new AutomaticPlaybackRecovery();
        Mode current = EXO_HARD;
        for (int count = 0; count < 5 && current != null; count++) current = recovery.next(current, true, true);
        require(current == null, "previous request must be exhausted before reset");
        for (Mode mode : MODES) {
            require(recovery.retryFormat(mode), "first request format allowance");
            require(!recovery.retryFormat(mode), "first request format allowance must be exhausted");
        }
        recovery.reset();
        require(EXO_SOFT.equals(recovery.next(EXO_HARD, true, true)), "new request must start a fresh decoder attempt sequence");
        for (Mode mode : MODES) require(recovery.retryFormat(mode), "new request must renew every format budget");
    }
}
