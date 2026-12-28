package com.fongmi.android.tv.webui.service;

import com.fongmi.android.tv.db.BackupManager;
import com.fongmi.android.tv.impl.Callback;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Only backups enumerated by BackupManager are addressable; JS never supplies file paths. */
final class NativeBackupService {
    private final Map<String,File> files=new HashMap<>();
    JSONObject list() throws Exception {
        BackupManager.requireStorage();
        return enumerate();
    }
    private synchronized JSONObject enumerate() throws Exception {
        JSONArray items=new JSONArray();files.clear();
        for(File file:BackupManager.getFiles()) {
            String token=UUID.randomUUID().toString();files.put(token,file);
            items.put(new JSONObject().put("id",token).put("name",file.getName()).put("size",file.length()).put("modifiedAt",file.lastModified()));
        }
        return new JSONObject().put("items",items);
    }
    JSONObject create(JSONObject params) throws Exception {
        if (!NativeAppInput.bool(params.opt("confirmed"), "confirmed")) throw new IllegalArgumentException("导出备份前必须确认");
        BackupManager.requireStorage();
        CountDownLatch done=new CountDownLatch(1);AtomicBoolean success=new AtomicBoolean();
        BackupManager.backup(callback(done,success));await(done,success,"备份失败，请检查存储权限与配置");
        return enumerate();
    }
    JSONObject restore(JSONObject params,Runnable started,java.util.function.Consumer<Boolean> completed) throws Exception {
        if(!NativeAppInput.bool(params.opt("confirmed"),"confirmed"))throw new IllegalArgumentException("恢复前必须确认");
        String id=NativeAppInput.text(params.opt("id"),"id",128);
        File file;
        synchronized(this){file=files.get(id);}
        if(file==null||!file.isFile())throw new IllegalArgumentException("备份列表已变化，请刷新后重新选择");
        CountDownLatch done=new CountDownLatch(1);AtomicBoolean success=new AtomicBoolean();
        started.run();
        try {
            BackupManager.restore(file,new Callback(){
                @Override public void success(){finish(true);}
                @Override public void error(){finish(false);}
                private void finish(boolean restored) {
                    try {completed.accept(restored);success.set(restored);}
                    catch(RuntimeException error){android.util.Log.w("NativeBackup","Cannot reset restored runtime",error);}
                    finally {done.countDown();}
                }
            });
        } catch(RuntimeException error) {completed.accept(false);throw error;}
        await(done,success,"备份恢复失败");
        return new JSONObject().put("restored",true);
    }
    private static Callback callback(CountDownLatch done,AtomicBoolean success) {
        return new Callback(){@Override public void success(){success.set(true);done.countDown();}@Override public void error(){done.countDown();}};
    }
    private static void await(CountDownLatch done,AtomicBoolean success,String error) throws Exception {
        if(!done.await(45,TimeUnit.SECONDS))throw new java.io.IOException("备份操作仍在后台执行，请稍后刷新列表");
        if(!success.get())throw new java.io.IOException(error);
    }
    synchronized void close(){files.clear();}
}
