package app.localclip.mp4;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import javax.net.ssl.SSLException;

class Transfer {
 volatile boolean paused,cancelled;
 volatile int percent=-1;
 volatile String message="";
 private volatile boolean failed;
 private final long[] totals={-1,-1}, offsets={0,0};
 private long lastTime,lastBytes;
 private int tracks=1;
 private static final int MAX_RETRIES=3;

 interface Task { void run() throws Exception; }
 void parallel(Task video,Task audio)throws Exception{
  tracks=2;
  message="Connecting video + audio…";
  AtomicReference<Exception> first=new AtomicReference<>();
  Thread other=new Thread(()->{
   try{audio.run();}catch(Exception e){first.compareAndSet(null,e);failed=true;}
  },"LocalClip audio");
  other.start();
  try{video.run();}catch(Exception e){first.compareAndSet(null,e);failed=true;}
  finally{other.join();}
  if(first.get()!=null)throw first.get();
 }
 void waitForResume()throws InterruptedException{
  while(paused&&!cancelled&&!failed)Thread.sleep(120);
  if(cancelled||failed)throw new InterruptedException();
 }
 HttpURLConnection connect(String u)throws Exception{return (HttpURLConnection)URI.create(u).toURL().openConnection();}
 private synchronized void progress(int slot,long done,long total){
  offsets[slot]=done;totals[slot]=total;
  long now=System.nanoTime(),bytes=offsets[0]+offsets[1];
  if(lastTime==0){lastTime=now;lastBytes=bytes;return;}
  double elapsed=(now-lastTime)/1e9;
  if(elapsed<0.45)return;
  long size=totals[0];
  if(tracks==2)size=size>0&&totals[1]>0?size+totals[1]:-1;
  double rate=(bytes-lastBytes)/elapsed/1000000;
  percent=size>0?Math.min(100,(int)(bytes*100.0/size)):-1;
  String pct=size>0?Math.min(100,(int)(bytes*100.0/size))+"%  ·  ":"";
  message=pct+String.format(Locale.US,"%.1f MB  ·  %.2f MB/s",bytes/1e6,rate);
  lastTime=now;lastBytes=bytes;
 }
 private static class Stop extends IOException {Stop(String reason){super(reason);}}
 private void backoff(int count,String label)throws InterruptedException{
  message=label+" reconnecting  ·  "+count+" of "+MAX_RETRIES;
  for(int n=0;n<(5<<(count-1));n++){waitForResume();Thread.sleep(100);}
 }
 void get(String url,Map<String,String> headers,OutputStream out,String label)throws Exception{
  if(!Links.valid(url))throw new IOException("Invalid HTTPS link");
  boolean part=label.equals("Segment");
  int slot=tracks==2&&label.equals("Audio")?1:0, retries=0;
  long done=0,total=-1;
  String tag=null;
  byte[] data=new byte[131072];
  if(!part&&tracks==1)message="Connecting…";
  if(!part)progress(slot,0,-1);
  for(;;){
   waitForResume();
   HttpURLConnection c=null;
   boolean local=false;
   try{
    c=connect(url);
    c.setConnectTimeout(15000);c.setReadTimeout(22000);
    c.setRequestProperty("Accept-Encoding","identity");
    for(Map.Entry<String,String> e:headers.entrySet())c.setRequestProperty(e.getKey(),e.getValue());
    if(done>0){c.setRequestProperty("Range","bytes="+done+"-");if(tag!=null)c.setRequestProperty("If-Range",tag);}
    int code=c.getResponseCode();
    if(code==408||code==500||code==502||code==503||code==504){
     if(c.getHeaderField("Retry-After")!=null)throw new Stop("Server busy. Try again later.");
     throw new IOException("Temporary server error");
    }
    if(code==429)throw new Stop("Too many requests. Please try again later.");
    if(code==403||code==401||code==410)throw new Stop("Link expired or restricted. Tap Refresh link.");
    if(code!=200&&code!=206)throw new Stop("Source returned "+code+". Try a fresh link.");
    String type=c.getContentType();
    if(!label.equals("Playlist")&&type!=null&&type.toLowerCase(Locale.ROOT).matches("(text/.*|application/json.*)"))throw new Stop("No video here. Tap Refresh link.");
    if(done>0&&code!=206)throw new Stop("Server refused resume. Start again.");
    String current=c.getHeaderField("ETag");
    if(current==null||current.startsWith("W/"))current=c.getHeaderField("Last-Modified");
    if(done>0&&tag!=null&&current!=null&&!tag.equals(current))throw new Stop("Source changed. Start again.");
    if(done==0)tag=current;
    long end=-1;
    if(code==206){
     String range=c.getHeaderField("Content-Range");
     if(range==null||!range.startsWith("bytes "+done+"-"))throw new Stop("Invalid resume range");
     try{
      int slash=range.indexOf('/');
      end=Long.parseLong(range.substring(range.indexOf('-')+1,slash))+1;
      long size=Long.parseLong(range.substring(slash+1));
      if(end<=done||end>size||total>=0&&total!=size)throw new Stop("Source changed");
      total=size;
     }catch(RuntimeException e){throw new Stop("Invalid resume range");}
    }else end=total=c.getContentLengthLong();
    boolean ranges=code==206||"bytes".equalsIgnoreCase(c.getHeaderField("Accept-Ranges"));
    InputStream in=c.getInputStream();
    while(true){
     if(paused&&ranges&&done>0&&done!=total)break;
     waitForResume();
     int n=in.read(data);
     if(n<0){
      if(done==0||end>=0&&done!=end)throw new EOFException();
      if(total>done)break;
      local=true;out.flush();return;
     }
     if(end>=0&&done+n>end)throw new Stop("Unexpected media size");
     local=true;out.write(data,0,n);local=false;
     done+=n;if(!part)progress(slot,done,total);
     if(done==total){local=true;out.flush();return;}
    }
   }catch(Stop|SSLException e){throw e;}
   catch(IOException e){
    if(local)throw new Stop("Cannot save. Check free storage.");
    if(++retries>MAX_RETRIES)throw new Stop("Connection lost after 3 retries. Tap Refresh link.");
    if(c!=null){c.disconnect();c=null;}
    backoff(retries,label);
    }finally{if(c!=null)c.disconnect();}
  }
 }

