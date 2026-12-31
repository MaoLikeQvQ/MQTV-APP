package com.fongmi.android.tv.probe;

import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.Environment;
import android.os.SystemClock;
import android.view.View;
import androidx.appcompat.app.AlertDialog;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.Updater;
import com.fongmi.android.tv.webui.NativeAppActivity;
import com.fongmi.android.tv.ui.dialog.UpdateDialog;
import com.fongmi.android.tv.update.UpdatePackageVerifier;
import java.io.File;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.function.BooleanSupplier;

/** Run only on an isolated emulator. Candidate is inert: never accept its installer. */
public class AppUpdateProbe extends Instrumentation {
    private Bundle args;
    private NativeAppActivity home;
    @Override public void onCreate(Bundle args) { super.onCreate(args); this.args=args; start(); }
    private static void check(boolean condition,String why) { if(!condition) throw new AssertionError(why); }
    private void waitFor(String label,BooleanSupplier condition) {
        long end=SystemClock.elapsedRealtime()+90000;
        while(SystemClock.elapsedRealtime()<end) {
            boolean[] ready={false}; runOnMainSync(()->ready[0]=condition.getAsBoolean());
            if(ready[0]) return; SystemClock.sleep(150);
        }
        throw new AssertionError("Timed out: "+label);
    }
    private Object field(String name) {
        try { Field f=Updater.class.getDeclaredField(name); f.setAccessible(true); return f.get(Updater.create()); }
        catch(Exception error) { throw new IllegalStateException(error); }
    }
    private androidx.fragment.app.DialogFragment prompt() {
        return (androidx.fragment.app.DialogFragment)((WeakReference<?>)field("dialog")).get();
    }
    private UpdateDialog downloadDialog() {
        return prompt() instanceof UpdateDialog dialog ? dialog : null;
    }
    private void openNativePrompt() {
        runOnMainSync(()->Updater.create().force().start(home));
        waitFor("update prompt",()->prompt()!=null && prompt().isAdded());
        waitFor("native update dialog",()->downloadDialog()!=null
                && downloadDialog().getDialog()!=null && downloadDialog().getDialog().isShowing());
    }
    private AlertDialog readyDialog() { return (AlertDialog)field("installDialog"); }
    private AlertDialog downloadWindow() { return (AlertDialog)downloadDialog().getDialog(); }
    private void screenshot(String name) {
        waitForIdleSync(); SystemClock.sleep(350);
        try {
            File dir=new File(getTargetContext().getExternalFilesDir(null),"update-probe"); dir.mkdirs();
            try(java.io.FileOutputStream out=new java.io.FileOutputStream(new File(dir,name+".png"))) {
                getUiAutomation().takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);
            }
        } catch(Exception error) { throw new IllegalStateException(error); }
    }
    private String pending() { return getTargetContext().getSharedPreferences("mobile-app-update",0).getString("pending",""); }
    private void verifyRejected(File apk,String hash,long size,String reason) throws Exception {
        try { UpdatePackageVerifier.verify(apk,hash,size,602); throw new AssertionError("Accepted "+reason); }
        catch(AssertionError error) { throw error; }
        catch(Exception expected) { check(expected.getMessage()!=null,"Missing rejection reason"); }
    }
    @Override public void onStart() {
        Bundle report=new Bundle();
        try {
            check(android.os.Build.MODEL.contains("sdk") || android.os.Build.FINGERPRINT.contains("emulator"),"Refusing to test on a physical phone");
            Intent intent=new Intent(getTargetContext(),NativeAppActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            home=(NativeAppActivity)startActivitySync(intent);
            if("restart".equals(args.getString("phase")) || "warm".equals(args.getString("phase"))) {
                if("warm".equals(args.getString("phase"))) {
                    getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);
                    SystemClock.sleep(1200);
                    getTargetContext().startActivity(intent);
                }
                waitFor("installer after cold restart",()-> {
                    android.view.accessibility.AccessibilityNodeInfo root=getUiAutomation().getRootInActiveWindow();
                    return root!=null && root.getPackageName()!=null && root.getPackageName().toString().contains("packageinstaller");
                });
                getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
                SystemClock.sleep(1500);
                android.view.accessibility.AccessibilityNodeInfo root=getUiAutomation().getRootInActiveWindow();
                check(root!=null && !root.getPackageName().toString().contains("packageinstaller"),"Installer repeated immediately after cancellation");
                report.putString("result","PASS: deferred update opens system installer on cold restart; cancelled without replacing app");
            } else {
                openNativePrompt();
                runOnMainSync(()->downloadWindow().getButton(AlertDialog.BUTTON_POSITIVE).performClick());
                waitFor("download progress",()->Updater.create().state().getValue().downloading() && Updater.create().state().getValue().progress()>0);
                screenshot("downloading");
                runOnMainSync(()-> {
                    AlertDialog dialog=downloadWindow();
                    check(dialog.getButton(AlertDialog.BUTTON_POSITIVE).getVisibility()==View.GONE,"Update button remains visible");
                    check(dialog.getButton(AlertDialog.BUTTON_NEGATIVE).getVisibility()==View.GONE,"Cancel button remains visible");
                    View notes=dialog.findViewById(R.id.desc_scroll), progress=dialog.findViewById(R.id.download_progress);
                    check(progress.isShown(),"Inline progress hidden");
                    check(progress.getTop()>=notes.getBottom(),"Progress overlaps notes");
                    downloadDialog().dismiss();
                });
                int before=Updater.create().state().getValue().progress();
                waitFor("download advances after dialog close",()->Updater.create().state().getValue().progress()>before);
                openNativePrompt();
                runOnMainSync(()->downloadDialog().dismiss());
                waitFor("download completion prompt",()->Updater.create().state().getValue().ready() && readyDialog()!=null && readyDialog().isShowing());
                screenshot("download-ready");
                File apk=new File(getTargetContext().getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),"update-602.apk");
                UpdatePackageVerifier.verify(apk,"",apk.length(),602);
                verifyRejected(apk,"0".repeat(64),apk.length(),"wrong hash");
                verifyRejected(apk,"",apk.length()+1,"wrong size");
                runOnMainSync(()->readyDialog().getButton(AlertDialog.BUTTON_NEGATIVE).performClick());
                waitFor("defer persisted",()-> {
                    try { return new org.json.JSONObject(pending()).getBoolean("nextLaunch"); }
                    catch(Exception error) { return false; }
                });
                check(apk.isFile(),"Deferred APK removed");
                getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);
                SystemClock.sleep(1200);
                getTargetContext().startActivity(intent);
                waitFor("installer on warm foreground return",()-> {
                    android.view.accessibility.AccessibilityNodeInfo root=getUiAutomation().getRootInActiveWindow();
                    return root!=null && root.getPackageName()!=null && root.getPackageName().toString().contains("packageinstaller");
                });
                screenshot("installer");
                getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
                SystemClock.sleep(1500);
                android.view.accessibility.AccessibilityNodeInfo root=getUiAutomation().getRootInActiveWindow();
                check(root!=null && !root.getPackageName().toString().contains("packageinstaller"),"Installer repeated after warm cancellation");
                report.putString("result","PASS: native fallback buttons hidden, inline progress, dismiss continues, reopen progress, ready prompt, defer persisted, APK/hash/size checks, warm return installer and cancellation without loop");
            }
        } catch(Throwable error) { report.putString("result","FAIL"); report.putString("error",android.util.Log.getStackTraceString(error)); }
        finish(0,report);
    }
}
