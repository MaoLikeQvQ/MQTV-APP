package com.fongmi.android.tv.api.config;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import android.util.Base64;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.BuildConfig;
import com.github.catvod.net.interceptor.QuarkAuthInterceptor;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.MessageDigest;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** One encrypted session per backend. Called on the plugin's network thread, never on the UI. */
public final class QuarkAuthorization implements QuarkAuthInterceptor.Provider {
    private static QuarkAuthorization instance;
    private final String endpoint;
    private final AtomicFile file;
    private JSONObject state;

    private QuarkAuthorization(String endpoint, String storageEndpoint) throws Exception {
        URI uri = URI.create(endpoint);
        boolean local = BuildConfig.DEBUG && "http".equals(uri.getScheme())
                && ("127.0.0.1".equals(uri.getHost()) || "localhost".equals(uri.getHost()) || "10.0.2.2".equals(uri.getHost()));
        // Permit HTTP only on the resource backend explicitly configured for this build.
        URI feed = URI.create(BuildConfig.RESOURCE_FEED_URL);
        boolean managedHttp = "http".equals(uri.getScheme()) && "http".equals(feed.getScheme())
                && uri.getHost() != null && uri.getHost().equalsIgnoreCase(feed.getHost())
                && uri.getPort() == feed.getPort()
                && "/api/authorizations/quark".equals(uri.getPath());
        if ((!"https".equals(uri.getScheme()) && !local && !managedHttp) || uri.getHost() == null || uri.getUserInfo() != null)
            throw new IOException("夸克授权地址需要 HTTPS；指定后台和本地调试地址可使用 HTTP");
        this.endpoint = endpoint;
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(storageEndpoint.getBytes(StandardCharsets.UTF_8));
        String name = Base64.encodeToString(digest, Base64.NO_WRAP | Base64.URL_SAFE);
        file = new AtomicFile(new File(App.get().getNoBackupFilesDir(), "quark-" + name + ".enc"));
    }

    public static void install() {
        if (!"mobile".equals(BuildConfig.FLAVOR)) return;
        try {
            String endpoint = BuildConfig.QUARK_AUTH_URL;
            if (endpoint.isEmpty()) {
                URI feed = URI.create(BuildConfig.RESOURCE_FEED_URL);
                endpoint = new URI(feed.getScheme(), null, feed.getHost(), feed.getPort(), "/api/authorizations/quark", null, null).toString();
            }
            // Keep existing local QR credentials readable when enabling the default backend.
            instance = new QuarkAuthorization(endpoint, BuildConfig.QUARK_AUTH_URL.isEmpty()
                    ? "https://pan.quark.cn/local-authorization" : endpoint);
            QuarkAuthInterceptor.setProvider(instance);
        } catch (Exception e) {
            // Surface configuration failure when used, without logging an endpoint or credentials.
            QuarkAuthInterceptor.setProvider(new QuarkAuthInterceptor.Provider() {
                public String cookie() throws IOException { throw new IOException("夸克授权地址配置无效"); }
                public void invalid(String ignored) { }
            });
        }
    }

    public static QuarkAuthorization get() throws IOException {
        if (instance == null) throw new IOException("授权配置不可用");
        return instance;
    }

    /** 原生网盘操作固定账号，防止目录解析与转存之间切换账号。 */
    public record Session(String accountId, String cookie) { }

    public synchronized Session session() throws IOException {
        String cookie = cookie();
        return new Session(state.optString("accountId"), cookie);
    }

    /** 只合并仍属于同一会话的响应 Cookie，不覆盖用户刚更新的授权。 */
    public synchronized void updateCookie(Session expected, String cookie) throws IOException {
        try {
            load();
            if (expected.accountId().equals(state.optString("accountId")) && expected.cookie().equals(state.optString("cookie"))) {
                JSONObject next = new JSONObject(state.toString());
                next.put("cookie", cookie);
                save(next);
            }
        } catch (Exception e) { throw new IOException("无法更新夸克会话"); }
    }

    public synchronized String savedFile(String account, String key) throws IOException {
        try {
            load();
            if (!account.equals(state.optString("accountId"))) throw new IOException("夸克账号已变化，请重新打开详情");
            JSONObject saved = state.optJSONObject("savedFiles");
            return saved == null ? "" : saved.optString(key);
        } catch (IOException e) { throw e; }
        catch (Exception e) { throw new IOException("无法读取夸克转存记录"); }
    }

    public synchronized void saveFile(String account, String key, String fid) throws IOException {
        try {
            load();
            if (!account.equals(state.optString("accountId"))) throw new IOException("夸克账号已变化，请重新打开详情");
            JSONObject saved = state.optJSONObject("savedFiles");
            if (saved == null) saved = new JSONObject();
            else saved = new JSONObject(saved.toString());
            if (saved.length() >= 2000 && !saved.has(key)) saved.remove(saved.keys().next());
            saved.put(key, fid);
            JSONObject next = new JSONObject(state.toString()).put("savedFiles", saved);
            save(next);
        } catch (IOException e) { throw e; }
        catch (Exception e) { throw new IOException("无法保存夸克转存记录"); }
    }

