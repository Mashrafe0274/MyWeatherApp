package com.mashrafe.myweatherapp;
import android.app.*;import android.content.*;import android.database.Cursor;
import android.net.Uri;import android.os.Build;import android.provider.DocumentsContract;
import org.json.*;import java.io.*;import java.security.MessageDigest;
import java.text.SimpleDateFormat;import java.util.*;

/** Folder backup (Storage Access Framework): the user picks a File
 *  Manager or Google Drive folder once and grants persistable
 *  permission; after that the app overwrites ONE single file,
 *  MyWeatherApp-backup.json, there every day at 9:00 pm Asia/Dhaka
 *  (and on manual backup), even when closed, with no notification.
 *  No new timestamped file is created and nothing is deleted on
 *  each backup, so Google Drive does not keep showing upload
 *  notifications for new files. Inside that one file are two
 *  checksum-protected slots (one JSON envelope per line): the
 *  previous good backup first, then the newest. The new data is
 *  fully validated in memory before the file is touched, and if a
 *  write is cut short or the newest slot is corrupt, the previous
 *  slot in the same file is still restorable. Old timestamped
 *  backup files from earlier versions still restore (migration);
 *  they are cleaned up once, only after the single file is
 *  verified to hold the newest backup. */
public class BackupManager{
 static final String FILE="MyWeatherApp-backup.json";
 static final String TMP="MyWeatherApp-backup.json.tmp";
 static final String PREV="MyWeatherApp-backup.prev.json";
 static final String ACTION="com.mashrafe.myweatherapp.BACKUP_9PM";
 static final int MAX_BYTES=2*1024*1024; // two slots in one file
 static final Object LOCK=new Object();
 static final String[] STR_KEYS={"theme","wind_unit","rain_unit","press_unit"};
 static final String[] BOOL_KEYS={"fahrenheit","notif","autoupd","alert_rain",
  "alert_storm","alert_lightning","alert_heat","alert_cold","alert_fog","alert_quake",
  "alert_bdcyclone","alert_bdflood","alert_bdweather","alert_bdother","alert_fast"};

 public static class Info{
  boolean folderSet=false,permissionOk=false,fileExists=false,fileValid=false,lastOk=false;
  String kind="",folderName="",error="";
  long lastAt=0,fileAt=0;}
 public static class Parsed{
  JSONObject data;long exportedAt=0;String place="";int favCount=0,recentCount=0;
  boolean legacy=false,fromPrev=false;String checksum="";}

 static SharedPreferences prefs(Context c){return c.getSharedPreferences("w",0);}
 static Uri treeUri(Context c){
  String s=prefs(c).getString("backup_tree_uri","");
  return s.isEmpty()?null:Uri.parse(s);}
 public static boolean permissionOk(Context c,Uri tree){
  if(tree==null)return false;
  try{for(UriPermission up:c.getContentResolver().getPersistedUriPermissions())
   if(up.getUri().equals(tree)&&up.isWritePermission())return true;}
  catch(Exception ignored){}
  return false;}
 public static String kindOf(Uri tree){
  String a=tree==null?"":String.valueOf(tree.getAuthority());
  return (a.contains("google.android.apps.docs")||a.contains("drive"))
   ?"Google Drive":"File Manager";}
 public static String fmt(long t){
  if(t<=0)return "এখনো হয়নি";
  SimpleDateFormat f=new SimpleDateFormat("dd MMM yyyy, h:mm a",Locale.ENGLISH);
  f.setTimeZone(TimeZone.getTimeZone("Asia/Dhaka"));
  return f.format(new Date(t));}