 static boolean isGoogleVideo(String u){
  return Links.is(Links.host(u),"googlevideo.com");
 }

 static String queryParam(String url,String name){
  try{
   String q=URI.create(url).getRawQuery();
   if(q==null)return null;
   String prefix=name+"=";
   for(String part:q.split("&")){
    if(part.startsWith(prefix))return part.substring(prefix.length());
   }
  }catch(Exception ignored){}
  return null;
 }

 static String withRangeParam(String url,long start,long end){
  int hash=url.indexOf('#');
  String frag=hash>=0?url.substring(hash):"";
  String base=hash>=0?url.substring(0,hash):url;
  int q=base.indexOf('?');
  String range="range="+start+"-"+end;
  if(q<0)return base+"?"+range+frag;
  String prefix=base.substring(0,q+1);
  String query=base.substring(q+1);
  StringBuilder out=new StringBuilder(prefix);
  boolean replaced=false,first=true;
  for(String part:query.split("&")){
   if(part.isEmpty())continue;
   if(!first)out.append('&');
   first=false;
   if(part.startsWith("range=")){out.append(range);replaced=true;}
   else out.append(part);
  }
  if(!replaced){
   if(!first)out.append('&');
   out.append(range);
  }
  return out.append(frag).toString();
 }

 private static final long CHUNK_SIZE=4L*1024L*1024L;
 private static final long MIN_PARALLEL_SIZE=2L*1024L*1024L;

 static boolean isExpiredError(Throwable e){
  return e!=null&&String.valueOf(e.getMessage()).toLowerCase(Locale.ROOT).contains("expired or restricted");
 }

