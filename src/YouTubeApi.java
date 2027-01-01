package app.localclip.mp4;

import android.content.Context;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/**
 * Pure Java native InnerTube API client for ad-free YouTube feeds, search, Shorts,
 * watch-page metadata, top comments, and related videos — with local disk JSON caching
 * and region-safe fallback (IN -> US) without any VPN or location permission.
 */
final class YouTubeApi {
 static final class FeedItem {
  final String videoId,title,author,channelHandle,viewsText,publishedText,durationText,thumbUrl,avatarUrl;
  final boolean isLive,isShort;
  FeedItem(String videoId,String title,String author,String channelHandle,String viewsText,String publishedText,String durationText,String thumbUrl,String avatarUrl,boolean isLive,boolean isShort){
   this.videoId=videoId;this.title=title;this.author=author;this.channelHandle=channelHandle;
   this.viewsText=viewsText;this.publishedText=publishedText;this.durationText=durationText;
   this.thumbUrl=thumbUrl;this.avatarUrl=avatarUrl;this.isLive=isLive;this.isShort=isShort;
  }
  String videoUrl(){return "https://www.youtube.com/watch?v="+videoId;}
  String metaLine(){
   StringBuilder sb=new StringBuilder();
   if(!author.isEmpty())sb.append(author);
   if(!viewsText.isEmpty()){if(sb.length()>0)sb.append(" • ");sb.append(viewsText);}
   if(!publishedText.isEmpty()){if(sb.length()>0)sb.append(" • ");sb.append(publishedText);}
   return sb.toString();
  }
  JSONObject toJson()throws JSONException{
   return new JSONObject()
    .put("videoId",videoId).put("title",title).put("author",author)
    .put("channelHandle",channelHandle).put("viewsText",viewsText)
    .put("publishedText",publishedText).put("durationText",durationText)
    .put("thumbUrl",thumbUrl).put("avatarUrl",avatarUrl)
    .put("isLive",isLive).put("isShort",isShort);
  }
  static FeedItem fromJson(JSONObject o){
   String id=o.optString("videoId","");
   return new FeedItem(
    id,o.optString("title",""),o.optString("author",""),o.optString("channelHandle",""),
    o.optString("viewsText",""),o.optString("publishedText",""),o.optString("durationText",""),
    o.optString("thumbUrl",id.isEmpty()?"":FastYouTube.thumbUrl(id)),o.optString("avatarUrl",""),
    o.optBoolean("isLive",false),o.optBoolean("isShort",false)
   );
  }
 }

 static final class Comment {
  final String author,text,published,avatarUrl;
  Comment(String author,String text,String published,String avatarUrl){
   this.author=author;this.text=text;this.published=published;this.avatarUrl=avatarUrl;
  }
 }

 static final class WatchInfo {
  String title="",author="",channelHandle="",viewsText="",likesText="",publishedText="",description="",commentCount="",avatarUrl="";
  List<Comment> comments=new ArrayList<>();
  List<FeedItem> related=new ArrayList<>();
 }

 private static final String WEB_UA="Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";
 private static final String WEB_VER="2.20261201.00.00";
 private static final String[] REGIONS={"IN","US"};

 static File cacheFile(Context c,String key){
  File d=new File(c.getCacheDir(),"feeds");d.mkdirs();
  String safe=key.replaceAll("[^a-zA-Z0-9_-]","_");
  if(safe.length()>64)safe=safe.substring(0,64);
  return new File(d,safe+".json");
 }

 static List<FeedItem> loadCached(Context c,String key){
  File f=cacheFile(c,key);
  if(!f.isFile())return Collections.emptyList();
  try{
   String txt=readAll(new FileInputStream(f));
   JSONArray arr=new JSONArray(txt);
   List<FeedItem> out=new ArrayList<>(arr.length());
   for(int i=0;i<arr.length();i++){
    JSONObject o=arr.optJSONObject(i);
    if(o!=null){
     FeedItem it=FeedItem.fromJson(o);
     if(!it.videoId.isEmpty())out.add(it);
    }
   }
   return out;
  }catch(Exception ignored){return Collections.emptyList();}
 }

