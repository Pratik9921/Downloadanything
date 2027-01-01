package app.localclip.mp4;

import android.animation.ObjectAnimator;
import android.app.*;
import android.content.*;
import android.content.pm.ActivityInfo;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.text.TextUtils;
import android.util.Rational;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.inputmethod.*;
import android.webkit.*;
import android.widget.*;
import java.net.URLEncoder;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.json.*;

/**
 * LocalClip 7.0 — Native YouTube Premium-style dark-theme UI with:
 * - Zero-ad native InnerTube feeds (Home, Music, Subs, Live, Posts, Shorts, More) + disk cache
 * - Hardware-accelerated native player (SurfaceView + PlaybackService) with adaptive HLS/DASH
 * - Background audio (Foreground Service + MediaSession + Notification) & system PiP
 * - Floating mini-player docked above the bottom nav bar
 * - On-demand fresh signed URLs & silent 403 auto-refresh downloader (1080p/4K MP4 & MP3)
 * - Ad-free hybrid WebView for non-YouTube video platforms (zero Open App / popunder banners)
 */
public class Main extends Activity implements PlaybackService.Listener {
 // Exact YouTube Dark Mode palette (kept field names compatible with LibraryPage).
 final int bg=0xff0f0f0f, panel=0xff212121, mint=0xff3ea6ff, ink=0xfff1f1f1, dim=0xffaaaaaa;
 final int ytRed=0xffff0033, chipBg=0xff272727, dockBg=0xff181818, line=0xff272727;

 static final String AD_AND_BANNER_CSS=
  "ytm-promoted-sparkles-web-renderer,ytm-promoted-video-renderer,ytm-companion-ad-renderer,"
  +"ytm-ad-slot-renderer,ytm-in-feed-ad-layout-renderer,ytm-banner-promo-renderer,"
  +"ytm-mealbar-promo-renderer,ytm-statement-banner-renderer,ad-slot-renderer,"
  +"ytm-app-promo-banner-renderer,ytm-mobile-topbar-renderer a[href*='intent:'],"
  +"a[href*='app=desktop'],a[aria-label*='Open App'],button[aria-label*='Open App'],"
  +".open-app-button,.smartbanner,.app-banner,.open-in-app,"
  +"ins.adsbygoogle,iframe[src*=doubleclick],iframe[src*=googlesyndication],"
  +"iframe[src*=exoclick],iframe[src*=propellerads],iframe[src*=adsterra],div[id^=div-gpt-ad],"
  +".ad-banner,.adsbygoogle,.ad-container,.ad-wrapper,.ad-overlay,.video-ads,"
  +"[data-ad-slot],[data-ad-unit],.advertisement,div.Adv,[data-adv-id],"
  +"div[class*='AdvItem'],div[class*='ad-card'],div[class*='direct-ad'],"
  +"div[class*='Sponsored'],div[class*='popunder']{display:none!important}";

 static final String SPA_HOOK_JS="(()=>{if(window.__lcHook)return;window.__lcHook=1;"
  +"let lastUrl='',lastMedia='';"
  +"const stripOpenApp=()=>{try{"
  +"document.querySelectorAll('a,button,div[role=\"button\"]').forEach(el=>{"
  +"const tx=(el.innerText||'').trim().toLowerCase();"
  +"if(tx==='open app'||tx==='open in app'||tx==='open in youtube'||tx==='get the app')el.style.setProperty('display','none','important');"
  +"});}catch(e){}};"
  +"const sendUrl=()=>{try{const u=location.href;if(u&&u!==lastUrl){lastUrl=u;window.LocalClip&&window.LocalClip.onUrl(u);}}catch(e){}};"
  +"const findEmbedYt=()=>{try{"
  +"const frames=document.querySelectorAll('iframe[src]');"
  +"for(const f of frames){const s=f.src||'';const m=s.match(/youtube(?:-nocookie)?\\.com\\/(?:embed|shorts|v)\\/([a-zA-Z0-9_-]{11})/);if(m)return 'https://www.youtube.com/watch?v='+m[1];}"
  +"}catch(e){}return '';};"
  +"const reportMedia=(v,playing)=>{try{"
  +"const src=(v&&(v.currentSrc||v.src))||'';"
  +"const embed=findEmbedYt();"
  +"const target=embed||(src&&/^https:\\/\\//.test(src)&&!/googlevideo\\.com/.test(src)?src:location.href);"
  +"const key=(playing?'P:':'M:')+target;"
  +"if(key!==lastMedia){lastMedia=key;window.LocalClip&&window.LocalClip.onVideo(target,playing?1:0,location.href);}"
  +"}catch(e){}};"
  +"const hookVideos=()=>{try{document.querySelectorAll('video').forEach(v=>{"
  +"if(v.__lcBound)return;v.__lcBound=1;"
  +"v.addEventListener('play',()=>reportMedia(v,true));"
  +"v.addEventListener('playing',()=>reportMedia(v,true));"
  +"v.addEventListener('ended',()=>{window.LocalClip&&window.LocalClip.onMediaPause();});"
  +"if(!v.paused&&v.currentTime>0)reportMedia(v,true);"
  +"});}catch(e){}};"
  +"const cleanAds=()=>{try{"
  +"stripOpenApp();"
  +"document.querySelectorAll('iframe[src]').forEach(f=>{const s=(f.src||'').toLowerCase();"
  +"if(/doubleclick|googlesyndication|exoclick|adsterra|propellerads|clickadu|popads|monetag|parimatch|1xbet|melbet|hilltopads|juicyads/.test(s))f.remove();});"
  +"document.querySelectorAll('div,a').forEach(el=>{"
  +"const st=getComputedStyle(el);if(st.position==='fixed'||st.position==='absolute'){"
  +"const z=parseInt(st.zIndex,10)||0;const op=parseFloat(st.opacity);"
  +"const r=el.getBoundingClientRect();"
  +"if(z>=999&&op<0.15&&r.width>window.innerWidth*0.5&&r.height>window.innerHeight*0.4)el.remove();}"
  +"});}catch(e){}};"
  +"if(!window.__lcNoPop){window.__lcNoPop=1;window.open=function(u){try{if(u&&window.LocalClip)window.LocalClip.openLink(String(u));}catch(e){}return null;};}"
  +"document.addEventListener('click',e=>{try{"
  +"const a=e.target&&e.target.closest?e.target.closest('a[href]'):null;"
  +"if(!a)return;const href=(a.href||'').toLowerCase();"
  +"if(/parimatch|1xbet|melbet|mostbet|dafabet|clickadu|exoclick|adsterra|propellerads|popads|popcash|monetag|onclkds|highperformanceformat|profitablegate|effectivegate/.test(href)){"
  +"e.preventDefault();e.stopPropagation();return;}"
  +"if((a.target==='_blank'||a.target==='_new')&&/^https?:\\/\\//.test(a.href||'')){"
  +"e.preventDefault();e.stopPropagation();window.LocalClip&&window.LocalClip.openLink(a.href);}"
  +"}catch(err){}},true);"
  +"try{new MutationObserver(()=>cleanAds()).observe(document.documentElement,{childList:true,subtree:true});}catch(e){}"
  +"const wrap=fn=>function(){const r=fn.apply(this,arguments);setTimeout(()=>{sendUrl();hookVideos();cleanAds();},70);return r;};"
  +"history.pushState=wrap(history.pushState);history.replaceState=wrap(history.replaceState);"
  +"window.addEventListener('popstate',()=>{sendUrl();hookVideos();cleanAds();});"
  +"window.addEventListener('hashchange',()=>{sendUrl();hookVideos();cleanAds();});"
  +"setInterval(()=>{sendUrl();hookVideos();cleanAds();},650);"
  +"sendUrl();hookVideos();cleanAds();})();";

 // Snaptube-style floating download arrow: appears on the right edge of ANY site
 // as soon as a <video>, a YouTube embed iframe or a media resource is detected.
 static final String MEDIA_ARROW_JS="(()=>{if(window.__lcDl)return;window.__lcDl=1;"
  +"const ytRe=/youtube(?:-nocookie)?\\.com\\/(?:embed|shorts|v)\\/([A-Za-z0-9_-]{11})/;"
  +"const hasMedia=()=>{try{"
  +"for(const v of document.querySelectorAll('video')){const s=v.currentSrc||v.src||'';"
  +"if(s&&s.indexOf('blob:')!==0)return true;if(v.querySelector('source[src]'))return true;}"
  +"for(const f of document.querySelectorAll('iframe[src]')){if(ytRe.test(f.src||''))return true;}"
  +"}catch(e){}"
  +"try{for(const e of performance.getEntriesByType('resource')){const n=e.name||'';"
  +"if(/\\.(mp4|m3u8|webm|mkv)(\\?|$)/i.test(n))return true;}}catch(e){}"
  +"return false;};"
  +"const collect=()=>{const out=[];"
  +"const push=u=>{try{if(!u)return;if(u.indexOf('blob:')===0)return;if(out.indexOf(u)<0)out.push(u);}catch(e){}};"
  +"try{document.querySelectorAll('video').forEach(v=>{push(v.currentSrc);push(v.src);"
  +"v.querySelectorAll('source[src]').forEach(s=>push(s.src));});}catch(e){}"
  +"try{document.querySelectorAll('iframe[src]').forEach(f=>{if(ytRe.test(f.src||''))push(f.src);});}catch(e){}"
  +"try{document.querySelectorAll('a[href]').forEach(a=>{const h=a.href||'';"
  +"if(/\\.(mp4|m3u8|webm)(\\?|#|$)/i.test(h))push(h);});}catch(e){}"
  +"try{performance.getEntriesByType('resource').forEach(e=>{const n=e.name||'';"
  +"if(/\\.(mp4|m3u8|webm|mkv)(\\?|$)/i.test(n))push(n);});}catch(e){}"
  +"return out;};"
  +"const grab=()=>{try{const c=collect();"
  +"if(window.LocalClip&&window.LocalClip.webMedia)window.LocalClip.webMedia(JSON.stringify(c.slice(0,10)),location.href,document.title||'');"
  +"}catch(e){}};"
  +"const add=()=>{try{if(!document.body)return;"
  +"let b=document.getElementById('__lc_dl');"
  +"if(!b){b=document.createElement('div');b.id='__lc_dl';"
  +"b.style.cssText='position:fixed;z-index:2147483646;right:0;top:40%;width:42px;height:42px;border-radius:21px 0 0 21px;background:#ff0033;color:#fff;font:700 19px/42px system-ui,Arial;text-align:center;box-shadow:0 2px 10px rgba(0,0,0,.5);display:none;cursor:pointer;user-select:none;-webkit-tap-highlight-color:transparent';"
  +"b.textContent='⬇';"
  +"b.addEventListener('click',function(ev){ev.preventDefault();ev.stopPropagation();grab();},true);"
  +"document.body.appendChild(b);}"
  +"b.style.display=hasMedia()?'block':'none';"
  +"}catch(e){}};"
  +"setInterval(add,900);add();})();";

 // Service binding
 PlaybackService player;
 boolean bound;
 final ServiceConnection conn=new ServiceConnection(){
  public void onServiceConnected(ComponentName name,IBinder binder){
   player=((PlaybackService.LocalBinder)binder).getService();
   bound=true;
   PlaybackService.listener=Main.this;
   PlaybackService.bgPlayEnabled=store.isBgPlay();
   if(videoSurface!=null)player.setSurface(videoSurface.getHolder());
   syncMiniPlayer();
  }
  public void onServiceDisconnected(ComponentName name){bound=false;player=null;}
 };

 // State
 volatile boolean blocking=true;
 boolean thirdParty, filling, dockVisible, pulseActive, webMode, allowWebYouTube, watchOpen, watchFullscreen, inPip, controlsShown=true;
 int blocked, index, waiting, activeNav, activeChipIdx, savedFeedPos, savedFeedTop;
 long lookupStart, lastElapsedMs, browserTicket;
 String currentCategory="Home", currentQuery="", activeVideoUrl="", activePageUrl="", activeMediaSrc="", lastLoadedUrl="", clipOffer="", lastOfferedClip="";
 boolean descExpanded;

 UserStore store;
 Resolver resolver;
 List<YouTubeApi.FeedItem> feedItems=new ArrayList<>();
 List<YouTubeApi.FeedItem> relatedItems=new ArrayList<>();
 YouTubeApi.FeedItem activeFeedItem;
 YouTubeApi.WatchInfo activeWatchInfo;

 // Views
 LinearLayout root, headerBar, searchRow, navBar, dock, transferBar, miniPlayer;
 HorizontalScrollView chipScroll;
 View navLine, miniProgress;
 FrameLayout stage, webHost, watchOverlay, playerBox;
 ListView feedList;
 FeedAdapter feedAdapter;
 ProgressBar feedSpinner, looking, meter, playerBuf;
 TextView feedEmpty, clipChip, transferText, mp3Text, adBadge, notifDot;
 TextView floatBackBtn, floatMenuBtn;
 EditText url;
 TextView[] chips;
 TextView[] navIcons=new TextView[5], navLabels=new TextView[5];
 LinearLayout[] navItems=new LinearLayout[5];
 Button dockDownload, dockMp3, dockQuality, dockRefresh;
 TextView dockTitle, dockStatus;
 LibraryPage library;
 WebView web;
 View webFullscreen;
 WebChromeClient.CustomViewCallback webFullscreenDone;
 Dialog picker, profileDialog, videoMenuDialog;
 Uri lastVideo, lastAudio;
 HashMap<String,JSONObject> info=new HashMap<>();
 ArrayList<String> found=new ArrayList<>();
 AtomicReference<String> pageHost=new AtomicReference<>("");
 ObjectAnimator pulseAnim;

 // Watch Page Views
 SurfaceView videoSurface;
 LinearLayout playerControls, playerTopBar, playerBottomBar, relatedContainer;
 TextView pPlayBtn, pTimeText, pSpeedBtn, pSeekBadge, wTitle, wMeta, wChName, wChSubs, wSubBtn, wLikeBtn, wDislikeBtn, wBgBtn, wDesc, wCommentHead, wCommentBody;
 ImageView wChAvatar, miniThumb;
 SeekBar pSeek;
 boolean userSeeking;
 TextView miniTitle, miniSub, miniPlayBtn;
 ScrollView watchScroll;

 final Handler ui=new Handler(Looper.getMainLooper());
 final Runnable hideControlsTask=()->{if(player!=null&&player.playing&&!userSeeking)setControlsVisible(false);};

