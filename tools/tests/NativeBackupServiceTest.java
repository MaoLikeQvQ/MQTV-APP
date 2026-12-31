package com.fongmi.android.tv.webui.service;
import com.fongmi.android.tv.db.BackupManager;
import org.json.JSONObject;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
public final class NativeBackupServiceTest {
 public static void main(String[]args)throws Exception{
  Path file=Files.createTempFile("backup-service-test-",".tv");
  try {
   BackupManager.fixture=file.toFile();NativeBackupService service=new NativeBackupService();
   for(JSONObject params:new JSONObject[]{new JSONObject(),new JSONObject().put("confirmed",false)}) {
    try {service.create(params);throw new AssertionError("unconfirmed backup accepted");}
    catch(IllegalArgumentException expected) {}
   }
   if(BackupManager.requested!=0||BackupManager.writes!=0)throw new AssertionError("unconfirmed access");
   service.create(new JSONObject().put("confirmed",true));
   if(BackupManager.requested!=1||BackupManager.writes!=1)throw new AssertionError("confirmed export missing");
   String id=service.list().getJSONArray("items").getJSONObject(0).getString("id");
   AtomicBoolean restoring=new AtomicBoolean();AtomicInteger reset=new AtomicInteger();
   AtomicReference<Throwable> failure=new AtomicReference<>();CountDownLatch started=new CountDownLatch(1);
   Thread request=new Thread(()->{
    try {service.restore(new JSONObject().put("id",id).put("confirmed",true),()->{restoring.set(true);started.countDown();},restored->{if(restored)reset.incrementAndGet();restoring.set(false);});}
    catch(Throwable error){failure.set(error);}
   });
   request.start();if(!started.await(2,TimeUnit.SECONDS))throw new AssertionError("restore did not start");
   request.interrupt();request.join(2000);
   if(request.isAlive()||!(failure.get() instanceof InterruptedException))throw new AssertionError("interrupted waiter must exit");
   if(!restoring.get()||reset.get()!=0)throw new AssertionError("wait interruption cannot release restore guard");
   long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(2);
   while(BackupManager.pending==null&&System.nanoTime()<until)Thread.yield();
   if(BackupManager.pending==null)throw new AssertionError("missing native restore callback");
   BackupManager.pending.success();
   if(restoring.get()||reset.get()!=1)throw new AssertionError("late native completion must reset runtime and release guard");
   service.close();System.out.println("NativeBackupServiceTest passed: interrupted request preserves guard until native completion; no database opened");
  } finally {Files.deleteIfExists(file);}
 }
}
