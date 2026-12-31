package app.localclip.mp4;
class FilterTest{
 public static void main(String[] args)throws Exception{
  Links.load(new java.io.FileInputStream("assets/domains.txt"));
  assert Links.domains.size()==97325;
  for(String h:Links.domains)assert Links.ad("sub."+h,"/ad.js");
  for(String h:new String[]{"example.org","video.example.org","www.youtube.com","r1.googlevideo.com","www.instagram.com","fbcdn.net","video.twimg.com"})assert !Links.ad(h,"/clip.mp4"):h;
  System.out.println("filter checks passed");
 }
}
