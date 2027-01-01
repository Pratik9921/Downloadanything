package app.localclip.mp4;
import java.net.URI;
import java.util.Locale;
class Links {
 static boolean valid(String u){
  if(u==null || u.length()>16384) return false;
  try{
   URI a=URI.create(u);
   return "https".equalsIgnoreCase(a.getScheme()) && a.getHost()!=null && a.getRawUserInfo()==null && a.getPort()<=65535;
  }catch(Exception e){return false;}
 }
 static boolean mp4(String u){
  if(!valid(u))return false;
  String path=URI.create(u).getPath();
  return path!=null&&path.toLowerCase(Locale.ROOT).endsWith(".mp4");
 }
 static boolean hls(String u){
  if(!valid(u))return false;
  String path=URI.create(u).getPath();
  return path!=null&&path.toLowerCase(Locale.ROOT).endsWith(".m3u8");
 }
 static String extractUrl(CharSequence s){
  if(s==null)return "";
  String a=s.toString().trim();
  int pos=a.indexOf("https://");
  if(pos<0)pos=a.indexOf("HTTPS://");
  if(pos>=0)a=a.substring(pos).split("\\s+")[0].replaceAll("[.,);\\]}>\"']+$","");
  return a;
 }
 static String host(String u){return valid(u)?URI.create(u).getHost().toLowerCase(Locale.ROOT).replaceFirst("\\.$",""):"";}
 static boolean is(String h,String d){return h.equals(d)||h.endsWith("."+d);}
 static boolean publicPage(String u){
  String h=host(u);
  return h.contains(".")&&!h.matches("[0-9.]+")&&!is(h,"localhost")&&!is(h,"local")&&!is(h,"internal")&&!is(h,"lan");
 }
 static String videoLink(String u){
  String p=platform(u);
  if(!"YouTube".equals(p))return cleanReel(u,p);
  URI uri=URI.create(u);
  String path=uri.getRawPath()==null?"":uri.getRawPath(),id=null;
  if(is(host(u),"youtu.be")&&path.startsWith("/"))id=path.replaceAll("^/+|/+$","");
  else if(path.matches("/(shorts|embed|live|v)/[a-zA-Z0-9_-]{11}/?"))id=path.split("/")[2];
  else if(path.equals("/watch")&&uri.getRawQuery()!=null){
   for(String part:uri.getRawQuery().split("&"))if(part.startsWith("v=")){id=part.substring(2);break;}
  }
  if(id==null||!id.matches("[a-zA-Z0-9_-]{11}"))return u;
  return "https://www.youtube.com/watch?v="+id;
 }
 static String cleanReel(String u){return cleanReel(u,platform(u));}
 static String cleanReel(String u,String p){
  if("Instagram".equals(p)){
   String path=URI.create(u).getRawPath();
   if(path!=null&&path.matches("/(?:reel|reels|p|tv)/[A-Za-z0-9_-]+/?"))
    return "https://www.instagram.com"+path+(path.endsWith("/")?"":"/");
  }
  if(p.isEmpty())return u;
  try{
   URI uri=URI.create(u);
   String q=uri.getRawQuery();
   if(q==null||q.isEmpty())return u;
   StringBuilder kept=new StringBuilder();
   boolean changed=false;
   for(String part:q.split("&")){
    int eq=part.indexOf('=');
    String key=(eq>0?part.substring(0,eq):part).toLowerCase(Locale.ROOT);
    if(key.startsWith("utm_")||key.equals("igsh")||key.equals("igshid")||key.equals("fbclid")||key.equals("si")||key.equals("feature")||key.equals("ref_src")||key.equals("ref_url")){
     changed=true;continue;
    }
    if(kept.length()>0)kept.append('&');
    kept.append(part);
   }
   if(!changed)return u;
   return new URI(uri.getScheme(),uri.getRawAuthority(),uri.getRawPath(),kept.length()==0?null:kept.toString(),null).toASCIIString();
  }catch(Exception e){return u;}
 }
 static String platform(String u){
  String h=host(u);
  if(is(h,"youtube.com")||is(h,"youtu.be")||is(h,"youtube-nocookie.com"))return "YouTube";
  if(is(h,"instagram.com")||is(h,"instagr.am"))return "Instagram";
  if(is(h,"facebook.com")||is(h,"fb.watch")||is(h,"fb.com")||is(h,"fb.me"))return "Facebook";
  if(is(h,"twitter.com")||is(h,"x.com")||is(h,"t.co"))return "X / Twitter";
  if(is(h,"pinterest.com")||is(h,"pin.it")||is(h,"pinterest.in")||is(h,"pinterest.co.uk"))return "Pinterest";
  if(is(h,"reddit.com")||is(h,"redd.it"))return "Reddit";
  if(is(h,"vimeo.com"))return "Vimeo";
  if(is(h,"dailymotion.com")||is(h,"dai.ly"))return "Dailymotion";
  if(is(h,"linkedin.com")||is(h,"lnkd.in"))return "LinkedIn";
  if(is(h,"snapchat.com"))return "Snapchat";
  if(is(h,"tiktok.com"))return "TikTok";
  if(is(h,"t.me")||is(h,"telegram.me"))return "Telegram";
  if(is(h,"sharechat.com")||is(h,"sharechat.in"))return "ShareChat";
  if(is(h,"mojapp.in")||is(h,"mojapp.com"))return "Moj";
  if(is(h,"myjosh.in")||is(h,"share.myjosh.in")||is(h,"josh.in"))return "Josh";
  if(is(h,"threads.net")||is(h,"threads.com"))return "Threads";
  return "";
 }
 static final String[] ads=("doubleclick.net googlesyndication.com googleadservices.com adservice.google.com adsystem.com amazon-adsystem.com adnxs.com pubmatic.com adsrvr.org criteo.com criteo.net taboola.com outbrain.com adform.net openx.net rubiconproject.com popads.net popcash.net propellerads.com exoclick.com trafficjunky.net adsterra.com mgid.com smartadserver.com adnxs-simple.com adroll.com ads.twitter.com ads.youtube.com advertising.com ads.stickyadstv.com applovin.com unityads.unity3d.com adcolony.com media.net indexww.com quantserve.com demdex.net scorecardresearch.com moatads.com serving-sys.com clickadu.net clickadu.com hilltopads.net hilltopads.com juicyads.com monetag.com galaksion.com onclkds.com highperformanceformat.com profitablegatecpm.com effectivegatecpm.com stripchat.com chaturbate.com bongacams.com parimatch.com parimatchglobal.com pmaffiliates.com 1xbet.com 1win.pro melbet.com mostbet.com betway.com dafabet.com stake.com").split(" ");
 static final String[] popTokens={"parimatch","pmaffiliates","1xbet","melbet","mostbet","dafabet","clickadu","exoclick","adsterra","propellerads","popunder","popads","popcash","hilltopads","juicyads","trafficjunky","monetag","highperformanceformat","profitablegate","effectivegate","onclkds"};
 static boolean isSearchHost(String h){
  if(h==null)return false;
  h=h.toLowerCase(Locale.ROOT).replaceFirst("\\.$","");
  return h.contains("google.")||h.contains("yandex.")||is(h,"bing.com")||is(h,"duckduckgo.com")||is(h,"yahoo.com")||is(h,"search.brave.com");
 }
 static volatile java.util.Set<String> domains=java.util.Collections.emptySet();
 static void load(java.io.InputStream stream)throws java.io.IOException{
  java.util.HashSet<String> filters=new java.util.HashSet<>(150000);
  java.io.BufferedReader r=new java.io.BufferedReader(new java.io.InputStreamReader(stream,"UTF-8"));
  String line;while((line=r.readLine())!=null)filters.add(line);
  domains=filters;
 }
 static boolean ad(String h,String path){
  if(h==null)return false;
  h=h.toLowerCase(Locale.ROOT).replaceFirst("\\.$","");
  for(String part=h;part.contains(".");part=part.substring(part.indexOf('.')+1))if(domains.contains(part))return true;
  for(String d:ads)if(is(h,d))return true;
  for(String k:popTokens)if(h.contains(k))return true;
  if(h.startsWith("ads.")||h.startsWith("adserver."))return true;
  return path!=null&&(path.startsWith("/pagead/")||path.startsWith("/api/stats/ads")||path.startsWith("/ads/")||path.endsWith("/adsbygoogle.js"));
 }
}
