package com.mashrafe.myweatherapp;
import android.content.*;
public class UpdateReceiver extends BroadcastReceiver{
 public void onReceive(Context c,Intent i){
  if(!c.getSharedPreferences("w",0).getBoolean("autoupd",true))return;
  // Background check without UI: reuse notification path via a lightweight thread
  new Thread(()->{try{org.json.JSONObject o=new org.json.JSONObject(UpdateChecker.http("https://api.github.com/repos/"+UpdateChecker.REPO+"/releases/latest"));
   String tag=o.optString("tag_name");
   if(UpdateChecker.cmp(tag,UpdateChecker.cur(c))>0){
    String url="";org.json.JSONArray a=o.optJSONArray("assets");
    if(a!=null)for(int k=0;k<a.length();k++){org.json.JSONObject s=a.getJSONObject(k);if(s.optString("name").endsWith(".apk"))url=s.optString("browser_download_url");}
    c.getSharedPreferences("w",0).edit().putString("upd_ver",tag).putString("upd_notes",UpdateChecker.decode(o.optString("body"))).putString("upd_url",url).apply();
    UpdateChecker.notifyOnce(c,tag);
   }}catch(Exception ignored){}}).start();
 }
}
