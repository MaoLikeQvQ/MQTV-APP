import com.fongmi.android.tv.update.ApkDelta;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

public final class ApkDeltaTest {
    public static void main(String[] args) throws Exception {
        File base = new File(args[0]);
        File delta = new File(args[1]);
        File target = new File(args[2]);
        File result = new File(args[3]);
        String hash = args[4];
        ApkDelta.apply(base, delta, hash, delta.length(), result, target.length());
        if (Files.mismatch(result.toPath(), target.toPath()) != -1) throw new AssertionError("APK mismatch");
        reject(target, delta, hash, result, target.length());
        reject(base, delta, "0".repeat(64), result, target.length());
        reject(base, delta, hash, result, target.length() - 1);
        System.out.println(target.getName() + " passed");
    }

    private static void reject(File base, File delta, String hash, File result, long size) throws Exception {
        try { ApkDelta.apply(base, delta, hash, delta.length(), result, size); }
        catch (IOException expected) { return; }
        throw new AssertionError("invalid input accepted");
    }
}
