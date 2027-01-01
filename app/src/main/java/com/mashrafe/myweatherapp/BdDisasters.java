package com.mashrafe.myweatherapp;
import android.Manifest;import android.app.*;import android.content.*;
import android.content.pm.PackageManager;import android.os.Build;
import org.json.*;import java.io.*;import java.net.*;import java.util.*;

/** Bangladesh disaster detection + alerts, shared by the UI, the
 *  background alarm receiver and the fast-alert foreground service.
 *
 *  Real sources only, no invented data:
 *  - GDACS live RSS (cyclone/flood/drought/wildfire/volcano) with the
 *    gdacs:country field + coordinates deciding Bangladesh / near
 *    Bangladesh. Conditional GET (ETag/Last-Modified) so frequent
 *    checks cost almost no data when nothing changed.
 *  - Open-Meteo 3-day forecast for the 8 divisional cities of
 *    Bangladesh (heat/cold/heavy-rain/lightning/storm advance
 *    warning). This is a forecast, labelled as such.
 *  - Earthquakes stay on USGS in QuakeAlerts.
 *  There is no free public BMD/FFWC alert API to plug in, so official
 *  Bangladesh signal numbers are NOT claimed anywhere here. */
public class BdDisasters{
 // 8 divisional cities: Bangla name, lat, lon.
 static final Object[][] CITIES={
  {"ঢাকা",23.8103,90.4125},{"চট্টগ্রাম",22.3569,91.7832},
  {"খুলনা",22.8456,89.5403},{"রাজশাহী",24.3745,88.6042},
  {"সিলেট",24.9045,91.8611},{"বরিশাল",22.7010,90.3535},
  {"রংপুর",25.7439,89.2752},{"ময়মনসিংহ",24.7471,90.4203}};
 static final String[][] TYPES={{"TC","🌪️","ঘূর্ণিঝড়"},{"FL","🌊","বন্যা"},
  {"VO","🌋","আগ্নেয়গিরি"},{"DR","🏜️","খরা"},{"WF","🔥","দাবানল"}};
 // Bangladesh coast reference points for "near Bangladesh" cyclones.
 static final double[][] COAST={{21.45,92.01},{22.00,90.35},{21.95,89.20},
  {22.25,91.85},{23.81,90.41}};

