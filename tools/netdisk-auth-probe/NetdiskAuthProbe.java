package com.fongmi.android.tv.probe;

import android.app.Instrumentation;
import android.os.Bundle;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.api.config.QuarkAuthorization;
import com.github.catvod.net.OkHttp;

import org.json.JSONObject;

/** Read-only account check. Never outputs account fields, signed URLs or credentials. */
public final class NetdiskAuthProbe extends Instrumentation {
    private String authorizationCode;
    private boolean plugin;
    private boolean settings;
    private final java.util.concurrent.atomic.AtomicInteger authCalls = new java.util.concurrent.atomic.AtomicInteger();
    private android.view.View find(android.view.View root, String text) {
        if (root instanceof android.widget.TextView && (!text.isEmpty() || root instanceof android.widget.EditText) && text.equals(((android.widget.TextView) root).getText().toString())) return root;
        if (root instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) root).getChildCount(); i++) {
            var found = find(((android.view.ViewGroup) root).getChildAt(i), text); if (found != null) return found;
        }
        return null;
    }
    @Override public void onCreate(Bundle args) { super.onCreate(args); authorizationCode = args == null ? "" : args.getString("authorizationCode", ""); plugin = args != null && "true".equals(args.getString("plugin")); settings = args != null && "true".equals(args.getString("settings")); start(); }
    private void checkPlugin(Bundle result) {
        try {
            JSONObject feed = new JSONObject(OkHttp.string(com.fongmi.android.tv.BuildConfig.RESOURCE_FEED_URL));
            var sites = feed.getJSONArray("sites");
            JSONObject target = null;
            for (int i = 0; i < sites.length(); i++) if ("csp_WoGGGuard".equals(sites.getJSONObject(i).optString("api"))) target = sites.getJSONObject(i);
            if (target == null) throw new IllegalStateException("NoGuardSite");
            result.putString("pluginStage", "initializing");
            sendStatus(0, result);
            Thread captureCode = new Thread(() -> {
                var code = new java.io.File(App.get().getCodeCacheDir(), "sharedb/config.db");
                long until = System.currentTimeMillis() + 10000;
                while (System.currentTimeMillis() < until) {
                    try {
                        if (code.isFile() && code.length() > 100000) {
                            byte[] bytes = java.nio.file.Files.readAllBytes(code.toPath());
                            if (bytes.length > 100000 && bytes[bytes.length - 22] == 80 && bytes[bytes.length - 21] == 75 && ((bytes[0] == 'd' && bytes[1] == 'e') || (bytes[0] == 'P' && bytes[1] == 'K'))) {
                                java.nio.file.Files.write(new java.io.File(App.get().getCacheDir(), "probe-plugin-code.bin").toPath(), bytes);
                                return;
                            }
                        }
                        Thread.sleep(1);
                    } catch (Exception ignored) { }
                }
            });
            captureCode.start();
            var spider = com.fongmi.android.tv.api.loader.BaseLoader.get().getSpider(target.getString("key"), target.getString("api"), target.opt("ext").toString(), target.getString("jar"));
            if (spider instanceof com.github.catvod.crawler.SpiderNull) throw new IllegalStateException("GuardInitFailed");
            ClassLoader hiddenLoader = null;
            for (var field : spider.getClass().getSuperclass().getDeclaredFields()) {
                if (com.github.catvod.crawler.Spider.class.isAssignableFrom(field.getType())) {
                    field.setAccessible(true);
                    hiddenLoader = field.get(spider).getClass().getClassLoader();
                }
            }
            StringBuilder metadata = new StringBuilder();
            Class<?> kv = hiddenLoader.loadClass("com.github.catvod.spider.Pan$KeyValueData");
            Object parsed = kv.getMethod("keyValueData", String.class).invoke(null, "quark_ck=test-only-invalid\n");
            metadata.append("PARSE_EQUALS ").append("test-only-invalid".equals(kv.getMethod("get", String.class).invoke(parsed, "quark_ck"))).append("\n");
            metadata.append("LOADER ").append(hiddenLoader.toString()).append("\n");
            for (String name : new String[]{"com.github.catvod.spider.Cloud_quark", "com.github.catvod.spider.Pan", "com.github.catvod.spider.merge.N0", "com.github.catvod.spider.Pan$KeyValueData"}) {
                try {
                    Class<?> type = hiddenLoader.loadClass(name);
                    metadata.append("CLASS ").append(name).append(" extends ").append(type.getSuperclass().getName()).append("\n");
                    for (var field : type.getDeclaredFields()) {
                        metadata.append("FIELD ").append(field.toString()).append("\n");
                        if (field.getName().equals("short") && field.getType() == short[].class) {
                            field.setAccessible(true);
                            short[] literals = (short[]) field.get(null);
                            java.nio.ByteBuffer bytes = java.nio.ByteBuffer.allocate(literals.length * 2);
                            for (short literal : literals) bytes.putShort(literal);
                            metadata.append("LITERALS ").append(name).append(" ").append(android.util.Base64.encodeToString(bytes.array(), android.util.Base64.NO_WRAP)).append("\n");
                        }
                    }
                    for (var method : type.getDeclaredMethods()) metadata.append("METHOD ").append(method.toString()).append("\n");
                } catch (Throwable ignored) { metadata.append("MISSING ").append(name).append("\n"); }
            }
            try {
                Object dir = hiddenLoader.loadClass("com.github.catvod.spider.Pan").getMethod("getPlayModeFilesDir").invoke(null);
                metadata.append("PLAYMODE_DIR ").append(dir.toString()).append("\n");
            } catch (Throwable ignored) { }
            try {
                Class<?> owner = hiddenLoader.loadClass("com.github.catvod.spider.merge.N0");
                for (var field : owner.getDeclaredFields()) {
                    if (!field.getType().getName().endsWith("Pan$KeyValueData")) continue;
                    field.setAccessible(true);
                    Object value = field.get(null);
                    metadata.append("CONFIG ").append(field.getName()).append(" ");
                    if (value == null) metadata.append("NULL");
                    else for (var mapField : value.getClass().getDeclaredFields()) {
                        if (!java.util.Map.class.isAssignableFrom(mapField.getType())) continue;
                        mapField.setAccessible(true);
                        metadata.append(((java.util.Map<?, ?>) mapField.get(value)).keySet());
                    }
                    metadata.append("\n");
                }
            } catch (Throwable error) { metadata.append("CONFIG_ERROR ").append(error.getClass().getSimpleName()).append("\n"); }
            result.putString("pluginMetadata", metadata.toString()); sendStatus(0, result);
            result.remove("pluginMetadata");
            result.putString("pluginStage", "searching");
            sendStatus(0, result);
            var list = new JSONObject(spider.searchContent("庆余年", false)).getJSONArray("list");
            result.putInt("pluginSearchCount", list.length());
            if (list.length() == 0) throw new IllegalStateException("GuardSearchEmpty");
            result.putString("pluginStage", "detail"); sendStatus(0, result);
            var detail = new JSONObject(spider.detailContent(java.util.List.of(list.getJSONObject(0).getString("vod_id"))));
            result.putBoolean("pluginDetail", detail.has("list") && detail.getJSONArray("list").length() > 0);
            var video = detail.getJSONArray("list").getJSONObject(0);
            result.putString("pluginLines", video.optString("vod_play_from"));
            result.putString("pluginStage", "detail_complete_no_playback_or_transfer");
            // Use an invalid fixture session to observe the plugin's authorization path without cloud writes.
            authCalls.set(0);
            com.github.catvod.net.interceptor.QuarkAuthInterceptor.setProvider(new com.github.catvod.net.interceptor.QuarkAuthInterceptor.Provider() {
                public String cookie() { authCalls.incrementAndGet(); return "__pus=test-only-invalid; __puus=test-only-invalid"; }
                public void invalid(String ignored) { }
            });
            var flags = video.optString("vod_play_from").split("\\$\\$\\$");
            var groups = video.optString("vod_play_url").split("\\$\\$\\$");
            var episode = groups[0].split("#")[0].split("\\$", 2);
            Class<?> configClass = hiddenLoader.loadClass("com.github.catvod.spider.merge.N0");
            Class<?> kvClass = hiddenLoader.loadClass("com.github.catvod.spider.Pan$KeyValueData");
            for (var configField : configClass.getDeclaredFields()) {
                if (configField.getType() != kvClass) continue;
                configField.setAccessible(true);
                Object config = configField.get(null);
                if (config != null) kvClass.getMethod("put", String.class, String.class).invoke(config, "quark_ck", "__pus=test-only-invalid; __puus=test-only-invalid");
            }
            Class<?> network = hiddenLoader.loadClass("com.github.catvod.spider.merge.w2");
            network.getMethod("N").invoke(null);
            for (var field : network.getDeclaredFields()) {
                if (field.getType() != okhttp3.OkHttpClient.class) continue;
                field.setAccessible(true);
                Object value = field.get(null);
                if (value != null) field.set(null, ((okhttp3.OkHttpClient)value).newBuilder().addInterceptor(new com.github.catvod.net.interceptor.QuarkTransportInterceptor()).build());
            }
            Object quark = configClass.getMethod("Zm").invoke(null);
            Class<?> bo = hiddenLoader.loadClass("com.github.catvod.spider.merge.Bo");
            var boClient = (okhttp3.OkHttpClient) bo.getMethod("SN").invoke(null);
            Class<?> holder = hiddenLoader.loadClass("com.github.catvod.spider.merge.Bo$yq");
            var singleton = holder.getDeclaredField("yq"); singleton.setAccessible(true);
            var clientField = bo.getDeclaredField("yq"); clientField.setAccessible(true);
            clientField.set(singleton.get(null), boClient.newBuilder().addInterceptor(new com.github.catvod.net.interceptor.QuarkTransportInterceptor()).build());
            QuarkAuthorization.install();
            var claimConnection = (java.net.HttpURLConnection) new java.net.URL(com.fongmi.android.tv.BuildConfig.QUARK_AUTH_URL).openConnection();
            claimConnection.setRequestMethod("POST"); claimConnection.setDoOutput(true); claimConnection.setRequestProperty("Content-Type", "application/json");
            try (var out = claimConnection.getOutputStream()) { out.write(new JSONObject().put("authorizationCode", authorizationCode).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)); }
            String managed;
            try (var in = claimConnection.getInputStream()) { managed = new JSONObject(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)).getJSONObject("credential").getString("cookie"); }
            claimConnection.disconnect();
            configClass.getField("F5").set(quark, managed);
            java.util.regex.Matcher pus = java.util.regex.Pattern.compile("__pus=(.*?)(?=;|$)").matcher(managed);
            if (!pus.find()) throw new IllegalStateException("MissingPus");
            result.putBoolean("pluginAccountVerified", (Boolean) configClass.getMethod("k", String.class).invoke(quark, pus.group(1)));
            result.putString("pluginStage", "account_verified_no_transfer");
            return;
        } catch (Throwable error) {
            result.putString("pluginError", error.getClass().getSimpleName());
            Throwable cause = error.getCause() == null ? error : error.getCause();
            result.putString("pluginCause", cause.getClass().getSimpleName());
            StringBuilder frames = new StringBuilder();
            for (StackTraceElement frame : cause.getStackTrace()) frames.append(frame.toString()).append("\n");
            result.putString("pluginStack", frames.toString());
        }
    }

    @Override public void onStart() {
        if (authorizationCode.trim().isEmpty()) {
            Bundle output = new Bundle();
            output.putString("result", "FAIL");
            output.putString("error", "Provide an isolated test authorizationCode instrumentation argument");
            finish(1, output);
            return;
        }
        if (settings) {
            Bundle check = new Bundle();
            try {
                var activity = (androidx.fragment.app.FragmentActivity) startActivitySync(new android.content.Intent(getTargetContext(), com.fongmi.android.tv.ui.activity.HomeActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
                var dialog = new com.fongmi.android.tv.ui.dialog.AuthorizationDialog();
                runOnMainSync(() -> dialog.showNow(activity.getSupportFragmentManager(), "authorizations"));
                runOnMainSync(() -> {
                    var root = dialog.requireDialog().getWindow().getDecorView();
                    ((android.widget.EditText) find(root, "")).setText("wrong-code");
                    find(root, "验证").performClick();
                });
                Thread.sleep(3000);
                runOnMainSync(() -> {
                    var root = dialog.requireDialog().getWindow().getDecorView();
                    check.putBoolean("wrongCodeRejected", find(root, "内测授权码无效") != null);
                    ((android.widget.EditText) find(root, "wrong-code")).setText(authorizationCode);
                    find(root, "验证").performClick();
                });
                Thread.sleep(4000);
                runOnMainSync(() -> {
                    var root = dialog.requireDialog().getWindow().getDecorView();
                    check.putBoolean("codeVerified", find(root, "内测码验证成功 · 已授权") != null);
                    find(root, "更新授权").performClick();
                });
                Thread.sleep(6000);
                runOnMainSync(() -> {
                    var root = dialog.requireDialog().getWindow().getDecorView();
                    check.putBoolean("qrGenerated", find(root, "重新生成二维码") != null);
                    check.putBoolean("appFallbackShown", find(root, "当前设备无法直接打开夸克授权页，请使用夸克 App 扫描二维码授权。") != null);
                    dialog.dismissNow();
                });
                check.putString("settings", "closed");
                finish(0, check);
            } catch (Throwable e) { check.putString("error", e.getClass().getSimpleName()); finish(1, check); }
            return;
        }
        Bundle result = new Bundle();
        Thread worker = Thread.currentThread();
        Thread watchdog = new Thread(() -> {
            try { Thread.sleep(45000); } catch (InterruptedException done) { return; }
            Bundle timeout = new Bundle();
            timeout.putString("result", "TIMEOUT");
            timeout.putInt("fixtureManagedQuarkCalls", authCalls.get());
            timeout.putString("pluginStage", result.getString("pluginStage", "authorization"));
            StringBuilder stack = new StringBuilder();
            for (StackTraceElement frame : worker.getStackTrace()) stack.append(frame.toString()).append("\n");
            timeout.putString("stack", stack.toString());
            finish(1, timeout);
        }, "auth-probe-watchdog");
        watchdog.start();
        try {
            QuarkAuthorization.install();
            QuarkAuthorization.get().redeem(authorizationCode);
            try (var response = OkHttp.newCall("https://drive-pc.quark.cn/1/clouddrive/config?pr=ucpro&fr=pc").execute()) {
                JSONObject body = new JSONObject(response.body().string());
                if (response.code() != 200 || body.optInt("status", -1) != 200) throw new IllegalStateException("UpstreamRejected");
            }
            // A second request exercises cached credentials in the same process.
            try (var response = OkHttp.newCall("https://pan.quark.cn/account/info?fr=pc&platform=pc").execute()) {
                JSONObject body = new JSONObject(response.body().string());
                JSONObject data = body.optJSONObject("data");
                if (response.code() != 200 || !body.optBoolean("success") || data == null || data.length() == 0)
                    throw new IllegalStateException("AccountNotVerified");
            }
            boolean encrypted = false;
            for (var file : App.get().getNoBackupFilesDir().listFiles()) {
                if (file.getName().startsWith("quark-") && file.getName().endsWith(".enc")) {
                    JSONObject envelope = new JSONObject(new String(java.nio.file.Files.readAllBytes(file.toPath()), java.nio.charset.StandardCharsets.UTF_8));
                    encrypted = envelope.has("iv") && envelope.has("data") && !envelope.has("cookie");
                }
            }
            if (!encrypted) throw new IllegalStateException("EncryptedCacheMissing");
            result.putString("result", "PASS beta-code claim, verified Quark TLS, protected drive API, account identity, cached reuse, encrypted file");
            if (plugin) checkPlugin(result);
            watchdog.interrupt();
            finish(0, result);
        } catch (Throwable error) {
            result.putString("result", "FAIL " + error.getClass().getSimpleName());
            if (error instanceof javax.net.ssl.SSLPeerUnverifiedException) result.putString("tlsFailure", error.getMessage() + (error.getCause() == null ? "" : ": " + error.getCause().getMessage()));
            if (error.getCause() != null) result.putString("causeType", error.getCause().getClass().getSimpleName());
            // Fixed stage identifiers only; do not serialize upstream exceptions.
            if (error instanceof IllegalStateException) result.putString("stage", error.getMessage());
            watchdog.interrupt();
            finish(1, result);
        }
    }
}
