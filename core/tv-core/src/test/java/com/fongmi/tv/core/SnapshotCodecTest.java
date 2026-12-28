package com.fongmi.tv.core;

import org.junit.Test;
import static org.junit.Assert.*;

public class SnapshotCodecTest {
    @Test public void legacyAndCompressedDataRoundTrip() {
        String legacy = "{\"sites\":[]}";
        assertSame(legacy, SnapshotCodec.encode(legacy));
        assertSame(legacy, SnapshotCodec.decode(legacy));
        String large = "中文剧情".repeat(150000);
        String stored = SnapshotCodec.encode(large);
        assertTrue(stored.startsWith("gzip1:"));
        assertEquals(large, SnapshotCodec.decode(stored));
        assertNull(SnapshotCodec.decode("gzip1:invalid"));
    }

    @Test public void rejectOversizedSnapshotsBeforeCommit() {
        assertThrows(IllegalArgumentException.class, () -> SnapshotCodec.encode("x".repeat(17 * 1024 * 1024)));
    }
}
