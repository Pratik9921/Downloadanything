package app.localclip.mp4;
class FilterTest{
 public static void main(String[] args)throws Exception{
  Links.load(new java.io.FileInputStream("assets/domains.txt"));
  assert Links.domains.size()==97325;
  for(String h:Links.domains)assert Links.ad("sub."+h,"/ad.js");
  for(String h:new String[]{"example.org","video.example.org","www.youtube.com","r1.googlevideo.com","www.instagram.com","fbcdn.net","video.twimg.com"})assert !Links.ad(h,"/clip.mp4"):h;
  Filters.load(new java.io.FileInputStream("assets/easylist.txt"));
  assert Filters.css.contains("}\n") && !Filters.css.contains("}\\n");
  assert Filters.blocked("0emm.com","/","example.org");
  assert !Filters.blocked("0emm.com","/","www.0emm.com");
  assert Filters.blocked("example.org","/120x600.png","example.org");
  assert !Filters.blocked("ads.google.com","/","example.org");
  for(String entry:java.nio.file.Files.readAllLines(java.nio.file.Paths.get("assets/easylist.txt"))){
   if(entry.startsWith("D ")||entry.startsWith("T "))assert !Links.domains.contains(entry.substring(2));
  }
  System.out.println("filter checks passed");
 }
}
