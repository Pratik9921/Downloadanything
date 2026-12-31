package app.localclip.mp4;

import android.animation.ObjectAnimator;
import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.text.TextUtils;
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

public class Main extends Activity {
 // YouTube Dark Mode palette (kept field names compatible with LibraryPage).
 final int bg=0xff0f0f0f, panel=0xff212121, mint=0xff3ea6ff, ink=0xfff1f1f1, dim=0xffaaaaaa;
 final int ytRed=0xffff0033, chipBg=0xff272727, dockBg=0xff181818, line=0xff2a2a2a;

 static final String YT_HOME="https://m.youtube.com/";
 static final String YT_SHORTS="https://m.youtube.com/shorts";
 static final String YT_AD_CSS="ytm-promoted-sparkles-web-renderer,ytm-promoted-video-renderer,"
  +"ytm-companion-ad-renderer,ytm-ad-slot-renderer,ytm-in-feed-ad-layout-renderer,"
  +"ytm-banner-promo-renderer,ytm-mealbar-promo-renderer,ytm-statement-banner-renderer,"
  +"ad-slot-renderer,ins.adsbygoogle,iframe[src*=doubleclick],iframe[src*=googlesyndication],"
  +"iframe[src*=exoclick],iframe[src*=propellerads],iframe[src*=adsterra],div[id^=div-gpt-ad],"
  +".ad-banner,.adsbygoogle,.ad-container,.ad-wrapper,.ad-overlay,.video-ads,"
  +"[data-ad-slot],[data-ad-unit],.advertisement,div.Adv,[data-adv-id],"
  +"div[class*=\"AdvItem\"],div[class*=\"ad-card\"],div[class*=\"direct-ad\"],"
  +"div[class*=\"Sponsored\"],div[class*=\"popunder\"]{display:none!important}";

 static final String SPA_HOOK_JS="(()=>{if(window.__lcHook)return;window.__lcHook=1;"
  +"let lastUrl='',lastMedia='';"
  +"const sendUrl=()=>{try{const u=location.href;if(u&&u!==lastUrl){lastUrl=u;window.LocalClip&&window.LocalClip.onUrl(u);}}catch(e){}};"
  +"const findEmbedYt=()=>{try{"
  +"const frames=document.querySelectorAll('iframe[src]');"
  +"for(const f of frames){const s=f.src||'';const m=s.match(/youtube(?:-nocookie)?\\.com\\/(?:embed|shorts|v)\\/([a-zA-Z0-9_-]{11})/);if(m)return 'https://www.youtube.com/watch?v='+m[1];}"
  +"const qp=new URLSearchParams(location.search);"
  +"for(const k of ['url','v','video','link','u']){const val=qp.get(k)||'';"
  +"const m=val.match(/(?:youtu\\.be\\/|youtube\\.com\\/(?:watch\\?v=|shorts\\/|embed\\/))([a-zA-Z0-9_-]{11})/);if(m)return 'https://www.youtube.com/watch?v='+m[1];"
  +"if(/^[a-zA-Z0-9_-]{11}$/.test(val)&&/youtube/i.test(location.hostname))return 'https://www.youtube.com/watch?v='+val;}"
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
  +"if(!window.__lcNoPop){window.__lcNoPop=1;const _o=window.open;window.open=function(u){try{if(u&&window.LocalClip)window.LocalClip.openLink(String(u));}catch(e){}return null;};}"
  +"document.addEventListener('click',e=>{try{"
  +"const a=e.target&&e.target.closest?e.target.closest('a[href]'):null;"
  +"if(!a)return;const href=a.href||'';"
  +"if((a.target==='_blank'||a.target==='_new')&&/^https?:\\/\\//.test(href)){"
  +"e.preventDefault();e.stopPropagation();window.LocalClip&&window.LocalClip.openLink(href);}"
  +"}catch(err){}},true);"
  +"const wrap=fn=>function(){const r=fn.apply(this,arguments);setTimeout(()=>{sendUrl();hookVideos();},70);return r;};"
  +"history.pushState=wrap(history.pushState);history.replaceState=wrap(history.replaceState);"
  +"window.addEventListener('popstate',()=>{sendUrl();hookVideos();});"
  +"window.addEventListener('hashchange',()=>{sendUrl();hookVideos();});"
  +"document.addEventListener('yt-navigate-finish',()=>{sendUrl();hookVideos();});"
  +"setInterval(()=>{sendUrl();hookVideos();},450);"
  +"sendUrl();hookVideos();})();";

 volatile boolean blocking=true;
 boolean thirdParty, filling, dockVisible, pulseActive, immersive, manualBarOverride;
 int blocked, index, waiting, activeNav;
 long lookupStart, lastElapsedMs, browserTicket;
 String checking="", activeVideoUrl="", activePageUrl="", lastLoadedUrl="", clipOffer="", lastOfferedClip="";
 Resolver resolver;
 WebView web;
 FrameLayout browserHost, contentArea;
 LibraryPage library;
 LinearLayout headerBar, searchRow, dock, transferBar, chipRow, navBar;
 HorizontalScrollView chipScroll;
 View navLine;
 TextView floatBackBtn, floatMenuBtn;
 EditText url;
 TextView dockTitle, dockStatus, clipChip, transferText, mp3Text, adBadge;
 TextView[] navIcons=new TextView[4], navLabels=new TextView[4];
 LinearLayout[] navItems=new LinearLayout[4];
 TextView[] chips;
 Button dockDownload, dockMp3, dockQuality, dockRefresh;
 ProgressBar meter, looking;
 View fullscreen;
 WebChromeClient.CustomViewCallback fullscreenDone;
 Dialog picker, profileDialog, videoMenuDialog;
 Uri lastVideo, lastAudio;
 HashMap<String,JSONObject> info=new HashMap<>();
 ArrayList<String> found=new ArrayList<>();
 AtomicReference<String> pageHost=new AtomicReference<>("m.youtube.com");
 ObjectAnimator pulseAnim;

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
 void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
 void pop(View v){
  v.animate().cancel();
  v.setScaleX(0.93f);v.setScaleY(0.93f);
  v.animate().scaleX(1f).scaleY(1f).setDuration(190).setInterpolator(new OvershootInterpolator(1.6f)).start();
 }
 void sheetIn(View sheet){
  sheet.setTranslationY(dp(180));sheet.setAlpha(0f);
  sheet.animate().translationY(0f).alpha(1f).setDuration(240).setInterpolator(new DecelerateInterpolator(1.8f)).start();
 }
 void showDock(){
  if(dockVisible)return;
  dockVisible=true;
  dock.setVisibility(View.VISIBLE);
  dock.animate().cancel();
  dock.setTranslationY(dp(72));dock.setAlpha(0f);
  dock.animate().translationY(0f).alpha(1f).setDuration(240).setInterpolator(new DecelerateInterpolator(1.6f)).start();
 }
 void hideDock(){
  if(!dockVisible&&dock.getVisibility()==View.GONE)return;
  dockVisible=false;stopPulse();
  dock.animate().cancel();
  dock.animate().translationY(dp(64)).alpha(0f).setDuration(180).withEndAction(()->{
   if(!dockVisible)dock.setVisibility(View.GONE);
  }).start();
 }
 void startPulse(){
  if(pulseActive)return;
  pulseActive=true;
  pulseAnim=ObjectAnimator.ofFloat(dockDownload,"alpha",1f,0.58f);
  pulseAnim.setDuration(550);pulseAnim.setRepeatMode(ObjectAnimator.REVERSE);pulseAnim.setRepeatCount(ObjectAnimator.INFINITE);
  pulseAnim.start();
 }
 void stopPulse(){
  pulseActive=false;
  if(pulseAnim!=null){pulseAnim.cancel();pulseAnim=null;}
  if(dockDownload!=null)dockDownload.setAlpha(1f);
 }
 void hideKeyboard(){
  if(url!=null){
   url.clearFocus();
   InputMethodManager imm=getSystemService(InputMethodManager.class);
   if(imm!=null)imm.hideSoftInputFromWindow(url.getWindowToken(),0);
  }
 }

 final class Bridge {
  @JavascriptInterface
  public void onUrl(final String u){
   runOnUiThread(()->{
    if(!isDestroyed()&&Links.valid(u))onBrowserUrl(u);
   });
  }
  @JavascriptInterface
  public void onVideo(final String target,final int playing,final String pageUrl){
   runOnUiThread(()->{
    if(!isDestroyed())onMediaDetected(target,playing==1,pageUrl);
   });
  }
  @JavascriptInterface
  public void onMediaPause(){
   runOnUiThread(()->{
    if(!isDestroyed()&&!isYouTubeVideoUrl(activeVideoUrl)&&immersive&&waiting==0){
     setTheaterMode(false);
    }
   });
  }
  @JavascriptInterface
  public void openLink(final String href){
   runOnUiThread(()->{
    if(isDestroyed()||href==null)return;
    String next=href.startsWith("http://")?"https://"+href.substring(7):href;
    if(!Links.valid(next)||web==null)return;
    if(!allowNewWindowUrl(next)){
     blocked++;updateAdBadge();
     return;
    }
    lastLoadedUrl=next;
    web.loadUrl(next);
   });
  }
 }