 static void saveCache(Context c,String key,List<FeedItem> items){
  if(items==null||items.isEmpty())return;
  try{
   JSONArray arr=new JSONArray();
   for(FeedItem it:items)arr.put(it.toJson());
   try(FileOutputStream fos=new FileOutputStream(cacheFile(c,key))){
    fos.write(arr.toString().getBytes(StandardCharsets.UTF_8));
   }
  }catch(Exception ignored){}
 }

 static List<FeedItem> categoryFeed(Context c,String category,List<String> subscribedChannels){
  String query;
  switch(category){
   case "Music": query="trending hindi songs 2026 official video"; break;
   case "Subs":
    if(subscribedChannels!=null&&!subscribedChannels.isEmpty()){
     List<FeedItem> merged=new ArrayList<>();
     int limit=Math.min(3,subscribedChannels.size());
     for(int i=0;i<limit;i++){
      merged.addAll(search(subscribedChannels.get(i)+" latest video",10));
     }
     if(!merged.isEmpty()){saveCache(c,"cat_Subs",merged);return merged;}
    }
    query="latest bollywood music tech news india 2026";
    break;
   case "Live": query="live news india music live stream"; break;
   case "Posts": query="trending india viral videos today 2026"; break;
   case "Shorts": query="#shorts trending india 2026"; break;
   case "Gaming": query="gaming india live highlights 2026"; break;
   case "Tech": query="latest smartphone tech review hindi 2026"; break;
   case "Movies": query="latest hindi movie trailer 2026 4k"; break;
   case "Home":
   default: query="trending videos india music news 2026"; break;
  }
  List<FeedItem> list=search(query,"Shorts".equals(category)?20:24);
  if("Live".equals(category)){
   List<FeedItem> liveFirst=new ArrayList<>();
   List<FeedItem> rest=new ArrayList<>();
   for(FeedItem f:list){if(f.isLive)liveFirst.add(f);else rest.add(f);}
   liveFirst.addAll(rest);
   list=liveFirst;
  }
  if(!list.isEmpty())saveCache(c,"cat_"+category,list);
  return list;
 }

 static List<FeedItem> search(String query,int maxItems){
  if(query==null||query.trim().isEmpty())return Collections.emptyList();
  for(String gl:REGIONS){
   try{
    JSONObject body=new JSONObject()
     .put("context",webContext(gl))
     .put("query",query.trim());
    JSONObject root=post("https://www.youtube.com/youtubei/v1/search?prettyPrint=false",body.toString());
    List<FeedItem> out=new ArrayList<>();
    Set<String> seen=new HashSet<>();
    collectVideos(root,out,seen,maxItems);
    if(!out.isEmpty())return out;
   }catch(Exception ignored){}
  }
  return Collections.emptyList();
 }

 static WatchInfo fetchWatchInfo(String videoId){
  WatchInfo wi=new WatchInfo();
  if(videoId==null||videoId.isEmpty())return wi;
  for(String gl:REGIONS){
   try{
    JSONObject body=new JSONObject()
     .put("context",webContext(gl))
     .put("videoId",videoId);
    JSONObject root=post("https://www.youtube.com/youtubei/v1/next?prettyPrint=false",body.toString());
    parseNext(root,videoId,wi);
    if(!wi.related.isEmpty()||!wi.title.isEmpty())return wi;
   }catch(Exception ignored){}
  }
  return wi;
 }

 private static JSONObject webContext(String gl)throws JSONException{
  return new JSONObject().put("client",new JSONObject()
   .put("clientName","WEB")
   .put("clientVersion",WEB_VER)
   .put("hl","en")
   .put("gl",gl));
 }

 private static JSONObject post(String endpoint,String json)throws Exception{
  HttpURLConnection c=(HttpURLConnection)URI.create(endpoint).toURL().openConnection();
  c.setRequestMethod("POST");
  c.setConnectTimeout(6000);c.setReadTimeout(8000);
  c.setDoOutput(true);
  c.setRequestProperty("Content-Type","application/json");
  c.setRequestProperty("User-Agent",WEB_UA);
  c.setRequestProperty("X-YouTube-Client-Name","1");
  c.setRequestProperty("X-YouTube-Client-Version",WEB_VER);
  c.setRequestProperty("Origin","https://www.youtube.com");
  try(OutputStream os=c.getOutputStream()){os.write(json.getBytes(StandardCharsets.UTF_8));}
  if(c.getResponseCode()!=200)throw new IOException("HTTP "+c.getResponseCode());
  try{
   String text=readAll(c.getInputStream());
   return new JSONObject(text);
  }finally{c.disconnect();}
 }

