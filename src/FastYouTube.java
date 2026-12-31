package app.localclip.mp4;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.regex.*;
import org.json.*;

/** Fast native Java InnerTube player lookup for public YouTube videos (no Python/QuickJS boot). */
class FastYouTube {
 interface StopCheck { boolean isStopped(); }

 static final class Client {
  final String name, version, id, ua, osName, osVersion, make, model;
  final int sdk;
  Client(String name,String version,String id,String ua,String osName,String osVersion,String make,String model,int sdk){
   this.name=name;this.version=version;this.id=id;this.ua=ua;
   this.osName=osName;this.osVersion=osVersion;this.make=make;this.model=model;this.sdk=sdk;
  }
 }

 static final Client[] CLIENTS = {
  // Verified working JS-less, PO-token-free clients matching yt-dlp 2026.12.12 (adaptive MP4/AAC + HLS up to 4K).
  new Client(
   "VISIONOS","1.02","101",
   "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15",
   "visionOS","26.5.23O471","Apple","RealityDevice17,1",0
  ),
  // H.264/AAC up to 1080p + adaptive HLS, no PO token required.
  new Client(
   "IOS_PRODUCER","0.147.945","92",
   "com.google.ios.youtube.producer/0.147.945",
   "","","","",0
  ),
  // ANDROID_VR: full adaptive set (H.264 up to 4K) + one combined format. No PO token.
  new Client(
   "ANDROID_VR","1.65.10","28",
   "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12; en_US; Quest 3) gzip",
   "Android","12","Oculus","Quest 3",32
  ),
  // ANDROID: full adaptive set up to 4K, no PO token required for the player call.
  new Client(
   "ANDROID","21.26.364","3",
   "com.google.android.youtube/21.26.364 (Linux; U; Android 14; en_US) gzip",
   "Android","14","","",34
  ),
  // IOS: adaptive set up to 4K + HLS manifest.
  new Client(
   "IOS","21.26.4","5",
   "com.google.ios.youtube/21.26.4 (iPhone16,2; U; CPU iOS 18_1_0 like Mac OS X;)",
   "iPhone","18.1.0.22B83","Apple","iPhone16,2",0
  )
 };

 static volatile String lastReason="";

 static final String[] REGIONS = {"IN", "US"};

 private static final Pattern CODECS=Pattern.compile("codecs=\"([^\"]+)\"");
 private static final Pattern CLEN=Pattern.compile("(?:[?&])clen=(\\d+)");

 static String videoId(String u){
  if(!Links.valid(u)||!"YouTube".equals(Links.platform(u)))return null;
  String canonical=Links.videoLink(u);
  int idx=canonical.indexOf("?v=");
  if(idx<0)return null;
  String id=canonical.substring(idx+3);
  int amp=id.indexOf('&');
  if(amp>=0)id=id.substring(0,amp);
  return id.matches("[a-zA-Z0-9_-]{11}")?id:null;
 }

 static String thumbUrl(String id){return "https://i.ytimg.com/vi/"+id+"/hqdefault.jpg";}
 static String mqThumbUrl(String id){return "https://i.ytimg.com/vi/"+id+"/mqdefault.jpg";}
 static String embedUrl(String id){return "https://www.youtube.com/embed/"+id+"?autoplay=1&playsinline=1&rel=0";}

 static String formatDuration(long sec){
  if(sec<=0)return "";
  long h=sec/3600,m=(sec%3600)/60,s=sec%60;
  return h>0?String.format(Locale.US,"%d:%02d:%02d",h,m,s):String.format(Locale.US,"%d:%02d",m,s);
 }

 static String extFromMime(String mime){
  if(mime==null)return "";
  String m=mime.toLowerCase(Locale.ROOT);
  if(m.startsWith("video/mp4")||m.startsWith("audio/mp4"))return "mp4";
  if(m.startsWith("video/webm")||m.startsWith("audio/webm"))return "webm";
  if(m.startsWith("audio/m4a"))return "m4a";
  return "";
 }

 static String codecFromMime(String mime){
  if(mime==null)return "";
  Matcher m=CODECS.matcher(mime);
  return m.find()?m.group(1).toLowerCase(Locale.ROOT):"";
 }

 static boolean isH264(String vcodec){
  return vcodec==null||vcodec.isEmpty()||vcodec.startsWith("avc1")||vcodec.startsWith("avc")||vcodec.startsWith("h264");
 }

