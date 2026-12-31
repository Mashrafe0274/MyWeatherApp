package com.mashrafe.myweatherapp;
import android.app.*;import android.content.*;import android.content.pm.PackageInfo;import android.net.Uri;import android.os.Build;
import org.json.*;import java.io.*;import java.net.*;import java.util.Base64;
public class UpdateChecker{
 public static final String REPO="Mashrafe0274/MyWeatherApp";
 public interface Cb{void done(boolean newer,String ver,String notes,String url);}
 public static String cur(Context c){try{return c.getPackageManager().getPackageInfo(c.getPackageName(),0).versionName;}catch(Exception e){return "1.0";}}
 static String norm(String a){return a==null?"":a.trim().replaceFirst("^[vV]","");} static int cmp(String a,String b){String[]x=norm(a).split("[^0-9]+"),y=norm(b).split("[^0-9]+");for(int i=0;i<Math.max(x.length,y.length);i++){int u=i<x.length?num(x[i]):0,v=i<y.length?num(y[i]):0;if(u!=v)return u-v;}return 0;}
 static int num(String s){try{return Integer.parseInt(s.replaceAll("[^0-9].*",""));}catch(Exception e){return 0;}}
 public static String http(String u)throws Exception{HttpURLConnection c=(HttpURLConnection)new URL(u).openConnection();c.setConnectTimeout(12000);c.setReadTimeout(15000);c.setRequestProperty("User-Agent","MyWeatherApp");c.setRequestProperty("Accept","application/vnd.github+json");c.setUseCaches(false);c.setRequestProperty("Cache-Control","no-cache");c.setRequestProperty("Pragma","no-cache");if(c.getResponseCode()!=200)throw new IOException("HTTP "+c.getResponseCode());BufferedReader r=new BufferedReader(new InputStreamReader(c.getInputStream(),"UTF-8"));StringBuilder b=new StringBuilder();String l;while((l=r.readLine())!=null)b.append(l);return b.toString();}
 public static String decode(String body){try{java.util.regex.Matcher m=java.util.regex.Pattern.compile("MSC1:([A-Za-z0-9+/=\\s]+?)(?:-->|$)").matcher(body==null?"":body);if(m.find())return new String(Base64.getDecoder().decode(m.group(1).replaceAll("\\s+","")),"UTF-8");}catch(Exception ignored){}return "নতুন version এসেছে।";}
 public static String[] fetchLatest()throws Exception{
  try{JSONObject o=new JSONObject(http("https://api.github.com/repos/"+REPO+"/releases/latest"));String tag=norm(o.optString("tag_name"));String url="";JSONArray a=o.optJSONArray("assets");if(a!=null)for(int i=0;i<a.length();i++){JSONObject s=a.getJSONObject(i);if(s.optString("name").endsWith(".apk"))url=s.optString("browser_download_url");}
   if(!tag.isEmpty())return new String[]{tag,decode(o.optString("body")),url.isEmpty()?"https://github.com/"+REPO+"/releases/download/v"+tag+"/MyWeatherApp.apk":url};}catch(Exception ignored){}
  // Fallback when GitHub API is rate-limited/blocked: releases/latest redirects to .../releases/tag/vX.Y
  HttpURLConnection c=(HttpURLConnection)new URL("https://github.com/"+REPO+"/releases/latest").openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(12000);c.setReadTimeout(15000);c.setRequestProperty("User-Agent","MyWeatherApp");
  String loc=c.getHeaderField("Location");if(loc==null)throw new IOException("no redirect");
  java.util.regex.Matcher m=java.util.regex.Pattern.compile("/releases/tag/v?([0-9]+(?:\\.[0-9]+)*)").matcher(loc);if(!m.find())throw new IOException("bad redirect "+loc);
  String tag=m.group(1);return new String[]{tag,"নতুন version এসেছে।","https://github.com/"+REPO+"/releases/download/v"+tag+"/MyWeatherApp.apk"};}
 public static void check(Context ctx,Cb cb){new Thread(()->{try{String[]r=fetchLatest();String tag=r[0],notes=r[1],url=r[2];
  boolean newer=cmp(tag,cur(ctx))>0;final String furl=url;
  ctx.getSharedPreferences("w",0).edit().putString("upd_ver",newer?tag:"").putString("upd_notes",notes).putString("upd_url",url).apply();
  if(newer)notifyOnce(ctx,tag);
  ((Activity)ctx).runOnUiThread(()->cb.done(newer,tag,notes,furl));
 }catch(Exception e){if(ctx instanceof Activity)((Activity)ctx).runOnUiThread(()->cb.done(false,"","",""));}}).start();}
 static void notifyOnce(Context ctx,String ver){SharedPreferences p=ctx.getSharedPreferences("w",0);if(ver.equals(p.getString("notified","")))return;
  NotificationManager nm=(NotificationManager)ctx.getSystemService(Context.NOTIFICATION_SERVICE);
  if(Build.VERSION.SDK_INT>=26)nm.createNotificationChannel(new NotificationChannel("upd","Update",NotificationManager.IMPORTANCE_DEFAULT));
  Intent i=new Intent(ctx,MainActivity.class);i.putExtra("open_update",true);i.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
  PendingIntent pi=PendingIntent.getActivity(ctx,7,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
  Notification n=new Notification.Builder(ctx,"upd").setSmallIcon(R.mipmap.ic_launcher).setContentTitle("My Weather App update").setContentText("Version "+ver+" এসেছে").setContentIntent(pi).setAutoCancel(true).build();
  try{nm.notify(88,n);p.edit().putString("notified",ver).apply();}catch(Exception ignored){}}
 public static void schedule(Context ctx){AlarmManager am=(AlarmManager)ctx.getSystemService(Context.ALARM_SERVICE);Intent i=new Intent(ctx,UpdateReceiver.class);PendingIntent pi=PendingIntent.getBroadcast(ctx,9,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);am.setInexactRepeating(AlarmManager.RTC_WAKEUP,System.currentTimeMillis()+900000,900000,pi);}
 public static void downloadInstall(Activity act,String url){ProgressDialog d=new ProgressDialog(act);d.setMessage("Update download হচ্ছে…");d.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);d.setCancelable(false);d.show();
  new Thread(()->{try{HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();c.setInstanceFollowRedirects(true);int total=c.getContentLength();File f=new File(act.getCacheDir(),"update.apk");InputStream in=c.getInputStream();FileOutputStream out=new FileOutputStream(f);byte[]buf=new byte[8192];int n,got=0;while((n=in.read(buf))>0){out.write(buf,0,n);got+=n;int g=got;act.runOnUiThread(()->{if(total>0){d.setMax(100);d.setProgress(g*100/total);}});}out.close();in.close();
   act.runOnUiThread(()->{d.dismiss();Intent i=new Intent(Intent.ACTION_VIEW);i.setDataAndType(ShareProvider.uriFor(act,f),"application/vnd.android.package-archive");i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_ACTIVITY_NEW_TASK);act.startActivity(i);});
  }catch(Exception e){act.runOnUiThread(()->{d.dismiss();new AlertDialog.Builder(act).setTitle("Update").setMessage("Download হয়নি। Internet দেখে আবার চেষ্টা করুন।").setPositiveButton("OK",null).show();});}}).start();}
}
