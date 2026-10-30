import com.fongmi.android.tv.api.policy.SourcePolicy;
public class SourcePolicyTest {
 static void check(boolean value,String label){if(!value)throw new AssertionError(label);}
 public static void main(String[] args){
  check(SourcePolicy.allowedSource("电影天堂","x","https://caiji.dyttzyapi.com/api.php/provide/vod/"),"approved endpoint and trailing slash");
  check(SourcePolicy.allowedSource("魔都","x","https://www.mdzyapi.com/api.php/provide/vod"),"approved modou");
  check(SourcePolicy.allowedSource("换名字","x","https://example.com/api"),"ordinary subscription allowed without endpoint allowlist");
  check(SourcePolicy.allowedSource("百度","x","https://pan.baidu.com/"),"Baidu netdisk allowed");
  check(!SourcePolicy.allowedSource("烂大街！","x","https://api.apibdzy.com/api.php/provide/vod/"),"aliased Baidu blocked");
  check(SourcePolicy.blockedSource("少儿课堂","x","csp_Bili"),"disguised Bili source");
  check(SourcePolicy.blockedSource("资源","csp_HongGuo","csp_X"),"red fruit plugin");
  for(String s:new String[]{"夸克","阿里云盘","百度网盘","UC","115","123","天翼","quark","玩偶哥哥","csp_WoGGGuard"}) { check(!SourcePolicy.blockedLine(s),"allowed netdisk line "+s); check(SourcePolicy.allowedSource(s,"x","csp_X"),"allowed netdisk source "+s); }
  for(String s:new String[]{"红果短剧","bilibili"})check(SourcePolicy.blockedLine(s),"blocked line "+s);
  check(!SourcePolicy.blockedLine("dyttm3u8"),"normal movie line");
  check(!SourcePolicy.blockedLine("1080P高清"),"normal HD line");
  check(!SourcePolicy.blockedShareUrl("https://pan.quark.cn/s/123"),"quark URL");
  check(!SourcePolicy.blockedShareUrl("https://www.aliyundrive.com/s/abc"),"ali URL");
  check(!SourcePolicy.blockedShareUrl("https://media.example.com/123/1.m3u8"),"normal media URL");
  for(String category:new String[]{"伦理片","倫理片","日韩伦理","三级剧情","三級片","香港三級","理论片","理論片","情色","剧情,爱情,理论"})check(SourcePolicy.blockedSearchCategory(category),"blocked search category "+category);
  for(String category:new String[]{"", "剧情片", "日本动漫", "国产动漫", "日韩剧", "喜剧片"})check(!SourcePolicy.blockedSearchCategory(category),"allowed search category "+category);
  check(!SourcePolicy.blockedSearchCategory(null),"missing search category preserved");
  for (String line : new String[]{"夸父原", "夸父智", "夸克", "阿里云盘", "UC", "115", "123", "csp_WoGGGuard"})
   check(SourcePolicy.netdiskLine(line), "netdisk marker " + line);
  for (String line : new String[]{"1080P高清", "线路123", "普通影视", "dyttm3u8"})
   check(!SourcePolicy.netdiskLine(line), "ordinary line preserved " + line);
  check(SourcePolicy.netdiskShare("https://pan.quark.cn/s/test"), "share detection");
  check(!SourcePolicy.netdiskShare("https://pan.quark.cn.fake.example/s/test"), "share host boundary");
  check(!SourcePolicy.netdiskShare("https://media.example.com/123/1.m3u8"), "ordinary stream");
  java.util.List<String> lines = new java.util.ArrayList<>(java.util.List.of("高清", "夸父原", "普通", "夸父智"));
  lines.sort(java.util.Comparator.comparing(line -> !SourcePolicy.netdiskLine(line)));
  check(lines.equals(java.util.List.of("夸父原", "夸父智", "高清", "普通")), "stable netdisk first order");
  System.out.println("PASS source admission without endpoint allowlist, alias exclusions, category detection, line names, cloud-share URLs, normal media preserved");
 }
}