 static boolean isExoticVideo(String vcodec){
  return vcodec!=null&&(vcodec.startsWith("av01")||vcodec.startsWith("av1")||vcodec.startsWith("vp9")||vcodec.startsWith("vp09")||vcodec.startsWith("vp8")||vcodec.startsWith("hev1")||vcodec.startsWith("hvc1"));
 }

 static boolean isAac(String acodec){
  return acodec==null||acodec.isEmpty()||acodec.startsWith("mp4a")||acodec.startsWith("aac");
 }

 static long parseSize(JSONObject f){
  long len=f.optLong("contentLength",0);
  if(len<=0){
   String url=f.optString("url","");
   Matcher m=CLEN.matcher(url);
   if(m.find()){
    try{len=Long.parseLong(m.group(1));}catch(NumberFormatException ignored){}
   }
  }
  return Math.max(0,len);
 }

 /** Estimates full stream size from average bitrate when server omits contentLength. */
 static long estimateSize(long exact,long br,long durationSec){
  if(exact>0)return exact;
  if(br>0&&durationSec>0)return (br*durationSec)/8L;
  return 0;
 }
 static long estimateSize(JSONObject f,long durationSec){
  return estimateSize(parseSize(f),f.optLong("averageBitrate",f.optLong("bitrate",0)),durationSec);
 }

 /** Rejects truncated preview/trailer segments when the video itself is much longer. */
 static boolean isTruncatedPreview(long approxMs,long fullDurationSec){
  if(fullDurationSec<60||approxMs<=0)return false;
  return approxMs<(fullDurationSec*1000L*7L)/10L;
 }
 static boolean isTruncatedPreview(JSONObject f,long fullDurationSec){
  return isTruncatedPreview(f.optLong("approxDurationMs",0),fullDurationSec);
 }

 String buildBody(Client c,String id)throws JSONException{
  return buildBody(c,id,"IN");
 }

 String buildBody(Client c,String id,String region)throws JSONException{
  JSONObject client=new JSONObject()
   .put("clientName",c.name)
   .put("clientVersion",c.version)
   .put("hl","en")
   .put("gl",region);
  if(!c.osName.isEmpty())client.put("osName",c.osName);
  if(!c.osVersion.isEmpty())client.put("osVersion",c.osVersion);
  if(!c.make.isEmpty())client.put("deviceMake",c.make);
  if(!c.model.isEmpty())client.put("deviceModel",c.model);
  if(c.sdk>0)client.put("androidSdkVersion",c.sdk);
  return new JSONObject()
   .put("context",new JSONObject().put("client",client))
   .put("videoId",id)
   .put("contentCheckOk",true)
   .put("racyCheckOk",true)
   .toString();
 }

 protected String postJson(Client c,String endpoint,String body,Map<String,String> headers)throws IOException{
  HttpURLConnection conn=(HttpURLConnection)URI.create(endpoint).toURL().openConnection();
  conn.setRequestMethod("POST");
  conn.setConnectTimeout(4500);
  conn.setReadTimeout(6000);
  conn.setDoOutput(true);
  for(Map.Entry<String,String> e:headers.entrySet())conn.setRequestProperty(e.getKey(),e.getValue());
  try(OutputStream out=conn.getOutputStream()){out.write(body.getBytes("UTF-8"));}
  int code=conn.getResponseCode();
  if(code!=200)throw new IOException("HTTP "+code);
  ByteArrayOutputStream buf=new ByteArrayOutputStream(32768);
  try(InputStream in=conn.getInputStream()){
   byte[] tmp=new byte[16384];int n;
   while((n=in.read(tmp))!=-1){
    if(buf.size()>4*1024*1024)throw new IOException("Response too large");
    buf.write(tmp,0,n);
   }
  }finally{conn.disconnect();}
  return buf.toString("UTF-8");
 }

 static int maxQuality(JSONArray items){
  int best=0;
  if(items==null)return 0;
  for(int i=0;i<items.length();i++){
   JSONObject o=items.optJSONObject(i);
   if(o!=null)best=Math.max(best,o.optInt("quality",0));
  }
  return best;
 }

