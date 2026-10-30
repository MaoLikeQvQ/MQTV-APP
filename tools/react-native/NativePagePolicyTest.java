import com.fongmi.android.tv.webui.NativePagePolicy;
public class NativePagePolicyTest {
  public static void main(String[] args) {
    check(NativePagePolicy.isLocal("https://appassets.androidplatform.net/webui/index.html?nativeApp=1"));
    check(!NativePagePolicy.isLocal("http://appassets.androidplatform.net/webui/index.html"));
    check(!NativePagePolicy.isLocal("https://appassets.androidplatform.net.evil/webui/index.html"));
    check(!NativePagePolicy.isLocal("https://appassets.androidplatform.net:443/webui/index.html"));
    check(!NativePagePolicy.isLocal("https://user@appassets.androidplatform.net/webui/index.html"));
    check(!NativePagePolicy.isLocal("https://appassets.androidplatform.net/webui/%2e%2e/private"));
    check(!NativePagePolicy.isLocal("https://appassets.androidplatform.net/webui/../private"));
    check(!NativePagePolicy.isLocal("https://appassets.androidplatform.net/webui/a\\b"));
    check(NativePagePolicy.validRequest("request-1", "home.load", 1));
    check(NativePagePolicy.validRequest("terms-1", "search.terms", 1));
    check(!NativePagePolicy.validRequest("terms-1", "search.terms", 2));
    check(!NativePagePolicy.validRequest("", "home.load", 1));
    check(!NativePagePolicy.validRequest("r", "java.exec", 1));
    check(!NativePagePolicy.validRequest("r", "bootstrap", 2));
    System.out.println("NativePagePolicyTest passed (14 checks)");
  }
  static void check(boolean value) { if (!value) throw new AssertionError(); }
}
