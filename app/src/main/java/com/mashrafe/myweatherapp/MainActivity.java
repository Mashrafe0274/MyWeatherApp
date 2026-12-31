package com.mashrafe.myweatherapp;
import android.Manifest;import android.app.*;import android.content.*;import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.*;import android.graphics.drawable.GradientDrawable;import android.location.*;
import android.net.Uri;import android.os.*;import android.text.*;import android.view.*;import android.widget.*;import android.window.*;
import org.json.*;import java.net.URLEncoder;import java.text.SimpleDateFormat;import java.util.*;

/** My Weather App — illustrated Canvas hero, glass cards and a floating
 *  pill bottom nav. Data: Open-Meteo / USGS. Back follows the literal
 *  visit history; exit only from Home with empty history. */
public class MainActivity extends Activity{
 SharedPreferences p; LinearLayout root,content; int page=0;
 // Literal visit history: every real page change (tabs, menu, search,
 // tiles, Places select -> Home, Developer/Settings) pushes the page left,
 // Home included. No cap, no de-duplication: Back pops the exact previous
 // page. Re-tapping the current page is not a change, so it pushes nothing.
 ArrayDeque<Integer> backStack=new ArrayDeque<>();
 boolean splashShowing=false; Handler splashH; Runnable splashRun;
 int BG1,BG2,BG3,CARD,CARD2,STROKE,TEXT,MUTED,ACCENT,ACCENT2,GOLD; boolean fahrenheit,isLight;
 JSONObject weather,quake,yearQuake; volatile boolean fetching=false,refreshing=false,pendingRefresh=false;
 volatile boolean yearLoading=false; boolean yearError=false,yearMoreError=false;
 int yearGen=0,yearTotal=-1,yearNextOffset=1; final java.util.HashSet<String> yearIds=new java.util.HashSet<>();
 // Race guards: only the newest fetch/search generation may apply results.
 volatile int fetchGen=0,searchGen=0; double fetchLat=999,fetchLon=999;
 boolean gpsActive=false; LocationListener gpsListener=null; Handler gpsH=new Handler(Looper.getMainLooper()); Runnable gpsTimeout=null;
 boolean pendingUpdatePopup=false; String updateShownVer=""; long lastUpdateCheck=0;
 TextView refreshBtn,placeView; String place="Dhaka"; double lat=23.8103,lon=90.4125; long fetchedAt=0; boolean offline=false;
 Handler autoH=new Handler(Looper.getMainLooper());
 Runnable autoRun=new Runnable(){public void run(){fetchAll(true,false);autoUpdateCheck(false);autoH.postDelayed(this,15*60*1000);}};
 String[] tabIcons={"🏠","📅","⚠️","📍","⚙️"};
 String[] tabNames={"Home","Forecast","Disaster","Places","Settings"};