 void getFast(String url,Map<String,String> headers,File dest,String label)throws Exception{
  if(!Links.valid(url))throw new IOException("Invalid HTTPS link");
  if(!isGoogleVideo(url)){
   try(OutputStream out=new BufferedOutputStream(new FileOutputStream(dest),131072)){
    get(url,headers,out,label);
   }
   return;
  }
  long total=-1;
  String clen=queryParam(url,"clen");
  if(clen!=null){
   try{total=Long.parseLong(clen);}catch(NumberFormatException ignored){}
  }
  if(total<=MIN_PARALLEL_SIZE){
   try(OutputStream out=new BufferedOutputStream(new FileOutputStream(dest),131072)){
    get(url,headers,out,label);
   }
   return;
  }
  int slot=tracks==2&&label.equals("Audio")?1:0;
  int workers=label.equals("Audio")?2:4;
  final long size=total;
  final java.util.concurrent.atomic.AtomicLong doneBytes=new java.util.concurrent.atomic.AtomicLong(0);
  final int chunkCount=(int)((size+CHUNK_SIZE-1)/CHUNK_SIZE);
  final java.util.concurrent.atomic.AtomicInteger nextChunk=new java.util.concurrent.atomic.AtomicInteger(0);
  final AtomicReference<Exception> error=new AtomicReference<>();
  final java.util.concurrent.atomic.AtomicBoolean localAbort=new java.util.concurrent.atomic.AtomicBoolean(false);
  progress(slot,0,size);
  try(RandomAccessFile raf=new RandomAccessFile(dest,"rw")){
   raf.setLength(size);
   final java.nio.channels.FileChannel ch=raf.getChannel();
   List<Thread> pool=new ArrayList<>(workers);
   for(int w=0;w<workers;w++){
    Thread th=new Thread(()->{
     byte[] buf=new byte[131072];
     while(error.get()==null&&!localAbort.get()&&!cancelled&&!failed){
      int idx=nextChunk.getAndIncrement();
      if(idx>=chunkCount)return;
      long start=idx*CHUNK_SIZE;
      long end=Math.min(size-1,start+CHUNK_SIZE-1);
      try{
       fetchChunk(url,headers,ch,start,end,slot,size,doneBytes,buf,label,localAbort);
      }catch(Exception e){
       error.compareAndSet(null,e);
       localAbort.set(true);
       return;
      }
     }
    },"LocalClip "+label+"-"+w);
    th.start();
    pool.add(th);
   }
   for(Thread th:pool)th.join();
  }
  if(error.get()!=null){
   Exception ex=error.get();
   // Some signed googlevideo URLs reject modified ?range= query strings with 403.
   // Retry once locally with the untouched original URL using standard HTTP Range headers
   // without clearing or racing the sibling parallel track's failed flag.
   if(!cancelled&&!failed&&ex instanceof Stop&&isExpiredError(ex)){
    dest.delete();
    try(OutputStream out=new BufferedOutputStream(new FileOutputStream(dest),131072)){
     get(url,headers,out,label);
    }
    return;
   }
   throw ex;
  }
  if(cancelled||failed)throw new InterruptedException();
  progress(slot,size,size);
 }

 private void fetchChunk(String baseUrl,Map<String,String> headers,java.nio.channels.FileChannel ch,long start,long end,int slot,long total,java.util.concurrent.atomic.AtomicLong doneBytes,byte[] buf,String label,java.util.concurrent.atomic.AtomicBoolean localAbort)throws Exception{
  long pos=start;
  int retries=0;
  for(;;){
   if(localAbort.get())throw new InterruptedException();
   waitForResume();
   HttpURLConnection c=null;
   try{
    c=connect(withRangeParam(baseUrl,pos,end));
    c.setConnectTimeout(10000);c.setReadTimeout(18000);
    c.setRequestProperty("Accept-Encoding","identity");
    for(Map.Entry<String,String> e:headers.entrySet())c.setRequestProperty(e.getKey(),e.getValue());
    int code=c.getResponseCode();
    if(code==408||code==500||code==502||code==503||code==504){
     if(c.getHeaderField("Retry-After")!=null)throw new Stop("Server busy. Try again later.");
     throw new IOException("Temporary server error");
    }
    if(code==429)throw new Stop("Too many requests. Please try again later.");
    if(code==403||code==401||code==410)throw new Stop("Link expired or restricted. Tap Refresh link.");
    if(code!=200&&code!=206)throw new Stop("Source returned "+code+". Try a fresh link.");
    InputStream in=c.getInputStream();
    while(pos<=end){
     if(localAbort.get())throw new InterruptedException();
     waitForResume();
     int max=(int)Math.min(buf.length,end-pos+1);
     int n=in.read(buf,0,max);
     if(n<0){
      if(pos<=end)throw new EOFException("Incomplete chunk");
      break;
     }
     java.nio.ByteBuffer bb=java.nio.ByteBuffer.wrap(buf,0,n);
     while(bb.hasRemaining())pos+=ch.write(bb,pos);
     long combined=doneBytes.addAndGet(n);
     progress(slot,combined,total);
    }
    return;
   }catch(Stop|SSLException e){throw e;}
   catch(IOException e){
    if(++retries>MAX_RETRIES)throw new Stop("Connection lost after 3 retries. Tap Refresh link.");
    if(c!=null){c.disconnect();c=null;}
    backoff(retries,label);
   }finally{if(c!=null)c.disconnect();}
  }
 }
}
