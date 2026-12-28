package com.fongmi.android.tv.player;

import com.fongmi.android.tv.player.PlaybackPreset.ReadAhead;

import org.junit.Test;

import static com.fongmi.android.tv.player.PlaybackPreset.readAhead;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PlaybackReadAheadTest {

    @Test public void constrainedDevicesUseSmallerBudgetsWithoutChangingNormalPlayback() {
        PlaybackPreset.Budget normal = PlaybackPreset.budget(false, 256);
        PlaybackPreset.Budget small = PlaybackPreset.budget(true, 256);
        assertEquals(small, PlaybackPreset.budget(false, 128));
        assertEquals(2, normal.diskThreads());
        assertEquals(60_000, normal.diskDurationMs());
        assertEquals(10_000, normal.nextDurationMs());
        assertEquals(64 * 1024 * 1024, normal.nextBufferBytes());
        assertEquals(1, small.diskThreads());
        assertEquals(20_000, small.diskDurationMs());
        assertEquals(3_000, small.nextDurationMs());
        assertEquals(16 * 1024 * 1024, small.nextBufferBytes());
    }

    @Test public void pressureAndMeteredConnectionsStopBothKindsOfReadAhead() {
        for (ReadAhead prior : ReadAhead.values()) {
            assertEquals(ReadAhead.NONE, readAhead(prior, false, false, 30_000, 30_000, 1));
            assertEquals(ReadAhead.NONE, readAhead(prior, true, true, 30_000, 30_000, 1));
            assertEquals(ReadAhead.NONE, readAhead(prior, true, false, 0, 90_000, 1));
        }
    }

    @Test public void drainingFinalFramesKeepsOnlyExistingNextSources() {
        assertEquals(ReadAhead.NEXT, readAhead(ReadAhead.NEXT, true, false, 0, 0, 1));
        assertEquals(ReadAhead.NEXT, readAhead(ReadAhead.BOTH, true, false, 0, 75, 1));
        assertEquals(ReadAhead.NONE, readAhead(ReadAhead.NONE, true, false, 0, 0, 1));
        assertEquals(ReadAhead.NONE, readAhead(ReadAhead.NEXT, false, false, 0, 0, 1));
        assertEquals(ReadAhead.NONE, readAhead(ReadAhead.NEXT, true, true, 0, 0, 1));
    }

    @Test public void reservesDependOnSpeedAndDoNotFlapNearThresholds() {
        assertEquals(ReadAhead.NONE, readAhead(ReadAhead.NONE, true, false, 10_000, 90_000, 1));
        assertEquals(ReadAhead.CURRENT, readAhead(ReadAhead.NONE, true, false, 12_000, 90_000, 1));
        assertEquals(ReadAhead.CURRENT, readAhead(ReadAhead.CURRENT, true, false, 8_000, 90_000, 1));
        assertEquals(ReadAhead.NONE, readAhead(ReadAhead.CURRENT, true, false, 8_000, 90_000, 2));
        assertEquals(ReadAhead.BOTH, readAhead(ReadAhead.CURRENT, true, false, 20_000, 90_000, 1));
        assertEquals(ReadAhead.BOTH, readAhead(ReadAhead.BOTH, true, false, 15_000, 90_000, 1));
        assertEquals(ReadAhead.CURRENT, readAhead(ReadAhead.BOTH, true, false, 15_000, 90_000, 2));
    }

    @Test public void fullyBufferedTailKeepsTheUpcomingEpisodeWithoutExtraDiskTraffic() {
        assertEquals(ReadAhead.NEXT, readAhead(ReadAhead.BOTH, true, false, 2_000, 2_000, 2));
        assertEquals(ReadAhead.NEXT, readAhead(ReadAhead.NEXT, true, false, 498, 500, 2));
        assertEquals(ReadAhead.NONE, readAhead(ReadAhead.NEXT, true, false, 500, -1, 1));
    }

    @Test public void nextEpisodeWindowUsesTheEffectiveEnding() {
        assertFalse(PlaybackPreset.nearEpisodeEnd(0, -1, 0, 0));
        assertFalse(PlaybackPreset.nearEpisodeEnd(0, 600_000, 0, 30_000));
        assertTrue(PlaybackPreset.nearEpisodeEnd(450_000, 600_000, 0, 30_000));
        assertFalse(PlaybackPreset.nearEpisodeEnd(450_000, 600_000, 0, 0));
        assertTrue(PlaybackPreset.nearEpisodeEnd(1_000, 30_000, 0, 30_000));
        assertTrue(PlaybackPreset.nearEpisodeEnd(20_000, 30_000, 15_000, 20_000));
        assertFalse(PlaybackPreset.nearEpisodeEnd(30_000, 30_000, 0, 0));
    }
}
