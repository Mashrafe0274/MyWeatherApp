package com.mashrafe.myweatherapp;
import android.app.*;import android.content.*;import android.os.*;
import org.json.*;

/** Optional fast-alert foreground service ("দ্রুত Alert", Alert
 *  Settings toggle, on by default at the user's request for the
 *  fastest possible disaster notification).
 *
 *  Honest limits: this only removes OUR polling delay. It cannot
 *  beat the sources — USGS needs minutes to detect/publish a quake,
 *  GDACS publishes cyclone/flood updates on its own cycle, and
 *  Open-Meteo forecasts update roughly hourly. 1-2 seconds from the
 *  event itself is not possible from any of these sources.
 *
 *  Polling while running: USGS hour feed every 60 s (tiny),
 *  GDACS every 5 min (conditional GET, ~no data when unchanged),
 *  Bangladesh weather scan every 30 min, selected-place weather
 *  alert every 15 min. Android REQUIRES a notification for a
 *  foreground service — it cannot be hidden completely — so it
 *  uses the least-visible form allowed: IMPORTANCE_MIN channel
 *  (minimized in the silent section, no status-bar icon, no sound,
 *  no badge, hidden on the lock screen). The work keeps running
 *  exactly as before. Android may still stop
 *  it (force-stop, some battery savers, dataSync time limit); the
 *  15-minute background alarm remains the fallback. */
public class DisasterService extends Service{
 static final String ACTION_STOP="com.mashrafe.myweatherapp.STOP_FAST";
 private volatile boolean running=false;
 private Thread worker;
 public IBinder onBind(Intent i){return null;}
 public int onStartCommand(Intent intent,int flags,int startId){
  if(intent!=null&&ACTION_STOP.equals(intent.getAction())){
   getSharedPreferences("w",0).edit()
    .putBoolean("alert_fast",false).apply();
   stopSelf();return START_NOT_STICKY;}
  startForeground(77,buildNotification());
  if(!running){
   running=true;
   worker=new Thread(this::loop,"fast-disaster-alert");
   worker.setDaemon(true);worker.start();}
  return START_STICKY;}
 private Notification buildNotification(){
  NotificationManager nm=(NotificationManager)
   getSystemService(NOTIFICATION_SERVICE);
  if(Build.VERSION.SDK_INT>=26&&nm!=null){
   // New channel id: an existing channel's importance cannot be
   // lowered by the app, so the old LOW channel is deleted and a
   // MIN (minimized/silent) one replaces it.
   nm.deleteNotificationChannel("fastalert");
   NotificationChannel ch=new NotificationChannel(
    "fastalert_min","দ্রুত দুর্যোগ Alert",
    NotificationManager.IMPORTANCE_MIN);
   ch.setShowBadge(false);ch.setSound(null,null);
   ch.enableVibration(false);ch.enableLights(false);
   ch.setLockscreenVisibility(Notification.VISIBILITY_SECRET);
   nm.createNotificationChannel(ch);}
  Intent open=new Intent(this,MainActivity.class);
  open.putExtra("open_alerts",true);
  open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
  PendingIntent pi=PendingIntent.getActivity(this,77,open,
   PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
  Intent stop=new Intent(this,DisasterService.class).setAction(ACTION_STOP);
  PendingIntent spi=PendingIntent.getService(this,78,stop,
   PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
  return new Notification.Builder(this,"fastalert_min")
   .setSmallIcon(R.mipmap.ic_launcher)
   .setContentTitle("🇧🇩 দ্রুত দুর্যোগ Alert চালু")
   .setContentText("প্রতি ১ মিনিটে ভূমিকম্প, ৫ মিনিটে ঘূর্ণিঝড়/বন্যা যাচাই হচ্ছে")
   .setContentIntent(pi).setOngoing(true)
   .setPriority(Notification.PRIORITY_MIN)
   .setVisibility(Notification.VISIBILITY_SECRET)
   .setShowWhen(false).setOnlyAlertOnce(true)
   .addAction(new Notification.Action.Builder(null,"বন্ধ করুন",spi).build())
   .build();}
 private void loop(){
  int tick=0;
  while(running){
   try{
    SharedPreferences p=getSharedPreferences("w",0);
    if(!p.getBoolean("alert_fast",true)||!p.getBoolean("notif",true)){
     stopSelf();return;}
    // Every 60 s: USGS last-hour feed (small) for fast quake alerts.
    if(p.getBoolean("alert_quake",true)){
     try{
      double la,lo;
      try{la=Double.parseDouble(p.getString("lat","23.8103"));}
      catch(Exception e){la=23.8103;}
      try{lo=Double.parseDouble(p.getString("lon","90.4125"));}
      catch(Exception e){lo=90.4125;}
      JSONObject q=new JSONObject(UpdateChecker.http(
       "https://earthquake.usgs.gov/earthquakes/feed/v1.0/summary/"
       +"2.5_hour.geojson?_="+System.currentTimeMillis(),8000,10000));
      QuakeAlerts.check(this,q,la,lo);
     }catch(Exception ignored){}}
    if(tick%5==0)BdDisasters.fetchGdacs(this);       // every 5 min
    if(tick%15==0)WeatherAlerts.fetchAndCheck(this); // every 15 min
    if(tick%30==0)BdDisasters.scanBdWeather(this);   // every 30 min
   }catch(Exception ignored){}
   tick++;
   try{Thread.sleep(60000);}catch(InterruptedException e){return;}}}
 public void onDestroy(){running=false;
  if(worker!=null)worker.interrupt();super.onDestroy();}
 /** Android 15 dataSync foreground-service time limit callback
  *  (no @Override: compiled against SDK 34). Stop cleanly; the
  *  background alarm keeps checking every ~15 minutes. */
 public void onTimeout(int startId,int fgsType){stopSelf();}
 /** Start if the user wants fast alerts. Background starts can be
  *  refused by Android (12+); that is caught and the alarm path
  *  remains. Opening the app starts it reliably. */
 public static void sync(Context ctx){
  SharedPreferences p=ctx.getSharedPreferences("w",0);
  boolean want=p.getBoolean("alert_fast",true)&&p.getBoolean("notif",true);
  try{
   if(want)ctx.startForegroundService(new Intent(ctx,DisasterService.class));
   else ctx.stopService(new Intent(ctx,DisasterService.class));
  }catch(Exception ignored){}}
}