 // ---------- build / validate ----------
 static double safeD(String s,double def){
  try{double v=Double.parseDouble(s);
   return Double.isNaN(v)||Double.isInfinite(v)?def:v;}catch(Exception e){return def;}}
 static boolean validCoords(double la,double lo){
  return !Double.isNaN(la)&&!Double.isNaN(lo)&&la>=-90&&la<=90&&lo>=-180&&lo<=180;}
 static Object[] parsePlaceEntry(String s){
  if(s==null)return null;
  int j=s.lastIndexOf('|');if(j<=0)return null;
  int i=s.lastIndexOf('|',j-1);if(i<0)return null;
  String name=s.substring(0,i).trim();
  double la=safeD(s.substring(i+1,j),999),lo=safeD(s.substring(j+1),999);
  if(name.isEmpty()||name.length()>200||!validCoords(la,lo))return null;
  return new Object[]{name,la,lo};}
 static String sha256(String s)throws Exception{
  MessageDigest md=MessageDigest.getInstance("SHA-256");
  StringBuilder hex=new StringBuilder();
  for(byte b:md.digest(s.getBytes("UTF-8")))hex.append(String.format("%02x",b));
  return hex.toString();}
 static JSONObject buildData(Context c)throws Exception{
  SharedPreferences p=prefs(c);
  JSONObject o=new JSONObject();
  o.put("app","MyWeatherApp");
  o.put("version",UpdateChecker.cur(c));
  o.put("exported_at",System.currentTimeMillis());
  o.put("place",p.getString("place","Dhaka"));
  o.put("lat",safeD(p.getString("lat","23.8103"),23.8103));
  o.put("lon",safeD(p.getString("lon","90.4125"),90.4125));
  o.put("recent",p.getString("recent",""));
  List<String> fav=new ArrayList<>(p.getStringSet("fav",new HashSet<>()));
  Collections.sort(fav);
  JSONArray fa=new JSONArray();for(String e:fav)fa.put(e);
  o.put("fav",fa);
  JSONObject st=new JSONObject();
  for(String k:STR_KEYS)st.put(k,p.getString(k,""));
  for(String k:BOOL_KEYS)
   st.put(k,p.getBoolean(k,k.equals("fahrenheit")?false:true));
  o.put("settings",st);
  return o;}
 static String envelope(JSONObject data)throws Exception{
  String inner=data.toString();
  JSONObject o=new JSONObject();
  o.put("app","MyWeatherApp");o.put("format",2);
  o.put("checksum",sha256(inner));o.put("data",inner);
  return o.toString(2);}
 /** One slot = one compact format-2 envelope on a single line. */
 static String envelopeLine(JSONObject data)throws Exception{
  String inner=data.toString();
  JSONObject o=new JSONObject();
  o.put("app","MyWeatherApp");o.put("format",2);
  o.put("checksum",sha256(inner));o.put("data",inner);
  return o.toString();}
 static final String DUAL_HEADER=
  "{\"app\":\"MyWeatherApp\",\"format\":3,\"kind\":\"dual-slot\"}";
 /** Single-file content: header, previous good slot, newest slot.
  *  Previous first, so even a write cut short after truncation
  *  leaves the previous good backup complete and restorable. */
 static String dualText(String prevSlot,String newSlot){
  StringBuilder b=new StringBuilder(DUAL_HEADER);
  if(prevSlot!=null&&!prevSlot.isEmpty())b.append("\n").append(prevSlot);
  if(newSlot!=null&&!newSlot.isEmpty())b.append("\n").append(newSlot);
  return b.append("\n").toString();}
 /** Parse + fully validate. Throws on anything corrupt; nothing is
  *  applied unless this returns. Legacy v1 export files (no
  *  checksum envelope) are accepted but held to the same checks. */
 public static Parsed parseAndValidate(String text)throws Exception{
  if(text==null||text.length()>MAX_BYTES)throw new Exception("bad size");
  String t=text.trim();
  if(t.isEmpty())throw new Exception("empty");
  if(isDualText(t))return parseDual(t);
  try{return parseSingle(t);}
  catch(Exception e){
   // Not a single JSON document: maybe dual-slot lines without a
   // readable header (partial write). Any valid slot still counts.
   try{return parseDual(t);}catch(Exception ignored){throw e;}}}
 static boolean isDualText(String t){
  int nl=t.indexOf('\n');
  String first=(nl<0?t:t.substring(0,nl)).trim();
  return first.contains("\"format\":3")||first.contains("\"format\": 3");}
 /** Dual-slot file: one envelope per line. The last valid slot is
  *  the newest backup; if the last slot line is corrupt/truncated
  *  the previous slot is returned with fromPrev set. */
 static Parsed parseDual(String t)throws Exception{
  Parsed chosen=null;boolean lastSlotValid=false;int slots=0;
  for(String line:t.split("\n")){
   String l=line.trim();
   if(l.isEmpty())continue;
   try{JSONObject o=new JSONObject(l);
    if(o.optInt("format",0)==3&&!o.has("data"))continue; // header
   }catch(Exception ignored){}
   slots++;
   try{chosen=parseSingle(l);lastSlotValid=true;}
   catch(Exception corrupt){lastSlotValid=false;}}
  if(chosen==null||slots==0)throw new Exception("no valid slot");
  chosen.fromPrev=!lastSlotValid;
  return chosen;}
 /** Valid slot envelope strings in file order (normalized to
  *  format 2), for carrying the previous good backup forward. */
 static List<String> validSlots(String text){
  List<String> out=new ArrayList<>();
  if(text==null)return out;
  String t=text.trim();
  if(isDualText(t)||t.contains("\n")){
   for(String line:t.split("\n")){
    String l=line.trim();
    if(l.isEmpty())continue;
    try{JSONObject o=new JSONObject(l);
     if(o.optInt("format",0)==3&&!o.has("data"))continue;
     parseSingle(l);out.add(l);}
    catch(Exception ignored){}}
   if(!out.isEmpty()||isDualText(t))return out;}
  try{out.add(envelopeLine(parseSingle(t).data));}
  catch(Exception ignored){}
  return out;}
 static Parsed parseSingle(String text)throws Exception{
  if(text==null||text.length()>MAX_BYTES)throw new Exception("bad size");
  JSONObject o=new JSONObject(text);
  Parsed r=new Parsed();JSONObject d;
  if(o.has("data")||o.has("checksum")){
   if(!"MyWeatherApp".equals(o.optString("app")))throw new Exception("bad app");
   if(o.optInt("format",0)!=2)throw new Exception("bad format");
   Object data=o.get("data"),sum=o.get("checksum");
   if(!(data instanceof String)||!(sum instanceof String))
    throw new Exception("bad envelope");
   if(!sha256((String)data).equalsIgnoreCase((String)sum))
    throw new Exception("checksum mismatch");
   r.checksum=((String)sum).toLowerCase(Locale.ENGLISH);
   d=new JSONObject((String)data);
  }else{d=o;r.legacy=true;}
  if(!"MyWeatherApp".equals(d.optString("app")))throw new Exception("bad app");
  if(!d.has("place")&&!d.has("settings")&&!d.has("fav"))
   throw new Exception("empty backup");
  if(d.has("place")){
   Object v=d.get("place");
   if(!(v instanceof String)||((String)v).length()>200)
    throw new Exception("bad place");
   r.place=(String)v;}
  if(d.has("lat")||d.has("lon")){
   Object la=d.get("lat"),lo=d.get("lon");
   if(!(la instanceof Number)||!(lo instanceof Number)
     ||!validCoords(((Number)la).doubleValue(),((Number)lo).doubleValue()))
    throw new Exception("bad coords");}
  if(d.has("recent")){
   Object v=d.get("recent");
   if(!(v instanceof String)||((String)v).length()>20000)
    throw new Exception("bad recent");
   for(String line:((String)v).split("\n"))
    if(!line.trim().isEmpty()&&parsePlaceEntry(line.trim())!=null)r.recentCount++;}
  if(d.has("fav")){
   JSONArray fa=d.optJSONArray("fav");
   if(fa==null||fa.length()>500)throw new Exception("bad fav");
   for(int i=0;i<fa.length();i++){
    Object v=fa.get(i);
    if(!(v instanceof String))throw new Exception("bad fav entry");
    if(parsePlaceEntry((String)v)!=null)r.favCount++;}}
  JSONObject st=d.optJSONObject("settings");
  if(d.has("settings")&&st==null)throw new Exception("bad settings");
  if(st!=null){
   for(String k:STR_KEYS)if(st.has(k)){
    Object v=st.get(k);
    if(!(v instanceof String))throw new Exception("bad setting "+k);
    String s=(String)v;
    if(k.equals("theme")&&!s.isEmpty()&&!s.equals("Dark")&&!s.equals("Mid")
      &&!s.equals("Light")&&!s.equals("System"))throw new Exception("bad theme");
    if(k.equals("wind_unit")&&!s.isEmpty()&&!s.equals("kmh")
      &&!s.equals("mph")&&!s.equals("ms"))throw new Exception("bad wind unit");
    if(k.equals("rain_unit")&&!s.isEmpty()&&!s.equals("mm")&&!s.equals("in"))
     throw new Exception("bad rain unit");
    if(k.equals("press_unit")&&!s.isEmpty()&&!s.equals("hpa")&&!s.equals("inhg"))
     throw new Exception("bad press unit");}
   for(String k:BOOL_KEYS)if(st.has(k)&&!(st.get(k) instanceof Boolean))
    throw new Exception("bad setting "+k);}
  r.exportedAt=d.optLong("exported_at",0);
  r.data=d;return r;}
 /** Apply a validated backup in one commit. The backup folder
  *  itself is never restored (it is device-specific). */
 public static boolean applyParsed(Context c,Parsed r){
  try{JSONObject d=r.data;
   SharedPreferences.Editor ed=prefs(c).edit();
   Set<String> favSet=new HashSet<>();
   JSONArray fa=d.optJSONArray("fav");
   if(fa!=null)for(int i=0;i<fa.length();i++){
    String e=fa.optString(i);
    if(parsePlaceEntry(e)!=null)favSet.add(e);}
   ed.putStringSet("fav",favSet);
   List<String> keep=new ArrayList<>();
   for(String line:d.optString("recent","").split("\n")){
    String t=line.trim();
    if(parsePlaceEntry(t)!=null&&!keep.contains(t))keep.add(t);
    if(keep.size()>=50)break;}
   StringBuilder rb=new StringBuilder();
   for(String t:keep){if(rb.length()>0)rb.append("\n");rb.append(t);}
   ed.putString("recent",rb.toString());
   if(d.has("place")&&d.has("lat")&&d.has("lon")
     &&!d.optString("place").isEmpty()){
    ed.putString("place",d.optString("place"));
    ed.putString("lat",""+d.optDouble("lat"));
    ed.putString("lon",""+d.optDouble("lon"));}
   JSONObject st=d.optJSONObject("settings");
   if(st!=null){
    for(String k:STR_KEYS)
     if(!st.optString(k).isEmpty())ed.putString(k,st.optString(k));
    for(String k:BOOL_KEYS)
     if(st.has(k))ed.putBoolean(k,st.optBoolean(k));}
   return ed.commit();
  }catch(Exception e){return false;}}