 boolean allowNewWindowUrl(String next){
  if(!blocking)return true;
  Uri u=Uri.parse(next);
  String h=u.getHost(),p=u.getPath();
  String cur=pageHost.get();
  if(Links.ad(h,p)||Filters.blocked(h,p,cur))return false;
  if(cur!=null&&!cur.isEmpty()&&!Links.isSearchHost(cur)){
   String target=Links.host(next);
   boolean same=Links.is(target,cur)||Links.is(cur,target);
   // Block cross-site popunders (e.g. rotating betting/ad redirects) while keeping video platforms & search links working.
   if(!same&&Links.platform(next).isEmpty())return false;
  }
  return true;
 }

 boolean isYouTubeVideoUrl(String u){return u!=null&&isYouTubeUrl(u)&&FastYouTube.videoId(u)!=null;}

 void setTheaterMode(boolean on){
  if(on&&manualBarOverride)return;
  if(immersive==on)return;
  immersive=on;
  int vis=on?View.GONE:View.VISIBLE;
  if(headerBar!=null)headerBar.setVisibility(vis);
  if(chipScroll!=null)chipScroll.setVisibility(vis);
  if(navLine!=null)navLine.setVisibility(vis);
  if(navBar!=null)navBar.setVisibility(vis);
  if(on&&searchRow!=null)searchRow.setVisibility(View.GONE);
  if(floatBackBtn!=null)floatBackBtn.setVisibility(on?View.VISIBLE:View.GONE);
  if(floatMenuBtn!=null)floatMenuBtn.setVisibility(on?View.VISIBLE:View.GONE);
 }

 void updateFloatDot(){
  if(floatMenuBtn==null)return;
  GradientDrawable bgPill=box(0xe6ff0033,22);
  bgPill.setStroke(dp(1),!found.isEmpty()?0xffffffff:0xb3ffffff);
  floatMenuBtn.setBackground(bgPill);
  floatMenuBtn.setText("↓ ⋮");
 }
 String activeMediaSrc="";

