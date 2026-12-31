package app.localclip.mp4;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.media.*;
import android.media.session.*;
import android.net.Uri;
import android.os.*;
import android.view.SurfaceHolder;
import java.util.*;
import org.json.*;

/**
 * Native hardware-accelerated playback engine (MediaPlayer + SurfaceView) with:
 * - YouTube Premium-style Background Audio (Foreground Service + MediaSession + Notification)
 * - Seamless switch to audio-only stream when app is minimized/locked
 * - Dual-track sync for HD DASH streams (or native adaptive HLS manifest)
 * - Speed (0.5x-2.0x), quality switching preserving position, auto-play next, audio focus, WakeLock
 */
public class PlaybackService extends Service {
 static final String CHANNEL_ID="localclip_playback";
 static final int NOTIF_ID=401;
 static final String ACT_TOGGLE="app.localclip.mp4.TOGGLE";
 static final String ACT_NEXT="app.localclip.mp4.NEXT";
 static final String ACT_PREV="app.localclip.mp4.PREV";
 static final String ACT_CLOSE="app.localclip.mp4.CLOSE";

 interface Listener {
  void onMetaChanged(String videoId,String title,String author,String thumb,boolean isLive);
  void onStateChanged(boolean playing,boolean buffering,boolean prepared);
  void onProgress(int posMs,int durMs,int bufferPct);
  void onVideoSize(int width,int height);
  void onStreamsReady(JSONArray items,int selectedIdx);
  void onEnded();
  void onError(String message);
 }

 static volatile PlaybackService instance;
 static volatile Listener listener;
 static volatile boolean bgPlayEnabled=true;

 private final IBinder binder=new LocalBinder();
 class LocalBinder extends Binder { PlaybackService getService(){return PlaybackService.this;} }

 private MediaPlayer videoPlayer;
 private MediaPlayer audioPlayer;
 private MediaSession session;
 private AudioManager audioManager;
 private AudioFocusRequest focusRequest;
 private PowerManager.WakeLock wakeLock;
 private NotificationManager nm;
 private Handler main=new Handler(Looper.getMainLooper());
 private SurfaceHolder surfaceHolder;
 private BroadcastReceiver noisyReceiver;

 // Current track state
 volatile String currentVideoId="",currentSourceUrl="",currentTitle="",currentAuthor="",currentThumb="";
 volatile boolean isLive,prepared,buffering,playing,audioOnlyMode,hasFocus;
 volatile int videoWidth,videoHeight,selectedIdx;
 volatile long expectedDurationSec;
 volatile float playbackSpeed=1.0f;
 volatile int bufferPct;
 volatile JSONArray streams=new JSONArray();
 private volatile JSONObject currentItem;
 private volatile Bitmap artBitmap;
 private volatile int resumePosMs;
 private volatile long playSeq;
 // Bounded HLS <-> direct retry budget so a device that fails both never loops forever.
 private volatile int streamHops;
 private LocalProxy proxy;
 private boolean serviceStartedForeground;

 private final Runnable tick=new Runnable(){
  public void run(){
   try{
    MediaPlayer active=activeClock();
    if(active!=null&&prepared){
     int pos=safePos(active);
     int dur=safeDur(active);
     if(dur<=0&&expectedDurationSec>0)dur=(int)(expectedDurationSec*1000L);
     // Keep dual-track HD audio synced smoothly to video clock.
     if(!audioOnlyMode&&audioPlayer!=null&&videoPlayer!=null&&playing){
      try{
       int vPos=videoPlayer.getCurrentPosition();
       int aPos=audioPlayer.getCurrentPosition();
       if(Math.abs(vPos-aPos)>240){audioPlayer.seekTo(vPos);}
      }catch(Exception ignored){}
     }
     Listener l=listener;
     if(l!=null)l.onProgress(pos,dur,bufferPct);
     updateSessionState();
    }
   }catch(Exception ignored){}
   if(playing)main.postDelayed(this,450);
  }
 };

 private MediaPlayer activeClock(){return audioOnlyMode?audioPlayer:videoPlayer;}
 private int safePos(MediaPlayer p){try{return Math.max(0,p.getCurrentPosition());}catch(Exception e){return 0;}}
 private int safeDur(MediaPlayer p){try{return Math.max(0,p.getDuration());}catch(Exception e){return 0;}}

 public IBinder onBind(Intent intent){return binder;}

