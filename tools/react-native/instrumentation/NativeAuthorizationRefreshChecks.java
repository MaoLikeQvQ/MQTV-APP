package com.fongmi.android.tv.api.netdisk;

import android.util.AtomicFile;
import com.fongmi.android.tv.api.config.QuarkAuthorization;
import com.fongmi.android.tv.api.config.UcAuthorization;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONObject;

/** 隔离文件和本地假后台验证主动刷新，不读取真实凭据、不调用外部服务。 */
final class NativeAuthorizationRefreshChecks {
    private static void check(boolean valid, String message) { if (!valid) throw new AssertionError(message); }
    private static Object call(Object target, String method, Class<?>[] types, Object... args) throws Exception {
        Method action = target.getClass().getMethod(method, types);
        try { return action.invoke(target, args); }
        catch (InvocationTargetException error) { if (error.getCause() instanceof Exception cause) throw cause; throw error; }
    }
    private static JSONObject refresh(Object auth) throws Exception { return (JSONObject) call(auth, "refresh", new Class<?>[]{}); }
    private static String cookie(Object auth) throws Exception { return (String) call(auth, "cookie", new Class<?>[]{}); }
    private static void redeem(Object auth, String code) throws Exception { call(auth, "redeem", new Class<?>[]{String.class}, code); }
    private static Object create(Class<?> type, String endpoint) throws Exception {
        var constructor = type.getDeclaredConstructor(String.class, String.class); constructor.setAccessible(true);
        return constructor.newInstance(endpoint, "refresh-fixture-" + UUID.randomUUID());
    }
    private static Object swap(Class<?> type, Object value) throws Exception {
        var field = type.getDeclaredField("instance"); field.setAccessible(true);
        Object previous = field.get(null); field.set(null, value); return previous;
    }
    private static void clean(Object auth) throws Exception {
        var field = auth.getClass().getDeclaredField("file"); field.setAccessible(true);
        AtomicFile file = (AtomicFile) field.get(auth);
        new AtomicFile(new File(file.getBaseFile().getParentFile(), file.getBaseFile().getName() + ".playback")).delete(); file.delete();
    }
    static void run() throws Exception {
        for (Class<?> type : new Class<?>[]{QuarkAuthorization.class, UcAuthorization.class}) {
            Object local = create(type, "");
            try {
                call(local, "personal", new Class<?>[]{String.class}, "fixture-personal-cookie");
                JSONObject metadata = refresh(local);
                check(metadata.getBoolean("local") && !metadata.getBoolean("codeEnabled"), "local-only capabilities");
                try { redeem(local, "fixture-beta-code"); throw new AssertionError("unconfigured redemption accepted"); }
                catch (IOException expected) { check(expected.getMessage().contains("扫码"), "missing QR guidance"); }
                check("fixture-personal-cookie".equals(cookie(local)), "disabled service lost personal authorization");
            } finally { clean(local); }
        }
        AtomicInteger requests = new AtomicInteger();
        AtomicInteger responseStatus = new AtomicInteger(200);
        var server = new fi.iki.elonen.NanoHTTPD("127.0.0.1", 0) {
            @Override public Response serve(IHTTPSession session) {
                try {
                    var body = new java.util.HashMap<String,String>(); session.parseBody(body);
                    JSONObject request = new JSONObject(body.get("postData"));
                    check("fixture-beta-code".equals(request.getString("authorizationCode")), "refresh lost stored code");
                    check(request.getJSONArray("excludeAccountIds").length() == 0, "refresh must start a new claim round");
                    int round = requests.incrementAndGet();
                    String provider = session.getUri().endsWith("/uc") ? "uc" : "quark";
                    return newFixedLengthResponse(responseStatus.get() == 200 ? Response.Status.OK : Response.Status.SERVICE_UNAVAILABLE, "application/json",
                            new JSONObject().put("provider", provider).put("accountId", "fixture-" + provider + "-" + round)
                                    .put("credential", new JSONObject().put("cookie", "fixture-cookie-" + round)).toString());
                } catch (Exception error) { throw new AssertionError("fixture request", error); }
            }
        };
        server.start();
        String base = "http://127.0.0.1:" + server.getListeningPort() + "/api/authorizations/";
        Object quark = create(QuarkAuthorization.class, base + "quark"), uc = create(UcAuthorization.class, base + "uc");
        Object oldQuark = swap(QuarkAuthorization.class, quark), oldUc = swap(UcAuthorization.class, uc);
        try {
            for (Object auth : new Object[]{quark, uc}) {
                try { refresh(auth); throw new AssertionError("empty code accepted"); }
                catch (IOException expected) { check(expected.getMessage().contains("请先验证"), "missing-code guidance"); }
            }
            check(requests.get() == 0, "no-code refresh contacted backend");
            redeem(quark, "fixture-beta-code");
            check(refresh(uc).getBoolean("cached"), "UC failed to reuse saved Quark code");
            for (Object auth : new Object[]{quark, uc}) {
                String previous = cookie(auth);
                call(auth, "saveFile", new Class<?>[]{String.class,String.class,String.class},
                        ((JSONObject) readState(auth)).getString("accountId"), "fixture-file", "saved-fid");
                call(auth, "playbackCache", new Class<?>[]{JSONObject.class}, new JSONObject().put("marker", "old-cache"));
                String previousRevision = (String)call(auth,"playbackCacheRevision",new Class<?>[]{});
                responseStatus.set(503);
                try { refresh(auth); throw new AssertionError("backend failure accepted"); }
                catch (IOException expected) { check(previous.equals(cookie(auth)), "failed refresh replaced account"); }
                check(((JSONObject) call(auth,"playbackCache",new Class<?>[]{})).has("marker"), "failed refresh cleared cache");
                responseStatus.set(200);
                JSONObject metadata = refresh(auth);
                check(metadata.getBoolean("cached") && !metadata.has("cookie") && !metadata.has("authorizationCode"), "refresh leaked credentials");
                check(!previous.equals(cookie(auth)), "refresh reused cached cookie without backend claim");
                check(((JSONObject)call(auth,"playbackCache",new Class<?>[]{})).length() == 0, "successful refresh retained old playback cache");
                check(!((JSONObject)readState(auth)).has("savedFiles"), "successful refresh retained old transfers");
                try {
                    call(auth,"playbackCache",new Class<?>[]{JSONObject.class,String.class},new JSONObject().put("marker","stale-scan"),previousRevision);
                    throw new AssertionError("old scan overwrote refreshed cache");
                } catch (IOException expected) { check(expected.getMessage().contains("授权已更新"), "stale cache write guidance"); }
                call(auth,"personal",new Class<?>[]{String.class,String.class,String.class},"fixture-personal-cookie","fixture-personal","fixture-personal-name");
                int before = requests.get();
                check(refresh(auth).getBoolean("local") && "fixture-personal-cookie".equals(cookie(auth)), "refresh replaced personal QR authorization");
                check(requests.get() == before, "personal refresh contacted backend");
            }
            // 独立空夸克状态应复用UC保留的码；先恢复UC为受管授权。
            redeem(uc, "fixture-beta-code");
            Object emptyQuark = create(QuarkAuthorization.class, base + "quark");
            swap(QuarkAuthorization.class, emptyQuark);
            try { check(refresh(emptyQuark).getBoolean("cached"), "Quark failed to reuse saved UC code"); }
            finally { clean(emptyQuark); }
        } finally {
            swap(QuarkAuthorization.class, oldQuark); swap(UcAuthorization.class, oldUc);
            server.stop(); clean(quark); clean(uc);
        }
    }
    private static Object readState(Object auth) throws Exception {
        var field = auth.getClass().getDeclaredField("state"); field.setAccessible(true); return field.get(auth);
    }
}
