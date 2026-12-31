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
  // Substring match (e.g. "south of the Fiji Islands",
  // "off the coast of Oregon", "Fiji region"): longest name wins so
  // "Democratic Republic of the Congo" beats "Congo".
  String[] best=null;int bestLen=0;
  for(String[]m:ALIASES){String n=m[0].toLowerCase(Locale.ENGLISH);
   if(low.contains(n)&&n.length()>bestLen){bestLen=n.length();
    best=new String[]{flagEmoji(m[1]),m[0]};}}
  for(String iso:Locale.getISOCountries()){
   String name=new Locale("",iso).getDisplayCountry(Locale.ENGLISH);
   String n=name.toLowerCase(Locale.ENGLISH);
   if(n.length()>=4&&low.contains(n)&&n.length()>bestLen){bestLen=n.length();
    best=new String[]{flagEmoji(iso),name};}}
  for(String st:US_STATES){String n=st.toLowerCase(Locale.ENGLISH);
   if(low.contains(n)&&n.length()>bestLen){bestLen=n.length();
    best=new String[]{"🇺🇸","USA ("+st+")"};}}
  return best;}
 public static boolean isBangladesh(String place,double la,double lo){
  if(place!=null&&place.toLowerCase(Locale.ENGLISH).contains("bangladesh"))
   return true;
  // Explicit other country/state in the name beats the polygon.
  if(matchCountry(tail(place))!=null)return false;
  if(la<20.5||la>26.8||lo<87.9||lo>92.8)return false;
  return inPolygon(la,lo);}
 /** Single flag + country name for a USGS place string. */
 public static String[] countryOf(String place,double la,double lo){
  if(isBangladesh(place,la,lo))return new String[]{"🇧🇩","বাংলাদেশ"};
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
   if(bd?(mag<3.5):(mag<5||dist>1500))continue;
   String id=pr.optString("code")+":"+pr.optLong("time");
   if(id.equals(":0"))id=feat.optString("id");
   if(id.isEmpty()||ids.contains(id))continue;
   ids.add(id);changed=true;
   if(notify(ctx,bd,mag,pr.optString("place"),dist,id))sent++;}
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
   new NotificationChannel("weather","Weather Alert",
    NotificationManager.IMPORTANCE_DEFAULT));
  Intent i=new Intent(ctx,MainActivity.class);
  i.putExtra("open_disaster",true);
  i.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
  int nid=1000+(id.hashCode()&0x3fffffff);
  PendingIntent pi=PendingIntent.getActivity(ctx,nid,i,
   PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
  String msg="M"+String.format(Locale.ENGLISH,"%.1f",mag)+" • "+place
   +" • প্রায় "+Math.round(dist)+" km দূরে";
  try{nm.notify(nid,new Notification.Builder(ctx,"weather")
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
    +System.currentTimeMillis()));
   check(ctx,q,la,lo);
  }catch(Exception ignored){}}
}
