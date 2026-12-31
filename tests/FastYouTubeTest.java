package app.localclip.mp4;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import com.sun.net.httpserver.*;

class FastYouTubeTest {
 public static void main(String[] args)throws Exception{
  String id="Abc-123_789";
  for(String u:new String[]{
   "https://www.youtube.com/watch?v="+id,
   "https://youtu.be/"+id+"/?si=xyz",
   "https://m.youtube.com/shorts/"+id+"?feature=share",
   "https://www.youtube.com/embed/"+id,
   "https://www.youtube.com/live/"+id
  })assert id.equals(FastYouTube.videoId(u)):u;
  assert FastYouTube.videoId("https://www.instagram.com/reel/XYZ/")==null;
  assert FastYouTube.formatDuration(65).equals("1:05");
  assert FastYouTube.formatDuration(3661).equals("1:01:01");
  assert FastYouTube.extFromMime("video/mp4; codecs=\"avc1.640028\"").equals("mp4");
  assert FastYouTube.codecFromMime("audio/mp4; codecs=\"mp4a.40.2\"").equals("mp4a.40.2");
  assert FastYouTube.isH264("avc1.640028") && !FastYouTube.isH264("av01.0.12M.08");
  assert FastYouTube.isExoticVideo("vp09.00.40.08") && !FastYouTube.isExoticVideo("avc1.4d401f");
  assert FastYouTube.isAac("mp4a.40.2") && !FastYouTube.isAac("opus");

  String gv="https://rr1---sn-abcd.googlevideo.com/videoplayback?expire=999&clen=5000000&itag=18";
  assert Transfer.isGoogleVideo(gv);
  assert !Transfer.isGoogleVideo("https://example.org/video.mp4");
  assert "5000000".equals(Transfer.queryParam(gv,"clen"));
  String ranged=Transfer.withRangeParam(gv,0,1023);
  assert ranged.contains("range=0-1023") && ranged.contains("clen=5000000"):ranged;
  String replaced=Transfer.withRangeParam(ranged,1024,2047);
  assert replaced.contains("range=1024-2047") && !replaced.contains("range=0-1023"):replaced;

  // Test parallel &range= download byte-for-byte with >4 MB payload
  final byte[] payload=new byte[5*1024*1024+12345];
  new Random(42).nextBytes(payload);
  HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  AtomicInteger calls=new AtomicInteger();
  server.createContext("/videoplayback",e->{
   calls.incrementAndGet();
   String q=e.getRequestURI().getRawQuery();
   long start=0,end=payload.length-1;
   for(String part:q.split("&")){
    if(part.startsWith("range=")){
     String[] se=part.substring(6).split("-");
     start=Long.parseLong(se[0]);end=Long.parseLong(se[1]);
    }
   }
   int len=(int)(end-start+1);
   e.sendResponseHeaders(200,len);
   try(OutputStream out=e.getResponseBody()){out.write(payload,(int)start,len);}catch(IOException ignored){}
  });
  server.start();
  File tmp=File.createTempFile("gvtest",".mp4");
  try{
   final int port=server.getAddress().getPort();
   Transfer t=new Transfer(){
    HttpURLConnection connect(String u)throws Exception{
     String q=URI.create(u).getRawQuery();
     return (HttpURLConnection)URI.create("http://127.0.0.1:"+port+"/videoplayback?"+q).toURL().openConnection();
    }
   };
   String url="https://rr1---sn-test.googlevideo.com/videoplayback?clen="+payload.length+"&itag=22";
   t.getFast(url,new HashMap<>(),tmp,"Video");
   byte[] got=Files.readAllBytes(tmp.toPath());
   assert Arrays.equals(payload,got):"Downloaded bytes mismatch";
   assert calls.get()>=2:"Expected multiple parallel range chunks, got "+calls.get();
   System.out.println("FastYouTube helpers and parallel &range= ("+calls.get()+" chunks, "+payload.length+" bytes) passed");
  }finally{
   tmp.delete();
   server.stop(0);
  }

  // Test v7.0 truncated preview rejection (29.3s clip vs 5:53 full video) & bitrate size estimate
  assert FastYouTube.isTruncatedPreview(29300L,353L);
  assert !FastYouTube.isTruncatedPreview(353000L,353L);
  assert FastYouTube.estimateSize(0L,2000000L,353L)==(2000000L*353L)/8L;
  assert FastYouTube.estimateSize(12345L,2000000L,353L)==12345L;
  assert Transfer.isExpiredError(new IOException("Link expired or restricted. Tap Refresh link."));

  // Test LocalProxy loopback startup, token guard, and shutdown
  LocalProxy lp=new LocalProxy();
  try{
   lp.start();
   String bad=lp.register("k","https://example.org/video.mp4",new HashMap<>());
   assert bad.startsWith("http://127.0.0.1:");
   int tokenEnd=bad.indexOf('/',"http://127.0.0.1:".length());
   int portEnd=bad.indexOf(':',"http://127.0.0.1:".length());
   int port=Integer.parseInt(bad.substring("http://127.0.0.1:".length(),tokenEnd));
   assert port>0&&portEnd==-1||port>0;
   HttpURLConnection denied=(HttpURLConnection)URI.create("http://127.0.0.1:"+port+"/wrongtoken/k").toURL().openConnection();
   assert denied.getResponseCode()==403;
   denied.disconnect();
   System.out.println("v7.0 preview filter, bitrate size estimate, expired error, and LocalProxy token guard passed");
  }finally{
   lp.close();
  }
 }
}
