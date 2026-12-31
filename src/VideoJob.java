package app.localclip.mp4;
import android.app.*;
import android.content.*;
import android.os.*;
import android.net.Uri;
import android.provider.MediaStore;
import java.io.*;
import java.util.*;
import org.json.*;
public class VideoJob extends Service {
 static volatile Uri saved;
 static volatile Transfer active;
 static volatile boolean merging;
 static volatile String result="";
 static final String channel="video4";
 NotificationManager nm;
 Handler handler=new Handler(Looper.getMainLooper());
 public IBinder onBind(Intent intent){return null;}
 Notification note(String msg){
  PendingIntent pi=PendingIntent.getActivity(this,4,new Intent(this,Main.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE);
  return new Notification.Builder(this,channel).setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle("LocalClip  •  Video").setContentText(msg).setContentIntent(pi).setOnlyAlertOnce(true).build();
 }
 static String display(){Transfer t=active;return t==null?result:(t.cancelled?"Cancelling…":(t.paused?"Paused  ·  ":"")+t.message);}
 final Runnable update=new Runnable(){public void run(){if(active!=null){nm.notify(94,note(display()));handler.postDelayed(this,2000);}}};
 public int onStartCommand(Intent intent,int flags,int id){
  if(active!=null)return START_NOT_STICKY;
  nm=getSystemService(NotificationManager.class);
  nm.createNotificationChannel(new NotificationChannel(channel,"Video downloads",NotificationManager.IMPORTANCE_LOW));
  startForeground(94,note("Starting…"));
  Transfer t=new Transfer();t.message="Preparing fresh link…";saved=null;active=t;result="";handler.post(update);
  new Thread(()->runJob(t,intent)).start();return START_NOT_STICKY;
 }
 public void onTimeout(int id,int type){Transfer t=active;if(t!=null)t.cancelled=true;stopSelf();}
 static Map<String,String> headers(JSONObject obj){
  Map<String,String> map=new HashMap<>();
  if(obj!=null){Iterator<String> keys=obj.keys();while(keys.hasNext()){String k=keys.next(),v=obj.optString(k);if(k.matches("(?i)user-agent|referer|origin")&&!v.contains("\n")&&!v.contains("\r"))map.put(k,v);}}
  return map;
 }
 private static boolean isStale(JSONObject obj){
  long at=obj.optLong("resolvedAt",0);
  if(at<=0)return true;
  return (System.currentTimeMillis()-at)>60_000L;
 }
 void runJob(Transfer t,Intent i){
  Uri target=null;String msg="Download failed. Check storage or try again.";
  File folder=new File(getNoBackupFilesDir(),"tracks");folder.mkdirs();
  File video=new File(folder,"video.part"),audio=new File(folder,"audio.part"),merged=new File(folder,"merged.mp4");
  try{
   JSONObject obj=new JSONObject(i.getStringExtra("item"));
   String sourceUrl=obj.optString("sourceUrl","");
   if(sourceUrl.isEmpty()&&obj.has("videoId")&&!obj.optString("videoId").isEmpty()){
    sourceUrl="https://www.youtube.com/watch?v="+obj.optString("videoId");
   }
   int wantedQuality=obj.optInt("quality",0);
   // Always ensure fresh signed URL right at download time if older than 60s.
   if(Links.valid(sourceUrl)&&isStale(obj)){
    t.message="Getting fresh link…";
    JSONObject refreshed=Resolver.freshForDownload(this,sourceUrl,wantedQuality,obj);
    if(refreshed!=null)obj=refreshed;
   }
   for(int attempt=0;attempt<3;attempt++){
    if(t.cancelled)throw new InterruptedException();
    video.delete();audio.delete();merged.delete();
    if(target!=null){try{getContentResolver().delete(target,null,null);}catch(Exception ignored){}target=null;}
    merging=false;
    try{
     target=executeOnce(t,obj,video,audio,merged);
     msg="Video saved";
     break;
    }catch(Exception ex){
     if(t.cancelled)throw new InterruptedException();
     if(attempt<2&&Links.valid(sourceUrl)&&Transfer.isExpiredError(ex)){
      t.percent=-1;
      t.message="Refreshing expired link… ("+(attempt+1)+"/2)";
      JSONObject fresh=Resolver.freshForDownload(this,sourceUrl,wantedQuality,null);
      if(fresh!=null){obj=fresh;t=resetTransfer(t);continue;}
     }
     throw ex;
    }
   }
   saved=target;target=null;
  }catch(Exception e){
   if(t.cancelled)msg="Video cancelled";
   else if("Storage full".equals(e.getMessage())||String.valueOf(e.getMessage()).contains("ENOSPC"))msg="Not enough free storage. Free up space and retry.";
   else if(merging)msg="Could not save both tracks. Choose another quality.";
   else if(e instanceof IOException&&e.getMessage()!=null&&!e.getMessage().contains("/")&&e.getMessage().length()<85)msg=e.getMessage();
  }finally{
   if(target!=null)try{getContentResolver().delete(target,null,null);}catch(Exception ignored){}
   video.delete();audio.delete();merged.delete();
   final String done=msg;
   handler.post(()->{handler.removeCallbacks(update);result=done;active=null;merging=false;stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();nm.notify(95,note(done));});
  }
 }
 private Transfer resetTransfer(Transfer old){
  Transfer next=new Transfer();
  next.cancelled=old.cancelled;
  next.paused=old.paused;
  next.message="Retrying with fresh link…";
  active=next;
  return next;
 }
 private Uri executeOnce(Transfer t,JSONObject obj,File video,File audio,File merged)throws Exception{
  boolean split=obj.has("audio"),hls=obj.optBoolean("hls"),convert=obj.optBoolean("convert");
  if(hls){
   try(OutputStream out=new BufferedOutputStream(new FileOutputStream(video),262144)){
    Segments.fetch(t,obj.getString("url"),headers(obj.optJSONObject("headers")),out);
   }
   t.waitForResume();merging=true;t.paused=false;t.percent=-1;t.message="Preparing MP4…";
  }else if(split){
   t.parallel(
    ()->t.getFast(obj.getString("url"),headers(obj.optJSONObject("headers")),video,"Video"),
    ()->t.getFast(obj.getString("audio"),headers(obj.optJSONObject("audioHeaders")),audio,"Audio")
   );
   t.waitForResume();merging=true;t.paused=false;t.percent=-1;t.message="Finishing video…";
  }else if(convert){
   t.getFast(obj.getString("url"),headers(obj.optJSONObject("headers")),video,"Video");
   t.waitForResume();merging=true;t.paused=false;t.percent=-1;t.message="Preparing audio…";
  }
  String title=obj.optString("title","LocalClip").replaceAll("[^\\p{L}\\p{M}\\p{N} _-]","").trim();
  if(title.isEmpty())title="LocalClip";
  if(title.length()>64)title=title.substring(0,64).trim();
  String file=title+"-"+System.currentTimeMillis()+".mp4";
  ContentValues v=new ContentValues();v.put("_display_name",file);v.put("mime_type","video/mp4");v.put("relative_path","Download/LocalClip");v.put("is_pending",1);
  Uri target=getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,v);
  if(target==null)throw new IOException();
  ContentResolver r=getContentResolver();
  try{
   if(split||hls||convert){
    File sound=(hls||convert)?video:audio;
    long needed=video.length()+(split?audio.length():0);
    if(getFilesDir().getUsableSpace()<needed+1048576L)throw new IOException("Storage full");
    boolean done=false;
    if(!hls&&!convert){
     try{
      Mux.write(r,target,video,sound,t);
      Mux.check(r,target);
      done=true;
     }catch(Exception first){
      if(t.cancelled)throw new InterruptedException();
     }
    }
    if(!done){
     if(t.cancelled)throw new InterruptedException();
     if(hls){
      try{
       t.percent=-1;t.message="Preparing MP4…";
       merge(t,video,sound,false,merged);
       Mux.check(merged);
       done=true;
      }catch(Exception first){
       if(t.cancelled)throw new InterruptedException();
      }
     }
     if(!done){
      t.percent=-1;t.message="Preparing audio…";
      merge(t,video,sound,true,merged);
      Mux.check(merged);
     }
     copyToMedia(t,merged,r,target);
    }
   }else{
    String dlUrl=obj.getString("url");
    if(Transfer.isGoogleVideo(dlUrl)){
     t.getFast(dlUrl,headers(obj.optJSONObject("headers")),video,"Video");
     if(obj.optBoolean("verify")){
      try{Mux.check(video);}catch(Exception ex){throw new IOException("No playable audio found. Try another quality.");}
     }
     copyToMedia(t,video,r,target);
    }else{
     try(OutputStream out=new BufferedOutputStream(r.openOutputStream(target),262144)){
      t.get(dlUrl,headers(obj.optJSONObject("headers")),out,"Video");
     }
     if(obj.optBoolean("verify")){
      try{Mux.check(r,target);}catch(Exception ex){throw new IOException("No playable audio found. Try another quality.");}
     }
    }
   }
   if(t.cancelled)throw new InterruptedException();
   v.clear();v.put("is_pending",0);
   if(r.update(target,v,null,null)!=1)throw new IOException();
   return target;
  }catch(Exception e){
   try{r.delete(target,null,null);}catch(Exception ignored){}
   throw e;
  }
 }
 void copyToMedia(Transfer t,File src,ContentResolver r,Uri target)throws Exception{
  long total=src.length(),copied=0;
  try(InputStream in=new BufferedInputStream(new FileInputStream(src),262144);
      OutputStream out=new BufferedOutputStream(r.openOutputStream(target,"wt"),262144)){
   byte[] buf=new byte[131072];int n;
   while((n=in.read(buf))!=-1){
    if(t.cancelled)throw new InterruptedException();
    out.write(buf,0,n);copied+=n;
    if(total>0)t.percent=(int)Math.min(99,copied*100L/total);
   }
   out.flush();
  }
 }
 void merge(Transfer t,File v,File a,boolean transcode,File outFile)throws Exception{
  outFile.delete();
  File libs=Resolver.unpack(this,"merge.zip","ff4"),runtime=Resolver.runtime(this);
  boolean same=v.equals(a);
  List<String> cmd=new ArrayList<>();
  cmd.add(getApplicationInfo().nativeLibraryDir+"/libffmpeg.so");
  cmd.add("-y");cmd.add("-nostdin");cmd.add("-v");cmd.add("error");
  if(same){cmd.add("-fflags");cmd.add("+genpts");}
  cmd.add("-protocol_whitelist");cmd.add("file");cmd.add("-i");cmd.add(v.getPath());
  if(!same){cmd.add("-protocol_whitelist");cmd.add("file");cmd.add("-i");cmd.add(a.getPath());}
  cmd.add("-map");cmd.add("0:v:0");
  cmd.add("-map");cmd.add(same?"0:a:0":"1:a:0");
  cmd.add("-c:v");cmd.add("copy");
  if(transcode){cmd.add("-c:a");cmd.add("aac");cmd.add("-b:a");cmd.add("192k");cmd.add("-ac");cmd.add("2");}
  else{cmd.add("-c:a");cmd.add("copy");cmd.add("-bsf:a");cmd.add("aac_adtstoasc");}
  cmd.add("-movflags");cmd.add("+faststart");
  cmd.add("-f");cmd.add("mp4");cmd.add(outFile.getPath());
  ProcessBuilder b=new ProcessBuilder(cmd);
  b.environment().put("LD_LIBRARY_PATH",libs+":"+runtime+"/usr/lib");b.redirectError(new File("/dev/null"));
  java.lang.Process p=b.start();
  try{
   while(!p.waitFor(250,java.util.concurrent.TimeUnit.MILLISECONDS)){
    if(t.cancelled)throw new InterruptedException();
    long mb=outFile.length()/1048576L;
    if(mb>0)t.message="Finishing  ·  "+mb+" MB";
   }
   if(p.exitValue()!=0||outFile.length()<512)throw new IOException();
  }finally{p.destroyForcibly();}
 }
}
