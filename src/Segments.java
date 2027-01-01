package app.localclip.mp4;

import java.io.*;
import java.net.URI;
import java.util.*;
import java.util.regex.*;

/** Finite, unencrypted HTTPS HLS playlist fetcher supporting master playlists, discontinuities, and byte-ranges. */
final class Segments {
 static final int LIMIT=4*1024*1024;
 static final Pattern MAP=Pattern.compile("(?:^|[:,])URI=\"([^\"]+)\"");
 static final Pattern BW=Pattern.compile("(?:^|,)BANDWIDTH=(\\d+)");
 static final Pattern RES=Pattern.compile("(?:^|,)RESOLUTION=(\\d+)x(\\d+)");
 static final Pattern BR=Pattern.compile("#EXT-X-BYTERANGE:(\\d+)(?:@(\\d+))?");

 static final class Part {
  final String url;
  final long offset,length; // length < 0 means full URL
  Part(String url,long offset,long length){this.url=url;this.offset=offset;this.length=length;}
 }

 static String resolve(String base,String part)throws IOException{
  try{
   String url=URI.create(base).resolve(part).toASCIIString();
   if(Links.valid(url))return url;
  }catch(IllegalArgumentException ignored){}
  throw new IOException("Unsupported segment URL");
 }

 static String pickVariant(String base,String manifest)throws IOException{
  if(!manifest.startsWith("#EXTM3U")||!manifest.contains("#EXT-X-STREAM-INF"))return null;
  String[] lines=manifest.split("\n");
  String bestUrl=null;
  long bestScore=-1;
  boolean wantUri=false;
  long curBw=0;
  int curH=0;
  for(String raw:lines){
   String line=raw.trim();
   if(line.isEmpty())continue;
   if(line.startsWith("#EXT-X-STREAM-INF:")){
    wantUri=true;curBw=0;curH=0;
    Matcher mb=BW.matcher(line);if(mb.find()){try{curBw=Long.parseLong(mb.group(1));}catch(NumberFormatException ignored){}}
    Matcher mr=RES.matcher(line);if(mr.find()){try{curH=Math.min(Integer.parseInt(mr.group(1)),Integer.parseInt(mr.group(2)));}catch(NumberFormatException ignored){}}
   }else if(wantUri&&!line.startsWith("#")){
    wantUri=false;
    String cand=resolve(base,line);
    // Prefer up to 1080p for broad Android playback compatibility, then highest bandwidth.
    long tier=(curH>0&&curH<=1080)?1_000_000_000L+curH*100_000L:(curH>1080?500_000_000L:0L);
    long score=tier+curBw;
    if(score>bestScore){bestScore=score;bestUrl=cand;}
   }
  }
  if(bestUrl==null)throw new IOException("Unsupported playlist. Try another quality.");
  return bestUrl;
 }

 static List<String> parts(String base,String manifest)throws IOException{
  List<Part> list=partEntries(base,manifest);
  List<String> urls=new ArrayList<>(list.size());
  for(Part p:list)urls.add(p.url);
  return urls;
 }

 static List<Part> partEntries(String base,String manifest)throws IOException{
  if(!manifest.startsWith("#EXTM3U"))throw new IOException("Invalid playlist");
  if(manifest.contains("#EXT-X-STREAM-INF"))throw new IOException("Master playlist must be resolved first");
  ArrayList<Part> items=new ArrayList<>();
  boolean ended=false,media=false,hasMap=false;
  long brLen=-1,brOff=-1,nextOff=0;
  for(String raw:manifest.split("\n")){
   String line=raw.trim();
   if(line.isEmpty())continue;
   if((line.startsWith("#EXT-X-KEY:")&&!line.contains("METHOD=NONE"))||line.startsWith("#EXT-X-SESSION-KEY:"))
    throw new IOException("Encrypted streams are not supported");
   if(line.equals("#EXT-X-DISCONTINUITY")||line.equals("#EXT-X-GAP"))continue;
   if(line.startsWith("#EXT-X-MAP:")){
    Matcher m=MAP.matcher(line);
    if(!items.isEmpty()||line.contains("BYTERANGE=")||!m.find())throw new IOException("Unsupported initialization segment");
    items.add(new Part(resolve(base,m.group(1)),0,-1));hasMap=true;
   }else if(line.startsWith("#EXT-X-BYTERANGE:")){
    Matcher mb=BR.matcher(line);
    if(!mb.matches())throw new IOException("Unsupported playlist. Try another quality.");
    brLen=Long.parseLong(mb.group(1));
    brOff=mb.group(2)!=null?Long.parseLong(mb.group(2)):nextOff;
    nextOff=brOff+brLen;
   }else if(line.startsWith("#EXTINF:"))media=true;
   else if(line.equals("#EXT-X-ENDLIST"))ended=true;
   else if(!line.startsWith("#")){
    if(!media)throw new IOException("Expected a media playlist");
    items.add(new Part(resolve(base,line),brOff,brLen));
    media=false;brLen=-1;brOff=-1;
   }
  }
  if(!ended||media||items.size()<=(hasMap?1:0))throw new IOException("Live or incomplete playlist");
  return items;
 }

 private static String fetchManifest(Transfer t,String url,Map<String,String> headers)throws Exception{
  ByteArrayOutputStream list=new ByteArrayOutputStream(){
   public synchronized void write(byte[] data,int off,int len){
    if(len>LIMIT-size())throw new IllegalArgumentException("Playlist too large");
    super.write(data,off,len);
   }
  };
  t.get(url,headers,list,"Playlist");
  return list.toString("UTF-8");
 }

 private static void fetchPart(Transfer t,Part part,Map<String,String> headers,OutputStream out)throws Exception{
  if(part.length<=0){
   t.get(part.url,headers,out,"Segment");
   return;
  }
  Map<String,String> ranged=new HashMap<>(headers);
  long end=part.offset+part.length-1;
  ranged.put("Range","bytes="+part.offset+"-"+end);
  t.get(part.url,ranged,out,"Segment");
 }

 static void fetch(Transfer t,String url,Map<String,String> headers,OutputStream dest)throws Exception{
  String activeUrl=url;
  String manifest=fetchManifest(t,activeUrl,headers);
  // Follow master playlists automatically (up to 2 hops).
  for(int hop=0;hop<2;hop++){
   String variant=pickVariant(activeUrl,manifest);
   if(variant==null)break;
   activeUrl=variant;
   manifest=fetchManifest(t,activeUrl,headers);
  }
  List<Part> items=partEntries(activeUrl,manifest);
  int total=items.size();
  if(total<=3){
   for(int i=0;i<total;i++){
    t.waitForResume();
    t.percent=(int)(100L*i/total);
    t.message="Downloading  ·  "+(i+1)+" of "+total;
    fetchPart(t,items.get(i),headers,dest);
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
     final Part p=items.get(i);
     futures.add(pool.submit(()->{
      t.waitForResume();
      ByteArrayOutputStream buf=new ByteArrayOutputStream(65536);
      fetchPart(t,p,headers,buf);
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