 // ---------- SAF folder I/O ----------
 static String readUri(Context c,Uri u)throws Exception{
  InputStream in=c.getContentResolver().openInputStream(u);
  if(in==null)throw new Exception("cannot open");
  try{ByteArrayOutputStream out=new ByteArrayOutputStream();
   byte[]buf=new byte[8192];int n;
   while((n=in.read(buf))>0){out.write(buf,0,n);
    if(out.size()>MAX_BYTES)throw new Exception("too large");}
   return out.toString("UTF-8");
  }finally{in.close();}}
 /** Find a child document by exact display name.
  *  Returns {docUri, lastModified, size} or null. */
 static Object[] findChild(Context c,Uri tree,String name){
  Cursor cur=null;
  try{Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(
     tree,DocumentsContract.getTreeDocumentId(tree));
   cur=c.getContentResolver().query(children,new String[]{
    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
    DocumentsContract.Document.COLUMN_LAST_MODIFIED,
    DocumentsContract.Document.COLUMN_SIZE},null,null,null);
   if(cur==null)return null;
   while(cur.moveToNext()){
    if(name.equals(cur.getString(1))){
     Uri doc=DocumentsContract.buildDocumentUriUsingTree(tree,cur.getString(0));
     long mod=cur.isNull(2)?0:cur.getLong(2);
     long size=cur.isNull(3)?0:cur.getLong(3);
     return new Object[]{doc,mod,size};}}
  }catch(Exception ignored){}
  finally{if(cur!=null)cur.close();}
  return null;}
 public static String folderName(Context c,Uri tree){
  Cursor cur=null;
  try{Uri doc=DocumentsContract.buildDocumentUriUsingTree(
     tree,DocumentsContract.getTreeDocumentId(tree));
   cur=c.getContentResolver().query(doc,new String[]{
    DocumentsContract.Document.COLUMN_DISPLAY_NAME},null,null,null);
   if(cur!=null&&cur.moveToFirst()&&cur.getString(0)!=null)
    return cur.getString(0);
  }catch(Exception ignored){}
  finally{if(cur!=null)cur.close();}
  return "";}
 static void writeDoc(Context c,Uri doc,String text)throws Exception{
  OutputStream out=null;
  try{out=c.getContentResolver().openOutputStream(doc,"w");}
  catch(Exception e){out=null;}
  if(out==null)out=c.getContentResolver().openOutputStream(doc,"wt");
  if(out==null)throw new Exception("cannot write");
  try{out.write(text.getBytes("UTF-8"));out.flush();}
  finally{out.close();}}
 static void deleteQuiet(Context c,Uri doc){
  try{if(doc!=null)DocumentsContract.deleteDocument(c.getContentResolver(),doc);}
  catch(Exception ignored){}}