 JSONArray resolve(String url,StopCheck stop){
  String id=videoId(url);
  if(id==null)return new JSONArray();
  String endpoint="https://www.youtube.com/youtubei/v1/player?prettyPrint=false";
  lastReason="";
  JSONArray best=new JSONArray();
  for(Client c:CLIENTS){
   for(String region:REGIONS){
    if(stop!=null&&stop.isStopped())return new JSONArray();
    try{
     Map<String,String> reqHeaders=new HashMap<>();
     reqHeaders.put("Content-Type","application/json");
     reqHeaders.put("User-Agent",c.ua);
     reqHeaders.put("X-YouTube-Client-Name",c.id);
     reqHeaders.put("X-YouTube-Client-Version",c.version);
     String raw=postJson(c,endpoint,buildBody(c,id,region),reqHeaders);
     if(stop!=null&&stop.isStopped())return new JSONArray();
     JSONArray parsed=parsePlayer(new JSONObject(raw),id,c.ua,c.name);
     if(parsed.length()>best.length()||(parsed.length()>0&&maxQuality(parsed)>maxQuality(best))){
      best=parsed;
     }
     if(best.length()>=2&&maxQuality(best)>=720)return best;
     if(parsed.length()>0)break; // Got playable streams in primary region; try next client only if quality is low.
    }catch(Exception e){
     if(lastReason.isEmpty())lastReason=e.getMessage()==null?"Network error":e.getMessage();
    }
   }
  }
  return best;
 }

 /** Picks the item closest to desired quality (or best playable) for silent download refresh. */
 static JSONObject pickByQuality(JSONArray items,int wantedQuality){
  if(items==null||items.length()==0)return null;
  if(wantedQuality<=0)return items.optJSONObject(0);
  JSONObject exact=null,best=items.optJSONObject(0);
  int bestDiff=Integer.MAX_VALUE;
  for(int i=0;i<items.length();i++){
   JSONObject o=items.optJSONObject(i);
   if(o==null)continue;
   int q=o.optInt("quality",0);
   if(q==wantedQuality){exact=o;break;}
   int diff=Math.abs(q-wantedQuality);
   if(diff<bestDiff){bestDiff=diff;best=o;}
  }
  return exact!=null?exact:best;
 }

 private static class Ranked {
  final int compat;
  final boolean split;
  final boolean h264;
  final boolean goodAudio;
  final boolean isMp4;
  final int fps;
  final long bitrate;
  final int pixels;
  final int quality;
  final JSONObject item;
  Ranked(int compat,boolean split,boolean h264,boolean goodAudio,boolean isMp4,int fps,long bitrate,int pixels,int quality,JSONObject item){
   this.compat=compat;this.split=split;this.h264=h264;this.goodAudio=goodAudio;this.isMp4=isMp4;
   this.fps=fps;this.bitrate=bitrate;this.pixels=pixels;this.quality=quality;this.item=item;
  }
  boolean beats(Ranked o){
   if(o==null)return true;
   if(split!=o.split)return !split;
   if(h264!=o.h264)return h264;
   if(goodAudio!=o.goodAudio)return goodAudio;
   if(isMp4!=o.isMp4)return isMp4;
   if(fps!=o.fps)return fps>o.fps;
   return bitrate>o.bitrate;
  }
 }

 static JSONArray parsePlayer(JSONObject root,String id,String ua)throws JSONException{
  return parsePlayer(root,id,ua,"");
 }

