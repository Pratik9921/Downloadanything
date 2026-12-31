package app.localclip.mp4;

import android.content.*;
import java.util.*;
import org.json.*;

/** Local persistent store for Subscriptions, Likes, Dislikes, Watch History, and Notifications (no account/login needed). */
final class UserStore {
 private final SharedPreferences prefs;
 UserStore(Context c){prefs=c.getSharedPreferences("localclip_user",Context.MODE_PRIVATE);}

 boolean isSubscribed(String channel){
  if(channel==null||channel.isEmpty())return false;
  try{
   JSONArray arr=new JSONArray(prefs.getString("subs","[]"));
   for(int i=0;i<arr.length();i++){
    JSONObject o=arr.optJSONObject(i);
    if(o!=null&&channel.equalsIgnoreCase(o.optString("name")))return true;
   }
  }catch(Exception ignored){}
  return false;
 }

 boolean toggleSubscribe(String channel,String handle,String avatar){
  if(channel==null||channel.isEmpty())return false;
  try{
   JSONArray arr=new JSONArray(prefs.getString("subs","[]"));
   JSONArray next=new JSONArray();
   boolean removed=false;
   for(int i=0;i<arr.length();i++){
    JSONObject o=arr.optJSONObject(i);
    if(o!=null&&channel.equalsIgnoreCase(o.optString("name"))){removed=true;continue;}
    next.put(o);
   }
   if(!removed){
    next.put(new JSONObject().put("name",channel).put("handle",handle==null?"":handle).put("avatar",avatar==null?"":avatar).put("at",System.currentTimeMillis()));
   }
   prefs.edit().putString("subs",next.toString()).apply();
   return !removed;
  }catch(Exception ignored){return false;}
 }

 List<String> subscribedNames(){
  List<String> out=new ArrayList<>();
  try{
   JSONArray arr=new JSONArray(prefs.getString("subs","[]"));
   for(int i=0;i<arr.length();i++){
    JSONObject o=arr.optJSONObject(i);
    if(o!=null&&!o.optString("name").isEmpty())out.add(o.optString("name"));
   }
  }catch(Exception ignored){}
  return out;
 }

 boolean isLiked(String videoId){return getSet("likes").contains(videoId);}
 boolean isDisliked(String videoId){return getSet("dislikes").contains(videoId);}

 void toggleLike(String videoId){
  if(videoId==null||videoId.isEmpty())return;
  Set<String> likes=getSet("likes"),dis=getSet("dislikes");
  if(likes.contains(videoId))likes.remove(videoId);
  else{likes.add(videoId);dis.remove(videoId);}
  saveSet("likes",likes);saveSet("dislikes",dis);
 }
 void toggleDislike(String videoId){
  if(videoId==null||videoId.isEmpty())return;
  Set<String> likes=getSet("likes"),dis=getSet("dislikes");
  if(dis.contains(videoId))dis.remove(videoId);
  else{dis.add(videoId);likes.remove(videoId);}
  saveSet("likes",likes);saveSet("dislikes",dis);
 }

 void addHistory(YouTubeApi.FeedItem item){
  if(item==null||item.videoId.isEmpty())return;
  try{
   JSONArray arr=new JSONArray(prefs.getString("history","[]"));
   JSONArray next=new JSONArray();
   next.put(item.toJson());
   for(int i=0;i<arr.length()&&next.length()<40;i++){
    JSONObject o=arr.optJSONObject(i);
    if(o!=null&&!item.videoId.equals(o.optString("videoId")))next.put(o);
   }
   prefs.edit().putString("history",next.toString()).apply();
  }catch(Exception ignored){}
 }

 List<YouTubeApi.FeedItem> history(){
  List<YouTubeApi.FeedItem> out=new ArrayList<>();
  try{
   JSONArray arr=new JSONArray(prefs.getString("history","[]"));
   for(int i=0;i<arr.length();i++){
    JSONObject o=arr.optJSONObject(i);
    if(o!=null)out.add(YouTubeApi.FeedItem.fromJson(o));
   }
  }catch(Exception ignored){}
  return out;
 }

 boolean isBgPlay(){return prefs.getBoolean("bg_play",true);}
 void setBgPlay(boolean on){prefs.edit().putBoolean("bg_play",on).apply();}

 private Set<String> getSet(String key){
  return new HashSet<>(prefs.getStringSet(key,new HashSet<>()));
 }
 private void saveSet(String key,Set<String> set){
  prefs.edit().putStringSet(key,set).apply();
 }
}
