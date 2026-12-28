package com.fongmi.android.tv.db;
import com.fongmi.android.tv.impl.Callback;
import java.io.File;
import java.util.List;
/** Controllable backup transport; never opens a database. */
public final class BackupManager {
 public static File fixture;
 public static int requested, writes;
 public static void requireStorage(){requested++;}
 public static volatile Callback pending;
 public static List<File> getFiles(){return List.of(fixture);}
 public static void backup(Callback callback){writes++;callback.success();}
 public static void restore(File file,Callback callback){pending=callback;}
}