 private static String readAll(InputStream in)throws IOException{
  ByteArrayOutputStream buf=new ByteArrayOutputStream(32768);
  try(InputStream s=in){
   byte[] tmp=new byte[16384];int n;
   while((n=s.read(tmp))!=-1){
    if(buf.size()>8*1024*1024)break;
    buf.write(tmp,0,n);
   }
  }
  return buf.toString("UTF-8");
 }

 static void collectVideos(Object node,List<FeedItem> out,Set<String> seen,int max){
  if(node==null||out.size()>=max)return;
  if(node instanceof JSONObject){
   JSONObject o=(JSONObject)node;
   // Skip promoted ad renderers completely!
   if(o.has("adSlotRenderer")||o.has("promotedSparklesWebRenderer")||o.has("promotedVideoRenderer")||o.has("displayAdRenderer"))return;
   if(o.has("videoRenderer")){
    FeedItem it=parseVideoRenderer(o.optJSONObject("videoRenderer"),false);
    if(it!=null&&seen.add(it.videoId))out.add(it);
    return;
   }
   if(o.has("compactVideoRenderer")){
    FeedItem it=parseVideoRenderer(o.optJSONObject("compactVideoRenderer"),false);
    if(it!=null&&seen.add(it.videoId))out.add(it);
    return;
   }
   if(o.has("reelItemRenderer")){
    FeedItem it=parseReelRenderer(o.optJSONObject("reelItemRenderer"));
    if(it!=null&&seen.add(it.videoId))out.add(it);
    return;
   }
   Iterator<String> keys=o.keys();
   while(keys.hasNext()&&out.size()<max){
    String k=keys.next();
    if("adPlacements".equals(k)||"playerAds".equals(k)||"adSlots".equals(k))continue;
    collectVideos(o.opt(k),out,seen,max);
   }
  }else if(node instanceof JSONArray){
   JSONArray a=(JSONArray)node;
   for(int i=0;i<a.length()&&out.size()<max;i++)collectVideos(a.opt(i),out,seen,max);
  }
 }

 static FeedItem parseVideoRenderer(JSONObject v,boolean isShort){
  if(v==null)return null;
  String id=v.optString("videoId","");
  if(!id.matches("[a-zA-Z0-9_-]{11}"))return null;
  String title=textOf(v.optJSONObject("title"));
  if(title.isEmpty())return null;
  String author=textOf(v.optJSONObject("ownerText"));
  if(author.isEmpty())author=textOf(v.optJSONObject("longBylineText"));
  if(author.isEmpty())author=textOf(v.optJSONObject("shortBylineText"));
  String views=textOf(v.optJSONObject("shortViewCountText"));
  if(views.isEmpty())views=textOf(v.optJSONObject("viewCountText"));
  String pub=textOf(v.optJSONObject("publishedTimeText"));
  String dur=textOf(v.optJSONObject("lengthText"));
  boolean live=dur.isEmpty()&&(views.toLowerCase(Locale.ROOT).contains("watching")||hasLiveBadge(v));
  String thumb=bestThumb(v.optJSONObject("thumbnail"),id);
  String av=bestThumb(optPath(v,"channelThumbnailSupportedRenderers","channelThumbnailWithLinkRenderer","thumbnail"),"");
  if(av.isEmpty())av=bestThumb(optPath(v,"channelThumbnail"),"");
  String handle=author.isEmpty()?"":("@"+author.replaceAll("\\s+",""));
  return new FeedItem(id,title,author,handle,views,pub,live?"LIVE":dur,thumb,av,live,isShort);
 }

