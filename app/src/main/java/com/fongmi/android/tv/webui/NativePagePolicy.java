package com.fongmi.android.tv.webui;

import java.net.URI;
import java.util.Set;

/** Only the packaged application page may reach the native command surface. */
public final class NativePagePolicy {
    public static final String ORIGIN = "https://appassets.androidplatform.net";
    public static final String PAGE = ORIGIN + "/webui/index.html?nativeApp=1";
    private static final Set<String> ACTIONS = Set.of("bootstrap", "home.load", "search.terms", "search.history", "search.history.clear", "search.start", "search.snapshot", "search.cancel",
            "detail.load", "history.list", "history.delete", "favorites.list", "favorites.set", "settings.get", "settings.set", "settings.mpv.get", "settings.mpv.set",
            "authorization.get", "authorization.code", "authorization.qr.create", "authorization.qr.poll", "authorization.qr.cancel",
            "resources.status", "resources.update", "playback.open", "update.check", "update.state", "update.download", "update.install",
            "platform.open", "app.exit", "navigation.save", "navigation.get", "environment.get", "config.set", "sites.select",
            "live.groups", "live.channels", "live.unlock", "live.configure", "playback.live.open", "backup.list", "backup.create", "backup.restore");
    private NativePagePolicy() {}
    public static boolean isLocal(String value) {
        try {
            URI uri = new URI(value);
            String path = uri.getRawPath();
            return "https".equals(uri.getScheme()) && "appassets.androidplatform.net".equals(uri.getHost())
                    && uri.getPort() == -1 && uri.getRawUserInfo() == null && path != null
                    && path.startsWith("/webui/") && !path.contains("..") && !path.contains("%") && !path.contains("\\");
        } catch (Exception invalid) { return false; }
    }
    public static boolean validRequest(String id, String action, int version) {
        return version == 1 && id != null && id.matches("[A-Za-z0-9_-]{1,128}") && ACTIONS.contains(action);
    }
}