 public void onCreate(){
  super.onCreate();
  instance=this;
  nm=getSystemService(NotificationManager.class);
  nm.createNotificationChannel(new NotificationChannel(CHANNEL_ID,"Video & Background Audio",NotificationManager.IMPORTANCE_LOW));
  audioManager=getSystemService(AudioManager.class);
  PowerManager pm=getSystemService(PowerManager.class);
  if(pm!=null){
   wakeLock=pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"LocalClip:Playback");
   wakeLock.setReferenceCounted(false);
  }
  proxy=LocalProxy.get();
  if(proxy!=null){
   proxy.setRefresher((key,old)->refreshForProxy(key,old));
  }
  initSession();
  noisyReceiver=new BroadcastReceiver(){
   public void onReceive(Context c,Intent i){
    if(AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(i.getAction()))pause();
   }
  };
  registerReceiver(noisyReceiver,new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
 }

 private LocalProxy.Entry refreshForProxy(String key,LocalProxy.Entry old){
  if(!Links.valid(currentSourceUrl))return null;
  int wanted=currentItem==null?720:currentItem.optInt("quality",720);
  JSONObject fresh=Resolver.freshForDownload(this,currentSourceUrl,wanted,null);
  if(fresh==null)return null;
  boolean wantAudio=key.startsWith("a_");
  String u=wantAudio?fresh.optString("sound",fresh.optString("audio","")):fresh.optString("url","");
  if(!Links.valid(u))return null;
  JSONObject h=wantAudio?fresh.optJSONObject("soundHeaders"):fresh.optJSONObject("headers");
  if(wantAudio&&h==null)h=fresh.optJSONObject("audioHeaders");
  return new LocalProxy.Entry(u,VideoJob.headers(h));
 }

 private void initSession(){
  session=new MediaSession(this,"LocalClipPlayer");
  session.setCallback(new MediaSession.Callback(){
   public void onPlay(){resume();}
   public void onPause(){pause();}
   public void onSeekTo(long pos){seekTo((int)pos);}
   public void onSkipToNext(){Listener l=listener;if(l!=null)main.post(l::onEnded);}
   public void onSkipToPrevious(){seekTo(0);}
   public void onStop(){stopPlayback();}
  });
  session.setActive(true);
 }

 public int onStartCommand(Intent intent,int flags,int startId){
  if(intent!=null){
   String act=intent.getAction();
   if(ACT_TOGGLE.equals(act)){if(playing)pause();else resume();}
   else if(ACT_NEXT.equals(act)){Listener l=listener;if(l!=null)main.post(l::onEnded);}
   else if(ACT_PREV.equals(act)){seekTo(0);}
   else if(ACT_CLOSE.equals(act)){stopPlayback();}
  }
  return START_NOT_STICKY;
 }

 public void setSurface(SurfaceHolder holder){
  surfaceHolder=holder;
  if(videoPlayer!=null&&!audioOnlyMode){
   try{videoPlayer.setDisplay(holder);}catch(Exception ignored){}
  }
 }

 public void clearSurface(SurfaceHolder holder){
  if(surfaceHolder==holder)surfaceHolder=null;
  if(videoPlayer!=null){
   try{videoPlayer.setDisplay(null);}catch(Exception ignored){}
  }
 }

