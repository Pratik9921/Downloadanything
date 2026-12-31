package app.localclip.mp4;

import java.io.*;
import java.net.*;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;

/**
 * Tiny on-device loopback HTTP proxy (127.0.0.1 only) that relays remote video/audio streams
 * to Android's native MediaPlayer with exact matching User-Agent/Referer/Origin headers,
 * full HTTP Range support, and silent refresh on HTTP 403/401/410.
 */
final class LocalProxy {
 interface Refresher {
  Entry refresh(String key,Entry current);
 }
 static final class Entry {
  final String url;
  final Map<String,String> headers;
  final long createdAt;
  Entry(String url,Map<String,String> headers){
   this.url=url;
   this.headers=headers==null?new HashMap<>():new HashMap<>(headers);
   this.createdAt=System.currentTimeMillis();
  }
 }

 private static volatile LocalProxy instance;
 static synchronized LocalProxy get(){
  if(instance==null){
   LocalProxy p=new LocalProxy();
   try{p.start();instance=p;}catch(IOException ignored){}
  }
  return instance;
 }

 private ServerSocket socket;
 private int port;
 private final String token;
 private final ExecutorService pool=Executors.newCachedThreadPool(r->{
  Thread t=new Thread(r,"LocalProxy");t.setDaemon(true);return t;
 });
 private final ConcurrentHashMap<String,Entry> routes=new ConcurrentHashMap<>();
 private volatile Refresher refresher;
 private volatile boolean closed;

 LocalProxy(){
  byte[] b=new byte[16];
  new SecureRandom().nextBytes(b);
  StringBuilder sb=new StringBuilder(32);
  for(byte x:b)sb.append(String.format(Locale.US,"%02x",x&0xff));
  token=sb.toString();
 }

 void setRefresher(Refresher r){refresher=r;}

 synchronized void start()throws IOException{
  if(socket!=null&&!socket.isClosed())return;
  closed=false;
  socket=new ServerSocket(0,16,InetAddress.getByName("127.0.0.1"));
  port=socket.getLocalPort();
  pool.execute(()->{
   while(!closed){
    try{
     final Socket s=socket.accept();
     pool.execute(()->handle(s));
    }catch(IOException e){
     if(closed)break;
    }
   }
  });
 }

 String register(String key,String remoteUrl,Map<String,String> headers){
  if(socket==null||socket.isClosed()||!Links.valid(remoteUrl))return remoteUrl;
  routes.put(key,new Entry(remoteUrl,headers));
  return "http://127.0.0.1:"+port+"/"+token+"/"+key;
 }

 void clear(){routes.clear();}

 synchronized void close(){
  closed=true;
  routes.clear();
  try{if(socket!=null)socket.close();}catch(IOException ignored){}
  socket=null;
  pool.shutdownNow();
  if(instance==this)instance=null;
 }

 private void handle(Socket client){
  HttpURLConnection upstream=null;
  try{
   client.setSoTimeout(20000);
   BufferedReader reader=new BufferedReader(new InputStreamReader(client.getInputStream(),"US-ASCII"));
   String requestLine=reader.readLine();
   if(requestLine==null||requestLine.isEmpty())return;
   String[] parts=requestLine.split(" ");
   if(parts.length<2)return;
   String method=parts[0].toUpperCase(Locale.ROOT);
   String path=parts[1];
   String range=null;
   String line;
   while((line=reader.readLine())!=null&&!line.isEmpty()){
    int colon=line.indexOf(':');
    if(colon>0){
     String k=line.substring(0,colon).trim().toLowerCase(Locale.ROOT);
     if("range".equals(k))range=line.substring(colon+1).trim();
    }
   }
   String prefix="/"+token+"/";
   if(!path.startsWith(prefix)){
    sendSimple(client.getOutputStream(),403,"Forbidden");return;
   }
   String key=path.substring(prefix.length());
   int q=key.indexOf('?');if(q>=0)key=key.substring(0,q);
   Entry entry=routes.get(key);
   if(entry==null){
    sendSimple(client.getOutputStream(),404,"Not Found");return;
   }
   OutputStream out=client.getOutputStream();
   for(int attempt=0;attempt<2;attempt++){
    if(!Links.valid(entry.url)){sendSimple(out,502,"Bad Gateway");return;}
    upstream=(HttpURLConnection)URI.create(entry.url).toURL().openConnection();
    upstream.setInstanceFollowRedirects(true);
    upstream.setRequestMethod("HEAD".equals(method)?"HEAD":"GET");
    upstream.setConnectTimeout(10000);
    upstream.setReadTimeout(20000);
    upstream.setRequestProperty("Accept-Encoding","identity");
    for(Map.Entry<String,String> h:entry.headers.entrySet()){
     upstream.setRequestProperty(h.getKey(),h.getValue());
    }
    if(range!=null&&!range.isEmpty())upstream.setRequestProperty("Range",range);
    int code=upstream.getResponseCode();
    if((code==403||code==401||code==410)&&attempt==0&&refresher!=null){
     upstream.disconnect();upstream=null;
     Entry fresh=refresher.refresh(key,entry);
     if(fresh!=null&&Links.valid(fresh.url)){
      entry=fresh;
      routes.put(key,fresh);
      continue;
     }
    }
    StringBuilder hdr=new StringBuilder();
    String reason=upstream.getResponseMessage();
    hdr.append("HTTP/1.1 ").append(code).append(' ').append(reason==null?"OK":reason).append("\r\n");
    String ctype=upstream.getContentType();
    if(ctype!=null)hdr.append("Content-Type: ").append(ctype).append("\r\n");
    long clen=upstream.getContentLengthLong();
    if(clen>=0)hdr.append("Content-Length: ").append(clen).append("\r\n");
    String cr=upstream.getHeaderField("Content-Range");
    if(cr!=null)hdr.append("Content-Range: ").append(cr).append("\r\n");
    String ar=upstream.getHeaderField("Accept-Ranges");
    hdr.append("Accept-Ranges: ").append(ar==null?"bytes":ar).append("\r\n");
    hdr.append("Connection: close\r\n\r\n");
    out.write(hdr.toString().getBytes("US-ASCII"));
    if(!"HEAD".equals(method)&&code>=200&&code<300){
     try(InputStream in=upstream.getInputStream()){
      byte[] buf=new byte[65536];int n;
      while((n=in.read(buf))!=-1)out.write(buf,0,n);
     }
    }
    out.flush();
    return;
   }
  }catch(Exception ignored){
  }finally{
   if(upstream!=null)upstream.disconnect();
   try{client.close();}catch(IOException ignored){}
  }
 }

 private static void sendSimple(OutputStream out,int code,String text)throws IOException{
  byte[] body=text.getBytes("US-ASCII");
  String hdr="HTTP/1.1 "+code+" "+text+"\r\nContent-Length: "+body.length+"\r\nConnection: close\r\n\r\n";
  out.write(hdr.getBytes("US-ASCII"));
  out.write(body);
  out.flush();
 }
}