 static JSONArray parsePlayer(JSONObject root,String id,String ua,String clientName)throws JSONException{
  JSONObject status=root.optJSONObject("playabilityStatus");
  if(status==null||!"OK".equals(status.optString("status"))){
   if(status!=null){
    String r=status.optString("reason",status.optString("status",""));
    if(!r.isEmpty())lastReason=r;
   }
   return new JSONArray();
  }
  JSONObject details=root.optJSONObject("videoDetails");
  boolean isLive=details!=null&&(details.optBoolean("isLive",false)||(details.optBoolean("isLiveContent",false)&&details.optLong("lengthSeconds",0)==0));
  JSONObject streaming=root.optJSONObject("streamingData");
  if(streaming==null)return new JSONArray();

  String title=details==null?"Public video":details.optString("title","Public video");
  if(title.length()>80)title=title.substring(0,80);
  String author=details==null?"":details.optString("author","");
  String channelId=details==null?"":details.optString("channelId","");
  String views=details==null?"":details.optString("viewCount","");
  long duration=details==null?0:details.optLong("lengthSeconds",0);
  String thumb=thumbUrl(id);
  String hlsUrl=streaming.optString("hlsManifestUrl","");
  String sourceUrl="https://www.youtube.com/watch?v="+id;
  long now=System.currentTimeMillis();
  JSONObject streamHeaders=new JSONObject().put("User-Agent",ua);

  // Live streams expose HLS manifest only for real-time playback (no finite download).
  if(isLive){
   JSONArray liveOut=new JSONArray();
   if(Links.valid(hlsUrl)){
    liveOut.put(new JSONObject()
     .put("url",hlsUrl)
     .put("hlsUrl",hlsUrl)
     .put("hls",true)
     .put("isLive",true)
     .put("label","LIVE")
     .put("title",title)
     .put("author",author)
     .put("channelId",channelId)
     .put("views",views)
     .put("duration",0)
     .put("thumb",thumb)
     .put("videoId",id)
     .put("sourceUrl",sourceUrl)
     .put("resolvedAt",now)
     .put("client",clientName)
     .put("headers",new JSONObject(streamHeaders.toString())));
   }
   return liveOut;
  }

  List<JSONObject> all=new ArrayList<>();
  JSONArray combined=streaming.optJSONArray("formats");
  if(combined!=null)for(int i=0;i<combined.length();i++){JSONObject f=combined.optJSONObject(i);if(f!=null)all.add(f);}
  JSONArray adaptive=streaming.optJSONArray("adaptiveFormats");
  if(adaptive!=null)for(int i=0;i<adaptive.length();i++){JSONObject f=adaptive.optJSONObject(i);if(f!=null)all.add(f);}

  // First pass: prefer full-duration audio streams (skip short previews).
  JSONObject bestAac=null,bestMp4Audio=null,bestWebmAudio=null;
  long bestAacBr=-1,bestMp4Br=-1,bestWebmBr=-1;
  for(int pass=0;pass<2;pass++){
   boolean checkDur=(pass==0);
   for(JSONObject f:all){
    if(!usableDirect(f))continue;
    if(checkDur&&isTruncatedPreview(f,duration))continue;
    String mime=f.optString("mimeType","").toLowerCase(Locale.ROOT);
    if(!mime.startsWith("audio/"))continue;
    String ext=extFromMime(mime);
    String codec=codecFromMime(mime);
    long br=f.optLong("bitrate",0);
    if((ext.equals("mp4")||ext.equals("m4a"))&&isAac(codec)){
     if(br>bestAacBr){bestAac=f;bestAacBr=br;}
    }else if(ext.equals("mp4")||ext.equals("m4a")){
     if(br>bestMp4Br){bestMp4Audio=f;bestMp4Br=br;}
    }else if(ext.equals("webm")){
     if(br>bestWebmBr){bestWebmAudio=f;bestWebmBr=br;}
    }
   }
   if(bestAac!=null||bestMp4Audio!=null||bestWebmAudio!=null)break;
  }
  JSONObject audio=bestAac!=null?bestAac:(bestMp4Audio!=null?bestMp4Audio:bestWebmAudio);
  String audioExt=audio==null?"":extFromMime(audio.optString("mimeType",""));
  String audioCodec=audio==null?"":codecFromMime(audio.optString("mimeType",""));
  boolean audioNeedsConvert=audio!=null&&(audioExt.equals("webm")||!isAac(audioCodec));
  long audioSize=audio==null?0:estimateSize(audio,duration);

  Map<String,Ranked> bestByRes=new LinkedHashMap<>();
  for(int pass=0;pass<2;pass++){
   boolean checkDur=(pass==0);
   for(JSONObject f:all){
    if(!usableDirect(f))continue;
    if(checkDur&&isTruncatedPreview(f,duration))continue;
    String mime=f.optString("mimeType","").toLowerCase(Locale.ROOT);
    if(!mime.startsWith("video/"))continue;
    String ext=extFromMime(mime);
    String codecs=codecFromMime(mime);
    String[] parts=codecs.split("\\s*,\\s*");
    String vcodec=parts.length>0?parts[0]:"";
    String acodec=parts.length>1?parts[1]:"";
    boolean hasAudio=parts.length>1||f.optString("audioQuality","").length()>0;
    boolean split=!hasAudio;
    if(split&&audio==null)continue;
    if(!ext.equals("mp4")&&!(split&&ext.equals("webm")))continue;

    int w=f.optInt("width",0),h=f.optInt("height",0);
    int quality=(w>0&&h>0)?Math.min(w,h):h;
    boolean h264=isH264(vcodec);
    boolean playableVideo=ext.equals("mp4")&&!isExoticVideo(vcodec);
    boolean goodAudio=split?!audioNeedsConvert:isAac(acodec);
    int fps=f.optInt("fps",0);
    long br=f.optLong("bitrate",0);
    long exactVideo=parseSize(f);
    long exactAudio=audio==null?0:parseSize(audio);
    long videoSize=exactVideo>0?exactVideo:estimateSize(f,duration);
    boolean sizeApprox=(exactVideo<=0)||(split&&exactAudio<=0);
    long totalSize=(videoSize>0&&(!split||audioSize>0))?videoSize+(split?audioSize:0):0;

    JSONObject item=new JSONObject()
     .put("url",f.getString("url"))
     .put("label",quality>0?quality+"p":"Original")
     .put("title",title)
     .put("author",author)
     .put("channelId",channelId)
     .put("views",views)
     .put("duration",duration)
     .put("thumb",thumb)
     .put("videoId",id)
     .put("sourceUrl",sourceUrl)
     .put("resolvedAt",now)
     .put("client",clientName)
     .put("width",w)
     .put("height",h)
     .put("size",totalSize)
     .put("sizeApprox",sizeApprox)
     .put("quality",quality)
     .put("verify",split||hasAudio)
     .put("fast",true)
     .put("headers",new JSONObject(streamHeaders.toString()));
    if(Links.valid(hlsUrl))item.put("hlsUrl",hlsUrl);
    if(!vcodec.isEmpty())item.put("vcodec",vcodec);
    if(!acodec.isEmpty())item.put("acodec",acodec);
    if(split){
     item.put("audio",audio.getString("url"));
     item.put("audioHeaders",new JSONObject(streamHeaders.toString()));
     item.put("convert",audioNeedsConvert);
    }else if(!isAac(acodec)&&!acodec.isEmpty()){
     item.put("convert",true);
    }
    if(audio!=null){
     item.put("sound",audio.getString("url"));
     item.put("soundHeaders",new JSONObject(streamHeaders.toString()));
     item.put("soundSize",audioSize);
    }

    String key=w+"x"+h;
    int pixels=w>0&&h>0?w*h:quality*quality;
    Ranked cand=new Ranked(playableVideo?1:0,split,h264,goodAudio,ext.equals("mp4"),fps,br,pixels,quality,item);
    if(cand.beats(bestByRes.get(key)))bestByRes.put(key,cand);
   }
   if(!bestByRes.isEmpty())break;
  }

  List<Ranked> sorted=new ArrayList<>(bestByRes.values());
  sorted.sort((a,b)->{
   if(a.compat!=b.compat)return Integer.compare(b.compat,a.compat);
   if(a.pixels!=b.pixels)return Integer.compare(b.pixels,a.pixels);
   return Integer.compare(b.quality,a.quality);
  });
  JSONArray out=new JSONArray();
  for(int i=0;i<Math.min(36,sorted.size());i++)out.put(sorted.get(i).item);
  // If direct formats were empty (rare HLS-only response), expose the HLS manifest itself.
  if(out.length()==0&&Links.valid(hlsUrl)){
   out.put(new JSONObject()
    .put("url",hlsUrl)
    .put("hlsUrl",hlsUrl)
    .put("hls",true)
    .put("label","HLS")
    .put("title",title)
    .put("author",author)
    .put("channelId",channelId)
    .put("views",views)
    .put("duration",duration)
    .put("thumb",thumb)
    .put("videoId",id)
    .put("sourceUrl",sourceUrl)
    .put("resolvedAt",now)
    .put("client",clientName)
    .put("headers",new JSONObject(streamHeaders.toString())));
  }
  return out;
 }

 private static boolean usableDirect(JSONObject f){
  String url=f.optString("url","");
  if(!url.startsWith("https://"))return false;
  if(f.has("drmFamilies")||f.optBoolean("hasDrm",false))return false;
  if(f.has("signatureCipher")||f.has("cipher"))return false;
  return true;
 }
}