 public void onCreate(Bundle state){
  super.onCreate(state);
  getWindow().setStatusBarColor(bg);
  getWindow().setNavigationBarColor(bg);
  blocking=getPreferences(0).getBoolean("block",true);

  LinearLayout outer=new LinearLayout(this);
  outer.setOrientation(LinearLayout.VERTICAL);
  outer.setBackgroundColor(bg);
  setContentView(outer);

  // 1. Clean YouTube-style Top Header Bar
  headerBar=new LinearLayout(this);
  headerBar.setGravity(Gravity.CENTER_VERTICAL);
  headerBar.setPadding(dp(12),dp(4),dp(10),dp(4));
  headerBar.setBackgroundColor(bg);
  outer.addView(headerBar,-1,dp(52));
  LinearLayout header=headerBar;

  LinearLayout brand=new LinearLayout(this);
  brand.setGravity(Gravity.CENTER_VERTICAL);
  TextView playMark=new TextView(this);
  playMark.setText("▶");playMark.setTextColor(0xffffffff);playMark.setTextSize(12);
  playMark.setGravity(Gravity.CENTER);playMark.setPadding(dp(2),0,0,0);
  playMark.setBackground(box(ytRed,7));
  brand.addView(playMark,dp(30),dp(21));
  TextView wordmark=label("LocalClip",20,ink);
  wordmark.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));
  wordmark.setPadding(dp(7),0,dp(4),0);
  brand.addView(wordmark);
  brand.setOnClickListener(v->{pop(v);switchTab(0);loadFeed(YT_HOME,0);});
  header.addView(brand,new LinearLayout.LayoutParams(0,-2,1));

  TextView linkBtn=iconBtn("🔗",18,ink,v->{pop(v);openSearch(true);});
  header.addView(linkBtn,dp(40),dp(40));
  TextView searchBtn=iconBtn("🔍",18,ink,v->{pop(v);toggleSearch();});
  header.addView(searchBtn,dp(40),dp(40));
  TextView avatar=new TextView(this);
  avatar.setText("L");avatar.setTextColor(0xffffffff);avatar.setTextSize(14);
  avatar.setTypeface(Typeface.DEFAULT_BOLD);avatar.setGravity(Gravity.CENTER);
  GradientDrawable avBg=circle(0xff2e2e2e);avBg.setStroke(dp(1),0xff4a4a4a);avatar.setBackground(avBg);
  avatar.setOnClickListener(v->{pop(v);showProfileSheet();});
  LinearLayout.LayoutParams avp=new LinearLayout.LayoutParams(dp(32),dp(32));
  avp.leftMargin=dp(6);
  header.addView(avatar,avp);

  // 2. Smooth Expandable Search / URL Bar
  searchRow=new LinearLayout(this);
  searchRow.setGravity(Gravity.CENTER_VERTICAL);
  searchRow.setPadding(dp(10),dp(2),dp(10),dp(8));
  searchRow.setBackgroundColor(bg);
  searchRow.setVisibility(View.GONE);
  LinearLayout searchBox=new LinearLayout(this);
  searchBox.setGravity(Gravity.CENTER_VERTICAL);
  searchBox.setBackground(pill(panel));
  searchBox.setPadding(dp(14),0,dp(6),0);
  url=new EditText(this);
  url.setSingleLine();url.setTextSize(14);url.setTextColor(ink);url.setHintTextColor(dim);
  url.setHint("Search YouTube or paste video link");
  url.setBackground(null);url.setInputType(17);
  url.setImeOptions(EditorInfo.IME_ACTION_GO);
  searchBox.addView(url,new LinearLayout.LayoutParams(0,dp(42),1));
  TextView pasteIcon=label("Paste",13,mint);
  pasteIcon.setGravity(Gravity.CENTER);pasteIcon.setPadding(dp(10),0,dp(10),0);
  pasteIcon.setOnClickListener(v->{
   pop(v);
   if(url.length()>0){url.setText("");return;}
   ClipboardManager cm=getSystemService(ClipboardManager.class);
   ClipData cd=cm==null?null:cm.getPrimaryClip();
   if(cd!=null&&cd.getItemCount()>0)submitInput(String.valueOf(cd.getItemAt(0).coerceToText(this)),true);
   else toast("Copy a video link first");
  });
  searchBox.addView(pasteIcon,-2,dp(40));
  url.setOnEditorActionListener((t,a,e)->{
   if(a==EditorInfo.IME_ACTION_GO||a==EditorInfo.IME_ACTION_SEARCH||a==EditorInfo.IME_ACTION_DONE){
    submitInput(url.getText().toString(),true);return true;
   }
   return false;
  });
  url.addTextChangedListener(new android.text.TextWatcher(){
   public void beforeTextChanged(CharSequence t,int a,int b,int c){}
   public void onTextChanged(CharSequence t,int a,int b,int c){
    pasteIcon.setText(t.length()>0?"×":"Paste");
    if(filling)return;
    String ex=Links.extractUrl(t);
    if(c>1&&Links.valid(ex)&&(!Links.platform(ex).isEmpty()||Links.mp4(ex)))submitInput(ex,true);
   }
   public void afterTextChanged(android.text.Editable t){}
  });
  searchRow.addView(searchBox,new LinearLayout.LayoutParams(0,-2,1));
  TextView goBtn=label("Go",14,0xff0f0f0f);
  goBtn.setGravity(Gravity.CENTER);goBtn.setTypeface(Typeface.DEFAULT_BOLD);
  goBtn.setBackground(pill(0xffffffff));goBtn.setPadding(dp(14),0,dp(14),0);
  goBtn.setOnClickListener(v->{pop(v);submitInput(url.getText().toString(),true);});
  LinearLayout.LayoutParams gp=new LinearLayout.LayoutParams(-2,dp(38));gp.leftMargin=dp(6);
  searchRow.addView(goBtn,gp);
  outer.addView(searchRow,-1,-2);

  // 3. Horizontal YouTube-Style Category Chips Strip
  chipScroll=new HorizontalScrollView(this);
  chipScroll.setHorizontalScrollBarEnabled(false);
  chipScroll.setBackgroundColor(bg);
  chipRow=new LinearLayout(this);
  chipRow.setGravity(Gravity.CENTER_VERTICAL);
  chipRow.setPadding(dp(10),dp(2),dp(10),dp(8));
  String[] chipNames={"All","Trending","Music","Gaming","Tech","Movies","Shorts","Paste link"};
  String[] chipUrls={
   YT_HOME,
   "https://m.youtube.com/feed/trending",
   "https://m.youtube.com/results?search_query=music",
   "https://m.youtube.com/results?search_query=gaming",
   "https://m.youtube.com/results?search_query=tech",
   "https://m.youtube.com/results?search_query=movies",
   YT_SHORTS,
   ""
  };
  chips=new TextView[chipNames.length];
  for(int i=0;i<chipNames.length;i++){
   final int idx=i;
   TextView ch=new TextView(this);
   ch.setText(chipNames[i]);ch.setTextSize(13);
   ch.setTypeface(Typeface.create("sans-serif-medium",0));
   ch.setPadding(dp(13),dp(6),dp(13),dp(6));
   ch.setOnClickListener(v->{
    pop(v);
    if(chipUrls[idx].isEmpty()){openSearch(true);return;}
    selectChip(idx);
    switchTab(idx==6?1:0);
    loadFeed(chipUrls[idx],idx);
   });
   LinearLayout.LayoutParams clp=new LinearLayout.LayoutParams(-2,-2);
   clp.rightMargin=dp(7);
   chipRow.addView(ch,clp);
   chips[i]=ch;
  }
  chipScroll.addView(chipRow);
  outer.addView(chipScroll,-1,-2);
  selectChip(0);

  // 4. Main Content Area (Full-screen WebView + Downloads Library + Floating immersive controls)
  contentArea=new FrameLayout(this);
  browserHost=new FrameLayout(this);
  contentArea.addView(browserHost,new FrameLayout.LayoutParams(-1,-1));
  library=new LibraryPage(this);
  library.setVisibility(View.GONE);
  contentArea.addView(library,new FrameLayout.LayoutParams(-1,-1));

  // Minimal floating back / show-bars button (top-left in immersive video mode)
  floatBackBtn=new TextView(this);
  floatBackBtn.setText("‹");floatBackBtn.setTextSize(22);floatBackBtn.setTextColor(0xffffffff);
  floatBackBtn.setGravity(Gravity.CENTER);floatBackBtn.setPadding(0,0,dp(2),dp(2));
  GradientDrawable fbBg=circle(0xb8181818);fbBg.setStroke(dp(1),0x55ffffff);
  floatBackBtn.setBackground(fbBg);floatBackBtn.setVisibility(View.GONE);
  floatBackBtn.setOnClickListener(v->{
   pop(v);
   if(web!=null&&web.canGoBack()&&!manualBarOverride){web.goBack();}
   else{manualBarOverride=true;setTheaterMode(false);}
  });
  FrameLayout.LayoutParams fbp=new FrameLayout.LayoutParams(dp(38),dp(38),Gravity.BOTTOM|Gravity.START);
  fbp.setMargins(dp(12),0,0,dp(14));
  contentArea.addView(floatBackBtn,fbp);

  // Minimal floating three-dot Download menu button (just like YouTube's three-dot sheet!)
  floatMenuBtn=new TextView(this);
  floatMenuBtn.setText("⋮");floatMenuBtn.setTextSize(18);floatMenuBtn.setTextColor(0xffffffff);
  floatMenuBtn.setTypeface(Typeface.DEFAULT_BOLD);
  floatMenuBtn.setGravity(Gravity.CENTER);floatMenuBtn.setPadding(dp(12),0,dp(12),0);
  GradientDrawable fmBg=box(0xcc1f1f1f,22);fmBg.setStroke(dp(1),0x66ffffff);
  floatMenuBtn.setBackground(fmBg);floatMenuBtn.setVisibility(View.GONE);
  floatMenuBtn.setOnClickListener(v->{pop(v);showVideoMenuSheet();});
  FrameLayout.LayoutParams fmp=new FrameLayout.LayoutParams(-2,dp(38),Gravity.BOTTOM|Gravity.END);
  fmp.setMargins(0,0,dp(12),dp(14));
  contentArea.addView(floatMenuBtn,fmp);

  outer.addView(contentArea,new LinearLayout.LayoutParams(-1,0,1));

  // Clipboard quick-fetch chip
  clipChip=label("",13,ink);
  clipChip.setVisibility(View.GONE);
  clipChip.setBackground(box(0xff263850,10));
  clipChip.setPadding(dp(14),dp(9),dp(14),dp(9));
  LinearLayout.LayoutParams ccp=new LinearLayout.LayoutParams(-1,-2);
  ccp.setMargins(dp(10),dp(4),dp(10),dp(4));
  outer.addView(clipChip,ccp);
  clipChip.setOnClickListener(v->{
   pop(v);String link=clipOffer;clipOffer="";clipChip.setVisibility(View.GONE);
   if(!link.isEmpty())submitInput(link,true);
  });

  // 5. Slide-Up Download Action Dock (Appears right below video on any click!)
  dock=new LinearLayout(this);
  dock.setOrientation(LinearLayout.VERTICAL);
  dock.setBackgroundColor(dockBg);
  dock.setVisibility(View.GONE);
  View dockDivider=new View(this);dockDivider.setBackgroundColor(line);
  dock.addView(dockDivider,-1,dp(1));
  looking=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
  looking.setIndeterminate(true);
  looking.setIndeterminateTintList(ColorStateList.valueOf(ytRed));
  looking.setVisibility(View.GONE);
  dock.addView(looking,-1,dp(3));

  LinearLayout dockBody=new LinearLayout(this);
  dockBody.setOrientation(LinearLayout.VERTICAL);
  dockBody.setPadding(dp(10),dp(6),dp(10),dp(8));

  LinearLayout dockHead=new LinearLayout(this);
  dockHead.setGravity(Gravity.CENTER_VERTICAL);
  LinearLayout dockTitles=new LinearLayout(this);dockTitles.setOrientation(LinearLayout.VERTICAL);
  dockTitle=new TextView(this);dockTitle.setTextSize(13);dockTitle.setTextColor(ink);
  dockTitle.setTypeface(Typeface.create("sans-serif-medium",0));
  dockTitle.setSingleLine();dockTitle.setEllipsize(TextUtils.TruncateAt.END);
  dockTitles.addView(dockTitle);
  dockStatus=new TextView(this);dockStatus.setTextSize(11);dockStatus.setTextColor(dim);
  dockStatus.setSingleLine();dockStatus.setEllipsize(TextUtils.TruncateAt.END);
  dockTitles.addView(dockStatus);
  dockHead.addView(dockTitles,new LinearLayout.LayoutParams(0,-2,1));
  TextView dockClose=iconBtn("×",20,dim,v->{pop(v);waiting=0;hideDock();});
  dockHead.addView(dockClose,dp(34),dp(30));
  dockBody.addView(dockHead,-1,-2);

  LinearLayout dockActions=new LinearLayout(this);
  dockActions.setGravity(Gravity.CENTER_VERTICAL);
  dockActions.setPadding(0,dp(6),0,0);
  dockDownload=actionPill(dockActions,"↓ Download",true,v->requestSave(1));
  ((LinearLayout.LayoutParams)dockDownload.getLayoutParams()).weight=1.7f;
  dockMp3=actionPill(dockActions,"♪ MP3",false,v->requestSave(2));
  ((LinearLayout.LayoutParams)dockMp3.getLayoutParams()).weight=1.0f;
  dockQuality=actionPill(dockActions,"Quality ▾",false,v->pick());
  ((LinearLayout.LayoutParams)dockQuality.getLayoutParams()).weight=1.15f;
  dockRefresh=actionPill(dockActions,"⟳",false,v->rescanCurrent());
  ((LinearLayout.LayoutParams)dockRefresh.getLayoutParams()).weight=0.55f;
  dockBody.addView(dockActions,-1,-2);
  dock.addView(dockBody,-1,-2);
  outer.addView(dock,-1,-2);

  // 6. Active Download / MP3 Mini-Bar (just like YouTube miniplayer progress bar)
  transferBar=new LinearLayout(this);
  transferBar.setOrientation(LinearLayout.VERTICAL);
  transferBar.setBackgroundColor(0xff141414);
  transferBar.setVisibility(View.GONE);
  meter=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
  meter.setProgressTintList(ColorStateList.valueOf(ytRed));
  meter.setProgressBackgroundTintList(ColorStateList.valueOf(0xff333333));
  meter.setIndeterminateTintList(ColorStateList.valueOf(ytRed));
  transferBar.addView(meter,-1,dp(3));
  LinearLayout tbRow=new LinearLayout(this);
  tbRow.setGravity(Gravity.CENTER_VERTICAL);
  tbRow.setPadding(dp(12),dp(6),dp(12),dp(6));
  transferText=new TextView(this);transferText.setTextSize(12);transferText.setTextColor(ink);
  transferText.setSingleLine();transferText.setEllipsize(TextUtils.TruncateAt.END);
  tbRow.addView(transferText,new LinearLayout.LayoutParams(0,-2,1));
  transferBar.addView(tbRow,-1,-2);
  transferBar.setOnClickListener(v->manage());
  mp3Text=new TextView(this);mp3Text.setTextSize(12);mp3Text.setTextColor(mint);
  mp3Text.setPadding(dp(12),dp(4),dp(12),dp(6));mp3Text.setVisibility(View.GONE);
  mp3Text.setOnClickListener(v->{
   if(AudioJob.busy)AudioJob.cancelJob();
   else if(AudioJob.saved!=null)LibraryPage.open(this,AudioJob.saved,"audio/mpeg");
   else AudioJob.status="";
  });
  transferBar.addView(mp3Text,-1,-2);
  outer.addView(transferBar,-1,-2);

  // 7. YouTube-Style Bottom Navigation Bar
  navLine=new View(this);navLine.setBackgroundColor(line);
  outer.addView(navLine,-1,dp(1));
  navBar=new LinearLayout(this);
  navBar.setBackgroundColor(bg);
  navBar.setGravity(Gravity.CENTER_VERTICAL);
  LinearLayout nav=navBar;
  String[] nIcons={"⌂","⚡","↓","◉"};
  String[] nNames={"Home","Shorts","Downloads","You"};
  for(int i=0;i<4;i++){
   final int idx=i;
   LinearLayout item=new LinearLayout(this);
   item.setOrientation(LinearLayout.VERTICAL);
   item.setGravity(Gravity.CENTER);
   TextView ic=new TextView(this);ic.setText(nIcons[i]);ic.setTextSize(19);ic.setGravity(Gravity.CENTER);
   TextView lb=new TextView(this);lb.setText(nNames[i]);lb.setTextSize(10);lb.setGravity(Gravity.CENTER);
   item.addView(ic);item.addView(lb);
   item.setOnClickListener(v->{
    pop(v);
    if(idx==0){switchTab(0);selectChip(0);loadFeed(YT_HOME,0);}
    else if(idx==1){switchTab(1);selectChip(6);loadFeed(YT_SHORTS,6);}
    else if(idx==2){switchTab(2);}
    else{showProfileSheet();}
   });
   navItems[i]=item;navIcons[i]=ic;navLabels[i]=lb;
   nav.addView(item,new LinearLayout.LayoutParams(0,dp(56),1));
  }
  outer.addView(nav,-1,-2);

  // Low-priority ad-filter loading (EasyList + uBlock Origin uAssets)
  Thread filterLoader=new Thread(()->{
   try(java.io.InputStream in=getAssets().open("domains.txt")){Links.load(in);}catch(Exception ignored){}
   try(java.io.InputStream in=getAssets().open("easylist.txt")){Filters.load(in);}catch(Exception e){android.util.Log.w("LocalClip","EasyList not loaded");}
   try(java.io.InputStream in=getAssets().open("ublock.txt")){Filters.loadMore(in);}catch(Exception e){android.util.Log.w("LocalClip","uBlock filters not loaded");}
  });
  filterLoader.setPriority(Thread.MIN_PRIORITY);filterLoader.start();

  // Warm Python fallback in background
  Resolver.warmAsync(this);

  initBrowser();
  switchTab(0);
  if(Intent.ACTION_SEND.equals(getIntent().getAction())){
   CharSequence shared=getIntent().getCharSequenceExtra(Intent.EXTRA_TEXT);
   if(shared!=null)submitInput(shared.toString(),true);
   else loadFeed(YT_HOME,0);
  }else{
   loadFeed(YT_HOME,0);
  }
  nav.post(refresh);
 }

 TextView iconBtn(String icon,int size,int color,View.OnClickListener fn){
  TextView t=new TextView(this);
  t.setText(icon);t.setTextSize(size);t.setTextColor(color);
  t.setGravity(Gravity.CENTER);
  t.setOnClickListener(fn);
  return t;
 }

 void selectChip(int idx){
  for(int i=0;i<chips.length;i++){
   boolean active=(i==idx);
   chips[i].setTextColor(active?0xff0f0f0f:ink);
   chips[i].setBackground(box(active?0xffffffff:chipBg,8));
  }
 }

 void switchTab(int tab){
  activeNav=tab;
  boolean files=(tab==2);
  if(files){
   hideKeyboard();
   library.setVisibility(View.VISIBLE);
   library.setAlpha(0f);library.animate().alpha(1f).setDuration(180).start();
   browserHost.setVisibility(View.GONE);
   library.load();
  }else{
   library.setVisibility(View.GONE);
   browserHost.setVisibility(View.VISIBLE);
  }
  for(int i=0;i<4;i++){
   boolean on=(i==tab);
   navIcons[i].setTextColor(on?0xffffffff:dim);
   navLabels[i].setTextColor(on?0xffffffff:dim);
   navLabels[i].setTypeface(on?Typeface.DEFAULT_BOLD:Typeface.DEFAULT);
  }
 }

 void toggleSearch(){
  if(searchRow.getVisibility()==View.VISIBLE){
   hideKeyboard();
   searchRow.animate().alpha(0f).setDuration(140).withEndAction(()->searchRow.setVisibility(View.GONE)).start();
  }else{
   openSearch(false);
  }
 }

 void openSearch(boolean autoPasteHint){
  searchRow.setVisibility(View.VISIBLE);
  searchRow.setAlpha(0f);searchRow.setTranslationY(-dp(8));
  searchRow.animate().alpha(1f).translationY(0f).setDuration(180).setInterpolator(new DecelerateInterpolator()).start();
  url.requestFocus();
  InputMethodManager imm=getSystemService(InputMethodManager.class);
  if(imm!=null)imm.showSoftInput(url,InputMethodManager.SHOW_IMPLICIT);
  if(autoPasteHint){
   ClipboardManager cm=getSystemService(ClipboardManager.class);
   ClipData cd=cm==null?null:cm.getPrimaryClip();
   if(cd!=null&&cd.getItemCount()>0){
    String ex=Links.extractUrl(cd.getItemAt(0).coerceToText(this));
    if(Links.valid(ex)){
     filling=true;try{url.setText(ex);url.setSelection(ex.length());}finally{filling=false;}
    }
   }
  }
 }

 void initBrowser(){
  if(web!=null)return;
  final WebView w=new WebView(this);
  w.setBackgroundColor(bg);
  web=w;
  browserHost.addView(w,new FrameLayout.LayoutParams(-1,-1));
  WebSettings s=w.getSettings();
  s.setAllowFileAccess(false);
  s.setAllowContentAccess(false);
  s.setJavaScriptEnabled(true);
  s.setDomStorageEnabled(true);
  s.setMediaPlaybackRequiresUserGesture(false);
  s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
  s.setSupportMultipleWindows(blocking);
  String ua=s.getUserAgentString();
  if(ua!=null&&ua.contains("; wv"))s.setUserAgentString(ua.replace("; wv",""));
  CookieManager.getInstance().setAcceptThirdPartyCookies(w,thirdParty);
  w.addJavascriptInterface(new Bridge(),"LocalClip");

  w.setWebChromeClient(new WebChromeClient(){
   public Bitmap getDefaultVideoPoster(){
    Bitmap b=Bitmap.createBitmap(1,1,Bitmap.Config.ARGB_8888);b.eraseColor(bg);return b;
   }
   public void onShowCustomView(View view,CustomViewCallback callback){
    if(fullscreen!=null){callback.onCustomViewHidden();return;}
    fullscreen=view;fullscreenDone=callback;view.setBackgroundColor(0xff000000);
    ((ViewGroup)getWindow().getDecorView()).addView(view,new ViewGroup.LayoutParams(-1,-1));
    getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
   }
   public void onHideCustomView(){exitFullscreen();}
   public boolean onCreateWindow(WebView v,boolean dialog,boolean gesture,Message m){
    if(!gesture){
     if(blocking){blocked++;updateAdBadge();}
     return false;
    }
    // Handle user-tapped target="_blank" links (e.g. Google/Yandex search results) in this WebView.
    final WebView temp=new WebView(Main.this);
    temp.setWebViewClient(new WebViewClient(){
     boolean handled;
     void open(String target){
      if(handled||target==null)return;
      handled=true;
      String next=target.startsWith("http://")?"https://"+target.substring(7):target;
      if(!allowNewWindowUrl(next)){
       blocked++;updateAdBadge();
       temp.destroy();return;
      }
      if(Links.valid(next)&&web!=null){lastLoadedUrl=next;web.loadUrl(next);}
      temp.destroy();
     }
     public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest r){
      open(r.getUrl()==null?null:r.getUrl().toString());return true;
     }
     public void onPageStarted(WebView view,String url,Bitmap icon){open(url);}
    });
    WebView.WebViewTransport transport=(WebView.WebViewTransport)m.obj;
    transport.setWebView(temp);
    m.sendToTarget();
    return true;
   }
  });

  w.setWebViewClient(new WebViewClient(){
   public void onPageStarted(WebView view,String link,Bitmap icon){
    pageHost.set(Links.host(link));
    if(Links.valid(link)&&!link.equals(activePageUrl)){activeMediaSrc="";}
    view.evaluateJavascript(SPA_HOOK_JS,null);
    onBrowserUrl(link);
   }
   public void doUpdateVisitedHistory(WebView view,String link,boolean isReload){
    pageHost.set(Links.host(link));
    onBrowserUrl(link);
   }
   public void onPageFinished(WebView view,String link){
    pageHost.set(Links.host(link));
    view.evaluateJavascript(SPA_HOOK_JS,null);
    if(blocking){
     injectCss(view,YT_AD_CSS,"__lc_yt_css");
     if(!Filters.css.isEmpty())injectCss(view,Filters.css,"__lc_el_css");
     String site=Filters.siteCss(Links.host(link));
     if(!site.isEmpty())injectCss(view,site,"__lc_site_css");
    }
    onBrowserUrl(link);
   }
   public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest r){
    Uri u=r.getUrl();
    String raw=u==null?"":u.toString();
    String h=u==null?null:u.getHost(),p=u==null?null:u.getPath();
    if(blocking&&(Links.ad(h,p)||(!r.hasGesture()&&Filters.blocked(h,p,pageHost.get())))){
     blocked++;updateAdBadge();return true;
    }
    if(raw.startsWith("http://")&&r.isForMainFrame()){
     String upgraded="https://"+raw.substring(7);
     if(Links.valid(upgraded)){lastLoadedUrl=upgraded;view.loadUrl(upgraded);}
     return true;
    }
    // Keep navigation inside LocalClip (ignore intent:// or vnd.youtube:// redirects).
    if(!Links.valid(raw))return true;
    if(r.isForMainFrame())onBrowserUrl(raw);
    return false;
   }
   public WebResourceResponse shouldInterceptRequest(WebView view,WebResourceRequest r){
    Uri u=r.getUrl();
    if(blocking&&!r.isForMainFrame()&&u!=null&&Filters.blocked(u.getHost(),u.getPath(),pageHost.get())){
     runOnUiThread(()->{blocked++;updateAdBadge();});
     return new WebResourceResponse("text/plain","UTF-8",new java.io.ByteArrayInputStream(new byte[0]));
    }
    return null;
   }
  });
  w.setDownloadListener((link,agent,disposition,mime,size)->{
   if(Links.mp4(link)||"video/mp4".equalsIgnoreCase(mime)){
    activeMediaSrc=link;
    updateFloatDot();
    if(floatMenuBtn!=null)floatMenuBtn.setVisibility(View.VISIBLE);
   }
  });
 }

 void injectCss(WebView view,String css,String id){
  view.evaluateJavascript("(()=>{if(document.getElementById("+JSONObject.quote(id)+"))return;let s=document.createElement('style');s.id="+JSONObject.quote(id)+";s.textContent="+JSONObject.quote(css)+";(document.head||document.documentElement).appendChild(s);})()",null);
 }

 boolean isYouTubeUrl(String u){return "YouTube".equals(Links.platform(u));}

 void loadFeed(String target,int chipIdx){
  initBrowser();
  manualBarOverride=false;
  setTheaterMode(false);
  if(target.equals(lastLoadedUrl)&&web!=null&&web.getUrl()!=null)return;
  lastLoadedUrl=target;
  web.loadUrl(target);
 }

 void submitInput(String raw,boolean hideBar){
  String text=raw==null?"":raw.trim();
  if(text.isEmpty()){toast("Enter a search or video link");return;}
  if(hideBar){
   hideKeyboard();
   searchRow.setVisibility(View.GONE);
  }
  switchTab(0);
  initBrowser();
  manualBarOverride=false;
  String extracted=Links.extractUrl(text);
  if(!extracted.contains("://")&&extracted.contains(".")&&!extracted.contains(" "))extracted="https://"+extracted;
  if(Links.valid(extracted)){
   clipChip.setVisibility(View.GONE);
   String plat=Links.platform(extracted);
   if("YouTube".equals(plat)){
    String id=FastYouTube.videoId(extracted);
    if(id!=null){
     String mobileWatch="https://m.youtube.com/watch?v="+id;
     lastLoadedUrl=mobileWatch;
     web.loadUrl(mobileWatch);
     beginFetch(Links.videoLink(extracted),"YouTube",false);
     return;
    }
   }
   setTheaterMode(false);
   hideDock();
   cancelFetch();
   resetFound();
   activeVideoUrl=Links.videoLink(extracted);
   activePageUrl=extracted;
   lastLoadedUrl=extracted;
   web.loadUrl(extracted);
   if(Links.mp4(extracted)){
    addDetected(extracted,false);
    setTheaterMode(true);
    return;
   }
   updateFloatDot();
   if(floatMenuBtn!=null)floatMenuBtn.setVisibility(View.VISIBLE);
   return;
  }
  // Keyword search directly inside YouTube!
  setTheaterMode(false);
  hideDock();
  cancelFetch();
  resetFound();
  activeVideoUrl="";
  try{
   String q="https://m.youtube.com/results?search_query="+URLEncoder.encode(text,"UTF-8");
   lastLoadedUrl=q;
   web.loadUrl(q);
   toast("Searching YouTube…");
  }catch(Exception ignored){}
 }

 void onMediaDetected(String target,boolean playing,String pageUrl){
  if(pageUrl!=null&&Links.valid(pageUrl))activePageUrl=pageUrl;
  String candidate=target!=null&&Links.valid(target)?target:activePageUrl;
  if(!Links.valid(candidate))return;
  boolean ytVideo=isYouTubeVideoUrl(candidate);
  boolean directStream=Links.mp4(candidate)||Links.hls(candidate);
  String lockedVideo=ytVideo?Links.videoLink(candidate):(directStream?activePageUrl:Links.videoLink(candidate));
  if(!Links.valid(lockedVideo))lockedVideo=Links.videoLink(candidate);
  boolean changed=!lockedVideo.equals(activeVideoUrl)||(directStream&&!candidate.equals(activeMediaSrc));
  if(changed){
   cancelFetch();
   resetFound();
   hideDock();
   waiting=0;
   activeVideoUrl=lockedVideo;
   activeMediaSrc=directStream?candidate:"";
   manualBarOverride=false;
  }
  if(playing){
   setTheaterMode(true);
   updateFloatDot();
   if(floatMenuBtn!=null)floatMenuBtn.setVisibility(View.VISIBLE);
  }
 }

 void onBrowserUrl(String raw){
  if(!Links.valid(raw))return;
  activePageUrl=raw;
  if(isYouTubeUrl(raw)){
   String id=FastYouTube.videoId(raw);
   if(id!=null){
    String canonical=Links.videoLink(raw);
    if(!canonical.equals(activeVideoUrl)){
     cancelFetch();
     resetFound();
     hideDock();
     waiting=0;
     activeVideoUrl=canonical;
     activeMediaSrc="";
     manualBarOverride=false;
     setTheaterMode(true);
     updateFloatDot();
     if(floatMenuBtn!=null)floatMenuBtn.setVisibility(View.VISIBLE);
    }
   }else{
    // User returned to YouTube home / search / feed — show bars & hide dock cleanly.
    if(waiting==0&&!activeVideoUrl.isEmpty()){
     cancelFetch();
     resetFound();
     activeVideoUrl="";
     activeMediaSrc="";
     hideDock();
     manualBarOverride=false;
     setTheaterMode(false);
    }else if(immersive){
     manualBarOverride=false;
     setTheaterMode(false);
    }
   }
  }
 }

 void showVideoMenuSheet(){
  if(videoMenuDialog!=null&&videoMenuDialog.isShowing())return;
  String current=activeVideoUrl;
  if(current.isEmpty()&&!activePageUrl.isEmpty())current=Links.videoLink(activePageUrl);
  if(current.isEmpty()&&web!=null&&web.getUrl()!=null)current=Links.videoLink(web.getUrl());
  final String targetUrl=current;
  String plat=Links.platform(targetUrl);
  String sourceLabel=plat.isEmpty()?(Links.host(targetUrl).isEmpty()?"Current video":Links.host(targetUrl)):plat;

  Dialog d=new Dialog(this);videoMenuDialog=d;d.requestWindowFeature(Window.FEATURE_NO_TITLE);
  LinearLayout sheet=new LinearLayout(this);sheet.setOrientation(LinearLayout.VERTICAL);
  sheet.setPadding(dp(16),dp(10),dp(16),dp(20));
  sheet.setBackground(box(panel,22));

  View handle=new View(this);handle.setBackground(pill(0xff555555));
  LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(dp(40),dp(4));hp.gravity=Gravity.CENTER_HORIZONTAL;hp.bottomMargin=dp(12);
  sheet.addView(handle,hp);

  String headerText=found.isEmpty()?("Playing on "+sourceLabel):info.get(found.get(index))!=null?info.get(found.get(index)).optString("title","Playing on "+sourceLabel):"Playing on "+sourceLabel;
  TextView title=label(headerText,16,ink);title.setTypeface(Typeface.DEFAULT_BOLD);title.setMaxLines(2);title.setEllipsize(TextUtils.TruncateAt.END);
  sheet.addView(title);
  TextView sub=label(found.isEmpty()?"Tap Download to generate link for this video":(specs(index)+" • "+sourceLabel),12,dim);
  sub.setPadding(dp(4),0,dp(4),dp(10));
  sheet.addView(sub);

  View div=new View(this);div.setBackgroundColor(0xff333333);
  LinearLayout.LayoutParams dvp=new LinearLayout.LayoutParams(-1,dp(1));dvp.bottomMargin=dp(6);
  sheet.addView(div,dvp);

  sheet.addView(sheetRow("↓",found.isEmpty()?"Download (generate link)":"Download "+shortQuality(index),found.isEmpty()?"Fetch exact stream for this playing video":"Save directly to Downloads/LocalClip",v->{
   d.dismiss();
   if(!found.isEmpty()&&targetUrl.equals(activeVideoUrl)){requestSave(1);return;}
   if(Links.valid(targetUrl)){
    beginFetch(targetUrl,plat.isEmpty()?"Website":plat,false);
    waiting=1;
    showDock();
    dockStatus.setText("Video queued • generating link…");
   }else toast("Play a video first");
  }));
  sheet.addView(sheetRow("♪","Download MP3","Audio only from this playing video",v->{
   d.dismiss();
   if(!found.isEmpty()&&targetUrl.equals(activeVideoUrl)){requestSave(2);return;}
   if(Links.valid(targetUrl)){
    beginFetch(targetUrl,plat.isEmpty()?"Website":plat,false);
    waiting=2;
    showDock();
    dockStatus.setText("MP3 queued • generating link…");
   }else toast("Play a video first");
  }));
  sheet.addView(sheetRow("◎","Video quality",found.size()>1?"Choose resolution ("+found.size()+" available)":"Auto best playable H.264/AAC MP4",v->{
   d.dismiss();
   if(!found.isEmpty()&&targetUrl.equals(activeVideoUrl))pick();
   else if(Links.valid(targetUrl)){beginFetch(targetUrl,plat.isEmpty()?"Website":plat,false);showDock();}
  }));
  sheet.addView(sheetRow("⟳","Refresh stream","Re-check this playing video",v->{
   d.dismiss();
   if(Links.valid(targetUrl)){beginFetch(targetUrl,plat.isEmpty()?"Website":plat,true);showDock();}
  }));
  sheet.addView(sheetRow("☰",immersive?"Show top & bottom bars":"Hide top & bottom bars","Switch between clean theater view and full app",v->{
   d.dismiss();
   if(immersive){manualBarOverride=true;setTheaterMode(false);}
   else{manualBarOverride=false;setTheaterMode(true);}
  }));
  sheet.addView(sheetRow("↗","Open in browser","Open current video link in Chrome",v->{
   d.dismiss();
   if(Links.valid(targetUrl)){
    Intent i=new Intent(Intent.ACTION_VIEW,Uri.parse(targetUrl)).setPackage("com.android.chrome");
    try{startActivity(i);}catch(Exception e){try{startActivity(i.setPackage(null));}catch(Exception x){toast("No browser found");}}
   }
  }));

  d.setContentView(sheet);
  Window win=d.getWindow();win.setBackgroundDrawableResource(android.R.color.transparent);win.setGravity(Gravity.BOTTOM);win.setDimAmount(0.65f);
  d.show();win.setLayout(-1,-2);
  sheetIn(sheet);
 }

 void resetFound(){
  if(picker!=null)picker.dismiss();
  info.clear();found.clear();index=0;lastElapsedMs=0;
  updateFloatDot();
 }

 void cancelFetch(){
  if(resolver!=null){resolver.stop();resolver=null;}
  looking.setVisibility(View.GONE);
  stopPulse();
 }

 void rescanCurrent(){
  if(activeVideoUrl.isEmpty()&&web!=null&&web.getUrl()!=null)activeVideoUrl=Links.videoLink(web.getUrl());
  if(activeVideoUrl.isEmpty()){toast("Open a video first");return;}
  String plat=Links.platform(activeVideoUrl);
  beginFetch(activeVideoUrl,plat.isEmpty()?"Website":plat,true);
 }

 void beginFetch(String input,String platform,boolean fresh){
  cancelFetch();
  resetFound();
  activeVideoUrl=input;
  waiting=0;
  dockTitle.setText("YouTube".equals(platform)?"Generating download link…":"Checking "+platform+"…");
  dockStatus.setText("Fetching best playable quality…");
  dockDownload.setText("Preparing…");
  dockQuality.setText("Auto ▾");
  dockQuality.setEnabled(false);
  showDock();
  startPulse();

  if(!fresh){
   try{
    JSONArray hit=Resolver.cached(input);
    if(hit!=null&&hit.length()>0){
     applyItems(hit);
     if(!found.isEmpty()){
      lastElapsedMs=0;stopPulse();showResult();return;
     }
    }
   }catch(JSONException ignored){}
  }

  String ytId="YouTube".equals(platform)?FastYouTube.videoId(input):null;
  Resolver task=new Resolver();resolver=task;checking=ytId!=null?"YouTube":platform;
  lookupStart=SystemClock.elapsedRealtime();
  looking.setVisibility(View.VISIBLE);

  final String mediaSnap=activeMediaSrc;
  final String pageSnap=activePageUrl;
  new Thread(()->{
   JSONArray results=null;
   JSONArray fastFallback=null;
   if(ytId!=null){
    try{
     JSONArray fast=new FastYouTube().resolve(input,()->task.stopped);
     if(fast!=null&&fast.length()>0){
      fastFallback=fast;
      if(fast.length()>=2&&FastYouTube.maxQuality(fast)>=720){
       results=fast;Resolver.remember(input,fast);
      }
     }
    }catch(Exception ignored){}
   }
   if((results==null||results.length()==0)&&!task.stopped){
    if(ytId!=null)runOnUiThread(()->{
     if(resolver==task&&!isDestroyed())dockStatus.setText("Fetching all qualities…");
    });
    try{
     JSONArray full=task.find(getApplicationContext(),input,fresh);
     if(full!=null&&full.length()>0)results=full;
    }catch(Exception ignored){}
   }
   if((results==null||results.length()==0)&&fastFallback!=null&&fastFallback.length()>0){
    results=fastFallback;
    Resolver.remember(input,fastFallback);
   }
   if((results==null||results.length()==0)&&!task.stopped&&ytId==null&&Links.valid(mediaSnap)){
    try{
     boolean isHls=Links.hls(mediaSnap);
     JSONObject hdr=new JSONObject();
     if(Links.valid(pageSnap)){
      hdr.put("Referer",pageSnap);
      String h=Links.host(pageSnap);
      if(!h.isEmpty())hdr.put("Origin","https://"+h);
     }
     JSONObject entry=new JSONObject()
      .put("url",mediaSnap)
      .put("label",isHls?"HLS":"MP4")
      .put("title",Links.host(pageSnap).isEmpty()?"Playing video":Links.host(pageSnap)+" video")
      .put("headers",hdr);
     if(isHls)entry.put("hls",true).put("verify",true);
     results=new JSONArray().put(entry);
    }catch(JSONException ignored){}
   }
   final JSONArray items=results;
   final long elapsed=SystemClock.elapsedRealtime()-lookupStart;
   runOnUiThread(()->{
    if(resolver!=task||isDestroyed())return;
    resolver=null;
    looking.setVisibility(View.GONE);
    stopPulse();
    lastElapsedMs=elapsed;
    applyItems(items);
    int choice=waiting;waiting=0;
    if(!found.isEmpty()){
     showResult();
     pop(dockDownload);
     if(choice!=0)saveChoice(choice);
    }else{
     dockTitle.setText("Tap ⟳ to retry");
     dockStatus.setText("No playable stream found yet");
     dockDownload.setText("Retry");
     dockQuality.setText("Quality");
     dockQuality.setEnabled(false);
    }
   });
  }).start();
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

 void addDetected(String u,boolean isHls){
  if(!Links.valid(u)||(blocking&&Links.ad(Links.host(u),Uri.parse(u).getPath()))||found.contains(u)||found.size()>=40)return;
  if(isHls){
   try{info.put(u,new JSONObject().put("url",u).put("label","HLS").put("title","Stream video").put("hls",true).put("verify",true));}catch(JSONException ignored){}
  }
  found.add(u);
  showDock();
  showResult();
 }

 void inspectPage(WebView w){
  final String pageUrl=w.getUrl();
  if(!Links.publicPage(pageUrl)||isYouTubeUrl(pageUrl))return;
  final long ticket=browserTicket;
  w.evaluateJavascript("Array.from(document.querySelectorAll('video,video source,meta[property=\"og:video\"],meta[property=\"og:video:url\"],meta[property=\"og:video:secure_url\"]')).slice(0,25).map(v=>[v.currentSrc||v.src||v.content,v.type||''])",value->{
   if(ticket!=browserTicket||web!=w||!pageUrl.equals(w.getUrl())||value==null)return;
   try{
    JSONArray a=new JSONArray(value);
    for(int i=0;i<a.length();i++){
     JSONArray item=a.getJSONArray(i);String link=item.getString(0);
     if(Links.publicPage(link)&&(Links.mp4(link)||item.optString(1).equalsIgnoreCase("video/mp4")))addDetected(link,false);
    }
   }catch(JSONException ignored){}
  });
 }

 String qualityLabel(int n){
  JSONObject x=info.get(found.get(n));if(x==null)return "Original";
  int q=x.optInt("quality");
  return q==0?"Original":q+"p"+(q>=4320?" 8K":q>=2160?" 4K":q>=1440?" QHD":q>=1080?" HD":q>=720?" HD":"");
 }
 String shortQuality(int n){
  JSONObject x=info.get(found.get(n));if(x==null)return "MP4";
  int q=x.optInt("quality");
  return q==0?(x.optBoolean("hls")?"HLS":"MP4"):q+"p";
 }
 String specs(int n){
  JSONObject x=info.get(found.get(n));if(x==null)return Links.host(found.get(n));
  int w=x.optInt("width"),h=x.optInt("height");long bytes=x.optLong("size");
  return (w>0&&h>0?w+"×"+h+" • ":"")+(x.optBoolean("hls")?"HLS→MP4":"MP4")+(bytes>0?" • ~"+android.text.format.Formatter.formatShortFileSize(this,bytes):"");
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
  updateFloatDot();
 }

 void requestSave(int type){
  if(type==1&&VideoJob.active!=null){manage();return;}
  if(type==2&&AudioJob.busy){toast("MP3 conversion already running");return;}
  if(!found.isEmpty()){waiting=0;saveChoice(type);return;}
  if(resolver!=null){
   waiting=(waiting==type)?0:type;
   dockStatus.setText(waiting==0?"Fetching best playable quality…":(waiting==1?"Video":"MP3")+" queued • tap again to cancel");
   return;
  }
  rescanCurrent();
  waiting=type;
 }

 void saveChoice(int type){
  if(type==1){download();return;}
  if(type!=2||found.isEmpty())return;
  String link=found.get(index);JSONObject obj=info.get(link);
  boolean dedicated=obj!=null&&Links.valid(obj.optString("sound"));
  JSONObject h=obj==null?null:obj.optJSONObject(dedicated?"soundHeaders":"headers");
  if(dedicated)link=obj.optString("sound");
  audio(Uri.parse(link),h==null?"{}":h.toString(),dedicated,!dedicated&&obj!=null&&obj.optBoolean("hls"));
 }

 void download(){
  if(VideoJob.active!=null){manage();return;}
  try{
   if(Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=0&&!getPreferences(0).getBoolean("asked",false)){
    getPreferences(0).edit().putBoolean("asked",true).apply();
    requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},9);
   }
   String link=found.get(index);JSONObject item=info.get(link);if(item==null)item=new JSONObject().put("url",link);
   startForegroundService(new Intent(this,VideoJob.class).putExtra("item",item.toString()));
   toast("Downloading "+shortQuality(index)+"…");
  }catch(Exception e){toast("Could not start download");}
 }

 void audio(Uri u,String h,boolean dedicated,boolean hls){
  if(AudioJob.busy){toast("One conversion already running");return;}
  if(Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=0&&!getPreferences(0).getBoolean("asked",false)){
   getPreferences(0).edit().putBoolean("asked",true).apply();
   requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},9);
  }
  try{
   startForegroundService(new Intent(this,AudioJob.class).setData(u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).putExtra("headers",h).putExtra("dedicated",dedicated||hls).putExtra("hls",hls));
   toast("Converting to MP3…");
  }catch(Exception e){toast("Could not start MP3 conversion");}
 }

 void pick(){
  if(found.isEmpty())return;
  Dialog d=new Dialog(this);picker=d;d.requestWindowFeature(Window.FEATURE_NO_TITLE);
  LinearLayout sheet=new LinearLayout(this);sheet.setOrientation(LinearLayout.VERTICAL);
  sheet.setPadding(dp(16),dp(10),dp(16),dp(18));sheet.setBackground(box(panel,20));
  View handle=new View(this);handle.setBackground(pill(0xff555555));
  LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(dp(40),dp(4));hp.gravity=Gravity.CENTER_HORIZONTAL;hp.bottomMargin=dp(12);
  sheet.addView(handle,hp);
  TextView title=label("Download quality",19,ink);title.setTypeface(Typeface.DEFAULT_BOLD);sheet.addView(title);
  sheet.addView(label("H.264 + AAC MP4 prioritized for smooth playback",12,dim));
  ScrollView sc=new ScrollView(this);LinearLayout options=new LinearLayout(this);options.setOrientation(LinearLayout.VERTICAL);sc.addView(options);
  for(int n=0;n<found.size();n++){
   final int sel=n;boolean active=(n==index);
   LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
   row.setPadding(dp(12),dp(9),dp(12),dp(9));
   GradientDrawable rb=box(active?0xff323232:0xff181818,12);
   if(active)rb.setStroke(dp(1),0xffffffff);
   row.setBackground(rb);
   LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);
   TextView q=label(qualityLabel(n),15,active?0xffffffff:ink);q.setTypeface(Typeface.DEFAULT_BOLD);col.addView(q);
   TextView m=label(specs(n),12,dim);col.addView(m);
   row.addView(col,new LinearLayout.LayoutParams(0,-2,1));
   row.addView(label(active?"✓":"○",18,active?0xffffffff:dim));
   row.setOnClickListener(v->{index=sel;showResult();d.dismiss();});
   LinearLayout.LayoutParams rlp=new LinearLayout.LayoutParams(-1,-2);rlp.topMargin=dp(7);
   options.addView(row,rlp);
  }
  sheet.addView(sc,new LinearLayout.LayoutParams(-1,Math.min(dp(found.size()*72),getResources().getDisplayMetrics().heightPixels/2)));
  d.setContentView(sheet);
  Window win=d.getWindow();win.setBackgroundDrawableResource(android.R.color.transparent);win.setGravity(Gravity.BOTTOM);win.setDimAmount(0.65f);
  d.show();win.setLayout(-1,-2);
  sheetIn(sheet);
 }

 // YouTube-style Profile / You Bottom Sheet: Ad Block prominently on top + all tools/settings below!
 void showProfileSheet(){
  if(profileDialog!=null&&profileDialog.isShowing())return;
  Dialog d=new Dialog(this);profileDialog=d;d.requestWindowFeature(Window.FEATURE_NO_TITLE);
  LinearLayout sheet=new LinearLayout(this);sheet.setOrientation(LinearLayout.VERTICAL);
  sheet.setPadding(dp(16),dp(10),dp(16),dp(20));
  sheet.setBackground(box(panel,22));

  View handle=new View(this);handle.setBackground(pill(0xff555555));
  LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(dp(40),dp(4));hp.gravity=Gravity.CENTER_HORIZONTAL;hp.bottomMargin=dp(14);
  sheet.addView(handle,hp);

  // Profile Header
  LinearLayout prof=new LinearLayout(this);prof.setGravity(Gravity.CENTER_VERTICAL);
  prof.setPadding(0,0,0,dp(12));
  TextView av=new TextView(this);av.setText("L");av.setTextColor(0xffffffff);av.setTextSize(20);
  av.setTypeface(Typeface.DEFAULT_BOLD);av.setGravity(Gravity.CENTER);av.setBackground(circle(ytRed));
  prof.addView(av,dp(44),dp(44));
  LinearLayout pcol=new LinearLayout(this);pcol.setOrientation(LinearLayout.VERTICAL);pcol.setPadding(dp(12),0,0,0);
  TextView pn=label("LocalClip",18,ink);pn.setTypeface(Typeface.DEFAULT_BOLD);pcol.addView(pn);
  pcol.addView(label("uBlock Origin + EasyList • v6.0",12,dim));
  prof.addView(pcol,new LinearLayout.LayoutParams(0,-2,1));
  sheet.addView(prof);

  // TOP PROMINENT CARD: Ad Block Switch (as requested!)
  LinearLayout adCard=new LinearLayout(this);adCard.setGravity(Gravity.CENTER_VERTICAL);
  adCard.setBackground(box(0xff2c2c2c,14));adCard.setPadding(dp(14),dp(12),dp(12),dp(12));
  LinearLayout adCol=new LinearLayout(this);adCol.setOrientation(LinearLayout.VERTICAL);
  TextView adTitle=label("🛡  Ad Block (uBlock Origin)",15,ink);adTitle.setTypeface(Typeface.DEFAULT_BOLD);adCol.addView(adTitle);
  adBadge=label(blocking?blocked+" blocked • In-app YouTube & browser":"Off",12,dim);adCol.addView(adBadge);
  adCard.addView(adCol,new LinearLayout.LayoutParams(0,-2,1));
  Switch adSw=new Switch(this);adSw.setChecked(blocking);
  adSw.setThumbTintList(ColorStateList.valueOf(blocking?0xffffffff:dim));
  adSw.setOnCheckedChangeListener((b,on)->{
   blocking=on;
   adSw.setThumbTintList(ColorStateList.valueOf(on?0xffffffff:dim));
   getPreferences(0).edit().putBoolean("block",on).apply();
   updateAdBadge();
   if(web!=null)web.reload();
  });
  adCard.addView(adSw);
  sheet.addView(adCard);

  // Single compact quick-action row right under Ad Block!
  LinearLayout quickRow=new LinearLayout(this);quickRow.setPadding(0,dp(12),0,dp(6));
  actionPill(quickRow,"🔗 Link",false,v->{d.dismiss();openSearch(true);});
  actionPill(quickRow,"♪ File→MP3",false,v->{d.dismiss();openFileMp3();});
  actionPill(quickRow,"WhatsApp",false,v->{d.dismiss();LocalMedia.menu(this);});
  sheet.addView(quickRow);

  // Clean Settings List Rows
  View div=new View(this);div.setBackgroundColor(0xff333333);
  LinearLayout.LayoutParams dpLine=new LinearLayout.LayoutParams(-1,dp(1));dpLine.topMargin=dp(6);dpLine.bottomMargin=dp(6);
  sheet.addView(div,dpLine);

  sheet.addView(sheetSwitchRow("Third-party cookies","Needed by some embedded players",thirdParty,(b,on)->{
   thirdParty=on;
   if(web!=null){CookieManager.getInstance().setAcceptThirdPartyCookies(web,on);web.reload();}
  }));
  sheet.addView(sheetRow("↓","Downloads library","Saved videos & MP3s",v->{d.dismiss();switchTab(2);}));
  sheet.addView(sheetRow("⟳","Refresh page","Reload current screen",v->{d.dismiss();if(web!=null)web.reload();}));
  sheet.addView(sheetRow("ⓘ","Supported sites","YouTube, IG, FB, X, TikTok, Reddit & more",v->{
   d.dismiss();
   new AlertDialog.Builder(this).setTitle("Supported links")
    .setMessage("Browse YouTube directly and tap any video to auto-fetch download links. Also supports pasting public links from Instagram, Facebook, X, Pinterest, Reddit, Vimeo, Dailymotion, LinkedIn, Snapchat Spotlight, TikTok, Telegram, and direct MP4/HLS pages.")
    .setPositiveButton("Done",null).show();
  }));

  d.setContentView(sheet);
  Window win=d.getWindow();win.setBackgroundDrawableResource(android.R.color.transparent);win.setGravity(Gravity.BOTTOM);win.setDimAmount(0.65f);
  d.show();win.setLayout(-1,-2);
  sheetIn(sheet);
 }

 LinearLayout sheetRow(String icon,String title,String sub,View.OnClickListener fn){
  LinearLayout r=new LinearLayout(this);r.setGravity(Gravity.CENTER_VERTICAL);
  r.setPadding(dp(6),dp(10),dp(6),dp(10));
  TextView ic=new TextView(this);ic.setText(icon);ic.setTextSize(17);ic.setTextColor(ink);ic.setGravity(Gravity.CENTER);
  r.addView(ic,dp(34),dp(34));
  LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);col.setPadding(dp(8),0,0,0);
  TextView t=new TextView(this);t.setText(title);t.setTextSize(14);t.setTextColor(ink);col.addView(t);
  TextView s=new TextView(this);s.setText(sub);s.setTextSize(11);s.setTextColor(dim);col.addView(s);
  r.addView(col,new LinearLayout.LayoutParams(0,-2,1));
  r.setOnClickListener(fn);
  return r;
 }

 LinearLayout sheetSwitchRow(String title,String sub,boolean on,CompoundButton.OnCheckedChangeListener fn){
  LinearLayout r=new LinearLayout(this);r.setGravity(Gravity.CENTER_VERTICAL);
  r.setPadding(dp(12),dp(8),dp(8),dp(8));
  LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);
  TextView t=new TextView(this);t.setText(title);t.setTextSize(14);t.setTextColor(ink);col.addView(t);
  TextView s=new TextView(this);s.setText(sub);s.setTextSize(11);s.setTextColor(dim);col.addView(s);
  r.addView(col,new LinearLayout.LayoutParams(0,-2,1));
  Switch sw=new Switch(this);sw.setChecked(on);sw.setOnCheckedChangeListener(fn);
  r.addView(sw);
  return r;
 }

 void openFileMp3(){
  try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("video/*"),42);}
  catch(Exception e){toast("No file picker available");}
 }

 void updateAdBadge(){
  if(adBadge!=null)adBadge.setText(blocking?blocked+" blocked • In-app YouTube & browser":"Off");
 }

 void manage(){
  Transfer t=VideoJob.active;
  if(t==null){if(VideoJob.saved!=null)LibraryPage.open(this,VideoJob.saved,"video/mp4");else VideoJob.result="";return;}
  boolean canPause=!VideoJob.merging;
  new AlertDialog.Builder(this).setTitle("Video transfer").setItems(canPause?new String[]{t.paused?"Resume":"Pause","Cancel download"}:new String[]{"Cancel merge"},(d,n)->{
   if(!canPause||n==1){t.cancelled=true;t.paused=false;}
   else if(!VideoJob.merging)t.paused=!t.paused;
  }).show();
 }

 final Runnable refresh=new Runnable(){public void run(){
  Transfer running=VideoJob.active;
  boolean live=(running!=null);
  String state=VideoJob.display();
  String msg=AudioJob.display();
  boolean showBar=live||!state.isEmpty()||!msg.isEmpty();
  transferBar.setVisibility(showBar?View.VISIBLE:View.GONE);
  if(live){
   int pct=running.percent;
   meter.setVisibility(View.VISIBLE);
   meter.setIndeterminate(pct<0);
   if(pct>=0)meter.setProgress(pct,true);
   transferText.setTextColor(ink);
   transferText.setText((running.paused?"Paused • ":VideoJob.merging?"Finishing • ":"Downloading • ")+state+"   ›");
  }else if(!state.isEmpty()){
   meter.setVisibility(View.GONE);
   transferText.setTextColor(VideoJob.saved!=null?mint:0xffffbd94);
   transferText.setText(VideoJob.saved!=null?"Video saved • Tap to play ↗":state+"   ×");
  }else{
   meter.setVisibility(View.GONE);
   transferText.setText("");
  }
  mp3Text.setVisibility(msg.isEmpty()?View.GONE:View.VISIBLE);
  if(!msg.isEmpty())mp3Text.setText(msg+(AudioJob.busy?" • Tap to cancel":AudioJob.saved!=null?" • Play ↗":" ×"));
  if(lastVideo!=VideoJob.saved||lastAudio!=AudioJob.saved){
   lastVideo=VideoJob.saved;lastAudio=AudioJob.saved;
   if(library.getVisibility()==View.VISIBLE)library.load();
  }
  transferBar.postDelayed(this,500);
 }};

 void exitFullscreen(){
  if(fullscreen==null)return;
  ((ViewGroup)getWindow().getDecorView()).removeView(fullscreen);fullscreen=null;
  getWindow().getDecorView().setSystemUiVisibility(0);
  WebChromeClient.CustomViewCallback done=fullscreenDone;fullscreenDone=null;if(done!=null)done.onCustomViewHidden();
 }

 void checkClipboard(){
  try{
   ClipboardManager c=getSystemService(ClipboardManager.class);
   if(c==null||!c.hasPrimaryClip())return;
   ClipData d=c.getPrimaryClip();
   if(d==null||d.getItemCount()==0)return;
   String link=Links.extractUrl(d.getItemAt(0).coerceToText(this));
   if(!Links.valid(link)||link.equals(activeVideoUrl)||link.equals(lastOfferedClip))return;
   String plat=Links.platform(link);
   if(plat.isEmpty()&&!Links.mp4(link))return;
   lastOfferedClip=link;
   clipOffer=link;
   clipChip.setText("Copied "+(plat.isEmpty()?"video":plat)+" link  •  Tap to open & fetch  ›");
   clipChip.setVisibility(View.VISIBLE);
   clipChip.setAlpha(0f);clipChip.animate().alpha(1f).setDuration(200).start();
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
   if(request==42)audio(i.getData(),"{}",false,false);
  }
 }
 public void onBackPressed(){
  if(fullscreen!=null)exitFullscreen();
  else if(searchRow.getVisibility()==View.VISIBLE){toggleSearch();}
  else if(library.getVisibility()==View.VISIBLE){switchTab(0);}
  else if(web!=null&&web.canGoBack()){manualBarOverride=false;setTheaterMode(false);web.goBack();}
  else if(immersive){manualBarOverride=true;setTheaterMode(false);}
  else super.onBackPressed();
 }
 protected void onPause(){if(web!=null)web.onPause();waiting=0;super.onPause();}
 protected void onResume(){super.onResume();Resolver.warmAsync(this);if(web!=null)web.onResume();if(library.getVisibility()==View.VISIBLE)library.load();url.post(this::checkClipboard);}
 protected void onDestroy(){transferBar.removeCallbacks(refresh);stopPulse();cancelFetch();library.pool.shutdownNow();if(web!=null){WebView old=web;web=null;browserHost.removeView(old);old.stopLoading();old.destroy();}super.onDestroy();}
}