 public void loadVideo(String videoId,String title,String author,String thumb,JSONArray preResolved){
  final long ticket=++playSeq;
  currentVideoId=videoId==null?"":videoId;
  currentSourceUrl=currentVideoId.isEmpty()?"":"https://www.youtube.com/watch?v="+currentVideoId;
  currentTitle=title==null?"Playing video":title;
  currentAuthor=author==null?"":author;
  currentThumb=thumb==null?(currentVideoId.isEmpty()?"":FastYouTube.thumbUrl(currentVideoId)):thumb;
  artBitmap=null;
  isLive=false;
  resumePosMs=0;
  expectedDurationSec=0;
  prepared=false;buffering=true;playing=false;audioOnlyMode=false;
  streamHops=0;
  releasePlayers();
  notifyMeta();
  notifyState();
  updateNotification();
  loadArtAsync(ticket,currentThumb);

  if(preResolved!=null&&preResolved.length()>0){
   applyAndStart(ticket,preResolved,0,0,false);
   return;
  }
  new Thread(()->{
   JSONArray items=null;
   if(!currentSourceUrl.isEmpty()){
    try{
     JSONArray fast=new FastYouTube().resolve(currentSourceUrl,()->ticket!=playSeq);
     if(fast!=null&&fast.length()>0)items=fast;
    }catch(Exception ignored){}
    if((items==null||items.length()==0||(items.length()==1&&FastYouTube.maxQuality(items)<720&&!items.optJSONObject(0).optBoolean("isLive")))&&ticket==playSeq){
     try{
      JSONArray full=new Resolver().find(getApplicationContext(),currentSourceUrl,false);
      if(full!=null&&full.length()>0)items=full;
     }catch(Exception ignored){}
    }
   }
   if(ticket!=playSeq)return;
   if(items==null||items.length()==0){
    final String why=FastYouTube.lastReason.isEmpty()?"Could not load stream. Opening web player fallback…":FastYouTube.lastReason;
    main.post(()->{
     buffering=false;notifyState();
     Listener l=listener;if(l!=null)l.onError(why);
    });
    return;
   }
   final JSONArray finalItems=items;
   int startIdx=pickBestPlaybackIndex(finalItems);
   main.post(()->{if(ticket==playSeq)applyAndStart(ticket,finalItems,startIdx,0,false);});
  },"LC-ResolvePlay").start();
 }

 private int pickBestPlaybackIndex(JSONArray items){
  // Prefer <=720p H.264/AAC progressive MP4 or HLS for instant zero-lag startup (user can switch to 1080p/4K anytime).
  int bestProg=-1,best720=-1;
  for(int i=0;i<items.length();i++){
   JSONObject o=items.optJSONObject(i);if(o==null)continue;
   if(o.optBoolean("isLive")||o.optBoolean("hls"))return i;
   boolean split=o.has("audio");
   int q=o.optInt("quality",0);
   if(!split&&bestProg<0)bestProg=i;
   if(q>=720&&q<=1080&&best720<0)best720=i;
  }
  if(best720>=0)return best720;
  if(bestProg>=0)return bestProg;
  return 0;
 }

 private void applyAndStart(long ticket,JSONArray items,int idx,int seekMs,boolean audioOnly){
  if(ticket!=playSeq)return;
  streams=items;
  selectedIdx=Math.max(0,Math.min(idx,items.length()-1));
  JSONObject item=items.optJSONObject(selectedIdx);
  if(item==null)return;
  currentItem=item;
  if(item.has("title")&&!item.optString("title").isEmpty())currentTitle=item.optString("title");
  if(item.has("author")&&!item.optString("author").isEmpty())currentAuthor=item.optString("author");
  if(item.has("duration")&&item.optLong("duration",0)>0)expectedDurationSec=item.optLong("duration",0);
  isLive=item.optBoolean("isLive",false);
  notifyMeta();
  Listener l=listener;
  if(l!=null)l.onStreamsReady(items,selectedIdx);

  if(audioOnly&&!isLive){
   startAudioOnly(ticket,item,seekMs);
  }else{
   // v7.1 forced the adaptive HLS manifest on first play. On many devices MediaPlayer
   // cannot play YouTube's separated HLS renditions, so it bounced HLS<->MP4 forever.
   // Go back to the proven progressive H.264/AAC path and keep HLS only as a retry.
   streamHops=0;
   startVideo(ticket,item,seekMs,false);
  }
 }

 private String directOrProxy(String key,String rawUrl,JSONObject hdrObj){
  // Use direct HTTPS directly in MediaPlayer so mediaserver handles Range/buffering natively without loopback failures.
  if(rawUrl==null||rawUrl.isEmpty())return "";
  return rawUrl;
 }

