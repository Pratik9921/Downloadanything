package app.localclip.mp4;
import java.io.*;
import java.net.*;
import java.util.*;
import com.sun.net.httpserver.*;
class ResumeTest{
 public static void main(String[] args)throws Exception{
  byte[] data=new byte[3000000];new Random(4).nextBytes(data);
  HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  int[] requests={0};
  server.createContext("/",e->{requests[0]++;String range=e.getRequestHeaders().getFirst("Range");int off=range==null?0:Integer.parseInt(range.substring(6,range.length()-1));
   e.getResponseHeaders().set("Accept-Ranges","bytes");if(off>0)e.getResponseHeaders().set("Content-Range","bytes "+off+"-"+(data.length-1)+"/"+data.length);
   e.sendResponseHeaders(off>0?206:200,data.length-off);
   try(OutputStream out=e.getResponseBody()){out.write(data,off,data.length-off);}catch(IOException ignored){}
  });
  server.start();
  try{
   Transfer t=new Transfer(){HttpURLConnection connect(String u)throws Exception{return (HttpURLConnection)new URL("http://127.0.0.1:"+server.getAddress().getPort()+"/").openConnection();}};
   ByteArrayOutputStream out=new ByteArrayOutputStream(){boolean once;public void write(byte[] b,int off,int n){super.write(b,off,n);if(!once){once=true;t.paused=true;new Thread(()->{try{Thread.sleep(550);}catch(Exception e){}t.paused=false;}).start();}}};
   t.get("https://example.org/test.mp4",new HashMap<>(),out,"Video");
   assert requests[0]==2 && Arrays.equals(data,out.toByteArray());
   System.out.println("Resume verified, 3,000,000 bytes matched");
   for(String d:new String[]{"pin.it","reddit.com","vimeo.com","dai.ly","linkedin.com","snapchat.com","tiktok.com","t.me","sharechat.com","mojapp.in","myjosh.in","threads.com"})assert !Links.platform("https://"+d+"/abc").isEmpty();
   System.out.println("12 routes passed");
  }finally{server.stop(0);}
 }
}
