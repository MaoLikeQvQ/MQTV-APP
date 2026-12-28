package com.fongmi.android.tv.playback.live;

import com.fongmi.android.tv.bean.Channel;
import com.fongmi.android.tv.bean.Epg;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.playback.PlaybackResult;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

public class LiveRefreshTest {
    @Test public void aLateResponseForTheSameChannelCannotReplaceTheLatestRequest() {
        Channel channel = new Channel();
        LivePlaybackState state = new LivePlaybackState();
        state.setChannel(channel);
        LivePlayRequest earlier = LivePlayRequest.live(channel, 0);
        LivePlayRequest latest = LivePlayRequest.live(channel, 0);
        state.setPendingRequest(earlier);
        state.setPendingRequest(latest);
        assertTrue(earlier.matches(latest));
        LivePlaybackController controller = new LivePlaybackController(null, null, state);
        controller.onPlaybackResult(new PlaybackResult<>(earlier, new Result()));
        assertSame(latest, state.getPendingRequest());
        assertNull(state.getPlayingRequest());
    }

    @Test public void updatingTheGuideDoesNotChangeWhatAnotherReaderIsIterating() {
        Channel channel = new Channel();
        Epg first = day("2026-12-20");
        Epg next = day("2026-12-21");
        Epg updated = day("2026-12-20");
        channel.setDataList(List.of(first, next));
        List<Epg> previous = channel.getDataList();
        channel.setData(updated);
        assertEquals(List.of(first, next), previous);
        assertEquals(List.of(next, updated), channel.getDataList());
    }

    private Epg day(String date) {
        return new Epg() {
            @Override public String getDate() { return date; }
        };
    }
}
