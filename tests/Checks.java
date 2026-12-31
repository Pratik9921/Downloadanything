package app.localclip.mp4;
class Checks {
 public static void main(String[] args) {
 for(String domain:new String[]{"www.youtube.com/shorts/abc","youtu.be/xyz","youtu.be/xyz?list=9","www.instagram.com/reel/abc","facebook.com/watch?v=123","fb.watch/foo","twitter.com/name/status/123","x.com/user/status/456"}) assert !Links.platform("https://"+domain).isEmpty();
 assert Links.platform("https://fakeyoutube.com").isEmpty();
 for(String domain:new String[]{"securepubads.g.doubleclick.net","adserver.example.org","pagead2.googlesyndication.com","ads.twitter.com"})assert Links.ad(domain,"/");
 assert Links.ad("example.org","/ads/click");
 assert !Links.ad("notdoubleclick.net","/public/test.mp4");
 assert !Links.ad("i.instagram.com","/video");
 System.out.println("16 platform and ad rules passed");
 }}
