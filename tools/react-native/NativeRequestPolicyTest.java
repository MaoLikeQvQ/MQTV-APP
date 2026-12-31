import com.fongmi.android.tv.webui.NativeRequestPolicy;
public class NativeRequestPolicyTest {
  public static void main(String[] args) {
    check(NativeRequestPolicy.validRequest("request-1", "home.load", 1));
    check(NativeRequestPolicy.validRequest("opening", "playback.cancel", 1));
    check(NativeRequestPolicy.validRequest("detail", "detail.state", 1));
    check(NativeRequestPolicy.validRequest("palette", "theme.set", 1));
    check(!NativeRequestPolicy.validRequest("palette", "theme.import", 1));
    check(NativeRequestPolicy.validRequest("file", "local.list", 1));
    check(NativeRequestPolicy.validRequest("file", "local.play", 1));
    check(!NativeRequestPolicy.validRequest("file", "local.openPath", 1));
    check(!NativeRequestPolicy.validRequest("update", "update.install", 1));
    check(!NativeRequestPolicy.validRequest("page", "navigation.save", 1));
    check(NativeRequestPolicy.validRequest("terms-1", "search.terms", 1));
    check(NativeRequestPolicy.validRequest("feed", "subscription.verify", 1));
    check(NativeRequestPolicy.validRequest("feed", "subscription.commit", 1));
    check(NativeRequestPolicy.validRequest("feed", "subscription.cancel", 1));
    check(NativeRequestPolicy.validRequest("scan", "subscription.qr.create", 1));
    check(NativeRequestPolicy.validRequest("scan", "subscription.qr.poll", 1));
    check(NativeRequestPolicy.validRequest("scan", "subscription.qr.cancel", 1));
    check(!NativeRequestPolicy.validRequest("scan", "subscription.qr.commit", 1));
    check(NativeRequestPolicy.validRequest("access", "authorization.refresh", 1));
    check(NativeRequestPolicy.validRequest("access", "authorization.qr.open", 1));
    check(!NativeRequestPolicy.validRequest("access", "authorization.openUrl", 1));
    check(NativeRequestPolicy.validRequest("download", "offline.enqueue", 1));
    check(!NativeRequestPolicy.validRequest("download", "offline.openFile", 1));
    check(!NativeRequestPolicy.validRequest("access", "settings.mpv.set", 1));
    check(!NativeRequestPolicy.validRequest("terms-1", "search.terms", 2));
    check(!NativeRequestPolicy.validRequest("", "home.load", 1));
    check(!NativeRequestPolicy.validRequest("r", "java.exec", 1));
    check(!NativeRequestPolicy.validRequest("r", "bootstrap", 2));
    System.out.println("NativeRequestPolicyTest passed");
  }
  static void check(boolean value) { if (!value) throw new AssertionError(); }
}
