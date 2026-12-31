package com.mashrafe.myweatherapp;
import android.Manifest;import android.app.*;import android.content.*;import android.content.pm.PackageManager;
import android.graphics.*;import android.graphics.drawable.GradientDrawable;import android.location.*;
import android.net.Uri;import android.os.*;import android.text.*;import android.view.*;import android.widget.*;
import org.json.*;import java.net.URLEncoder;import java.text.SimpleDateFormat;import java.util.*;

public class MainActivity extends Activity{
 SharedPreferences p; LinearLayout root,content; int page=0;
 int BG,CARD,TEXT,MUTED,ACCENT,GOLD; boolean fahrenheit;
 JSONObject weather,quake; String place="Dhaka"; double lat=23.8103,lon=90.4125; long fetchedAt=0; boolean offline=false;
 String[] tabs={"🏠 Home","📅 Forecast","⚠️ Disaster","📍 Places","⚙️ Settings"};

 int dp(int v){return (int)(v*getResources().getDisplayMetrics().density);}
 void theme(){String t=p.getString("theme","Dark");boolean sysDark=(getResources().getConfiguration().uiMode&32)!=0;
  if(t.equals("Light")||(t.equals("System")&&!sysDark)){BG=0xFFF0FDF4;CARD=0xFFFFFFFF;TEXT=0xFF0B2E1A;MUTED=0xFF4B6355;}
  else if(t.equals("Mid")){BG=0xFF123B2A;CARD=0xFF1B4D36;TEXT=0xFFFFFFFF;MUTED=0xFFC7E8D4;}
  else{BG=0xFF04241A;CARD=0xFF0A3A2A;TEXT=0xFFFFFFFF;MUTED=0xFFB7D8C6;}
  ACCENT=0xFF10B981;GOLD=0xFFD4AF37;}
 GradientDrawable bg(int c,int r){GradientDrawable g=new GradientDrawable();g.setColor(c);g.setCornerRadius(dp(r));return g;}
 TextView tv(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(Typeface.DEFAULT_BOLD);t.setLineSpacing(0,1.15f);return t;}
 LinearLayout card(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);l.setBackground(bg(CARD,16));l.setPadding(dp(14),dp(12),dp(14),dp(12));
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(dp(12),dp(6),dp(12),dp(6));l.setLayoutParams(lp);return l;}
 Button btn(String s,boolean gold){Button b=new Button(this);b.setText(s);b.setTextSize(14);b.setAllCaps(false);b.setTextColor(gold?0xFF1A1200:0xFFFFFFFF);b.setBackground(bg(gold?GOLD:ACCENT,12));b.setPadding(dp(12),dp(8),dp(12),dp(8));return b;}
 void addBtn(LinearLayout parent,String s,boolean gold,View.OnClickListener c){Button b=btn(s,gold);b.setOnClickListener(c);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(5),0,dp(5));parent.addView(b,lp);}
 String temp(double c){return fahrenheit?Math.round(c*9/5+32)+"°F":Math.round(c)+"°C";}
 String cond(int code){if(code==0)return "☀️ পরিষ্কার আকাশ";if(code<=2)return "🌤️ আংশিক মেঘলা";if(code==3)return "☁️ মেঘলা";if(code==45||code==48)return "🌫️ কুয়াশা";if(code>=51&&code<=57)return "🌦️ হালকা বৃষ্টি";if(code>=61&&code<=67)return "🌧️ বৃষ্টি";if(code>=71&&code<=77)return "❄️ তুষার";if(code>=80&&code<=82)return "🌧️ ভারী বৃষ্টি";if(code>=95)return "⛈️ বজ্রসহ বৃষ্টি";return "🌡️ আবহাওয়া";}
 String windDir(double d){String[]s={"উত্তর","উত্তর-পূর্ব","পূর্ব","দক্ষিণ-পূর্ব","দক্ষিণ","দক্ষিণ-পশ্চিম","পশ্চিম","উত্তর-পশ্চিম"};return s[(int)Math.round(d/45)%8];}
 String moon(){double age=((System.currentTimeMillis()/86400000.0)-10962.0)%29.53;if(age<0)age+=29.53;
  if(age<1.8)return "🌑 অমাবস্যা";if(age<7.4)return "🌒 বাঁকা চাঁদ";if(age<9.2)return "🌓 অর্ধচাঁদ";if(age<14.8)return "🌔 বাড়ন্ত চাঁদ";if(age<16.6)return "🌕 পূর্ণিমা";if(age<22.1)return "🌖 কমন্ত চাঁদ";if(age<23.9)return "🌗 অর্ধচাঁদ";return "🌘 বাঁকা চাঁদ";}

 protected void onCreate(Bundle b){super.onCreate(b);p=getSharedPreferences("w",0);theme();
  place=p.getString("place","Dhaka");lat=Double.parseDouble(p.getString("lat","23.8103"));lon=Double.parseDouble(p.getString("lon","90.4125"));
  fahrenheit=p.getBoolean("fahrenheit",false);
  if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},3);
  UpdateChecker.schedule(this);splash();
  String cache=p.getString("cache","");if(!cache.isEmpty()){try{weather=new JSONObject(cache);fetchedAt=p.getLong("cacheAt",0);offline=true;}catch(Exception ignored){}}
  fetchAll();
  if(getIntent()!=null&&getIntent().getBooleanExtra("open_update",false))new Handler().postDelayed(this::showUpdate,4600);
  else if(p.getBoolean("autoupd",true))new Handler().postDelayed(()->UpdateChecker.check(this,(n,v,notes,url)->{if(n)showUpdate();}),4600);
 }
 protected void onNewIntent(Intent i){super.onNewIntent(i);if(i.getBooleanExtra("open_update",false))showUpdate();}
 void splash(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);l.setGravity(Gravity.CENTER);l.setBackgroundColor(BG);l.setPadding(dp(30),dp(30),dp(30),dp(30));
  ImageView iv=new ImageView(this);iv.setImageResource(R.mipmap.ic_launcher);l.addView(iv,new LinearLayout.LayoutParams(dp(110),dp(110)));
  TextView t=tv("My Weather App",28,TEXT,true);t.setGravity(Gravity.CENTER);l.addView(t);
  TextView s=tv("Welcome • আবহাওয়া, Alert ও দুর্যোগের তথ্য",15,MUTED,false);s.setGravity(Gravity.CENTER);l.addView(s);
  ProgressBar pb=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);pb.setMax(100);
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(8));lp.setMargins(0,dp(24),0,0);l.addView(pb,lp);
  setContentView(l);Handler h=new Handler();long start=System.currentTimeMillis();
  Runnable r=new Runnable(){public void run(){int pr=(int)Math.min(100,(System.currentTimeMillis()-start)/40);pb.setProgress(pr);if(pr<100)h.postDelayed(this,50);else showMain();}};
  h.post(r);l.setOnClickListener(v->{h.removeCallbacks(r);showMain();});}
 void showMain(){theme();root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(BG);
  LinearLayout top=new LinearLayout(this);top.setOrientation(LinearLayout.HORIZONTAL);top.setGravity(Gravity.CENTER_VERTICAL);top.setPadding(dp(14),dp(10),dp(14),dp(6));
  Button menu=btn("☰",false);menu.setTextSize(18);menu.setOnClickListener(v->menuDialog());top.addView(menu);
  ImageView iv=new ImageView(this);iv.setImageResource(R.mipmap.ic_launcher);top.addView(iv,new LinearLayout.LayoutParams(dp(38),dp(38)));
  LinearLayout tt=new LinearLayout(this);tt.setOrientation(LinearLayout.VERTICAL);tt.setPadding(dp(10),0,0,0);
  tt.addView(tv("My Weather App",19,TEXT,true));tt.addView(tv("📍 "+place,13,MUTED,false));top.addView(tt,new LinearLayout.LayoutParams(0,-2,1));
  Button rf=btn("↻",false);rf.setOnClickListener(v->{fetchAll();toast("Update হচ্ছে…");});top.addView(rf);
  root.addView(top);
  ScrollView sv=new ScrollView(this);content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(0,dp(4),0,dp(16));sv.addView(content);
  root.addView(sv,new LinearLayout.LayoutParams(-1,0,1));
  LinearLayout nav=new LinearLayout(this);nav.setOrientation(LinearLayout.HORIZONTAL);nav.setBackground(bg(CARD,0));nav.setPadding(dp(4),dp(6),dp(4),dp(8));
  for(int i=0;i<tabs.length;i++){final int idx=i;Button b=new Button(this);b.setText(tabs[i]);b.setTextSize(11);b.setAllCaps(false);b.setTextColor(page==i?0xFFFFFFFF:MUTED);b.setBackground(bg(page==i?ACCENT:CARD,10));b.setOnClickListener(v->{page=idx;showMain();});nav.addView(b,new LinearLayout.LayoutParams(0,-2,1));}
  root.addView(nav);setContentView(root);render();}
 void menuDialog(){String[] items={"🏠 Home","📅 Forecast","⚠️ Disaster / Earthquake","📍 Places / GPS","🔔 Alert Settings","⭐ সব Feature","⚙️ Settings","👨‍💻 Developer Info"};
  new AlertDialog.Builder(this).setTitle("☰ Menu — সব Feature").setItems(items,(d,w)->{
   if(w<5){page=w;showMain();}
   else if(w==5)allFeatures();
   else if(w==6){page=4;showMain();}
   else{page=4;showMain();toast("Developer Info নিচে আছে");}}).setNegativeButton("বন্ধ করুন",null).show();}
 void tiles(){LinearLayout l=card();l.addView(tv("⚡ Quick Menu",16,TEXT,true));
  String[][] t={{"📅","Forecast","1"},{"⚠️","Disaster","2"},{"📍","Places","3"},{"⚙️","Settings","4"}};
  LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);
  for(String[]x:t){Button b=btn(x[0]+"\n"+x[1],false);b.setTextSize(13);int idx=Integer.parseInt(x[2]);
   b.setOnClickListener(v->{page=idx;showMain();});
   LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(64),1);lp.setMargins(dp(3),dp(4),dp(3),dp(4));row.addView(b,lp);}
  l.addView(row);content.addView(l);}
 void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
 void render(){if(content==null)return;content.removeAllViews();
  if(page==0)home();else if(page==1)forecast();else if(page==2)disaster();else if(page==3)places();else settings();}
 JSONObject cur(){return weather==null?null:weather.optJSONObject("current");}
 void home(){JSONObject c=cur();
  LinearLayout hero=card();hero.setGravity(Gravity.CENTER_HORIZONTAL);
  if(c==null){hero.addView(tv("আবহাওয়া লোড হচ্ছে…",18,TEXT,true));hero.addView(tv("Internet থাকলে কিছুক্ষণের মধ্যে আসবে। জায়গা বাছতে Places-এ যান।",14,MUTED,false));}
  else{hero.addView(tv(cond(c.optInt("weather_code")),17,MUTED,true));
   TextView big=tv(temp(c.optDouble("temperature_2m")),56,TEXT,true);big.setGravity(Gravity.CENTER);hero.addView(big);
   hero.addView(tv("অনুভূত "+temp(c.optDouble("apparent_temperature"))+"  •  📍 "+place,15,TEXT,false));
   JSONObject d=weather.optJSONObject("daily");
   if(d!=null&&d.optJSONArray("temperature_2m_max")!=null)hero.addView(tv("আজ সর্বোচ্চ "+temp(d.optJSONArray("temperature_2m_max").optDouble(0))+" • সর্বনিম্ন "+temp(d.optJSONArray("temperature_2m_min").optDouble(0))+" • বৃষ্টি "+d.optJSONArray("precipitation_probability_max").optInt(0)+"%",14,MUTED,false));
   if(offline)hero.addView(tv("⚠️ Offline — শেষ save করা তথ্য ("+new SimpleDateFormat("dd MMM, h:mm a",Locale.ENGLISH).format(new Date(fetchedAt))+")",12,GOLD,false));
  }
  content.addView(hero);tiles();
  // alert banner from data
  if(c!=null){String alert=alertText(c);if(alert!=null){LinearLayout a=card();a.setBackground(bg(0xFF7C2D12,16));a.addView(tv("⚠️ Alert",16,0xFFFFFFFF,true));a.addView(tv(alert,14,0xFFFFFFFF,false));content.addView(a);}}
  // search feature
  LinearLayout sc=card();sc.addView(tv("🔎 Feature খুঁজুন",16,TEXT,true));
  EditText et=new EditText(this);et.setHint("যেমন: earthquake, forecast, alert");et.setTextColor(TEXT);et.setHintTextColor(MUTED);sc.addView(et);
  LinearLayout res=new LinearLayout(this);res.setOrientation(LinearLayout.VERTICAL);sc.addView(res);
  String[][] feats={{"📅 Forecast","1"},{"⚠️ Disaster / Earthquake","2"},{"📍 Places / GPS","3"},{"⚙️ Settings","4"},{"🌡️ Details","0"}};
  et.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int b,int c){}public void onTextChanged(CharSequence s,int a,int b,int c){res.removeAllViews();String q=s.toString().toLowerCase();if(q.isEmpty())return;for(String[]f:feats)if(f[0].toLowerCase().contains(q))addBtn(res,f[0],false,v->{page=Integer.parseInt(f[1]);showMain();});}public void afterTextChanged(Editable s){}});
  content.addView(sc);
  details();alertToggles();}
 String alertText(JSONObject c){int code=c.optInt("weather_code");double t=c.optDouble("temperature_2m"),w=c.optDouble("wind_speed_10m"),g=c.optDouble("wind_gusts_10m");
  if(code>=95)return "বজ্রপাতসহ বৃষ্টি হচ্ছে। খোলা জায়গা ও গাছের নিচে থাকবেন না।";
  if(w>=50||g>=70)return "প্রবল বাতাস/ঝড়ের ঝুঁকি। বাইরে সাবধানে চলুন।";
  if(t>=38)return "তাপপ্রবাহের ঝুঁকি। পানি পান করুন, রোদ এড়িয়ে চলুন।";
  if(t<=10)return "শৈত্যপ্রবাহের ঝুঁকি। গরম কাপড় পরুন।";
  if(code==45||code==48)return "ঘন কুয়াশা। রাস্তায় ধীরে চলুন।";
  JSONObject d=weather.optJSONObject("daily");if(d!=null&&d.optJSONArray("precipitation_probability_max")!=null&&d.optJSONArray("precipitation_probability_max").optInt(0)>=80)return "আজ ভারী বৃষ্টির সম্ভাবনা বেশি। ছাতা সঙ্গে রাখুন।";
  return null;}
 void details(){JSONObject c=cur();if(c==null)return;LinearLayout l=card();l.addView(tv("🌡️ Details",17,TEXT,true));
  JSONObject d=weather.optJSONObject("daily");String sun="",uv="";
  if(d!=null&&d.optJSONArray("sunrise")!=null){sun="🌅 সূর্যোদয় "+timeOnly(d.optJSONArray("sunrise").optString(0))+" • 🌇 সূর্যাস্ত "+timeOnly(d.optJSONArray("sunset").optString(0));uv="☀️ UV Index (সর্বোচ্চ) "+Math.round(d.optJSONArray("uv_index_max").optDouble(0));}
  String[] rows={
   "💨 বাতাস "+Math.round(c.optDouble("wind_speed_10m"))+" km/h ("+windDir(c.optDouble("wind_direction_10m"))+") • ঝোড়ো "+Math.round(c.optDouble("wind_gusts_10m"))+" km/h",
   "💧 আর্দ্রতা "+c.optInt("relative_humidity_2m")+"%  •  🌧️ বৃষ্টি এখন "+c.optDouble("precipitation")+" mm",
   "🧭 বায়ুচাপ "+Math.round(c.optDouble("pressure_msl"))+" hPa  •  ☁️ মেঘ "+c.optInt("cloud_cover")+"%",
   sun,uv,"🌙 চাঁদ: "+moon(),
   "📍 অবস্থান "+String.format(Locale.ENGLISH,"%.3f, %.3f",lat,lon)};
  for(String r:rows)if(!r.isEmpty()){TextView t=tv(r,14,TEXT,false);t.setPadding(0,dp(4),0,dp(4));l.addView(t);}
  content.addView(l);}
 String timeOnly(String s){int i=s.indexOf('T');return i>=0?s.substring(i+1):s;}
 void alertToggles(){LinearLayout l=card();l.addView(tv("🔔 Alert চালু/বন্ধ",17,TEXT,true));
  String[][] a={{"rain","🌧️ বৃষ্টি"},{"storm","🌪️ ঝড়"},{"lightning","⚡ বজ্রপাত"},{"heat","🥵 তাপপ্রবাহ"},{"cold","🥶 শৈত্যপ্রবাহ"},{"fog","🌫️ কুয়াশা"},{"quake","🌍 ভূমিকম্প"}};
  for(String[]x:a){LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(Gravity.CENTER_VERTICAL);
   row.addView(tv(x[1],15,TEXT,false),new LinearLayout.LayoutParams(0,-2,1));
   Switch sw=new Switch(this);sw.setChecked(p.getBoolean("alert_"+x[0],true));
   sw.setOnCheckedChangeListener((v,chk)->p.edit().putBoolean("alert_"+x[0],chk).apply());row.addView(sw);l.addView(row);}
  l.addView(tv("Alert আসে app খুললে/refresh হলে তথ্য যাচাই করে। ভূমিকম্প আগে থেকে বলা যায় না; হওয়ার পর তথ্য এলে alert যাবে।",12,MUTED,false));
  content.addView(l);}

 void forecast(){LinearLayout l=card();l.addView(tv("📅 Forecast — "+place,17,TEXT,true));
  if(weather==null){l.addView(tv("তথ্য লোড হচ্ছে…",14,MUTED,false));content.addView(l);return;}
  JSONObject h=weather.optJSONObject("hourly"),d=weather.optJSONObject("daily");
  l.addView(tv("আগামী ২৪ ঘণ্টার তাপমাত্রা",15,TEXT,true));
  if(h!=null){JSONArray times=h.optJSONArray("time"),temps=h.optJSONArray("temperature_2m"),pp=h.optJSONArray("precipitation_probability");
   String now=new SimpleDateFormat("yyyy-MM-dd'T'HH",Locale.ENGLISH).format(new Date());int start=0;
   for(int i=0;i<times.length();i++)if(times.optString(i).startsWith(now)){start=i;break;}
   final double[] vals=new double[24];final String[] labs=new String[24];
   for(int i=0;i<24&&start+i<temps.length();i++){vals[i]=temps.optDouble(start+i);String tt=timeOnly(times.optString(start+i));labs[i]=tt.length()>=2?tt.substring(0,2):tt;}
   GraphView g=new GraphView(this,vals,labs,fahrenheit);l.addView(g,new LinearLayout.LayoutParams(-1,dp(170)));
   HorizontalScrollView hs=new HorizontalScrollView(this);LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);
   for(int i=0;i<24&&start+i<temps.length();i++){LinearLayout cell=new LinearLayout(this);cell.setOrientation(LinearLayout.VERTICAL);cell.setGravity(Gravity.CENTER);cell.setPadding(dp(8),dp(6),dp(8),dp(6));
    cell.addView(tv(timeOnly(times.optString(start+i)),12,MUTED,false));cell.addView(tv(temp(temps.optDouble(start+i)),15,TEXT,true));
    cell.addView(tv("🌧️"+(pp==null?0:pp.optInt(start+i))+"%",12,MUTED,false));row.addView(cell);}
   hs.addView(row);l.addView(hs);}
  content.addView(l);
  LinearLayout w=card();w.addView(tv("৭ দিনের Forecast",17,TEXT,true));
  if(d!=null&&d.optJSONArray("time")!=null){JSONArray days=d.optJSONArray("time");for(int i=0;i<days.length();i++){
   LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(0,dp(6),0,dp(6));
   String day=i==0?"আজ":dayName(days.optString(i));
   row.addView(tv(day,15,TEXT,true),new LinearLayout.LayoutParams(0,-2,1.2f));
   row.addView(tv(cond(d.optJSONArray("weather_code").optInt(i)),13,MUTED,false),new LinearLayout.LayoutParams(0,-2,1.6f));
   row.addView(tv(temp(d.optJSONArray("temperature_2m_min").optDouble(i))+" / "+temp(d.optJSONArray("temperature_2m_max").optDouble(i)),14,TEXT,true));
   row.addView(tv("  🌧️"+d.optJSONArray("precipitation_probability_max").optInt(i)+"%",13,MUTED,false));
   w.addView(row);}}
  w.addView(tv("Source: Open-Meteo",12,MUTED,false));content.addView(w);}
 String dayName(String date){try{Date dt=new SimpleDateFormat("yyyy-MM-dd",Locale.ENGLISH).parse(date);return new SimpleDateFormat("EEE dd MMM",Locale.ENGLISH).format(dt);}catch(Exception e){return date;}}

 void disaster(){LinearLayout l=card();l.addView(tv("⚠️ প্রাকৃতিক দুর্যোগ — Information ও Alert",17,TEXT,true));
  l.addView(tv("ভূমিকম্প আগে থেকে নিশ্চিত বলা যায় না। হওয়ার পর USGS তথ্য এলে এখানে magnitude, জায়গা ও দূরত্ব দেখাবে।",13,MUTED,false));
  content.addView(l);
  LinearLayout q=card();q.addView(tv("🌍 সাম্প্রতিক ভূমিকম্প (শেষ ২৪ ঘণ্টা, M2.5+)",16,TEXT,true));
  if(quake==null)q.addView(tv("তথ্য লোড হচ্ছে… Internet না থাকলে পরে আবার চেষ্টা করুন।",14,MUTED,false));
  else{JSONArray f=quake.optJSONArray("features");int shown=0;
   if(f!=null)for(int i=0;i<f.length()&&shown<15;i++){JSONObject pr=f.optJSONObject(i).optJSONObject("properties");JSONArray co=f.optJSONObject(i).optJSONObject("geometry").optJSONArray("coordinates");
    double dist=haversine(lat,lon,co.optDouble(1),co.optDouble(0));
    String when=new SimpleDateFormat("dd MMM, h:mm a",Locale.ENGLISH).format(new Date(pr.optLong("time")));
    TextView t=tv("M"+String.format(Locale.ENGLISH,"%.1f",pr.optDouble("mag"))+" • "+pr.optString("place")+"\n"+when+" • আপনার জায়গা থেকে প্রায় "+Math.round(dist)+" km",14,TEXT,false);
    t.setPadding(0,dp(6),0,dp(6));q.addView(t);shown++;}
   if(shown==0)q.addView(tv("শেষ ২৪ ঘণ্টায় M2.5+ ভূমিকম্পের তথ্য নেই।",14,MUTED,false));
   q.addView(tv("Source: USGS Earthquake Catalog",12,MUTED,false));}
  content.addView(q);
  String[][] guides={
   {"🌍 ভূমিকম্প","কাঁপুনি হলে টেবিলের নিচে আশ্রয় নিন, মাথা ঢাকুন। লিফট ব্যবহার করবেন না। কাঁপুনি থামলে খোলা জায়গায় যান।"},
   {"🌪️ ঝড় / ঘূর্ণিঝড়","ঘরে থাকুন, জানালা থেকে দূরে থাকুন। আশ্রয়কেন্দ্রের নির্দেশ মানুন।"},
   {"🌊 বন্যা","বন্যার পানিতে হাঁটবেন না। বিদ্যুৎ সংযোগ থেকে সাবধান। উঁচু জায়গায় যান।"},
   {"⚡ বজ্রপাত","খোলা মাঠ, গাছ ও পানির কাছ থেকে দূরে থাকুন। ঘরের ভিতরে থাকুন।"},
   {"🥵 তাপপ্রবাহ","বেশি পানি পান করুন, দুপুরের রোদ এড়িয়ে চলুন।"},
   {"🥶 শৈত্যপ্রবাহ","গরম কাপড় পরুন, বয়স্ক ও শিশুদের খেয়াল রাখুন।"},
   {"🌫️ কুয়াশা","রাস্তায় ধীরে চলুন, হেডলাইট জ্বালান।"},
   {"🌊 সুনামি","সমুদ্রতীরে শক্তিশালী ভূমিকম্প হলে সঙ্গে সঙ্গে উঁচু জায়গায় যান।"},
   {"🔥 দাবানল / আগুন","ধোঁয়া থেকে দূরে যান, জরুরি নম্বরে কল করুন।"},
   {"🏔️ ভূমিধস","পাহাড়ি ঢাল ও ফাটল ধরা জায়গা এড়িয়ে চলুন।"}};
  LinearLayout g=card();g.addView(tv("🛡️ নিরাপত্তা Guide",17,TEXT,true));
  for(String[]x:guides){g.addView(tv(x[0],15,TEXT,true));TextView t=tv(x[1],14,MUTED,false);t.setPadding(0,0,0,dp(8));g.addView(t);}
  g.addView(tv("🚨 জরুরি সেবা (বাংলাদেশ): 999",15,GOLD,true));content.addView(g);alertToggles();}
 double haversine(double la1,double lo1,double la2,double lo2){double R=6371,dLa=Math.toRadians(la2-la1),dLo=Math.toRadians(lo2-lo1);
  double a=Math.sin(dLa/2)*Math.sin(dLa/2)+Math.cos(Math.toRadians(la1))*Math.cos(Math.toRadians(la2))*Math.sin(dLo/2)*Math.sin(dLo/2);
  return R*2*Math.atan2(Math.sqrt(a),Math.sqrt(1-a));}

 void places(){LinearLayout l=card();l.addView(tv("📍 জায়গা বাছুন",17,TEXT,true));
  l.addView(tv("এখন: "+place,15,TEXT,false));
  EditText et=new EditText(this);et.setHint("জায়গার নাম লিখুন (যেমন: Chattogram)");et.setTextColor(TEXT);et.setHintTextColor(MUTED);l.addView(et);
  LinearLayout res=new LinearLayout(this);res.setOrientation(LinearLayout.VERTICAL);l.addView(res);
  addBtn(l,"🔎 Search",false,v->{String q=et.getText().toString().trim();if(q.isEmpty())return;res.removeAllViews();res.addView(tv("খুঁজছি…",14,MUTED,false));
   new Thread(()->{try{String s=UpdateChecker.http("https://geocoding-api.open-meteo.com/v1/search?count=8&language=en&name="+URLEncoder.encode(q,"UTF-8"));
    JSONArray a=new JSONObject(s).optJSONArray("results");
    runOnUiThread(()->{res.removeAllViews();if(a==null||a.length()==0){res.addView(tv("জায়গা পাওয়া যায়নি।",14,MUTED,false));return;}
     for(int i=0;i<a.length();i++){JSONObject o=a.optJSONObject(i);String name=o.optString("name")+(o.has("admin1")?", "+o.optString("admin1"):"")+", "+o.optString("country");
      addBtn(res,"📍 "+name,false,vv->setPlace(name,o.optDouble("latitude"),o.optDouble("longitude")));}});
   }catch(Exception e){runOnUiThread(()->{res.removeAllViews();res.addView(tv("Search হয়নি। Internet দেখুন।",14,MUTED,false));});}}).start();});
  addBtn(l,"🎯 GPS দিয়ে আমার জায়গা",true,v->gps());
  addBtn(l,"⭐ এখনকার জায়গা Favourite করুন",false,v->{Set<String> fav=new HashSet<>(p.getStringSet("fav",new HashSet<>()));fav.add(place+"|"+lat+"|"+lon);p.edit().putStringSet("fav",fav).apply();toast("Favourite হয়েছে ⭐");showMain();});
  content.addView(l);
  LinearLayout f=card();f.addView(tv("⭐ Favourite জায়গা",16,TEXT,true));
  Set<String> fav=p.getStringSet("fav",new HashSet<>());if(fav.isEmpty())f.addView(tv("এখনো কোনো favourite নেই।",14,MUTED,false));
  for(String s:new TreeSet<>(fav)){String[]parts=s.split("\\|");if(parts.length<3)continue;
   addBtn(f,"📍 "+parts[0],false,v->setPlace(parts[0],Double.parseDouble(parts[1]),Double.parseDouble(parts[2])));}
  content.addView(f);
  LinearLayout r=card();r.addView(tv("🕘 Recent জায়গা",16,TEXT,true));
  String rec=p.getString("recent","");if(rec.isEmpty())r.addView(tv("এখনো নেই।",14,MUTED,false));
  else for(String s:rec.split("\n")){String[]parts=s.split("\\|");if(parts.length<3)continue;
   addBtn(r,"📍 "+parts[0],false,v->setPlace(parts[0],Double.parseDouble(parts[1]),Double.parseDouble(parts[2])));}
  content.addView(r);}
 void setPlace(String name,double la,double lo){place=name;lat=la;lon=lo;
  String entry=name+"|"+la+"|"+lo;List<String> list=new ArrayList<>();
  for(String s:p.getString("recent","").split("\n"))if(!s.isEmpty()&&!s.equals(entry))list.add(s);
  list.add(0,entry);while(list.size()>8)list.remove(list.size()-1);
  p.edit().putString("place",name).putString("lat",""+la).putString("lon",""+lo).putString("recent",TextUtils.join("\n",list)).apply();
  page=0;fetchAll();showMain();toast("📍 "+name);}
 void gps(){if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},5);toast("Location permission দিন, তারপর আবার চাপুন");return;}
  LocationManager lm=(LocationManager)getSystemService(LOCATION_SERVICE);
  try{Location loc=lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);if(loc==null)loc=lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
   if(loc!=null){setPlace("আমার জায়গা (GPS)",loc.getLatitude(),loc.getLongitude());return;}
   toast("GPS খুঁজছি…");lm.requestSingleUpdate(LocationManager.NETWORK_PROVIDER,new LocationListener(){
    public void onLocationChanged(Location l){setPlace("আমার জায়গা (GPS)",l.getLatitude(),l.getLongitude());}
    public void onStatusChanged(String s,int i,Bundle b){}public void onProviderEnabled(String s){}public void onProviderDisabled(String s){}},Looper.getMainLooper());
  }catch(Exception e){toast("GPS পাওয়া যায়নি");}}

 void settings(){LinearLayout l=card();l.addView(tv("⚙️ Settings",17,TEXT,true));
  l.addView(tv("তাপমাত্রার একক",15,TEXT,true));
  LinearLayout u=new LinearLayout(this);u.setOrientation(LinearLayout.HORIZONTAL);
  Button c=btn("°C Celsius",!fahrenheit),f=btn("°F Fahrenheit",fahrenheit);
  c.setOnClickListener(v->{fahrenheit=false;p.edit().putBoolean("fahrenheit",false).apply();showMain();});
  f.setOnClickListener(v->{fahrenheit=true;p.edit().putBoolean("fahrenheit",true).apply();showMain();});
  u.addView(c,new LinearLayout.LayoutParams(0,-2,1));u.addView(f,new LinearLayout.LayoutParams(0,-2,1));l.addView(u);
  l.addView(tv("Theme",15,TEXT,true));
  LinearLayout th=new LinearLayout(this);th.setOrientation(LinearLayout.HORIZONTAL);
  for(String name:new String[]{"Dark","Mid","Light","System"}){Button b=btn(name,name.equals(p.getString("theme","Dark")));b.setTextSize(12);
   b.setOnClickListener(v->{p.edit().putString("theme",name).apply();showMain();});th.addView(b,new LinearLayout.LayoutParams(0,-2,1));}
  l.addView(th);
  LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(Gravity.CENTER_VERTICAL);
  row.addView(tv("🔔 Notification",15,TEXT,false),new LinearLayout.LayoutParams(0,-2,1));
  Switch ns=new Switch(this);ns.setChecked(p.getBoolean("notif",true));ns.setOnCheckedChangeListener((v,chk)->p.edit().putBoolean("notif",chk).apply());row.addView(ns);l.addView(row);
  LinearLayout row2=new LinearLayout(this);row2.setOrientation(LinearLayout.HORIZONTAL);row2.setGravity(Gravity.CENTER_VERTICAL);
  row2.addView(tv("🔄 Auto Update Check",15,TEXT,false),new LinearLayout.LayoutParams(0,-2,1));
  Switch us=new Switch(this);us.setChecked(p.getBoolean("autoupd",true));us.setOnCheckedChangeListener((v,chk)->p.edit().putBoolean("autoupd",chk).apply());row2.addView(us);l.addView(row2);
  addBtn(l,"🔄 এখন Update Check করুন",false,v->UpdateChecker.check(this,(n,ver,notes,url)->{if(n)showUpdate();else toast("আপনি latest version-এ আছেন ✅");}));
  addBtn(l,"⭐ সব Feature",false,v->allFeatures());
  addBtn(l,"🛡️ Privacy",false,v->dialog("Privacy","আপনার জায়গা, favourite ও settings শুধু এই ফোনেই থাকে। আবহাওয়ার জন্য Open-Meteo ও ভূমিকম্পের জন্য USGS-এ শুধু জায়গার coordinates যায়। কোনো personal তথ্য পাঠানো হয় না।"));
  addBtn(l,"🐞 Bug Report",false,v->{Intent i=new Intent(Intent.ACTION_SENDTO,Uri.parse("mailto:whyitworks.science@gmail.com?subject="+Uri.encode("My Weather App Bug Report v"+UpdateChecker.cur(this))));try{startActivity(i);}catch(Exception e){toast("Email app পাওয়া যায়নি");}});
  content.addView(l);developer();}
 void allFeatures(){dialog("⭐ সব Feature","🏠 Home: এখনকার তাপমাত্রা, অবস্থা, alert banner, feature search\n🌡️ Details: বাতাস, আর্দ্রতা, চাপ, মেঘ, UV, সূর্যোদয়-সূর্যাস্ত, চাঁদ\n📅 Forecast: ২৪ ঘণ্টার graph ও list, ৭ দিনের forecast\n🔔 Alert: বৃষ্টি, ঝড়, বজ্রপাত, তাপ, ঠান্ডা, কুয়াশা, ভূমিকম্প\n⚠️ Disaster: ভূমিকম্প information, দূরত্ব, নিরাপত্তা guide, জরুরি নম্বর\n📍 Places: search, GPS, favourite, recent\n⚙️ Settings: °C/°F, Dark/Mid/Light/System, notification, auto update\n📴 Offline: শেষ save করা আবহাওয়া দেখায়\n🔄 Update: নতুন version এলে popup ও notification, app-এর ভিতরেই download/install");}
 void dialog(String title,String msg){new AlertDialog.Builder(this).setTitle(title).setMessage(msg).setPositiveButton("OK",null).show();}
 void developer(){LinearLayout l=card();l.setGravity(Gravity.CENTER_HORIZONTAL);
  l.addView(tv("DESIGNED & DEVELOPED BY",12,MUTED,true));
  ImageView iv=new ImageView(this);iv.setImageResource(R.drawable.developer);iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(92),dp(92));lp.setMargins(0,dp(8),0,dp(8));l.addView(iv,lp);
  l.addView(tv("Md. Mashrafe Fardoush",19,TEXT,true));
  l.addView(tv("My Weather App • Version "+UpdateChecker.cur(this)+" • Android\n© 2026",13,MUTED,false));
  content.addView(l);
  LinearLayout a=card();a.addView(tv("📱 আমার অন্য App",17,TEXT,true));
  String[][] apps={
   {"1","My Strength Builder","You are stronger than the urge.","Open Now","https://github.com/Mashrafe0274/my-strength-builder-updates/releases/latest"},
   {"2","My Step Counter","Walk daily, stay healthy.","Open Now","https://github.com/Mashrafe0274/MyStepCounter/releases/latest/download/MyStepCounter.apk"},
   {"3","My Expense","Track easily, spend wisely.","Open Now","https://github.com/Mashrafe0274/MyExpense/releases/latest/download/MyExpense.apk"},
   {"4","My Social Tracker","All your social followers in one place.","Open Now","https://github.com/Mashrafe0274/MySocialTracker/releases/latest/download/MySocialTracker.apk"},
   {"5","My Gaming App","Play, win, level up.","Play Now","https://github.com/Mashrafe0274/MyGamingApp/releases/latest/download/MyGamingApp.apk"},
   {"6","My GK Master","Grow knowledge, be a Master.","Open Now","https://github.com/Mashrafe0274/MyGKMaster/releases/latest/download/MyGKMaster.apk"}};
  for(String[]x:apps){LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(0,dp(6),0,dp(6));
   LinearLayout t=new LinearLayout(this);t.setOrientation(LinearLayout.VERTICAL);
   t.addView(tv(x[0]+". "+x[1],15,TEXT,true));t.addView(tv(x[2],12,MUTED,false));
   row.addView(t,new LinearLayout.LayoutParams(0,-2,1));
   Button b=btn(x[3],x[3].equals("Play Now"));b.setOnClickListener(v->startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(x[4]))));row.addView(b);a.addView(row);}
  content.addView(a);}

 void fetchAll(){new Thread(()->{try{
   String url="https://api.open-meteo.com/v1/forecast?latitude="+lat+"&longitude="+lon
    +"&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,precipitation,weather_code,cloud_cover,pressure_msl,wind_speed_10m,wind_direction_10m,wind_gusts_10m"
    +"&hourly=temperature_2m,precipitation_probability,weather_code"
    +"&daily=weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset,uv_index_max,precipitation_probability_max,wind_speed_10m_max"
    +"&timezone=auto&forecast_days=7";
   JSONObject w=new JSONObject(UpdateChecker.http(url));weather=w;offline=false;fetchedAt=System.currentTimeMillis();
   p.edit().putString("cache",w.toString()).putLong("cacheAt",fetchedAt).apply();
   maybeAlert(w);
  }catch(Exception e){offline=weather!=null;}
  try{quake=new JSONObject(UpdateChecker.http("https://earthquake.usgs.gov/earthquakes/feed/v1.0/summary/2.5_day.geojson"));maybeQuakeAlert();}catch(Exception ignored){}
  runOnUiThread(this::render);}).start();}
 void notify(String title,String msg,int id){if(!p.getBoolean("notif",true))return;
  NotificationManager nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
  if(Build.VERSION.SDK_INT>=26)nm.createNotificationChannel(new NotificationChannel("weather","Weather Alert",NotificationManager.IMPORTANCE_DEFAULT));
  Intent i=new Intent(this,MainActivity.class);PendingIntent pi=PendingIntent.getActivity(this,id,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
  try{nm.notify(id,new Notification.Builder(this,"weather").setSmallIcon(R.mipmap.ic_launcher).setContentTitle(title).setContentText(msg).setStyle(new Notification.BigTextStyle().bigText(msg)).setContentIntent(pi).setAutoCancel(true).build());}catch(Exception ignored){}}
 void maybeAlert(JSONObject w){JSONObject c=w.optJSONObject("current");if(c==null)return;String a=alertText(c);if(a==null)return;
  int code=c.optInt("weather_code");String key=code>=95?"lightning":(c.optDouble("wind_speed_10m")>=50?"storm":c.optDouble("temperature_2m")>=38?"heat":c.optDouble("temperature_2m")<=10?"cold":(code==45||code==48)?"fog":"rain");
  if(!p.getBoolean("alert_"+key,true))return;
  String day=new SimpleDateFormat("yyyyMMdd",Locale.ENGLISH).format(new Date())+key+place;
  if(day.equals(p.getString("alerted","")))return;p.edit().putString("alerted",day).apply();
  notify("⚠️ Weather Alert — "+place,a,41);}
 void maybeQuakeAlert(){if(quake==null||!p.getBoolean("alert_quake",true))return;JSONArray f=quake.optJSONArray("features");if(f==null||f.length()==0)return;
  JSONObject pr=f.optJSONObject(0).optJSONObject("properties");JSONArray co=f.optJSONObject(0).optJSONObject("geometry").optJSONArray("coordinates");
  double mag=pr.optDouble("mag"),dist=haversine(lat,lon,co.optDouble(1),co.optDouble(0));
  if(mag<5||dist>1500)return;String id=pr.optString("code")+pr.optLong("time");
  if(id.equals(p.getString("quakeAlerted","")))return;p.edit().putString("quakeAlerted",id).apply();
  notify("🌍 ভূমিকম্প Alert","M"+String.format(Locale.ENGLISH,"%.1f",mag)+" • "+pr.optString("place")+" • প্রায় "+Math.round(dist)+" km দূরে",42);}
 public void onRequestPermissionsResult(int req,String[] perms,int[] res){super.onRequestPermissionsResult(req,perms,res);
  if(req==5&&res.length>0&&res[0]==PackageManager.PERMISSION_GRANTED)gps();}
 void showUpdate(){String ver=p.getString("upd_ver",""),notes=p.getString("upd_notes",""),url=p.getString("upd_url","");
  if(ver.isEmpty()){UpdateChecker.check(this,(n,v,nt,u)->{if(n)showUpdate();});return;}
  new AlertDialog.Builder(this).setTitle("🔄 নতুন Update: Version "+ver)
   .setMessage("What Is New In This Version\n\n"+notes)
   .setPositiveButton("Update",(d,w)->UpdateChecker.downloadInstall(this,url))
   .setNegativeButton("Cancel",null).show();}

 class GraphView extends View{double[]v;String[]l;boolean f;
  GraphView(Context c,double[]v,String[]l,boolean f){super(c);this.v=v;this.l=l;this.f=f;}
  protected void onDraw(Canvas cv){super.onDraw(cv);if(v.length==0)return;
   double mn=Double.MAX_VALUE,mx=-Double.MAX_VALUE;for(double x:v){mn=Math.min(mn,x);mx=Math.max(mx,x);}if(mx-mn<2){mx+=1;mn-=1;}
   Paint grid=new Paint();grid.setColor(MUTED);grid.setAlpha(70);grid.setStrokeWidth(1);
   Paint line=new Paint(Paint.ANTI_ALIAS_FLAG);line.setColor(ACCENT);line.setStrokeWidth(dp(3));line.setStyle(Paint.Style.STROKE);line.setStrokeJoin(Paint.Join.ROUND);
   Paint fill=new Paint(Paint.ANTI_ALIAS_FLAG);fill.setColor(ACCENT);fill.setAlpha(45);fill.setStyle(Paint.Style.FILL);
   Paint txt=new Paint(Paint.ANTI_ALIAS_FLAG);txt.setColor(MUTED);txt.setTextSize(dp(10));txt.setTextAlign(Paint.Align.CENTER);
   Paint dot=new Paint(Paint.ANTI_ALIAS_FLAG);dot.setColor(GOLD);
   float W=getWidth(),H=getHeight(),pad=dp(18),top=dp(22),bot=H-dp(24);
   for(int i=0;i<=3;i++){float y=top+(bot-top)*i/3;cv.drawLine(pad,y,W-pad,y,grid);}
   Path path=new Path(),area=new Path();
   for(int i=0;i<v.length;i++){float x=pad+(W-2*pad)*i/(v.length-1);float y=(float)(bot-(v[i]-mn)/(mx-mn)*(bot-top));
    if(i==0){path.moveTo(x,y);area.moveTo(x,bot);area.lineTo(x,y);}else{path.lineTo(x,y);area.lineTo(x,y);}}
   area.lineTo(W-pad,bot);area.close();cv.drawPath(area,fill);cv.drawPath(path,line);
   for(int i=0;i<v.length;i+=3){float x=pad+(W-2*pad)*i/(v.length-1);float y=(float)(bot-(v[i]-mn)/(mx-mn)*(bot-top));
    cv.drawCircle(x,y,dp(3),dot);cv.drawText(temp(v[i]),x,y-dp(8),txt);cv.drawText(l[i]+":00",x,H-dp(6),txt);}}}
}
