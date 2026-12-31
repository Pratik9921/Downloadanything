package app.localclip.mp4;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import com.sun.net.httpserver.*;
class RetryTest {
 public static void main(String[] args)throws Exception{
  assert Links.cleanReel("https://instagram.com/reel/ABC_12-3/?dmpr=tracking").equals("https://www.instagram.com/reel/ABC_12-3/");
  String untouched="https://cdn.example.org/reel/ABC/?sig=signed";
  assert Links.cleanReel(untouched).equals(untouched);
  byte[] data=new byte[4000000];new Random(6).nextBytes(data);
  HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  AtomicInteger requests=new AtomicInteger();
  server.createContext("/",e->{
   int n=requests.incrementAndGet();
   if(n==1){e.sendResponseHeaders(503,-1);e.close();return;}
   String range=e.getRequestHeaders().getFirst("Range");
   int off=range==null?0:Integer.parseInt(range.substring(6,range.length()-1));
   if(off>0)e.getResponseHeaders().set("Content-Range","bytes "+off+"-"+(data.length-1)+"/"+data.length);
   e.getResponseHeaders().set("ETag","stable");
   e.sendResponseHeaders(off==0?200:206,data.length-off);
   try(OutputStream out=e.getResponseBody()){out.write(data,off,n==2?300000:data.length-off);}catch(IOException ignored){}
  });
  server.start();
  try{
   Transfer t=new Transfer(){HttpURLConnection connect(String u)throws Exception{return (HttpURLConnection)URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/").toURL().openConnection();}};
   ByteArrayOutputStream out=new ByteArrayOutputStream();
   t.get("https://example.org/test.mp4",new HashMap<>(),out,"Video");
   assert requests.get()==3 && Arrays.equals(data,out.toByteArray());
   System.out.println("HTTP 503 and mid-stream interruption recovered byte-for-byte");
   CountDownLatch ready=new CountDownLatch(2);
   Transfer.Task task=()->{ready.countDown();if(!ready.await(3,TimeUnit.SECONDS))throw new IOException("Sequential transfer");};
   new Transfer().parallel(task,task);
   System.out.println("Concurrent transfer and Instagram URL checks passed");
  }finally{server.stop(0);}
 }
}