 static String xmlTag(String xml,String tag){
  int a=xml.indexOf("<"+tag+">");if(a<0)return "";
  int b=xml.indexOf("</"+tag+">",a);if(b<0)return "";
  return xml.substring(a+tag.length()+2,b)
   .replace("&amp;","&").replace("&lt;","<").replace("&gt;",">")
   .replace("&quot;","\"").replace("&#39;","'").trim();}
 static int levelRank(String lvl){
  if("Red".equalsIgnoreCase(lvl))return 3;
  if("Orange".equalsIgnoreCase(lvl))return 2;
  return 1;}
 static String levelBn(int r){return r>=3?"🔴 Red":r==2?"🟠 Orange":"🟢 Green";}
 /** flag: 2 = in Bangladesh, 1 = near Bangladesh (labelled as such,
  *  never claimed as inside), 0 = other country. */
 static int flagOf(String type,String country,String title,double la,double lo){
  String c=(country+" "+title).toLowerCase(Locale.ENGLISH);
  if(c.contains("bangladesh"))return 2;
  boolean coordsOk=la>-90&&la<90&&lo>-180&&lo<180;
  if(coordsOk&&QuakeAlerts.inPolygon(la,lo))return 2;
  if(!coordsOk)return 0;
  if("TC".equals(type)){
   for(double[]pt:COAST)
    if(QuakeAlerts.haversine(la,lo,pt[0],pt[1])<=700)return 1;}
  if("FL".equals(type)){
   for(double[]pt:QuakeAlerts.BD_POLY)
    if(QuakeAlerts.haversine(la,lo,pt[1],pt[0])<=200)return 1;}
  return 0;}
 /** Parse GDACS RSS into rows:
  *  {emoji,bnType,title,sub,flag,type,eventId,rank} — Bangladesh and
  *  near-Bangladesh first, then the rest of the world. */
 public static List<String[]> parseGdacs(String xml){
  List<String[]> bd=new ArrayList<>(),world=new ArrayList<>();
  if(xml==null)return bd;
  for(String item:xml.split("<item>")){
   String type=xmlTag(item,"gdacs:eventtype");
   String[] meta=null;
   for(String[]t:TYPES)if(t[0].equals(type))meta=t;
   if(meta==null)continue;
   String title=xmlTag(item,"title").replaceAll("\\s+"," ").trim();
   if(title.isEmpty())continue;
   if(title.length()>130)title=title.substring(0,130)+"…";
   String country=xmlTag(item,"gdacs:country");
   double la=999,lo=999;
   try{la=Double.parseDouble(xmlTag(item,"geo:lat"));}catch(Exception ignored){}
   try{lo=Double.parseDouble(xmlTag(item,"geo:long"));}catch(Exception ignored){}
   int flag=flagOf(type,country,title,la,lo);
   int rank=levelRank(xmlTag(item,"gdacs:alertlevel"));
   String sub=xmlTag(item,"pubDate")
    +(country.isEmpty()?"":" • "+country)+" • "+levelBn(rank)+" Alert";
   String[] row={meta[1],meta[2],title,sub,String.valueOf(flag),type,
    xmlTag(item,"gdacs:eventid"),String.valueOf(rank)};
   if(flag>0)bd.add(row);else world.add(row);}
  String[] pri={"TC","FL","VO","DR","WF"};
  world.sort((x,y)->Integer.compare(
   java.util.Arrays.asList(pri).indexOf(x[5]),
   java.util.Arrays.asList(pri).indexOf(y[5])));
  bd.addAll(world.subList(0,Math.min(12,world.size())));return bd;}
 static String cacheString(List<String[]> rows){
  StringBuilder out=new StringBuilder();
  for(String[]r:rows)
   out.append(r[0]).append("\t").append(r[1]).append(" — ").append(r[2])
    .append("\t").append(r[3]).append("\t").append(r[4])
    .append("\t").append(r[5]).append("\n");
  return out.toString();}
 /** Fetch GDACS (conditional GET), refresh the UI cache and notify
  *  about Bangladesh / near-Bangladesh events. Returns the cache
  *  string, or null on failure (old cache stays). A 304 returns the
  *  existing cache unchanged. */
 public static String fetchGdacs(Context ctx){
  // Main feed first, then the bare-domain mirror, then the much
  // smaller 24-hour feed — a slow mobile connection often timed
  // out on the full feed with no retry, leaving "তথ্য আনা যায়নি".
  String[] urls={"https://www.gdacs.org/xml/rss.xml",
   "https://gdacs.org/xml/rss.xml",
   "https://www.gdacs.org/xml/rss_24h.xml"};
  for(int attempt=0;attempt<urls.length;attempt++){
   String r=fetchGdacsUrl(ctx,urls[attempt],attempt==0);
   if(r!=null)return r;
   try{Thread.sleep(1500);}catch(Exception ignored){}}
  return null; // old cache stays; UI keeps showing it with its time
 }
 private static String fetchGdacsUrl(Context ctx,String url,
   boolean conditional){
  SharedPreferences p=ctx.getSharedPreferences("w",0);
  HttpURLConnection c=null;
  try{
   c=(HttpURLConnection)new URL(url).openConnection();
   c.setConnectTimeout(15000);c.setReadTimeout(30000);
   c.setRequestProperty("User-Agent","MyWeatherApp");
   if(conditional){
    String etag=p.getString("gdacs_etag",""),
     lm=p.getString("gdacs_lastmod","");
    if(!etag.isEmpty())c.setRequestProperty("If-None-Match",etag);
    if(!lm.isEmpty())c.setRequestProperty("If-Modified-Since",lm);}
   int code=c.getResponseCode();
   if(code==304){
    p.edit().putLong("gdacs_checked_at",System.currentTimeMillis()).apply();
    String old=p.getString("gdacs_cache",null);
    return (old==null||old.isEmpty())?null:old;}
   if(code!=200)return null;
   InputStream in=c.getInputStream();ByteArrayOutputStream out=
    new ByteArrayOutputStream();byte[]buf=new byte[16384];int n,total=0;
   while((n=in.read(buf))>0){total+=n;
    if(total>8*1024*1024)throw new IOException("too large");
    out.write(buf,0,n);}
   in.close();
   List<String[]> rows=parseGdacs(out.toString("UTF-8"));
   if(rows.isEmpty())return null; // never wipe a good cache with junk
   String cache=cacheString(rows);
   SharedPreferences.Editor e=p.edit()
    .putString("gdacs_cache",cache)
    .putLong("gdacs_at",System.currentTimeMillis())
    .putLong("gdacs_checked_at",System.currentTimeMillis());
   if(conditional){
    String ne=c.getHeaderField("ETag"),nl=c.getHeaderField("Last-Modified");
    if(ne!=null)e.putString("gdacs_etag",ne);
    if(nl!=null)e.putString("gdacs_lastmod",nl);}
   e.apply();
   notifyGdacs(ctx,rows);
   return cache;
  }catch(Exception ex){return null;}
  finally{if(c!=null)c.disconnect();}}
 static boolean toggleFor(Context ctx,String type){
  SharedPreferences p=ctx.getSharedPreferences("w",0);
  if(!p.getBoolean("notif",true))return false;
  if("TC".equals(type))return p.getBoolean("alert_bdcyclone",true);
  if("FL".equals(type))return p.getBoolean("alert_bdflood",true);
  return p.getBoolean("alert_bdother",true);}
 /** One notification per event; again only if the GDACS alert level
  *  rises (Green -> Orange -> Red). Drought/wildfire/volcano notify
  *  only at Orange/Red so a long Green event never spams. Marked
  *  alerted only when the notification really posts. */
 static void notifyGdacs(Context ctx,List<String[]> rows){
  SharedPreferences p=ctx.getSharedPreferences("w",0);
  Map<String,Integer> seen=new LinkedHashMap<>();
  for(String s:p.getString("bd_gdacs_alerted","").split("\n")){
   int i=s.lastIndexOf('=');if(i<=0)continue;
   try{seen.put(s.substring(0,i),Integer.parseInt(s.substring(i+1)));}
   catch(Exception ignored){}}
  boolean changed=false;
  for(String[]r:rows){
   int flag=Integer.parseInt(r[4]);if(flag==0)continue;
   String type=r[5],id=type+r[6];int rank=Integer.parseInt(r[7]);
   if(r[6].isEmpty())continue;
   if(!toggleFor(ctx,type))continue;
   boolean urgent="TC".equals(type)||"FL".equals(type);
   if(!urgent&&rank<2)continue;
   Integer prev=seen.get(id);
   if(prev!=null&&rank<=prev)continue;
   String title=(flag==2?"🇧🇩 বাংলাদেশে ":"🇧🇩 বাংলাদেশের কাছাকাছি ")
    +r[1]+" Alert "+r[0];
   String msg=r[2]+" • "+levelBn(rank)+" • Source: GDACS";
   if(notify(ctx,title,msg,2000+(id.hashCode()&0x3fffffff))){
    seen.put(id,rank);changed=true;}}
  if(changed){
   while(seen.size()>200){
    Iterator<String> it=seen.keySet().iterator();it.next();it.remove();}
   StringBuilder sb=new StringBuilder();
   for(Map.Entry<String,Integer>e:seen.entrySet())
    sb.append(e.getKey()).append('=').append(e.getValue()).append('\n');
   p.edit().putString("bd_gdacs_alerted",sb.toString()).apply();}}
 /** Open-Meteo 3-day forecast scan of the 8 divisional cities.
  *  Refreshes the UI cache (bd_weather_cache lines emoji/title/sub)
  *  and sends advance-warning notifications. Returns cache or null. */
 public static String scanBdWeather(Context ctx){
  SharedPreferences p=ctx.getSharedPreferences("w",0);
  try{
   StringBuilder la=new StringBuilder(),lo=new StringBuilder();
   for(int i=0;i<CITIES.length;i++){
    if(i>0){la.append(',');lo.append(',');}
    la.append(CITIES[i][1]);lo.append(CITIES[i][2]);}
   String url="https://api.open-meteo.com/v1/forecast?latitude="+la
    +"&longitude="+lo
    +"&daily=weather_code,temperature_2m_max,temperature_2m_min,"
    +"precipitation_sum,precipitation_probability_max,"
    +"wind_speed_10m_max,wind_gusts_10m_max"
    +"&timezone=Asia%2FDhaka&forecast_days=3&_="+System.currentTimeMillis();
   JSONArray arr=new JSONArray(UpdateChecker.http(url,8000,12000));
   String[] dayBn={"আজ","আগামীকাল","পরশু"};
   List<String[]> ui=new ArrayList<>();
   // Earliest alert per type+city for notification (advance warning).
   Map<String,String[]> first=new LinkedHashMap<>();
   for(int i=0;i<Math.min(arr.length(),CITIES.length);i++){
    JSONObject d=arr.optJSONObject(i)==null?null
     :arr.optJSONObject(i).optJSONObject("daily");
    if(d==null)continue;
    String city=(String)CITIES[i][0];
    JSONArray dates=d.optJSONArray("time"),codes=d.optJSONArray("weather_code"),
     tmax=d.optJSONArray("temperature_2m_max"),
     tmin=d.optJSONArray("temperature_2m_min"),
     psum=d.optJSONArray("precipitation_sum"),
     pprob=d.optJSONArray("precipitation_probability_max"),
     wmax=d.optJSONArray("wind_speed_10m_max"),
     gmax=d.optJSONArray("wind_gusts_10m_max");
    for(int day=0;day<3;day++){
     String date=dates==null?"":dates.optString(day,"");
     double mx=num(tmax,day),mn=num(tmin,day),rain=num(psum,day),
      prob=num(pprob,day),wind=num(wmax,day),gust=num(gmax,day);
     int code=codes==null?0:codes.optInt(day,0);
     // {key,emoji,bnName,detail,severity,existingToggle}
     List<String[]> hits=new ArrayList<>();
     if(code>=95)hits.add(new String[]{"lightning","⚡","বজ্রপাত",
      "বজ্রসহ বৃষ্টির পূর্বাভাস","1","lightning"});
     if(wind>=50||gust>=70)hits.add(new String[]{"storm","🌪️","প্রবল ঝড়",
      "বাতাস সর্বোচ্চ "+Math.round(Math.max(wind,gust))+" km/h পর্যন্ত হতে পারে",
      (wind>=75||gust>=100)?"2":"1","storm"});
     if(!Double.isNaN(mx)&&mx>=38)hits.add(new String[]{"heat","🥵","তাপপ্রবাহ",
      "সর্বোচ্চ তাপমাত্রা "+Math.round(mx)+"°C পর্যন্ত হতে পারে",
      mx>=40?"2":"1","heat"});
     if(!Double.isNaN(mn)&&mn<=10)hits.add(new String[]{"cold","🥶","শৈত্যপ্রবাহ",
      "সর্বনিম্ন তাপমাত্রা "+Math.round(mn)+"°C পর্যন্ত নামতে পারে",
      mn<=7?"2":"1","cold"});
     if((!Double.isNaN(rain)&&rain>=50)
       ||(prob>=90&&!Double.isNaN(rain)&&rain>=30))
      hits.add(new String[]{"heavyrain","🌧️","ভারী বৃষ্টি",
       "বৃষ্টি প্রায় "+Math.round(rain)+" mm হতে পারে (সম্ভাবনা "
       +Math.round(prob)+"%)",rain>=100?"2":"1","rain"});
     for(String[]h:hits){
      String when=dayBn[day];
      ui.add(new String[]{h[1],h[2]+" — "+city,
       when+" • "+h[3]+" • Source: Open-Meteo পূর্বাভাস"});
      String k=h[0]+"|"+city;
      if(!first.containsKey(k))
       first.put(k,new String[]{date,h[0],h[1],h[2],city,when,h[3],h[4],h[5]});}}}
   StringBuilder cache=new StringBuilder();
   for(String[]r:ui)cache.append(r[0]).append('\t').append(r[1])
    .append('\t').append(r[2]).append('\n');
   p.edit().putString("bd_weather_cache",cache.toString())
    .putLong("bd_weather_at",System.currentTimeMillis()).apply();
   notifyBdWeather(ctx,first);
   return cache.toString();
  }catch(Exception ex){return null;}}
 static double num(JSONArray a,int i){
  if(a==null||i>=a.length()||a.isNull(i))return Double.NaN;
  return a.optDouble(i,Double.NaN);}
 /** Dedupe by target date+type+city; re-alert only if severity rises.
  *  A warning sent today for tomorrow does not repeat tomorrow. */
 static void notifyBdWeather(Context ctx,Map<String,String[]> first){
  SharedPreferences p=ctx.getSharedPreferences("w",0);
  if(!p.getBoolean("notif",true)||!p.getBoolean("alert_bdweather",true))return;
  Map<String,Integer> seen=new LinkedHashMap<>();
  for(String s:p.getString("bd_weather_alerted","").split("\n")){
   int i=s.lastIndexOf('=');if(i<=0)continue;
   try{seen.put(s.substring(0,i),Integer.parseInt(s.substring(i+1)));}
   catch(Exception ignored){}}
  boolean changed=false;
  for(String[]a:first.values()){
   if(!p.getBoolean("alert_"+a[8],true))continue;
   String key=a[0]+"|"+a[1]+"|"+a[4];int sev=Integer.parseInt(a[7]);
   Integer prev=seen.get(key);
   if(prev!=null&&sev<=prev)continue;
   String title="🇧🇩 "+a[3]+" সতর্কতা — "+a[4]+" "+a[2];
   String msg=a[5]+" • "+a[6]+" • Source: Open-Meteo পূর্বাভাস";
   if(notify(ctx,title,msg,3000+(key.hashCode()&0x3fffffff))){
    seen.put(key,sev);changed=true;}}
  if(changed){
   while(seen.size()>300){
    Iterator<String> it=seen.keySet().iterator();it.next();it.remove();}
   StringBuilder sb=new StringBuilder();
   for(Map.Entry<String,Integer>e:seen.entrySet())
    sb.append(e.getKey()).append('=').append(e.getValue()).append('\n');
   p.edit().putString("bd_weather_alerted",sb.toString()).apply();}}
 /** High-importance disaster channel, separate from weather so the
  *  user can control it in Android settings. False if it did not post. */
 public static boolean notify(Context ctx,String title,String msg,int id){
  if(Build.VERSION.SDK_INT>=33&&ctx.checkSelfPermission(
    Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
   return false;
  NotificationManager nm=(NotificationManager)
   ctx.getSystemService(Context.NOTIFICATION_SERVICE);
  if(nm==null)return false;
  if(Build.VERSION.SDK_INT>=26)nm.createNotificationChannel(
   new NotificationChannel("disaster","দুর্যোগ Alert",
    NotificationManager.IMPORTANCE_HIGH));
  Intent i=new Intent(ctx,MainActivity.class);
  i.putExtra("open_disaster",true);
  i.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
  PendingIntent pi=PendingIntent.getActivity(ctx,id,i,
   PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
  try{nm.notify(id,new Notification.Builder(ctx,"disaster")
    .setSmallIcon(R.mipmap.ic_launcher).setContentTitle(title)
    .setContentText(msg)
    .setStyle(new Notification.BigTextStyle().bigText(msg))
    .setContentIntent(pi).setAutoCancel(true).build());
   return true;}catch(Exception e){return false;}}
 /** Background entry: GDACS + Bangladesh weather scan. */
 public static void fetchAndCheck(Context ctx){
  try{fetchGdacs(ctx);}catch(Exception ignored){}
  try{scanBdWeather(ctx);}catch(Exception ignored){}}
 /** Bangladesh/near rows in a GDACS cache string (old 3-column caches
  *  have no flag and count as world rows). */
 public static int bdCount(String gdacsCache,String bdWeatherCache){
  int n=0;
  if(gdacsCache!=null)for(String line:gdacsCache.split("\n")){
   String[]parts=line.split("\t",5);
   if(parts.length>=4&&!"0".equals(parts[3]))n++;}
  if(bdWeatherCache!=null)for(String line:bdWeatherCache.split("\n"))
   if(!line.trim().isEmpty())n++;
  return n;}
}
