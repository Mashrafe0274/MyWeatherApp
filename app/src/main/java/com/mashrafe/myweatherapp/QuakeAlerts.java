package com.mashrafe.myweatherapp;
import android.Manifest;import android.app.*;import android.content.*;import android.content.pm.PackageManager;import android.os.Build;
import org.json.*;import java.util.*;

/** Earthquake detection + alerts shared by the UI and the background
 *  receiver. Bangladesh detection is tight: an explicit Bangladesh place
 *  name, otherwise a simplified border polygon — and an explicit other
 *  country/state in the place name always wins over coordinates, so
 *  nearby India/Myanmar/Nepal quakes are never labelled Bangladesh. */
public class QuakeAlerts{
 // Simplified Bangladesh border polygon (lon,lat), clockwise from the
 // south-west coast. Approximation only; explicit country names in the
 // USGS place string take precedence over this polygon.
 static final double[][] BD_POLY={
  {88.02,21.72},{88.85,22.05},{89.35,21.85},{90.05,22.02},{90.95,22.25},
  {91.45,22.15},{91.80,22.10},{92.00,21.30},{92.32,20.72},{92.35,21.90},
  {92.25,23.05},{91.45,22.95},{91.30,23.20},{91.22,23.55},{91.12,23.95},
  {92.30,24.05},{92.42,25.18},{91.65,25.22},{90.95,25.28},{90.05,25.55},
  {89.70,25.95},{89.05,26.32},{88.45,26.65},{88.08,26.05},{88.12,25.05},
  {88.55,24.55},{88.30,24.05},{88.85,23.75},{88.95,23.05},{88.95,22.55},
  {88.55,22.05}};
 static boolean inPolygon(double la,double lo){
  boolean inside=false;
  for(int i=0,j=BD_POLY.length-1;i<BD_POLY.length;j=i++){
   double xi=BD_POLY[i][0],yi=BD_POLY[i][1],xj=BD_POLY[j][0],yj=BD_POLY[j][1];
   if(((yi>la)!=(yj>la))&&(lo<(xj-xi)*(la-yi)/(yj-yi)+xi))inside=!inside;}
  return inside;}
 public static double haversine(double la1,double lo1,double la2,double lo2){
  double R=6371,dLa=Math.toRadians(la2-la1),dLo=Math.toRadians(lo2-lo1);
  double a=Math.sin(dLa/2)*Math.sin(dLa/2)
   +Math.cos(Math.toRadians(la1))*Math.cos(Math.toRadians(la2))
   *Math.sin(dLo/2)*Math.sin(dLo/2);
  return R*2*Math.atan2(Math.sqrt(a),Math.sqrt(1-a));}
 static String tail(String place){
  if(place==null)return "";
  return place.contains(",")?place.substring(place.lastIndexOf(',')+1).trim():place.trim();}
 static String flagEmoji(String iso){
  if(iso==null||iso.length()!=2)return "🌍";
  StringBuilder b=new StringBuilder();
  for(char c:iso.toUpperCase(Locale.ENGLISH).toCharArray()){
   if(c<'A'||c>'Z')return "🌍";b.appendCodePoint(0x1F1E6+(c-'A'));}
  return b.toString();}
 // Name variants USGS uses that differ from the platform Locale names.
 static final String[][] ALIASES={
  {"Turkey","TR"},{"Türkiye","TR"},{"South Korea","KR"},{"North Korea","KP"},
  {"Korea","KR"},{"Russia","RU"},{"Iran","IR"},{"Syria","SY"},{"Laos","LA"},
  {"Vietnam","VN"},{"Viet Nam","VN"},{"Moldova","MD"},{"Tanzania","TZ"},
  {"Bolivia","BO"},{"Venezuela","VE"},{"Brunei","BN"},{"Palestine","PS"},
  {"Czech Republic","CZ"},{"Czechia","CZ"},{"Macedonia","MK"},
  {"North Macedonia","MK"},{"East Timor","TL"},{"Timor-Leste","TL"},
  {"Fiji Islands","FJ"},{"Cape Verde","CV"},{"Cabo Verde","CV"},
  {"Swaziland","SZ"},{"Eswatini","SZ"},{"Micronesia","FM"},
  {"United States","US"},{"USA","US"},{"United Kingdom","GB"},
  {"Great Britain","GB"},{"England","GB"},{"Scotland","GB"},{"Wales","GB"},
  {"Ivory Coast","CI"},{"Democratic Republic of the Congo","CD"},
  {"Republic of the Congo","CG"},{"Congo","CG"},{"Vatican City","VA"},
  {"Hong Kong","HK"},{"Macau","MO"},{"Macao","MO"},{"Puerto Rico","PR"},
  {"Virgin Islands","VI"},{"U.S. Virgin Islands","VI"},{"Guam","GU"},
  {"American Samoa","AS"},{"Northern Mariana Islands","MP"},
  {"Mariana Islands","MP"},{"Kuril Islands","RU"},{"Bonin Islands","JP"},
  {"Volcano Islands","JP"},{"Izu Islands","JP"},{"Ryukyu Islands","JP"},
  {"Aleutian Islands","US"},{"Kermadec Islands","NZ"},{"Antarctica","AQ"}};
 static final String[] US_STATES={"Alaska","Hawaii","California","Nevada",
  "Oregon","Washington","Idaho","Montana","Wyoming","Utah","Colorado",
  "Arizona","New Mexico","Texas","Oklahoma","Kansas","Nebraska",
  "South Dakota","North Dakota","Minnesota","Iowa","Missouri","Arkansas",
  "Louisiana","Wisconsin","Illinois","Michigan","Indiana","Ohio",
  "Kentucky","Tennessee","Mississippi","Alabama","Georgia","Florida",
  "South Carolina","North Carolina","Virginia","West Virginia",
  "Pennsylvania","New York","Vermont","New Hampshire","Maine",
  "Massachusetts","Connecticut","Rhode Island","New Jersey","Delaware",
  "Maryland","District of Columbia"};
 /** Every country the platform knows (Locale ISO list) plus USGS name
  *  aliases and US states. Returns {flag, displayName} or null. */
 static String[] matchCountry(String text){
  if(text==null||text.trim().isEmpty())return null;
  String t=text.trim(),low=t.toLowerCase(Locale.ENGLISH);
  String stripped=low.endsWith(" region")?low.substring(0,low.length()-7).trim():low;
  // Exact match first (aliases, then platform country names, then states).
  for(String[]m:ALIASES)if(stripped.equals(m[0].toLowerCase(Locale.ENGLISH)))
   return new String[]{flagEmoji(m[1]),m[0]};
  for(String iso:Locale.getISOCountries()){
   String name=new Locale("",iso).getDisplayCountry(Locale.ENGLISH);
   if(!name.isEmpty()&&stripped.equals(name.toLowerCase(Locale.ENGLISH)))
    return new String[]{flagEmoji(iso),name};}
  for(String st:US_STATES)if(stripped.equals(st.toLowerCase(Locale.ENGLISH)))
   return new String[]{"🇺🇸","USA ("+st+")"};
  // Substring match on WORD BOUNDARIES only ("south of the Fiji
  // Islands", "off the coast of Oregon"), longest name wins so
  // "Democratic Republic of the Congo" beats "Congo" and "Nigeria"
  // never matches "Niger". A US state name of equal length beats a
  // country (Georgia the state, not Georgia the country).
  String[] best=null;int bestLen=0;boolean bestIsState=false;
  for(String[]m:ALIASES){String n=m[0].toLowerCase(Locale.ENGLISH);
   if(containsWord(low,n)&&n.length()>bestLen){bestLen=n.length();bestIsState=false;
    best=new String[]{flagEmoji(m[1]),m[0]};}}
  for(String iso:Locale.getISOCountries()){
   String name=new Locale("",iso).getDisplayCountry(Locale.ENGLISH);
   String n=name.toLowerCase(Locale.ENGLISH);
   if(n.length()>=4&&containsWord(low,n)&&n.length()>bestLen){bestLen=n.length();bestIsState=false;
    best=new String[]{flagEmoji(iso),name};}}
  for(String st:US_STATES){String n=st.toLowerCase(Locale.ENGLISH);
   if(containsWord(low,n)&&(n.length()>bestLen||(n.length()==bestLen&&!bestIsState))){
    bestLen=n.length();bestIsState=true;
    best=new String[]{"🇺🇸","USA ("+st+")"};}}
  return best;}
 static boolean containsWord(String text,String word){
  int i=text.indexOf(word);
  while(i>=0){
   boolean leftOk=i==0||!Character.isLetter(text.charAt(i-1));
   int e=i+word.length();
   boolean rightOk=e>=text.length()||!Character.isLetter(text.charAt(e));
   if(leftOk&&rightOk)return true;
   i=text.indexOf(word,i+1);}
  return false;}
 static final String[] BD_PLACES={"Dhaka","Chattogram","Chittagong","Khulna",
  "Rajshahi","Barishal","Barisal","Sylhet","Rangpur","Mymensingh","Cumilla",
  "Comilla","Narayanganj","Gazipur","Cox's Bazar","Coxs Bazar","Jessore",
  "Jashore","Bogra","Bogura","Dinajpur","Tangail","Faridpur","Pabna",
  "Noakhali","Feni","Brahmanbaria","Kushtia","Satkhira","Patuakhali",
  "Bandarban","Rangamati","Khagrachhari","Srimangal","Habiganj",
  "Moulvibazar","Sunamganj","Netrokona","Jamalpur","Sherpur","Kurigram",
  "Lalmonirhat","Nilphamari","Gaibandha","Chapainawabganj","Natore",
  "Sirajganj","Naogaon","Joypurhat","Chuadanga","Meherpur","Narail",
  "Magura","Jhenaidah","Bagerhat","Pirojpur","Jhalokati","Bhola",
  "Barguna","Lakshmipur","Chandpur","Munshiganj","Manikganj","Narsingdi",
  "Kishoreganj","Gopalganj","Madaripur","Shariatpur","Rajbari",
  "Thakurgaon","Panchagarh"};
 public static boolean isBangladesh(String place,double la,double lo){
  if(place!=null){
   String low=place.toLowerCase(Locale.ENGLISH);
   if(low.contains("bangladesh"))return true;
   for(String bn:BD_PLACES)
    if(containsWord(low,bn.toLowerCase(Locale.ENGLISH)))return true;}
  // Explicit other country/state in the name beats the polygon.
  if(matchCountry(tail(place))!=null)return false;
  if(la<20.5||la>26.8||lo<87.9||lo>92.8)return false;
  return inPolygon(la,lo);}
 /** Single flag + country name for a USGS place string. */
 public static String[] countryOf(String place,double la,double lo){
  if(isBangladesh(place,la,lo))return new String[]{"🇧🇩","বাংলাদেশ"};
  // "Georgia" is both a US state and a country — coordinates decide.
  if("Georgia".equals(tail(place))){
   if(lo<-60)return new String[]{"🇺🇸","USA (Georgia)"};
   if(lo>35&&lo<50)return new String[]{"🇬🇪","Georgia"};}
  String[] m=matchCountry(tail(place));
  if(m==null&&place!=null)m=matchCountry(place);
  if(m!=null)return m;
  String t=tail(place);
  return new String[]{"🌍",t.isEmpty()?"—":t};}
 /** Alert for EVERY qualifying quake not alerted before (IDs kept as an
  *  ordered capped list), each with its own notification. Returns how
  *  many new alerts were sent. Safe with incomplete JSON. */
 public static int check(Context ctx,JSONObject quake,double lat,double lon){
  SharedPreferences p=ctx.getSharedPreferences("w",0);
  if(quake==null||!p.getBoolean("notif",true)||!p.getBoolean("alert_quake",true))
   return 0;
  JSONArray f=quake.optJSONArray("features");if(f==null)return 0;
  List<String> ids=new ArrayList<>();
  for(String s:p.getString("quakeAlertedIds","").split("\n"))
   if(!s.isEmpty())ids.add(s);
  String legacy=p.getString("quakeAlerted","");
  if(!legacy.isEmpty()&&!ids.contains(legacy))ids.add(legacy);
  int sent=0;boolean changed=false;
  for(int i=0;i<f.length();i++){
   JSONObject feat=f.optJSONObject(i);if(feat==null)continue;
   JSONObject pr=feat.optJSONObject("properties");
   JSONObject geo=feat.optJSONObject("geometry");
   JSONArray co=geo==null?null:geo.optJSONArray("coordinates");
   if(pr==null||co==null||co.length()<2||pr.isNull("mag"))continue;
   double mag=pr.optDouble("mag",Double.NaN);
   double qla=co.optDouble(1,Double.NaN),qlo=co.optDouble(0,Double.NaN);
   if(Double.isNaN(mag)||Double.isNaN(qla)||Double.isNaN(qlo))continue;
   boolean bd=isBangladesh(pr.optString("place"),qla,qlo);
   double dist=haversine(lat,lon,qla,qlo);
   // Bangladesh quakes alert at M3.5+ wherever the selected place
   // is; other quakes at M5+ within 1500 km of the selected place.
   if(mag<(bd?3.5:5)||(!bd&&dist>1500))continue;
   String id=pr.optString("code")+":"+pr.optLong("time");
   if(id.equals(":0"))id=feat.optString("id");
   if(id.isEmpty()||ids.contains(id))continue;
   // Only remember it as alerted if the notification really posted.
   // If permission is off, it stays un-alerted and can still arrive
   // after the user grants permission.
   if(notify(ctx,bd,mag,pr.optString("place"),dist,id)){
    ids.add(id);changed=true;sent++;}}
  if(changed){
   while(ids.size()>200)ids.remove(0);
   p.edit().putString("quakeAlertedIds",String.join("\n",ids))
    .remove("quakeAlerted").apply();}
  return sent;}
 static boolean notify(Context ctx,boolean bd,double mag,String place,
   double dist,String id){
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
  int nid=1000+(id.hashCode()&0x3fffffff);
  PendingIntent pi=PendingIntent.getActivity(ctx,nid,i,
   PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
  String msg="M"+String.format(Locale.ENGLISH,"%.1f",mag)+" • "+place
   +" • প্রায় "+Math.round(dist)+" km দূরে";
  try{nm.notify(nid,new Notification.Builder(ctx,"disaster")
    .setSmallIcon(R.mipmap.ic_launcher)
    .setContentTitle(bd?"🇧🇩 বাংলাদেশে ভূমিকম্প Alert":"🌍 ভূমিকম্প Alert")
    .setContentText(msg)
    .setStyle(new Notification.BigTextStyle().bigText(msg))
    .setContentIntent(pi).setAutoCancel(true).build());
   return true;}catch(Exception e){return false;}}
 /** Background best effort: fetch the USGS feed and alert. Called from
  *  the alarm/boot receiver; Android may still defer or kill it. */
 public static void fetchAndCheck(Context ctx){
  try{
   SharedPreferences p=ctx.getSharedPreferences("w",0);
   double la,lo;
   try{la=Double.parseDouble(p.getString("lat","23.8103"));}catch(Exception e){la=23.8103;}
   try{lo=Double.parseDouble(p.getString("lon","90.4125"));}catch(Exception e){lo=90.4125;}
   JSONObject q=new JSONObject(UpdateChecker.http(
    "https://earthquake.usgs.gov/earthquakes/feed/v1.0/summary/2.5_day.geojson?_="
    +System.currentTimeMillis(),8000,10000));
   p.edit().putString("quake_cache",q.toString())
    .putLong("quake_cache_at",System.currentTimeMillis()).apply();
   check(ctx,q,la,lo);
  }catch(Exception ignored){}}
}

/** Background weather alerts (rain/storm/lightning/heat/cold/fog) for the
 *  selected place, called from the alarm/boot receiver. Same thresholds
 *  and toggles as the in-app alert; deduped per day+type+severity, and
 *  only marked sent when the notification really posts. */
class WeatherAlerts{
 static void fetchAndCheck(Context ctx){
  SharedPreferences p=ctx.getSharedPreferences("w",0);
  if(!p.getBoolean("notif",true))return;
  boolean any=false;
  for(String k:new String[]{"rain","storm","lightning","heat","cold","fog"})
   if(p.getBoolean("alert_"+k,true))any=true;
  if(!any)return;
  double la,lo;
  try{la=Double.parseDouble(p.getString("lat","23.8103"));}catch(Exception e){la=23.8103;}
  try{lo=Double.parseDouble(p.getString("lon","90.4125"));}catch(Exception e){lo=90.4125;}
  String pl=p.getString("place","Dhaka");
  try{
   String url="https://api.open-meteo.com/v1/forecast?latitude="+la+"&longitude="+lo
    +"&current=temperature_2m,weather_code,wind_speed_10m,wind_gusts_10m"
    +"&daily=precipitation_probability_max&timezone=auto&forecast_days=1&_="
    +System.currentTimeMillis();
   JSONObject w=new JSONObject(UpdateChecker.http(url,8000,10000));
   JSONObject c=w.optJSONObject("current");if(c==null)return;
   int code=c.optInt("weather_code");
   double t=c.optDouble("temperature_2m",Double.NaN);
   double wind=c.optDouble("wind_speed_10m",0),gust=c.optDouble("wind_gusts_10m",0);
   double rainP=-1;
   JSONObject d=w.optJSONObject("daily");
   if(d!=null){JSONArray rp=d.optJSONArray("precipitation_probability_max");
    if(rp!=null&&rp.length()>0&&!rp.isNull(0))rainP=rp.optDouble(0,-1);}
   String key=null,msg=null;int sev=1;
   if(code>=95){key="lightning";msg="বজ্রপাতসহ বৃষ্টি হচ্ছে। খোলা জায়গা ও গাছের নিচে থাকবেন না।";}
   else if(wind>=50||gust>=70){key="storm";sev=wind>=75||gust>=100?2:1;
    msg="প্রবল বাতাস/ঝড়ের ঝুঁকি। বাইরে সাবধানে চলুন।";}
   else if(!Double.isNaN(t)&&t>=38){key="heat";sev=t>=42?2:1;
    msg="তাপপ্রবাহের ঝুঁকি। পানি পান করুন, রোদ এড়িয়ে চলুন।";}
   else if(!Double.isNaN(t)&&t<=10){key="cold";sev=t<=5?2:1;
    msg="শৈত্যপ্রবাহের ঝুঁকি। গরম কাপড় পরুন।";}
   else if(code==45||code==48){key="fog";msg="ঘন কুয়াশা। রাস্তায় ধীরে চলুন।";}
   else if(rainP>=80){key="rain";sev=rainP>=95?2:1;
    msg="আজ ভারী বৃষ্টির সম্ভাবনা বেশি। ছাতা সঙ্গে রাখুন।";}
   if(key==null||!p.getBoolean("alert_"+key,true))return;
   java.text.SimpleDateFormat dayFmt=
    new java.text.SimpleDateFormat("yyyyMMdd",Locale.ENGLISH);
   dayFmt.setTimeZone(java.util.TimeZone.getTimeZone("Asia/Dhaka"));
   String day=dayFmt.format(new Date());
   String dedupe=day+"|"+key+"|"+pl;
   int prevSev=p.getInt("alerted_sev_"+dedupe.hashCode(),0);
   if(sev<=prevSev)return; // same/worse already sent today; worse re-alerts
   if(Build.VERSION.SDK_INT>=33&&ctx.checkSelfPermission(
     Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
    return; // not marked: can still arrive after permission granted
   NotificationManager nm=(NotificationManager)
    ctx.getSystemService(Context.NOTIFICATION_SERVICE);
   if(nm==null)return;
   if(Build.VERSION.SDK_INT>=26)nm.createNotificationChannel(
    new NotificationChannel("weather","Weather Alert",
     NotificationManager.IMPORTANCE_DEFAULT));
   Intent i=new Intent(ctx,MainActivity.class);
   i.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
   PendingIntent pi=PendingIntent.getActivity(ctx,41,i,
    PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
   nm.notify(41,new Notification.Builder(ctx,"weather")
    .setSmallIcon(R.mipmap.ic_launcher)
    .setContentTitle("⚠️ Weather Alert — "+pl).setContentText(msg)
    .setStyle(new Notification.BigTextStyle().bigText(msg))
    .setContentIntent(pi).setAutoCancel(true).build());
   p.edit().putInt("alerted_sev_"+dedupe.hashCode(),sev).apply();
  }catch(Exception ignored){}}
}