 /** All backup files in the folder: the single FILE first, then
  *  old timestamped files (newest first), then legacy PREV.
  *  Each entry {docUri, name, lastModified}. */
 static List<Object[]> listBackups(Context c,Uri tree){
  List<Object[]> out=new ArrayList<>();
  Cursor cur=null;
  try{Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(
     tree,DocumentsContract.getTreeDocumentId(tree));
   cur=c.getContentResolver().query(children,new String[]{
    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
    DocumentsContract.Document.COLUMN_LAST_MODIFIED},null,null,null);
   if(cur==null)return out;
   while(cur.moveToNext()){
    String name=cur.getString(1);
    if(name==null)continue;
    boolean stamped=name.startsWith("MyWeatherApp-backup-")
     &&name.endsWith(".json");
    if(!stamped&&!name.equals(FILE)&&!name.equals(PREV))continue;
    Uri doc=DocumentsContract.buildDocumentUriUsingTree(tree,cur.getString(0));
    out.add(new Object[]{doc,name,cur.isNull(2)?0L:cur.getLong(2)});}
  }catch(Exception ignored){}
  finally{if(cur!=null)cur.close();}
  out.sort((a,b)->{
   String na=(String)a[1],nb=(String)b[1];
   int ra=na.equals(FILE)?0:na.equals(PREV)?2:1;
   int rb=nb.equals(FILE)?0:nb.equals(PREV)?2:1;
   if(ra!=rb)return ra-rb;
   return nb.compareTo(na);});
  return out;}
 static String docName(Context c,Uri doc){
  Cursor cur=null;
  try{cur=c.getContentResolver().query(doc,new String[]{
    DocumentsContract.Document.COLUMN_DISPLAY_NAME},null,null,null);
   if(cur!=null&&cur.moveToFirst()&&cur.getString(0)!=null)
    return cur.getString(0);
  }catch(Exception ignored){}
  finally{if(cur!=null)cur.close();}
  return "";}
 /** One-time migration cleanup, only after the single file is
  *  verified to hold the newest backup: remove old timestamped /
  *  PREV / TMP files and any duplicate FILE, leaving exactly one
  *  backup file. Never runs on a normal backup (nothing to remove
  *  once migrated), so there is no create/delete churn. */
 static void pruneLegacy(Context c,Uri tree,Uri keep){
  Cursor cur=null;
  try{Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(
     tree,DocumentsContract.getTreeDocumentId(tree));
   cur=c.getContentResolver().query(children,new String[]{
    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
    DocumentsContract.Document.COLUMN_DISPLAY_NAME},null,null,null);
   if(cur==null)return;
   List<Uri> kill=new ArrayList<>();
   while(cur.moveToNext()){
    String name=cur.getString(1);
    if(name==null)continue;
    Uri doc=DocumentsContract.buildDocumentUriUsingTree(tree,cur.getString(0));
    boolean stamped=name.startsWith("MyWeatherApp-backup-")
     &&name.endsWith(".json");
    if(stamped||name.equals(PREV)||name.equals(TMP)
      ||(name.equals(FILE)&&!doc.equals(keep)))kill.add(doc);}
   for(Uri d:kill)deleteQuiet(c,d);
  }catch(Exception ignored){}
  finally{if(cur!=null)cur.close();}}
 static boolean containsChecksum(String text,String sum){
  for(String slot:validSlots(text)){
   try{if(sum.equals(parseSingle(slot).checksum))return true;}
   catch(Exception ignored){}}
  return false;}
 /** Write the backup now into the ONE single file, overwriting it
  *  in place: no new timestamped file, no delete, so Drive does
  *  not keep notifying about new uploads. Safety order:
  *  1) new data built + fully validated in memory first;
  *  2) previous good slot read from the single file (or, during
  *     migration, from the newest old timestamped file) and put
  *     FIRST in the new content, newest slot after it, the whole
  *     content validated in memory before the file is touched;
  *  3) same document overwritten; read back with retries (Drive
  *     uploads asynchronously, so read-back may lag);
  *  4) old files pruned once only after verification.
  *  If the write throws, the previous good slot is written back
  *  so it stays restorable; old files are never touched on
  *  failure. Silent: never posts a notification. */
 public static boolean performBackup(Context c){
  synchronized(LOCK){
   SharedPreferences p=prefs(c);
   Uri tree=treeUri(c);
   if(tree==null)return false;
   if(!permissionOk(c,tree)){
    p.edit().putBoolean("backup_last_ok",false)
     .putString("backup_error","permission").apply();
    return false;}
   Uri doc=null;String prevSlot=null;
   try{
    String newSlot=envelopeLine(buildData(c));
    Parsed newParsed=parseAndValidate(newSlot); // validate BEFORE touching file
    Uri fileDoc=null;String fileSlot=null;long fileAt=0;
    String legacySlot=null;long legacyAt=-1;
    for(Object[]e:listBackups(c,tree)){
     String name=(String)e[1];
     if(name.equals(FILE)&&fileDoc==null)fileDoc=(Uri)e[0];
     List<String> slots;
     try{slots=validSlots(readUri(c,(Uri)e[0]));}
     catch(Exception unreadable){continue;}
     if(slots.isEmpty())continue;
     String last=slots.get(slots.size()-1);
     long at;
     try{at=parseSingle(last).exportedAt;}catch(Exception ex){continue;}
     if(name.equals(FILE)){
      if(fileSlot==null||at>fileAt){fileSlot=last;fileAt=at;}
     }else if(at>legacyAt){legacySlot=last;legacyAt=at;}}
    // Previous good = newest valid slot anywhere (single file or,
    // during migration, an old timestamped file).
    prevSlot=(legacySlot!=null&&legacyAt>fileAt)?legacySlot:fileSlot;
    boolean fileAlreadyGood=fileSlot!=null&&fileAt>=legacyAt;
    String text=dualText(prevSlot,newSlot);
    Parsed composed=parseAndValidate(text); // whole file validated in memory
    if(!newParsed.checksum.equals(composed.checksum))
     throw new Exception("compose mismatch");
    doc=fileDoc;
    if(doc==null){
     Uri treeDoc=DocumentsContract.buildDocumentUriUsingTree(
      tree,DocumentsContract.getTreeDocumentId(tree));
     doc=DocumentsContract.createDocument(
      c.getContentResolver(),treeDoc,"application/json",FILE);
     if(doc==null)throw new Exception("create failed");
     String made=docName(c,doc);
     if(!made.isEmpty()&&!FILE.equals(made)){
      deleteQuiet(c,doc);doc=null; // name clash: keep single-file rule
      throw new Exception("name clash");}}
    writeDoc(c,doc,text); // overwrite the same file in place
    // Verify with retries: Drive may need a moment before the
    // just-written bytes are readable. A stale-but-valid read-back
    // (previous content) is not corruption and never triggers a
    // rollback write; the previous slot + any old files remain
    // restorable either way, and pruning waits for verification.
    boolean verified=false;boolean readCorrupt=false;
    for(int i=0;i<6&&!verified;i++){
     try{String back=readUri(c,doc);
      if(containsChecksum(back,newParsed.checksum))verified=true;
      else{parseAndValidate(back);readCorrupt=false;}
     }catch(Exception e){readCorrupt=true;}
     if(!verified&&i<5){
      try{Thread.sleep(1500);}catch(Exception ignored){}}}
    if(!verified&&readCorrupt
      &&!"Google Drive".equals(kindOf(tree))&&prevSlot!=null){
     // Local folder read-back is authoritative: the stored file
     // really is corrupt, so restore the previous good slot.
     try{writeDoc(c,doc,dualText(prevSlot,null));
      parseAndValidate(readUri(c,doc));}catch(Exception ignored){}
     throw new Exception("verify failed");}
    if(verified||fileAlreadyGood)pruneLegacy(c,tree,doc);
    p.edit().putLong("backup_last_at",System.currentTimeMillis())
     .putBoolean("backup_last_ok",true).putString("backup_error","").apply();
    return true;
   }catch(Exception e){
    // Write/verify failed: put the previous good slot back into
    // the same file so it stays restorable. Old timestamped files
    // were not touched, so Restore can also fall back to them.
    if(doc!=null&&prevSlot!=null){
     try{writeDoc(c,doc,dualText(prevSlot,null));}
     catch(Exception ignored){}}
    p.edit().putBoolean("backup_last_ok",false)
     .putString("backup_error",String.valueOf(e.getMessage())).apply();
    return false;}}}
 /** Read + validate the newest usable folder backup without
  *  applying it: the single file's newest valid slot, or an old
  *  timestamped/legacy file during migration, whichever backup is
  *  newest. A corrupt newest source falls back to the previous
  *  good one (fromPrev). */
 public static Parsed readFolderBackup(Context c)throws Exception{
  Uri tree=treeUri(c);
  if(tree==null)throw new Exception("no folder");
  if(!permissionOk(c,tree))throw new Exception("permission");
  List<Object[]> files=listBackups(c,tree);
  if(files.isEmpty())throw new Exception("no file");
  Parsed best=null;boolean failedBeforeBest=false,failed=false;
  for(Object[]e:files){
   try{Parsed r=parseAndValidate(readUri(c,(Uri)e[0]));
    if(best==null||r.exportedAt>best.exportedAt){
     best=r;failedBeforeBest=failed;}
   }catch(Exception corrupt){failed=true;}}
  if(best==null)throw new Exception("corrupt");
  if(failedBeforeBest)best.fromPrev=true;
  return best;}
 /** Light status from prefs (UI thread) or deep status that also
  *  checks the file in the folder (background thread only). */
 public static Info status(Context c,boolean deep){
  Info in=new Info();SharedPreferences p=prefs(c);
  Uri tree=treeUri(c);
  in.folderSet=tree!=null;
  in.kind=p.getString("backup_kind",tree==null?"":kindOf(tree));
  in.folderName=p.getString("backup_folder_name","");
  in.lastAt=p.getLong("backup_last_at",0);
  in.lastOk=p.getBoolean("backup_last_ok",false);
  in.error=p.getString("backup_error","");
  in.permissionOk=permissionOk(c,tree);
  if(deep&&in.folderSet&&in.permissionOk){
   List<Object[]> files=listBackups(c,tree);
   in.fileExists=!files.isEmpty();
   if(in.fileExists){
    in.fileAt=(Long)files.get(0)[2];
    try{Parsed r=readFolderBackup(c);
     in.fileValid=true;
     if(r.exportedAt>0)in.fileAt=r.exportedAt;
    }catch(Exception e){in.fileValid=false;in.error="corrupt";}}}
  return in;}