    public synchronized boolean authorized() {
        try { load(); return !state.optString("cookie").isEmpty(); } catch (Exception e) { return false; }
    }

    /** 目录元信息独立加密保存，不保存分享令牌或临时播放地址。 */
    public synchronized JSONObject playbackCache() throws IOException {
        AtomicFile target = new AtomicFile(new File(file.getBaseFile().getParentFile(), file.getBaseFile().getName() + ".playback"));
        if (!target.getBaseFile().exists()) return new JSONObject();
        try {
            JSONObject envelope = new JSONObject(new String(target.readFully(), StandardCharsets.UTF_8));
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.decode(envelope.getString("iv"), Base64.NO_WRAP)));
            if (!playbackCacheRevision().equals(envelope.optString("revision"))) return new JSONObject();
            return new JSONObject(new String(cipher.doFinal(Base64.decode(envelope.getString("data"), Base64.NO_WRAP)), StandardCharsets.UTF_8));
        } catch (Exception e) { throw new IOException("无法读取夸克选集缓存"); }
    }

    /** 拒绝构造快照后已刷新授权的缓存写入，防止旧快照被标记为新会话有效。 */
    public synchronized void playbackCache(JSONObject value, String expectedRevision) throws IOException {
        if (!playbackCacheRevision().equals(expectedRevision)) throw new IOException("夸克授权已更新，请重新打开详情");
        playbackCache(value);
    }

    public synchronized void playbackCache(JSONObject value) throws IOException {
        AtomicFile target = new AtomicFile(new File(file.getBaseFile().getParentFile(), file.getBaseFile().getName() + ".playback"));
        FileOutputStream stream = null;
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key());
            JSONObject envelope = new JSONObject().put("revision", playbackCacheRevision()).put("iv", Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP))
                    .put("data", Base64.encodeToString(cipher.doFinal(value.toString().getBytes(StandardCharsets.UTF_8)), Base64.NO_WRAP));
            stream = target.startWrite();
            stream.write(envelope.toString().getBytes(StandardCharsets.UTF_8));
            target.finishWrite(stream);
        } catch (Exception e) {
            if (stream != null) target.failWrite(stream);
            throw new IOException("无法保存夸克选集缓存");
        }
    }

    public synchronized JSONObject metadata() throws IOException {
        try {
            load();
            return new JSONObject().put("cached", !state.optString("cookie").isEmpty())
                    .put("local", "personal".equals(state.optString("source")))
                    .put("name", state.optString("name"));
        } catch (Exception e) { throw new IOException("无法读取夸克授权状态"); }
    }

    public synchronized void personal(String cookie) throws IOException {
        personal(cookie, "personal-" + java.util.UUID.randomUUID(), "");
    }

    public synchronized void personal(String cookie, String account, String name) throws IOException {
        try { save(new JSONObject().put("cookie", cookie).put("accountId", account).put("name", name).put("source", "personal")); }
        catch (Exception e) { throw new IOException("无法保存夸克授权"); }
    }

    public synchronized void redeem(String code) throws IOException {
        code = code.trim();
        if (code.isEmpty() || code.length() > 128) throw new IOException("请输入有效的内测授权码");
        claim(code, true);
    }

    /** 仅供原生授权类互取已保存的内测码，绝不经由网页元信息返回。 */
    synchronized String savedAuthorizationCode() throws IOException {
        try { load(); return state.optString("authorizationCode"); }
        catch (Exception e) { throw new IOException("无法读取夸克内测授权码"); }
    }

    static String availableAuthorizationCode() throws IOException {
        QuarkAuthorization current = instance;
        return current == null ? "" : current.savedAuthorizationCode();
    }

    /** 主动向后台重新领取当前网盘授权；个人扫码账号保持原样，领取失败不改旧状态。 */
    public JSONObject refresh() throws IOException {
        String code;
        synchronized (this) {
            if (metadata().optBoolean("local")) return metadata();
            code = savedAuthorizationCode();
        }
        // 不同时持有两个提供商的锁，避免夸克和UC并发刷新时互相等待。
        if (code.isEmpty()) code = UcAuthorization.availableAuthorizationCode();
        synchronized (this) {
            if (metadata().optBoolean("local")) return metadata();
            String latest = savedAuthorizationCode();
            if (!latest.isEmpty()) code = latest;
            if (code.isEmpty()) throw new IOException("请先验证内测授权码，再刷新夸克后台授权");
            claim(code, true);
            return metadata();
        }
    }

    /** 成功换号或重新领取后使本提供商的持久选集缓存和内存快照失效。 */
    public synchronized String playbackCacheRevision() throws IOException {
        try { load(); return state.optString("playbackRevision"); }
        catch (Exception e) { throw new IOException("无法读取夸克选集缓存版本"); }
    }

    private SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        String alias = "quark-authorization";
        if (store.containsAlias(alias)) return (SecretKey) store.getKey(alias, null);
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return generator.generateKey();
    }

    private void load() throws Exception {
        if (state != null) return;
        if (!file.getBaseFile().exists()) { state = new JSONObject(); return; }
        JSONObject envelope = new JSONObject(new String(file.readFully(), StandardCharsets.UTF_8));
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.decode(envelope.getString("iv"), Base64.NO_WRAP)));
        state = new JSONObject(new String(cipher.doFinal(Base64.decode(envelope.getString("data"), Base64.NO_WRAP)), StandardCharsets.UTF_8));
        // Earlier anonymous claims do not establish the newly required beta verification.
        if (!"personal".equals(state.optString("source")) && state.optString("authorizationCode").isEmpty()) state = new JSONObject();
        // Exclusions belong to this process's attempt round; a new launch can use reauthorized accounts.
        state.remove("excluded");
    }

    private void save(JSONObject value) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key());
        JSONObject envelope = new JSONObject().put("iv", Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP))
                .put("data", Base64.encodeToString(cipher.doFinal(value.toString().getBytes(StandardCharsets.UTF_8)), Base64.NO_WRAP));
        FileOutputStream stream = file.startWrite();
        try {
            stream.write(envelope.toString().getBytes(StandardCharsets.UTF_8));
            file.finishWrite(stream);
            state = value;
        } catch (Exception e) { file.failWrite(stream); throw e; }
    }

    @Override public synchronized String cookie() throws IOException {
        try {
            load();
            if (!state.optString("cookie").isEmpty()) return state.getString("cookie");
            String code = state.optString("authorizationCode");
            if (code.isEmpty()) throw new IOException("请在设置的授权管理中验证内测码或授权夸克网盘");
            return claim(code, false);
        } catch (IOException e) { throw e; }
        catch (Exception e) { throw new IOException("无法读取夸克授权"); }
    }

    private String claim(String code, boolean newRound) throws IOException {
        try {
            load();
            JSONArray excluded = newRound ? new JSONArray() : state.optJSONArray("excluded");
            if (excluded == null) excluded = new JSONArray();
            if (excluded.length() >= 20) throw new IOException("本轮夸克授权已全部失效，请重新授权");
            HttpURLConnection connection = (HttpURLConnection) URI.create(endpoint).toURL().openConnection();
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(15000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setDoOutput(true);
            try {
                byte[] body = new JSONObject().put("authorizationCode", code).put("excludeAccountIds", excluded).toString().getBytes(StandardCharsets.UTF_8);
                try (var output = connection.getOutputStream()) { output.write(body); }
                int status = connection.getResponseCode();
                if (status != 200) throw new IOException(status == 401 ? "内测授权码无效" : status == 503 ? "后台没有可分配的夸克授权或授权服务未配置" : "夸克授权领取失败（HTTP " + status + "）");
                JSONObject result;
                try (var input = connection.getInputStream()) {
                    java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
                    byte[] chunk = new byte[4096];
                    int count;
                    while ((count = input.read(chunk)) != -1) {
                        if (buffer.size() + count > 65536) throw new IOException("夸克授权响应过大");
                        buffer.write(chunk, 0, count);
                    }
                    result = new JSONObject(new String(buffer.toByteArray(), StandardCharsets.UTF_8));
                }
                String cookie = result.getJSONObject("credential").getString("cookie");
                String account = result.getString("accountId");
                if (!"quark".equals(result.getString("provider")) || cookie.isEmpty() || cookie.contains("\r") || cookie.contains("\n") || account.isEmpty())
                    throw new IOException("夸克授权响应无效");
                if (Thread.currentThread().isInterrupted()) throw new IOException("授权已取消");
                save(new JSONObject().put("cookie", cookie).put("accountId", account).put("name", result.optString("name"))
                        .put("excluded", excluded).put("authorizationCode", code).put("source", "managed")
                        .put("playbackRevision", java.util.UUID.randomUUID().toString()));
                return cookie;
            } finally { connection.disconnect(); }
        } catch (javax.net.ssl.SSLException e) { throw new IOException("授权服务 HTTPS 证书校验失败，请检查后台域名证书；当前授权保留"); }
        catch (IOException e) { throw e; }
        catch (Exception e) { throw new IOException("无法读取或保存夸克授权，请检查授权配置", null); }
    }

    @Override public synchronized void invalid(String cookie) throws IOException {
        try {
            load();
            // A late failure from an older request must not remove a newer session.
            if (!cookie.equals(state.optString("cookie"))) return;
            if ("personal".equals(state.optString("source"))) {
                save(new JSONObject().put("source", "personal"));
                return;
            }
            JSONArray excluded = state.optJSONArray("excluded");
            if (excluded == null) excluded = new JSONArray();
            excluded.put(state.getString("accountId"));
            save(new JSONObject().put("excluded", excluded).put("authorizationCode", state.optString("authorizationCode")));
        } catch (Exception e) { throw new IOException("无法更新失效的夸克授权", null); }
    }
}