 int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 GradientDrawable box(int color){return box(color,14);}
 GradientDrawable box(int color,int radiusDp){
  GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(radiusDp));return g;
 }
 GradientDrawable pill(int color){return box(color,22);}
 GradientDrawable circle(int color){
  GradientDrawable g=new GradientDrawable();g.setShape(GradientDrawable.OVAL);g.setColor(color);return g;
 }
 TextView label(String s,int size,int color){
  TextView t=new TextView(this);t.setText(s);t.setTextColor(color);t.setTextSize(size);
  t.setPadding(dp(4),dp(4),dp(4),dp(4));return t;
 }
 TextView iconBtn(String icon,int size,int color,View.OnClickListener fn){
  TextView t=new TextView(this);t.setText(icon);t.setTextSize(size);t.setTextColor(color);
  t.setGravity(Gravity.CENTER);t.setOnClickListener(fn);return t;
 }
 void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
 void pop(View v){
  v.animate().cancel();v.setScaleX(0.93f);v.setScaleY(0.93f);
  v.animate().scaleX(1f).scaleY(1f).setDuration(180).setInterpolator(new OvershootInterpolator(1.5f)).start();
 }
 void sheetIn(View sheet){
  sheet.setTranslationY(dp(180));sheet.setAlpha(0f);
  sheet.animate().translationY(0f).alpha(1f).setDuration(230).setInterpolator(new DecelerateInterpolator(1.8f)).start();
 }
 Button actionPill(LinearLayout parent,String text,boolean primary,View.OnClickListener fn){
  Button b=new Button(this);b.setAllCaps(false);b.setText(text);b.setTextSize(13);
  b.setSingleLine();b.setEllipsize(TextUtils.TruncateAt.END);
  b.setTypeface(Typeface.create("sans-serif-medium",0));
  b.setTextColor(primary?0xff0f0f0f:ink);
  b.setBackground(pill(primary?0xffffffff:chipBg));
  b.setPadding(dp(10),0,dp(10),0);
  b.setStateListAnimator(null);
  b.setOnClickListener(v->{pop(v);fn.onClick(v);});
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(38),1);
  lp.setMargins(dp(3),0,dp(3),0);
  parent.addView(b,lp);
  return b;
 }
 TextView watchActionChip(LinearLayout parent,String text,View.OnClickListener fn){
  TextView t=new TextView(this);t.setText(text);t.setTextSize(13);t.setTextColor(ink);
  t.setTypeface(Typeface.create("sans-serif-medium",0));
  t.setBackground(pill(chipBg));t.setPadding(dp(14),dp(8),dp(14),dp(8));
  t.setOnClickListener(v->{pop(v);fn.onClick(v);});
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.rightMargin=dp(8);
  parent.addView(t,lp);
  return t;
 }

 public void onCreate(Bundle state){
  super.onCreate(state);
  getWindow().setStatusBarColor(bg);
  getWindow().setNavigationBarColor(bg);
  store=new UserStore(this);
  blocking=getPreferences(0).getBoolean("block",true);
  PlaybackService.bgPlayEnabled=store.isBgPlay();

  root=new LinearLayout(this);
  root.setOrientation(LinearLayout.VERTICAL);
  root.setBackgroundColor(bg);
  setContentView(root);

  buildHeader();
  buildSearchRow();
  buildCategoryTabs();
  buildStage();
  buildClipboardChip();
  buildMiniPlayer();
  buildDock();
  buildTransferBar();
  buildBottomNav();

  // Start & bind PlaybackService for seamless foreground/background audio
  Intent svc=new Intent(this,PlaybackService.class);
  startService(svc);
  bindService(svc,conn,Context.BIND_AUTO_CREATE);

  // Load ad-filter rules on low-priority thread (uBlock Origin uAssets + EasyList)
  Thread fl=new Thread(()->{
   try(java.io.InputStream in=getAssets().open("domains.txt")){Links.load(in);}catch(Exception ignored){}
   try(java.io.InputStream in=getAssets().open("easylist.txt")){Filters.load(in);}catch(Exception ignored){}
   try(java.io.InputStream in=getAssets().open("ublock.txt")){Filters.loadMore(in);}catch(Exception ignored){}
  });
  fl.setPriority(Thread.MIN_PRIORITY);fl.start();

  // Warm Python fallback quietly
  Resolver.warmAsync(this);

  loadCategory("Home",0);
  if(Intent.ACTION_SEND.equals(getIntent().getAction())){
   CharSequence shared=getIntent().getCharSequenceExtra(Intent.EXTRA_TEXT);
   if(shared!=null)submitInput(shared.toString(),true);
  }
  ui.post(refresh);
 }

 void buildHeader(){
  headerBar=new LinearLayout(this);
  headerBar.setGravity(Gravity.CENTER_VERTICAL);
  headerBar.setPadding(dp(14),dp(4),dp(10),dp(4));
  headerBar.setBackgroundColor(bg);

  LinearLayout brand=new LinearLayout(this);
  brand.setGravity(Gravity.CENTER_VERTICAL);
  TextView playMark=new TextView(this);
  playMark.setText("▶");playMark.setTextColor(0xffffffff);playMark.setTextSize(11);
  playMark.setGravity(Gravity.CENTER);playMark.setPadding(dp(2),0,0,0);
  playMark.setBackground(box(ytRed,6));
  brand.addView(playMark,dp(29),dp(20));
  TextView wm=new TextView(this);
  wm.setText("Premium");wm.setTextColor(ink);wm.setTextSize(19);
  wm.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));
  wm.setPadding(dp(6),0,0,0);
  brand.addView(wm);
  brand.setOnClickListener(v->{pop(v);exitToFeed();loadCategory("Home",0);});
  headerBar.addView(brand,new LinearLayout.LayoutParams(0,-2,1));

  // Bell with notification badge
  FrameLayout bellWrap=new FrameLayout(this);
  TextView bell=iconBtn("🔔",19,ink,v->{pop(v);showNotifications();});
  bellWrap.addView(bell,new FrameLayout.LayoutParams(dp(40),dp(40)));
  notifDot=new TextView(this);notifDot.setText("1");notifDot.setTextColor(0xffffffff);notifDot.setTextSize(9);
  notifDot.setTypeface(Typeface.DEFAULT_BOLD);notifDot.setGravity(Gravity.CENTER);
  notifDot.setBackground(circle(ytRed));
  FrameLayout.LayoutParams ndp=new FrameLayout.LayoutParams(dp(15),dp(15),Gravity.TOP|Gravity.END);
  ndp.setMargins(0,dp(5),dp(5),0);
  bellWrap.addView(notifDot,ndp);
  headerBar.addView(bellWrap,dp(40),dp(40));

  TextView dlBtn=iconBtn("↓",19,ink,v->{pop(v);openLibrary();});
  dlBtn.setTypeface(Typeface.DEFAULT_BOLD);
  headerBar.addView(dlBtn,dp(38),dp(40));

  TextView searchBtn=iconBtn("🔍",19,ink,v->{pop(v);toggleSearch();});
  headerBar.addView(searchBtn,dp(40),dp(40));

  TextView av=new TextView(this);
  av.setText("P");av.setTextColor(0xffffffff);av.setTextSize(13);
  av.setTypeface(Typeface.DEFAULT_BOLD);av.setGravity(Gravity.CENTER);
  av.setBackground(circle(0xffd81b60));
  av.setOnClickListener(v->{pop(v);showProfileSheet();});
  LinearLayout.LayoutParams avp=new LinearLayout.LayoutParams(dp(28),dp(28));avp.leftMargin=dp(6);
  headerBar.addView(av,avp);

  root.addView(headerBar,-1,dp(50));
 }

 void buildSearchRow(){
  searchRow=new LinearLayout(this);
  searchRow.setGravity(Gravity.CENTER_VERTICAL);
  searchRow.setPadding(dp(8),dp(4),dp(10),dp(8));
  searchRow.setBackgroundColor(bg);
  searchRow.setVisibility(View.GONE);

  TextView back=iconBtn("←",22,ink,v->{pop(v);toggleSearch();});
  searchRow.addView(back,dp(40),dp(40));

  LinearLayout sBox=new LinearLayout(this);
  sBox.setGravity(Gravity.CENTER_VERTICAL);
  sBox.setBackground(pill(panel));
  sBox.setPadding(dp(14),0,dp(6),0);
  url=new EditText(this);
  url.setSingleLine();url.setTextSize(14);url.setTextColor(ink);url.setHintTextColor(dim);
  url.setHint("Search YouTube or paste any video link");
  url.setBackground(null);url.setInputType(17);
  url.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
  sBox.addView(url,new LinearLayout.LayoutParams(0,dp(40),1));
  TextView pasteBtn=label("Paste",12,mint);
  pasteBtn.setGravity(Gravity.CENTER);pasteBtn.setPadding(dp(10),0,dp(10),0);
  pasteBtn.setOnClickListener(v->{
   pop(v);
   if(url.length()>0){url.setText("");return;}
   ClipboardManager cm=getSystemService(ClipboardManager.class);
   ClipData cd=cm==null?null:cm.getPrimaryClip();
   if(cd!=null&&cd.getItemCount()>0)submitInput(String.valueOf(cd.getItemAt(0).coerceToText(this)),true);
   else toast("Copy a link first");
  });
  sBox.addView(pasteBtn,-2,dp(38));
  url.setOnEditorActionListener((t,a,e)->{
   if(a==EditorInfo.IME_ACTION_GO||a==EditorInfo.IME_ACTION_SEARCH||a==EditorInfo.IME_ACTION_DONE){
    submitInput(url.getText().toString(),true);return true;
   }
   return false;
  });
  url.addTextChangedListener(new android.text.TextWatcher(){
   public void beforeTextChanged(CharSequence t,int a,int b,int c){}
   public void onTextChanged(CharSequence t,int a,int b,int c){
    pasteBtn.setText(t.length()>0?"×":"Paste");
    if(filling)return;
    String ex=Links.extractUrl(t);
    if(c>1&&Links.valid(ex)&&(!Links.platform(ex).isEmpty()||Links.mp4(ex)))submitInput(ex,true);
   }
   public void afterTextChanged(android.text.Editable t){}
  });
  searchRow.addView(sBox,new LinearLayout.LayoutParams(0,-2,1));
  TextView go=label("Go",13,0xff0f0f0f);
  go.setGravity(Gravity.CENTER);go.setTypeface(Typeface.DEFAULT_BOLD);
  go.setBackground(pill(0xffffffff));go.setPadding(dp(13),0,dp(13),0);
  go.setOnClickListener(v->{pop(v);submitInput(url.getText().toString(),true);});
  LinearLayout.LayoutParams gp=new LinearLayout.LayoutParams(-2,dp(36));gp.leftMargin=dp(6);
  searchRow.addView(go,gp);
  root.addView(searchRow,-1,-2);
 }

 void buildCategoryTabs(){
  chipScroll=new HorizontalScrollView(this);
  chipScroll.setHorizontalScrollBarEnabled(false);
  chipScroll.setBackgroundColor(bg);
  LinearLayout row=new LinearLayout(this);
  row.setGravity(Gravity.CENTER_VERTICAL);
  row.setPadding(dp(12),dp(2),dp(12),dp(8));
  String[] names={"+","Home","Music","Subs","Live","Posts","More"};
  chips=new TextView[names.length];
  for(int i=0;i<names.length;i++){
   final int idx=i;
   TextView ch=new TextView(this);
   ch.setText(names[i]);ch.setTextSize(i==0?17:13);
   ch.setTypeface(Typeface.create("sans-serif-medium",0));
   ch.setPadding(dp(i==0?12:14),dp(6),dp(i==0?12:14),dp(6));
   ch.setOnClickListener(v->{
    pop(v);
    if(idx==0){openSearch(true);}
    else if(idx==6){showMoreCategories();}
    else{
     exitToFeed();
     loadCategory(names[idx],idx);
    }
   });
   LinearLayout.LayoutParams clp=new LinearLayout.LayoutParams(-2,-2);clp.rightMargin=dp(8);
   row.addView(ch,clp);
   chips[i]=ch;
  }
  chipScroll.addView(row);
  root.addView(chipScroll,-1,-2);
  selectChip(1);
 }

 void buildStage(){
  stage=new FrameLayout(this);
  root.addView(stage,new LinearLayout.LayoutParams(-1,0,1));

  // 1) Native Feed (60/120fps ListView + ViewHolder + disk cache)
  FrameLayout feedWrap=new FrameLayout(this);
  feedList=new ListView(this);
  feedList.setDivider(null);
  feedList.setDividerHeight(0);
  feedList.setBackgroundColor(bg);
  feedList.setFastScrollEnabled(false);
  feedList.setScrollingCacheEnabled(false);
  feedAdapter=new FeedAdapter();
  feedList.setAdapter(feedAdapter);
  feedList.setOnItemClickListener((p,v,pos,id)->{
   if(pos>=0&&pos<feedItems.size())openVideo(feedItems.get(pos));
  });
  feedWrap.addView(feedList,new FrameLayout.LayoutParams(-1,-1));

  feedSpinner=new ProgressBar(this);
  feedSpinner.setIndeterminateTintList(ColorStateList.valueOf(ytRed));
  feedSpinner.setVisibility(View.GONE);
  feedWrap.addView(feedSpinner,new FrameLayout.LayoutParams(dp(36),dp(36),Gravity.CENTER));

  feedEmpty=label("",14,dim);
  feedEmpty.setGravity(Gravity.CENTER);
  feedEmpty.setVisibility(View.GONE);
  feedEmpty.setPadding(dp(24),dp(24),dp(24),dp(24));
  feedEmpty.setOnClickListener(v->{if(!currentQuery.isEmpty())runSearch(currentQuery);else loadCategory(currentCategory,activeChipIdx);});
  feedWrap.addView(feedEmpty,new FrameLayout.LayoutParams(-1,-2,Gravity.CENTER));
  stage.addView(feedWrap,new FrameLayout.LayoutParams(-1,-1));

  // 2) Downloads Library
  library=new LibraryPage(this);
  library.setVisibility(View.GONE);
  stage.addView(library,new FrameLayout.LayoutParams(-1,-1));

  // 3) Hybrid Ad-Free WebView (for non-YouTube URLs only!)
  webHost=new FrameLayout(this);
  webHost.setVisibility(View.GONE);
  stage.addView(webHost,new FrameLayout.LayoutParams(-1,-1));

  floatBackBtn=new TextView(this);
  floatBackBtn.setText("‹");floatBackBtn.setTextSize(22);floatBackBtn.setTextColor(0xffffffff);
  floatBackBtn.setGravity(Gravity.CENTER);floatBackBtn.setBackground(circle(0xcc181818));
  floatBackBtn.setVisibility(View.GONE);
  floatBackBtn.setOnClickListener(v->{
   pop(v);
   if(web!=null&&web.canGoBack())web.goBack();
   else exitWebMode();
  });
  FrameLayout.LayoutParams fbp=new FrameLayout.LayoutParams(dp(38),dp(38),Gravity.BOTTOM|Gravity.START);
  fbp.setMargins(dp(12),0,0,dp(12));
  stage.addView(floatBackBtn,fbp);

  floatMenuBtn=new TextView(this);
  floatMenuBtn.setText("↓ ⋮");floatMenuBtn.setTextSize(15);floatMenuBtn.setTextColor(0xffffffff);
  floatMenuBtn.setTypeface(Typeface.DEFAULT_BOLD);
  floatMenuBtn.setGravity(Gravity.CENTER);floatMenuBtn.setPadding(dp(14),0,dp(14),0);
  GradientDrawable fmBg=box(0xe6ff0033,22);fmBg.setStroke(dp(1),0xffffffff);
  floatMenuBtn.setBackground(fmBg);floatMenuBtn.setVisibility(View.GONE);
  floatMenuBtn.setOnClickListener(v->{pop(v);showWebDownloadSheet();});
  FrameLayout.LayoutParams fmp=new FrameLayout.LayoutParams(-2,dp(38),Gravity.BOTTOM|Gravity.END);
  fmp.setMargins(0,0,dp(12),dp(12));
  stage.addView(floatMenuBtn,fmp);

  // 4) Full Native Video Watch Overlay (exact YouTube Premium reference!)
  buildWatchOverlay();
  stage.addView(watchOverlay,new FrameLayout.LayoutParams(-1,-1));
 }

 void buildWatchOverlay(){
  watchOverlay=new FrameLayout(this);
  watchOverlay.setBackgroundColor(bg);
  watchOverlay.setVisibility(View.GONE);
  watchOverlay.setClickable(true);

  LinearLayout col=new LinearLayout(this);
  col.setOrientation(LinearLayout.VERTICAL);
  col.setBackgroundColor(bg);

  // Player Box (16:9)
  int w=getResources().getDisplayMetrics().widthPixels;
  int h169=Math.round(w*9f/16f);
  playerBox=new FrameLayout(this);
  playerBox.setBackgroundColor(0xff000000);

  videoSurface=new SurfaceView(this);
  videoSurface.getHolder().addCallback(new SurfaceHolder.Callback(){
   public void surfaceCreated(SurfaceHolder holder){if(player!=null)player.setSurface(holder);}
   public void surfaceChanged(SurfaceHolder holder,int format,int width,int height){}
   public void surfaceDestroyed(SurfaceHolder holder){if(player!=null)player.clearSurface(holder);}
  });
  playerBox.addView(videoSurface,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));

  // Gesture detector (single-tap toggle controls, double-tap seek ±10s)
  final GestureDetector gd=new GestureDetector(this,new GestureDetector.SimpleOnGestureListener(){
   public boolean onDown(MotionEvent e){return true;}
   public boolean onSingleTapConfirmed(MotionEvent e){
    setControlsVisible(!controlsShown);return true;
   }
   public boolean onDoubleTap(MotionEvent e){
    if(player==null)return true;
    boolean right=e.getX()>(playerBox.getWidth()/2f);
    player.seekBy(right?10000:-10000);
    pSeekBadge.setText(right?"+10s ▸":"◂ -10s");
    pSeekBadge.setVisibility(View.VISIBLE);
    pSeekBadge.setAlpha(1f);
    pSeekBadge.animate().alpha(0f).setDuration(550).withEndAction(()->pSeekBadge.setVisibility(View.GONE)).start();
    return true;
   }
  });
  playerBox.setOnTouchListener((v,ev)->gd.onTouchEvent(ev));

  // Center buffering spinner + double-tap seek badge
  playerBuf=new ProgressBar(this);
  playerBuf.setIndeterminateTintList(ColorStateList.valueOf(0xffffffff));
  playerBuf.setVisibility(View.GONE);
  playerBox.addView(playerBuf,new FrameLayout.LayoutParams(dp(42),dp(42),Gravity.CENTER));

  pSeekBadge=label("",15,0xffffffff);
  pSeekBadge.setTypeface(Typeface.DEFAULT_BOLD);
  pSeekBadge.setBackground(pill(0x99000000));
  pSeekBadge.setPadding(dp(14),dp(6),dp(14),dp(6));
  pSeekBadge.setVisibility(View.GONE);
  playerBox.addView(pSeekBadge,new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER));

  // Overlay Controls Container
  playerControls=new LinearLayout(this);
  playerControls.setOrientation(LinearLayout.VERTICAL);
  playerControls.setBackgroundColor(0x55000000);

  // Top Player Bar: Minimize chevron, PiP, Speed, Settings/Quality
  playerTopBar=new LinearLayout(this);
  playerTopBar.setGravity(Gravity.CENTER_VERTICAL);
  playerTopBar.setPadding(dp(6),dp(4),dp(6),0);
  playerTopBar.addView(iconBtn("⌄",26,0xffffffff,v->{pop(v);collapseToMiniPlayer();}),dp(42),dp(40));
  playerTopBar.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
  TextView pipBtn=iconBtn("⧉",18,0xffffffff,v->{pop(v);enterPip();});
  playerTopBar.addView(pipBtn,dp(40),dp(40));
  pSpeedBtn=label("1×",13,0xffffffff);pSpeedBtn.setGravity(Gravity.CENTER);pSpeedBtn.setTypeface(Typeface.DEFAULT_BOLD);
  pSpeedBtn.setOnClickListener(v->{pop(v);showSpeedPicker();});
  playerTopBar.addView(pSpeedBtn,dp(42),dp(40));
  playerTopBar.addView(iconBtn("⚙",19,0xffffffff,v->{pop(v);showStreamQualityPicker();}),dp(40),dp(40));
  playerControls.addView(playerTopBar,-1,-2);

  // Center Transport: Prev, Play/Pause, Next
  LinearLayout mid=new LinearLayout(this);
  mid.setGravity(Gravity.CENTER);
  mid.addView(iconBtn("⏮",24,0xffffffff,v->{pop(v);if(player!=null)player.seekTo(0);}),dp(56),dp(56));
  pPlayBtn=iconBtn("⏸",32,0xffffffff,v->{pop(v);if(player!=null)player.togglePlay();scheduleHideControls();});
  pPlayBtn.setBackground(circle(0x66000000));
  LinearLayout.LayoutParams ppp=new LinearLayout.LayoutParams(dp(60),dp(60));ppp.setMargins(dp(22),0,dp(22),0);
  mid.addView(pPlayBtn,ppp);
  mid.addView(iconBtn("⏭",24,0xffffffff,v->{pop(v);playNextRelated();}),dp(56),dp(56));
  playerControls.addView(mid,new LinearLayout.LayoutParams(-1,0,1));

  // Bottom Player Bar: time + fullscreen + seekbar
  playerBottomBar=new LinearLayout(this);
  playerBottomBar.setOrientation(LinearLayout.VERTICAL);
  playerBottomBar.setPadding(dp(10),0,dp(6),dp(2));
  LinearLayout timeRow=new LinearLayout(this);
  timeRow.setGravity(Gravity.CENTER_VERTICAL);
  pTimeText=label("0:00 / 0:00",12,0xffffffff);
  timeRow.addView(pTimeText,new LinearLayout.LayoutParams(0,-2,1));
  timeRow.addView(iconBtn("⛶",19,0xffffffff,v->{pop(v);toggleWatchFullscreen();}),dp(38),dp(34));
  playerBottomBar.addView(timeRow,-1,-2);

  pSeek=new SeekBar(this);
  pSeek.setProgressTintList(ColorStateList.valueOf(ytRed));
  pSeek.setThumbTintList(ColorStateList.valueOf(ytRed));
  pSeek.setSecondaryProgressTintList(ColorStateList.valueOf(0x88ffffff));
  pSeek.setProgressBackgroundTintList(ColorStateList.valueOf(0x55ffffff));
  pSeek.setMax(1000);
  pSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onProgressChanged(SeekBar sb,int p,boolean fromUser){
    if(fromUser&&player!=null){
     int dur=player.getDuration();
     if(dur>0)pTimeText.setText(fmtMs((int)(dur*(p/1000.0)))+" / "+fmtMs(dur));
    }
   }
   public void onStartTrackingTouch(SeekBar sb){userSeeking=true;ui.removeCallbacks(hideControlsTask);}
   public void onStopTrackingTouch(SeekBar sb){
    userSeeking=false;
    if(player!=null){
     int dur=player.getDuration();
     if(dur>0)player.seekTo((int)(dur*(sb.getProgress()/1000.0)));
    }
    scheduleHideControls();
   }
  });
  playerBottomBar.addView(pSeek,-1,-2);
  playerControls.addView(playerBottomBar,-1,-2);

  playerBox.addView(playerControls,new FrameLayout.LayoutParams(-1,-1));
  col.addView(playerBox,-1,h169);

  // Scrollable Details (Title, Channel+Subscribe, Action Pills, Comments Preview, Related)
  watchScroll=new ScrollView(this);
  watchScroll.setBackgroundColor(bg);
  LinearLayout infoCol=new LinearLayout(this);
  infoCol.setOrientation(LinearLayout.VERTICAL);
  infoCol.setPadding(dp(14),dp(12),dp(14),dp(28));

  wTitle=new TextView(this);wTitle.setTextSize(17);wTitle.setTextColor(ink);
  wTitle.setTypeface(Typeface.DEFAULT_BOLD);wTitle.setMaxLines(2);wTitle.setEllipsize(TextUtils.TruncateAt.END);
  infoCol.addView(wTitle);

  wMeta=new TextView(this);wMeta.setTextSize(12);wMeta.setTextColor(dim);
  wMeta.setPadding(0,dp(4),0,dp(6));
  wMeta.setOnClickListener(v->{
   descExpanded=!descExpanded;
   wDesc.setVisibility(descExpanded?View.VISIBLE:View.GONE);
  });
  infoCol.addView(wMeta);

  wDesc=new TextView(this);wDesc.setTextSize(12);wDesc.setTextColor(0xffd0d0d0);
  wDesc.setBackground(box(panel,10));wDesc.setPadding(dp(10),dp(8),dp(10),dp(8));
  wDesc.setVisibility(View.GONE);
  infoCol.addView(wDesc);

  // Channel Row + Subscribe Pill
  LinearLayout chRow=new LinearLayout(this);chRow.setGravity(Gravity.CENTER_VERTICAL);
  chRow.setPadding(0,dp(10),0,dp(10));
  wChAvatar=new ImageView(this);wChAvatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
  wChAvatar.setBackground(circle(0xff333333));wChAvatar.setClipToOutline(true);
  chRow.addView(wChAvatar,dp(36),dp(36));
  LinearLayout chCol=new LinearLayout(this);chCol.setOrientation(LinearLayout.VERTICAL);chCol.setPadding(dp(10),0,dp(8),0);
  wChName=new TextView(this);wChName.setTextSize(14);wChName.setTextColor(ink);wChName.setTypeface(Typeface.DEFAULT_BOLD);wChName.setSingleLine();
  wChSubs=new TextView(this);wChSubs.setTextSize(11);wChSubs.setTextColor(dim);wChSubs.setSingleLine();
  chCol.addView(wChName);chCol.addView(wChSubs);
  chRow.addView(chCol,new LinearLayout.LayoutParams(0,-2,1));
  wSubBtn=new TextView(this);wSubBtn.setText("Subscribe");wSubBtn.setTextSize(13);
  wSubBtn.setTypeface(Typeface.DEFAULT_BOLD);wSubBtn.setPadding(dp(16),dp(8),dp(16),dp(8));
  wSubBtn.setOnClickListener(v->{
   pop(v);
   String ch=wChName.getText().toString();
   boolean sub=store.toggleSubscribe(ch,activeFeedItem==null?"":activeFeedItem.channelHandle,activeWatchInfo==null?"":activeWatchInfo.avatarUrl);
   updateSubButton(sub);
   toast(sub?"Subscribed to "+ch:"Unsubscribed");
  });
  chRow.addView(wSubBtn);
  infoCol.addView(chRow);

  // Horizontal Action Pills Bar (Like, Dislike, Share, Download, MP3, Bg Play, More)
  HorizontalScrollView actScroll=new HorizontalScrollView(this);
  actScroll.setHorizontalScrollBarEnabled(false);
  LinearLayout actRow=new LinearLayout(this);actRow.setPadding(0,dp(2),0,dp(10));
  wLikeBtn=watchActionChip(actRow,"👍 Like",v->{
   if(activeFeedItem!=null){store.toggleLike(activeFeedItem.videoId);updateLikeButtons();}
  });
  wDislikeBtn=watchActionChip(actRow,"👎",v->{
   if(activeFeedItem!=null){store.toggleDislike(activeFeedItem.videoId);updateLikeButtons();}
  });
  watchActionChip(actRow,"↗ Share",v->{
   if(activeFeedItem!=null){
    startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,activeFeedItem.videoUrl()),"Share video"));
   }
  });
  TextView dlChip=watchActionChip(actRow,"↓ Download",v->triggerDownloadDock(false));
  dlChip.setBackground(pill(0xffffffff));dlChip.setTextColor(0xff0f0f0f);
  watchActionChip(actRow,"♪ MP3",v->triggerDownloadDock(true));
  wBgBtn=watchActionChip(actRow,"🎧 Bg Play",v->{
   boolean next=!store.isBgPlay();
   store.setBgPlay(next);
   PlaybackService.bgPlayEnabled=next;
   updateBgChip();
   toast(next?"Background audio ON":"Background audio OFF");
  });
  actScroll.addView(actRow);
  infoCol.addView(actScroll,-1,-2);

  // Comments / Video Info Preview Card (matches Screenshot 2!)
  LinearLayout cCard=new LinearLayout(this);cCard.setOrientation(LinearLayout.VERTICAL);
  cCard.setBackground(box(panel,12));cCard.setPadding(dp(12),dp(10),dp(12),dp(10));
  wCommentHead=new TextView(this);wCommentHead.setText("Comments");wCommentHead.setTextSize(13);
  wCommentHead.setTextColor(ink);wCommentHead.setTypeface(Typeface.DEFAULT_BOLD);
  cCard.addView(wCommentHead);
  wCommentBody=new TextView(this);wCommentBody.setText("Ad-free native playback • Tap Download to save HD MP4 or MP3");
  wCommentBody.setTextSize(12);wCommentBody.setTextColor(0xffcccccc);wCommentBody.setPadding(0,dp(4),0,0);
  cCard.addView(wCommentBody);
  LinearLayout.LayoutParams ccp=new LinearLayout.LayoutParams(-1,-2);ccp.bottomMargin=dp(14);
  infoCol.addView(cCard,ccp);

  TextView upNext=label("Trending & Up Next",15,ink);
  upNext.setTypeface(Typeface.DEFAULT_BOLD);upNext.setPadding(0,dp(2),0,dp(8));
  infoCol.addView(upNext);

  relatedContainer=new LinearLayout(this);
  relatedContainer.setOrientation(LinearLayout.VERTICAL);
  infoCol.addView(relatedContainer,-1,-2);

  watchScroll.addView(infoCol,-1,-2);
  col.addView(watchScroll,new LinearLayout.LayoutParams(-1,0,1));

  watchOverlay.addView(col,new FrameLayout.LayoutParams(-1,-1));
 }

 void buildClipboardChip(){
  clipChip=label("",13,ink);
  clipChip.setVisibility(View.GONE);
  clipChip.setBackground(box(0xff263850,10));
  clipChip.setPadding(dp(14),dp(9),dp(14),dp(9));
  LinearLayout.LayoutParams ccp=new LinearLayout.LayoutParams(-1,-2);
  ccp.setMargins(dp(10),dp(4),dp(10),dp(4));
  root.addView(clipChip,ccp);
  clipChip.setOnClickListener(v->{
   pop(v);String link=clipOffer;clipOffer="";clipChip.setVisibility(View.GONE);
   if(!link.isEmpty())submitInput(link,true);
  });
 }

 // Floating PiP-style Mini-Player docked right above the Bottom Nav Bar (matches Reference Screenshot 1!)
 void buildMiniPlayer(){
  miniPlayer=new LinearLayout(this);
  miniPlayer.setOrientation(LinearLayout.VERTICAL);
  miniPlayer.setBackgroundColor(0xff1c1c1c);
  miniPlayer.setVisibility(View.GONE);

  LinearLayout row=new LinearLayout(this);
  row.setGravity(Gravity.CENTER_VERTICAL);
  row.setPadding(dp(6),dp(4),dp(4),dp(4));
  miniThumb=new ImageView(this);
  miniThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
  miniThumb.setBackgroundColor(0xff000000);
  row.addView(miniThumb,dp(96),dp(54));

  LinearLayout mc=new LinearLayout(this);mc.setOrientation(LinearLayout.VERTICAL);
  mc.setPadding(dp(10),0,dp(6),0);
  miniTitle=new TextView(this);miniTitle.setTextSize(13);miniTitle.setTextColor(ink);
  miniTitle.setTypeface(Typeface.create("sans-serif-medium",0));
  miniTitle.setSingleLine();miniTitle.setEllipsize(TextUtils.TruncateAt.END);
  miniSub=new TextView(this);miniSub.setTextSize(11);miniSub.setTextColor(dim);
  miniSub.setSingleLine();miniSub.setEllipsize(TextUtils.TruncateAt.END);
  mc.addView(miniTitle);mc.addView(miniSub);
  row.addView(mc,new LinearLayout.LayoutParams(0,-2,1));

  miniPlayBtn=iconBtn("⏸",20,ink,v->{pop(v);if(player!=null)player.togglePlay();});
  row.addView(miniPlayBtn,dp(40),dp(40));
  row.addView(iconBtn("×",22,dim,v->{pop(v);if(player!=null)player.stopPlayback();miniPlayer.setVisibility(View.GONE);}),dp(38),dp(40));

  miniPlayer.addView(row,-1,-2);
  miniProgress=new View(this);miniProgress.setBackgroundColor(ytRed);
  miniPlayer.addView(miniProgress,0,dp(2));
  miniPlayer.setOnClickListener(v->expandWatchOverlay());
  root.addView(miniPlayer,-1,-2);
 }

 // Bottom Download Sheet / Dock (keeps exact ↓ 1080p, ♪ MP3, quality dropdown, refresh, progress/speed!)
 void buildDock(){
  dock=new LinearLayout(this);
  dock.setOrientation(LinearLayout.VERTICAL);
  dock.setBackgroundColor(dockBg);
  dock.setVisibility(View.GONE);
  View dv=new View(this);dv.setBackgroundColor(line);dock.addView(dv,-1,dp(1));
  looking=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
  looking.setIndeterminate(true);looking.setIndeterminateTintList(ColorStateList.valueOf(ytRed));
  looking.setVisibility(View.GONE);dock.addView(looking,-1,dp(3));

  LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
  body.setPadding(dp(12),dp(6),dp(12),dp(8));
  LinearLayout head=new LinearLayout(this);head.setGravity(Gravity.CENTER_VERTICAL);
  LinearLayout ts=new LinearLayout(this);ts.setOrientation(LinearLayout.VERTICAL);
  dockTitle=new TextView(this);dockTitle.setTextSize(13);dockTitle.setTextColor(ink);
  dockTitle.setTypeface(Typeface.create("sans-serif-medium",0));
  dockTitle.setSingleLine();dockTitle.setEllipsize(TextUtils.TruncateAt.END);
  dockStatus=new TextView(this);dockStatus.setTextSize(11);dockStatus.setTextColor(dim);
  dockStatus.setSingleLine();dockStatus.setEllipsize(TextUtils.TruncateAt.END);
  ts.addView(dockTitle);ts.addView(dockStatus);
  head.addView(ts,new LinearLayout.LayoutParams(0,-2,1));
  head.addView(iconBtn("×",20,dim,v->{pop(v);waiting=0;hideDock();}),dp(34),dp(30));
  body.addView(head,-1,-2);

  LinearLayout acts=new LinearLayout(this);acts.setGravity(Gravity.CENTER_VERTICAL);acts.setPadding(0,dp(6),0,0);
  dockDownload=actionPill(acts,"↓ Download",true,v->requestSave(1));
  ((LinearLayout.LayoutParams)dockDownload.getLayoutParams()).weight=1.7f;
  dockMp3=actionPill(acts,"♪ MP3",false,v->requestSave(2));
  ((LinearLayout.LayoutParams)dockMp3.getLayoutParams()).weight=1.0f;
  dockQuality=actionPill(acts,"Quality ▾",false,v->pick());
  ((LinearLayout.LayoutParams)dockQuality.getLayoutParams()).weight=1.15f;
  dockRefresh=actionPill(acts,"⟳",false,v->rescanCurrent());
  ((LinearLayout.LayoutParams)dockRefresh.getLayoutParams()).weight=0.55f;
  body.addView(acts,-1,-2);
  dock.addView(body,-1,-2);
  root.addView(dock,-1,-2);
 }

 void buildTransferBar(){
  transferBar=new LinearLayout(this);
  transferBar.setOrientation(LinearLayout.VERTICAL);
  transferBar.setBackgroundColor(0xff141414);
  transferBar.setVisibility(View.GONE);
  meter=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
  meter.setProgressTintList(ColorStateList.valueOf(ytRed));
  meter.setProgressBackgroundTintList(ColorStateList.valueOf(0xff333333));
  meter.setIndeterminateTintList(ColorStateList.valueOf(ytRed));
  transferBar.addView(meter,-1,dp(3));
  transferText=new TextView(this);transferText.setTextSize(12);transferText.setTextColor(ink);
  transferText.setSingleLine();transferText.setEllipsize(TextUtils.TruncateAt.END);
  transferText.setPadding(dp(12),dp(6),dp(12),dp(6));
  transferBar.addView(transferText,-1,-2);
  transferBar.setOnClickListener(v->manage());
  mp3Text=new TextView(this);mp3Text.setTextSize(12);mp3Text.setTextColor(mint);
  mp3Text.setPadding(dp(12),dp(2),dp(12),dp(6));mp3Text.setVisibility(View.GONE);
  mp3Text.setOnClickListener(v->{
   if(AudioJob.busy)AudioJob.cancelJob();
   else if(AudioJob.saved!=null)LibraryPage.open(this,AudioJob.saved,"audio/mpeg");
   else AudioJob.status="";
  });
  transferBar.addView(mp3Text,-1,-2);
  root.addView(transferBar,-1,-2);
 }

 // Exact 5-tab YouTube Premium Bottom Nav Bar (Home, Shorts, Create +, Subs, Profile)
 void buildBottomNav(){
  navLine=new View(this);navLine.setBackgroundColor(line);
  root.addView(navLine,-1,dp(1));
  navBar=new LinearLayout(this);navBar.setBackgroundColor(bg);navBar.setGravity(Gravity.CENTER_VERTICAL);
  String[] icons={"⌂","⚡","⊕","▤","P"};
  String[] names={"Home","Shorts","","Subs","Profile"};
  for(int i=0;i<5;i++){
   final int idx=i;
   LinearLayout item=new LinearLayout(this);item.setOrientation(LinearLayout.VERTICAL);item.setGravity(Gravity.CENTER);
   TextView ic=new TextView(this);ic.setText(icons[i]);ic.setGravity(Gravity.CENTER);
   if(i==2){ic.setTextSize(28);ic.setTextColor(ink);}
   else if(i==4){ic.setTextSize(12);ic.setTypeface(Typeface.DEFAULT_BOLD);ic.setTextColor(0xffffffff);ic.setBackground(circle(0xffd81b60));}
   else{ic.setTextSize(19);}
   if(i==4)item.addView(ic,dp(24),dp(24));
   else item.addView(ic);
   TextView lb=new TextView(this);lb.setText(names[i]);lb.setTextSize(10);lb.setGravity(Gravity.CENTER);
   if(names[i].isEmpty())lb.setVisibility(View.GONE);
   else item.addView(lb);
   item.setOnClickListener(v->{
    pop(v);
    if(idx==0){exitToFeed();selectNav(0);loadCategory("Home",1);}
    else if(idx==1){exitToFeed();selectNav(1);loadCategory("Shorts",1);}
    else if(idx==2){showCreateSheet();}
    else if(idx==3){exitToFeed();selectNav(3);loadCategory("Subs",3);}
    else{showProfileSheet();}
   });
   navItems[i]=item;navIcons[i]=ic;navLabels[i]=lb;
   navBar.addView(item,new LinearLayout.LayoutParams(0,dp(54),1));
  }
  root.addView(navBar,-1,-2);
  selectNav(0);
 }

 void selectChip(int idx){
  activeChipIdx=idx;
  for(int i=0;i<chips.length;i++){
   boolean on=(i==idx&&i!=0);
   chips[i].setTextColor(on?0xff0f0f0f:ink);
   chips[i].setBackground(box(on?0xffffffff:chipBg,i==0?18:9));
  }
 }
 void selectNav(int tab){
  activeNav=tab;
  for(int i=0;i<5;i++){
   if(i==2||i==4)continue;
   boolean on=(i==tab);
   navIcons[i].setTextColor(on?0xffffffff:dim);
   navLabels[i].setTextColor(on?0xffffffff:dim);
   navLabels[i].setTypeface(on?Typeface.DEFAULT_BOLD:Typeface.DEFAULT);
  }
 }

 // ── Native InnerTube Feed Loading (instant cache-first!) ──
 void loadCategory(String category,int chipIdx){
  currentCategory=category;currentQuery="";
  selectChip(chipIdx);
  String cacheKey="cat_"+category;
  List<YouTubeApi.FeedItem> cached=YouTubeApi.loadCached(this,cacheKey);
  if(!cached.isEmpty()){
   feedItems=new ArrayList<>(cached);
   feedAdapter.notifyDataSetChanged();
   feedEmpty.setVisibility(View.GONE);
   feedSpinner.setVisibility(View.GONE);
  }else{
   feedSpinner.setVisibility(View.VISIBLE);
   feedEmpty.setVisibility(View.GONE);
  }
  final String snap=category;
  final List<String> subs=store.subscribedNames();
  new Thread(()->{
   List<YouTubeApi.FeedItem> fresh=YouTubeApi.categoryFeed(getApplicationContext(),snap,subs);
   runOnUiThread(()->{
    if(isDestroyed()||!snap.equals(currentCategory)||!currentQuery.isEmpty())return;
    feedSpinner.setVisibility(View.GONE);
    if(!fresh.isEmpty()){
     feedItems=new ArrayList<>(fresh);
     feedAdapter.notifyDataSetChanged();
     feedEmpty.setVisibility(View.GONE);
    }else if(feedItems.isEmpty()){
     feedEmpty.setText("No videos loaded yet. Tap to retry.");
     feedEmpty.setVisibility(View.VISIBLE);
    }
   });
  },"LC-Feed-"+category).start();
 }

 void runSearch(String query){
  currentQuery=query;
  exitToFeed();
  feedSpinner.setVisibility(View.VISIBLE);
  feedEmpty.setVisibility(View.GONE);
  new Thread(()->{
   List<YouTubeApi.FeedItem> res=YouTubeApi.search(query,25);
   runOnUiThread(()->{
    if(isDestroyed()||!query.equals(currentQuery))return;
    feedSpinner.setVisibility(View.GONE);
    feedItems=new ArrayList<>(res);
    feedAdapter.notifyDataSetChanged();
    feedList.setSelection(0);
    if(res.isEmpty()){
     feedEmpty.setText("No results found for \""+query+"\". Tap to retry.");
     feedEmpty.setVisibility(View.VISIBLE);
    }else feedEmpty.setVisibility(View.GONE);
   });
  },"LC-Search").start();
 }

 // ── Native Feed Adapter (ViewHolder recycling for buttery 60/120fps) ──
 final class FeedAdapter extends BaseAdapter {
  public int getCount(){return feedItems.size();}
  public YouTubeApi.FeedItem getItem(int p){return feedItems.get(p);}
  public long getItemId(int p){return p;}
  public View getView(int pos,View old,ViewGroup parent){
   FeedHolder h;
   if(old==null){
    h=new FeedHolder();
    old=h.root;
    old.setTag(h);
   }else{
    h=(FeedHolder)old.getTag();
   }
   h.bind(feedItems.get(pos));
   return old;
  }
 }
 final class FeedHolder {
  final LinearLayout root=new LinearLayout(Main.this);
  final ImageView thumb=new ImageView(Main.this), av=new ImageView(Main.this);
  final TextView dur=new TextView(Main.this), title=new TextView(Main.this), meta=new TextView(Main.this), more=new TextView(Main.this);
  FeedHolder(){
   root.setOrientation(LinearLayout.VERTICAL);
   root.setPadding(0,0,0,dp(16));
   root.setBackgroundColor(bg);
   FrameLayout tw=new FrameLayout(Main.this);
   int h169=Math.round(getResources().getDisplayMetrics().widthPixels*9f/16f);
   thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
   thumb.setBackgroundColor(0xff1a1a1a);
   tw.addView(thumb,new FrameLayout.LayoutParams(-1,h169));
   dur.setTextSize(11);dur.setTextColor(0xffffffff);dur.setTypeface(Typeface.DEFAULT_BOLD);
   dur.setPadding(dp(6),dp(2),dp(6),dp(2));
   FrameLayout.LayoutParams dp2=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.END);
   dp2.setMargins(0,0,dp(8),dp(8));
   tw.addView(dur,dp2);
   root.addView(tw,-1,h169);

   LinearLayout info=new LinearLayout(Main.this);
   info.setGravity(Gravity.TOP);
   info.setPadding(dp(12),dp(10),dp(4),0);
   av.setScaleType(ImageView.ScaleType.CENTER_CROP);
   av.setBackground(circle(0xff2c2c2c));av.setClipToOutline(true);
   info.addView(av,dp(36),dp(36));

   LinearLayout tc=new LinearLayout(Main.this);tc.setOrientation(LinearLayout.VERTICAL);
   tc.setPadding(dp(11),0,dp(4),0);
   title.setTextSize(14.5f);title.setTextColor(ink);title.setTypeface(Typeface.create("sans-serif-medium",0));
   title.setMaxLines(2);title.setEllipsize(TextUtils.TruncateAt.END);
   meta.setTextSize(12);meta.setTextColor(dim);meta.setMaxLines(1);meta.setEllipsize(TextUtils.TruncateAt.END);
   meta.setPadding(0,dp(2),0,0);
   tc.addView(title);tc.addView(meta);
   info.addView(tc,new LinearLayout.LayoutParams(0,-2,1));

   more.setText("⋮");more.setTextSize(18);more.setTextColor(dim);more.setGravity(Gravity.CENTER);
   info.addView(more,dp(36),dp(36));
   root.addView(info,-1,-2);
  }
  void bind(final YouTubeApi.FeedItem it){
   ThumbLoader.get(Main.this).bind(thumb,it.thumbUrl);
   if(!it.avatarUrl.isEmpty())ThumbLoader.get(Main.this).bind(av,it.avatarUrl);
   else{av.setTag("");av.setImageDrawable(null);}
   if(it.isLive){
    dur.setText("((•)) LIVE");dur.setBackground(box(ytRed,4));dur.setVisibility(View.VISIBLE);
   }else if(!it.durationText.isEmpty()){
    dur.setText(it.durationText);dur.setBackground(box(0xcc000000,4));dur.setVisibility(View.VISIBLE);
   }else dur.setVisibility(View.GONE);
   title.setText(it.title);
   meta.setText(it.metaLine());
   more.setOnClickListener(v->{pop(v);showItemQuickMenu(it);});
  }
 }

 // ── Open / Expand / Collapse Native Video Watch Overlay ──
 void openVideo(YouTubeApi.FeedItem item){
  if(item==null||item.videoId.isEmpty())return;
  // Save exact feed scroll state so Back restores seamlessly!
  savedFeedPos=feedList.getFirstVisiblePosition();
  View topChild=feedList.getChildAt(0);
  savedFeedTop=topChild==null?0:topChild.getTop();

  activeFeedItem=item;
  activeWatchInfo=null;
  activeVideoUrl=item.videoUrl();
  descExpanded=false;
  wDesc.setVisibility(View.GONE);
  store.addHistory(item);

  // Fill instant metadata immediately before network replies
  wTitle.setText(item.title);
  wMeta.setText(item.metaLine()+"  more");
  wChName.setText(item.author.isEmpty()?"YouTube Channel":item.author);
  wChSubs.setText(item.channelHandle);
  if(!item.avatarUrl.isEmpty())ThumbLoader.get(this).bind(wChAvatar,item.avatarUrl);
  updateSubButton(store.isSubscribed(item.author));
  updateLikeButtons();
  updateBgChip();
  wCommentHead.setText("Comments");
  wCommentBody.setText("Ad-free native playback • Background audio ready");
  relatedContainer.removeAllViews();

  resetFound();
  hideDock();
  expandWatchOverlay();
  if(player!=null){
   player.loadVideo(item.videoId,item.title,item.author,item.thumbUrl,null);
  }
  fetchWatchMetadataAsync(item.videoId);
 }

 void expandWatchOverlay(){
  watchOpen=true;
  miniPlayer.setVisibility(View.GONE);
  headerBar.setVisibility(View.GONE);
  chipScroll.setVisibility(View.GONE);
  searchRow.setVisibility(View.GONE);
  navLine.setVisibility(View.GONE);
  navBar.setVisibility(View.GONE);
  watchOverlay.setVisibility(View.VISIBLE);
  watchOverlay.setTranslationY(dp(90));watchOverlay.setAlpha(0.6f);
  watchOverlay.animate().translationY(0f).alpha(1f).setDuration(220).setInterpolator(new DecelerateInterpolator(1.6f)).start();
  setControlsVisible(true);
 }

 void collapseToMiniPlayer(){
  if(watchFullscreen)toggleWatchFullscreen();
  watchOpen=false;
  watchOverlay.setVisibility(View.GONE);
  if(!webMode){
   headerBar.setVisibility(View.VISIBLE);
   chipScroll.setVisibility(View.VISIBLE);
   navLine.setVisibility(View.VISIBLE);
   navBar.setVisibility(View.VISIBLE);
   feedList.setSelectionFromTop(savedFeedPos,savedFeedTop);
  }
  syncMiniPlayer();
 }

 void exitToFeed(){
  if(watchOpen)collapseToMiniPlayer();
  if(webMode)exitWebMode();
  library.setVisibility(View.GONE);
  feedList.setVisibility(View.VISIBLE);
  headerBar.setVisibility(View.VISIBLE);
  chipScroll.setVisibility(View.VISIBLE);
  navLine.setVisibility(View.VISIBLE);
  navBar.setVisibility(View.VISIBLE);
  syncMiniPlayer();
 }

 void exitWebMode(){
  webMode=false;
  allowWebYouTube=false;
  webHost.setVisibility(View.GONE);
  floatBackBtn.setVisibility(View.GONE);
  floatMenuBtn.setVisibility(View.GONE);
  hideDock();
  feedList.setVisibility(View.VISIBLE);
  headerBar.setVisibility(View.VISIBLE);
  chipScroll.setVisibility(View.VISIBLE);
  navLine.setVisibility(View.VISIBLE);
  navBar.setVisibility(View.VISIBLE);
  syncMiniPlayer();
 }

 void fetchWatchMetadataAsync(final String vid){
  new Thread(()->{
   YouTubeApi.WatchInfo wi=YouTubeApi.fetchWatchInfo(vid);
   runOnUiThread(()->{
    if(isDestroyed()||activeFeedItem==null||!vid.equals(activeFeedItem.videoId))return;
    activeWatchInfo=wi;
    if(!wi.title.isEmpty())wTitle.setText(wi.title);
    StringBuilder m=new StringBuilder();
    if(!wi.viewsText.isEmpty())m.append(wi.viewsText);
    if(!wi.publishedText.isEmpty()){if(m.length()>0)m.append(" • ");m.append(wi.publishedText);}
    m.append("   more");
    wMeta.setText(m.toString());
    if(!wi.author.isEmpty())wChName.setText(wi.author);
    if(!wi.channelHandle.isEmpty())wChSubs.setText(wi.channelHandle);
    if(!wi.avatarUrl.isEmpty())ThumbLoader.get(this).bind(wChAvatar,wi.avatarUrl);
    if(!wi.description.isEmpty())wDesc.setText(wi.description.length()>600?wi.description.substring(0,600)+"…":wi.description);
    updateSubButton(store.isSubscribed(wChName.getText().toString()));
    relatedItems=wi.related;
    renderRelated();
   });
  },"LC-Next").start();
 }

 void renderRelated(){
  relatedContainer.removeAllViews();
  for(final YouTubeApi.FeedItem it:relatedItems){
   LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.VERTICAL);
   row.setPadding(0,0,0,dp(14));
   FrameLayout tw=new FrameLayout(this);
   int cardH=Math.round((getResources().getDisplayMetrics().widthPixels-dp(28))*9f/16f);
   ImageView th=new ImageView(this);th.setScaleType(ImageView.ScaleType.CENTER_CROP);
   th.setBackground(box(0xff1a1a1a,10));th.setClipToOutline(true);
   ThumbLoader.get(this).bind(th,it.thumbUrl);
   tw.addView(th,new FrameLayout.LayoutParams(-1,cardH));
   if(!it.durationText.isEmpty()){
    TextView d=new TextView(this);d.setText(it.durationText);d.setTextSize(11);d.setTextColor(0xffffffff);
    d.setTypeface(Typeface.DEFAULT_BOLD);d.setBackground(box(it.isLive?ytRed:0xcc000000,4));
    d.setPadding(dp(6),dp(2),dp(6),dp(2));
    FrameLayout.LayoutParams dp2=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.END);
    dp2.setMargins(0,0,dp(8),dp(8));tw.addView(d,dp2);
   }
   row.addView(tw,-1,cardH);
   TextView t=new TextView(this);t.setText(it.title);t.setTextSize(14);t.setTextColor(ink);
   t.setTypeface(Typeface.create("sans-serif-medium",0));t.setMaxLines(2);t.setEllipsize(TextUtils.TruncateAt.END);
   t.setPadding(0,dp(6),0,dp(2));
   row.addView(t);
   TextView m=new TextView(this);m.setText(it.metaLine());m.setTextSize(12);m.setTextColor(dim);m.setSingleLine();
   row.addView(m);
   row.setOnClickListener(v->{pop(v);openVideo(it);});
   relatedContainer.addView(row);
  }
 }

 void playNextRelated(){
  if(!relatedItems.isEmpty())openVideo(relatedItems.get(0));
 }

 void setControlsVisible(boolean show){
  controlsShown=show;
  playerControls.setVisibility(show?View.VISIBLE:View.GONE);
  if(show)scheduleHideControls();
 }
 void scheduleHideControls(){
  ui.removeCallbacks(hideControlsTask);
  ui.postDelayed(hideControlsTask,3200);
 }
 void toggleWatchFullscreen(){
  watchFullscreen=!watchFullscreen;
  if(watchFullscreen){
   setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
   watchScroll.setVisibility(View.GONE);
   playerBox.getLayoutParams().height=ViewGroup.LayoutParams.MATCH_PARENT;
   getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
  }else{
   setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
   watchScroll.setVisibility(View.VISIBLE);
   int w=getResources().getDisplayMetrics().widthPixels;
   playerBox.getLayoutParams().height=Math.round(w*9f/16f);
   getWindow().getDecorView().setSystemUiVisibility(0);
  }
  playerBox.requestLayout();
 }

 void enterPip(){
  if(player==null||!player.playing||Build.VERSION.SDK_INT<26)return;
  try{
   PictureInPictureParams params=new PictureInPictureParams.Builder().setAspectRatio(new Rational(16,9)).build();
   enterPictureInPictureMode(params);
  }catch(Exception ignored){toast("PiP unavailable");}
 }

 public void onPictureInPictureModeChanged(boolean isPip){
  super.onPictureInPictureModeChanged(isPip);
  inPip=isPip;
  if(isPip){
   setControlsVisible(false);
   watchScroll.setVisibility(View.GONE);
   playerBox.getLayoutParams().height=ViewGroup.LayoutParams.MATCH_PARENT;
  }else{
   watchScroll.setVisibility(watchFullscreen?View.GONE:View.VISIBLE);
   if(!watchFullscreen){
    int w=Math.min(getResources().getDisplayMetrics().widthPixels,getResources().getDisplayMetrics().heightPixels);
    playerBox.getLayoutParams().height=Math.round(w*9f/16f);
   }
  }
  playerBox.requestLayout();
 }

 // ── PlaybackService.Listener ──
 public void onMetaChanged(String videoId,String title,String author,String thumb,boolean isLive){
  if(!title.isEmpty())wTitle.setText(title);
  if(!author.isEmpty())wChName.setText(author);
  miniTitle.setText(title.isEmpty()?"Playing":title);
  miniSub.setText(author.isEmpty()?"LocalClip Premium":author);
  if(!thumb.isEmpty())ThumbLoader.get(this).bind(miniThumb,thumb);
  syncMiniPlayer();
 }
 public void onStateChanged(boolean playing,boolean buffering,boolean prepared){
  pPlayBtn.setText(playing?"⏸":"▶");
  miniPlayBtn.setText(playing?"⏸":"▶");
  playerBuf.setVisibility(buffering?View.VISIBLE:View.GONE);
  syncMiniPlayer();
 }
 public void onProgress(int posMs,int durMs,int bufferPct){
  if(!userSeeking&&durMs>0){
   pSeek.setProgress(Math.min(1000,(int)(posMs*1000L/durMs)));
   pSeek.setSecondaryProgress(Math.min(1000,bufferPct*10));
   pTimeText.setText(fmtMs(posMs)+" / "+fmtMs(durMs));
   int fullW=miniPlayer.getWidth();
   if(fullW>0){
    miniProgress.getLayoutParams().width=Math.min(fullW,(int)(fullW*(posMs/(double)durMs)));
    miniProgress.requestLayout();
   }
  }
 }
 public void onVideoSize(int width,int height){}
 public void onStreamsReady(JSONArray items,int selectedIdx){
  if(items==null||items.length()==0)return;
  applyItems(items);
  index=Math.max(0,Math.min(selectedIdx,found.size()-1));
  if(dockVisible)showResult();
 }
 public void onEnded(){playNextRelated();}
 public void onError(String message){toast(message);}

 void syncMiniPlayer(){
  boolean hasMedia=player!=null&&!player.currentVideoId.isEmpty();
  miniPlayer.setVisibility((hasMedia&&!watchOpen&&!inPip)?View.VISIBLE:View.GONE);
 }

 void updateSubButton(boolean sub){
  wSubBtn.setText(sub?"Subscribed":"Subscribe");
  wSubBtn.setTextColor(sub?ink:0xff0f0f0f);
  wSubBtn.setBackground(pill(sub?chipBg:0xffffffff));
 }
 void updateLikeButtons(){
  if(activeFeedItem==null)return;
  boolean l=store.isLiked(activeFeedItem.videoId),d=store.isDisliked(activeFeedItem.videoId);
  wLikeBtn.setBackground(pill(l?0xff3ea6ff:chipBg));wLikeBtn.setTextColor(l?0xff0f0f0f:ink);
  wDislikeBtn.setBackground(pill(d?0xff4a4a4a:chipBg));
 }
 void updateBgChip(){
  boolean on=store.isBgPlay();
  wBgBtn.setText(on?"🎧 Bg ON":"🎧 Bg OFF");
  wBgBtn.setBackground(pill(on?0xff263850:chipBg));
 }

 String fmtMs(int ms){
  long sec=Math.max(0,ms/1000L);
  return FastYouTube.formatDuration(sec).isEmpty()?"0:00":FastYouTube.formatDuration(sec);
 }

 // ── Search / URL Submission ──
 void toggleSearch(){
  if(searchRow.getVisibility()==View.VISIBLE){
   hideKeyboard();
   searchRow.setVisibility(View.GONE);
   if(!watchOpen&&!webMode){headerBar.setVisibility(View.VISIBLE);chipScroll.setVisibility(View.VISIBLE);}
  }else{
   openSearch(false);
  }
 }
 void openSearch(boolean autoPasteHint){
  headerBar.setVisibility(View.GONE);
  searchRow.setVisibility(View.VISIBLE);
  url.requestFocus();
  InputMethodManager imm=getSystemService(InputMethodManager.class);
  if(imm!=null)imm.showSoftInput(url,InputMethodManager.SHOW_IMPLICIT);
  if(autoPasteHint){
   ClipboardManager cm=getSystemService(ClipboardManager.class);
   ClipData cd=cm==null?null:cm.getPrimaryClip();
   if(cd!=null&&cd.getItemCount()>0){
    String ex=Links.extractUrl(cd.getItemAt(0).coerceToText(this));
    if(Links.valid(ex)){filling=true;try{url.setText(ex);url.setSelection(ex.length());}finally{filling=false;}}
   }
  }
 }
 void hideKeyboard(){
  if(url!=null){url.clearFocus();InputMethodManager imm=getSystemService(InputMethodManager.class);if(imm!=null)imm.hideSoftInputFromWindow(url.getWindowToken(),0);}
 }

 void submitInput(String raw,boolean hideBar){
  String text=raw==null?"":raw.trim();
  if(text.isEmpty()){toast("Enter a search or video link");return;}
  if(hideBar){hideKeyboard();searchRow.setVisibility(View.GONE);if(!watchOpen)headerBar.setVisibility(View.VISIBLE);}
  String extracted=Links.extractUrl(text);
  if(extracted.length()>7&&extracted.regionMatches(true,0,"http://",0,7))extracted="https://"+extracted.substring(7);
  if(!extracted.contains("://")&&extracted.contains(".")&&!extracted.contains(" "))extracted="https://"+extracted;
  if(Links.valid(extracted)){
   clipChip.setVisibility(View.GONE);
   String ytId=FastYouTube.videoId(extracted);
   if(ytId!=null){
    openVideo(new YouTubeApi.FeedItem(ytId,"Loading video…","","","","","",FastYouTube.thumbUrl(ytId),"",false,false));
    return;
   }
   openInWeb(extracted);
   return;
  }
  runSearch(text);
 }

 // ── Hybrid Ad-Free WebView (for non-YouTube URLs only!) ──
 void openInWeb(String link){
  initBrowser();
  if(watchOpen)collapseToMiniPlayer();
  library.setVisibility(View.GONE);
  feedList.setVisibility(View.GONE);
  chipScroll.setVisibility(View.GONE);
  webMode=true;
  webHost.setVisibility(View.VISIBLE);
  floatBackBtn.setVisibility(View.VISIBLE);
  floatMenuBtn.setVisibility(View.VISIBLE);
  activeVideoUrl=Links.videoLink(link);
  activePageUrl=link;
  activeMediaSrc="";
  resetFound();
  lastLoadedUrl=link;
  web.loadUrl(link);
 }

 void initBrowser(){
  if(web!=null)return;
  final WebView w=new WebView(this);
  w.setBackgroundColor(bg);
  web=w;
  webHost.addView(w,new FrameLayout.LayoutParams(-1,-1));
  WebSettings s=w.getSettings();
  s.setAllowFileAccess(false);s.setAllowContentAccess(false);
  s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);
  s.setMediaPlaybackRequiresUserGesture(false);
  s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
  s.setSupportMultipleWindows(blocking);
  String ua=s.getUserAgentString();
  if(ua!=null&&ua.contains("; wv"))s.setUserAgentString(ua.replace("; wv",""));
  CookieManager.getInstance().setAcceptThirdPartyCookies(w,thirdParty);
  w.addJavascriptInterface(new Bridge(),"LocalClip");
  w.setWebChromeClient(new WebChromeClient(){
   public Bitmap getDefaultVideoPoster(){Bitmap b=Bitmap.createBitmap(1,1,Bitmap.Config.ARGB_8888);b.eraseColor(bg);return b;}
   public void onShowCustomView(View view,CustomViewCallback cb){
    if(webFullscreen!=null){cb.onCustomViewHidden();return;}
    webFullscreen=view;webFullscreenDone=cb;view.setBackgroundColor(0xff000000);
    ((ViewGroup)getWindow().getDecorView()).addView(view,new ViewGroup.LayoutParams(-1,-1));
    getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
   }
   public void onHideCustomView(){exitWebFullscreen();}
   public boolean onCreateWindow(WebView v,boolean dialog,boolean gesture,Message m){
    if(!gesture){if(blocking){blocked++;updateAdBadge();}return false;}
    final WebView temp=new WebView(Main.this);
    temp.setWebViewClient(new WebViewClient(){
     boolean handled;
     void open(String target){
      if(handled||target==null)return;handled=true;
      String next=target.startsWith("http://")?"https://"+target.substring(7):target;
      if(!allowNewWindowUrl(next)){blocked++;updateAdBadge();temp.destroy();return;}
      String ytId=FastYouTube.videoId(next);
      if(ytId!=null){openVideo(new YouTubeApi.FeedItem(ytId,"Loading video…","","","","","",FastYouTube.thumbUrl(ytId),"",false,false));}
      else if(Links.valid(next)&&web!=null){lastLoadedUrl=next;web.loadUrl(next);}
      temp.destroy();
     }
     public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest r){open(r.getUrl()==null?null:r.getUrl().toString());return true;}
     public void onPageStarted(WebView view,String url,Bitmap icon){open(url);}
    });
    ((WebView.WebViewTransport)m.obj).setWebView(temp);m.sendToTarget();return true;
   }
  });
  w.setWebViewClient(new WebViewClient(){
   public void onPageStarted(WebView view,String link,Bitmap icon){
    pageHost.set(Links.host(link));
    if(Links.valid(link)&&!link.equals(activePageUrl))activeMediaSrc="";
    view.evaluateJavascript(SPA_HOOK_JS,null);
    view.evaluateJavascript(MEDIA_ARROW_JS,null);
   }
   public void onPageFinished(WebView view,String link){
    pageHost.set(Links.host(link));
    view.evaluateJavascript(SPA_HOOK_JS,null);
    view.evaluateJavascript(MEDIA_ARROW_JS,null);
    if(blocking){
     injectCss(view,AD_AND_BANNER_CSS,"__lc_ad_css");
     if(!Filters.css.isEmpty())injectCss(view,Filters.css,"__lc_el_css");
     String site=Filters.siteCss(Links.host(link));
     if(!site.isEmpty())injectCss(view,site,"__lc_site_css");
    }
   }
   public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest r){
    Uri u=r.getUrl();String raw=u==null?"":u.toString();
    String h=u==null?null:u.getHost(),p=u==null?null:u.getPath();
    if(blocking&&(Links.ad(h,p)||(!r.hasGesture()&&Filters.blocked(h,p,pageHost.get())))){blocked++;updateAdBadge();return true;}
    if(raw.startsWith("http://")&&r.isForMainFrame()){
     String up="https://"+raw.substring(7);if(Links.valid(up))view.loadUrl(up);return true;
    }
    String ytId=FastYouTube.videoId(raw);
    if(ytId!=null&&r.isForMainFrame()&&!allowWebYouTube){
     openVideo(new YouTubeApi.FeedItem(ytId,"Loading video…","","","","","",FastYouTube.thumbUrl(ytId),"",false,false));
     return true;
    }
    return !Links.valid(raw);
   }
   public WebResourceResponse shouldInterceptRequest(WebView view,WebResourceRequest r){
    Uri u=r.getUrl();
    if(blocking&&u!=null){
     String h=u.getHost(),p=u.getPath();
     if(Links.ad(h,p)||(!r.isForMainFrame()&&Filters.blocked(h,p,pageHost.get()))){
      runOnUiThread(()->{blocked++;updateAdBadge();});
      return new WebResourceResponse("text/plain","UTF-8",new java.io.ByteArrayInputStream(new byte[0]));
     }
    }
    return null;
   }
  });
 }

 void injectCss(WebView view,String css,String id){
  view.evaluateJavascript("(()=>{if(document.getElementById("+JSONObject.quote(id)+"))return;let s=document.createElement('style');s.id="+JSONObject.quote(id)+";s.textContent="+JSONObject.quote(css)+";(document.head||document.documentElement).appendChild(s);})()",null);
 }

 boolean allowNewWindowUrl(String next){
  if(!blocking)return true;
  Uri u=Uri.parse(next);
  String h=u.getHost(),p=u.getPath(),cur=pageHost.get();
  if(Links.ad(h,p)||Filters.blocked(h,p,cur))return false;
  if(cur!=null&&!cur.isEmpty()&&!Links.isSearchHost(cur)){
   String target=Links.host(next);
   boolean same=Links.is(target,cur)||Links.is(cur,target);
   if(!same&&Links.platform(next).isEmpty())return false;
  }
  return true;
 }

 final class Bridge {
  @JavascriptInterface public void onUrl(final String u){runOnUiThread(()->{if(!isDestroyed()&&Links.valid(u))activePageUrl=u;});}
  @JavascriptInterface public void onVideo(final String target,final int playing,final String pageUrl){
   runOnUiThread(()->{
    if(isDestroyed())return;
    if(pageUrl!=null&&Links.valid(pageUrl))activePageUrl=pageUrl;
    if(target!=null&&Links.valid(target)){
     String ytId=FastYouTube.videoId(target);
     if(ytId!=null)activeVideoUrl="https://www.youtube.com/watch?v="+ytId;
     else if(Links.mp4(target)||Links.hls(target)){activeMediaSrc=target;activeVideoUrl=activePageUrl;}
     else activeVideoUrl=Links.videoLink(target);
    }
   });
  }
  @JavascriptInterface public void onMediaPause(){}
  @JavascriptInterface public void webMedia(final String urlsJson,final String pageUrl,final String title){
   runOnUiThread(()->{if(!isDestroyed())onWebMedia(urlsJson,pageUrl,title);});
  }
  @JavascriptInterface public void openLink(final String href){
   runOnUiThread(()->{
    if(isDestroyed()||href==null)return;
    String next=href.startsWith("http://")?"https://"+href.substring(7):href;
    if(!Links.valid(next)||web==null)return;
    if(!allowNewWindowUrl(next)){blocked++;updateAdBadge();return;}
    String ytId=FastYouTube.videoId(next);
    if(ytId!=null)openVideo(new YouTubeApi.FeedItem(ytId,"Loading video…","","","","","",FastYouTube.thumbUrl(ytId),"",false,false));
    else{lastLoadedUrl=next;web.loadUrl(next);}
   });
  }
 }

 // ── On-Demand Download & Fresh Signed URL Extraction ──
 void triggerDownloadDock(boolean mp3){
  if(activeFeedItem==null&&activeVideoUrl.isEmpty()){toast("Open a video first");return;}
  String targetUrl=activeFeedItem!=null?activeFeedItem.videoUrl():activeVideoUrl;
  String plat=Links.platform(targetUrl);
  // Always ensure fresh links right when user taps Download/MP3!
  if(found.isEmpty()||isCurrentItemStale()){
   beginFetch(targetUrl,plat.isEmpty()?"Website":plat,true);
   waiting=mp3?2:1;
  }else{
   showDock();showResult();
   if(mp3)requestSave(2);
  }
 }

 boolean isCurrentItemStale(){
  if(found.isEmpty())return true;
  JSONObject o=info.get(found.get(index));
  if(o==null)return true;
  long at=o.optLong("resolvedAt",0);
  return at<=0||(System.currentTimeMillis()-at)>60_000L;
 }

 void showWebDownloadSheet(){
  String target=activeVideoUrl.isEmpty()?activePageUrl:activeVideoUrl;
  String plat=Links.platform(target);
  beginFetch(target,plat.isEmpty()?"Website":plat,false);
 }

 void rescanCurrent(){
  if(activeVideoUrl.isEmpty()){toast("Open a video first");return;}
  String plat=Links.platform(activeVideoUrl);
  beginFetch(activeVideoUrl,plat.isEmpty()?"Website":plat,true);
 }

 void resetFound(){
  if(picker!=null)picker.dismiss();
  info.clear();found.clear();index=0;lastElapsedMs=0;
 }
 void cancelFetch(){
  if(resolver!=null){resolver.stop();resolver=null;}
  looking.setVisibility(View.GONE);stopPulse();
 }
 void showDock(){
  if(dockVisible)return;dockVisible=true;dock.setVisibility(View.VISIBLE);
  dock.animate().cancel();dock.setTranslationY(dp(72));dock.setAlpha(0f);
  dock.animate().translationY(0f).alpha(1f).setDuration(220).setInterpolator(new DecelerateInterpolator(1.6f)).start();
 }
 void hideDock(){
  if(!dockVisible&&dock.getVisibility()==View.GONE)return;
  dockVisible=false;stopPulse();
  dock.animate().cancel();dock.animate().translationY(dp(64)).alpha(0f).setDuration(160).withEndAction(()->{if(!dockVisible)dock.setVisibility(View.GONE);}).start();
 }
 void startPulse(){
  if(pulseActive)return;pulseActive=true;
  pulseAnim=ObjectAnimator.ofFloat(dockDownload,"alpha",1f,0.58f);
  pulseAnim.setDuration(550);pulseAnim.setRepeatMode(ObjectAnimator.REVERSE);pulseAnim.setRepeatCount(ObjectAnimator.INFINITE);pulseAnim.start();
 }
 void stopPulse(){
  pulseActive=false;if(pulseAnim!=null){pulseAnim.cancel();pulseAnim=null;}
  if(dockDownload!=null)dockDownload.setAlpha(1f);
 }

 void beginFetch(String input,String platform,boolean fresh){
  cancelFetch();resetFound();activeVideoUrl=input;waiting=0;
  dockTitle.setText("Generating fresh link…");
  dockStatus.setText("Fetching all playable qualities…");
  dockDownload.setText("Preparing…");
  dockQuality.setText("Auto ▾");dockQuality.setEnabled(false);
  showDock();startPulse();

  String ytId="YouTube".equals(platform)?FastYouTube.videoId(input):null;
  Resolver task=new Resolver();resolver=task;
  lookupStart=SystemClock.elapsedRealtime();looking.setVisibility(View.VISIBLE);
  final String mediaSnap=activeMediaSrc, pageSnap=activePageUrl;

  new Thread(()->{
   JSONArray results=null, fastFallback=null;
   if(ytId!=null){
    try{
     JSONArray fast=new FastYouTube().resolve(input,()->task.stopped);
     if(fast!=null&&fast.length()>0){
      fastFallback=fast;
      if(fast.length()>=2&&FastYouTube.maxQuality(fast)>=720){results=fast;Resolver.remember(input,fast);}
     }
    }catch(Exception ignored){}
   }
   if((results==null||results.length()==0)&&!task.stopped){
    try{
     JSONArray full=task.find(getApplicationContext(),input,fresh);
     if(full!=null&&full.length()>0)results=full;
    }catch(Exception ignored){}
   }
   if((results==null||results.length()==0)&&fastFallback!=null&&fastFallback.length()>0){
    results=fastFallback;Resolver.remember(input,fastFallback);
   }
   if((results==null||results.length()==0)&&!task.stopped&&ytId==null&&Links.valid(mediaSnap)){
    try{
     boolean isHls=Links.hls(mediaSnap);
     JSONObject hdr=new JSONObject();
     if(Links.valid(pageSnap)){hdr.put("Referer",pageSnap);String h=Links.host(pageSnap);if(!h.isEmpty())hdr.put("Origin","https://"+h);}
     JSONObject entry=new JSONObject().put("url",mediaSnap).put("label",isHls?"HLS":"MP4").put("title",Links.host(pageSnap)+" video").put("sourceUrl",input).put("resolvedAt",System.currentTimeMillis()).put("headers",hdr);
     if(isHls)entry.put("hls",true).put("verify",true);
     results=new JSONArray().put(entry);
    }catch(JSONException ignored){}
   }
   final JSONArray items=results;
   final long elapsed=SystemClock.elapsedRealtime()-lookupStart;
   runOnUiThread(()->{
    if(resolver!=task||isDestroyed())return;
    resolver=null;looking.setVisibility(View.GONE);stopPulse();lastElapsedMs=elapsed;
    applyItems(items);
    int choice=waiting;waiting=0;
    if(!found.isEmpty()){showResult();pop(dockDownload);if(choice!=0)saveChoice(choice);}
    else{
     dockTitle.setText("Tap ⟳ to retry");
     dockStatus.setText(FastYouTube.lastReason.isEmpty()?"No playable stream found":FastYouTube.lastReason);
     dockDownload.setText("Retry");
    }
   });
  },"LC-Fetch").start();
 }

 void applyItems(JSONArray items){
  if(items==null)return;
  for(int j=0;j<items.length();j++){
   JSONObject item=items.optJSONObject(j);if(item==null)continue;
   String link=item.optString("url");if(!Links.valid(link))continue;
   if((!blocking||!Links.ad(Links.host(link),Uri.parse(link).getPath()))&&!found.contains(link)&&found.size()<40){
    info.put(link,item);found.add(link);
   }
  }
 }

 /**
  * Snaptube-style floating arrow result: the injected page script hands us the media URLs it
  * found on the current page. No YouTube lookup is needed — the URLs go straight to the dock.
  */
 void onWebMedia(String urlsJson,String pageUrl,String title){
  if(pageUrl!=null&&Links.valid(pageUrl))activePageUrl=pageUrl;
  JSONArray arr;
  try{arr=new JSONArray(urlsJson==null?"[]":urlsJson);}catch(Exception e){arr=new JSONArray();}
  List<String> urls=new ArrayList<>();
  for(int i=0;i<arr.length()&&urls.size()<12;i++){
   String u=arr.optString(i,"");
   if(!Links.valid(u)||urls.contains(u))continue;
   if(blocking&&Links.ad(Links.host(u),Uri.parse(u).getPath()))continue;
   urls.add(u);
  }
  if(urls.isEmpty()){toast("No downloadable video found on this page");return;}
  for(String u:urls){
   String ytId=FastYouTube.videoId(u);
   if(ytId!=null){openVideo(new YouTubeApi.FeedItem(ytId,"Loading video…","","","","","",FastYouTube.thumbUrl(ytId),"",false,false));return;}
  }
  resetFound();
  activeMediaSrc=urls.get(0);
  activeVideoUrl=Links.valid(activePageUrl)?activePageUrl:urls.get(0);
  String t=(title==null||title.trim().isEmpty())?"Video":title.trim();
  if(t.length()>90)t=t.substring(0,90);
  for(String u:urls){
   try{
    boolean isHls=Links.hls(u);
    JSONObject hdr=new JSONObject();
    if(Links.valid(activePageUrl)){
     hdr.put("Referer",activePageUrl);
     String h=Links.host(activePageUrl);
     if(!h.isEmpty())hdr.put("Origin","https://"+h);
    }
    JSONObject e=new JSONObject().put("url",u).put("label",isHls?"HLS":"MP4").put("title",t)
     // resolvedAt in the future keeps VideoJob from "refreshing" a page-scraped URL it cannot resolve.
     .put("sourceUrl",activeVideoUrl).put("resolvedAt",System.currentTimeMillis()+3600_000L).put("headers",hdr);
    if(isHls)e.put("hls",true);
    info.put(u,e);found.add(u);
   }catch(Exception ignored){}
  }
  index=0;
  if(found.isEmpty()){toast("No downloadable video found on this page");return;}
  showDock();showResult();
 }

 String qualityLabel(int n){
  JSONObject x=info.get(found.get(n));if(x==null)return "Original";
  int q=x.optInt("quality");
  return q==0?(x.optBoolean("isLive")?"LIVE":"Original"):q+"p"+(q>=4320?" 8K":q>=2160?" 4K":q>=1440?" QHD":q>=1080?" HD":q>=720?" HD":"");
 }
 String shortQuality(int n){
  JSONObject x=info.get(found.get(n));if(x==null)return "MP4";
  int q=x.optInt("quality");return q==0?(x.optBoolean("hls")?"HLS":"MP4"):q+"p";
 }
 String specs(int n){
  JSONObject x=info.get(found.get(n));if(x==null)return Links.host(found.get(n));
  int w=x.optInt("width"),h=x.optInt("height");long bytes=x.optLong("size");
  boolean approx=x.optBoolean("sizeApprox",false);
  return (w>0&&h>0?w+"×"+h+" • ":"")+(x.optBoolean("hls")?"HLS→MP4":"MP4")+(bytes>0?" • "+(approx?"~":"")+android.text.format.Formatter.formatShortFileSize(this,bytes):"");
 }
 void showResult(){
  if(found.isEmpty())return;
  JSONObject obj=info.get(found.get(index));
  String title=obj==null?"Ready to save":obj.optString("title","Ready to save");
  String author=obj==null?"":obj.optString("author","");
  String dur=obj==null?"":FastYouTube.formatDuration(obj.optLong("duration",0));
  String speed=lastElapsedMs>0?String.format(Locale.US," • %.1fs",lastElapsedMs/1000.0):"";
  dockTitle.setText(title);
  dockStatus.setText(specs(index)+(author.isEmpty()?"":" • "+author)+(dur.isEmpty()?"":" • "+dur)+speed);
  dockDownload.setText("↓ "+shortQuality(index));
  dockQuality.setText(shortQuality(index)+(found.size()>1?" ▾":""));
  dockQuality.setEnabled(found.size()>1);
 }

 void requestSave(int type){
  if(type==1&&VideoJob.active!=null){manage();return;}
  if(type==2&&AudioJob.busy){toast("MP3 conversion already running");return;}
  if(!found.isEmpty()){waiting=0;saveChoice(type);return;}
  if(resolver!=null){waiting=(waiting==type)?0:type;return;}
  rescanCurrent();waiting=type;
 }
 void saveChoice(int type){
  if(type==1){download();return;}
  if(type!=2||found.isEmpty())return;
  String link=found.get(index);JSONObject obj=info.get(link);
  boolean dedicated=obj!=null&&Links.valid(obj.optString("sound"));
  JSONObject h=obj==null?null:obj.optJSONObject(dedicated?"soundHeaders":"headers");
  if(dedicated)link=obj.optString("sound");
  String sourceUrl=obj==null?activeVideoUrl:obj.optString("sourceUrl",activeVideoUrl);
  String title=obj==null?"LocalClip":obj.optString("title","LocalClip");
  audio(Uri.parse(link),h==null?"{}":h.toString(),dedicated,!dedicated&&obj!=null&&obj.optBoolean("hls"),sourceUrl,title);
 }
 void askNotifPerm(){
  if(Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=0&&!getPreferences(0).getBoolean("asked",false)){
   getPreferences(0).edit().putBoolean("asked",true).apply();
   requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},9);
  }
 }
 void download(){
  if(VideoJob.active!=null){manage();return;}
  try{
   askNotifPerm();
   String link=found.get(index);JSONObject item=info.get(link);
   if(item==null)item=new JSONObject().put("url",link);
   if(!item.has("sourceUrl")&&Links.valid(activeVideoUrl))item.put("sourceUrl",activeVideoUrl);
   startForegroundService(new Intent(this,VideoJob.class).putExtra("item",item.toString()));
   toast("Downloading "+shortQuality(index)+"…");
  }catch(Exception e){toast("Could not start download");}
 }
 void audio(Uri u,String h,boolean dedicated,boolean hls,String sourceUrl,String title){
  if(AudioJob.busy){toast("One conversion already running");return;}
  askNotifPerm();
  try{
   startForegroundService(new Intent(this,AudioJob.class).setData(u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    .putExtra("headers",h).putExtra("dedicated",dedicated||hls).putExtra("hls",hls)
    .putExtra("sourceUrl",sourceUrl==null?"":sourceUrl).putExtra("title",title==null?"LocalClip":title));
   toast("Downloading & converting MP3…");
  }catch(Exception e){toast("Could not start MP3");}
 }

 void pick(){
  if(found.isEmpty())return;
  Dialog d=new Dialog(this);picker=d;d.requestWindowFeature(Window.FEATURE_NO_TITLE);
  LinearLayout sheet=new LinearLayout(this);sheet.setOrientation(LinearLayout.VERTICAL);
  sheet.setPadding(dp(16),dp(10),dp(16),dp(18));sheet.setBackground(box(panel,20));
  sheet.addView(handleBar());
  TextView title=label("Download quality",18,ink);title.setTypeface(Typeface.DEFAULT_BOLD);sheet.addView(title);
  sheet.addView(label("Fresh signed URL generated automatically on download",12,dim));
  ScrollView sc=new ScrollView(this);LinearLayout opts=new LinearLayout(this);opts.setOrientation(LinearLayout.VERTICAL);sc.addView(opts);
  for(int n=0;n<found.size();n++){
   final int sel=n;boolean active=(n==index);
   LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(12),dp(10),dp(12),dp(10));
   GradientDrawable rb=box(active?0xff323232:0xff181818,12);if(active)rb.setStroke(dp(1),0xffffffff);row.setBackground(rb);
   LinearLayout c=new LinearLayout(this);c.setOrientation(LinearLayout.VERTICAL);
   TextView q=label(qualityLabel(n),15,active?0xffffffff:ink);q.setTypeface(Typeface.DEFAULT_BOLD);c.addView(q);
   c.addView(label(specs(n),12,dim));
   row.addView(c,new LinearLayout.LayoutParams(0,-2,1));
   row.addView(label(active?"✓":"○",17,active?0xffffffff:dim));
   row.setOnClickListener(v->{index=sel;showResult();d.dismiss();});
   LinearLayout.LayoutParams rlp=new LinearLayout.LayoutParams(-1,-2);rlp.topMargin=dp(7);opts.addView(row,rlp);
  }
  sheet.addView(sc,new LinearLayout.LayoutParams(-1,Math.min(dp(found.size()*72),getResources().getDisplayMetrics().heightPixels/2)));
  showBottomSheet(d,sheet);
 }

 void showStreamQualityPicker(){
  if(player==null||player.streams==null||player.streams.length()==0){toast("Still loading qualities…");return;}
  Dialog d=new Dialog(this);d.requestWindowFeature(Window.FEATURE_NO_TITLE);
  LinearLayout sheet=new LinearLayout(this);sheet.setOrientation(LinearLayout.VERTICAL);
  sheet.setPadding(dp(16),dp(10),dp(16),dp(18));sheet.setBackground(box(panel,20));
  sheet.addView(handleBar());
  TextView t=label("Playback quality",18,ink);t.setTypeface(Typeface.DEFAULT_BOLD);sheet.addView(t);
  ScrollView sc=new ScrollView(this);LinearLayout opts=new LinearLayout(this);opts.setOrientation(LinearLayout.VERTICAL);sc.addView(opts);
  for(int i=0;i<player.streams.length();i++){
   final int sel=i;JSONObject o=player.streams.optJSONObject(i);if(o==null)continue;
   boolean act=(i==player.selectedIdx);
   String name=o.optInt("quality",0)>0?o.optInt("quality")+"p":o.optString("label","Auto");
   LinearLayout row=sheetRow(act?"✓":"○",name,o.optInt("width")+"×"+o.optInt("height")+(o.optBoolean("hls")?" • Adaptive HLS":""),v->{d.dismiss();player.switchQuality(sel);});
   opts.addView(row);
  }
  sheet.addView(sc,new LinearLayout.LayoutParams(-1,Math.min(dp(player.streams.length()*62),getResources().getDisplayMetrics().heightPixels/2)));
  showBottomSheet(d,sheet);
 }

 void showSpeedPicker(){
  float[] speeds={0.5f,0.75f,1.0f,1.25f,1.5f,2.0f};
  String[] names={"0.5×","0.75×","Normal (1×)","1.25×","1.5×","2×"};
  new AlertDialog.Builder(this).setTitle("Playback speed").setItems(names,(d,w)->{
   if(player!=null)player.setSpeed(speeds[w]);
   pSpeedBtn.setText(speeds[w]==1.0f?"1×":speeds[w]+"×");
  }).show();
 }

 void showMoreCategories(){
  String[] cats={"Trending","Gaming","Tech","Movies","Shorts"};
  new AlertDialog.Builder(this).setTitle("Explore categories").setItems(cats,(d,w)->{
   exitToFeed();loadCategory("Trending".equals(cats[w])?"Posts":cats[w],6);
  }).show();
 }

 void showCreateSheet(){
  Dialog d=new Dialog(this);d.requestWindowFeature(Window.FEATURE_NO_TITLE);
  LinearLayout sheet=new LinearLayout(this);sheet.setOrientation(LinearLayout.VERTICAL);
  sheet.setPadding(dp(16),dp(10),dp(16),dp(20));sheet.setBackground(box(panel,22));
  sheet.addView(handleBar());
  sheet.addView(sheetRow("🔗","Paste video link","YouTube, Instagram, X, Facebook, Reddit & more",v->{d.dismiss();openSearch(true);}));
  sheet.addView(sheetRow("♪","Video file → MP3","Convert any local video on your phone",v->{d.dismiss();openFileMp3();}));
  sheet.addView(sheetRow("↓","Downloads library","Saved MP4 videos & MP3 songs",v->{d.dismiss();openLibrary();}));
  sheet.addView(sheetRow("✦","WhatsApp status saver","Save videos & photos from WhatsApp",v->{d.dismiss();LocalMedia.menu(this);}));
  showBottomSheet(d,sheet);
 }

 void showItemQuickMenu(YouTubeApi.FeedItem it){
  Dialog d=new Dialog(this);videoMenuDialog=d;d.requestWindowFeature(Window.FEATURE_NO_TITLE);
  LinearLayout sheet=new LinearLayout(this);sheet.setOrientation(LinearLayout.VERTICAL);
  sheet.setPadding(dp(16),dp(10),dp(16),dp(20));sheet.setBackground(box(panel,22));
  sheet.addView(handleBar());
  TextView t=label(it.title,15,ink);t.setTypeface(Typeface.DEFAULT_BOLD);t.setMaxLines(2);sheet.addView(t);
  sheet.addView(sheetRow("▶","Play ad-free","Hardware player + background audio",v->{d.dismiss();openVideo(it);}));
  sheet.addView(sheetRow("↓","Download video","Generate fresh 1080p/4K link now",v->{d.dismiss();activeFeedItem=it;activeVideoUrl=it.videoUrl();beginFetch(it.videoUrl(),"YouTube",true);}));
  sheet.addView(sheetRow("♪","Download MP3","Audio-only extract",v->{d.dismiss();activeFeedItem=it;activeVideoUrl=it.videoUrl();beginFetch(it.videoUrl(),"YouTube",true);waiting=2;}));
  sheet.addView(sheetRow("↗","Share","Send link to friends",v->{d.dismiss();startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,it.videoUrl()),"Share"));}));
  showBottomSheet(d,sheet);
 }

 void showNotifications(){
  notifDot.setVisibility(View.GONE);
  Dialog d=new Dialog(this);d.requestWindowFeature(Window.FEATURE_NO_TITLE);
  LinearLayout sheet=new LinearLayout(this);sheet.setOrientation(LinearLayout.VERTICAL);
  sheet.setPadding(dp(16),dp(10),dp(16),dp(20));sheet.setBackground(box(panel,22));
  sheet.addView(handleBar());
  TextView h=label("Notifications",17,ink);h.setTypeface(Typeface.DEFAULT_BOLD);sheet.addView(h);
  sheet.addView(sheetRow("🛡","Ad-Free Engine Active","uBlock uAssets + EasyList + native InnerTube player",v->d.dismiss()));
  sheet.addView(sheetRow("🎧","Background Audio Ready","Minimize or lock screen to keep listening",v->d.dismiss()));
  if(VideoJob.saved!=null)sheet.addView(sheetRow("↓","Last video saved","Tap to play in gallery/player",v->{d.dismiss();LibraryPage.open(this,VideoJob.saved,"video/mp4");}));
  showBottomSheet(d,sheet);
 }

 void showProfileSheet(){
  if(profileDialog!=null&&profileDialog.isShowing())return;
  Dialog d=new Dialog(this);profileDialog=d;d.requestWindowFeature(Window.FEATURE_NO_TITLE);
  LinearLayout sheet=new LinearLayout(this);sheet.setOrientation(LinearLayout.VERTICAL);
  sheet.setPadding(dp(16),dp(10),dp(16),dp(20));sheet.setBackground(box(panel,22));
  sheet.addView(handleBar());

  LinearLayout prof=new LinearLayout(this);prof.setGravity(Gravity.CENTER_VERTICAL);prof.setPadding(0,0,0,dp(12));
  TextView av=new TextView(this);av.setText("P");av.setTextColor(0xffffffff);av.setTextSize(20);
  av.setTypeface(Typeface.DEFAULT_BOLD);av.setGravity(Gravity.CENTER);av.setBackground(circle(0xffd81b60));
  prof.addView(av,dp(44),dp(44));
  LinearLayout pcol=new LinearLayout(this);pcol.setOrientation(LinearLayout.VERTICAL);pcol.setPadding(dp(12),0,0,0);
  TextView pn=label("LocalClip Premium",18,ink);pn.setTypeface(Typeface.DEFAULT_BOLD);pcol.addView(pn);
  pcol.addView(label("v7.0 • Ad-free • Zero VPN / Location",12,dim));
  prof.addView(pcol,new LinearLayout.LayoutParams(0,-2,1));
  sheet.addView(prof);

  // TOP: Ad Block Toggle
  LinearLayout adCard=new LinearLayout(this);adCard.setGravity(Gravity.CENTER_VERTICAL);
  adCard.setBackground(box(0xff2c2c2c,14));adCard.setPadding(dp(14),dp(10),dp(12),dp(10));
  LinearLayout adCol=new LinearLayout(this);adCol.setOrientation(LinearLayout.VERTICAL);
  TextView at=label("🛡  Ad Block (uBlock + EasyList)",15,ink);at.setTypeface(Typeface.DEFAULT_BOLD);adCol.addView(at);
  adBadge=label(blocking?blocked+" blocked • Zero ads in YouTube & web":"Off",12,dim);adCol.addView(adBadge);
  adCard.addView(adCol,new LinearLayout.LayoutParams(0,-2,1));
  Switch adSw=new Switch(this);adSw.setChecked(blocking);
  adSw.setOnCheckedChangeListener((b,on)->{blocking=on;getPreferences(0).edit().putBoolean("block",on).apply();updateAdBadge();});
  adCard.addView(adSw);
  sheet.addView(adCard);

  LinearLayout qr=new LinearLayout(this);qr.setPadding(0,dp(12),0,dp(6));
  actionPill(qr,"🔗 Link",false,v->{d.dismiss();openSearch(true);});
  actionPill(qr,"♪ File→MP3",false,v->{d.dismiss();openFileMp3();});
  actionPill(qr,"WhatsApp",false,v->{d.dismiss();LocalMedia.menu(this);});
  sheet.addView(qr);

  sheet.addView(sheetSwitchRow("Background audio","Keep playing when minimized or screen locked",store.isBgPlay(),(b,on)->{
   store.setBgPlay(on);PlaybackService.bgPlayEnabled=on;updateBgChip();
  }));
  sheet.addView(sheetSwitchRow("Third-party cookies","For embedded web video players",thirdParty,(b,on)->{
   thirdParty=on;if(web!=null){CookieManager.getInstance().setAcceptThirdPartyCookies(web,on);web.reload();}
  }));
  sheet.addView(sheetRow("↓","Downloads library","Saved videos & MP3s",v->{d.dismiss();openLibrary();}));
  sheet.addView(sheetRow("◷","Watch history",store.history().size()+" videos watched",v->{
   d.dismiss();
   List<YouTubeApi.FeedItem> hist=store.history();
   if(hist.isEmpty()){toast("No watch history yet");return;}
   exitToFeed();currentQuery="history";feedItems=hist;feedAdapter.notifyDataSetChanged();feedList.setSelection(0);
  }));
  showBottomSheet(d,sheet);
 }

 void openLibrary(){
  if(watchOpen)collapseToMiniPlayer();
  if(webMode)exitWebMode();
  feedList.setVisibility(View.GONE);
  chipScroll.setVisibility(View.GONE);
  library.setVisibility(View.VISIBLE);
  library.load();
 }

 View handleBar(){
  View h=new View(this);h.setBackground(pill(0xff555555));
  LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(dp(40),dp(4));hp.gravity=Gravity.CENTER_HORIZONTAL;hp.bottomMargin=dp(12);
  h.setLayoutParams(hp);return h;
 }
 void showBottomSheet(Dialog d,LinearLayout sheet){
  d.setContentView(sheet);
  Window win=d.getWindow();win.setBackgroundDrawableResource(android.R.color.transparent);win.setGravity(Gravity.BOTTOM);win.setDimAmount(0.65f);
  d.show();win.setLayout(-1,-2);sheetIn(sheet);
 }
 LinearLayout sheetRow(String icon,String title,String sub,View.OnClickListener fn){
  LinearLayout r=new LinearLayout(this);r.setGravity(Gravity.CENTER_VERTICAL);r.setPadding(dp(6),dp(10),dp(6),dp(10));
  TextView ic=new TextView(this);ic.setText(icon);ic.setTextSize(17);ic.setTextColor(ink);ic.setGravity(Gravity.CENTER);
  r.addView(ic,dp(34),dp(34));
  LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);col.setPadding(dp(8),0,0,0);
  TextView t=new TextView(this);t.setText(title);t.setTextSize(14);t.setTextColor(ink);col.addView(t);
  TextView s=new TextView(this);s.setText(sub);s.setTextSize(11);s.setTextColor(dim);col.addView(s);
  r.addView(col,new LinearLayout.LayoutParams(0,-2,1));
  r.setOnClickListener(fn);return r;
 }
 LinearLayout sheetSwitchRow(String title,String sub,boolean on,CompoundButton.OnCheckedChangeListener fn){
  LinearLayout r=new LinearLayout(this);r.setGravity(Gravity.CENTER_VERTICAL);r.setPadding(dp(12),dp(8),dp(8),dp(8));
  LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);
  TextView t=new TextView(this);t.setText(title);t.setTextSize(14);t.setTextColor(ink);col.addView(t);
  TextView s=new TextView(this);s.setText(sub);s.setTextSize(11);s.setTextColor(dim);col.addView(s);
  r.addView(col,new LinearLayout.LayoutParams(0,-2,1));
  Switch sw=new Switch(this);sw.setChecked(on);sw.setOnCheckedChangeListener(fn);r.addView(sw);return r;
 }
 void openFileMp3(){
  try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("video/*"),42);}
  catch(Exception e){toast("No file picker");}
 }
 void updateAdBadge(){if(adBadge!=null)adBadge.setText(blocking?blocked+" blocked • Zero ads in YouTube & web":"Off");}

 void manage(){
  Transfer t=VideoJob.active;
  if(t==null){if(VideoJob.saved!=null)LibraryPage.open(this,VideoJob.saved,"video/mp4");else VideoJob.result="";return;}
  boolean canPause=!VideoJob.merging;
  new AlertDialog.Builder(this).setTitle("Video transfer").setItems(canPause?new String[]{t.paused?"Resume":"Pause","Cancel download"}:new String[]{"Cancel merge"},(d,n)->{
   if(!canPause||n==1){t.cancelled=true;t.paused=false;}else if(!VideoJob.merging)t.paused=!t.paused;
  }).show();
 }

 final Runnable refresh=new Runnable(){public void run(){
  Transfer running=VideoJob.active;
  boolean live=(running!=null);
  String state=VideoJob.display(),msg=AudioJob.display();
  transferBar.setVisibility((live||!state.isEmpty()||!msg.isEmpty())?View.VISIBLE:View.GONE);
  if(live){
   int pct=running.percent;meter.setVisibility(View.VISIBLE);meter.setIndeterminate(pct<0);
   if(pct>=0)meter.setProgress(pct,true);
   transferText.setTextColor(ink);
   transferText.setText((running.paused?"Paused • ":VideoJob.merging?"Finishing • ":"Downloading • ")+state+"   ›");
  }else if(!state.isEmpty()){
   meter.setVisibility(View.GONE);
   transferText.setTextColor(VideoJob.saved!=null?mint:0xffffbd94);
   transferText.setText(VideoJob.saved!=null?"Video saved • Tap to play ↗":state+"   ×");
  }else{meter.setVisibility(View.GONE);transferText.setText("");}
  mp3Text.setVisibility(msg.isEmpty()?View.GONE:View.VISIBLE);
  if(!msg.isEmpty())mp3Text.setText(msg+(AudioJob.busy?" • Tap to cancel":AudioJob.saved!=null?" • Play ↗":" ×"));
  if(lastVideo!=VideoJob.saved||lastAudio!=AudioJob.saved){
   lastVideo=VideoJob.saved;lastAudio=AudioJob.saved;
   if(library.getVisibility()==View.VISIBLE)library.load();
  }
  ui.postDelayed(this,500);
 }};

 void exitWebFullscreen(){
  if(webFullscreen==null)return;
  ((ViewGroup)getWindow().getDecorView()).removeView(webFullscreen);webFullscreen=null;
  getWindow().getDecorView().setSystemUiVisibility(0);
  if(webFullscreenDone!=null){webFullscreenDone.onCustomViewHidden();webFullscreenDone=null;}
 }

 void checkClipboard(){
  try{
   ClipboardManager c=getSystemService(ClipboardManager.class);
   if(c==null||!c.hasPrimaryClip())return;
   ClipData d=c.getPrimaryClip();if(d==null||d.getItemCount()==0)return;
   String link=Links.extractUrl(d.getItemAt(0).coerceToText(this));
   if(!Links.valid(link)||link.equals(activeVideoUrl)||link.equals(lastOfferedClip))return;
   String plat=Links.platform(link);if(plat.isEmpty()&&!Links.mp4(link))return;
   lastOfferedClip=link;clipOffer=link;
   clipChip.setText("Copied "+(plat.isEmpty()?"video":plat)+" link  •  Tap to open  ›");
   clipChip.setVisibility(View.VISIBLE);clipChip.setAlpha(0f);clipChip.animate().alpha(1f).setDuration(200).start();
  }catch(Exception ignored){}
 }

 protected void onNewIntent(Intent i){
  super.onNewIntent(i);setIntent(i);
  if(Intent.ACTION_SEND.equals(i.getAction())){
   CharSequence shared=i.getCharSequenceExtra(Intent.EXTRA_TEXT);
   if(shared!=null)submitInput(shared.toString(),true);
  }
 }
 protected void onActivityResult(int request,int result,Intent i){
  super.onActivityResult(request,result,i);
  if(result==RESULT_OK&&i!=null&&i.getData()!=null){
   if(request==51)LocalMedia.folder(this,i.getData());
   if(request==52||request==53)LocalMedia.save(this,i.getData(),request==53);
   if(request==42)audio(i.getData(),"{}",false,false,"","LocalClip");
  }
 }
 public void onBackPressed(){
  if(webFullscreen!=null)exitWebFullscreen();
  else if(watchFullscreen)toggleWatchFullscreen();
  else if(watchOpen)collapseToMiniPlayer();
  else if(searchRow.getVisibility()==View.VISIBLE)toggleSearch();
  else if(library.getVisibility()==View.VISIBLE)exitToFeed();
  else if(webMode){if(web!=null&&web.canGoBack())web.goBack();else exitWebMode();}
  else if(!currentQuery.isEmpty()){loadCategory("Home",1);}
  else super.onBackPressed();
 }
 protected void onStop(){
  super.onStop();
  // Switch smoothly to audio-only background playback when minimized/locked (unless in PiP)!
  if(!inPip&&!isChangingConfigurations()&&player!=null&&player.playing&&store.isBgPlay()){
   player.enterBackgroundMode();
  }
 }
 protected void onStart(){
  super.onStart();
  if(player!=null&&player.audioOnlyMode&&watchOpen){
   player.returnToForeground();
  }
 }
 protected void onPause(){if(web!=null)web.onPause();waiting=0;super.onPause();}
 protected void onResume(){super.onResume();Resolver.warmAsync(this);if(web!=null)web.onResume();if(library.getVisibility()==View.VISIBLE)library.load();ui.post(this::checkClipboard);syncMiniPlayer();}
 protected void onDestroy(){
  ui.removeCallbacksAndMessages(null);
  stopPulse();cancelFetch();
  library.pool.shutdownNow();
  ThumbLoader.get(this).trim();
  PlaybackService.listener=null;
  if(bound){try{unbindService(conn);}catch(Exception ignored){}bound=false;}
  if(web!=null){WebView old=web;web=null;webHost.removeView(old);old.stopLoading();old.destroy();}
  super.onDestroy();
 }
}
