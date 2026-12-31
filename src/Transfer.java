package app.localclip.mp4;
import java.io.*;
import java.net.*;
import java.util.*;

class Transfer {
 volatile boolean paused,cancelled;
 volatile String message="";
 void waitForResume()throws InterruptedException{
  while(paused&&!cancelled)Thread.sleep(150);
  if(cancelled)throw new InterruptedException();
 }
 HttpURLConnection connect(String u)throws Exception{return (HttpURLConnection)new URL(u).openConnection();}
 void get(String url,Map<String,String> headers,OutputStream out,String label)throws Exception{
  if(!Links.valid(url))throw new IOException("Invalid HTTPS link");
  long done=0,total=-1,last=0;String tag=null;
  byte[] data=new byte[131072];
  message=label+"  ·  Connecting…";
  for(;;){
   waitForResume();
   HttpURLConnection c=connect(url);
   try{
    c.setConnectTimeout(18000);c.setReadTimeout(30000);
    c.setRequestProperty("Accept-Encoding","identity");
    for(Map.Entry<String,String> e:headers.entrySet())c.setRequestProperty(e.getKey(),e.getValue());
    if(done>0){c.setRequestProperty("Range","bytes="+done+"-");if(tag!=null)c.setRequestProperty("If-Range",tag);}
    int code=c.getResponseCode();
    String range=c.getHeaderField("Content-Range");
    if(code!=200&&code!=206)throw new IOException("Source returned "+code+". Try a fresh link.");
    if(c.getContentType()!=null&&c.getContentType().toLowerCase(Locale.ROOT).startsWith("text/"))throw new IOException("No media at this address");
    if(done>0&&code!=206)throw new IOException("Server refused resume. Start again.");
    if(code==206){
     if(range==null||!range.startsWith("bytes "+done+"-"))throw new IOException("Invalid resume range");
     long size=Long.parseLong(range.substring(range.indexOf('/')+1));
     if(total>=0&&total!=size)throw new IOException("Source changed");
     total=size;
    }else total=c.getContentLengthLong();
    if(done==0){tag=c.getHeaderField("ETag");if(tag==null||tag.startsWith("W/"))tag=c.getHeaderField("Last-Modified");}
    boolean ranges=code==206||"bytes".equalsIgnoreCase(c.getHeaderField("Accept-Ranges"));
    try(InputStream in=c.getInputStream()){
     while(true){
      if(paused&&ranges&&done>0&&done!=total)break;
      waitForResume();
      int n=in.read(data);
      if(n<0){
       if(done==0||total>=0&&done!=total)throw new IOException("Incomplete download. Retry with a fresh link.");
       out.flush();return;
      }
      out.write(data,0,n);done+=n;
      if(System.currentTimeMillis()-last>400){last=System.currentTimeMillis();message=label+"  ·  "+(total>0?Math.min(100,(int)(done*100.0/total))+"%  ·  ":"")+String.format(Locale.US,"%.1f MB",done/1048576.0);}
     }
    }
   }finally{c.disconnect();}
  }
 }
}