 private void startVideo(long ticket,JSONObject item,int seekMs,boolean preferHls){
  audioOnlyMode=false;
  resumePosMs=seekMs;
  prepared=false;buffering=true;
  notifyState();
  releasePlayers();
  requestFocus(); // Do not hang silently if focus isn't immediately granted.

  String hlsUrl=item.optString("hlsUrl","");
  boolean hlsOk=Links.valid(hlsUrl);
  boolean hlsItem=item.optBoolean("hls");
  boolean directOk=Links.valid(item.optString("url"))&&!hlsItem;
  boolean splitOk=directOk&&item.has("audio")&&Links.valid(item.optString("audio"));
  boolean forceHls=preferHls&&hlsOk;
  String playUrl;
  boolean useSplit=false;
  String splitAudioUrl="";
  JSONObject splitAudioHdr=null;
  if((item.optBoolean("isLive")||forceHls)&&hlsOk){
   playUrl=hlsUrl;
  }else if(splitOk){
   playUrl=directOrProxy("v_"+currentVideoId+"_"+selectedIdx,item.optString("url"),item.optJSONObject("headers"));
   splitAudioUrl=directOrProxy("a_"+currentVideoId+"_"+selectedIdx,item.optString("audio"),item.optJSONObject("audioHeaders"));
   splitAudioHdr=item.optJSONObject("audioHeaders");
   useSplit=true;
  }else if(directOk){
   playUrl=directOrProxy("v_"+currentVideoId+"_"+selectedIdx,item.optString("url"),item.optJSONObject("headers"));
  }else if(hlsItem&&Links.valid(item.optString("url"))){
   playUrl=item.optString("url");
  }else if(hlsOk){
   playUrl=hlsUrl;
  }else{
   playUrl=directOrProxy("v_"+currentVideoId+"_"+selectedIdx,item.optString("url"),item.optJSONObject("headers"));
  }
  final boolean usedHls=playUrl.equals(hlsUrl)||hlsItem;

  try{
   final MediaPlayer vp=new MediaPlayer();
   videoPlayer=vp;
   vp.setAudioAttributes(new AudioAttributes.Builder()
    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
    .setUsage(AudioAttributes.USAGE_MEDIA).build());
   if(useSplit)vp.setVolume(0f,0f);
   if(surfaceHolder!=null)vp.setDisplay(surfaceHolder);
   vp.setScreenOnWhilePlaying(true);

   if(useSplit){
    final MediaPlayer ap=new MediaPlayer();
    audioPlayer=ap;
    ap.setAudioAttributes(new AudioAttributes.Builder()
     .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
     .setUsage(AudioAttributes.USAGE_MEDIA).build());
    ap.setDataSource(this,Uri.parse(splitAudioUrl),VideoJob.headers(splitAudioHdr));
    ap.setOnErrorListener((mp,w,e)->{
     if(ticket!=playSeq||ap!=audioPlayer)return true;
     // If split audio fails, fall back cleanly to adaptive HLS manifest if available.
     if(streamHops<2&&Links.valid(hlsUrl)&&!usedHls){
      streamHops++;
      main.post(()->startVideo(ticket,item,safePos(vp),true));
     }
     return true;
    });
    ap.setOnPreparedListener(mp->{
     if(ticket!=playSeq||ap!=audioPlayer)return;
     if(resumePosMs>0)try{mp.seekTo(resumePosMs);}catch(Exception ignored){}
     if(prepared&&playing){applySpeed(mp);mp.start();}
    });
    ap.prepareAsync();
   }

   vp.setDataSource(this,Uri.parse(playUrl),VideoJob.headers(item.optJSONObject("headers")));
   vp.setOnBufferingUpdateListener((mp,pct)->{bufferPct=pct;});
   vp.setOnVideoSizeChangedListener((mp,w,h)->{
    if(ticket!=playSeq||mp!=videoPlayer)return;
    videoWidth=w;videoHeight=h;
    Listener l=listener;if(l!=null)l.onVideoSize(w,h);
   });
   vp.setOnInfoListener((mp,what,extra)->{
    if(ticket!=playSeq||mp!=videoPlayer)return false;
    if(what==MediaPlayer.MEDIA_INFO_BUFFERING_START){buffering=true;notifyState();}
    else if(what==MediaPlayer.MEDIA_INFO_BUFFERING_END){buffering=false;notifyState();}
    return false;
   });
   vp.setOnPreparedListener(mp->{
    if(ticket!=playSeq||mp!=videoPlayer)return;
    prepared=true;buffering=false;
    if(resumePosMs>0)try{mp.seekTo(resumePosMs);}catch(Exception ignored){}
    applySpeed(mp);
    mp.start();
    if(audioPlayer!=null){
     try{
      if(resumePosMs>0)audioPlayer.seekTo(resumePosMs);
      applySpeed(audioPlayer);
      audioPlayer.start();
     }catch(Exception ignored){}
    }
    playing=true;
    acquireWake();
    goForeground();
    notifyState();
    updateSessionMeta();
    main.removeCallbacks(tick);
    main.post(tick);
   });
   vp.setOnCompletionListener(mp->{
    if(ticket!=playSeq||mp!=videoPlayer||isLive)return;
    playing=false;notifyState();updateNotification();
    Listener l=listener;if(l!=null)l.onEnded();
   });
   vp.setOnErrorListener((mp,what,extra)->{
    if(ticket!=playSeq||mp!=videoPlayer)return true;
    if(streamHops<2&&usedHls&&directOk&&!playUrl.equals(item.optString("url"))){
     // HLS failed on device -> retry the progressive MP4 stream (max twice).
     streamHops++;
     startVideo(ticket,item,safePos(mp),false);
     return true;
    }
    if(streamHops<2&&!usedHls&&hlsOk&&!playUrl.equals(hlsUrl)){
     // Direct stream failed -> retry the adaptive HLS manifest (max twice).
     streamHops++;
     startVideo(ticket,item,safePos(mp),true);
     return true;
    }
    buffering=false;playing=false;notifyState();
    Listener l=listener;if(l!=null)l.onError("Playback error ("+what+"/"+extra+"). Try another quality or Refresh.");
    return true;
   });
   vp.prepareAsync();
  }catch(Exception e){
   if(streamHops<2&&!usedHls&&Links.valid(hlsUrl)){streamHops++;startVideo(ticket,item,seekMs,true);return;}
   buffering=false;playing=false;notifyState();
   Listener l=listener;if(l!=null)l.onError("Playback failed. Tap Refresh to retry.");
  }
 }

