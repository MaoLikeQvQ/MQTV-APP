package com.fongmi.quickjs.utils;

import org.junit.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;

public class ModuleTest {

    @Test
    public void sameUrlIsIndependentAcrossSubscriptionsAndOldCleanup() {
        AtomicInteger reads = new AtomicInteger();
        Module old = new Module(name -> "old");
        Module current = new Module(name -> "new" + reads.incrementAndGet());
        assertEquals("old", old.fetch("a.js"));
        assertEquals("new1", current.fetch("a.js"));
        old.clear();
        assertEquals("new1", current.fetch("a.js"));
        current.clear();
        assertEquals("new2", current.fetch("a.js"));
    }

    @Test
    public void emptyAndInvalidScriptResponsesCanBeRetried() {
        AtomicInteger reads = new AtomicInteger();
        Module modules = new Module(name -> switch (reads.incrementAndGet()) {
            case 1 -> "";
            case 2 -> "<html>network error</html>";
            default -> "export default {}";
        });
        assertEquals("", modules.fetch("a.js"));
        assertEquals("<html>network error</html>", modules.fetch("a.js"));
        modules.remove("a.js");
        assertEquals("export default {}", modules.fetch("a.js"));
        assertEquals("export default {}", modules.fetch("a.js"));
        assertEquals(3, reads.get());
    }

    @Test
    public void cacheRetainsFiftyMostRecentlyUsedModules() {
        AtomicInteger reads = new AtomicInteger();
        Module modules = new Module(name -> "v" + reads.incrementAndGet());
        for (int i = 0; i < 50; i++) modules.fetch(i + ".js");
        assertEquals("v1", modules.fetch("0.js"));
        modules.fetch("50.js");
        assertEquals("v1", modules.fetch("0.js"));
        assertEquals("v52", modules.fetch("1.js"));
    }
}
