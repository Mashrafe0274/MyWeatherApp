package com.mashrafe.myweatherapp;
import android.content.*;
/** Daily 9:00 pm (Asia/Dhaka) folder backup, plus re-arming after
 *  boot / app update. Runs with the app closed and never posts a
 *  notification; the result is shown in Settings as the last
 *  backup time. */
public class BackupReceiver extends BroadcastReceiver{
 public void onReceive(Context c,Intent i){
  String a=i==null?"":String.valueOf(i.getAction());
  if(Intent.ACTION_BOOT_COMPLETED.equals(a)
    ||Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)){
   BackupManager.schedule(c);
   BackupManager.catchUpIfMissed(c);
   return;}
  final PendingResult pending=goAsync();
  new Thread(()->{try{
   BackupManager.performBackup(c);
  }finally{
   BackupManager.schedule(c); // arm tomorrow 9:00 pm
   pending.finish();}}).start();
 }
}
