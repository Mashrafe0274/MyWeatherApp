package com.mashrafe.myweatherapp;
import android.app.*;import android.content.*;import android.os.Build;
import org.json.*;

/** Fast disaster checks WITHOUT any foreground service, so there is
 *  NO persistent notification at all (the old foreground service's
 *  IMPORTANCE_MIN notification still showed in the notification bar
 *  on ColorOS/OPPO, which the user rejected).
 *
 *  Mechanism: a self-rescheduling one-shot AlarmManager chain.
 *  Each tick reschedules the next tick first (so a crash cannot
 *  break the chain), then runs whichever checks are due by their
 *  stored timestamps: USGS quakes ~every 1 minute, GDACS
 *  cyclone/flood ~every 5 minutes, selected-place weather ~every
 *  15 minutes, Bangladesh weather scan ~every 30 minutes.
 *  Exact alarms are used when the user has allowed them
 *  (SCHEDULE_EXACT_ALARM); otherwise inexact allow-while-idle
 *  alarms. The chain is (re)armed on app open, on toggle change,
 *  on boot and after an app update.
 *
 *  Honest limits: Android does not guarantee a background check
 *  exactly every minute. In Doze / battery-saver the system may
 *  batch or defer alarms (exact allow-while-idle alarms are also
 *  quota-limited in deep Doze), and a force-stopped app gets no
 *  alarms until it is opened again. While the phone is awake the
 *  checks run about every minute; asleep they may arrive in
 *  batches. The 15-minute inexact background alarm remains as a
 *  second fallback. And no check can beat the sources: USGS needs
 *  minutes to publish a quake, GDACS updates on its own cycle. */
public class FastAlerts{
 static final String ACTION="com.mashrafe.myweatherapp.FAST_TICK";
 static PendingIntent pending(Context ctx){
  Intent i=new Intent(ctx,FastAlertReceiver.class).setAction(ACTION);
  return PendingIntent.getBroadcast(ctx,79,i,
   PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
 static boolean wanted(Context ctx){
  SharedPreferences p=ctx.getSharedPreferences("w",0);
  return p.getBoolean("alert_fast",true)&&p.getBoolean("notif",true);}
 static boolean exactAllowed(Context ctx){
  if(Build.VERSION.SDK_INT<31)return true;
  AlarmManager am=(AlarmManager)ctx.getSystemService(Context.ALARM_SERVICE);
  return am!=null&&am.canScheduleExactAlarms();}
 /** Arm the next tick ~60 s from now (or cancel the chain). Also
  *  removes every trace of the old foreground service: its
  *  notification and both of its channels. */
 public static void sync(Context ctx){
  // Old foreground service cleanup (pre-v2.8 installs).
  try{ctx.stopService(new Intent().setClassName(ctx,
   "com.mashrafe.myweatherapp.DisasterService"));}catch(Exception ignored){}
  NotificationManager nm=(NotificationManager)
   ctx.getSystemService(Context.NOTIFICATION_SERVICE);
  if(nm!=null){nm.cancel(77);
   if(Build.VERSION.SDK_INT>=26){
    nm.deleteNotificationChannel("fastalert");
    nm.deleteNotificationChannel("fastalert_min");}}
  AlarmManager am=(AlarmManager)ctx.getSystemService(Context.ALARM_SERVICE);
  if(am==null)return;
  if(!wanted(ctx)){am.cancel(pending(ctx));return;}
  long t=System.currentTimeMillis()+60000;
  try{
   if(exactAllowed(ctx))
    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,t,pending(ctx));
   else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,t,pending(ctx));
  }catch(Exception e){
   try{am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,t,pending(ctx));}
   catch(Exception ignored){}}}
 /** One tick of work. Due checks only, by stored timestamps, so a
  *  deferred/batched tick still does everything that is overdue
  *  exactly once. */
 static void tick(Context ctx){
  SharedPreferences p=ctx.getSharedPreferences("w",0);
  if(!wanted(ctx))return;
  long now=System.currentTimeMillis();
  if(p.getBoolean("alert_quake",true)
    &&now-p.getLong("fast_quake_at",0)>=55000){
   long gap=now-p.getLong("fast_quake_at",0);
   p.edit().putLong("fast_quake_at",now).apply();
   try{
    double la,lo;
    try{la=Double.parseDouble(p.getString("lat","23.8103"));}
    catch(Exception e){la=23.8103;}
    try{lo=Double.parseDouble(p.getString("lon","90.4125"));}
    catch(Exception e){lo=90.4125;}
    // If ticks were deferred for a long while (Doze), the hour
    // feed could miss a quake: use the day feed then.
    String feed=gap>50*60*1000?"2.5_day":"2.5_hour";
    JSONObject q=new JSONObject(UpdateChecker.http(
     "https://earthquake.usgs.gov/earthquakes/feed/v1.0/summary/"
     +feed+".geojson?_="+now,8000,10000));
    QuakeAlerts.check(ctx,q,la,lo);
   }catch(Exception ignored){}}
  if(now-p.getLong("fast_gdacs_at",0)>=5*60*1000){
   p.edit().putLong("fast_gdacs_at",now).apply();
   try{BdDisasters.fetchGdacs(ctx);}catch(Exception ignored){}}
  if(now-p.getLong("fast_weather_at",0)>=15*60*1000){
   p.edit().putLong("fast_weather_at",now).apply();
   try{WeatherAlerts.fetchAndCheck(ctx);}catch(Exception ignored){}}
  if(now-p.getLong("fast_bdscan_at",0)>=30*60*1000){
   p.edit().putLong("fast_bdscan_at",now).apply();
   try{BdDisasters.scanBdWeather(ctx);}catch(Exception ignored){}}}
}

/** Alarm tick receiver: reschedule first, then work. */
class FastAlertReceiver extends BroadcastReceiver{
 public void onReceive(Context c,Intent i){
  FastAlerts.sync(c); // next tick armed before any work
  final PendingResult pending=goAsync();
  new Thread(()->{try{FastAlerts.tick(c);}
   finally{pending.finish();}}).start();
 }
}
