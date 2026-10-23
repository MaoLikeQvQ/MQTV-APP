package com.fongmi.android.tv.probe;

import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.Environment;
import android.os.SystemClock;
import android.view.View;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import com.fongmi.android.tv.App;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.Updater;
import com.fongmi.android.tv.ui.activity.HomeActivity;
import com.fongmi.android.tv.ui.dialog.UpdateDialog;
import com.fongmi.android.tv.update.UpdatePackageVerifier;
import java.io.File;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.function.BooleanSupplier;

/** Run only on an isolated emulator. Candidate is inert: never accept its installer. */
public class AppUpdateProbe extends Instrumentation {
    private Bundle args;
    private HomeActivity home;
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
    private UpdateDialog downloadDialog() { return (UpdateDialog)((WeakReference<?>)field("dialog")).get(); }
    private AlertDialog readyDialog() { return (AlertDialog)field("installDialog"); }
    private AlertDialog downloadWindow() { return (AlertDialog)downloadDialog().getDialog(); }
    private void checkRing(boolean expected) {
        for(int id : new int[]{R.id.navigation,R.id.navigationRail}) {
            com.google.android.material.navigation.NavigationBarView nav=home.findViewById(id);
            check(nav!=null,"Missing navigation");
            android.graphics.drawable.Drawable icon=nav.getMenu().findItem(R.id.my).getIcon();
            icon=androidx.core.graphics.drawable.DrawableCompat.unwrap(icon);
            boolean ring=icon instanceof com.fongmi.android.tv.ui.custom.UpdateProgressDrawable;
            check(!ring,"Bottom navigation icon must remain unchanged");
        }
    }
    private void screenshot(String name) {
        waitForIdleSync(); SystemClock.sleep(350);
        try {
            File dir=new File(getTargetContext().getExternalFilesDir(null),"update-probe"); dir.mkdirs();
            try(java.io.FileOutputStream out=new java.io.FileOutputStream(new File(dir,name+".png"))) {
                getUiAutomation().takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);
            }
        } catch(Exception error) { throw new IllegalStateException(error); }
    }
    private void checkVersionRing(boolean expected) {
        TextView version=home.findViewById(R.id.version);
        check(version!=null,"Missing version row");
        android.graphics.drawable.Drawable icon=androidx.core.graphics.drawable.DrawableCompat.unwrap(version.getCompoundDrawablesRelative()[0]);
        check(!(icon instanceof com.fongmi.android.tv.ui.custom.UpdateProgressDrawable),"Left version icon must remain unchanged");
        android.widget.ImageView indicator=home.findViewById(R.id.version_indicator);
        check((indicator.getDrawable() instanceof com.fongmi.android.tv.ui.custom.UpdateProgressDrawable)==expected,"Right arrow ring mismatch");
        TextView percent=home.findViewById(R.id.version_percent);
        check((percent.getVisibility()==android.view.View.VISIBLE)==expected,"Percentage visibility mismatch");
        if(expected) check(percent.getText().toString().endsWith("%"),"Missing percentage");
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
            Intent intent=new Intent(getTargetContext(),HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            home=(HomeActivity)startActivitySync(intent);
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
                runOnMainSync(()->Updater.create().force().start(home));
                waitFor("update dialog",()->downloadDialog()!=null && downloadDialog().getDialog()!=null && downloadDialog().getDialog().isShowing());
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
                runOnMainSync(()->checkRing(true));
                runOnMainSync(()->home.change(1));
                waitFor("version row",()->home.findViewById(R.id.version)!=null);
                runOnMainSync(()->checkVersionRing(true));
                screenshot("menu-ring");
                int before=Updater.create().state().getValue().progress();
                waitFor("download advances after dialog close",()->Updater.create().state().getValue().progress()>before);
                runOnMainSync(()->Updater.create().force().start(home));
                waitFor("reopen progress dialog",()->downloadDialog()!=null && downloadDialog().getDialog()!=null && downloadDialog().getDialog().isShowing());
                runOnMainSync(()->downloadDialog().dismiss());
                waitFor("download completion prompt",()->Updater.create().state().getValue().ready() && readyDialog()!=null && readyDialog().isShowing());
                runOnMainSync(()->checkRing(false));
                runOnMainSync(()->checkVersionRing(false));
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
                report.putString("result","PASS: buttons hidden, inline progress, dismiss continues, reopen progress, right arrow ring and percentage restored; left and bottom icons unchanged, ready prompt, defer persisted, APK/hash/size checks, warm return installer and cancellation without loop");
            }
        } catch(Throwable error) { report.putString("result","FAIL"); report.putString("error",android.util.Log.getStackTraceString(error)); }
        finish(0,report);
    }
}
