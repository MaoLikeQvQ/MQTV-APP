package com.fongmi.android.tv.webui;

import java.util.Set;

/** Allow only supported commands from the packaged React Native bundle. */
public final class NativeRequestPolicy {
    private static final Set<String> ACTIONS = Set.of("bootstrap", "home.load", "search.terms", "search.history", "search.history.clear", "search.start", "search.snapshot", "search.cancel",
            "offline.list", "offline.enqueue", "offline.status", "offline.cancel", "offline.delete", "offline.retry", "offline.play",
            "local.list", "local.play",
            "detail.load", "detail.state", "history.list", "history.delete", "favorites.list", "favorites.set", "settings.get", "settings.set",
            "subscription.verify", "subscription.commit", "subscription.cancel",
            "subscription.qr.create", "subscription.qr.poll", "subscription.qr.cancel",
            "subscription.list", "subscription.add", "subscription.edit", "subscription.activate", "subscription.refresh", "subscription.remove", "subscription.trust",
            "authorization.get", "authorization.refresh", "authorization.code", "authorization.qr.create", "authorization.qr.open", "authorization.qr.poll", "authorization.qr.cancel",
            "resources.status", "resources.update", "playback.open", "playback.cancel", "playback.close", "playback.select", "update.check", "theme.set",
            "library.status", "platform.open", "app.exit", "environment.get", "config.set", "sites.select",
            "live.groups", "live.channels", "live.unlock", "live.configure", "playback.live.open", "backup.list", "backup.create", "backup.restore");
    private NativeRequestPolicy() {}
    public static boolean validRequest(String id, String action, int version) {
        return version == 1 && id != null && id.matches("[A-Za-z0-9_-]{1,128}") && ACTIONS.contains(action);
    }
}