 private void startAudioOnly(long ticket,JSONObject item,int seekMs){
  audioOnlyMode=true;
  resumePosMs=seekMs;
  prepared=false;buffering=true;
  releasePlayers();
  requestFocus();
  String sound=item.optString("sound",item.optString("audio",item.optString("url","")));
  JSONObject sh=item.optJSONObject("soundHeaders");
  if(sh==null)sh=item.optJSONObject("audioHeaders");
  if(sh==null)sh=item.optJSONObject("headers");
  String playUrl=directOrProxy("bg_"+currentVideoId,sound,sh);
  try{
   final MediaPlayer ap=new MediaPlayer();
   audioPlayer=ap;
   ap.setAudioAttributes(new AudioAttributes.Builder()
    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
    .setUsage(AudioAttributes.USAGE_MEDIA).build());
   ap.setDataSource(this,Uri.parse(playUrl),VideoJob.headers(sh));
   ap.setOnPreparedListener(mp->{
    if(ticket!=playSeq||mp!=audioPlayer)return;
    prepared=true;buffering=false;
    if(resumePosMs>0)try{mp.seekTo(resumePosMs);}catch(Exception ignored){}
    applySpeed(mp);
    mp.start();
    playing=true;
    acquireWake();
    goForeground();
    notifyState();
    updateSessionMeta();
    main.removeCallbacks(tick);
    main.post(tick);
   });
   ap.setOnCompletionListener(mp->{
    if(ticket!=playSeq||mp!=audioPlayer||isLive)return;
    playing=false;notifyState();updateNotification();
    Listener l=listener;if(l!=null)l.onEnded();
   });
   ap.setOnErrorListener((mp,w,e)->{
    buffering=false;playing=false;notifyState();return true;
   });
   ap.prepareAsync();
  }catch(Exception ignored){
   buffering=false;playing=false;notifyState();
  }
 }

 /** Called when app goes to background (home/lock screen) without PiP: switches smoothly to audio-only stream. */
 public void enterBackgroundMode(){
  if(!bgPlayEnabled||currentItem==null||!playing||audioOnlyMode||isLive)return;
  int pos=getPosition();
  if(videoPlayer!=null){try{videoPlayer.setDisplay(null);}catch(Exception ignored){}}
  startAudioOnly(playSeq,currentItem,pos);
 }

 /** Called when app returns to foreground: restores video surface cleanly at exact position. */
 public void returnToForeground(){
  if(!audioOnlyMode||currentItem==null)return;
  int pos=getPosition();
  boolean wasPlaying=playing;
  if(wasPlaying)startVideo(playSeq,currentItem,pos,false);
 }

 public void switchQuality(int idx){
  if(streams==null||idx<0||idx>=streams.length())return;
  int pos=getPosition();
  applyAndStart(playSeq,streams,idx,pos,audioOnlyMode);
 }

