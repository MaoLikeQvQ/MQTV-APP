package com.fongmi.android.tv.webui;

import com.fongmi.android.tv.utils.Task;
import com.fongmi.android.tv.webui.service.NativeAppInput;
import com.fongmi.android.tv.webui.service.QrImage;
import com.fongmi.tv.core.SubscriptionAddress;
import com.github.catvod.utils.Asset;
import com.github.catvod.utils.Util;

import org.json.JSONObject;

import java.io.DataInputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import fi.iki.elonen.NanoHTTPD;

/** One temporary listener for one visible TV QR code. Never reads or applies saved subscriptions. */
final class SubscriptionReceiver extends NanoHTTPD {
    private final String id = UUID.randomUUID().toString();
    private boolean closed;
    private JSONObject draft;

    private SubscriptionReceiver(String ip) {
        super(ip, 0);
    }

    static SubscriptionReceiver open() throws Exception {
        String ip = Util.getIp();
        InetAddress address = InetAddress.getByName(ip);
        if (!(address instanceof Inet4Address) || !address.isSiteLocalAddress())
            throw new IllegalArgumentException("请将电视连接到家庭局域网后重试");
        var receiver = new SubscriptionReceiver(ip);
        receiver.start(5000);
        return receiver;
    }

    JSONObject code() throws Exception {
        String address = "http://" + getHostname() + ":" + getListeningPort() + "/#" + id;
        return new JSONObject().put("id", id).put("qr", QrImage.png(address));
    }

    boolean matches(String value) {
        return id.equals(value);
    }

    synchronized JSONObject poll() throws Exception {
        if (closed) return new JSONObject().put("state", "expired");
        if (draft == null) return new JSONObject().put("state", "waiting");
        JSONObject result = draft;
        close();
        return result;
    }

    synchronized void close() {
        if (closed) return;
        closed = true;
        draft = null;
        // Let the phone finish receiving the HTTP acknowledgement before closing client sockets.
        Task.schedule(this::stop, 1, TimeUnit.SECONDS);
    }

    @Override public Response serve(IHTTPSession session) {
        if (!"/".equals(session.getUri())) return reply(Response.Status.NOT_FOUND);
        synchronized (this) {
            if (closed || draft != null) return reply(Response.Status.GONE);
        }
        if (session.getMethod() == Method.GET) {
            var html = Asset.open("subscription.html");
            if (html == null) return reply(Response.Status.NOT_FOUND);
            var page = newChunkedResponse(Response.Status.OK, "text/html; charset=utf-8", html);
            page.addHeader("Cache-Control", "no-store");
            page.addHeader("Referrer-Policy", "no-referrer");
            page.addHeader("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; connect-src 'self'; frame-ancestors 'none'; form-action 'none'");
            return page;
        }
        var headers = session.getHeaders();
        if (session.getMethod() != Method.POST || !matches(headers.get("x-mqtv-pair")))
            return reply(Response.Status.FORBIDDEN);
        try {
            int length = Integer.parseInt(headers.get("content-length"));
            if (length < 1 || length > 32768) return reply(Response.Status.BAD_REQUEST);
            byte[] bytes = new byte[length];
            new DataInputStream(session.getInputStream()).readFully(bytes);
            var body = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            String url = SubscriptionAddress.validate(NativeAppInput.text(body.opt("url"), "url", 4096));
            String name = body.has("name") ? NativeAppInput.editableText(body.opt("name"), "name", 100, false).trim() : "";
            synchronized (this) {
                if (closed || draft != null) return reply(Response.Status.GONE);
                draft = new JSONObject().put("state", "received").put("url", url).put("name", name)
                        .put("host", SubscriptionAddress.displayName("", url));
            }
            return reply(Response.Status.OK);
        } catch (Exception invalid) {
            return reply(Response.Status.BAD_REQUEST);
        }
    }

    private static Response reply(Response.Status status) {
        Response response = newFixedLengthResponse(status, MIME_PLAINTEXT, "");
        response.closeConnection(true);
        return response;
    }
}