 // ---------- daily 9:00 pm Asia/Dhaka schedule ----------
 static long nextTrigger(long from){
  Calendar cal=Calendar.getInstance(TimeZone.getTimeZone("Asia/Dhaka"));
  cal.setTimeInMillis(from);
  cal.set(Calendar.HOUR_OF_DAY,21);cal.set(Calendar.MINUTE,0);
  cal.set(Calendar.SECOND,0);cal.set(Calendar.MILLISECOND,0);
  if(cal.getTimeInMillis()<=from)cal.add(Calendar.DAY_OF_YEAR,1);
  return cal.getTimeInMillis();}
 static long lastTrigger(long from){
  Calendar cal=Calendar.getInstance(TimeZone.getTimeZone("Asia/Dhaka"));
  cal.setTimeInMillis(from);
  cal.set(Calendar.HOUR_OF_DAY,21);cal.set(Calendar.MINUTE,0);
  cal.set(Calendar.SECOND,0);cal.set(Calendar.MILLISECOND,0);
  if(cal.getTimeInMillis()>from)cal.add(Calendar.DAY_OF_YEAR,-1);
  return cal.getTimeInMillis();}
 static PendingIntent pending(Context c){
  Intent i=new Intent(c,BackupReceiver.class).setAction(ACTION);
  return PendingIntent.getBroadcast(c,21,i,
   PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
 public static boolean exactAlarmAllowed(Context c){
  if(Build.VERSION.SDK_INT<31)return true;
  AlarmManager am=(AlarmManager)c.getSystemService(Context.ALARM_SERVICE);
  return am!=null&&am.canScheduleExactAlarms();}
 /** One-shot alarm for the next 9:00 pm Dhaka, re-armed after every
  *  run, on boot and on app open. Exact when the user has allowed
  *  it, otherwise a 15-minute window alarm (no extra permission). */
 public static void schedule(Context c){
  AlarmManager am=(AlarmManager)c.getSystemService(Context.ALARM_SERVICE);
  if(am==null)return;
  if(treeUri(c)==null){am.cancel(pending(c));return;}
  long t=nextTrigger(System.currentTimeMillis());
  try{
   if(exactAlarmAllowed(c))
    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,t,pending(c));
   else am.setWindow(AlarmManager.RTC_WAKEUP,t,15*60*1000,pending(c));
  }catch(Exception e){
   try{am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,t,pending(c));}
   catch(Exception ignored){}}}
 /** If last night's 9:00 pm backup was missed (phone off, app
  *  force-stopped), run it silently now. */
 public static void catchUpIfMissed(final Context c){
  final Uri tree=treeUri(c);
  if(tree==null||!permissionOk(c,tree))return;
  long last=prefs(c).getLong("backup_last_at",0);
  if(last>=lastTrigger(System.currentTimeMillis()))return;
  new Thread(()->{performBackup(c);schedule(c);}).start();}
}
