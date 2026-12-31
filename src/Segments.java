package app.localclip.mp4;

import java.io.*;
import java.net.URI;
import java.util.*;
import java.util.regex.*;

/** A finite, unencrypted HTTPS media playlist. Master playlists are resolved by yt-dlp. */
final class Segments {
 static final int LIMIT=4*1024*1024;
 static final Pattern MAP=Pattern.compile("(?:^|[:,])URI=\"([^\"]+)\"");
 static String resolve(String base,String part)throws IOException{
  try{
   String url=URI.create(base).resolve(part).toASCIIString();
   if(Links.valid(url))return url;
  }catch(IllegalArgumentException ignored){}
  throw new IOException("Unsupported segment URL");
 }
 static List<String> parts(String base,String manifest)throws IOException{
  if(!manifest.startsWith("#EXTM3U"))throw new IOException("Invalid playlist");
  ArrayList<String> urls=new ArrayList<>();
  boolean ended=false,media=false,hasMap=false;
  for(String raw:manifest.split("\n")){
   String line=raw.trim();
   if(line.isEmpty())continue;
   if(line.startsWith("#EXT-X-KEY:")&&!line.equals("#EXT-X-KEY:METHOD=NONE")||line.startsWith("#EXT-X-SESSION-KEY:"))
    throw new IOException("Encrypted streams are not supported");
   if(line.startsWith("#EXT-X-STREAM-INF")||line.startsWith("#EXT-X-BYTERANGE")||line.equals("#EXT-X-GAP")||line.equals("#EXT-X-DISCONTINUITY"))
    throw new IOException("Unsupported playlist. Try another quality.");
   if(line.startsWith("#EXT-X-MAP:")){
    Matcher m=MAP.matcher(line);
    if(!urls.isEmpty()||line.contains("BYTERANGE=")||!m.find())throw new IOException("Unsupported initialization segment");
    urls.add(resolve(base,m.group(1)));hasMap=true;
   }else if(line.startsWith("#EXTINF:"))media=true;
   else if(line.equals("#EXT-X-ENDLIST"))ended=true;
   else if(!line.startsWith("#")){
    if(!media)throw new IOException("Expected a media playlist");
    urls.add(resolve(base,line));media=false;
   }
  }
  if(!ended||media||urls.size()<=(hasMap?1:0))throw new IOException("Live or incomplete playlist");
  return urls;
 }
 static void fetch(Transfer t,String url,Map<String,String> headers,OutputStream dest)throws Exception{
  ByteArrayOutputStream list=new ByteArrayOutputStream(){
   public synchronized void write(byte[] data,int off,int len){
    if(len>LIMIT-size())throw new IllegalArgumentException("Playlist too large");
    super.write(data,off,len);
   }
  };
  t.get(url,headers,list,"Playlist");
  List<String> urls=parts(url,list.toString("UTF-8"));
  for(int i=0;i<urls.size();i++){
   t.waitForResume();
   t.percent=(int)(100L*i/urls.size());
   t.message="Downloading  ·  "+(i+1)+" of "+urls.size();
   t.get(urls.get(i),headers,dest,"Segment");
  }
  dest.flush();
 }
}
