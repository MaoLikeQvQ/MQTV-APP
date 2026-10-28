import com.fongmi.android.tv.utils.UpdateCache;
import java.nio.file.*;
import java.security.*;
import java.util.HexFormat;
public class UpdateCacheTest {
 public static void main(String[] args) throws Exception {
  Path path=Files.createTempFile("update-cache-", ".apk");
  try {
   byte[] data="complete apk fixture".getBytes();
   Files.write(path,data);
   String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
   if(!UpdateCache.matches(path.toFile(),hash,data.length)) throw new AssertionError("complete");
   if(UpdateCache.matches(path.toFile(),"0".repeat(64),data.length)) throw new AssertionError("wrong hash");
   if(UpdateCache.matches(path.toFile(),hash,data.length+1)) throw new AssertionError("partial");
   if(UpdateCache.matches(path.toFile(),"",data.length)) throw new AssertionError("missing metadata");
   Files.delete(path);
   if(UpdateCache.matches(path.toFile(),hash,data.length)) throw new AssertionError("missing");
   System.out.println("PASS: complete cache, wrong hash, incomplete size, missing metadata/file");
  } finally {Files.deleteIfExists(path);}
 }
}