 int dp(int v){return (int)(v*getResources().getDisplayMetrics().density);}
 void theme(){String t=p.getString("theme","Dark");boolean sysDark=(getResources().getConfiguration().uiMode&32)!=0;
  isLight=t.equals("Light")||(t.equals("System")&&!sysDark);
  if(isLight){BG1=0xFF9FD8F5;BG2=0xFFDFF3FF;BG3=0xFFFFEFC4;CARD=0xC7FFFFFF;CARD2=0x8CFFFFFF;STROKE=0x66FFFFFF;TEXT=0xFF0B2B3D;MUTED=0xFF46687C;}
  else if(t.equals("Mid")){BG1=0xFF083344;BG2=0xFF0B5563;BG3=0xFF128091;CARD=0x33FFFFFF;CARD2=0x22FFFFFF;STROKE=0x4DFFFFFF;TEXT=0xFFFFFFFF;MUTED=0xFFC9E6EC;}
  else{BG1=0xFF04182E;BG2=0xFF093354;BG3=0xFF0A5F66;CARD=0x2BFFFFFF;CARD2=0x1CFFFFFF;STROKE=0x42FFFFFF;TEXT=0xFFFFFFFF;MUTED=0xFFBFD9E8;}
  ACCENT=0xFF0EA5E9;ACCENT2=0xFF14B8A6;GOLD=0xFFF5B921;}
 int shade(int c,float f){return Color.rgb(Math.min(255,(int)(Color.red(c)*f)),Math.min(255,(int)(Color.green(c)*f)),Math.min(255,(int)(Color.blue(c)*f)));}
 GradientDrawable grad(int c1,int c2,int r){GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{c1,c2});g.setCornerRadius(dp(r));return g;}
 GradientDrawable glass(int r){GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{CARD,CARD2});g.setCornerRadius(dp(r));g.setStroke(dp(1),STROKE);return g;}
 GradientDrawable ovalGrad(int c){GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{shade(c,1.25f),shade(c,0.78f)});g.setShape(GradientDrawable.OVAL);return g;}
 TextView tv(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(Typeface.DEFAULT_BOLD);t.setLineSpacing(0,1.18f);return t;}
 LinearLayout card(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);l.setBackground(glass(24));l.setElevation(dp(6));l.setPadding(dp(16),dp(14),dp(16),dp(14));
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(dp(14),dp(7),dp(14),dp(7));l.setLayoutParams(lp);return l;}
 TextView iconCircle(String emoji,int color,int size){TextView t=tv(emoji,size*42/100,0xFFFFFFFF,false);t.setGravity(Gravity.CENTER);t.setBackground(ovalGrad(color));t.setElevation(dp(3));
  t.setLayoutParams(new LinearLayout.LayoutParams(dp(size),dp(size)));return t;}
 LinearLayout sectionHead(String emoji,int color,String title,String sub){LinearLayout h=new LinearLayout(this);h.setOrientation(LinearLayout.HORIZONTAL);h.setGravity(Gravity.CENTER_VERTICAL);
  h.addView(iconCircle(emoji,color,42));
  LinearLayout tt=new LinearLayout(this);tt.setOrientation(LinearLayout.VERTICAL);tt.setPadding(dp(11),0,0,0);
  tt.addView(tv(title,17,TEXT,true));if(sub!=null&&!sub.isEmpty())tt.addView(tv(sub,12,MUTED,false));
  h.addView(tt,new LinearLayout.LayoutParams(0,-2,1));return h;}
 /** Icon-circle row: emoji in a coloured circle, title + subtitle, optional right view. */
 LinearLayout row(String emoji,int color,String title,String sub,View right,View.OnClickListener click){
  LinearLayout r=new LinearLayout(this);r.setOrientation(LinearLayout.HORIZONTAL);r.setGravity(Gravity.CENTER_VERTICAL);
  r.setBackground(glass(18));r.setPadding(dp(11),dp(10),dp(11),dp(10));
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(4),0,dp(4));r.setLayoutParams(lp);
  r.addView(iconCircle(emoji,color,42));
  LinearLayout tt=new LinearLayout(this);tt.setOrientation(LinearLayout.VERTICAL);tt.setPadding(dp(11),0,dp(6),0);
  tt.addView(tv(title,15,TEXT,true));if(sub!=null&&!sub.isEmpty())tt.addView(tv(sub,12,MUTED,false));
  r.addView(tt,new LinearLayout.LayoutParams(0,-2,1));
  if(right!=null)r.addView(right);
  if(click!=null){r.setClickable(true);r.setOnClickListener(click);}
  return r;}
 TextView chevron(){return tv("›",22,MUTED,true);}
 TextView chip(String s,int bgc,int fg){TextView t=tv(s,12,fg,true);t.setBackground(grad(bgc,shade(bgc,0.8f),20));t.setPadding(dp(10),dp(5),dp(10),dp(5));return t;}
 Button btn(String s,boolean gold){Button b=new Button(this);b.setText(s);b.setTextSize(14);b.setAllCaps(false);b.setTypeface(Typeface.DEFAULT_BOLD);
  b.setTextColor(gold?0xFF2A1A00:0xFFFFFFFF);b.setBackground(gold?grad(0xFFFFC94D,0xFFF59E0B,16):grad(ACCENT,ACCENT2,16));
  b.setPadding(dp(14),dp(9),dp(14),dp(9));b.setElevation(dp(4));return b;}
 void addBtn(LinearLayout parent,String s,boolean gold,View.OnClickListener c){Button b=btn(s,gold);b.setOnClickListener(c);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(5),0,dp(5));parent.addView(b,lp);}
 EditText input(String hint){EditText et=new EditText(this);et.setHint(hint);et.setTextColor(TEXT);et.setHintTextColor(MUTED);et.setTextSize(15);
  et.setBackground(glass(16));et.setPadding(dp(14),dp(11),dp(14),dp(11));et.setSingleLine(true);
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(8),0,dp(4));et.setLayoutParams(lp);return et;}
 Switch styledSwitch(boolean checked,CompoundButton.OnCheckedChangeListener l){Switch sw=new Switch(this);sw.setChecked(checked);
  sw.setThumbTintList(ColorStateList.valueOf(0xFFFFFFFF));
  sw.setTrackTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{ACCENT2,0x66808080}));
  sw.setOnCheckedChangeListener(l);return sw;}
 String temp(double c){if(Double.isNaN(c))return "—";return fahrenheit?Math.round(c*9/5+32)+"°F":Math.round(c)+"°C";}
 String condIcon(int code){if(code==0)return "☀️";if(code<=2)return "🌤️";if(code==3)return "☁️";if(code==45||code==48)return "🌫️";if(code>=51&&code<=57)return "🌦️";if(code>=61&&code<=67)return "🌧️";if(code>=71&&code<=77)return "❄️";if(code>=80&&code<=82)return "🌧️";if(code>=95)return "⛈️";return "🌡️";}
 String condText(int code){if(code==0)return "পরিষ্কার আকাশ";if(code<=2)return "আংশিক মেঘলা";if(code==3)return "মেঘলা";if(code==45||code==48)return "কুয়াশা";if(code>=51&&code<=57)return "হালকা বৃষ্টি";if(code>=61&&code<=67)return "বৃষ্টি";if(code>=71&&code<=77)return "তুষার";if(code>=80&&code<=82)return "ভারী বৃষ্টি";if(code>=95)return "বজ্রসহ বৃষ্টি";return "আবহাওয়া";}
 String cond(int code){return condIcon(code)+" "+condText(code);}
 String windDir(double d){String[]s={"উত্তর","উত্তর-পূর্ব","পূর্ব","দক্ষিণ-পূর্ব","দক্ষিণ","দক্ষিণ-পশ্চিম","পশ্চিম","উত্তর-পশ্চিম"};return s[((int)Math.round(d/45)%8+8)%8];}
 String moon(){double age=((System.currentTimeMillis()/86400000.0)-10962.0)%29.53;if(age<0)age+=29.53;
  if(age<1.8)return "🌑 অমাবস্যা";if(age<7.4)return "🌒 বাঁকা চাঁদ";if(age<9.2)return "🌓 অর্ধচাঁদ";if(age<14.8)return "🌔 বাড়ন্ত চাঁদ";if(age<16.6)return "🌕 পূর্ণিমা";if(age<22.1)return "🌖 কমন্ত চাঁদ";if(age<23.9)return "🌗 অর্ধচাঁদ";return "🌘 বাঁকা চাঁদ";}

 // --- Safe parsing helpers: incomplete/corrupt JSON or prefs never crash.
 static double safeD(String s,double def){try{double v=Double.parseDouble(s);return Double.isNaN(v)||Double.isInfinite(v)?def:v;}catch(Exception e){return def;}}
 static boolean validCoords(double la,double lo){return !Double.isNaN(la)&&!Double.isNaN(lo)&&la>=-90&&la<=90&&lo>=-180&&lo<=180;}
 static JSONArray arr(JSONObject o,String k){return o==null?null:o.optJSONArray(k);}
 static double arrD(JSONArray a,int i){return a==null||i<0||i>=a.length()||a.isNull(i)?Double.NaN:a.optDouble(i,Double.NaN);}
 static int arrI(JSONArray a,int i){double v=arrD(a,i);return Double.isNaN(v)?0:(int)Math.round(v);}
 static String arrS(JSONArray a,int i){return a==null||i<0||i>=a.length()||a.isNull(i)?"":a.optString(i,"");}
 /** Parse "name|lat|lon" from the END so names containing '|' survive;
  *  returns null for corrupt entries instead of crashing. */
 static Object[] parsePlaceEntry(String s){if(s==null)return null;
  int j=s.lastIndexOf('|');if(j<=0)return null;int i=s.lastIndexOf('|',j-1);if(i<0)return null;
  String name=s.substring(0,i).trim();double la=safeD(s.substring(i+1,j),999),lo=safeD(s.substring(j+1),999);
  if(name.isEmpty()||!validCoords(la,lo))return null;return new Object[]{name,la,lo};}
 String cacheKey(double la,double lo){return String.format(Locale.ENGLISH,"cache_%.4f_%.4f",la,lo);}
 /** Cache is bound to its place: only that place's own saved weather loads. */
 JSONObject loadCache(double la,double lo){try{String c=p.getString(cacheKey(la,lo),"");
   if(c.isEmpty())return null;JSONObject w=new JSONObject(c);
   return w.optJSONObject("current")==null?null:w;}catch(Exception e){return null;}}
 TimeZone placeTz(){String tz=weather==null?"":weather.optString("timezone","");
  if(!tz.isEmpty()){TimeZone z=TimeZone.getTimeZone(tz);
   if(z!=null&&(z.getID().equals(tz)||tz.equals("UTC")))return z;}
  if(weather!=null&&weather.has("utc_offset_seconds")){int off=weather.optInt("utc_offset_seconds",0);
   int sign=off<0?-1:1;off=Math.abs(off);
   return TimeZone.getTimeZone(String.format(Locale.ENGLISH,"GMT%c%02d:%02d",sign<0?'-':'+',off/3600,(off%3600)/60));}
  return TimeZone.getDefault();}

 protected void onCreate(Bundle b){super.onCreate(b);p=getSharedPreferences("w",0);theme();
  // Predictive Back (Android 13+): the system gesture/button no longer
  // reaches the deprecated onBackPressed() on its own, so register the
  // callback explicitly and route it to the same literal-stack logic.
  if(Build.VERSION.SDK_INT>=33)getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
   OnBackInvokedDispatcher.PRIORITY_DEFAULT,this::onBackPressed);
  place=p.getString("place","Dhaka");lat=safeD(p.getString("lat","23.8103"),23.8103);lon=safeD(p.getString("lon","90.4125"),90.4125);
  if(!validCoords(lat,lon)){lat=23.8103;lon=90.4125;place="Dhaka";}
  if(getIntent()!=null&&getIntent().getBooleanExtra("open_disaster",false))page=2;
  fahrenheit=p.getBoolean("fahrenheit",false);
  if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},3);
  UpdateChecker.schedule(this);splash();
  p.edit().remove("cache").remove("cacheAt").apply(); // old unbound cache dropped
  weather=loadCache(lat,lon);
  if(weather!=null){fetchedAt=p.getLong(cacheKey(lat,lon)+"_at",0);offline=true;}
  fetchAll();
  // Update popup immediately (queued only until the splash ends) +
  // notification from the checker; no manual refresh needed.
  if(getIntent()!=null&&getIntent().getBooleanExtra("open_update",false))showUpdate(true);
  else autoUpdateCheck(true);
 }
 protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);
  if(i.getBooleanExtra("open_disaster",false)&&!splashShowing)goPage(2);
  if(i.getBooleanExtra("open_update",false))showUpdate(true);}
 /** Automatic update info: check on open/resume and every 15 minutes
  *  while open (throttled), popup + notification as soon as found. */
 void autoUpdateCheck(boolean force){
  if(!p.getBoolean("autoupd",true))return;
  String stored=p.getString("upd_ver","");
  if(!stored.isEmpty()&&UpdateChecker.cmp(stored,UpdateChecker.cur(this))>0
    &&!stored.equals(updateShownVer))showUpdate();
  long now=System.currentTimeMillis();
  if(!force&&now-lastUpdateCheck<15*60*1000)return;
  lastUpdateCheck=now;
  UpdateChecker.check(this,(n,v,notes,url)->{if(n)showUpdate();});}
 /** Auto update: on open/resume if data is older than 5 minutes, then every
  *  15 minutes while the app stays open — no manual Refresh needed. */
 protected void onResume(){super.onResume();
  if(!fetching&&System.currentTimeMillis()-fetchedAt>5*60*1000)fetchAll(true,false);
  autoUpdateCheck(false);
  autoH.removeCallbacks(autoRun);autoH.postDelayed(autoRun,15*60*1000);}
 protected void onPause(){autoH.removeCallbacks(autoRun);super.onPause();}
 protected void onDestroy(){stopGps();super.onDestroy();}
 /** The ONLY page-change path. Every transition in the app (bottom tabs,
  *  menu, feature search, quick tiles, alert banner, Places/GPS select to
  *  Home, menu Developer Info to Settings) goes through here, so the page
  *  being left is always pushed first. Same-page taps/refreshes and
  *  in-place showMain() re-renders (theme/unit/favourite changes) are not
  *  transitions and push nothing. */
 void goPage(int idx){if(idx!=page){backStack.push(page);page=idx;}showMain();}
 /** Back, literal stack: splash Back just finishes the splash (never
  *  exits); otherwise pop the exact previous page; history empty on a
  *  non-Home page goes straight Home; exit only when history is empty
  *  AND the current page is Home. Dialogs dismiss themselves first. */
 public void onBackPressed(){
  if(splashShowing){finishSplash();return;}
  if(!backStack.isEmpty()){page=backStack.pop();showMain();}
  else if(page!=0){page=0;showMain();}
  else super.onBackPressed();}
 /** End the splash exactly once, cancelling its timer so it can never
  *  re-render over a page the user has already navigated to. */
 void finishSplash(){if(!splashShowing)return;splashShowing=false;
  if(splashH!=null&&splashRun!=null)splashH.removeCallbacks(splashRun);
  showMain();
  if(pendingUpdatePopup){pendingUpdatePopup=false;showUpdate(true);}}

 /** Rich gradient sky behind everything, with soft glowing orbs. */
 class BgView extends View{BgView(Context c){super(c);}
  protected void onDraw(Canvas cv){super.onDraw(cv);float W=getWidth(),H=getHeight();
   Paint pnt=new Paint();pnt.setShader(new LinearGradient(0,0,W,H,new int[]{BG1,BG2,BG3},new float[]{0f,0.55f,1f},Shader.TileMode.CLAMP));
   cv.drawRect(0,0,W,H,pnt);
   Paint orb=new Paint(Paint.ANTI_ALIAS_FLAG);
   orb.setColor(ACCENT);orb.setAlpha(isLight?50:70);cv.drawCircle(W*0.92f,H*0.06f,dp(120),orb);
   orb.setColor(GOLD);orb.setAlpha(isLight?55:45);cv.drawCircle(W*0.05f,H*0.30f,dp(80),orb);
   orb.setColor(ACCENT2);orb.setAlpha(isLight?45:60);cv.drawCircle(W*0.85f,H*0.88f,dp(130),orb);
   orb.setColor(0xFFFFFFFF);orb.setAlpha(isLight?70:26);
   for(int i=0;i<26;i++){float x=(i*137)%Math.max(1,(int)W),y=(i*211)%Math.max(1,(int)(H*0.6f));cv.drawCircle(x,y,dp(1)+(i%3),orb);}}}
 FrameLayout framed(View main){FrameLayout f=new FrameLayout(this);f.addView(new BgView(this),new FrameLayout.LayoutParams(-1,-1));
  f.addView(main,new FrameLayout.LayoutParams(-1,-1));return f;}

 void splash(){splashShowing=true;theme();LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);l.setGravity(Gravity.CENTER);l.setPadding(dp(34),dp(30),dp(34),dp(30));
  FrameLayout ring=new FrameLayout(this);ring.setBackground(ovalGrad(GOLD));ring.setPadding(dp(4),dp(4),dp(4),dp(4));ring.setElevation(dp(10));
  ImageView iv=new ImageView(this);iv.setImageResource(R.mipmap.ic_launcher);iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
  iv.setClipToOutline(true);iv.setOutlineProvider(new ViewOutlineProvider(){public void getOutline(View v,Outline o){o.setOval(0,0,v.getWidth(),v.getHeight());}});
  ring.addView(iv,new FrameLayout.LayoutParams(dp(112),dp(112)));
  l.addView(ring,new LinearLayout.LayoutParams(dp(120),dp(120)));
  TextView t=tv("My Weather App",30,TEXT,true);t.setGravity(Gravity.CENTER);t.setPadding(0,dp(16),0,0);l.addView(t);
  TextView s=tv("Welcome • আবহাওয়া, Alert ও দুর্যোগের তথ্য",15,MUTED,false);s.setGravity(Gravity.CENTER);s.setPadding(0,dp(4),0,0);l.addView(s);
  HeroView hero=new HeroView(this,2,true);hero.setElevation(dp(8));
  LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,dp(150));hp.setMargins(0,dp(22),0,0);l.addView(hero,hp);
  ProgressBar pb=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);pb.setMax(100);
  pb.setProgressTintList(ColorStateList.valueOf(GOLD));pb.setProgressBackgroundTintList(ColorStateList.valueOf(STROKE));
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(8));lp.setMargins(0,dp(24),0,0);l.addView(pb,lp);
  setContentView(framed(l));splashH=new Handler(Looper.getMainLooper());long start=System.currentTimeMillis();
  splashRun=new Runnable(){public void run(){int pr=(int)Math.min(100,(System.currentTimeMillis()-start)/40);pb.setProgress(pr);if(pr<100)splashH.postDelayed(this,50);else finishSplash();}};
  splashH.post(splashRun);l.setOnClickListener(v->finishSplash());}

 void showMain(){theme();root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
  // glass top bar
  LinearLayout top=new LinearLayout(this);top.setOrientation(LinearLayout.HORIZONTAL);top.setGravity(Gravity.CENTER_VERTICAL);
  top.setBackground(glass(22));top.setElevation(dp(6));top.setPadding(dp(10),dp(8),dp(10),dp(8));
  LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(-1,-2);tp.setMargins(dp(14),dp(12),dp(14),dp(2));top.setLayoutParams(tp);
  TextView menu=iconCircle("☰",ACCENT,42);menu.setTextColor(0xFFFFFFFF);menu.setClickable(true);menu.setOnClickListener(v->menuDialog());top.addView(menu);
  ImageView iv=new ImageView(this);iv.setImageResource(R.mipmap.ic_launcher);
  LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(dp(42),dp(42));ip.setMargins(dp(9),0,0,0);top.addView(iv,ip);
  LinearLayout tt=new LinearLayout(this);tt.setOrientation(LinearLayout.VERTICAL);tt.setPadding(dp(9),0,0,0);
  TextView ttl=tv("My Weather App",18,TEXT,true);ttl.setSingleLine(true);tt.addView(ttl);placeView=tv("📍 "+place,12,MUTED,false);TextView plc=placeView;plc.setSingleLine(true);plc.setEllipsize(TextUtils.TruncateAt.END);tt.addView(plc);top.addView(tt,new LinearLayout.LayoutParams(0,-2,1));
  refreshBtn=iconCircle(refreshing?"⏳":"↻",ACCENT2,42);refreshBtn.setClickable(true);refreshBtn.setOnClickListener(v->manualRefresh());top.addView(refreshBtn);
  root.addView(top);
  ScrollView sv=new ScrollView(this);sv.setVerticalScrollBarEnabled(false);
  content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(0,dp(6),0,dp(18));sv.addView(content);
  root.addView(sv,new LinearLayout.LayoutParams(-1,0,1));
  // floating premium bottom nav
  LinearLayout nav=new LinearLayout(this);nav.setOrientation(LinearLayout.HORIZONTAL);nav.setGravity(Gravity.CENTER_VERTICAL);
  nav.setBackground(glass(28));nav.setElevation(dp(12));nav.setPadding(dp(6),dp(6),dp(6),dp(6));
  LinearLayout.LayoutParams np=new LinearLayout.LayoutParams(-1,-2);np.setMargins(dp(14),dp(2),dp(14),dp(12));nav.setLayoutParams(np);
  for(int i=0;i<tabNames.length;i++){final int idx=i;boolean sel=page==i;
   LinearLayout item=new LinearLayout(this);item.setOrientation(LinearLayout.VERTICAL);item.setGravity(Gravity.CENTER);
   item.setPadding(dp(2),dp(7),dp(2),dp(7));
   if(sel){item.setBackground(grad(ACCENT,ACCENT2,22));item.setElevation(dp(6));}
   TextView ic=tv(tabIcons[i],19,sel?0xFFFFFFFF:TEXT,false);ic.setGravity(Gravity.CENTER);item.addView(ic);
   TextView lb=tv(tabNames[i],11,sel?0xFFFFFFFF:MUTED,sel);lb.setGravity(Gravity.CENTER);item.addView(lb);
   item.setClickable(true);item.setOnClickListener(v->goPage(idx));
   nav.addView(item,new LinearLayout.LayoutParams(0,-2,1));}
  root.addView(nav);setContentView(framed(root));render();}

 /** Styled dialog: fully OPAQUE solid card so text never overlaps the page behind. */
 GradientDrawable solidDialogBg(){GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
   isLight?new int[]{0xFFFFFFFF,0xFFEFF8FF}:new int[]{0xFF0B2E4A,0xFF063B3A});
  g.setCornerRadius(dp(26));g.setStroke(dp(1),isLight?0xFFB9D9EA:0xFF1E5B73);return g;}
 AlertDialog styledDialog(String emoji,int color,String title,View body){
  LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);
  box.setBackground(solidDialogBg());box.setElevation(dp(16));box.setPadding(dp(16),dp(14),dp(16),dp(14));
  box.addView(sectionHead(emoji,color,title,""));
  ScrollView sv=new ScrollView(this);sv.setVerticalScrollBarEnabled(false);sv.addView(body);
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(8),0,0);box.addView(sv,lp);
  AlertDialog d=new AlertDialog.Builder(this).setView(box).create();
  if(d.getWindow()!=null){d.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
   d.getWindow().setDimAmount(0.72f);}
  d.show();return d;}
 void menuDialog(){LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
  Object[][] items={{"🏠",0xFF0EA5E9,"Home","এখনকার আবহাওয়া ও Alert",0},
   {"📅",0xFF8B5CF6,"Forecast","২৪ ঘণ্টা ও ৭ দিনের পূর্বাভাস",1},
   {"⚠️",0xFFEF4444,"Disaster / Earthquake","ভূমিকম্প ও নিরাপত্তা Guide",2},
   {"📍",0xFF14B8A6,"Places / GPS","জায়গা search, GPS, favourite",3},
   {"🔔",0xFFF59E0B,"Alert Settings","কোন Alert আসবে ঠিক করুন",5},
   {"⭐",0xFFF5B921,"সব Feature","App-এ যা যা আছে",-1},
   {"⚙️",0xFF64748B,"Settings","একক, Theme, Notification",4},
   {"👨‍💻",0xFFEC4899,"Developer Info","Developer ও অন্য App",6}};
  final AlertDialog[] holder=new AlertDialog[1];
  for(Object[]x:items){int act=(Integer)x[4];
   body.addView(row((String)x[0],(Integer)x[1],(String)x[2],(String)x[3],chevron(),v->{
    if(holder[0]!=null)holder[0].dismiss();
    if(act<0)allFeatures();else goPage(act);}));}
  Button close=btn("বন্ধ করুন",false);close.setOnClickListener(v->{if(holder[0]!=null)holder[0].dismiss();});
  LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.setMargins(0,dp(8),0,0);body.addView(close,cp);
  holder[0]=styledDialog("☰",ACCENT,"Menu — সব Feature",body);}
 void tiles(){LinearLayout l=card();l.addView(sectionHead("⚡",GOLD,"Quick Menu","এক চাপে যেকোনো পেজে যান"));
  Object[][] t={{"📅",0xFF8B5CF6,"Forecast",1},{"⚠️",0xFFEF4444,"Disaster",2},{"📍",0xFF14B8A6,"Places",3},{"⚙️",0xFF64748B,"Settings",4}};
  LinearLayout rowL=new LinearLayout(this);rowL.setOrientation(LinearLayout.HORIZONTAL);
  LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.setMargins(0,dp(10),0,0);rowL.setLayoutParams(rp);
  for(Object[]x:t){int idx=(Integer)x[3];
   LinearLayout tile=new LinearLayout(this);tile.setOrientation(LinearLayout.VERTICAL);tile.setGravity(Gravity.CENTER);
   tile.setBackground(glass(20));tile.setPadding(dp(4),dp(12),dp(4),dp(12));tile.setElevation(dp(3));
   tile.addView(iconCircle((String)x[0],(Integer)x[1],46));
   TextView lb=tv((String)x[2],13,TEXT,true);lb.setGravity(Gravity.CENTER);lb.setPadding(0,dp(6),0,0);tile.addView(lb);
   tile.setClickable(true);tile.setOnClickListener(v->goPage(idx));
   LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(dp(3),0,dp(3),0);rowL.addView(tile,lp);}
  l.addView(rowL);content.addView(l);}
 void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
 void render(){if(content==null)return;content.removeAllViews();
  if(page==0)home();else if(page==1)forecast();else if(page==2)disaster();
  else if(page==3)places();else if(page==5)alertPage();else if(page==7)yearQuakesPage();
  else if(page==6)developer();else settings();}
 /** Menu Alert opens this page directly (not Home scroll). */
 void alertPage(){LinearLayout head=new LinearLayout(this);head.setOrientation(LinearLayout.HORIZONTAL);head.setGravity(Gravity.CENTER_VERTICAL);
  head.setBackground(grad(0xFFB45309,0xFFDC2626,24));head.setElevation(dp(8));head.setPadding(dp(14),dp(14),dp(14),dp(14));
  LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,-2);hp.setMargins(dp(14),dp(7),dp(14),dp(7));head.setLayoutParams(hp);
  head.addView(iconCircle("🔔",0xFF7C2D12,52));
  LinearLayout ht=new LinearLayout(this);ht.setOrientation(LinearLayout.VERTICAL);ht.setPadding(dp(12),0,0,0);
  ht.addView(tv("Alert Settings",19,0xFFFFFFFF,true));
  ht.addView(tv("যে Alert চান শুধু সেটাই চালু রাখুন। তথ্য auto update হলেই যাচাই হবে — manual refresh লাগবে না।",12,0xFFFFE4E6,false));
  head.addView(ht,new LinearLayout.LayoutParams(0,-2,1));content.addView(head);
  JSONObject c=cur();String alert=c==null?null:alertText(c);
  if(alert!=null){LinearLayout a=card();a.addView(row("⚠️",0xFFDC2626,"এখনকার Alert — "+place,alert,null,null));content.addView(a);}
  alertToggles();}
 JSONObject cur(){return weather==null?null:weather.optJSONObject("current");}

 void home(){JSONObject c=cur();
  // illustrated hero with live weather drawn on Canvas
  FrameLayout hero=new FrameLayout(this);hero.setElevation(dp(10));
  LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,dp(308));hp.setMargins(dp(14),dp(7),dp(14),dp(7));hero.setLayoutParams(hp);
  int code=c==null?2:c.optInt("weather_code");boolean day=c==null||c.optInt("is_day",1)==1;
  hero.addView(new HeroView(this,code,day),new FrameLayout.LayoutParams(-1,-1));
  LinearLayout ov=new LinearLayout(this);ov.setOrientation(LinearLayout.VERTICAL);ov.setPadding(dp(20),dp(16),dp(20),dp(16));
  LinearLayout topRow=new LinearLayout(this);topRow.setOrientation(LinearLayout.HORIZONTAL);topRow.setGravity(Gravity.CENTER_VERTICAL);
  topRow.addView(chip("📍 "+place,0x66000000,0xFFFFFFFF));
  View sp=new View(this);topRow.addView(sp,new LinearLayout.LayoutParams(0,1,1));
  SimpleDateFormat dateFmt=new SimpleDateFormat("EEE dd MMM",Locale.ENGLISH);
  dateFmt.setTimeZone(placeTz()); // date of the selected place, not the phone
  topRow.addView(chip(dateFmt.format(new Date()),0x66000000,0xFFFFFFFF));
  ov.addView(topRow);
  if(c==null){TextView big=tv("আবহাওয়া\nলোড হচ্ছে…",34,0xFFFFFFFF,true);big.setPadding(0,dp(26),0,0);ov.addView(big);
   ov.addView(tv("Internet থাকলে কিছুক্ষণের মধ্যে আসবে।\nজায়গা বাছতে Places-এ যান।",14,0xFFE0F2FE,false));}
  else{TextView condT=tv(cond(code),17,0xFFFFFFFF,true);condT.setPadding(0,dp(14),0,0);ov.addView(condT);
   TextView big=tv(temp(c.optDouble("temperature_2m")),68,0xFFFFFFFF,true);big.setIncludeFontPadding(false);ov.addView(big);
   ov.addView(tv("অনুভূত "+temp(c.optDouble("apparent_temperature")),15,0xFFE0F2FE,false));
   View sp2=new View(this);ov.addView(sp2,new LinearLayout.LayoutParams(-1,0,1));
   LinearLayout chips=new LinearLayout(this);chips.setOrientation(LinearLayout.HORIZONTAL);
   JSONObject d=weather==null?null:weather.optJSONObject("daily");
   JSONArray dMax=arr(d,"temperature_2m_max"),dMin=arr(d,"temperature_2m_min"),dRain=arr(d,"precipitation_probability_max");
   if(!Double.isNaN(arrD(dMax,0)))chips.addView(chip("🔺 "+temp(arrD(dMax,0)),0x66000000,0xFFFFFFFF));
   if(!Double.isNaN(arrD(dMin,0))){TextView lo=chip("🔻 "+temp(arrD(dMin,0)),0x66000000,0xFFFFFFFF);
    LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.setMargins(dp(6),0,0,0);chips.addView(lo,lp);}
   if(!Double.isNaN(arrD(dRain,0))){TextView rn=chip("🌧️ বৃষ্টি "+arrI(dRain,0)+"%",0x66000000,0xFFFFFFFF);
    LinearLayout.LayoutParams lp2=new LinearLayout.LayoutParams(-2,-2);lp2.setMargins(dp(6),0,0,0);chips.addView(rn,lp2);}
   ov.addView(chips);
   TextView upd=tv(refreshing?"↻ Update হচ্ছে… নতুন তথ্য আসছে":offline?"⚠️ Offline — শেষ save করা তথ্য ("+fmtTime(fetchedAt)+")":"🕐 Updated: "+fmtTime(fetchedAt),12,refreshing?0xFFA7F3D0:offline?0xFFFFE082:0xFFE0F2FE,true);
   upd.setPadding(0,dp(8),0,0);ov.addView(upd);}
  hero.addView(ov,new FrameLayout.LayoutParams(-1,-1));
  content.addView(hero);tiles();
  int bdq=bdQuakeCount();
  if(bdq>0){LinearLayout bb=new LinearLayout(this);bb.setOrientation(LinearLayout.HORIZONTAL);bb.setGravity(Gravity.CENTER_VERTICAL);
   bb.setBackground(grad(0xFF006A4E,0xFFB91C1C,24));bb.setElevation(dp(10));bb.setPadding(dp(14),dp(12),dp(14),dp(12));
   LinearLayout.LayoutParams blp=new LinearLayout.LayoutParams(-1,-2);blp.setMargins(dp(14),dp(7),dp(14),dp(7));bb.setLayoutParams(blp);
   bb.addView(iconCircle("🇧🇩",0xFF7F1D1D,50));
   LinearLayout bt=new LinearLayout(this);bt.setOrientation(LinearLayout.VERTICAL);bt.setPadding(dp(11),0,0,0);
   bt.addView(tv("বাংলাদেশে ভূমিকম্প",17,0xFFFFFFFF,true)); // single flag (icon)
   bt.addView(tv("শেষ ২৪ ঘণ্টায় "+bdq+"টি — দেখতে চাপুন",13,0xFFFFE4E6,false));
   bb.addView(bt,new LinearLayout.LayoutParams(0,-2,1));bb.addView(chevron());
   bb.setClickable(true);bb.setOnClickListener(v->goPage(2));content.addView(bb);}
  if(c!=null){String alert=alertText(c);if(alert!=null){
   LinearLayout a=new LinearLayout(this);a.setOrientation(LinearLayout.HORIZONTAL);a.setGravity(Gravity.CENTER_VERTICAL);
   a.setBackground(grad(0xFFDC2626,0xFFF97316,24));a.setElevation(dp(8));a.setPadding(dp(14),dp(12),dp(14),dp(12));
   LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(dp(14),dp(7),dp(14),dp(7));a.setLayoutParams(lp);
   a.addView(iconCircle("⚠️",0xFF7C2D12,46));
   LinearLayout tt=new LinearLayout(this);tt.setOrientation(LinearLayout.VERTICAL);tt.setPadding(dp(11),0,0,0);
   tt.addView(tv("Alert",16,0xFFFFFFFF,true));tt.addView(tv(alert,14,0xFFFFFFFF,false));
   a.addView(tt,new LinearLayout.LayoutParams(0,-2,1));content.addView(a);}}
  // feature search
  LinearLayout sc=card();sc.addView(sectionHead("🔎",0xFF8B5CF6,"Feature খুঁজুন","নাম লিখলেই shortcut আসবে"));
  EditText et=input("যেমন: earthquake, forecast, alert");sc.addView(et);
  LinearLayout res=new LinearLayout(this);res.setOrientation(LinearLayout.VERTICAL);sc.addView(res);
  Object[][] feats={{"📅",0xFF8B5CF6,"Forecast","২৪ ঘণ্টা ও ৭ দিন",1},{"⚠️",0xFFEF4444,"Disaster / Earthquake","ভূমিকম্প ও Guide",2},
   {"📍",0xFF14B8A6,"Places / GPS","জায়গা বাছুন",3},{"⚙️",0xFF64748B,"Settings","Theme ও একক",4},
   {"🌡️",0xFFF97316,"Details","বাতাস, আর্দ্রতা, UV",0},{"🔔",0xFFF59E0B,"Alert","বৃষ্টি, ঝড়, বজ্রপাত",5},
   {"👨‍💻",0xFFEC4899,"Developer Info","Developer ও অন্য App",6}};
  et.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int b,int c){}public void onTextChanged(CharSequence s,int a,int b,int c){res.removeAllViews();String q=s.toString().toLowerCase().trim();if(q.isEmpty())return;for(Object[]f:feats)if(((String)f[2]).toLowerCase().contains(q))res.addView(row((String)f[0],(Integer)f[1],(String)f[2],(String)f[3],chevron(),v->goPage((Integer)f[4])));}public void afterTextChanged(Editable s){}});
  content.addView(sc);
  details();alertToggles();}
 String alertText(JSONObject c){return alertText(c,weather);}
 String alertText(JSONObject c,JSONObject w){int code=c.optInt("weather_code");double t=c.optDouble("temperature_2m"),wind=c.optDouble("wind_speed_10m"),g=c.optDouble("wind_gusts_10m");
  if(code>=95)return "বজ্রপাতসহ বৃষ্টি হচ্ছে। খোলা জায়গা ও গাছের নিচে থাকবেন না।";
  if(wind>=50||g>=70)return "প্রবল বাতাস/ঝড়ের ঝুঁকি। বাইরে সাবধানে চলুন।";
  if(t>=38)return "তাপপ্রবাহের ঝুঁকি। পানি পান করুন, রোদ এড়িয়ে চলুন।";
  if(t<=10)return "শৈত্যপ্রবাহের ঝুঁকি। গরম কাপড় পরুন।";
  if(code==45||code==48)return "ঘন কুয়াশা। রাস্তায় ধীরে চলুন।";
  JSONObject d=w==null?null:w.optJSONObject("daily");
  if(arrD(arr(d,"precipitation_probability_max"),0)>=80)return "আজ ভারী বৃষ্টির সম্ভাবনা বেশি। ছাতা সঙ্গে রাখুন।";
  return null;}
 LinearLayout metricTile(String emoji,int color,String label,String value){
  LinearLayout t=new LinearLayout(this);t.setOrientation(LinearLayout.VERTICAL);t.setBackground(glass(20));t.setPadding(dp(12),dp(11),dp(12),dp(11));t.setElevation(dp(3));
  LinearLayout h=new LinearLayout(this);h.setOrientation(LinearLayout.HORIZONTAL);h.setGravity(Gravity.CENTER_VERTICAL);
  h.addView(iconCircle(emoji,color,38));
  TextView lb=tv(label,12,MUTED,true);lb.setPadding(dp(8),0,0,0);h.addView(lb);t.addView(h);
  TextView v=tv(value,16,TEXT,true);v.setPadding(0,dp(7),0,0);t.addView(v);return t;}
 void details(){JSONObject c=cur();if(c==null)return;LinearLayout l=card();
  l.addView(sectionHead("🌡️",0xFFF97316,"Details","এখনকার সব তথ্য এক নজরে"));
  JSONObject d=weather.optJSONObject("daily");
  String sunrise="—",sunset="—",uv="—";
  if(!arrS(arr(d,"sunrise"),0).isEmpty())sunrise=timeOnly(arrS(arr(d,"sunrise"),0));
  if(!arrS(arr(d,"sunset"),0).isEmpty())sunset=timeOnly(arrS(arr(d,"sunset"),0));
  if(!Double.isNaN(arrD(arr(d,"uv_index_max"),0)))uv=""+Math.round(arrD(arr(d,"uv_index_max"),0));
  Object[][] tiles={
   {"💨",0xFF0EA5E9,"বাতাস (গড় গতি)",Math.round(c.optDouble("wind_speed_10m"))+" km/h"},
   {"🧭",0xFF14B8A6,"বাতাসের দিক",windDir(c.optDouble("wind_direction_10m"))},
   {"🌬️",0xFF0891B2,"ঝোড়ো হাওয়া (Gust)",Math.round(c.optDouble("wind_gusts_10m"))+" km/h"},
   {"💧",0xFF2563EB,"আর্দ্রতা",c.optInt("relative_humidity_2m")+"%"},
   {"🌧️",0xFF0284C7,"বৃষ্টি এখন",c.optDouble("precipitation")+" mm"},
   {"🌡️",0xFF7C3AED,"বায়ুচাপ",Math.round(c.optDouble("pressure_msl"))+" hPa"},
   {"☁️",0xFF64748B,"মেঘ",c.optInt("cloud_cover")+"%"},
   {"☀️",0xFFF59E0B,"UV Index (সর্বোচ্চ)",uv},
   {"🌅",0xFFF97316,"সূর্যোদয়",sunrise},
   {"🌇",0xFFEC4899,"সূর্যাস্ত",sunset},
   {"🌙",0xFF6366F1,"চাঁদ",moon()},
   {"📍",0xFF059669,"অবস্থান",String.format(Locale.ENGLISH,"%.3f, %.3f",lat,lon)},
   {"🌡️",0xFFEF4444,"অনুভূত তাপমাত্রা",temp(c.optDouble("apparent_temperature"))}};
  for(int i=0;i<tiles.length;i+=2){LinearLayout r=new LinearLayout(this);r.setOrientation(LinearLayout.HORIZONTAL);
   LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.setMargins(0,dp(8),0,0);r.setLayoutParams(rp);
   for(int j=i;j<Math.min(i+2,tiles.length);j++){Object[]x=tiles[j];
    LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(j==i?0:dp(4),0,j==i?dp(4):0,0);
    r.addView(metricTile((String)x[0],(Integer)x[1],(String)x[2],(String)x[3]),lp);}
   l.addView(r);}
  content.addView(l);}
 String fmtTime(long t){return t<=0?"—":new SimpleDateFormat("h:mm a",Locale.ENGLISH).format(new Date(t));}
 String timeOnly(String s){try{int i=s.indexOf('T');String t=i>=0?s.substring(i+1):s;String[]a=t.split(":");int h=Integer.parseInt(a[0]),m=Integer.parseInt(a[1].substring(0,2));String ap=h>=12?"pm":"am";int h12=h%12;if(h12==0)h12=12;return h12+":"+String.format(Locale.ENGLISH,"%02d",m)+" "+ap;}catch(Exception e){return s;}}
 void alertToggles(){LinearLayout l=card();l.addView(sectionHead("🔔",0xFFF59E0B,"Alert চালু/বন্ধ","যে Alert চান শুধু সেটাই রাখুন"));
  Object[][] a={{"rain","🌧️",0xFF0284C7,"বৃষ্টি","ভারী বৃষ্টির সম্ভাবনা হলে"},
   {"storm","🌪️",0xFF7C3AED,"ঝড়","প্রবল বাতাস হলে"},
   {"lightning","⚡",0xFFF59E0B,"বজ্রপাত","বজ্রসহ বৃষ্টি হলে"},
   {"heat","🥵",0xFFEF4444,"তাপপ্রবাহ","তাপমাত্রা খুব বেশি হলে"},
   {"cold","🥶",0xFF38BDF8,"শৈত্যপ্রবাহ","তাপমাত্রা খুব কম হলে"},
   {"fog","🌫️",0xFF64748B,"কুয়াশা","ঘন কুয়াশা হলে"},
   {"quake","🌍",0xFFDC2626,"ভূমিকম্প","কাছে বড় ভূমিকম্প হলে"}};
  for(Object[]x:a){String key=(String)x[0];
   l.addView(switchRow((String)x[1],(Integer)x[2],(String)x[3],(String)x[4],
    p.getBoolean("alert_"+key,true),(v,chk)->p.edit().putBoolean("alert_"+key,chk).apply()));}
  TextView note=tv("Alert আসে app খুললে/refresh হলে তথ্য যাচাই করে। ভূমিকম্প আগে থেকে বলা যায় না; হওয়ার পর তথ্য এলে alert যাবে।",12,MUTED,false);
  note.setPadding(0,dp(8),0,0);l.addView(note);
  content.addView(l);}

 void forecast(){LinearLayout l=card();
  String tzName=weather==null?"":weather.optString("timezone","");
  l.addView(sectionHead("📅",0xFF8B5CF6,"Forecast — "+place,
   "আগামী ২৪ ঘণ্টা • জায়গার সময়"+(tzName.isEmpty()?"":" ("+tzName+")")+" • 🌧️ % = বৃষ্টির সম্ভাবনা"));
  if(weather==null){l.addView(row("⏳",0xFF64748B,"তথ্য লোড হচ্ছে…","Internet থাকলে কিছুক্ষণের মধ্যে আসবে",null,null));content.addView(l);return;}
  JSONObject h=weather.optJSONObject("hourly"),d=weather.optJSONObject("daily");
  JSONArray times=arr(h,"time"),temps=arr(h,"temperature_2m"),
   pp=arr(h,"precipitation_probability"),codes=arr(h,"weather_code");
  if(times!=null&&temps!=null&&times.length()>0&&temps.length()>0){
   // Start at the place's current hour: Open-Meteo current.time is
   // already in the place timezone (timezone=auto); the fallback clock
   // is also converted to the place timezone, never phone time.
   JSONObject cur=weather.optJSONObject("current");
   String now=(cur!=null&&cur.optString("time").length()>=13)?cur.optString("time").substring(0,13):null;
   if(now==null){SimpleDateFormat f=new SimpleDateFormat("yyyy-MM-dd'T'HH",Locale.ENGLISH);
    f.setTimeZone(placeTz());now=f.format(new Date());}
   int start=-1;
   for(int i=0;i<times.length();i++)if(arrS(times,i).startsWith(now)){start=i;break;}
   if(start<0){start=times.length()-1;
    for(int i=0;i<times.length();i++)if(arrS(times,i).compareTo(now)>=0){start=i;break;}}
   int n=Math.min(24,Math.min(times.length(),temps.length())-start);
   if(n>0){
    double[] vals=new double[n];String[] labs=new String[n];
    for(int i=0;i<n;i++){double v=arrD(temps,start+i);
     vals[i]=Double.isNaN(v)?(i>0?vals[i-1]:0):v;
     labs[i]=i==0?"এখন":hourLabel(arrS(times,start+i));}
    LinearLayout graphBox=new LinearLayout(this);graphBox.setOrientation(LinearLayout.VERTICAL);
    graphBox.setBackground(glass(20));graphBox.setPadding(dp(8),dp(8),dp(8),dp(4));
    LinearLayout.LayoutParams gp=new LinearLayout.LayoutParams(-1,-2);gp.setMargins(0,dp(10),0,dp(6));graphBox.setLayoutParams(gp);
    graphBox.addView(new GraphView(this,vals,labs),new LinearLayout.LayoutParams(-1,dp(180)));
    l.addView(graphBox);
    HorizontalScrollView hs=new HorizontalScrollView(this);hs.setHorizontalScrollBarEnabled(false);
    LinearLayout rowL=new LinearLayout(this);rowL.setOrientation(LinearLayout.HORIZONTAL);
    for(int i=0;i<n;i++){
     LinearLayout cell=new LinearLayout(this);cell.setOrientation(LinearLayout.VERTICAL);cell.setGravity(Gravity.CENTER);
     cell.setBackground(i==0?grad(ACCENT,ACCENT2,20):glass(20));cell.setPadding(dp(6),dp(10),dp(6),dp(10));cell.setElevation(dp(3));
     int fg=i==0?0xFFFFFFFF:TEXT,fg2=i==0?0xFFE0F2FE:MUTED;
     TextView t1=tv(i==0?"এখন":timeOnly(arrS(times,start+i)),12,fg2,true);t1.setGravity(Gravity.CENTER);cell.addView(t1);
     TextView ic=tv(Double.isNaN(arrD(codes,start+i))?"🌤️":condIcon(arrI(codes,start+i)),22,fg,false);ic.setGravity(Gravity.CENTER);ic.setPadding(0,dp(4),0,dp(2));cell.addView(ic);
     TextView t2=tv(temp(arrD(temps,start+i)),16,fg,true);t2.setGravity(Gravity.CENTER);cell.addView(t2);
     boolean rainKnown=!Double.isNaN(arrD(pp,start+i));
     int rain=rainKnown?arrI(pp,start+i):0;
     TextView t3=tv(rainKnown?"🌧️ "+rain+"%":"🌧️ —%",15,0xFFFFFFFF,true);t3.setGravity(Gravity.CENTER);
     t3.setBackground(grad(rainKnown&&rain>=50?0xFF0369A1:rainKnown&&rain>=20?0xFF0284C7:0xFF64748B,
      rainKnown&&rain>=50?0xFF0EA5E9:0xFF334155,999));
     t3.setPadding(dp(8),dp(4),dp(8),dp(4));
     LinearLayout.LayoutParams rp2=new LinearLayout.LayoutParams(-2,-2);rp2.setMargins(0,dp(6),0,dp(2));cell.addView(t3,rp2);
     TextView t4=tv(rainKnown?"বৃষ্টির সম্ভাবনা":"বৃষ্টির তথ্য নেই",9,fg2,true);t4.setGravity(Gravity.CENTER);cell.addView(t4);
     LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(dp(84),-2);cp.setMargins(dp(3),dp(4),dp(3),dp(4));rowL.addView(cell,cp);}
    hs.addView(rowL);l.addView(hs);}}
  else l.addView(row("⏳",0xFF64748B,"Hourly তথ্য আসেনি","কিছুক্ষণ পর auto update-এ আসবে",null,null));
  content.addView(l);
  LinearLayout w=card();w.addView(sectionHead("🗓️",0xFF0EA5E9,"৭ দিনের Forecast","প্রতিদিনের সর্বনিম্ন — সর্বোচ্চ • 🌧️ % = বৃষ্টির সম্ভাবনা"));
  JSONArray days=arr(d,"time"),dCode=arr(d,"weather_code"),
   dMin=arr(d,"temperature_2m_min"),dMax=arr(d,"temperature_2m_max"),
   dRain=arr(d,"precipitation_probability_max");
  if(days!=null&&days.length()>0){
   double weekMin=Double.MAX_VALUE,weekMax=-Double.MAX_VALUE;
   for(int i=0;i<days.length();i++){
    if(!Double.isNaN(arrD(dMin,i)))weekMin=Math.min(weekMin,arrD(dMin,i));
    if(!Double.isNaN(arrD(dMax,i)))weekMax=Math.max(weekMax,arrD(dMax,i));}
   if(weekMin==Double.MAX_VALUE){weekMin=0;weekMax=1;}
   for(int i=0;i<days.length();i++){
    int code=arrI(dCode,i);double lo=arrD(dMin,i),hi=arrD(dMax,i);
    LinearLayout r=new LinearLayout(this);r.setOrientation(LinearLayout.HORIZONTAL);r.setGravity(Gravity.CENTER_VERTICAL);
    r.setBackground(i==0?grad(ACCENT,ACCENT2,18):glass(18));r.setPadding(dp(11),dp(10),dp(11),dp(10));
    LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.setMargins(0,dp(4),0,dp(4));r.setLayoutParams(rp);
    int fg=i==0?0xFFFFFFFF:TEXT,fg2=i==0?0xFFE0F2FE:MUTED;
    r.addView(iconCircle(condIcon(code),i==0?0xFF075985:0xFF0EA5E9,42));
    LinearLayout tt=new LinearLayout(this);tt.setOrientation(LinearLayout.VERTICAL);tt.setPadding(dp(10),0,dp(6),0);
    tt.addView(tv(i==0?"আজ":dayName(arrS(days,i)),15,fg,true));
    tt.addView(tv(condText(code)+(Double.isNaN(arrD(dRain,i))?"":" • 🌧️ বৃষ্টি "+arrI(dRain,i)+"%"),12,fg2,false));
    r.addView(tt,new LinearLayout.LayoutParams(0,-2,1.15f));
    r.addView(tv(temp(lo),13,fg2,true));
    TempBar bar=new TempBar(this,weekMin,weekMax,Double.isNaN(lo)?weekMin:lo,Double.isNaN(hi)?weekMax:hi);
    LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(0,dp(8),1f);bp.setMargins(dp(6),0,dp(6),0);r.addView(bar,bp);
    r.addView(tv(temp(hi),14,fg,true));
    w.addView(r);}}
  else w.addView(row("⏳",0xFF64748B,"৭ দিনের তথ্য আসেনি","কিছুক্ষণ পর auto update-এ আসবে",null,null));
  TextView src=tv("Source: Open-Meteo",12,MUTED,false);src.setPadding(0,dp(8),0,0);w.addView(src);content.addView(w);}
 String hourLabel(String iso){try{int h=Integer.parseInt(iso.substring(11,13));
   int h12=h%12;if(h12==0)h12=12;return h12+(h>=12?"pm":"am");}catch(Exception e){return "";}}
 String dayName(String date){try{SimpleDateFormat in=new SimpleDateFormat("yyyy-MM-dd",Locale.ENGLISH);
   in.setTimeZone(TimeZone.getTimeZone("UTC"));Date dt=in.parse(date);
   SimpleDateFormat out=new SimpleDateFormat("EEE dd MMM",Locale.ENGLISH);
   out.setTimeZone(TimeZone.getTimeZone("UTC"));return out.format(dt);}catch(Exception e){return date;}}

 boolean isBD(String placeName,double la,double lo){
  return QuakeAlerts.isBangladesh(placeName,la,lo);}
 int bdQuakeCount(){int n=0;if(quake==null)return 0;JSONArray f=quake.optJSONArray("features");if(f==null)return 0;
  for(int i=0;i<f.length();i++){JSONObject feat=f.optJSONObject(i);if(feat==null)continue;
   JSONObject pr=feat.optJSONObject("properties");
   JSONObject geo=feat.optJSONObject("geometry");
   JSONArray co=geo==null?null:geo.optJSONArray("coordinates");
   if(pr==null||co==null||co.length()<2)continue;
   if(isBD(pr.optString("place"),co.optDouble(1,999),co.optDouble(0,999)))n++;}
  return n;}
 /** Single flag + country name for any country (see QuakeAlerts). */
 String[] countryOf(String placeName,double la,double lo){
  return QuakeAlerts.countryOf(placeName,la,lo);}

 /** One earthquake card: magnitude left, wide text, small flag once
  *  beside the country, distance chip below. False if data invalid. */
 boolean addQuakeCard(LinearLayout parent,JSONObject feat,boolean showYear){
  if(feat==null)return false;
  JSONObject pr=feat.optJSONObject("properties");
  JSONObject geo=feat.optJSONObject("geometry");
  JSONArray co=geo==null?null:geo.optJSONArray("coordinates");
  if(pr==null||co==null||co.length()<2||pr.isNull("mag"))return false;
  double qla=co.optDouble(1,999),qlo=co.optDouble(0,999);
  if(!validCoords(qla,qlo))return false;
  boolean bd=isBD(pr.optString("place"),qla,qlo);
  double mag=pr.optDouble("mag"),dist=haversine(lat,lon,qla,qlo);
  String when=new SimpleDateFormat(showYear?"dd MMM yyyy, h:mm a":"dd MMM, h:mm a",Locale.ENGLISH)
   .format(new Date(pr.optLong("time")));
  int mc=mag>=6?0xFF991B1B:mag>=5?0xFFDC2626:mag>=4?0xFFF97316:0xFF059669;
  LinearLayout r=new LinearLayout(this);r.setOrientation(LinearLayout.HORIZONTAL);r.setGravity(Gravity.CENTER_VERTICAL);
  r.setBackground(bd?grad(0xFF006A4E,0xFF7F1D1D,18):glass(18));if(bd)r.setElevation(dp(8));r.setPadding(dp(11),dp(10),dp(11),dp(10));
  LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.setMargins(0,dp(4),0,dp(4));r.setLayoutParams(rp);
  TextView magT=tv("M"+String.format(Locale.ENGLISH,"%.1f",mag),14,0xFFFFFFFF,true);magT.setGravity(Gravity.CENTER);
  magT.setBackground(ovalGrad(mc));magT.setElevation(dp(3));r.addView(magT,new LinearLayout.LayoutParams(dp(52),dp(52)));
  LinearLayout tt=new LinearLayout(this);tt.setOrientation(LinearLayout.VERTICAL);tt.setPadding(dp(12),0,0,0);
  String[] ctry=countryOf(pr.optString("place"),qla,qlo);
  TextView placeT=tv(pr.optString("place"),bd?15:14,bd?0xFFFFFFFF:TEXT,true);
  placeT.setLineSpacing(0,1.08f);tt.addView(placeT);
  TextView countryT=tv(ctry[0]+" "+ctry[1]+" • "+when,12,bd?0xFFFFE4E6:MUTED,true);
  LinearLayout.LayoutParams countryLp=new LinearLayout.LayoutParams(-2,-2);
  countryLp.setMargins(0,dp(3),0,0);tt.addView(countryT,countryLp);
  TextView distT=chip("📍 "+Math.round(dist)+" km",isLight?0xFFE0F2FE:0xFF164E63,isLight?0xFF075985:0xFFBAE6FD);
  LinearLayout.LayoutParams distLp=new LinearLayout.LayoutParams(-2,-2);
  distLp.setMargins(0,dp(7),0,0);tt.addView(distT,distLp);
  r.addView(tt,new LinearLayout.LayoutParams(0,-2,1));
  parent.addView(r);return true;}
 /** This year's earthquakes (M2.5+, USGS since 1 January), loaded
  *  server-side page by page (100 at a time, newest first). The whole
  *  year is ~30,000 events / >14 MB, which must never be fetched in one
  *  request on mobile data. Loaded pages stay cached in yearQuake. */
 void fetchYearQuakes(){fetchYearPage(true);}
 void fetchYearPage(boolean reset){
  if(yearLoading)return;yearLoading=true;
  if(reset){yearError=false;yearMoreError=false;yearQuake=null;yearTotal=-1;yearNextOffset=1;yearIds.clear();}
  else yearMoreError=false;
  final int gen=++yearGen;final int yr=Calendar.getInstance().get(Calendar.YEAR);
  final int offset=yearNextOffset;
  // Total count in parallel; failure only hides the total, never the list.
  if(reset)new Thread(()->{try{
    String c=UpdateChecker.http("https://earthquake.usgs.gov/fdsnws/event/1/count"
     +"?starttime="+yr+"-01-01&minmagnitude=2.5").trim();
    final int total=Integer.parseInt(c);
    runOnUiThread(()->{if(gen==yearGen&&total>0){yearTotal=total;if(page==7)render();}});
   }catch(Exception ignored){}}).start();
  new Thread(()->{JSONArray pageF=null;
   for(int attempt=0;attempt<2&&pageF==null;attempt++){
    try{String url="https://earthquake.usgs.gov/fdsnws/event/1/query?format=geojson"
      +"&starttime="+yr+"-01-01&minmagnitude=2.5&orderby=time&limit=100&offset="+offset;
     JSONObject q=new JSONObject(UpdateChecker.http(url));
     pageF=q.optJSONArray("features");
    }catch(Exception ignored){pageF=null;
     if(attempt==0)try{Thread.sleep(900);}catch(Exception ignored2){}}}
   final JSONArray got=pageF;
   runOnUiThread(()->{if(gen!=yearGen)return;yearLoading=false;
    if(got==null){if(yearQuake==null)yearError=true;else yearMoreError=true;}
    else{try{
      if(yearQuake==null)yearQuake=new JSONObject().put("features",new JSONArray());
      JSONArray all=yearQuake.optJSONArray("features");
      for(int i=0;i<got.length();i++){JSONObject f=got.optJSONObject(i);if(f==null)continue;
       JSONObject pr=f.optJSONObject("properties");
       String id=f.optString("id");
       if(id.isEmpty()&&pr!=null)id=pr.optLong("time")+"|"+pr.optString("place");
       if(!id.isEmpty()&&!yearIds.add(id))continue; // no duplicates across pages
       all.put(f);}
      yearNextOffset=offset+got.length();
      if(got.length()==0)yearTotal=all.length();
     }catch(Exception e){if(yearQuake==null)yearError=true;else yearMoreError=true;}}
    if(page==7)render();});
  }).start();}
 void yearQuakesPage(){
  int yr=Calendar.getInstance().get(Calendar.YEAR);
  LinearLayout head=new LinearLayout(this);head.setOrientation(LinearLayout.HORIZONTAL);head.setGravity(Gravity.CENTER_VERTICAL);
  head.setBackground(grad(0xFF991B1B,0xFFEA580C,24));head.setElevation(dp(8));head.setPadding(dp(14),dp(14),dp(14),dp(14));
  LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,-2);hp.setMargins(dp(14),dp(7),dp(14),dp(7));head.setLayoutParams(hp);
  head.addView(iconCircle("🌍",0xFF7C2D12,52));
  LinearLayout ht=new LinearLayout(this);ht.setOrientation(LinearLayout.VERTICAL);ht.setPadding(dp(12),0,0,0);
  ht.addView(tv(yr+" সালের সব ভূমিকম্প",19,0xFFFFFFFF,true));
  ht.addView(tv("১ জানুয়ারি থেকে এখন পর্যন্ত • M2.5+ • নতুনটা আগে • Source: USGS",12,0xFFFFE4E6,false));
  head.addView(ht,new LinearLayout.LayoutParams(0,-2,1));content.addView(head);
  LinearLayout q=card();
  addBtn(q,"← ফিরে যান",false,v->onBackPressed());
  if(yearQuake==null&&!yearLoading&&!yearError)fetchYearQuakes();
  if(yearQuake==null&&yearLoading)
   q.addView(row("⏳",0xFF64748B,"এই বছরের তালিকা লোড হচ্ছে…","সবচেয়ে নতুন ১০০টা আগে আনা হচ্ছে",new ProgressBar(this),null));
  else if(yearQuake==null){
   q.addView(row("⚠️",0xFFDC2626,"তালিকা আনা যায়নি","Internet দেখে আবার চেষ্টা করুন",null,null));
   addBtn(q,"↻ আবার চেষ্টা করুন",true,v->{fetchYearQuakes();render();});}
  else{JSONArray f=yearQuake.optJSONArray("features");
   int loaded=f==null?0:f.length();
   q.addView(sectionHead("🌍",0xFFDC2626,
    yearTotal>0?"মোট "+yearTotal+"টা ভূমিকম্প":"এই বছরের ভূমিকম্প",
    "এখন "+loaded+"টা দেখানো হচ্ছে • বাংলাদেশেরটা সবুজ-লাল card-এ আলাদা"));
   int shown=0;
   if(f!=null)for(int i=0;i<f.length();i++)
    if(addQuakeCard(q,f.optJSONObject(i),true))shown++;
   if(shown==0)q.addView(row("✅",0xFF059669,"এই বছর কোনো ভূমিকম্প নেই","M2.5+ ভূমিকম্পের তথ্য নেই",null,null));
   boolean hasMore=yearTotal<0||loaded<yearTotal;
   if(yearLoading)
    q.addView(row("⏳",0xFF64748B,"আরো লোড হচ্ছে…","পরের ১০০টা আনা হচ্ছে",new ProgressBar(this),null));
   else if(yearMoreError){
    q.addView(row("⚠️",0xFFDC2626,"পরের তালিকা আনা যায়নি","আগের "+loaded+"টা ঠিক আছে, আবার চেষ্টা করুন",null,null));
    addBtn(q,"↻ আবার চেষ্টা করুন",true,v->{fetchYearPage(false);render();});}
   else if(hasMore&&loaded>0)
    addBtn(q,"আরো দেখুন"+(yearTotal>loaded?" — বাকি "+(yearTotal-loaded)+"টা":""),true,
     v->{fetchYearPage(false);render();});
   addBtn(q,"↻ নতুন করে লোড করুন",false,v->{fetchYearQuakes();render();});}
  content.addView(q);}
 void disaster(){
  LinearLayout head=new LinearLayout(this);head.setOrientation(LinearLayout.HORIZONTAL);head.setGravity(Gravity.CENTER_VERTICAL);
  head.setBackground(grad(0xFF991B1B,0xFFEA580C,24));head.setElevation(dp(8));head.setPadding(dp(14),dp(14),dp(14),dp(14));
  LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,-2);hp.setMargins(dp(14),dp(7),dp(14),dp(7));head.setLayoutParams(hp);
  head.addView(iconCircle("⚠️",0xFF7C2D12,52));
  LinearLayout ht=new LinearLayout(this);ht.setOrientation(LinearLayout.VERTICAL);ht.setPadding(dp(12),0,0,0);
  ht.addView(tv("প্রাকৃতিক দুর্যোগ",19,0xFFFFFFFF,true));
  ht.addView(tv("Information ও Alert — ভূমিকম্প আগে থেকে নিশ্চিত বলা যায় না। হওয়ার পর USGS তথ্য এলে এখানে magnitude, জায়গা ও দূরত্ব দেখাবে।",12,0xFFFFE4E6,false));
  head.addView(ht,new LinearLayout.LayoutParams(0,-2,1));content.addView(head);
  LinearLayout q=card();q.addView(sectionHead("🌍",0xFFDC2626,"সাম্প্রতিক ভূমিকম্প","শেষ ২৪ ঘণ্টা • প্রথম ১০টা • M2.5+ • Source: USGS"));
  if(quake==null)q.addView(row("⏳",0xFF64748B,"তথ্য লোড হচ্ছে…","Internet না থাকলে পরে আবার চেষ্টা করুন",null,null));
  else{JSONArray f=quake.optJSONArray("features");int shown=0;
   java.util.List<Integer> order=new ArrayList<>();
   if(f!=null){for(int i=0;i<f.length();i++)order.add(i);
    order.sort((a,b)->{boolean ba=quakeIsBD(f.optJSONObject(a)),bb2=quakeIsBD(f.optJSONObject(b));
     return ba==bb2?0:(ba?-1:1);});}
   if(f!=null)for(int oi=0;oi<order.size()&&shown<10;oi++){
    if(addQuakeCard(q,f.optJSONObject(order.get(oi)),false))shown++;}
   addBtn(q,"সব দেখুন (See All) — এই বছরের সব ভূমিকম্প",true,v->goPage(7));
   if(shown==0)q.addView(row("✅",0xFF059669,"কোনো বড় ভূমিকম্প নেই","শেষ ২৪ ঘণ্টায় M2.5+ ভূমিকম্পের তথ্য নেই",null,null));}
  content.addView(q);
  Object[][] guides={
   {"🌍",0xFFDC2626,"ভূমিকম্প","কাঁপুনি হলে টেবিলের নিচে আশ্রয় নিন, মাথা ঢাকুন। লিফট ব্যবহার করবেন না। কাঁপুনি থামলে খোলা জায়গায় যান।"},
   {"🌪️",0xFF7C3AED,"ঝড় / ঘূর্ণিঝড়","ঘরে থাকুন, জানালা থেকে দূরে থাকুন। আশ্রয়কেন্দ্রের নির্দেশ মানুন।"},
   {"🌊",0xFF0284C7,"বন্যা","বন্যার পানিতে হাঁটবেন না। বিদ্যুৎ সংযোগ থেকে সাবধান। উঁচু জায়গায় যান।"},
   {"⚡",0xFFF59E0B,"বজ্রপাত","খোলা মাঠ, গাছ ও পানির কাছ থেকে দূরে থাকুন। ঘরের ভিতরে থাকুন।"},
   {"🥵",0xFFEF4444,"তাপপ্রবাহ","বেশি পানি পান করুন, দুপুরের রোদ এড়িয়ে চলুন।"},
   {"🥶",0xFF38BDF8,"শৈত্যপ্রবাহ","গরম কাপড় পরুন, বয়স্ক ও শিশুদের খেয়াল রাখুন।"},
   {"🌫️",0xFF64748B,"কুয়াশা","রাস্তায় ধীরে চলুন, হেডলাইট জ্বালান।"},
   {"🌊",0xFF0369A1,"সুনামি","সমুদ্রতীরে শক্তিশালী ভূমিকম্প হলে সঙ্গে সঙ্গে উঁচু জায়গায় যান।"},
   {"🔥",0xFFEA580C,"দাবানল / আগুন","ধোঁয়া থেকে দূরে যান, জরুরি নম্বরে কল করুন।"},
   {"🏔️",0xFF92400E,"ভূমিধস","পাহাড়ি ঢাল ও ফাটল ধরা জায়গা এড়িয়ে চলুন।"}};
  LinearLayout g=card();g.addView(sectionHead("🛡️",0xFF059669,"নিরাপত্তা Guide","দুর্যোগে কী করবেন"));
  for(Object[]x:guides)g.addView(row((String)x[0],(Integer)x[1],(String)x[2],(String)x[3],null,null));
  content.addView(g);
  LinearLayout em=new LinearLayout(this);em.setOrientation(LinearLayout.HORIZONTAL);em.setGravity(Gravity.CENTER_VERTICAL);
  em.setBackground(grad(0xFFDC2626,0xFF991B1B,24));em.setElevation(dp(8));em.setPadding(dp(14),dp(12),dp(14),dp(12));
  LinearLayout.LayoutParams ep=new LinearLayout.LayoutParams(-1,-2);ep.setMargins(dp(14),dp(7),dp(14),dp(7));em.setLayoutParams(ep);
  em.addView(iconCircle("🚨",0xFF7F1D1D,52));
  LinearLayout et=new LinearLayout(this);et.setOrientation(LinearLayout.VERTICAL);et.setPadding(dp(12),0,0,0);
  et.addView(tv("জরুরি সেবা (বাংলাদেশ)",14,0xFFFFE4E6,true));et.addView(tv("999",30,0xFFFFFFFF,true));
  em.addView(et,new LinearLayout.LayoutParams(0,-2,1));
  em.addView(chip("📞 Call",0xFFFFFFFF,0xFF991B1B));
  em.setClickable(true);em.setOnClickListener(v->{try{startActivity(new Intent(Intent.ACTION_DIAL,Uri.parse("tel:999")));}catch(Exception e){toast("Dialer পাওয়া যায়নি");}});
  content.addView(em);alertToggles();}
 double haversine(double la1,double lo1,double la2,double lo2){
  return QuakeAlerts.haversine(la1,lo1,la2,lo2);}
 boolean quakeIsBD(JSONObject feat){if(feat==null)return false;
  JSONObject pr=feat.optJSONObject("properties");
  JSONObject geo=feat.optJSONObject("geometry");
  JSONArray co=geo==null?null:geo.optJSONArray("coordinates");
  if(pr==null||co==null||co.length()<2)return false;
  return isBD(pr.optString("place"),co.optDouble(1,999),co.optDouble(0,999));}


 // --- Premium page building blocks (Places / Settings) ---
 /** Rich gradient hero banner: icon tile, wrapping title/subtitle, chips. */
 LinearLayout heroBanner(String emoji,int c1,int c2,String title,String sub,String[] chips){
  LinearLayout head=new LinearLayout(this);head.setOrientation(LinearLayout.VERTICAL);
  head.setBackground(grad(c1,c2,26));head.setElevation(dp(10));
  head.setPadding(dp(16),dp(16),dp(16),dp(16));
  LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,-2);
  hp.setMargins(dp(14),dp(7),dp(14),dp(7));head.setLayoutParams(hp);
  LinearLayout top=new LinearLayout(this);top.setOrientation(LinearLayout.HORIZONTAL);
  top.setGravity(Gravity.CENTER_VERTICAL);
  top.addView(iconCircle(emoji,0xFF0B2B4A,54));
  LinearLayout tt=new LinearLayout(this);tt.setOrientation(LinearLayout.VERTICAL);
  tt.setPadding(dp(12),0,0,0);
  TextView t=tv(title,20,0xFFFFFFFF,true);t.setSingleLine(false);tt.addView(t);
  TextView st=tv(sub,13,0xFFE0F2FE,false);st.setSingleLine(false);tt.addView(st);
  top.addView(tt,new LinearLayout.LayoutParams(0,-2,1));head.addView(top);
  if(chips!=null&&chips.length>0){
   LinearLayout chipRow=new LinearLayout(this);chipRow.setOrientation(LinearLayout.HORIZONTAL);
   LinearLayout.LayoutParams crp=new LinearLayout.LayoutParams(-1,-2);
   crp.setMargins(0,dp(12),0,0);chipRow.setLayoutParams(crp);
   for(int i=0;i<chips.length;i++){
    TextView c=chip(chips[i],0x66000000,0xFFFFFFFF);c.setSingleLine(false);
    LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(0,-2,1);
    cp.setMargins(i==0?0:dp(6),0,0,0);c.setGravity(Gravity.CENTER);
    chipRow.addView(c,cp);}
   head.addView(chipRow);}
  return head;}
 /** Centred empty state with big icon tile — never a blank card. */
 LinearLayout emptyState(String emoji,int color,String title,String desc){
  LinearLayout e=new LinearLayout(this);e.setOrientation(LinearLayout.VERTICAL);
  e.setGravity(Gravity.CENTER_HORIZONTAL);e.setBackground(glass(20));
  e.setPadding(dp(16),dp(18),dp(16),dp(18));
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
  lp.setMargins(0,dp(8),0,dp(4));e.setLayoutParams(lp);
  e.addView(iconCircle(emoji,color,56));
  TextView t=tv(title,15,TEXT,true);t.setGravity(Gravity.CENTER);
  t.setPadding(0,dp(10),0,0);e.addView(t);
  TextView d=tv(desc,12,MUTED,false);d.setGravity(Gravity.CENTER);
  d.setPadding(0,dp(3),0,0);e.addView(d);return e;}
 /** Visual place card: icon tile, wrapping name, real detail lines,
  *  clear action chip, optional delete. Whole card is clickable. */
 LinearLayout placeCard(String emoji,int color,String name,String detail,
   String badge,View right,View.OnClickListener click){
  LinearLayout c=new LinearLayout(this);c.setOrientation(LinearLayout.HORIZONTAL);
  c.setGravity(Gravity.CENTER_VERTICAL);c.setBackground(glass(20));
  c.setElevation(dp(4));c.setPadding(dp(12),dp(12),dp(12),dp(12));
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
  lp.setMargins(0,dp(5),0,dp(5));c.setLayoutParams(lp);
  c.addView(iconCircle(emoji,color,48));
  LinearLayout tt=new LinearLayout(this);tt.setOrientation(LinearLayout.VERTICAL);
  tt.setPadding(dp(11),0,dp(8),0);
  TextView nm=tv(name,15,TEXT,true);nm.setSingleLine(false);tt.addView(nm);
  if(detail!=null&&!detail.isEmpty()){
   TextView dt=tv(detail,12,MUTED,false);dt.setSingleLine(false);tt.addView(dt);}
  if(badge!=null&&!badge.isEmpty()){
   TextView b=chip(badge,ACCENT2,0xFFFFFFFF);
   LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-2,-2);
   bp.setMargins(0,dp(6),0,0);tt.addView(b,bp);}
  c.addView(tt,new LinearLayout.LayoutParams(0,-2,1));
  if(right!=null)c.addView(right);
  if(click!=null){c.setClickable(true);c.setOnClickListener(click);}
  return c;}
 /** Switch row where tapping anywhere on the row toggles — no dead click. */
 LinearLayout switchRow(String emoji,int color,String title,String desc,
   boolean checked,CompoundButton.OnCheckedChangeListener l){
  Switch sw=styledSwitch(checked,l);
  return row(emoji,color,title,desc,sw,v->sw.setChecked(!sw.isChecked()));}
 /** Selectable tiles in a grid; selected = gradient, labels never clip. */
 LinearLayout selectorTiles(String[] labels,int selected,int cols,
   java.util.function.IntConsumer onPick){
  LinearLayout grid=new LinearLayout(this);grid.setOrientation(LinearLayout.VERTICAL);
  LinearLayout.LayoutParams gp=new LinearLayout.LayoutParams(-1,-2);
  gp.setMargins(0,dp(8),0,dp(4));grid.setLayoutParams(gp);
  for(int r=0;r<labels.length;r+=cols){
   LinearLayout rowL=new LinearLayout(this);rowL.setOrientation(LinearLayout.HORIZONTAL);
   for(int i=r;i<Math.min(r+cols,labels.length);i++){
    final int idx=i;boolean sel=i==selected;
    TextView t=tv(labels[i],13,sel?0xFFFFFFFF:MUTED,true);
    t.setGravity(Gravity.CENTER);t.setSingleLine(false);
    t.setPadding(dp(6),dp(12),dp(6),dp(12));
    t.setBackground(sel?grad(ACCENT,ACCENT2,18):glass(18));
    if(sel)t.setElevation(dp(4));
    t.setClickable(true);t.setOnClickListener(v->onPick.accept(idx));
    LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);
    lp.setMargins(i==r?0:dp(4),r==0?0:dp(4),i==Math.min(r+cols,labels.length)-1?0:dp(4),0);
    rowL.addView(t,lp);}
   grid.addView(rowL);}
  return grid;}

 void places(){
  // Real counts for the hero chips.
  List<Object[]> favs=new ArrayList<>();boolean favDirty=false;
  for(String e:p.getStringSet("fav",new HashSet<>())){
   Object[]pe=parsePlaceEntry(e);
   if(pe==null)favDirty=true;else favs.add(pe);}
  if(favDirty){Set<String> clean=new HashSet<>();
   for(Object[]pe:favs)clean.add(pe[0]+"|"+pe[1]+"|"+pe[2]);
   p.edit().putStringSet("fav",clean).apply();}
  favs.sort((a,b)->((String)a[0]).compareToIgnoreCase((String)b[0]));
  List<Object[]> recs=new ArrayList<>();
  for(String e:p.getString("recent","").split("\n")){
   Object[]pe=parsePlaceEntry(e);if(pe!=null)recs.add(pe);}
  boolean curFav=false;
  for(Object[]pe:favs)
   if(Math.abs((Double)pe[1]-lat)<0.0001&&Math.abs((Double)pe[2]-lon)<0.0001)curFav=true;
  content.addView(heroBanner("📍",0xFF0F766E,0xFF0369A1,"Places — জায়গা",
   "এখন দেখছেন: "+place+" • "+String.format(Locale.ENGLISH,"%.3f, %.3f",lat,lon),
   new String[]{"⭐ Favourite "+favs.size(),"🕘 Recent "+recs.size(),
    curFav?"⭐ এখনকারটা Favourite":"📍 এখনকার জায়গা"}));
  // Search card
  LinearLayout l=card();
  l.addView(sectionHead("🔎",0xFF0EA5E9,"জায়গা Search করুন",
   "শহর/জেলার নাম লিখুন — ফলাফল থেকে এক চাপে বাছুন"));
  EditText et=input("জায়গার নাম লিখুন (যেমন: Chattogram)");l.addView(et);
  LinearLayout res=new LinearLayout(this);res.setOrientation(LinearLayout.VERTICAL);l.addView(res);
  addBtn(l,"🔎 Search করুন",false,v->{String q=et.getText().toString().trim();
   if(q.isEmpty()){toast("জায়গার নাম লিখুন");return;}
   final int gen=++searchGen; // only the newest search may show results
   res.removeAllViews();
   res.addView(emptyState("⏳",0xFF64748B,"খুঁজছি…","“"+q+"” এর ফলাফল আসছে"));
   new Thread(()->{try{String str=UpdateChecker.http("https://geocoding-api.open-meteo.com/v1/search?count=8&language=en&name="+URLEncoder.encode(q,"UTF-8"));
    JSONArray a=new JSONObject(str).optJSONArray("results");
    runOnUiThread(()->{if(gen!=searchGen)return;res.removeAllViews();
     if(a==null||a.length()==0){
      res.addView(emptyState("❓",0xFF64748B,"জায়গা পাওয়া যায়নি",
       "অন্য বানানে বা কাছের বড় শহরের নামে চেষ্টা করুন"));return;}
     int shown=0;
     for(int i=0;i<a.length();i++){JSONObject o=a.optJSONObject(i);if(o==null)continue;
      double la=o.optDouble("latitude",999),lo=o.optDouble("longitude",999);
      if(!validCoords(la,lo)||o.optString("name").isEmpty())continue;
      String name=o.optString("name")
       +(o.has("admin1")&&!o.optString("admin1").isEmpty()?", "+o.optString("admin1"):"")
       +(o.optString("country").isEmpty()?"":", "+o.optString("country"));
      StringBuilder det=new StringBuilder(String.format(Locale.ENGLISH,"%.3f, %.3f",la,lo));
      if(!o.optString("timezone").isEmpty())det.append(" • 🕐 ").append(o.optString("timezone"));
      if(o.has("elevation")&&!o.isNull("elevation"))
       det.append(" • ⛰️ ").append(Math.round(o.optDouble("elevation"))).append(" m");
      final String fname=name;final double fla=la,flo=lo;shown++;
      res.addView(placeCard("📍",0xFF0EA5E9,name,det.toString(),"",
       chip("বাছুন ›",ACCENT,0xFFFFFFFF),vv->setPlace(fname,fla,flo)));}
     if(shown==0)res.addView(emptyState("❓",0xFF64748B,"জায়গা পাওয়া যায়নি",
      "অন্য বানানে চেষ্টা করুন"));});
   }catch(Exception e){runOnUiThread(()->{if(gen!=searchGen)return;res.removeAllViews();
     res.addView(emptyState("⚠️",0xFFEF4444,"Search হয়নি",
      "Internet connection দেখে আবার চেষ্টা করুন"));});}}).start();});
  content.addView(l);
  // GPS + favourite-current action cards
  LinearLayout g=card();
  g.addView(sectionHead("🎯",0xFF059669,"আমার জায়গা","GPS দিয়ে এখনকার অবস্থান"));
  g.addView(placeCard("🎯",0xFF059669,"GPS দিয়ে আমার জায়গা",
   "Location permission লাগবে • সর্বোচ্চ ২০ সেকেন্ড খুঁজবে, না পেলে জানিয়ে দেবে","",
   chip("খুঁজুন ›",0xFF059669,0xFFFFFFFF),v->gps()));
  final boolean isFav=curFav;
  g.addView(placeCard("⭐",GOLD,
   isFav?"এখনকার জায়গা Favourite করা আছে":"এখনকার জায়গা Favourite করুন",
   place+" • "+String.format(Locale.ENGLISH,"%.3f, %.3f",lat,lon),
   isFav?"⭐ Favourite":"",chip(isFav?"হয়ে গেছে ✓":"যোগ করুন ›",GOLD,0xFF2A1A00),
   v->{if(isFav){toast("⭐ এটা আগেই Favourite করা আছে");return;}
    Set<String> fav=new HashSet<>(p.getStringSet("fav",new HashSet<>()));
    fav.removeIf(e->{Object[]pe=parsePlaceEntry(e);
     return pe==null||(Math.abs((Double)pe[1]-lat)<0.0001&&Math.abs((Double)pe[2]-lon)<0.0001);});
    fav.add(place+"|"+lat+"|"+lon);p.edit().putStringSet("fav",fav).apply();
    toast("Favourite হয়েছে ⭐");showMain();}));
  content.addView(g);
  // Favourite visual cards
  LinearLayout f=card();
  f.addView(sectionHead("⭐",GOLD,"Favourite জায়গা",
   favs.isEmpty()?"পছন্দের জায়গা এখানে থাকবে":"এক চাপে আবহাওয়া দেখুন • ✕ দিয়ে সরান"));
  if(favs.isEmpty())f.addView(emptyState("⭐",0xFF94A3B8,
   "এখনো কোনো favourite নেই",
   "উপরের “এখনকার জায়গা Favourite করুন” কার্ড থেকে যোগ করুন"));
  for(Object[]pe:favs){String name=(String)pe[0];
   double la=(Double)pe[1],lo=(Double)pe[2];
   boolean isCur=Math.abs(la-lat)<0.0001&&Math.abs(lo-lon)<0.0001;
   LinearLayout actions=new LinearLayout(this);
   actions.setOrientation(LinearLayout.VERTICAL);actions.setGravity(Gravity.CENTER);
   TextView del=iconCircle("✕",0xFFEF4444,34);del.setClickable(true);
   del.setContentDescription(name+" favourite থেকে সরান");
   del.setOnClickListener(v->{Set<String> nf=new HashSet<>(p.getStringSet("fav",new HashSet<>()));
    nf.removeIf(e->{Object[]x=parsePlaceEntry(e);
     return x!=null&&x[0].equals(name)&&(Double)x[1]==la&&(Double)x[2]==lo;});
    p.edit().putStringSet("fav",nf).apply();
    toast("Favourite থেকে সরানো হয়েছে");showMain();});
   actions.addView(del);
   TextView go=chip("দেখুন ›",ACCENT,0xFFFFFFFF);
   LinearLayout.LayoutParams glp=new LinearLayout.LayoutParams(-2,-2);
   glp.setMargins(0,dp(6),0,0);actions.addView(go,glp);
   f.addView(placeCard("⭐",GOLD,name,
    String.format(Locale.ENGLISH,"%.3f, %.3f",la,lo),
    isCur?"📍 এখনকার জায়গা":"",actions,v->setPlace(name,la,lo)));}
  content.addView(f);
  // Recent visual cards
  LinearLayout r=card();
  r.addView(sectionHead("🕘",0xFF8B5CF6,"Recent জায়গা",
   recs.isEmpty()?"সাম্প্রতিক দেখা জায়গা এখানে আসবে":"সাম্প্রতিক দেখা জায়গা — এক চাপে আবার দেখুন"));
  if(recs.isEmpty())r.addView(emptyState("🕘",0xFF94A3B8,"এখনো কোনো recent নেই",
   "Search বা GPS দিয়ে জায়গা বাছলেই এখানে আসবে"));
  for(int i=0;i<recs.size();i++){Object[]pe=recs.get(i);
   String name=(String)pe[0];double la=(Double)pe[1],lo=(Double)pe[2];
   boolean isCur=Math.abs(la-lat)<0.0001&&Math.abs(lo-lon)<0.0001;
   r.addView(placeCard("🕘",0xFF8B5CF6,name,
    String.format(Locale.ENGLISH,"%.3f, %.3f",la,lo),
    isCur?"📍 এখনকার জায়গা":"",chip("দেখুন ›",0xFF8B5CF6,0xFFFFFFFF),
    v->setPlace(name,la,lo)));}
  content.addView(r);}
 void setPlace(String name,double la,double lo){
  if(name==null||name.trim().isEmpty()||!validCoords(la,lo)){toast("জায়গার তথ্য ঠিক নেই");return;}
  place=name.trim();lat=la;lon=lo;
  String entry=place+"|"+la+"|"+lo;List<String> list=new ArrayList<>();
  for(String e:p.getString("recent","").split("\n")){
   Object[]pe=parsePlaceEntry(e);if(pe==null)continue;
   if(Math.abs((Double)pe[1]-la)<0.0001&&Math.abs((Double)pe[2]-lo)<0.0001)continue;
   list.add(pe[0]+"|"+pe[1]+"|"+pe[2]);}
  list.add(0,entry);while(list.size()>8)list.remove(list.size()-1);
  p.edit().putString("place",place).putString("lat",""+la).putString("lon",""+lo)
   .putString("recent",TextUtils.join("\n",list)).apply();
  // Show only THIS place's own cache (never the previous place's weather).
  weather=loadCache(la,lo);offline=weather!=null;
  fetchedAt=weather==null?0:p.getLong(cacheKey(la,lo)+"_at",0);
  fetchAll(true,false);goPage(0);toast("📍 "+place);}
 void stopGps(){gpsActive=false;
  if(gpsTimeout!=null)gpsH.removeCallbacks(gpsTimeout);
  if(gpsListener!=null){try{LocationManager lm=(LocationManager)getSystemService(LOCATION_SERVICE);
   if(lm!=null)lm.removeUpdates(gpsListener);}catch(Exception ignored){}
   gpsListener=null;}}
 void gps(){
  if(gpsActive){toast("GPS খুঁজছি… একটু অপেক্ষা করুন");return;}
  boolean fine=checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;
  boolean coarse=checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED;
  if(!fine&&!coarse){requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},5);
   toast("Location permission দিন, তারপর আবার চাপুন");return;}
  LocationManager lm=(LocationManager)getSystemService(LOCATION_SERVICE);
  if(lm==null){toast("GPS পাওয়া যায়নি");return;}
  Location best=null;
  for(String prov:new String[]{LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER}){
   try{Location l=lm.getLastKnownLocation(prov);
    if(l!=null&&(best==null||l.getTime()>best.getTime()))best=l;}catch(Exception ignored){}}
  if(best!=null&&System.currentTimeMillis()-best.getTime()<2*60*1000){
   setPlace("আমার জায়গা (GPS)",best.getLatitude(),best.getLongitude());return;}
  boolean anyProvider=false;
  for(String prov:new String[]{LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER})
   try{if(lm.isProviderEnabled(prov))anyProvider=true;}catch(Exception ignored){}
  if(!anyProvider){
   if(best!=null){toast("Location বন্ধ — শেষ জানা জায়গা নেওয়া হলো");
    setPlace("আমার জায়গা (GPS)",best.getLatitude(),best.getLongitude());}
   else toast("ফোনের Location চালু করে আবার চেষ্টা করুন");
   return;}
  gpsActive=true;toast("GPS খুঁজছি… (সর্বোচ্চ ২০ সেকেন্ড)");
  final Location fallback=best;
  gpsListener=new LocationListener(){
   public void onLocationChanged(Location l){stopGps();
    setPlace("আমার জায়গা (GPS)",l.getLatitude(),l.getLongitude());}
   public void onStatusChanged(String s,int i,Bundle b){}
   public void onProviderEnabled(String s){}
   public void onProviderDisabled(String s){}};
  gpsTimeout=()->{stopGps();
   if(fallback!=null){toast("নতুন GPS পাওয়া যায়নি — শেষ জানা জায়গা নেওয়া হলো");
    setPlace("আমার জায়গা (GPS)",fallback.getLatitude(),fallback.getLongitude());}
   else toast("GPS পাওয়া যায়নি — খোলা জায়গায় গিয়ে আবার চেষ্টা করুন, বা Search করুন");};
  gpsH.postDelayed(gpsTimeout,20000); // hard timeout, never hangs
  boolean requested=false;
  for(String prov:new String[]{LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER}){
   try{if(lm.isProviderEnabled(prov)){
    lm.requestLocationUpdates(prov,0,0,gpsListener,Looper.getMainLooper());
    requested=true;}}catch(Exception ignored){}}
  if(!requested){stopGps();toast("GPS পাওয়া যায়নি");}}

 void settings(){
  String[] themes={"Dark","Mid","Light","System"};int curT=0;
  for(int i=0;i<themes.length;i++)
   if(themes[i].equals(p.getString("theme","Dark")))curT=i;
  content.addView(heroBanner("⚙️",0xFF334155,0xFF0F766E,"Settings",
   "App আপনার মতো সাজান — সব পরিবর্তন সঙ্গে সঙ্গে কার্যকর হবে",
   new String[]{"📱 Version "+UpdateChecker.cur(this),
    "🎨 Theme: "+themes[curT],
    fahrenheit?"🌡️ একক: °F":"🌡️ একক: °C"}));
  // Appearance group
  LinearLayout l=card();
  l.addView(sectionHead("🎨",0xFF8B5CF6,"দেখা ও একক","Theme আর তাপমাত্রার একক"));
  TextView uLab=tv("🌡️ তাপমাত্রার একক",14,TEXT,true);
  uLab.setPadding(0,dp(12),0,0);l.addView(uLab);
  TextView uDesc=tv("সারা app-এ তাপমাত্রা এই এককে দেখাবে",12,MUTED,false);l.addView(uDesc);
  l.addView(selectorTiles(new String[]{"°C\nCelsius","°F\nFahrenheit"},
   fahrenheit?1:0,2,idx->{fahrenheit=idx==1;
    p.edit().putBoolean("fahrenheit",fahrenheit).apply();showMain();}));
  TextView tLab=tv("🎨 Theme",14,TEXT,true);
  tLab.setPadding(0,dp(12),0,0);l.addView(tLab);
  TextView tDesc=tv("Dark / Mid / Light, অথবা ফোনের System অনুযায়ী",12,MUTED,false);
  l.addView(tDesc);
  l.addView(selectorTiles(new String[]{"🌙 Dark","🌆 Mid","☀️ Light","📱 System"},
   curT,2,idx->{p.edit().putString("theme",themes[idx]).apply();showMain();}));
  content.addView(l);
  // Notification & update group
  LinearLayout n=card();
  n.addView(sectionHead("🔔",0xFFF59E0B,"Notification ও Update",
   "Alert আর নতুন version-এর খবর"));
  n.addView(switchRow("🔔",0xFFF59E0B,"Notification",
   "Weather ও ভূমিকম্প Alert notification আসবে",
   p.getBoolean("notif",true),(v,chk)->p.edit().putBoolean("notif",chk).apply()));
  n.addView(switchRow("🔄",0xFF0EA5E9,"Auto Update Check",
   "নতুন version এলে নিজে থেকেই popup ও notification — manual refresh লাগবে না",
   p.getBoolean("autoupd",true),(v,chk)->{p.edit().putBoolean("autoupd",chk).apply();
    if(chk)autoUpdateCheck(true);}));
  n.addView(row("🔔",0xFFDC2626,"Alert Settings",
   "বৃষ্টি, ঝড়, বজ্রপাত, ভূমিকম্প — কোন Alert আসবে ঠিক করুন",
   chevron(),v->goPage(5)));
  n.addView(row("⬇️",0xFF14B8A6,"এখন Update Check করুন",
   "এখন Version "+UpdateChecker.cur(this)+" চলছে • নতুন থাকলে popup আসবে",
   chevron(),v->{toast("Update খোঁজা হচ্ছে…");
    UpdateChecker.check(this,(nw,ver,notes,url)->{
     if(nw)showUpdate(true);else toast("আপনি latest version-এ আছেন ✅");});}));
  content.addView(n);
  // About group
  LinearLayout a=card();
  a.addView(sectionHead("📱",0xFFEC4899,"App সম্পর্কে","Feature, Developer, Privacy ও সাহায্য"));
  a.addView(row("⭐",GOLD,"সব Feature","App-এ যা যা আছে একসাথে দেখুন",
   chevron(),v->allFeatures()));
  a.addView(row("👨‍💻",0xFFEC4899,"Developer Info",
   "Developer ও আমার অন্য ৮টি App",chevron(),v->goPage(6)));
  a.addView(row("🛡️",0xFF059669,"Privacy","আপনার তথ্য কোথায় থাকে",
   chevron(),v->dialog("🛡️",0xFF059669,"Privacy",
    "আপনার জায়গা, favourite ও settings শুধু এই ফোনেই থাকে। আবহাওয়ার জন্য Open-Meteo ও ভূমিকম্পের জন্য USGS-এ শুধু জায়গার coordinates যায়। কোনো personal তথ্য পাঠানো হয় না।")));
  a.addView(row("🐞",0xFFEF4444,"Bug Report","সমস্যা হলে email করে জানান",
   chevron(),v->{Intent i=new Intent(Intent.ACTION_SENDTO,
    Uri.parse("mailto:whyitworks.science@gmail.com?subject="
     +Uri.encode("My Weather App Bug Report v"+UpdateChecker.cur(this))));
    try{startActivity(i);}catch(Exception e){toast("Email app পাওয়া যায়নি");}}));
  content.addView(a);
  // Footer identity card
  LinearLayout foot=card();foot.setGravity(Gravity.CENTER_HORIZONTAL);
  foot.addView(iconCircle("🌦️",ACCENT,48));
  TextView fn=tv("My Weather App",15,TEXT,true);fn.setGravity(Gravity.CENTER);
  fn.setPadding(0,dp(8),0,0);foot.addView(fn);
  TextView fv=tv("Version "+UpdateChecker.cur(this)
   +" • আবহাওয়া: Open-Meteo • ভূমিকম্প: USGS",12,MUTED,false);
  fv.setGravity(Gravity.CENTER);foot.addView(fv);
  content.addView(foot);}
 void allFeatures(){LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
  Object[][] feats={{"🏠",0xFF0EA5E9,"Home","এখনকার তাপমাত্রা, অবস্থা, alert banner, feature search"},
   {"🌡️",0xFFF97316,"Details","বাতাস, আর্দ্রতা, চাপ, মেঘ, UV, সূর্যোদয়-সূর্যাস্ত, চাঁদ"},
   {"📅",0xFF8B5CF6,"Forecast","২৪ ঘণ্টার graph ও hourly card, ৭ দিনের forecast"},
   {"🔔",0xFFF59E0B,"Alert","বৃষ্টি, ঝড়, বজ্রপাত, তাপ, ঠান্ডা, কুয়াশা, ভূমিকম্প"},
   {"⚠️",0xFFEF4444,"Disaster","ভূমিকম্প information, দূরত্ব, নিরাপত্তা guide, জরুরি নম্বর"},
   {"📍",0xFF14B8A6,"Places","search, GPS, favourite, recent"},
   {"⚙️",0xFF64748B,"Settings","°C/°F, Dark/Mid/Light/System, notification, auto update"},
   {"📴",0xFF94A3B8,"Offline","শেষ save করা আবহাওয়া দেখায়"},
   {"🔄",0xFF059669,"Update","নতুন version এলে popup ও notification, app-এর ভিতরেই download/install"},
   {"📱",0xFFEC4899,"আমার অন্য App","Developer Info-তে অন্য ৮টি App — আসল logo, নাম ও Open Now/Play Now buttonসহ serial অনুযায়ী"}};
  for(Object[]x:feats)body.addView(row((String)x[0],(Integer)x[1],(String)x[2],(String)x[3],null,null));
  styledDialog("⭐",GOLD,"সব Feature",body);}
 void dialog(String emoji,int color,String title,String msg){LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
  body.addView(row(emoji,color,title,msg,null,null));
  final AlertDialog[] holder=new AlertDialog[1];
  Button ok=btn("OK",false);ok.setOnClickListener(v->{if(holder[0]!=null)holder[0].dismiss();});
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(8),0,0);body.addView(ok,lp);
  holder[0]=styledDialog(emoji,color,title,body);}

 /** Cross-promotion card: actual app logo (rounded, prominent) with a small
  *  serial badge overlaid, name, tagline and Open Now/Play Now button. */
 LinearLayout promoCard(String serial,String name,String line,String button,int logoRes,String url){
  LinearLayout c=new LinearLayout(this);c.setOrientation(LinearLayout.VERTICAL);
  c.setBackground(glass(18));c.setPadding(dp(12),dp(12),dp(12),dp(12));
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(4),0,dp(4));c.setLayoutParams(lp);
  c.setContentDescription(name+" — "+line+" — "+button);
  LinearLayout top=new LinearLayout(this);top.setOrientation(LinearLayout.HORIZONTAL);top.setGravity(Gravity.CENTER_VERTICAL);
  FrameLayout logoWrap=new FrameLayout(this);
  LinearLayout.LayoutParams llp=new LinearLayout.LayoutParams(dp(58),dp(58));llp.setMargins(0,0,dp(12),0);
  logoWrap.setLayoutParams(llp);
  ImageView logo=new ImageView(this);logo.setScaleType(ImageView.ScaleType.CENTER_CROP);
  GradientDrawable logoBg=new GradientDrawable();logoBg.setColor(isLight?0xFFDFF3FF:0xFF0B2B4A);
  logoBg.setCornerRadius(dp(14));logoBg.setStroke(dp(1),STROKE);logo.setBackground(logoBg);logo.setClipToOutline(true);
  try{logo.setImageResource(logoRes);}catch(Exception ignored){}
  logo.setContentDescription(name+" logo");
  logoWrap.addView(logo,new FrameLayout.LayoutParams(-1,-1));
  TextView ser=tv(serial,10,0xFF2A1A00,true);ser.setGravity(Gravity.CENTER);
  GradientDrawable badgeBg=new GradientDrawable();badgeBg.setShape(GradientDrawable.OVAL);
  badgeBg.setColor(GOLD);badgeBg.setStroke(dp(1),isLight?0xFFFFFFFF:0xFF0B2B4A);ser.setBackground(badgeBg);
  FrameLayout.LayoutParams blp=new FrameLayout.LayoutParams(dp(20),dp(20));
  blp.gravity=Gravity.TOP|Gravity.START;blp.setMargins(dp(-4),dp(-4),0,0);
  logoWrap.setClipChildren(false);logoWrap.addView(ser,blp);top.setClipChildren(false);c.setClipChildren(false);top.addView(logoWrap);
  LinearLayout texts=new LinearLayout(this);texts.setOrientation(LinearLayout.VERTICAL);
  TextView nm=tv(name,16,TEXT,true);nm.setSingleLine(false);texts.addView(nm);
  TextView ln=tv(line,13,MUTED,false);ln.setSingleLine(false);texts.addView(ln);
  top.addView(texts,new LinearLayout.LayoutParams(0,-2,1));c.addView(top);
  Button open=btn(button,button.equals("Play Now"));
  LinearLayout.LayoutParams olp=new LinearLayout.LayoutParams(-1,dp(46));olp.setMargins(0,dp(10),0,0);
  open.setLayoutParams(olp);
  View.OnClickListener go=v->{try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}
   catch(Exception e){toast("Download link খোলা যায়নি");}};
  open.setOnClickListener(go);c.setClickable(true);c.setOnClickListener(go);
  c.addView(open);return c;}
 void developer(){
  LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);l.setGravity(Gravity.CENTER_HORIZONTAL);
  l.setBackground(grad(isLight?0xFF0B3552:0xFF0B2B4A,isLight?0xFF0E5E63:0xFF0A4A5E,26));l.setElevation(dp(10));
  l.setPadding(dp(16),dp(18),dp(16),dp(18));
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(dp(14),dp(7),dp(14),dp(7));l.setLayoutParams(lp);
  TextView cap=tv("✦  DESIGNED & DEVELOPED BY  ✦",12,0xFFFFD97A,true);cap.setGravity(Gravity.CENTER);l.addView(cap);
  FrameLayout ring=new FrameLayout(this);ring.setBackground(ovalGrad(GOLD));ring.setPadding(dp(4),dp(4),dp(4),dp(4));ring.setElevation(dp(8));
  ImageView iv=new ImageView(this);iv.setImageResource(R.drawable.developer);iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
  iv.setClipToOutline(true);iv.setOutlineProvider(new ViewOutlineProvider(){public void getOutline(View v,Outline o){o.setOval(0,0,v.getWidth(),v.getHeight());}});
  ring.addView(iv,new FrameLayout.LayoutParams(dp(96),dp(96)));
  LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(dp(104),dp(104));rp.setMargins(0,dp(12),0,dp(10));rp.gravity=Gravity.CENTER_HORIZONTAL;
  l.addView(ring,rp);
  TextView name=tv("Md. Mashrafe Fardoush",20,0xFFFFFFFF,true);name.setGravity(Gravity.CENTER);l.addView(name);
  LinearLayout chips=new LinearLayout(this);chips.setOrientation(LinearLayout.HORIZONTAL);chips.setGravity(Gravity.CENTER);
  LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-2,-2);cp.setMargins(0,dp(10),0,0);chips.setLayoutParams(cp);
  chips.addView(chip("🌦️ My Weather App",0x33FFFFFF,0xFFFFFFFF));
  TextView vc=chip("Version "+UpdateChecker.cur(this),GOLD,0xFF2A1A00);
  LinearLayout.LayoutParams vp=new LinearLayout.LayoutParams(-2,-2);vp.setMargins(dp(6),0,0,0);chips.addView(vc,vp);
  TextView ac=chip("© 2026",0x33FFFFFF,0xFFFFFFFF);
  LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(-2,-2);ap.setMargins(dp(6),0,0,0);chips.addView(ac,ap);
  l.addView(chips);content.addView(l);
  LinearLayout a=card();a.addView(sectionHead("📱",0xFFEC4899,"আমার অন্য App","Serial অনুযায়ী অন্য ৮টি app — button চাপলেই latest download খুলবে"));
  a.addView(promoCard("1","My Strength Builder","You are stronger than the urge.","Open Now",
   R.drawable.promo_strength_builder,"https://github.com/Mashrafe0274/my-strength-builder-updates/releases/latest/download/My-Strength-Builder.apk"));
  a.addView(promoCard("2","My Step Counter","Walk daily, stay healthy.","Open Now",
   R.drawable.promo_step_counter,"https://github.com/Mashrafe0274/MyStepCounter/releases/latest/download/MyStepCounter.apk"));
  a.addView(promoCard("3","My Expense","Track easily, spend wisely.","Open Now",
   R.drawable.promo_expense,"https://github.com/Mashrafe0274/MyExpense/releases/latest/download/MyExpense.apk"));
  a.addView(promoCard("4","My Social Tracker","All your social followers in one place.","Open Now",
   R.drawable.promo_social_tracker,"https://github.com/Mashrafe0274/MySocialTracker/releases/latest/download/MySocialTracker.apk"));
  a.addView(promoCard("5","My Gaming App","Play, win, level up.","Play Now",
   R.drawable.promo_gaming_app,"https://github.com/Mashrafe0274/MyGamingApp/releases/latest/download/MyGamingApp.apk"));
  a.addView(promoCard("6","My GK Master","Grow knowledge, be a Master.","Open Now",
   R.drawable.promo_gk_master,"https://github.com/Mashrafe0274/MyGKMaster/releases/latest/download/MyGKMaster.apk"));
  a.addView(promoCard("8","My Calculator Pro","Fast, exact, professional.","Open Now",
   R.drawable.promo_calculator_pro,"https://github.com/Mashrafe0274/MyCalculatorPro/releases/latest/download/MyCalculatorPro.apk"));
  a.addView(promoCard("9","My Theme","Dark wallpapers, themes and fonts.","Open Now",
   R.drawable.promo_theme,"https://github.com/Mashrafe0274/MyTheme/releases/latest/download/MyTheme.apk"));
  content.addView(a);}

 void manualRefresh(){
  refreshing=true;
  if(refreshBtn!=null){refreshBtn.setText("⏳");refreshBtn.setAlpha(0.65f);}
  if(placeView!=null)placeView.setText("↻ Update হচ্ছে…");
  toast(fetching&&fetchLat==lat&&fetchLon==lon
   ?"Update হচ্ছে… শেষ হলেই আবার নতুন তথ্য আনব":"↻ নতুন আবহাওয়া আনা হচ্ছে…");
  render();fetchAll(true,true);}
 void fetchAll(){fetchAll(false,false);}
 /** Race-safe fetch: captures place/coords + generation. A newer fetch
  *  (e.g. place changed mid-flight) supersedes; stale responses never
  *  overwrite the current place, and cache is saved under its own place. */
 void fetchAll(boolean force,boolean manualToast){
  final int gen;final double la=lat,lo=lon;final String pl=place;
  synchronized(this){
   if(fetching&&fetchLat==la&&fetchLon==lo){
    if(force)pendingRefresh=true;return;}
   gen=++fetchGen;fetching=true;fetchLat=la;fetchLon=lo;}
  new Thread(()->{boolean ok=false;
   try{
    String bust=force?"&_="+System.currentTimeMillis():"";
    String url="https://api.open-meteo.com/v1/forecast?latitude="+la+"&longitude="+lo
     +"&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,precipitation,weather_code,cloud_cover,pressure_msl,wind_speed_10m,wind_direction_10m,wind_gusts_10m"
     +"&hourly=temperature_2m,precipitation_probability,weather_code"
     +"&daily=weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset,uv_index_max,precipitation_probability_max,wind_speed_10m_max"
     +"&timezone=auto&forecast_days=7"+bust;
    JSONObject w=new JSONObject(UpdateChecker.http(url));
    if(w.optJSONObject("current")==null)throw new Exception("incomplete weather");
    long at=System.currentTimeMillis();
    p.edit().putString(cacheKey(la,lo),w.toString())
     .putLong(cacheKey(la,lo)+"_at",at).apply();
    if(gen==fetchGen){weather=w;offline=false;fetchedAt=at;ok=true;maybeAlert(w,pl);}
   }catch(Exception e){if(gen==fetchGen)offline=weather!=null;}
   try{JSONObject q=new JSONObject(UpdateChecker.http(
     "https://earthquake.usgs.gov/earthquakes/feed/v1.0/summary/2.5_day.geojson"
     +(force?"?_="+System.currentTimeMillis():"")));
    if(q.optJSONArray("features")!=null){quake=q;
     QuakeAlerts.check(this,q,lat,lon);} // every new quake, own ID
   }catch(Exception ignored){}
   final boolean fok=ok;final boolean again;
   synchronized(this){
    if(gen!=fetchGen)return; // superseded: newer fetch owns the state
    fetching=false;again=pendingRefresh;pendingRefresh=false;}
   runOnUiThread(()->{refreshing=false;
    if(refreshBtn!=null){refreshBtn.setText("↻");refreshBtn.setAlpha(1f);}
    if(placeView!=null)placeView.setText("📍 "+place);
    render();
    if(manualToast)toast(fok?"✅ Updated: "+fmtTime(fetchedAt)
     :"⚠️ Update হয়নি — Internet দেখে আবার Refresh করুন");
    if(again)manualRefresh();});
  }).start();}
 void notify(String title,String msg,int id){if(!p.getBoolean("notif",true))return;
  if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return;
  NotificationManager nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
  if(nm==null)return;
  if(Build.VERSION.SDK_INT>=26)nm.createNotificationChannel(new NotificationChannel("weather","Weather Alert",NotificationManager.IMPORTANCE_DEFAULT));
  Intent i=new Intent(this,MainActivity.class);PendingIntent pi=PendingIntent.getActivity(this,id,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
  try{nm.notify(id,new Notification.Builder(this,"weather").setSmallIcon(R.mipmap.ic_launcher).setContentTitle(title).setContentText(msg).setStyle(new Notification.BigTextStyle().bigText(msg)).setContentIntent(pi).setAutoCancel(true).build());}catch(Exception ignored){}}
 void maybeAlert(JSONObject w,String pl){JSONObject c=w==null?null:w.optJSONObject("current");if(c==null)return;
  String a=alertText(c,w);
  if(a==null)return;
  int code=c.optInt("weather_code");String key=code>=95?"lightning":(c.optDouble("wind_speed_10m")>=50||c.optDouble("wind_gusts_10m")>=70?"storm":c.optDouble("temperature_2m")>=38?"heat":c.optDouble("temperature_2m")<=10?"cold":(code==45||code==48)?"fog":"rain");
  if(!p.getBoolean("alert_"+key,true))return;
  SimpleDateFormat dayFmt=new SimpleDateFormat("yyyyMMdd",Locale.ENGLISH);
  dayFmt.setTimeZone(placeTz());
  String day=dayFmt.format(new Date())+key+pl;
  if(day.equals(p.getString("alerted","")))return;p.edit().putString("alerted",day).apply();
  notify("⚠️ Weather Alert — "+pl,a,41);}
 public void onRequestPermissionsResult(int req,String[] perms,int[] res){super.onRequestPermissionsResult(req,perms,res);
  if(req==5&&res.length>0&&res[0]==PackageManager.PERMISSION_GRANTED)gps();}
 void showUpdate(){showUpdate(false);}
 /** Immediate popup (queued only behind the splash), once per version
  *  per session unless forced; stale/invalid stored data never shows. */
 void showUpdate(boolean force){
  String ver=p.getString("upd_ver",""),notes=p.getString("upd_notes",""),url=p.getString("upd_url","");
  if(ver.isEmpty()||UpdateChecker.cmp(ver,UpdateChecker.cur(this))<=0){
   if(force)UpdateChecker.check(this,(n,v,nt,u)->{if(n)showUpdate(true);});
   return;}
  if(splashShowing){pendingUpdatePopup=true;return;}
  if(!force&&ver.equals(updateShownVer))return;
  updateShownVer=ver;
  if(!UpdateChecker.validUrl(url))url=UpdateChecker.fallbackUrl(ver);
  final String furl=url;
  LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
  body.addView(row("🎉",GOLD,"Version "+ver+" এসেছে","What Is New In This Version",null,null));
  for(String line:notes.split("\n"))if(!line.trim().isEmpty())
   body.addView(row("✨",0xFF14B8A6,line.trim(),"",null,null));
  final AlertDialog[] holder=new AlertDialog[1];
  Button upd=btn("⬇️ Update করুন",true);
  upd.setOnClickListener(v->{if(holder[0]!=null)holder[0].dismiss();
   UpdateChecker.downloadInstall(this,furl,ver);});
  LinearLayout.LayoutParams up=new LinearLayout.LayoutParams(-1,-2);up.setMargins(0,dp(10),0,dp(4));body.addView(upd,up);
  Button cancel=btn("পরে করব",false);cancel.setOnClickListener(v->{if(holder[0]!=null)holder[0].dismiss();});
  body.addView(cancel,new LinearLayout.LayoutParams(-1,-2));
  holder[0]=styledDialog("🔄",ACCENT,"নতুন Update",body);}

 /** Illustrated weather scene drawn entirely on Canvas: sky gradient,
  *  sun with rays (or moon + stars at night), layered clouds, rain /
  *  snow / lightning by weather code, and mountain ranges below. */
 class HeroView extends View{int code;boolean day;
  HeroView(Context c,int code,boolean day){super(c);this.code=code;this.day=day;}
  void cloud(Canvas cv,float x,float y,float s,int alpha){Paint pnt=new Paint(Paint.ANTI_ALIAS_FLAG);
   pnt.setColor(day?0xFFFFFFFF:0xFFCBD5E1);pnt.setAlpha(alpha);
   cv.drawOval(new RectF(x,y,x+90*s,y+34*s),pnt);
   cv.drawCircle(x+28*s,y+10*s,22*s,pnt);cv.drawCircle(x+56*s,y+4*s,27*s,pnt);cv.drawCircle(x+78*s,y+14*s,18*s,pnt);}
  protected void onDraw(Canvas cv){super.onDraw(cv);float W=getWidth(),H=getHeight();if(W==0||H==0)return;
   boolean rain=(code>=51&&code<=67)||(code>=80&&code<=82)||code>=95;
   boolean snow=code>=71&&code<=77,cloudy=code>=2||rain||snow||code==45||code==48;
   Path clip=new Path();clip.addRoundRect(new RectF(0,0,W,H),dp(26),dp(26),Path.Direction.CW);cv.clipPath(clip);
   int[] sky=!day?new int[]{0xFF0B1035,0xFF1E2A5A,0xFF35507A}
     :rain?new int[]{0xFF33566E,0xFF4A7A96,0xFF7FA8BC}
     :cloudy?new int[]{0xFF3E7CB1,0xFF6FA8CF,0xFFB9D9EA}
     :new int[]{0xFF1D7FD1,0xFF3FA9E0,0xFFF7C873};
   Paint pnt=new Paint();pnt.setShader(new LinearGradient(0,0,0,H,sky,new float[]{0f,0.6f,1f},Shader.TileMode.CLAMP));
   cv.drawRect(0,0,W,H,pnt);
   Paint a=new Paint(Paint.ANTI_ALIAS_FLAG);
   if(day){ // sun with glow + rays, top right
    float sx=W*0.80f,sy=H*0.30f;
    a.setColor(0xFFFFD54F);a.setAlpha(45);cv.drawCircle(sx,sy,dp(58),a);
    a.setAlpha(70);cv.drawCircle(sx,sy,dp(44),a);
    a.setStyle(Paint.Style.STROKE);a.setStrokeWidth(dp(3));a.setStrokeCap(Paint.Cap.ROUND);a.setAlpha(190);a.setColor(0xFFFFE082);
    for(int i=0;i<12;i++){double ang=i*Math.PI/6;
     cv.drawLine(sx+(float)Math.cos(ang)*dp(38),sy+(float)Math.sin(ang)*dp(38),
                 sx+(float)Math.cos(ang)*dp(50),sy+(float)Math.sin(ang)*dp(50),a);}
    a.setStyle(Paint.Style.FILL);a.setAlpha(255);
    a.setShader(new RadialGradient(sx-dp(8),sy-dp(8),dp(34),0xFFFFF3C4,0xFFFFB300,Shader.TileMode.CLAMP));
    cv.drawCircle(sx,sy,dp(31),a);a.setShader(null);
    // birds
    a.setStyle(Paint.Style.STROKE);a.setStrokeWidth(dp(2));a.setColor(0xFF123A52);a.setAlpha(170);
    for(int i=0;i<3;i++){float bx=W*(0.52f+i*0.09f),by=H*(0.16f+(i%2)*0.07f);
     Path bird=new Path();bird.moveTo(bx-dp(9),by);bird.quadTo(bx-dp(3),by-dp(6),bx,by);bird.quadTo(bx+dp(3),by-dp(6),bx+dp(9),by);
     cv.drawPath(bird,a);}
    a.setStyle(Paint.Style.FILL);
   }else{ // moon + stars
    a.setColor(0xFFFFFFFF);
    for(int i=0;i<40;i++){float x=(i*173)%Math.max(1,(int)W),y=(i*97)%Math.max(1,(int)(H*0.55f));a.setAlpha(90+(i*37)%150);cv.drawCircle(x,y,dp(1)+(i%2),a);}
    float mx=W*0.80f,my=H*0.28f;a.setAlpha(255);a.setColor(0xFFF5EFD0);cv.drawCircle(mx,my,dp(27),a);
    a.setColor(sky[0]);cv.drawCircle(mx+dp(13),my-dp(7),dp(23),a);}
   // clouds
   cloud(cv,W*0.04f,H*0.10f,dp(1)*1.15f,cloudy?235:200);
   cloud(cv,W*0.42f,H*0.05f,dp(1)*0.9f,cloudy?220:165);
   if(cloudy)cloud(cv,W*0.62f,H*0.20f,dp(1)*1.05f,235);
   if(code>=3||rain)cloud(cv,W*0.16f,H*0.30f,dp(1)*0.95f,225);
   // precipitation
   if(rain){a.setStyle(Paint.Style.STROKE);a.setStrokeWidth(dp(2));a.setStrokeCap(Paint.Cap.ROUND);a.setColor(0xFFBFE9FF);a.setAlpha(210);
    for(int i=0;i<34;i++){float x=(i*67)%Math.max(1,(int)W),y=H*0.42f+((i*53)%Math.max(1,(int)(H*0.34f)));
     cv.drawLine(x,y,x-dp(4),y+dp(13),a);}
    a.setStyle(Paint.Style.FILL);}
   if(snow){a.setColor(0xFFFFFFFF);a.setAlpha(230);
    for(int i=0;i<36;i++){float x=(i*61)%Math.max(1,(int)W),y=H*0.40f+((i*47)%Math.max(1,(int)(H*0.38f)));cv.drawCircle(x,y,dp(2),a);}}
   if(code>=95){Path bolt=new Path();float bx=W*0.66f,by=H*0.40f;
    bolt.moveTo(bx,by);bolt.lineTo(bx-dp(13),by+dp(30));bolt.lineTo(bx-dp(2),by+dp(30));
    bolt.lineTo(bx-dp(15),by+dp(58));bolt.lineTo(bx+dp(12),by+dp(24));bolt.lineTo(bx+dp(1),by+dp(24));bolt.close();
    a.setColor(0xFFFFD54F);a.setAlpha(255);cv.drawPath(bolt,a);}
   if(code==45||code==48){a.setColor(0xFFFFFFFF);
    for(int i=0;i<4;i++){a.setAlpha(60);cv.drawRoundRect(new RectF(dp(10),H*(0.48f+i*0.11f),W-dp(10),H*(0.48f+i*0.11f)+dp(13)),dp(7),dp(7),a);}}
   // mountain ranges
   Path far=new Path();far.moveTo(0,H);far.lineTo(0,H*0.78f);far.lineTo(W*0.22f,H*0.60f);far.lineTo(W*0.42f,H*0.80f);
   far.lineTo(W*0.62f,H*0.58f);far.lineTo(W*0.82f,H*0.79f);far.lineTo(W,H*0.66f);far.lineTo(W,H);far.close();
   a.setAlpha(255);a.setColor(day?0xFF2E7D8C:0xFF1C3A55);cv.drawPath(far,a);
   // snow caps
   a.setColor(0xFFFFFFFF);a.setAlpha(220);
   Path cap1=new Path();cap1.moveTo(W*0.22f,H*0.60f);cap1.lineTo(W*0.185f,H*0.665f);cap1.lineTo(W*0.255f,H*0.665f);cap1.close();cv.drawPath(cap1,a);
   Path cap2=new Path();cap2.moveTo(W*0.62f,H*0.58f);cap2.lineTo(W*0.585f,H*0.645f);cap2.lineTo(W*0.655f,H*0.645f);cap2.close();cv.drawPath(cap2,a);
   Path near=new Path();near.moveTo(0,H);near.lineTo(0,H*0.90f);near.lineTo(W*0.30f,H*0.74f);near.lineTo(W*0.55f,H*0.92f);
   near.lineTo(W*0.78f,H*0.76f);near.lineTo(W,H*0.88f);near.lineTo(W,H);near.close();
   a.setAlpha(255);a.setColor(day?0xFF14532D:0xFF0C2B26);cv.drawPath(near,a);
   // pine trees on the near ridge
   a.setColor(day?0xFF0B3D20:0xFF06231A);
   for(int i=0;i<7;i++){float tx=W*(0.06f+i*0.14f),ty=H*(0.90f-(i%3)*0.035f);
    Path pine=new Path();pine.moveTo(tx,ty-dp(20));pine.lineTo(tx-dp(7),ty);pine.lineTo(tx+dp(7),ty);pine.close();cv.drawPath(pine,a);
    cv.drawRect(tx-dp(1),ty,tx+dp(1),ty+dp(5),a);}}}

 /** 7-day temperature-range bar: gradient segment inside a track. */
 class TempBar extends View{double mn,mx,lo,hi;
  TempBar(Context c,double mn,double mx,double lo,double hi){super(c);this.mn=mn;this.mx=mx;this.lo=lo;this.hi=hi;}
  protected void onDraw(Canvas cv){super.onDraw(cv);float W=getWidth(),H=getHeight();if(W==0)return;
   Paint pnt=new Paint(Paint.ANTI_ALIAS_FLAG);pnt.setColor(STROKE);
   cv.drawRoundRect(new RectF(0,0,W,H),H/2,H/2,pnt);
   double span=Math.max(1,mx-mn);float x1=(float)((lo-mn)/span*W),x2=(float)((hi-mn)/span*W);
   if(x2-x1<dp(10))x2=Math.min(W,x1+dp(10));
   pnt.setShader(new LinearGradient(x1,0,x2,0,0xFF38BDF8,0xFFF97316,Shader.TileMode.CLAMP));
   cv.drawRoundRect(new RectF(x1,0,x2,H),H/2,H/2,pnt);}}

 /** Smooth 24-hour temperature graph with gradient line + fill. */
 class GraphView extends View{double[]v;String[]l;
  GraphView(Context c,double[]v,String[]l){super(c);this.v=v;this.l=l;}
  protected void onDraw(Canvas cv){super.onDraw(cv);if(v.length==0)return;
   double mn=Double.MAX_VALUE,mx=-Double.MAX_VALUE;for(double x:v){mn=Math.min(mn,x);mx=Math.max(mx,x);}if(mx-mn<2){mx+=1;mn-=1;}
   float W=getWidth(),H=getHeight(),pad=dp(22),top=dp(26),bot=H-dp(28);
   Paint grid=new Paint();grid.setColor(MUTED);grid.setAlpha(60);grid.setStrokeWidth(1);
   for(int i=0;i<=3;i++){float y=top+(bot-top)*i/3;cv.drawLine(pad,y,W-pad,y,grid);}
   float[] xs=new float[v.length],ys=new float[v.length];
   for(int i=0;i<v.length;i++){
    xs[i]=v.length==1?W/2:pad+(W-2*pad)*i/(v.length-1);
    ys[i]=(float)(bot-(v[i]-mn)/(mx-mn)*(bot-top));}
   if(v.length>1){
    Path path=new Path(),area=new Path();path.moveTo(xs[0],ys[0]);area.moveTo(xs[0],bot);area.lineTo(xs[0],ys[0]);
    for(int i=1;i<v.length;i++){float cx=(xs[i-1]+xs[i])/2;path.cubicTo(cx,ys[i-1],cx,ys[i],xs[i],ys[i]);area.cubicTo(cx,ys[i-1],cx,ys[i],xs[i],ys[i]);}
    area.lineTo(xs[v.length-1],bot);area.close();
    Paint fill=new Paint(Paint.ANTI_ALIAS_FLAG);
    fill.setShader(new LinearGradient(0,top,0,bot,0xAA0EA5E9,0x1114B8A6,Shader.TileMode.CLAMP));
    cv.drawPath(area,fill);
    Paint line=new Paint(Paint.ANTI_ALIAS_FLAG);line.setStrokeWidth(dp(3));line.setStyle(Paint.Style.STROKE);
    line.setStrokeJoin(Paint.Join.ROUND);line.setStrokeCap(Paint.Cap.ROUND);
    line.setShader(new LinearGradient(pad,0,W-pad,0,new int[]{0xFF38BDF8,0xFF14B8A6,0xFFF5B921},null,Shader.TileMode.CLAMP));
    cv.drawPath(path,line);}
   Paint txt=new Paint(Paint.ANTI_ALIAS_FLAG);txt.setColor(MUTED);txt.setTextSize(dp(10));txt.setTextAlign(Paint.Align.CENTER);
   Paint val=new Paint(Paint.ANTI_ALIAS_FLAG);val.setColor(TEXT);val.setTextSize(dp(10));val.setTypeface(Typeface.DEFAULT_BOLD);val.setTextAlign(Paint.Align.CENTER);
   Paint dot=new Paint(Paint.ANTI_ALIAS_FLAG);
   // Labels every 4 hours (0,4,8,...) plus the last point: wide spacing,
   // each clamped by its measured width so nothing overlaps or clips.
   java.util.List<Integer> idx=new ArrayList<>();
   for(int i=0;i<v.length;i+=4)idx.add(i);
   if(v.length>1&&idx.get(idx.size()-1)!=v.length-1
     &&v.length-1-idx.get(idx.size()-1)>=3)idx.add(v.length-1);
   for(int i:idx){
    dot.setColor(0xFFFFFFFF);cv.drawCircle(xs[i],ys[i],dp(4),dot);
    dot.setColor(GOLD);cv.drawCircle(xs[i],ys[i],dp(2),dot);
    String tv2=temp(v[i]);float half=val.measureText(tv2)/2;
    float vx=Math.max(half+dp(2),Math.min(W-half-dp(2),xs[i]));
    float vy=ys[i]-dp(10);if(vy<dp(12))vy=ys[i]+dp(18);
    cv.drawText(tv2,vx,vy,val);
    String lab=i<l.length&&l[i]!=null?l[i]:"";
    float lh=txt.measureText(lab)/2;
    float lx=Math.max(lh+dp(2),Math.min(W-lh-dp(2),xs[i]));
    cv.drawText(lab,lx,H-dp(8),txt);}}}
}
