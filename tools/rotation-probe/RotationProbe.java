package com.fongmi.android.tv.probe;
import android.app.*;
import android.content.*;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.os.*;
import android.view.*;
import android.graphics.Bitmap;
import androidx.recyclerview.widget.*;
import androidx.fragment.app.Fragment;
import com.fongmi.android.tv.App;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.ui.activity.*;
import com.google.android.material.navigation.NavigationBarView;
import java.lang.reflect.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.io.*;

public class RotationProbe extends Instrumentation {
 <T>T main(Callable<T> c)throws Exception {AtomicReference<T> r=new AtomicReference<>();AtomicReference<Throwable> e=new AtomicReference<>();runOnMainSync(()->{try{r.set(c.call());}catch(Throwable x){e.set(x);}});if(e.get()!=null)throw new RuntimeException(e.get());return r.get();}
 Object field(Object o,String n)throws Exception{Field f=o.getClass().getDeclaredField(n);f.setAccessible(true);return f.get(o);}
 void call(Object o,String n)throws Exception{Method m=o.getClass().getDeclaredMethod(n);m.setAccessible(true);m.invoke(o);}
 void check(boolean b,String s){if(!b)throw new AssertionError(s);}
 void rotate(Activity a,int direction)throws Exception{
  main(()->{a.setRequestedOrientation(direction);return null;});long until=SystemClock.elapsedRealtime()+10000;
  int expected=direction==ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE?Configuration.ORIENTATION_LANDSCAPE:Configuration.ORIENTATION_PORTRAIT;
  while(SystemClock.elapsedRealtime()<until){if(main(()->a.getResources().getConfiguration().orientation==expected)){SystemClock.sleep(1200);return;}SystemClock.sleep(100);}throw new AssertionError("rotation timeout");
 }
 void shot(String name)throws Exception{Bitmap b=getUiAutomation().takeScreenshot();try(FileOutputStream f=new FileOutputStream(new File(getTargetContext().getExternalFilesDir(null),name+".png"))){b.compress(Bitmap.CompressFormat.PNG,100,f);}b.recycle();}
 @Override public void onCreate(Bundle args){super.onCreate(args);start();}
 @Override public void onStart(){Bundle result=new Bundle();HomeActivity home=null;SearchActivity search=null;VideoActivity video=null;try{
  home=(HomeActivity)startActivitySync(new Intent(getTargetContext(),HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));HomeActivity h=home;
  rotate(h,ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
  main(()->{h.change(7);return null;});SystemClock.sleep(400);
  Object fragment=main(()->h.getSupportFragmentManager().getPrimaryNavigationFragment());
  rotate(h,ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
  check(main(()->h.findViewById(R.id.navigationRail).getVisibility()==View.VISIBLE),"rail visible");
  check(main(()->((NavigationBarView)h.findViewById(R.id.navigationRail)).getSelectedItemId()==R.id.recent),"rail recent selection");
  check(main(()->h.getSupportFragmentManager().getPrimaryNavigationFragment()==fragment),"home fragment retained");shot("rotation-home-land");
  rotate(h,ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
  check(main(()->((NavigationBarView)h.findViewById(R.id.navigation)).getSelectedItemId()==R.id.recent),"bottom recent selection");
  check(main(()->h.getSupportFragmentManager().getPrimaryNavigationFragment()==fragment),"home fragment retained back");
  result.putString("home","PASS: same fragment and selected tab, rail/bottom switching");
  search=(SearchActivity)startActivitySync(new Intent(getTargetContext(),SearchActivity.class).putExtra("keyword","龙餐馆").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));SearchActivity s=search;
  Fragment collect=null;long until=SystemClock.elapsedRealtime()+15000;
  while(collect==null&&SystemClock.elapsedRealtime()<until){collect=main(()->s.getSupportFragmentManager().findFragmentByTag("CollectFragment"));SystemClock.sleep(100);}
  check(collect!=null,"collect fragment");Fragment c=collect;Object session=main(()->field(c,"mSearch"));
  main(()->{s.findViewById(R.id.anime).performClick();return null;});Object buckets=main(()->field(c,"mBuckets"));
  rotate(s,ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
  check(main(()->((GridLayoutManager)((RecyclerView)s.findViewById(R.id.recycler)).getLayoutManager()).getSpanCount()==(s.getResources().getConfiguration().screenWidthDp>=1000?3:2)),"land grid");
  check(main(()->field(c,"mSearch")==session&&field(c,"mBuckets")==buckets&&(int)field(c,"mCategory")==1),"search state retained");shot("rotation-search-land");
  rotate(s,ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
  check(main(()->((GridLayoutManager)((RecyclerView)s.findViewById(R.id.recycler)).getLayoutManager()).getSpanCount()==3),"portrait grid");
  check(main(()->field(c,"mSearch")==session),"same search back");
  result.putString("search","PASS: same session, buckets and category, portrait/landscape columns");
  video=(VideoActivity)startActivitySync(new Intent(getTargetContext(),VideoActivity.class).putExtra("key",com.fongmi.android.tv.api.config.VodConfig.get().getHome().getKey()).putExtra("id","rotation-probe").putExtra("name","横屏布局测试").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
  check(video!=null,"video opened");VideoActivity v=video;Object controller=main(()->field(v,"mVod"));View player=main(()->v.findViewById(R.id.player));
  rotate(v,ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
  check(main(()->v.findViewById(R.id.swipeLayout).getLeft()>=v.findViewById(R.id.video).getRight()),"video/sidebar don't overlap");shot("rotation-video-land");
  main(()->{call(v,"enterFullscreen");return null;});SystemClock.sleep(500);
  main(()->{call(v,"exitFullscreen");return null;});SystemClock.sleep(500);
  rotate(v,ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
  check(main(()->field(v,"mVod")==controller&&v.findViewById(R.id.player)==player),"player/controller retained");
  result.putString("video","PASS: landscape split, fullscreen round trip, same player/controller");result.putString("result","PASS");
 }catch(Throwable e){result.putString("result","FAIL");result.putString("error",e.toString());try{shot("rotation-failure");}catch(Exception ignored){}}
 finally{try{if(video!=null){VideoActivity v=video;main(()->{v.setRequestedOrientation(-1);v.finish();return null;});}if(search!=null){SearchActivity s=search;main(()->{s.setRequestedOrientation(-1);s.finish();return null;});}if(home!=null){HomeActivity h=home;main(()->{h.setRequestedOrientation(-1);h.change(0);return null;});}}catch(Exception ignored){}finish(0,result);}
 }
}
