package com.fongmi.android.tv.api;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import okhttp3.FormBody;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/** Exercises production QR parsing and cancellation with artificial responses; no network calls. */
public final class UcLoginRegressionTest {
    private static Response reply(Request request, String body, String cookie) {
        Response.Builder result = new Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("fixture")
                .body(ResponseBody.create(null, body));
        if (cookie != null) result.header("Set-Cookie", cookie);
        return result.build();
    }
    private static void check(boolean valid, String message) { if (!valid) throw new AssertionError(message); }
    private static void checkCasRequest(Request request) {
        check(request.url().host().equals("api.open.uc.cn"), "UC CAS origin");
        check(request.method().equals("POST"), "UC CAS must POST official form");
        check(request.url().query() == null, "CAS parameters belong in form body");
        check(request.body() instanceof FormBody, "CAS request must use application/x-www-form-urlencoded");
        FormBody body = (FormBody) request.body();
        java.util.Map<String, String> fields = new java.util.HashMap<>();
        for (int index = 0; index < body.size(); index++) fields.put(body.name(index), body.value(index));
        check(fields.get("client_id").equals("381"), "official UC client_id");
        check(fields.get("v").equals("1.2"), "official CAS version");
        check(fields.get("request_id").matches("[0-9]{13}"), "CAS request_id is milliseconds");
        check(Math.abs(System.currentTimeMillis() - Long.parseLong(fields.get("request_id"))) < 30000, "fresh request_id");
        boolean polling = request.url().encodedPath().endsWith("getServiceTicketByQrcodeToken");
        check(fields.size() == (polling ? 4 : 3), "CAS form has exact protocol fields");
        if (polling) check(fields.get("token").equals("fixture-token"), "poll carries created token");
    }
    private static UcLogin login(AtomicInteger writes, AtomicReference<String> credential, boolean invalidMember, boolean missingCookie) {
        OkHttpClient client = new OkHttpClient.Builder().addInterceptor(chain -> {
            Request request = chain.request();
            String path = request.url().encodedPath();
            if (path.startsWith("/cas/ajax/")) checkCasRequest(request);
            if (path.endsWith("getTokenForQrcodeLogin")) {
                check(request.url().host().equals("api.open.uc.cn"), "UC CAS origin");
                return reply(request, "{\"status\":2000000,\"data\":{\"members\":{\"token\":\"fixture-token\"}}}", null);
            }
            if (path.endsWith("getServiceTicketByQrcodeToken")) return reply(request, "{\"status\":2000000,\"data\":{\"members\":{\"service_ticket\":\"fixture-ticket\"}}}", null);
            if (path.equals("/account/info")) {
                check(request.url().host().equals("drive.uc.cn"), "ticket exchange origin");
                return reply(request, "{\"success\":true,\"data\":{\"uid\":\"fixture-user\",\"nickname\":\"fixture-name\"}}", "__pus=fixture-account; Secure; Domain=.uc.cn");
            }
            if (path.equals("/")) throw new AssertionError("UC login must not depend on homepage warm-up");
            if (path.endsWith("/member")) {
                check(request.url().queryParameter("pr").equals("UCBrowser"), "UC API client required");
                check(request.header("Cookie").contains("__pus=fixture-account"), "member receives verified account cookie");
                check(!request.header("Cookie").contains("__puus="), "member must be allowed to complete download session");
                return reply(request, invalidMember ? "{\"code\":41001}" : "{\"code\":0,\"data\":{\"uid\":\"fixture-user\"}}", missingCookie ? null : "__puus=fixture-session; Secure; Domain=.uc.cn");
            }
            throw new AssertionError("Unexpected request " + path);
        }).build();
        return new UcLogin(client, (cookie, account, name) -> { check(account.equals("personal-fixture-user"), "identity"); credential.set(cookie); writes.incrementAndGet(); });
    }
    public static void main(String[] args) throws Exception {
        AtomicInteger writes = new AtomicInteger(); AtomicReference<String> cookie = new AtomicReference<>();
        UcLogin success = login(writes, cookie, false, false); success.create();
        check(success.scanUrl.startsWith("https://su.uc.cn/1_n0ZCv?"), "official scan URL");
        HttpUrl scan = HttpUrl.get(success.scanUrl);
        check("381".equals(scan.queryParameter("client_id")), "QR uses official UC client_id");
        check("S:custom|C:titlebar_fix".equals(scan.queryParameter("uc_biz_str")), "QR keeps UC titlebar business parameters");
        check("dsdnfrpfbivesscpgimibtbmnijblauputogpintnwktprchmt".equals(scan.queryParameter("uc_param_str")), "QR preserves UC parameters");
        check("fixture-token".equals(scan.queryParameter("token")), "QR carries created token");
        check(success.poll(), "successful authorization"); check(writes.get() == 1 && cookie.get().contains("__puus=fixture-session"), "save verified cookie");
        for (boolean invalidMember : new boolean[]{false, true}) {
            UcLogin invalid = login(writes, cookie, invalidMember, !invalidMember); invalid.create();
            try { invalid.poll(); throw new AssertionError("invalid session accepted"); } catch (java.io.IOException expected) { }
        }
        check(writes.get() == 1, "failed verification preserves previous authorization");
        UcLogin cancelled = login(writes, cookie, false, false); cancelled.create(); cancelled.cancel();
        try { cancelled.poll(); throw new AssertionError("cancelled session accepted"); } catch (java.io.IOException expected) { }
        check(writes.get() == 1, "cancel cannot overwrite authorization");
        for (int status : new int[]{50004001, 50004002, 50004003}) {
            AtomicInteger requests = new AtomicInteger();
            UcLogin waiting = new UcLogin(new OkHttpClient.Builder().addInterceptor(chain -> {
                requests.incrementAndGet();
                checkCasRequest(chain.request());
                return reply(chain.request(), chain.request().url().encodedPath().endsWith("getTokenForQrcodeLogin")
                        ? "{\"status\":2000000,\"data\":{\"members\":{\"token\":\"fixture-token\"}}}"
                        : "{\"status\":" + status + "}", null);
            }).build(), (a,b,c) -> { throw new AssertionError("unconfirmed QR must not save"); });
            waiting.create();
            if (status == 50004001) check(!waiting.poll(), "only 50004001 keeps waiting");
            else {
                try { waiting.poll(); throw new AssertionError("expired QR accepted as waiting: " + status); }
                catch (java.io.IOException expected) { check(expected.getMessage().contains("二维码已过期"), "server QR expiry must be visible"); }
            }
            check(requests.get() == 2, "unconfirmed QR cannot exchange credentials");
        }
        System.out.println("UC login regression: official POST/form/QR contract, member session completion, success, waiting, server expiry, invalid member, missing session, cancellation passed");
    }
}
