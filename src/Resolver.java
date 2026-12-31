package app.localclip.mp4;
import android.content.Context;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.util.concurrent.*;
import android.util.Log;
import org.json.*;
class Resolver {
 private volatile Process process;
 volatile boolean stopped;
 void stop(){stopped=true;Process p=process;if(p!=null)p.destroyForcibly();}
 static synchronized File runtime(Context c)throws Exception{
  return unpack(c,"runtime.zip","engine4");
 }
 static synchronized File unpack(Context c,String asset,String name)throws Exception{
  long version=c.getPackageManager().getPackageInfo(c.getPackageName(),0).getLongVersionCode();
  String current=name+"-v"+version;
  File dir=new File(c.getNoBackupFilesDir(),current);
  File done=new File(dir,"ready");
  if(done.exists())return dir;
  dir.mkdirs();
  try(ZipInputStream in=new ZipInputStream(new BufferedInputStream(c.getAssets().open(asset)))){
   ZipEntry entry;byte[] buf=new byte[32768];
   while((entry=in.getNextEntry())!=null){
    File file=new File(dir,entry.getName());
    if(!file.getCanonicalPath().startsWith(dir.getCanonicalPath()+"/"))throw new IOException();
    if(entry.isDirectory())continue;
    file.getParentFile().mkdirs();
    if(file.exists()&&!file.delete())throw new IOException();
    try(FileOutputStream out=new FileOutputStream(file)){
     int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);
    }
    file.setReadOnly();
   }
  }
  done.createNewFile();
  File[] old=c.getNoBackupFilesDir().listFiles();
  if(old!=null)for(File f:old)if((f.getName().equals(name)||f.getName().startsWith(name+"-v"))&&!f.getName().equals(current))delete(f);
  return dir;
 }
 private static void delete(File f){
  File[] children=f.listFiles();
  if(children!=null)for(File child:children)delete(child);
  f.delete();
 }
 static synchronized File installScript(Context c,File dir)throws IOException{
  File script=new File(dir,"mods/lookup.py");
  if(script.isFile())return script;
  File tmp=File.createTempFile("resolve",".tmp",script.getParentFile());
  try{
   try(InputStream in=c.getAssets().open("lookup.py");OutputStream out=new FileOutputStream(tmp)){
    byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);
   }
   tmp.setReadOnly();
   if(!tmp.renameTo(script))throw new IOException("Resolver update failed");
   return script;
  }finally{tmp.delete();}
 }
 private static final LinkedHashMap<String,String> recent=new LinkedHashMap<>(32,0.75f,true);
 private static final Map<String,Long> expiry=new HashMap<>();
 static synchronized JSONArray cached(String url)throws JSONException{
  Long until=expiry.get(url);
  if(until==null||!recent.containsKey(url)||android.os.SystemClock.elapsedRealtime()>=until){
   recent.remove(url);expiry.remove(url);return null;
  }
  return new JSONArray(recent.get(url));
 }
 static synchronized void remember(String url,JSONArray data){
  if(data.length()==0)return;
  recent.put(url,data.toString());
  expiry.put(url,android.os.SystemClock.elapsedRealtime()+90000L);
  while(recent.size()>24){String first=recent.keySet().iterator().next();recent.remove(first);expiry.remove(first);}
 }
 /** Re-resolves a fresh signed stream URL matching the requested quality (FastYouTube then yt-dlp). */
 static JSONObject freshForDownload(Context c,String sourceUrl,int wantedQuality,JSONObject fallback){
  if(!Links.valid(sourceUrl))return fallback;
  String ytId=FastYouTube.videoId(sourceUrl);
  if(ytId!=null){
   try{
    JSONArray fast=new FastYouTube().resolve(sourceUrl,null);
    if(fast!=null&&fast.length()>=2&&FastYouTube.maxQuality(fast)>=Math.max(360,wantedQuality)){
     remember(sourceUrl,fast);
     JSONObject picked=FastYouTube.pickByQuality(fast,wantedQuality);
     if(picked!=null)return picked;
    }
   }catch(Exception ignored){}
  }
  try{
   JSONArray full=new Resolver().find(c,sourceUrl,true);
   if(full!=null&&full.length()>0){
    JSONObject picked=FastYouTube.pickByQuality(full,wantedQuality);
    if(picked!=null)return picked;
   }
  }catch(Exception ignored){}
  if(ytId!=null){
   try{
    JSONArray fast=new FastYouTube().resolve(sourceUrl,null);
    JSONObject picked=FastYouTube.pickByQuality(fast,wantedQuality);
    if(picked!=null)return picked;
   }catch(Exception ignored){}
  }
  return fallback;
 }
 private static final Object lock=new Object();
 private static Process server;
 private static BufferedWriter requests;
 private static BufferedReader replies;
 private static final ScheduledThreadPoolExecutor timer=new ScheduledThreadPoolExecutor(2);
 private static ScheduledFuture<?> idle;
 private static long generation;
 static {timer.setRemoveOnCancelPolicy(true);}
 private static void retire(){
  if(server!=null)server.destroyForcibly();
  server=null;requests=null;replies=null;
 }
 private static void cancelIdle(){
  generation++;
  if(idle!=null)idle.cancel(false);
  idle=null;
 }
 private static void scheduleIdle(){
  cancelIdle();
  long ticket=generation;
  idle=timer.schedule(()->{
   synchronized(lock){if(ticket==generation)retire();}
  },300,TimeUnit.SECONDS);
 }
 // Caller must hold lock.
 private static void ensureServer(Context c)throws Exception{
  cancelIdle();
  if(server!=null&&server.isAlive())return;
  retire();
  File dir=runtime(c);
  File script=installScript(c,dir);
  String bin=c.getApplicationInfo().nativeLibraryDir;
  ProcessBuilder b=new ProcessBuilder(bin+"/libpython.so","-u",script.getAbsolutePath(),bin+"/libqjs.so");
  b.directory(dir);
  Map<String,String> env=b.environment();
  File cacheDir=new File(c.getCacheDir(),"resolver");cacheDir.mkdirs();
  env.put("LOCALCLIP_CACHE",cacheDir.getPath());env.put("HOME",dir.toString());env.put("PYTHONHOME",dir+"/usr");env.put("PYTHONUTF8","1");
  env.put("LD_LIBRARY_PATH",dir+"/usr/lib");env.put("SSL_CERT_FILE",dir+"/usr/etc/tls/cert.pem");env.put("TMPDIR",c.getCacheDir().toString());
  // Never forward external stderr to Logcat. It can include URLs and cookies.
  b.redirectError(new File("/dev/null"));
  Process p=b.start();
  server=p;
  requests=new BufferedWriter(new OutputStreamWriter(p.getOutputStream(),"UTF-8"));
  replies=new BufferedReader(new InputStreamReader(p.getInputStream(),"UTF-8"));
 }
 static void warm(Context c){
  synchronized(lock){
   try{ensureServer(c);scheduleIdle();}
   catch(Exception e){retire();Log.w("LocalClip","Resolver warm-up failed");}
  }
 }
 static void warmAsync(Context c){
  final Context app=c.getApplicationContext();
  timer.execute(()->warm(app));
 }
 JSONArray find(Context c,String url,boolean fresh)throws Exception{
  if(stopped||!Links.valid(url))return new JSONArray();
  JSONArray hit=fresh?null:cached(url);
  if(hit!=null){Log.d("LocalClip","Resolver cache hit results="+hit.length());return hit;}
  boolean killed=false;
  JSONArray result=new JSONArray();
  synchronized(lock){
   if(stopped)return result;
   long start=android.os.SystemClock.elapsedRealtime();
   boolean youtube=url.startsWith("https://www.youtube.com/watch?v=");
   long limitSec=youtube?35:25;
   Process used=null;
   try{
    ensureServer(c);
    if(stopped)return result;
    Process p=server;used=p;process=p;
    ScheduledFuture<?> timeout=timer.schedule(()->p.destroyForcibly(),limitSec,TimeUnit.SECONDS);
    try{
     if(stopped)return result;
     requests.write(url);requests.newLine();requests.flush();
     String line=replies.readLine();
     if(line==null||line.length()>1000000)throw new IOException("Resolver stopped");
     JSONArray items=new JSONArray(line);
     if(!stopped){
      remember(url,items);
      Log.d("LocalClip","Resolver results="+items.length()+" elapsedMs="+(android.os.SystemClock.elapsedRealtime()-start)+" yt="+youtube);
     }
     result=items;
    }finally{timeout.cancel(false);process=null;}
   }catch(Exception e){
    if(used!=null&&used==server){retire();killed=true;}
    if(!stopped)Log.w("LocalClip","Resolver unavailable or timed out elapsedMs="+(android.os.SystemClock.elapsedRealtime()-start));
   }finally{
    if(stopped&&used!=null&&used==server){retire();killed=true;}
    else if(server!=null)scheduleIdle();
   }
  }
  if(killed)warmAsync(c);
  return result;
 }
}
