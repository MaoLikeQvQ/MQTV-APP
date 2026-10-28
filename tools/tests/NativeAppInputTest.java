import com.fongmi.android.tv.webui.service.NativeAppInput;

public class NativeAppInputTest {
    public static void main(String[] args) {
        if (!NativeAppInput.text("词", "keyword", 128).equals("词")) throw new AssertionError();
        reject(() -> NativeAppInput.text(" ", "keyword", 128));
        reject(() -> NativeAppInput.text(12, "keyword", 128));
        reject(() -> NativeAppInput.text("x".repeat(129), "keyword", 128));
        if (NativeAppInput.integer(2, "page", 1, 10) != 2) throw new AssertionError();
        reject(() -> NativeAppInput.integer(2.1, "page", 1, 10));
        reject(() -> NativeAppInput.integer("2", "page", 1, 10));
        reject(() -> NativeAppInput.integer(0, "page", 1, 10));
        reject(() -> NativeAppInput.number(Double.NaN, "speed", .1, 5));
        reject(() -> NativeAppInput.bool("false", "incognito"));
        if (NativeAppInput.bool(false,"incognito")) throw new AssertionError();
        if(NativeAppInput.currentConfig(7,7)!=7)throw new AssertionError();
        reject(()->NativeAppInput.currentConfig(6,7));
        reject(()->NativeAppInput.currentConfig("7",7));
        if(!NativeAppInput.editableText("", "userAgent", 2048, false).isEmpty())throw new AssertionError();
        if(!NativeAppInput.editableText("scale=1\n# note\tvalue", "content", 16000, true).contains("\n"))throw new AssertionError();
        reject(()->NativeAppInput.editableText("Agent\r\nCookie: injected", "userAgent", 2048, false));
        reject(()->NativeAppInput.editableText("bad\0value", "content", 16000, true));
        reject(()->NativeAppInput.editableText("x".repeat(16001), "content", 16000, true));
        reject(()->NativeAppInput.editableText(false, "content", 16000, true));
        System.out.println("NativeAppInputTest passed");
    }
    private static void reject(Runnable action) {
        try { action.run(); } catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("Invalid input accepted");
    }
}
