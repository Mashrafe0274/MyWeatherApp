package com.mashrafe.myweatherapp;
import android.Manifest;import android.app.*;import android.content.*;import android.content.pm.PackageInfo;import android.content.pm.PackageManager;import android.graphics.Typeface;import android.graphics.drawable.GradientDrawable;import android.net.Uri;import android.os.Build;import android.provider.Settings;import android.view.Gravity;import android.widget.*;
import org.json.*;import java.io.*;import java.net.*;import java.util.Base64;
public class UpdateChecker{
 public static final String REPO="Mashrafe0274/MyWeatherApp";
 public interface Cb{void done(boolean newer,String ver,String notes,String url);}
 public static volatile long lastAssetSize=0;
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
    &&url.getPath().endsWith(".apk");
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
  return "১. নতুন version এসেছে।";}
 public static String[] fetchLatest()throws Exception{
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
  String tag=m.group(1);String notes="১. নতুন version এসেছে।";
  // Best effort: the encoded notes may also be present in the tag page.
  try{String decoded=decode(http("https://github.com/"+REPO+"/releases/tag/v"+tag));
   if(decoded.length()>notes.length())notes=decoded;}catch(Exception ignored){}
  return new String[]{tag,notes,fallbackUrl(tag)};}
 public static void check(Context ctx,Cb cb){
  new Thread(()->{try{String[]r=fetchLatest();
   String tag=r[0],notes=r[1],url=validUrl(r[2])?r[2]:fallbackUrl(tag);
   boolean newer=validVer(tag)&&cmp(tag,cur(ctx))>0;
   ctx.getSharedPreferences("w",0).edit()
    .putString("upd_ver",newer?tag:"").putString("upd_notes",notes)
    .putString("upd_url",url).putLong("upd_checked",System.currentTimeMillis())
    .putLong("upd_size",lastAssetSize).apply();
   if(newer)notifyOnce(ctx,tag);
   if(cb!=null&&ctx instanceof Activity)
    ((Activity)ctx).runOnUiThread(()->cb.done(newer,tag,notes,url));
  }catch(Exception e){
   if(cb!=null&&ctx instanceof Activity)
    ((Activity)ctx).runOnUiThread(()->cb.done(false,"__error__","",""));}}).start();}
 static void notifyOnce(Context ctx,String ver){
  SharedPreferences p=ctx.getSharedPreferences("w",0);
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
  if(Build.VERSION.SDK_INT>=26&&!act.getPackageManager().canRequestPackageInstalls()){
   act.getSharedPreferences("w",0).edit().putString("pending_install_ver",ver)
    .putString("pending_install_url",furl).apply();
   Toast.makeText(act,"Install-এর অনুমতি দিন — ফিরে এলেই Update আবার দেখাবে",Toast.LENGTH_LONG).show();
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
  new Thread(()->{File f=new File(act.getCacheDir(),"update.apk");
   try{long have=f.exists()?f.length():0;
    HttpURLConnection c=(HttpURLConnection)new URL(furl).openConnection();
    c.setInstanceFollowRedirects(true);c.setConnectTimeout(15000);
    c.setReadTimeout(30000);c.setRequestProperty("User-Agent","MyWeatherApp");
    if(have>0)c.setRequestProperty("Range","bytes="+have+"-");
    int code=c.getResponseCode();
    boolean append=have>0&&code==206;
    if(code!=200&&code!=206)throw new IOException("HTTP "+code);
    long total=c.getContentLengthLong()+(append?have:0);
    long expected=act.getSharedPreferences("w",0).getLong("upd_size",0);
    if(expected>0)total=expected;
    InputStream in=c.getInputStream();
    FileOutputStream out=new FileOutputStream(f,append);
    byte[]buf=new byte[16384];int n;long got=append?have:0;
    while((n=in.read(buf))>0){
     if(cancelled[0]){out.close();in.close();c.disconnect();return;} // partial kept for resume
     out.write(buf,0,n);got+=n;
     if(total>0){int pct=(int)Math.min(100,got*100/total);
      act.runOnUiThread(()->{pb.setProgress(pct);
       msg.setText("Update download হচ্ছে… "+pct+"%");});}}
    out.close();in.close();c.disconnect();
    // Validation: complete size, APK (zip) magic, same package, newer.
    if(got<100000||(total>0&&got!=total))throw new IOException("incomplete");
    FileInputStream fis=new FileInputStream(f);
    int m1=fis.read(),m2=fis.read();fis.close();
    if(m1!='P'||m2!='K')throw new IOException("not apk");
    long expectedSize=act.getSharedPreferences("w",0).getLong("upd_size",0);
    if(expectedSize>0&&f.length()!=expectedSize)throw new IOException("size mismatch");
    // SHA-256 of the downloaded file (recorded for integrity).
    java.security.MessageDigest md=java.security.MessageDigest.getInstance("SHA-256");
    try(FileInputStream hf=new FileInputStream(f)){byte[]hb=new byte[16384];int hn;
     while((hn=hf.read(hb))>0)md.update(hb,0,hn);}
    StringBuilder hex=new StringBuilder();
    for(byte bb:md.digest())hex.append(String.format("%02x",bb));
    act.getSharedPreferences("w",0).edit().putString("upd_sha256",hex.toString()).apply();
    int sigFlags=Build.VERSION.SDK_INT>=28
     ?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
    PackageInfo ai=act.getPackageManager().getPackageArchiveInfo(f.getAbsolutePath(),sigFlags);
    if(ai==null||!act.getPackageName().equals(ai.packageName)
      ||ai.versionName==null||cmp(ai.versionName,cur(act))<=0)
     throw new IOException("package/version mismatch");
    // Signing certificate must match the installed app exactly.
    PackageInfo mine=act.getPackageManager().getPackageInfo(act.getPackageName(),sigFlags);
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
     Intent i=new Intent(Intent.ACTION_VIEW);
     i.setDataAndType(ShareProvider.uriFor(act,f),
      "application/vnd.android.package-archive");
     i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_ACTIVITY_NEW_TASK);
     act.startActivity(i);});
   }catch(Exception e){/* partial file kept so retry can resume */
    if(!cancelled[0])act.runOnUiThread(()->{
     if(holder[0]!=null)holder[0].dismiss();downloadError(act,ver);});}
  }).start();}
}
