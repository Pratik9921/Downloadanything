package app.localclip.mp4;
import android.app.*;
import android.os.*;
import android.content.*;
import android.net.Uri;
import android.media.*;
import android.provider.MediaStore;
import java.io.*;
import java.util.*;
import java.nio.*;
import org.json.JSONObject;

public class AudioJob extends Service {
 static volatile Uri saved;
 static volatile String status="";
 static volatile boolean busy,cancel;
 static volatile Transfer fetching;
 static void cancelJob(){cancel=true;Transfer t=fetching;if(t!=null)t.cancelled=true;}
 static String display(){Transfer t=fetching;return t==null?status:"Audio  •  "+t.message;}
 private NotificationManager manager;
 private final String channel="mp3";
 public IBinder onBind(Intent i){return null;}
 private Notification notice(String s){
  PendingIntent open=PendingIntent.getActivity(this,1,new Intent(this,Main.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE);
  return new Notification.Builder(this,channel).setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle("LocalClip  •  MP3").setContentText(s).setContentIntent(open).setOnlyAlertOnce(true).build();
 }
 public int onStartCommand(Intent i,int flags,int id){
  if(busy)return START_NOT_STICKY;
  manager=getSystemService(NotificationManager.class);
  manager.createNotificationChannel(new NotificationChannel(channel,"MP3 conversion",NotificationManager.IMPORTANCE_LOW));
  saved=null;status=i.getBooleanExtra("dedicated",false)?"Downloading audio…":"Opening media…";startForeground(92,notice(status),Build.VERSION.SDK_INT>=35?android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING:android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);busy=true;cancel=false;
  new Thread(()->{
   File tmp=new File(getCacheDir(),"track51.part");
   Uri target=null;String result="Conversion failed. Try again.";
   try{
    String dataUrl=i.getDataString();
    String hdrStr=i.getStringExtra("headers");
    if(hdrStr==null)hdrStr="{}";
    String sourceUrl=i.getStringExtra("sourceUrl");
    if(sourceUrl==null)sourceUrl="";
    String rawTitle=i.getStringExtra("title");
    boolean dedicated=i.getBooleanExtra("dedicated",false);
    boolean isHls=i.getBooleanExtra("hls",false);
    if(dedicated){
     for(int attempt=0;attempt<3;attempt++){
      if(cancel)throw new InterruptedException();
      tmp.delete();
      Transfer transfer=new Transfer();
      fetching=transfer;
      try{
       Map<String,String> hdrs=VideoJob.headers(new JSONObject(hdrStr));
       if(isHls){
        try(OutputStream audio=new BufferedOutputStream(new FileOutputStream(tmp),131072)){
         Segments.fetch(transfer,dataUrl,hdrs,audio);
        }
       }else{
        transfer.getFast(dataUrl,hdrs,tmp,"Audio");
       }
       break;
      }catch(Exception ex){
       if(cancel)throw new InterruptedException();
       if(attempt<2&&Links.valid(sourceUrl)&&Transfer.isExpiredError(ex)){
        status="Refreshing audio link…";
        JSONObject fresh=Resolver.freshForDownload(AudioJob.this,sourceUrl,360,null);
        if(fresh!=null){
         String freshSound=fresh.optString("sound",fresh.optString("audio",""));
         if(Links.valid(freshSound)){
          dataUrl=freshSound;
          JSONObject fh=fresh.optJSONObject("soundHeaders");
          if(fh==null)fh=fresh.optJSONObject("audioHeaders");
          if(fh==null)fh=fresh.optJSONObject("headers");
          hdrStr=fh==null?"{}":fh.toString();
          isHls=false;
          continue;
         }else if(Links.valid(fresh.optString("url"))){
          dataUrl=fresh.optString("url");
          JSONObject fh=fresh.optJSONObject("headers");
          hdrStr=fh==null?"{}":fh.toString();
          isHls=fresh.optBoolean("hls",false);
          continue;
         }
        }
       }
       throw ex;
      }finally{fetching=null;}
     }
     if(cancel)throw new InterruptedException();
     status="Converting MP3…";
    }
    String cleanTitle=(rawTitle==null?"":rawTitle).replaceAll("[^\\p{L}\\p{M}\\p{N} _-]","").trim();
    if(cleanTitle.isEmpty())cleanTitle="LocalClip";
    if(cleanTitle.length()>56)cleanTitle=cleanTitle.substring(0,56).trim();
    String name=cleanTitle+"-"+System.currentTimeMillis()+".mp3";
    ContentValues v=new ContentValues();v.put("_display_name",name);v.put("mime_type","audio/mpeg");v.put("relative_path","Download/LocalClip");v.put("is_pending",1);
    target=getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,v);
    if(target==null)throw new IOException();
    try(OutputStream out=new BufferedOutputStream(getContentResolver().openOutputStream(target),65536)){convert(i,tmp,out);}
    if(cancel)throw new InterruptedException();
    v.clear();v.put("is_pending",0);
    if(getContentResolver().update(target,v,null,null)!=1)throw new IOException();
    saved=target;target=null;result="MP3 saved";
   }catch(UnsupportedOperationException e){result="Choose a video with a mono or stereo audio track.";}
   catch(Exception|LinkageError e){if(cancel)result="Conversion cancelled";else if(e instanceof LinkageError)result="MP3 encoder unavailable on this phone.";}
   finally{
    tmp.delete();
    if(target!=null)try{getContentResolver().delete(target,null,null);}catch(Exception ignored){}
    final String done=result;
    new Handler(Looper.getMainLooper()).post(()->{status=done;busy=false;stopForeground(STOP_FOREGROUND_REMOVE);manager.notify(93,notice(done));stopSelf();});
   }
  }).start();return START_NOT_STICKY;
 }
 public void onTimeout(int id,int type){cancelJob();stopSelf();}
 private void convert(Intent i,File tmp,OutputStream output)throws Exception{
  MediaExtractor x=new MediaExtractor();MediaCodec dec=null;Encoder enc=null;
  try{
   Uri u=i.getData();
   if(i.getBooleanExtra("dedicated",false))x.setDataSource(tmp.getAbsolutePath());
   else if("content".equals(u.getScheme()))x.setDataSource(this,u,null);
   else{
    if(!Links.valid(u.toString()))throw new IOException();
    JSONObject o=new JSONObject(i.getStringExtra("headers"));Map<String,String> headers=new HashMap<>();
    Iterator<String> keys=o.keys();while(keys.hasNext()){String key=keys.next();headers.put(key,o.getString(key));}
    x.setDataSource(u.toString(),headers);
   }
   MediaFormat f=null;
   for(int t=0;t<x.getTrackCount();t++){MediaFormat a=x.getTrackFormat(t);if(a.getString(MediaFormat.KEY_MIME).startsWith("audio/")){x.selectTrack(t);f=a;break;}}
   if(f==null||f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)>2)throw new UnsupportedOperationException();
   long total=f.containsKey(MediaFormat.KEY_DURATION)?f.getLong(MediaFormat.KEY_DURATION):-1;
   dec=MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME));dec.configure(f,null,null,0);dec.start();
   MediaCodec.BufferInfo bi=new MediaCodec.BufferInfo();
   boolean ended=false;long last=0,pts=0;short[] samples=new short[16384];
   while(!cancel){
    if(!ended){
     int k=dec.dequeueInputBuffer(10000);
     if(k>=0){
      ByteBuffer in=dec.getInputBuffer(k);in.clear();int n=x.readSampleData(in,0);
      if(n<0){dec.queueInputBuffer(k,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);ended=true;}
      else{dec.queueInputBuffer(k,0,n,x.getSampleTime(),0);x.advance();}
     }
    }
    int k=dec.dequeueOutputBuffer(bi,10000);
    if(k<0)continue;
    if(bi.size>0&&(bi.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0){
     if(enc==null){
      MediaFormat actual=dec.getOutputFormat();
      if(actual.containsKey(MediaFormat.KEY_PCM_ENCODING)&&actual.getInteger(MediaFormat.KEY_PCM_ENCODING)!=AudioFormat.ENCODING_PCM_16BIT)throw new UnsupportedOperationException();
      enc=new Encoder(getApplicationInfo().nativeLibraryDir+"/libmp3lame.so",actual.getInteger(MediaFormat.KEY_SAMPLE_RATE),actual.getInteger(MediaFormat.KEY_CHANNEL_COUNT),output);
     }
     ByteBuffer buf=dec.getOutputBuffer(k);buf.position(bi.offset);buf.limit(bi.offset+bi.size);
     ShortBuffer pcm=buf.order(ByteOrder.nativeOrder()).asShortBuffer();
     while(pcm.hasRemaining()){int n=Math.min(samples.length,pcm.remaining());pcm.get(samples,0,n);enc.write(samples,n);}
     pts=Math.max(pts,bi.presentationTimeUs);
     if(SystemClock.elapsedRealtime()-last>2000){last=SystemClock.elapsedRealtime();status="Converting MP3  •  "+(total>0?Math.min(99,pts*100/total)+"%":pts/1000000+"s");manager.notify(92,notice(status));}
    }
    dec.releaseOutputBuffer(k,false);if((bi.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0)break;
   }
   if(cancel||enc==null||total>0&&pts+Math.max(3000000L,total/100)<total)throw new IOException();
   enc.finish();
  }finally{if(enc!=null)enc.close();if(dec!=null)dec.release();x.release();}
 }
}
