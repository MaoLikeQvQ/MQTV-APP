package com.fongmi.tv.core;

import org.junit.Test;
import static org.junit.Assert.*;

public class SubscriptionAddressTest {
    @Test public void exactQueryAndNoDeviceInjection() {
        for (String suffix : new String[]{"", "?client=mobile", "?a=1&a=2&token=x%2By%3D&b=&c=+",
                "?sig=ABC%2f%2F&中文=资源"}) {
            String url = "https://box.example/tv" + suffix;
            assertEquals(url, SubscriptionAddress.validate(" " + url + " "));
        }
    }

    @Test public void credentialsStayOutOfLabelsAndErrors() {
        String url = "https://me:credential@box.example/private/key?token=secret";
        assertEquals("box.example", SubscriptionAddress.displayName(url, url));
        assertEquals("家里", SubscriptionAddress.displayName(" 家里 ", url));
        for (String invalid : new String[]{"", "file:///private", "https://", "https://a:99999",
                "https://box.example/?secret=bad%xx", "http://x/\r\nsecret", "http://x/#secret"}) {
            IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                    () -> SubscriptionAddress.validate(invalid));
            assertFalse(error.getMessage().contains("secret"));
        }
    }

    @Test public void migrateOnlyExplicitSelection() {
        String url = "https://box.example/api/resources";
        assertFalse(SubscriptionAddress.isManualLegacy("资源池", url, url));
        assertFalse(SubscriptionAddress.isManualLegacy("聚合搜索资源", url, url));
        assertFalse(SubscriptionAddress.isManualLegacy("自定义配置", url, ""));
        assertTrue(SubscriptionAddress.isManualLegacy("自定义配置", url, url));
    }
}