 static FeedItem parseReelRenderer(JSONObject r){
  if(r==null)return null;
  String id=r.optString("videoId","");
  if(!id.matches("[a-zA-Z0-9_-]{11}"))return null;
  String title=textOf(r.optJSONObject("headline"));
  String views=textOf(r.optJSONObject("viewCountText"));
  String thumb=bestThumb(r.optJSONObject("thumbnail"),id);
  return new FeedItem(id,title.isEmpty()?"Short video":title,"Shorts","",views,"","Short",thumb,"",false,true);
 }

 private static void parseNext(JSONObject root,String videoId,WatchInfo wi){
  JSONObject twoCol=optPath(root,"contents","twoColumnWatchNextResults");
  JSONArray results=optArray(optPath(twoCol,"results","results"),"contents");
  if(results!=null){
   for(int i=0;i<results.length();i++){
    JSONObject c=results.optJSONObject(i);if(c==null)continue;
    JSONObject primary=c.optJSONObject("videoPrimaryInfoRenderer");
    if(primary!=null){
     wi.title=textOf(primary.optJSONObject("title"));
     wi.publishedText=textOf(primary.optJSONObject("relativeDateText"));
     String vc=textOf(optPath(primary,"viewCount","videoViewCountRenderer","shortViewCount"));
     if(vc.isEmpty())vc=textOf(optPath(primary,"viewCount","videoViewCountRenderer","viewCount"));
     wi.viewsText=vc;
    }
    JSONObject sec=c.optJSONObject("videoSecondaryInfoRenderer");
    if(sec!=null){
     JSONObject owner=optPath(sec,"owner","videoOwnerRenderer");
     if(owner!=null){
      wi.author=textOf(owner.optJSONObject("title"));
      wi.avatarUrl=bestThumb(owner.optJSONObject("thumbnail"),"");
      String subs=textOf(owner.optJSONObject("subscriberCountText"));
      wi.channelHandle=subs;
     }
     wi.description=textOf(sec.optJSONObject("attributedDescription"));
    }
   }
  }
  JSONObject secondary=optPath(twoCol,"secondaryResults","secondaryResults");
  Set<String> seen=new HashSet<>();
  seen.add(videoId);
  collectVideos(secondary,wi.related,seen,18);
  // Also fallback scan if mobile/alt shape
  if(wi.related.isEmpty())collectVideos(root,wi.related,seen,18);
 }

 private static boolean hasLiveBadge(JSONObject v){
  JSONArray badges=v.optJSONArray("badges");
  if(badges==null)return false;
  for(int i=0;i<badges.length();i++){
   String s=badges.optString(i,"").toUpperCase(Locale.ROOT);
   if(s.contains("BADGE_STYLE_TYPE_LIVE_NOW")||s.contains("\"LIVE\""))return true;
  }
  return false;
 }

 static String textOf(JSONObject obj){
  if(obj==null)return "";
  if(obj.has("simpleText"))return obj.optString("simpleText","");
  if(obj.has("content"))return obj.optString("content","");
  JSONArray runs=obj.optJSONArray("runs");
  if(runs!=null){
   StringBuilder sb=new StringBuilder();
   for(int i=0;i<runs.length();i++){
    JSONObject r=runs.optJSONObject(i);
    if(r!=null)sb.append(r.optString("text",""));
   }
   return sb.toString();
  }
  return "";
 }

 private static String bestThumb(JSONObject thumbObj,String fallbackVideoId){
  if(thumbObj!=null){
   JSONArray arr=thumbObj.optJSONArray("thumbnails");
   if(arr!=null&&arr.length()>0){
    JSONObject last=arr.optJSONObject(arr.length()-1);
    if(last!=null){
     String u=last.optString("url","");
     if(u.startsWith("//"))u="https:"+u;
     if(Links.valid(u))return u;
    }
   }
  }
  return fallbackVideoId==null||fallbackVideoId.isEmpty()?"":FastYouTube.thumbUrl(fallbackVideoId);
 }

 private static JSONObject optPath(JSONObject root,String... path){
  JSONObject cur=root;
  for(String p:path){if(cur==null)return null;cur=cur.optJSONObject(p);}
  return cur;
 }
 private static JSONArray optArray(JSONObject root,String key){
  return root==null?null:root.optJSONArray(key);
 }
}
