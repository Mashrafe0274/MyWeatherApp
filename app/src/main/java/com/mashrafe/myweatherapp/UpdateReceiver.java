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
     if(UpdateChecker.storeLatest(c,r[0],r[1],r[2]))
      UpdateChecker.notifyOnce(c,r[0]);
    }catch(Exception ignored){}} // offline: silent, next alarm retries
   if(c.getSharedPreferences("w",0).getBoolean("notif",true)
     &&c.getSharedPreferences("w",0).getBoolean("alert_quake",true))
    QuakeAlerts.fetchAndCheck(c);
   WeatherAlerts.fetchAndCheck(c);
   BdDisasters.fetchAndCheck(c);
   DisasterService.sync(c); // may be refused from background; app open retries
  }finally{pending.finish();}}).start();
 }
}
