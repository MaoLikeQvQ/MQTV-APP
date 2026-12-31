package com.fongmi.android.tv.playback.vod;

import com.fongmi.android.tv.bean.History;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class VodHistoryPolicyTest {

    private final VodHistoryPolicy policy = new VodHistoryPolicy();
    private final History history = new History();

    @Test
    public void replayOverridesSourceResumeOnlyForThatRequest() {
        history.setPosition(60_000);
        policy.applyPlaybackPosition(history, 42_000L, true);
        assertEquals(0, policy.startPositionMs(history));
        history.setOpening(5_000);
        policy.applyPlaybackPosition(history, 42_000L, true);
        assertEquals(5_000, policy.startPositionMs(history));
        policy.applyPlaybackPosition(history, 42_000L, false);
        assertEquals(42_000, policy.startPositionMs(history));
        policy.applyPlaybackPosition(history, null, false);
        assertEquals(42_000, policy.startPositionMs(history));
    }

    @Test
    public void finishedEpisodesDoNotResumeOnTheirLastFrame() {
        history.setOpening(5_000);
        history.setDuration(90_000);
        for (long end : new long[]{90_000, 90_090}) {
            history.setPosition(end);
            policy.applyPlaybackPosition(history, null, false);
            assertEquals(5_000, policy.startPositionMs(history));
        }
        history.setPosition(89_999);
        policy.applyPlaybackPosition(history, null, false);
        assertEquals(89_999, policy.startPositionMs(history));
        history.setPosition(90_000);
        policy.applyPlaybackPosition(history, 55_000L, false);
        assertEquals(55_000, policy.startPositionMs(history));
    }

    @Test
    public void longEndingFromPreviousEpisodeCannotSkipShortClips() {
        history.setEnding(30_000);
        assertFalse(policy.shouldAdvanceAtEnding(history, 0, 15_000, false));
        assertFalse(policy.shouldAdvanceAtEnding(history, 1_000, 30_000, false));
        assertFalse(policy.shouldAdvanceAtEnding(history, 29_999, 60_000, false));
        assertTrue(policy.shouldAdvanceAtEnding(history, 30_000, 60_000, false));
        assertFalse(policy.shouldAdvanceAtEnding(history, 31_000, 60_000, true));
        history.setOpening(30_000);
        assertFalse(policy.shouldAdvanceAtEnding(history, 30_000, 60_000, false));
        assertFalse(policy.shouldAdvanceAtEnding(history, 30_000, 45_000, false));
    }
}
