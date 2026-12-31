package app.localclip.mp4;
import java.io.*;
import java.util.*;
class SegmentTest {
 static final String base="https://media.example.org/clips/main.m3u8?x=1";
 public static void main(String[] args)throws Exception{
  assert Links.publicPage("https://unlisted.example.org/view/798");
  for(String u:new String[]{"https://localhost/a","https://127.0.0.1/a","https://home.local/a","https://machine.lan/a","file:///a"})assert !Links.publicPage(u);
  String manifest="#EXTM3U\n#EXT-X-MAP:URI=\"init.mp4\"\n#EXTINF:2,\na.m4s?x=1\n#EXTINF:2,\n/b.m4s\n#EXT-X-ENDLIST";
  List<String> urls=Segments.parts(base,manifest);
  assert urls.equals(Arrays.asList("https://media.example.org/clips/init.mp4","https://media.example.org/clips/a.m4s?x=1","https://media.example.org/b.m4s"));
  for(String bad:new String[]{manifest.replace("#EXT-X-ENDLIST",""),manifest.replace("a.m4s","file:///bad"),manifest.replace("#EXTINF:2,","#EXT-X-KEY:METHOD=AES-128\n#EXTINF:2,")}){
   try{Segments.parts(base,bad);throw new AssertionError("Invalid playlist accepted");}catch(IOException good){}
  }
  Transfer test=new Transfer(){
   void get(String u,Map<String,String> headers,OutputStream out,String label)throws Exception{
    out.write((u.equals(base)?manifest:""+urls.indexOf(u)).getBytes("UTF-8"));
   }
  };
  ByteArrayOutputStream out=new ByteArrayOutputStream();
  Segments.fetch(test,base,new HashMap<>(),out);
  assert out.toString("UTF-8").equals("012");
  String multi="#EXTM3U\n#EXTINF:2,\n0.ts\n#EXTINF:2,\n1.ts\n#EXTINF:2,\n2.ts\n#EXTINF:2,\n3.ts\n#EXTINF:2,\n4.ts\n#EXT-X-ENDLIST";
  List<String> multiUrls=Segments.parts(base,multi);
  Transfer multiTest=new Transfer(){
   void get(String u,Map<String,String> headers,OutputStream dest,String label)throws Exception{
    if(u.equals(base)){dest.write(multi.getBytes("UTF-8"));return;}
    int idx=multiUrls.indexOf(u);
    if(idx%2==0)Thread.sleep(30);
    dest.write((""+idx).getBytes("UTF-8"));
   }
  };
  ByteArrayOutputStream multiOut=new ByteArrayOutputStream();
  Segments.fetch(multiTest,base,new HashMap<>(),multiOut);
  assert multiOut.toString("UTF-8").equals("01234"):multiOut.toString("UTF-8");
  String master="#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360\nlow.m3u8\n#EXT-X-STREAM-INF:BANDWIDTH=2500000,RESOLUTION=1280x720\nhigh.m3u8";
  assert Segments.pickVariant(base,master).equals("https://media.example.org/clips/high.m3u8");
  String disc="#EXTM3U\n#EXTINF:2,\na.ts\n#EXT-X-DISCONTINUITY\n#EXTINF:2,\nb.ts\n#EXT-X-ENDLIST";
  assert Segments.parts(base,disc).equals(Arrays.asList("https://media.example.org/clips/a.ts","https://media.example.org/clips/b.ts"));
  Transfer masterTest=new Transfer(){
   void get(String u,Map<String,String> headers,OutputStream dest,String label)throws Exception{
    if(u.equals(base))dest.write(master.getBytes("UTF-8"));
    else if(u.endsWith("high.m3u8"))dest.write(disc.getBytes("UTF-8"));
    else dest.write((u.endsWith("a.ts")?"A":"B").getBytes("UTF-8"));
   }
  };
  ByteArrayOutputStream masterOut=new ByteArrayOutputStream();
  Segments.fetch(masterTest,base,new HashMap<>(),masterOut);
  assert masterOut.toString("UTF-8").equals("AB"):masterOut.toString("UTF-8");
  System.out.println("Generic routing, master/discontinuity HLS and unsupported stream checks passed");
 }
}