 public void setSpeed(float speed){
  playbackSpeed=Math.max(0.5f,Math.min(2.0f,speed));
  if(videoPlayer!=null)applySpeed(videoPlayer);
  if(audioPlayer!=null)applySpeed(audioPlayer);
 }

 private void applySpeed(MediaPlayer p){
  try{
   PlaybackParams params=p.getPlaybackParams();
   params.setSpeed(playbackSpeed);
   p.setPlaybackParams(params);
  }catch(Exception ignored){}
 }

 public void togglePlay(){if(playing)pause();else resume();}

 public void pause(){
  playing=false;
  try{if(videoPlayer!=null&&videoPlayer.isPlaying())videoPlayer.pause();}catch(Exception ignored){}
  try{if(audioPlayer!=null&&audioPlayer.isPlaying())audioPlayer.pause();}catch(Exception ignored){}
  releaseWake();
  main.removeCallbacks(tick);
  notifyState();
  updateNotification();
 }

 public void resume(){
  if(!prepared)return;
  if(!requestFocus())return;
  try{if(videoPlayer!=null&&!audioOnlyMode){applySpeed(videoPlayer);videoPlayer.start();}}catch(Exception ignored){}
  try{if(audioPlayer!=null){applySpeed(audioPlayer);audioPlayer.start();}}catch(Exception ignored){}
  playing=true;
  acquireWake();
  goForeground();
  notifyState();
  main.removeCallbacks(tick);
  main.post(tick);
 }

 public void seekTo(int ms){
  int target=Math.max(0,ms);
  try{if(videoPlayer!=null&&!audioOnlyMode)videoPlayer.seekTo(target);}catch(Exception ignored){}
  try{if(audioPlayer!=null)audioPlayer.seekTo(target);}catch(Exception ignored){}
  resumePosMs=target;
  updateSessionState();
 }

 public void seekBy(int deltaMs){seekTo(getPosition()+deltaMs);}

 public int getPosition(){
  MediaPlayer p=activeClock();
  return p==null?resumePosMs:safePos(p);
 }

 public int getDuration(){
  MediaPlayer p=activeClock();
  int d=p==null?0:safeDur(p);
  if(d<=0&&expectedDurationSec>0)d=(int)(expectedDurationSec*1000L);
  return d;
 }

 public void stopPlayback(){
  ++playSeq;
  playing=false;prepared=false;buffering=false;audioOnlyMode=false;
  currentVideoId="";currentTitle="";currentAuthor="";currentItem=null;
  main.removeCallbacks(tick);
  releasePlayers();
  abandonFocus();
  releaseWake();
  if(serviceStartedForeground){
   stopForeground(STOP_FOREGROUND_REMOVE);
   serviceStartedForeground=false;
  }
  notifyState();
 }

 private void releasePlayers(){
  if(videoPlayer!=null){try{videoPlayer.stop();}catch(Exception ignored){}try{videoPlayer.release();}catch(Exception ignored){}videoPlayer=null;}
  if(audioPlayer!=null){try{audioPlayer.stop();}catch(Exception ignored){}try{audioPlayer.release();}catch(Exception ignored){}audioPlayer=null;}
 }

 private boolean requestFocus(){
  if(hasFocus)return true;
  if(audioManager==null)return true;
  if(focusRequest==null){
   focusRequest=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
    .setOnAudioFocusChangeListener(change->{
     if(change==AudioManager.AUDIOFOCUS_LOSS||change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT){pause();}
     else if(change==AudioManager.AUDIOFOCUS_GAIN&&!playing&&prepared){}
    }).build();
  }
  int r=audioManager.requestAudioFocus(focusRequest);
  hasFocus=(r==AudioManager.AUDIOFOCUS_REQUEST_GRANTED);
  return hasFocus;
 }

 private void abandonFocus(){
  hasFocus=false;
  if(audioManager!=null&&focusRequest!=null)audioManager.abandonAudioFocusRequest(focusRequest);
 }

 private void acquireWake(){if(wakeLock!=null&&!wakeLock.isHeld())try{wakeLock.acquire(4*60*60*1000L);}catch(Exception ignored){}}
 private void releaseWake(){if(wakeLock!=null&&wakeLock.isHeld())try{wakeLock.release();}catch(Exception ignored){}}

