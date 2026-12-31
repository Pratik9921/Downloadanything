package app.localclip.mp4;

import java.io.*;
import java.net.URI;
import java.util.*;
import java.util.regex.*;

/** A finite, unencrypted HTTPS media playlist. Master playlists are resolved by yt-dlp. */
final class Segments {
 static final int LIMIT=4*1024*1024;
 static final Pattern MAP=Pattern.compile("(?:^|[:,])URI=\"([^\"]+)\"");
 static String resolve(String base,String part)throws IOException{
  try{
   String url=URI.create(base).resolve(part).toASCIIString();
   if(Links.valid(url))return url;
  }catch(IllegalArgumentException ignored){}
  throw new IOException("Unsupported segment URL");
 }
 static List<String> parts(String base,String manifest)throws IOException{
  if(!manifest.startsWith("#EXTM3U"))throw new IOException("Invalid playlist");
  ArrayList<String> urls=new ArrayList<>();
  boolean ended=false,media=false,hasMap=false;
  for(String raw:manifest.split("\n")){
   String line=raw.trim();
   if(line.isEmpty())continue;
   if(line.startsWith("#EXT-X-KEY:")&&!line.equals("#EXT-X-KEY:METHOD=NONE")||line.startsWith("#EXT-X-SESSION-KEY:"))
    throw new IOException("Encrypted streams are not supported");
   if(line.startsWith("#EXT-X-STREAM-INF")||line.startsWith("#EXT-X-BYTERANGE")||line.equals("#EXT-X-GAP")||line.equals("#EXT-X-DISCONTINUITY"))
    throw new IOException("Unsupported playlist. Try another quality.");
   if(line.startsWith("#EXT-X-MAP:")){
    Matcher m=MAP.matcher(line);
    if(!urls.isEmpty()||line.contains("BYTERANGE=")||!m.find())throw new IOException("Unsupported initialization segment");
    urls.add(resolve(base,m.group(1)));hasMap=true;
   }else if(line.startsWith("#EXTINF:"))media=true;
   else if(line.equals("#EXT-X-ENDLIST"))ended=true;
   else if(!line.startsWith("#")){
    if(!media)throw new IOException("Expected a media playlist");
    urls.add(resolve(base,line));media=false;
   }
  }
  if(!ended||media||urls.size()<=(hasMap?1:0))throw new IOException("Live or incomplete playlist");
  return urls;
 }
 static void fetch(Transfer t,String url,Map<String,String> headers,OutputStream dest)throws Exception{
  ByteArrayOutputStream list=new ByteArrayOutputStream(){
   public synchronized void write(byte[] data,int off,int len){
    if(len>LIMIT-size())throw new IllegalArgumentException("Playlist too large");
    super.write(data,off,len);
   }
  };
  t.get(url,headers,list,"Playlist");
  List<String> urls=parts(url,list.toString("UTF-8"));
  int total=urls.size();
  if(total<=3){
   for(int i=0;i<total;i++){
    t.waitForResume();
    t.percent=(int)(100L*i/total);
    t.message="Downloading  ·  "+(i+1)+" of "+total;
    t.get(urls.get(i),headers,dest,"Segment");
   }
   dest.flush();
   return;
  }
  int batchSize=4;
  java.util.concurrent.ExecutorService pool=java.util.concurrent.Executors.newFixedThreadPool(batchSize);
  java.util.concurrent.atomic.AtomicInteger completed=new java.util.concurrent.atomic.AtomicInteger();
  try{
   for(int start=0;start<total;start+=batchSize){
    t.waitForResume();
    int end=Math.min(total,start+batchSize);
    List<java.util.concurrent.Future<byte[]>> futures=new ArrayList<>(end-start);
    for(int i=start;i<end;i++){
     final String partUrl=urls.get(i);
     futures.add(pool.submit(()->{
      t.waitForResume();
      ByteArrayOutputStream buf=new ByteArrayOutputStream(65536);
      t.get(partUrl,headers,buf,"Segment");
      int done=completed.incrementAndGet();
      t.percent=(int)(100L*done/total);
      t.message="Downloading  ·  "+done+" of "+total;
      return buf.toByteArray();
     }));
    }
    for(java.util.concurrent.Future<byte[]> f:futures){
     try{dest.write(f.get());}
     catch(java.util.concurrent.ExecutionException e){
      Throwable cause=e.getCause();
      if(cause instanceof Exception)throw (Exception)cause;
      throw new IOException("Segment download failed");
     }
    }
   }
  }finally{pool.shutdownNow();}
  dest.flush();
 }
}
