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
 final Runnable update=new Runnable(){public void run(){if(active!=null){nm.notify(94,note(display()));handler.postDelayed(this,2500);}}};
 public int onStartCommand(Intent intent,int flags,int id){
  if(active!=null)return START_NOT_STICKY;
  nm=getSystemService(NotificationManager.class);
  nm.createNotificationChannel(new NotificationChannel(channel,"Video downloads",NotificationManager.IMPORTANCE_LOW));
  startForeground(94,note("Starting…"));
  Transfer t=new Transfer();t.message="Preparing…";saved=null;active=t;result="";handler.post(update);
  new Thread(()->runJob(t,intent)).start();return START_NOT_STICKY;
 }
 public void onTimeout(int id,int type){Transfer t=active;if(t!=null)t.cancelled=true;stopSelf();}
 static Map<String,String> headers(JSONObject obj){
  Map<String,String> map=new HashMap<>();
  if(obj!=null){Iterator<String> keys=obj.keys();while(keys.hasNext()){String k=keys.next(),v=obj.optString(k);if(k.matches("(?i)user-agent|referer|origin")&&!v.contains("\n")&&!v.contains("\r"))map.put(k,v);}}
  return map;
 }
 void runJob(Transfer t,Intent i){
  Uri target=null;String msg="Download failed. Check storage or try a fresh link.";
  File folder=new File(getNoBackupFilesDir(),"tracks");folder.mkdirs();
  File video=new File(folder,"video.part"),audio=new File(folder,"audio.part");
  try{
   JSONObject obj=new JSONObject(i.getStringExtra("item"));
   boolean split=obj.has("audio"),hls=obj.optBoolean("hls");
   if(hls){
    try(OutputStream out=new BufferedOutputStream(new FileOutputStream(video),262144)){
     Segments.fetch(t,obj.getString("url"),headers(obj.optJSONObject("headers")),out);
    }
    t.waitForResume();merging=true;t.paused=false;t.percent=-1;t.message="Preparing MP4…";
   }else if(split){
    t.parallel(
     ()->{try(OutputStream out=new FileOutputStream(video)){t.get(obj.getString("url"),headers(obj.optJSONObject("headers")),out,"Video");}},
     ()->{try(OutputStream out=new FileOutputStream(audio)){t.get(obj.getString("audio"),headers(obj.optJSONObject("audioHeaders")),out,"Audio");}}
    );
    t.waitForResume();merging=true;t.paused=false;t.percent=-1;t.message="Finishing video…";
   }
   String title=obj.optString("title","LocalClip").replaceAll("[^\\p{L}\\p{M}\\p{N} _-]","").trim();
   if(title.isEmpty())title="LocalClip";
   String file=title+"-"+System.currentTimeMillis()+".mp4";
   ContentValues v=new ContentValues();v.put("_display_name",file);v.put("mime_type","video/mp4");v.put("relative_path","Download/LocalClip");v.put("is_pending",1);
   target=getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,v);
   if(target==null)throw new IOException();
   if(split||hls){
    File sound=hls?video:audio;
    ContentResolver r=getContentResolver();
    long needed=video.length()+audio.length();
    if(getFilesDir().getUsableSpace()<needed+1048576L)throw new IOException("Storage full");
    try{
     if(obj.optBoolean("convert"))throw new IOException("Audio conversion required");
     Mux.write(r,target,video,sound,t);
     Mux.check(r,target);
    }catch(Exception first){
     if(t.cancelled)throw new InterruptedException();
     t.percent=-1;t.message="Preparing audio…";
     try(OutputStream out=new BufferedOutputStream(r.openOutputStream(target,"wt"),262144)){
      merge(t,video,sound,true,out);
     }
     Mux.check(r,target);
    }
   }else{
    try(OutputStream out=new BufferedOutputStream(getContentResolver().openOutputStream(target),262144)){
     t.get(obj.getString("url"),headers(obj.optJSONObject("headers")),out,"Video");
    }
    if(obj.optBoolean("verify")) {
     try{Mux.check(getContentResolver(),target);}catch(Exception ex){throw new IOException("No playable audio found. Try another quality.");}
    }
   }
   if(t.cancelled)throw new InterruptedException();
   v.clear();v.put("is_pending",0);
   if(getContentResolver().update(target,v,null,null)!=1)throw new IOException();
   saved=target;target=null;msg="Video saved";
  }catch(Exception e){
   if(t.cancelled)msg="Video cancelled";
   else if("Storage full".equals(e.getMessage())||String.valueOf(e.getMessage()).contains("ENOSPC"))msg="Not enough free storage. Free up space and retry.";
   else if(merging)msg="Could not save both tracks. Choose another quality.";
   else if(e instanceof IOException&&e.getMessage()!=null&&!e.getMessage().contains("/")&&e.getMessage().length()<75)msg=e.getMessage();
  }finally{
   if(target!=null)try{getContentResolver().delete(target,null,null);}catch(Exception ignored){}
   video.delete();audio.delete();
   final String done=msg;
   handler.post(()->{handler.removeCallbacks(update);result=done;active=null;merging=false;stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();nm.notify(95,note(done));});
  }
 }
 void merge(Transfer t,File v,File a,boolean transcode,OutputStream out)throws Exception{
  File libs=Resolver.unpack(this,"merge.zip","ff4"),runtime=Resolver.runtime(this);
  ProcessBuilder b=new ProcessBuilder(getApplicationInfo().nativeLibraryDir+"/libffmpeg.so","-nostdin","-v","error","-protocol_whitelist","file","-f",vtype(v),"-i",v.getPath(),"-protocol_whitelist","file","-f",vtype(a),"-i",a.getPath(),"-map","0:v:0","-map","1:a:0","-c:v","copy","-c:a",transcode?"aac":"copy","-movflags","+frag_keyframe+empty_moov+default_base_moof","-f","mp4","pipe:1");
  b.environment().put("LD_LIBRARY_PATH",libs+":"+runtime+"/usr/lib");b.redirectError(new File("/dev/null"));
  java.lang.Process p=b.start();long bytes=0;
  try(InputStream input=p.getInputStream()){
   byte[] data=new byte[131072];int n;
   while((n=input.read(data))!=-1){if(t.cancelled)throw new InterruptedException();out.write(data,0,n);bytes+=n;t.message="Finishing  ·  "+bytes/1048576+" MB";}
   if(p.waitFor()!=0||bytes<512)throw new IOException();
  }finally{p.destroyForcibly();}
 }
 String vtype(File f)throws Exception{try(InputStream in=new FileInputStream(f)){int first=in.read();return first==0x47?"mpegts":first==0x1a?"matroska":first==0xff?"aac":"mov";}}
}