 private void goForeground(){
  Notification n=buildNotification();
  if(!serviceStartedForeground){
   try{
    startForeground(NOTIF_ID,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
    serviceStartedForeground=true;
   }catch(Exception ignored){nm.notify(NOTIF_ID,n);}
  }else{
   nm.notify(NOTIF_ID,n);
  }
 }

 private void updateNotification(){
  if(currentVideoId.isEmpty()&&!serviceStartedForeground)return;
  updateSessionState();
  nm.notify(NOTIF_ID,buildNotification());
 }

 private void updateSessionMeta(){
  if(session==null)return;
  MediaMetadata.Builder mb=new MediaMetadata.Builder()
   .putString(MediaMetadata.METADATA_KEY_TITLE,currentTitle)
   .putString(MediaMetadata.METADATA_KEY_ARTIST,currentAuthor.isEmpty()?"LocalClip":currentAuthor)
   .putLong(MediaMetadata.METADATA_KEY_DURATION,getDuration());
  if(artBitmap!=null)mb.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART,artBitmap);
  session.setMetadata(mb.build());
 }

 private void updateSessionState(){
  if(session==null)return;
  int st=buffering?PlaybackState.STATE_BUFFERING:(playing?PlaybackState.STATE_PLAYING:PlaybackState.STATE_PAUSED);
  PlaybackState ps=new PlaybackState.Builder()
   .setActions(PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE|PlaybackState.ACTION_PLAY_PAUSE|PlaybackState.ACTION_SEEK_TO|PlaybackState.ACTION_SKIP_TO_NEXT|PlaybackState.ACTION_SKIP_TO_PREVIOUS|PlaybackState.ACTION_STOP)
   .setState(st,getPosition(),playing?playbackSpeed:0f)
   .build();
  session.setPlaybackState(ps);
 }

 private Notification buildNotification(){
  PendingIntent open=PendingIntent.getActivity(this,10,new Intent(this,Main.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE);
  PendingIntent prev=PendingIntent.getService(this,11,new Intent(this,PlaybackService.class).setAction(ACT_PREV),PendingIntent.FLAG_IMMUTABLE);
  PendingIntent tog=PendingIntent.getService(this,12,new Intent(this,PlaybackService.class).setAction(ACT_TOGGLE),PendingIntent.FLAG_IMMUTABLE);
  PendingIntent next=PendingIntent.getService(this,13,new Intent(this,PlaybackService.class).setAction(ACT_NEXT),PendingIntent.FLAG_IMMUTABLE);
  PendingIntent close=PendingIntent.getService(this,14,new Intent(this,PlaybackService.class).setAction(ACT_CLOSE),PendingIntent.FLAG_IMMUTABLE);
  Notification.Builder b=new Notification.Builder(this,CHANNEL_ID)
   .setSmallIcon(android.R.drawable.ic_media_play)
   .setContentTitle(currentTitle.isEmpty()?"LocalClip":currentTitle)
   .setContentText(currentAuthor.isEmpty()?(audioOnlyMode?"Background audio":"Playing"):currentAuthor+(audioOnlyMode?" • Audio":""))
   .setContentIntent(open)
   .setOnlyAlertOnce(true)
   .setOngoing(playing)
   .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_previous,"Prev",prev).build())
   .addAction(new Notification.Action.Builder(playing?android.R.drawable.ic_media_pause:android.R.drawable.ic_media_play,playing?"Pause":"Play",tog).build())
   .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_next,"Next",next).build())
   .addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,"Close",close).build())
   .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0,1,2));
  if(artBitmap!=null)b.setLargeIcon(artBitmap);
  return b.build();
 }

 private void loadArtAsync(long ticket,String url){
  if(!Links.valid(url))return;
  ThumbLoader.get(this).fetch(url,bmp->{
   if(ticket==playSeq&&bmp!=null){
    artBitmap=bmp;
    updateSessionMeta();
    updateNotification();
   }
  });
 }

 private void notifyMeta(){
  Listener l=listener;
  if(l!=null)main.post(()->l.onMetaChanged(currentVideoId,currentTitle,currentAuthor,currentThumb,isLive));
 }
 private void notifyState(){
  Listener l=listener;
  if(l!=null)main.post(()->l.onStateChanged(playing,buffering,prepared));
 }

 public void onDestroy(){
  stopPlayback();
  if(noisyReceiver!=null)try{unregisterReceiver(noisyReceiver);}catch(Exception ignored){}
  if(session!=null){session.setActive(false);session.release();}
  if(proxy!=null)proxy.close();
  instance=null;
  super.onDestroy();
 }
}
