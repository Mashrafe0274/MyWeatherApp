package com.mashrafe.myweatherapp;
import android.content.*;
public class UpdateReceiver extends BroadcastReceiver{
 public void onReceive(Context c,Intent i){
  if(!c.getSharedPreferences("w",0).getBoolean("autoupd",true))return;
  // Background check without UI: reuse notification path via a lightweight thread
  new Thread(()->{try{String[]r=UpdateChecker.fetchLatest();if(UpdateChecker.cmp(r[0],UpdateChecker.cur(c))>0){c.getSharedPreferences("w",0).edit().putString("upd_ver",r[0]).putString("upd_notes",r[1]).putString("upd_url",r[2]).apply();UpdateChecker.notifyOnce(c,r[0]);}}catch(Exception ignored){}}).start();
 }
}
