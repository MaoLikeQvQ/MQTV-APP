package com.fongmi.android.tv.bean;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import com.fongmi.android.tv.api.parser.EpgParser;

import org.junit.Test;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.TimeUnit;

public class EpgDataTest {

    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");

    @Test public void dailyJsonUsesRequestDateAndSelectsOnlyTheNextShowAtTheBoundary() {
        Epg day = Epg.parseDays("""
                {"epg_data":[
                  {"title":"Late","start":"23:00","end":"00:15"},
                  {"title":"Late","start":"2026/12/20 23:00:00","end":"2026/12/21 00:15:00"},
                  {"title":"Next","start":"2026-12-21 00:15","end":"01:00"}
                ]}
                """, "A", "2026-12-20", SHANGHAI).get(0);
        assertEquals("2026-12-20", day.getDate());
        assertEquals(2, day.getList().size());
        EpgData late = day.getList().get(0);
        assertEquals("昨天 23:00 ~ 今天 00:15", late.getTime(d -> d.getDayOfMonth() == 20 ? "昨天" : "今天"));
        long boundary = Instant.parse("2026-12-20T16:15:00Z").toEpochMilli();
        assertEquals("Late", day.selected(boundary - 1).getEpgData().getTitle());
        assertEquals("Next", day.selected(boundary).getEpgData().getTitle());
        assertFalse(late.isSelected());
        assertEquals(-1, day.getInRange(Instant.parse("2026-12-20T17:00:00Z").toEpochMilli()));
    }

    @Test public void fullDatesDoNotWrapAnExplicitlyReversedOrInvalidTime() {
        Epg epg = Epg.objectFrom("""
                {"date":"2026-02-28","epg_data":[null,
                  {"start":"2026-02-30 23:00","end":"2026-03-01 00:00"},
                  {"start":"2026-02-28 23:00","end":"2026-02-28 00:00"},
                  {"start":"21:00","end":"21:00"},
                  {"start":"23:00","end":"24:00:00"}
                ]}
                """, "A", SHANGHAI);
        assertEquals(4, epg.getList().size());
        for (int i = 0; i < 3; i++) assertFalse(epg.getList().get(i).isValidRange());
        assertEquals(3, epg.getInRange(Instant.parse("2026-02-28T15:30:00Z").toEpochMilli()));
    }

    @Test public void calendarRolloverUsesTheSourceTimeZoneAcrossDaylightSaving() {
        EpgData show = Epg.objectFrom("""
                {"date":"2025-03-08","epg_data":[{"start":"23:00","end":"03:30"}]}
                """, "A", ZoneId.of("America/New_York")).getList().get(0);
        assertEquals(TimeUnit.MINUTES.toMillis(210), show.getEndTime() - show.getStartTime());
    }

    @Test public void xmltvFiltersChannelsOrdersDaysAndInfersOnlyMissingStops() {
        String xml = """
                <tv>
                  <channel id="x"><display-name>A</display-name></channel>
                  <programme channel="y" start="20261004160000Z" stop="20261004161500Z"><title>Other</title></programme>
                  <programme channel="x" start="202610050015 +08:00" stop="20261005010000"><title>Late</title></programme>
                  <programme channel="x" start="20261004153000 UTC"><title>Late</title></programme>
                  <programme channel="x" start="20261004233000 +0800"><title>Late</title></programme>
                  <programme channel="x" start="20261005011500" stop="20261005010000"><title>Bad</title></programme>
                  <programme channel="x" start="20261005013000"><title>Unknown end</title></programme>
                </tv>
                """;
        List<Epg> days = Epg.parseDays(xml, "A", SHANGHAI);
        assertEquals(List.of("2026-10-04", "2026-10-05"), days.stream().map(Epg::getDate).toList());
        assertTrue(days.get(0).isXml());
        assertEquals(1, days.get(0).getList().size());
        assertEquals(1, days.get(1).getList().size());
        EpgData first = days.get(0).getList().get(0);
        EpgData second = days.get(1).getList().get(0);
        assertEquals("10-04 23:30 ~ 10-05 00:15", first.getTime());
        assertEquals(first.getEndTime(), second.getStartTime());
        assertNotEquals(first, second);
        assertEquals("Late", second.getTitle());
        assertTrue(EpgParser.getEpgDays(xml, "missing", SHANGHAI).isEmpty());
    }

    @Test public void catchupUsesSourceTimeUnlessUtcIsExplicitAndKeepsExistingQuery() {
        EpgData data = Epg.parseDays("""
                {"date":"2026-12-31","epg_data":[{"start":"23:55","end":"00:10"}]}
                """, "A", SHANGHAI).get(0).getList().get(0);
        assertEquals("2026-12-31 23:55 ~ 2027-01-01 00:10", data.getTime());
        assertEquals("clock=20261231T155500Z-20261231T161000Z", data.getRange());
        assertFalse(data.isOutsideCatchupRange(data.getStartTime()));
        assertTrue(data.isOutsideCatchupRange(data.getStartTime() + 1));
        Catchup catchup = Catchup.PLTV(3);
        catchup.setSource("?local=${(b)yyyyMMddHHmmss}&utc=${(e)yyyyMMddHHmmss|UTC}&t={utc}");
        String expected = "https://live.example/TVOD/1?ch=1&local=20261231235500&utc=20261231161000&t=" + data.getStartTime() / 1000;
        assertEquals(expected, catchup.format("https://live.example/PLTV/1?ch=1", data));
    }

    @Test public void catchupDayOverrideDoesNotMutateOtherChannels() {
        Catchup shared = Catchup.PLTV();
        Catchup channel = Catchup.create();
        channel.setDays("3");
        Catchup merged = Catchup.decide(channel, shared);
        assertEquals("7", shared.getDays());
        assertEquals(3, merged.getDayCount());
        assertEquals(shared.getSource(), merged.getSource());
        channel.setDays("-2");
        assertEquals(0, channel.getDayCount());
        channel.setDays("invalid");
        assertEquals(0, channel.getDayCount());
        channel.setRegex("[");
        assertFalse(channel.match("https://live.example/1"));
    }
}
