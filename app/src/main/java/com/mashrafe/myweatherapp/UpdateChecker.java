package com.mashrafe.myweatherapp;
import android.Manifest;import android.app.*;import android.content.*;import android.content.pm.PackageInfo;import android.content.pm.PackageManager;import android.graphics.Typeface;import android.graphics.drawable.GradientDrawable;import android.net.Uri;import android.os.Build;import android.provider.Settings;import android.view.Gravity;import android.widget.*;
import org.json.*;import java.io.*;import java.net.*;import java.util.Base64;
public class UpdateChecker{
 public static final String REPO="Mashrafe0274/MyWeatherApp";
 public interface Cb{void done(boolean newer,String ver,String notes,String url);}
 public static volatile long lastAssetSize=0;
 public static final String DEFAULT_NOTES="১. নতুন সংস্করণ এসেছে — Update করে নতুন সুবিধাগুলো নিন।";
 private static final java.util.List<Cb> pendingCbs=new java.util.ArrayList<>();
 private static boolean checking=false;
 private static volatile boolean downloading=false;
 public static String cur(Context c){try{PackageInfo pi=c.getPackageManager().getPackageInfo(c.getPackageName(),0);return pi.versionName==null?"1.0":pi.versionName;}catch(Exception e){return "1.0";}}
 static String norm(String a){return a==null?"":a.trim().replaceFirst("^[vV]","");}
 static boolean validVer(String a){return norm(a).matches("[0-9]+(\\.[0-9]+)*");}
 static int cmp(String a,String b){String[]x=norm(a).split("[^0-9]+"),y=norm(b).split("[^0-9]+");for(int i=0;i<Math.max(x.length,y.length);i++){int u=i<x.length?num(x[i]):0,v=i<y.length?num(y[i]):0;if(u!=v)return u-v;}return 0;}
 static int num(String s){try{return Integer.parseInt(s.replaceAll("[^0-9].*",""));}catch(Exception e){return 0;}}
 public static String fallbackUrl(String ver){return "https://github.com/"+REPO+"/releases/download/v"+norm(ver)+"/MyWeatherApp.apk";}
 /** Only this repo's own release APK links are ever downloaded. */
 public static boolean validUrl(String u){
  try{URL url=new URL(u);
   return "https".equals(url.getProtocol())&&"github.com".equals(url.getHost())
    &&url.getPath().startsWith("/"+REPO+"/releases/download/")
    &&url.getPath().endsWith("/MyWeatherApp.apk");
  }catch(Exception e){return false;}}
 public static String http(String u)throws Exception{return http(u,12000,15000);}
 public static String http(String u,int connectMs,int readMs)throws Exception{
  HttpURLConnection c=(HttpURLConnection)new URL(u).openConnection();
  c.setConnectTimeout(connectMs);c.setReadTimeout(readMs);
  c.setRequestProperty("User-Agent","MyWeatherApp");
  c.setRequestProperty("Accept","application/vnd.github+json");
  c.setUseCaches(false);c.setRequestProperty("Cache-Control","no-cache");
  c.setRequestProperty("Pragma","no-cache");
  try{
   if(c.getResponseCode()!=200)throw new IOException("HTTP "+c.getResponseCode());
   InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream();
   byte[]buf=new byte[16384];int n,total=0;
   while((n=in.read(buf))>0){total+=n;if(total>8*1024*1024)throw new IOException("too large");out.write(buf,0,n);}
   in.close();return out.toString("UTF-8");
  }finally{c.disconnect();}}
 /** MSC1 encoded changelog: readable only inside the update popup. */
 public static String decode(String body){
  try{java.util.regex.Matcher m=java.util.regex.Pattern
    .compile("MSC1:([A-Za-z0-9+/=\\s]+?)(?:-->|$)").matcher(body==null?"":body);
   if(m.find()){String s=new String(Base64.getDecoder()
     .decode(m.group(1).replaceAll("\\s+","")),"UTF-8").trim();
    if(!s.isEmpty())return s;}
  }catch(Exception ignored){}
  return DEFAULT_NOTES;}
 public static String[] fetchLatest()throws Exception{
  lastAssetSize=0;
  try{JSONObject o=new JSONObject(http("https://api.github.com/repos/"+REPO+"/releases/latest"));
   String tag=norm(o.optString("tag_name"));String url="";
   JSONArray a=o.optJSONArray("assets");
   long assetSize=0;
   if(a!=null)for(int i=0;i<a.length();i++){JSONObject s=a.optJSONObject(i);if(s==null)continue;
    if("MyWeatherApp.apk".equals(s.optString("name"))){url=s.optString("browser_download_url");assetSize=s.optLong("size",0);}}
   lastAssetSize=assetSize;
   if(validVer(tag))return new String[]{tag,decode(o.optString("body")),
    validUrl(url)?url:fallbackUrl(tag)};
  }catch(Exception ignored){}
  // Fallback when the GitHub API is rate-limited/blocked:
  // releases/latest redirects to .../releases/tag/vX.Y
  HttpURLConnection c=(HttpURLConnection)new URL("https://github.com/"+REPO+"/releases/latest").openConnection();
  c.setInstanceFollowRedirects(false);c.setConnectTimeout(12000);c.setReadTimeout(15000);
  c.setRequestProperty("User-Agent","MyWeatherApp");
  String loc=c.getHeaderField("Location");c.disconnect();
  if(loc==null)throw new IOException("no redirect");
  java.util.regex.Matcher m=java.util.regex.Pattern
   .compile("/releases/tag/v?([0-9]+(?:\\.[0-9]+)*)").matcher(loc);
  if(!m.find())throw new IOException("bad redirect");
  String tag=m.group(1);String notes=DEFAULT_NOTES;
  // The release page strips the MSC1 comment, so the rate-limit
  // fallback reads the same MSC1 changelog from update.json in the
  // repo — only when its version matches the redirect tag exactly,
  // so stale notes/size can never attach to a different version.
  try{JSONObject o=new JSONObject(http("https://raw.githubusercontent.com/"
     +REPO+"/main/update.json?t="+System.currentTimeMillis()));
   if(tag.equals(norm(o.optString("version")))){
    String decoded=decode("MSC1:"+o.optString("msc1")+"-->");
    if(!DEFAULT_NOTES.equals(decoded))notes=decoded;
    long sz=o.optLong("size",0);if(sz>100000)lastAssetSize=sz;}}
  catch(Exception ignored){}
  return new String[]{tag,notes,fallbackUrl(tag)};}
 /** Store a fetched latest version. A generic fallback note or a
  *  missing size never overwrites good stored data for the same
  *  version; same/older version clears the stored update so the
  *  popup can never show for the installed version. */
 public static boolean storeLatest(Context ctx,String tag,String notes,String url){
  SharedPreferences p=ctx.getSharedPreferences("w",0);
  boolean newer=validVer(tag)&&cmp(tag,cur(ctx))>0;
  SharedPreferences.Editor e=p.edit();
  if(newer){
   String oldNotes=p.getString("upd_notes","");
   if(DEFAULT_NOTES.equals(notes)&&tag.equals(p.getString("upd_ver",""))
     &&oldNotes.length()>notes.length())notes=oldNotes;
   long size=lastAssetSize;
   if(size<=0&&tag.equals(p.getString("upd_ver","")))size=p.getLong("upd_size",0);
   e.putString("upd_ver",tag).putString("upd_notes",notes)
    .putString("upd_url",validUrl(url)?url:fallbackUrl(tag))
    .putLong("upd_size",size);
  }else e.putString("upd_ver","");
  e.putLong("upd_checked",System.currentTimeMillis())
   .remove("upd_snooze_ver").remove("upd_snooze_until").apply();
  return newer;}
 public static void check(Context ctx,Cb cb){
  synchronized(pendingCbs){
   if(cb!=null)pendingCbs.add(cb);
   if(checking)return; // coalesce: one network check, all callbacks
   checking=true;}
  new Thread(()->{boolean newer=false;String tag="",notes="",url="";
   boolean error=false;
   try{String[]r=fetchLatest();tag=r[0];notes=r[1];
    url=validUrl(r[2])?r[2]:fallbackUrl(tag);
    newer=storeLatest(ctx,tag,notes,url);
    if(newer)notifyOnce(ctx,tag);
   }catch(Exception e){error=true;} // offline/rate-limit: silent for auto
   java.util.List<Cb> cbs;
   synchronized(pendingCbs){cbs=new java.util.ArrayList<>(pendingCbs);
    pendingCbs.clear();checking=false;}
   final boolean fNewer=newer,fError=error;
   final String fTag=tag,fNotes=notes,fUrl=url;
   for(Cb c:cbs)if(ctx instanceof Activity)
    ((Activity)ctx).runOnUiThread(()->{
     if(((Activity)ctx).isFinishing()||((Activity)ctx).isDestroyed())return;
     c.done(fNewer,fError?"__error__":fTag,fNotes,fUrl);});
  }).start();}
 static void notifyOnce(Context ctx,String ver){
  SharedPreferences p=ctx.getSharedPreferences("w",0);
  if(!p.getBoolean("notif",true))return; // toggle off: popup only
  if(ver.equals(p.getString("notified","")))return;
  if(Build.VERSION.SDK_INT>=33&&ctx.checkSelfPermission(
    Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return;
  NotificationManager nm=(NotificationManager)ctx.getSystemService(Context.NOTIFICATION_SERVICE);
  if(nm==null)return;
  if(Build.VERSION.SDK_INT>=26)nm.createNotificationChannel(
   new NotificationChannel("upd","Update",NotificationManager.IMPORTANCE_DEFAULT));
  Intent i=new Intent(ctx,MainActivity.class);i.putExtra("open_update",true);
  i.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
  PendingIntent pi=PendingIntent.getActivity(ctx,7,i,
   PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
  Notification n=new Notification.Builder(ctx,"upd")
   .setSmallIcon(R.mipmap.ic_launcher).setContentTitle("My Weather App update")
   .setContentText("Version "+ver+" এসেছে — দেখতে চাপুন")
   .setContentIntent(pi).setAutoCancel(true).build();
  try{nm.notify(88,n);
   if(Build.VERSION.SDK_INT<33||ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED)
    p.edit().putString("notified",ver).apply();}
  catch(Exception ignored){}}
 public static boolean backgroundWanted(Context ctx){
  SharedPreferences p=ctx.getSharedPreferences("w",0);
  if(!p.getBoolean("notif",true))return p.getBoolean("autoupd",true);
  return p.getBoolean("autoupd",true)||p.getBoolean("alert_quake",true)
   ||p.getBoolean("alert_bdcyclone",true)||p.getBoolean("alert_bdflood",true)
   ||p.getBoolean("alert_bdweather",true)||p.getBoolean("alert_bdother",true)
   ||p.getBoolean("alert_rain",true)||p.getBoolean("alert_storm",true)
   ||p.getBoolean("alert_lightning",true)||p.getBoolean("alert_heat",true)
   ||p.getBoolean("alert_cold",true)||p.getBoolean("alert_fog",true);}
 public static void schedule(Context ctx){
  AlarmManager am=(AlarmManager)ctx.getSystemService(Context.ALARM_SERVICE);
  if(am==null)return;
  if(!backgroundWanted(ctx)){
   Intent ci=new Intent(ctx,UpdateReceiver.class);
   PendingIntent cpi=PendingIntent.getBroadcast(ctx,9,ci,
    PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
   am.cancel(cpi);return;}
  Intent i=new Intent(ctx,UpdateReceiver.class);
  PendingIntent pi=PendingIntent.getBroadcast(ctx,9,i,
   PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
  // Inexact repeating = background best effort (Android may defer it).
  am.setInexactRepeating(AlarmManager.RTC_WAKEUP,
   System.currentTimeMillis()+900000,900000,pi);}
 static int dp(Activity a,int v){return (int)(v*a.getResources().getDisplayMetrics().density);}
 /** Fully opaque solid dialog card (never see-through). */
 static AlertDialog opaqueDialog(Activity act,String title,LinearLayout body){
  String th=act.getSharedPreferences("w",0).getString("theme","Dark");
  boolean sysDark=(act.getResources().getConfiguration().uiMode&32)!=0;
  boolean light="Light".equals(th)||("System".equals(th)&&!sysDark);
  GradientDrawable bg=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
   light?new int[]{0xFFFFFFFF,0xFFEFF8FF}:new int[]{0xFF0B2E4A,0xFF063B3A});
  bg.setCornerRadius(dp(act,26));
  bg.setStroke(dp(act,1),light?0xFFB9D9EA:0xFF1E5B73);
  LinearLayout box=new LinearLayout(act);box.setOrientation(LinearLayout.VERTICAL);
  box.setBackground(bg);box.setElevation(dp(act,16));
  box.setPadding(dp(act,18),dp(act,16),dp(act,18),dp(act,16));
  TextView t=new TextView(act);t.setText(title);t.setTextSize(17);
  t.setTypeface(Typeface.DEFAULT_BOLD);
  t.setTextColor(light?0xFF0B2B3D:0xFFFFFFFF);box.addView(t);
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
  lp.setMargins(0,dp(act,10),0,0);box.addView(body,lp);
  AlertDialog d=new AlertDialog.Builder(act).setView(box).create();
  if(d.getWindow()!=null){
   d.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
   d.getWindow().setDimAmount(0.72f);}
  d.show();return d;}
 static int dialogText(Activity act){
  String th=act.getSharedPreferences("w",0).getString("theme","Dark");
  boolean sysDark=(act.getResources().getConfiguration().uiMode&32)!=0;
  boolean light="Light".equals(th)||("System".equals(th)&&!sysDark);
  return light?0xFF0B2B3D:0xFFFFFFFF;}
 static Button solidBtn(Activity act,String s){
  Button b=new Button(act);b.setText(s);b.setAllCaps(false);b.setTextSize(14);
  b.setTypeface(Typeface.DEFAULT_BOLD);b.setTextColor(0xFFFFFFFF);
  GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
   new int[]{0xFF0EA5E9,0xFF14B8A6});
  g.setCornerRadius(dp(act,16));b.setBackground(g);
  b.setPadding(dp(act,14),dp(act,9),dp(act,14),dp(act,9));return b;}
 static void downloadError(Activity act,String ver){
  if(act.isFinishing()||act.isDestroyed())return;
  LinearLayout body=new LinearLayout(act);body.setOrientation(LinearLayout.VERTICAL);
  TextView msg=new TextView(act);
  msg.setText("Update download/install যাচাই হয়নি। Internet দেখে আবার চেষ্টা করুন, অথবা Browser থেকে সরাসরি download করুন।");
  msg.setTextSize(14);msg.setTextColor(dialogText(act));body.addView(msg);
  final AlertDialog[] holder=new AlertDialog[1];
  Button browser=solidBtn(act,"🌐 Browser-এ download করুন");
  browser.setOnClickListener(v->{if(holder[0]!=null)holder[0].dismiss();
   try{act.startActivity(new Intent(Intent.ACTION_VIEW,
    Uri.parse(validVer(ver)?fallbackUrl(ver)
     :"https://github.com/"+REPO+"/releases/latest")));}
   catch(Exception e){Toast.makeText(act,"Browser পাওয়া যায়নি",Toast.LENGTH_SHORT).show();}});
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
  lp.setMargins(0,dp(act,12),0,dp(act,4));body.addView(browser,lp);
  Button ok=solidBtn(act,"OK");
  ok.setOnClickListener(v->{if(holder[0]!=null)holder[0].dismiss();});
  body.addView(ok,new LinearLayout.LayoutParams(-1,-2));
  holder[0]=opaqueDialog(act,"Update হয়নি",body);}
 public static void downloadInstall(Activity act,String url){downloadInstall(act,url,"");}
 public static void downloadInstall(Activity act,String url,String ver){
  final String furl=validUrl(url)?url:(validVer(ver)?fallbackUrl(ver):"");
  if(furl.isEmpty()){downloadError(act,ver);return;}
  if(downloading)return;
  if(Build.VERSION.SDK_INT>=26&&!act.getPackageManager().canRequestPackageInstalls()){
   act.getSharedPreferences("w",0).edit().putString("pending_install_ver",ver)
    .putString("pending_install_url",furl).apply();
   Toast.makeText(act,"Install-এর অনুমতি দিন — ফিরে এলেই Update download শুরু হবে",Toast.LENGTH_LONG).show();
   try{act.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
    Uri.parse("package:"+act.getPackageName())));}catch(Exception ignored){}
   return;}
  LinearLayout body=new LinearLayout(act);body.setOrientation(LinearLayout.VERTICAL);
  TextView msg=new TextView(act);msg.setText("Update download হচ্ছে… 0%");
  msg.setTextSize(14);msg.setTextColor(dialogText(act));msg.setGravity(Gravity.CENTER);
  body.addView(msg);
  ProgressBar pb=new ProgressBar(act,null,android.R.attr.progressBarStyleHorizontal);
  pb.setMax(100);
  LinearLayout.LayoutParams plp=new LinearLayout.LayoutParams(-1,dp(act,10));
  plp.setMargins(0,dp(act,12),0,dp(act,12));body.addView(pb,plp);
  final boolean[] cancelled={false};
  final AlertDialog[] holder=new AlertDialog[1];
  Button cancel=solidBtn(act,"বাতিল করুন");
  cancel.setOnClickListener(v->{cancelled[0]=true;
   if(holder[0]!=null)holder[0].dismiss();});
  body.addView(cancel,new LinearLayout.LayoutParams(-1,-2));
  holder[0]=opaqueDialog(act,"⬇️ Update download",body);
  holder[0].setCancelable(false);
  downloading=true;
  new Thread(()->{File f=new File(act.getCacheDir(),"update.apk");
   SharedPreferences prefs=act.getSharedPreferences("w",0);
   boolean complete=false;
   try{
    // A partial file is only ever resumed for the exact same
    // version+URL it was started for; anything else is deleted so
    // two versions can never be spliced into one corrupt APK.
    if(!furl.equals(prefs.getString("dl_url",""))
      ||!ver.equals(prefs.getString("dl_ver",""))){
     if(f.exists())f.delete();
     prefs.edit().putString("dl_url",furl).putString("dl_ver",ver).apply();}
    long expected=ver.equals(prefs.getString("upd_ver",""))
     ?prefs.getLong("upd_size",0):0;
    long got=0,total=0;
    for(int attempt=0;attempt<2;attempt++){
     long have=f.exists()?f.length():0;
     if(expected>0&&have>expected){f.delete();have=0;}
     HttpURLConnection c=(HttpURLConnection)new URL(furl).openConnection();
     c.setInstanceFollowRedirects(true);c.setConnectTimeout(15000);
     c.setReadTimeout(30000);c.setRequestProperty("User-Agent","MyWeatherApp");
     if(have>0)c.setRequestProperty("Range","bytes="+have+"-");
     int code=c.getResponseCode();
     if(code==416&&have>0){ // partial no longer resumable: start fresh once
      c.disconnect();f.delete();continue;}
     boolean append=have>0&&code==206;
     if(code!=200&&code!=206)throw new IOException("HTTP "+code);
     total=c.getContentLengthLong()+(append?have:0);
     if(expected>0)total=expected;
     InputStream in=c.getInputStream();
     FileOutputStream out=new FileOutputStream(f,append);
     byte[]buf=new byte[16384];int n;got=append?have:0;
     try{while((n=in.read(buf))>0){
       if(cancelled[0])return; // partial kept, bound to this version
       out.write(buf,0,n);got+=n;
       if(total>0){int pct=(int)Math.min(100,got*100/total);
        act.runOnUiThread(()->{if(act.isFinishing()||act.isDestroyed())return;
         pb.setProgress(pct);msg.setText("Update download হচ্ছে… "+pct+"%");});}}
     }finally{out.close();in.close();c.disconnect();}
     break;}
    complete=true;
    // Validation: complete size, APK (zip) magic, same package,
    // newer versionName AND versionCode, exact signing certificate.
    if(got<100000||(total>0&&got!=total))throw new IOException("incomplete");
    FileInputStream fis=new FileInputStream(f);
    int m1=fis.read(),m2=fis.read();fis.close();
    if(m1!='P'||m2!='K')throw new IOException("not apk");
    if(expected>0&&f.length()!=expected)throw new IOException("size mismatch");
    java.security.MessageDigest md=java.security.MessageDigest.getInstance("SHA-256");
    try(FileInputStream hf=new FileInputStream(f)){byte[]hb=new byte[16384];int hn;
     while((hn=hf.read(hb))>0)md.update(hb,0,hn);}
    StringBuilder hex=new StringBuilder();
    for(byte bb:md.digest())hex.append(String.format("%02x",bb));
    prefs.edit().putString("upd_sha256",hex.toString()).apply();
    int sigFlags=Build.VERSION.SDK_INT>=28
     ?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
    PackageInfo ai=act.getPackageManager().getPackageArchiveInfo(f.getAbsolutePath(),sigFlags);
    PackageInfo mine=act.getPackageManager().getPackageInfo(act.getPackageName(),sigFlags);
    long aiCode=ai==null?0:(Build.VERSION.SDK_INT>=28?ai.getLongVersionCode():ai.versionCode);
    long myCode=Build.VERSION.SDK_INT>=28?mine.getLongVersionCode():mine.versionCode;
    if(ai==null||!act.getPackageName().equals(ai.packageName)
      ||ai.versionName==null||cmp(ai.versionName,cur(act))<=0||aiCode<=myCode)
     throw new IOException("package/version mismatch");
    java.util.Set<String> aSigs=new java.util.HashSet<>(),mSigs=new java.util.HashSet<>();
    if(Build.VERSION.SDK_INT>=28){
     if(ai.signingInfo!=null)for(android.content.pm.Signature sg:ai.signingInfo.getApkContentsSigners())aSigs.add(sg.toCharsString());
     if(mine.signingInfo!=null)for(android.content.pm.Signature sg:mine.signingInfo.getApkContentsSigners())mSigs.add(sg.toCharsString());
    }else{
     if(ai.signatures!=null)for(android.content.pm.Signature sg:ai.signatures)aSigs.add(sg.toCharsString());
     if(mine.signatures!=null)for(android.content.pm.Signature sg:mine.signatures)mSigs.add(sg.toCharsString());}
    if(aSigs.isEmpty()||!aSigs.equals(mSigs))
     throw new IOException("signature mismatch");
    act.runOnUiThread(()->{if(holder[0]!=null)holder[0].dismiss();
     if(act.isFinishing()||act.isDestroyed())return;
     Intent i=new Intent(Intent.ACTION_VIEW);
     i.setDataAndType(ShareProvider.uriFor(act,f),
      "application/vnd.android.package-archive");
     i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_ACTIVITY_NEW_TASK);
     act.startActivity(i);});
   }catch(Exception e){
    // A fully downloaded file that failed validation is deleted so
    // retry starts clean; a mid-download network drop keeps the
    // bound partial for resume.
    if(complete){if(f.exists())f.delete();
     prefs.edit().remove("dl_url").remove("dl_ver").apply();}
    if(!cancelled[0])act.runOnUiThread(()->{
     if(holder[0]!=null)holder[0].dismiss();downloadError(act,ver);});
   }finally{downloading=false;}
  }).start();}
}
