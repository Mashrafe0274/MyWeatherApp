package com.mashrafe.myweatherapp;
import android.content.*;
/** Background best effort (inexact alarm + boot): update check and
 *  earthquake alert without opening the app. Android may defer or
 *  restrict this; the in-app checks remain the reliable path. */
public class UpdateReceiver extends BroadcastReceiver{
 public void onReceive(Context c,Intent i){
  final PendingResult pending=goAsync();
  new Thread(()->{try{
   if(Intent.ACTION_BOOT_COMPLETED.equals(i==null?"":i.getAction()))
    UpdateChecker.schedule(c);
   if(c.getSharedPreferences("w",0).getBoolean("autoupd",true)){
    try{String[]r=UpdateChecker.fetchLatest();
     if(UpdateChecker.validVer(r[0])
       &&UpdateChecker.cmp(r[0],UpdateChecker.cur(c))>0){
      String url=UpdateChecker.validUrl(r[2])?r[2]
       :UpdateChecker.fallbackUrl(r[0]);
      c.getSharedPreferences("w",0).edit().putString("upd_ver",r[0])
       .putString("upd_notes",r[1]).putString("upd_url",url)
       .putLong("upd_checked",System.currentTimeMillis()).apply();
      UpdateChecker.notifyOnce(c,r[0]);}
    }catch(Exception ignored){}}
   if(c.getSharedPreferences("w",0).getBoolean("notif",true)
     &&c.getSharedPreferences("w",0).getBoolean("alert_quake",true))
    QuakeAlerts.fetchAndCheck(c);
   WeatherAlerts.fetchAndCheck(c);
  }finally{pending.finish();}}).start();
 }
}
