import com.fongmi.android.tv.webui.ReactVideoViewport;
public class ReactVideoViewportTest {
    public static void main(String[] args) {
        var box = ReactVideoViewport.resolve(10, 48, 320, 180, 360, 800, 720, 1600);
        if (box.x() != 20 || box.y() != 96 || box.width() != 640 || box.height() != 360) throw new AssertionError("CSS/native scale");
        var clipped = ReactVideoViewport.resolve(-10, -20, 320, 180, 360, 800, 720, 1600);
        if (clipped.clipLeft() != 20 || clipped.clipTop() != 40 || !clipped.visible()) throw new AssertionError("scrolled clipping");
        if (ReactVideoViewport.resolve(0, 900, 320, 180, 360, 800, 720, 1600).visible()) throw new AssertionError("offscreen video hidden");
        try { ReactVideoViewport.resolve(Double.NaN, 0, 1, 1, 360, 800, 720, 1600); throw new AssertionError("NaN accepted"); } catch (IllegalArgumentException expected) {}
        try { ReactVideoViewport.resolve(0, 0, 1, 1, 0, 800, 720, 1600); throw new AssertionError("zero viewport accepted"); } catch (IllegalArgumentException expected) {}
        System.out.println("ReactVideoViewport: 5 checks passed");
    }
}
