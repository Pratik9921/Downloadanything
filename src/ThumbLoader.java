package app.localclip.mp4;

import android.content.Context;
import android.graphics.*;
import android.os.*;
import android.util.LruCache;
import android.widget.ImageView;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;

/** Fast two-tier (memory LruCache + disk cache) thumbnail loader for 60/120fps native feeds. */
final class ThumbLoader {
 interface Callback { void onLoaded(Bitmap bmp); }

 private static volatile ThumbLoader instance;
 static synchronized ThumbLoader get(Context c){
  if(instance==null)instance=new ThumbLoader(c.getApplicationContext());
  return instance;
 }

 private final File diskDir;
 private final LruCache<String,Bitmap> mem;
 private final ExecutorService pool=Executors.newFixedThreadPool(4,r->{
  Thread t=new Thread(r,"ThumbLoader");t.setPriority(Thread.NORM_PRIORITY-1);t.setDaemon(true);return t;
 });
 private final Handler main=new Handler(Looper.getMainLooper());
 private final Set<String> inflight=Collections.newSetFromMap(new ConcurrentHashMap<>());

 private ThumbLoader(Context app){
  diskDir=new File(app.getCacheDir(),"thumbs");
  diskDir.mkdirs();
  int maxKb=(int)(Runtime.getRuntime().maxMemory()/1024L);
  int cacheKb=Math.min(16*1024,Math.max(4*1024,maxKb/10));
  mem=new LruCache<String,Bitmap>(cacheKb){
   protected int sizeOf(String key,Bitmap b){return Math.max(1,b.getByteCount()/1024);}
  };
 }

 void bind(final ImageView view,final String url){
  view.setTag(url);
  if(url==null||!Links.valid(url)){view.setImageDrawable(null);return;}
  Bitmap hit=mem.get(url);
  if(hit!=null&&!hit.isRecycled()){view.setImageBitmap(hit);return;}
  view.setImageDrawable(null);
  fetch(url,bmp->{
   if(bmp!=null&&url.equals(view.getTag()))view.setImageBitmap(bmp);
  });
 }

 void fetch(final String url,final Callback cb){
  if(url==null||!Links.valid(url))return;
  Bitmap hit=mem.get(url);
  if(hit!=null&&!hit.isRecycled()){main.post(()->cb.onLoaded(hit));return;}
  if(!inflight.add(url))return;
  pool.execute(()->{
   Bitmap bmp=null;
   try{
    File f=diskFile(url);
    if(f.isFile()&&f.length()>64){
     bmp=BitmapFactory.decodeFile(f.getAbsolutePath());
    }
    if(bmp==null){
     HttpURLConnection c=(HttpURLConnection)URI.create(url).toURL().openConnection();
     c.setConnectTimeout(5000);c.setReadTimeout(7000);
     c.setRequestProperty("User-Agent","Mozilla/5.0");
     try{
      if(c.getResponseCode()==200){
       ByteArrayOutputStream out=new ByteArrayOutputStream(32768);
       try(InputStream in=c.getInputStream()){
        byte[] buf=new byte[8192];int n;
        while((n=in.read(buf))!=-1){
         if(out.size()>2*1024*1024)break;
         out.write(buf,0,n);
        }
       }
       byte[] data=out.toByteArray();
       bmp=BitmapFactory.decodeByteArray(data,0,data.length);
       if(bmp!=null){
        try(FileOutputStream fos=new FileOutputStream(f)){fos.write(data);}catch(Exception ignored){}
       }
      }
     }finally{c.disconnect();}
    }
    if(bmp!=null)mem.put(url,bmp);
   }catch(Exception ignored){
   }finally{
    inflight.remove(url);
   }
   final Bitmap done=bmp;
   main.post(()->cb.onLoaded(done));
  });
 }

 private File diskFile(String url){
  try{
   MessageDigest md=MessageDigest.getInstance("SHA-1");
   byte[] d=md.digest(url.getBytes("UTF-8"));
   StringBuilder sb=new StringBuilder(40);
   for(byte b:d)sb.append(String.format(Locale.US,"%02x",b&0xff));
   return new File(diskDir,sb.toString()+".img");
  }catch(Exception e){
   return new File(diskDir,Integer.toHexString(url.hashCode())+".img");
  }
 }

 void trim(){mem.evictAll();}
}
