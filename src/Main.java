package app.localclip.mp4;
import android.app.*;
import android.os.*;
import android.content.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import android.webkit.*;
import org.json.*;
import java.util.*;
public class Main extends Activity {
 final int bg=0xff090f1d, panel=0xff172339, mint=0xff5ef1d0, ink=0xffeff6ff, dim=0xffabc2d6;
 EditText url; TextView status,details; LinearLayout root,actions; Button choose,saveVideo;
 volatile boolean blocking; Switch toggle; TextView count; int blocked; LinearLayout footer,extra; Resolver resolver;
 HashMap<String,JSONObject> info=new HashMap<>();
 WebView web; ArrayList<String> found=new ArrayList<>(); int index;
 int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 GradientDrawable box(int color){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(14));return g;}
 LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setGravity(Gravity.CENTER_VERTICAL);root.addView(l,-1,-2);return l;}
 TextView label(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextColor(color);t.setTextSize(size);t.setPadding(dp(4),dp(7),dp(4),dp(7));return t;}
 Button button(LinearLayout l,String s,boolean primary,View.OnClickListener f){
  Button b=new Button(this);b.setAllCaps(false);b.setText(s);b.setTextSize(14);b.setTextColor(primary?bg:ink);b.setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));b.setPadding(dp(5),0,dp(5),0);b.setBackground(primary?blend(mint,0xff54d6ed):box(panel));b.setOnClickListener(f);
  LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(48),1);p.setMargins(dp(3),dp(4),dp(3),dp(4));l.addView(b,p);return b;
 }
 ScrollView home; LibraryPage library; Button homeTab,filesTab,find;
 LinearLayout dash;TextView heading,sub;Orbit orbit;ProgressBar meter,looking;
 Uri lastVideo,lastAudio;
 GradientDrawable blend(int a,int b){
  GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{a,b});g.setCornerRadius(dp(19));return g;
 }
 void tab(boolean files){
  home.setVisibility(files?8:0);library.setVisibility(files?0:8);
  homeTab.setTextColor(files?dim:mint);filesTab.setTextColor(files?mint:dim);
  homeTab.setBackground(box(files?bg:0xff133438));filesTab.setBackground(box(files?0xff133438:bg));
  if(files){getSystemService(InputMethodManager.class).hideSoftInputFromWindow(url.getWindowToken(),0);library.load();}
 }
 View fullscreen; WebChromeClient.CustomViewCallback fullscreenDone;
 void exitFullscreen(){
  if(fullscreen==null)return;
  ((ViewGroup)getWindow().getDecorView()).removeView(fullscreen);fullscreen=null;
  getWindow().getDecorView().setSystemUiVisibility(0);
  WebChromeClient.CustomViewCallback done=fullscreenDone;fullscreenDone=null;if(done!=null)done.onCustomViewHidden();
 }
 public void onBackPressed(){if(fullscreen!=null)exitFullscreen();else if(library.getVisibility()==0)tab(false);else if(web!=null)clear();else super.onBackPressed();}
 String quality(int n){
  JSONObject x=info.get(found.get(n));if(x==null)return "Original";
  int q=x.optInt("quality");
  if(q==0)return "Original";
  return q+"p"+(q>=4320?"  8K":q>=2160?"  4K":q>=1440?"  QHD":q>=1080?"  Full HD":q>=720?"  HD":"");
 }
 String specs(int n){
  JSONObject x=info.get(found.get(n));if(x==null)return name(n);
  int w=x.optInt("width"),h=x.optInt("height");long bytes=x.optLong("size");
  return (w>0&&h>0?w+" × "+h+"   •   ":"")+(x.optBoolean("hls")?"HLS → MP4":"MP4")+(bytes>0?"   •   ~"+android.text.format.Formatter.formatShortFileSize(this,bytes):"");
 }
 Dialog picker;
 void pick(){
  if(found.isEmpty())return;
  Dialog d=new Dialog(this);picker=d;d.requestWindowFeature(Window.FEATURE_NO_TITLE);
  LinearLayout sheet=new LinearLayout(this);sheet.setOrientation(LinearLayout.VERTICAL);sheet.setPadding(dp(18),dp(15),dp(18),dp(18));sheet.setBackground(box(0xff101b2e));
  TextView title=label("Video quality",23,ink);title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);sheet.addView(title);
  sheet.addView(label("Audio included automatically when available",13,dim));
  ScrollView sc=new ScrollView(this);LinearLayout options=new LinearLayout(this);options.setOrientation(LinearLayout.VERTICAL);sc.addView(options);
  for(int n=0;n<found.size();n++){
   final int selected=n;boolean active=n==index;
   LinearLayout item=new LinearLayout(this);item.setGravity(Gravity.CENTER_VERTICAL);item.setPadding(dp(12),dp(6),dp(10),dp(8));
   GradientDrawable b=box(active?0xff12373c:panel);b.setStroke(dp(1),active?mint:0xff28374e);item.setBackground(b);
   LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);
   TextView q=label(quality(n),17,active?mint:ink);q.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);col.addView(q);
   TextView meta=label(specs(n),13,dim);meta.setPadding(dp(4),0,0,dp(2));meta.setMaxLines(2);col.addView(meta);
   if(found.size()>1&&info.get(found.get(n))!=null&&!info.get(found.get(n)).optString("title").equals(info.get(found.get(0))==null?"":info.get(found.get(0)).optString("title")))col.addView(label(info.get(found.get(n)).optString("title"),12,dim));
   item.addView(col,new LinearLayout.LayoutParams(0,-2,1));item.addView(label(active?"✓":"○",22,active?mint:dim));
   item.setOnClickListener(v->{index=selected;showResult();d.dismiss();});
   LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(8);options.addView(item,lp);
  }
  sheet.addView(sc,new LinearLayout.LayoutParams(-1,Math.min(dp(found.size()*102),getResources().getDisplayMetrics().heightPixels/2)));
  LinearLayout close=new LinearLayout(this);sheet.addView(close);button(close,"Done",true,v->d.dismiss());
  d.setContentView(sheet);Window win=d.getWindow();win.setBackgroundDrawableResource(android.R.color.transparent);win.setGravity(Gravity.BOTTOM);win.setDimAmount(.65f);d.show();win.setLayout(-1,-2);
 }
 public void onCreate(Bundle state){
  super.onCreate(state);getWindow().setStatusBarColor(bg);getWindow().setNavigationBarColor(bg);
  LinearLayout outer=new LinearLayout(this);outer.setBackgroundColor(bg);outer.setOrientation(LinearLayout.VERTICAL);outer.setPadding(dp(15),dp(6),dp(15),dp(6));setContentView(outer);
  LinearLayout brand=new LinearLayout(this);brand.setGravity(Gravity.CENTER_VERTICAL);outer.addView(brand,-1,dp(48));
  TextView mark=label("▶",17,bg);mark.setBackground(blend(mint,0xff5eb5ff));mark.setGravity(Gravity.CENTER);mark.setPadding(0,0,0,0);brand.addView(mark,dp(33),dp(33));
  TextView wordmark=label(" LocalClip",21,ink);wordmark.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);brand.addView(wordmark,new LinearLayout.LayoutParams(0,-2,1));
  toggle=new Switch(this);toggle.setText("Ad Block  ");toggle.setTextColor(dim);toggle.setTextSize(13);toggle.setMinHeight(dp(44));
  toggle.setThumbTintList(android.content.res.ColorStateList.valueOf(mint));
  blocking=getPreferences(0).getBoolean("block",true);toggle.setChecked(blocking);brand.addView(toggle);
  home=new ScrollView(this);home.setVerticalScrollBarEnabled(false);outer.addView(home,new LinearLayout.LayoutParams(-1,0,1));
  library=new LibraryPage(this);outer.addView(library,new LinearLayout.LayoutParams(-1,0,1));
  root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(0,dp(8),0,dp(14));home.addView(root);
  Thread filterLoader=new Thread(()->{try(java.io.InputStream input=getAssets().open("domains.txt")){Links.load(input);}catch(Exception ignored){}
   try(java.io.InputStream input=getAssets().open("easylist.txt")){Filters.load(input);}catch(Exception e){android.util.Log.w("LocalClip","Filters not loaded");}
   try(java.io.InputStream input=getAssets().open("ublock.txt")){Filters.loadMore(input);}catch(Exception e){android.util.Log.w("LocalClip","uBlock filters not loaded");}});
  filterLoader.setPriority(Thread.MIN_PRIORITY);filterLoader.start();
  dash=row();dash.setBackground(blend(0xff22376a,0xff103438));dash.setPadding(dp(12),dp(10),dp(4),dp(10));
  LinearLayout words=new LinearLayout(this);words.setOrientation(LinearLayout.VERTICAL);
  heading=label("Save a video",23,ink);heading.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);words.addView(heading);
  sub=label("Paste a link to get started",14,0xffb8d5ec);words.addView(sub);
  dash.addView(words,new LinearLayout.LayoutParams(0,-2,1));orbit=new Orbit(this);dash.addView(orbit,dp(104),dp(88));
  meter=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);meter.setProgressTintList(android.content.res.ColorStateList.valueOf(mint));meter.setVisibility(8);root.addView(meter,-1,dp(10));
  video=label("",14,mint);video.setVisibility(8);root.addView(video);video.setOnClickListener(v->manage());
  dash.setOnClickListener(v->{if(VideoJob.active!=null||VideoJob.saved!=null)manage();else url.requestFocus();});
  job=label("",14,mint);job.setVisibility(8);root.addView(job);
  job.setOnClickListener(v->{if(AudioJob.busy)AudioJob.cancelJob();else if(AudioJob.saved!=null)LibraryPage.open(this,AudioJob.saved,"audio/mpeg");else AudioJob.status="";});
  TextView cap=label("VIDEO LINK",11,dim);cap.setLetterSpacing(.13f);cap.setPadding(dp(4),dp(18),0,dp(8));root.addView(cap);
  LinearLayout entry=row();entry.setBackground(box(panel));entry.setPadding(dp(6),0,dp(6),0);
  url=new EditText(this);url.setSingleLine();url.setTextSize(15);url.setTextColor(ink);url.setHintTextColor(dim);url.setHint("Paste or share a link");url.setBackground(null);url.setPadding(dp(7),0,0,0);url.setInputType(17);url.setImeOptions(EditorInfo.IME_ACTION_GO);entry.addView(url,new LinearLayout.LayoutParams(0,dp(56),1));
  TextView paste=label("Paste",14,mint);paste.setGravity(Gravity.CENTER);entry.addView(paste,dp(62),dp(50));
  paste.setOnClickListener(v->{if(url.length()>0){clear();url.setText("");return;}ClipboardManager c=getSystemService(ClipboardManager.class);ClipData d=c.getPrimaryClip();if(d!=null&&d.getItemCount()>0)fill(d.getItemAt(0).coerceToText(this));else toast("Copy a link first");});
  url.setOnEditorActionListener((t,a,e)->{if(a==EditorInfo.IME_ACTION_GO){if(resolver==null&&found.isEmpty())scan(0,false);return true;}return false;});
  clipChip=label("",13,mint);clipChip.setVisibility(8);clipChip.setPadding(dp(14),dp(9),dp(14),dp(9));clipChip.setBackground(box(0xff133438));
  LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.topMargin=dp(8);root.addView(clipChip,cp);
  clipChip.setOnClickListener(v->{String link=clipOffer;clipOffer="";clipChip.setVisibility(8);if(!link.isEmpty())fill(link);});
  actions=row();actions.setPadding(0,dp(8),0,0);
  saveVideo=button(actions,"↓  Download video",true,v->requestSave(1));
  button(actions,"MP3",false,v->requestSave(2));
  ((LinearLayout.LayoutParams)actions.getChildAt(0).getLayoutParams()).weight=1.85f;
  looking=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);looking.setIndeterminate(true);looking.setVisibility(8);root.addView(looking,-1,dp(8));
  status=label("",13,dim);root.addView(status);
  previewCard=new FrameLayout(this);previewCard.setVisibility(8);previewCard.setBackground(box(0xff0f172a));previewCard.setClipToOutline(true);
  previewThumb=new ImageView(this);previewThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
  previewCard.addView(previewThumb,new FrameLayout.LayoutParams(-1,-1));
  View shade=new View(this);shade.setBackgroundColor(0x44000000);previewCard.addView(shade,new FrameLayout.LayoutParams(-1,-1));
  TextView playBtn=label("▶",26,ink);playBtn.setGravity(Gravity.CENTER);playBtn.setPadding(dp(3),0,0,0);
  GradientDrawable circle=new GradientDrawable();circle.setShape(GradientDrawable.OVAL);circle.setColor(0xcc090f1d);circle.setStroke(dp(2),mint);playBtn.setBackground(circle);
  FrameLayout.LayoutParams pbp=new FrameLayout.LayoutParams(dp(60),dp(60),Gravity.CENTER);previewCard.addView(playBtn,pbp);
  previewBadge=label("Tap to play",12,ink);previewBadge.setPadding(dp(10),dp(4),dp(10),dp(4));previewBadge.setBackground(box(0xcc090f1d));
  FrameLayout.LayoutParams dbp=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.END);dbp.setMargins(dp(10),dp(10),dp(10),dp(10));previewCard.addView(previewBadge,dbp);
  int cardH=Math.max(dp(168),(getResources().getDisplayMetrics().widthPixels-dp(30))*9/16);
  LinearLayout.LayoutParams pvp=new LinearLayout.LayoutParams(-1,Math.min(cardH,dp(230)));pvp.topMargin=dp(6);pvp.bottomMargin=dp(4);
  root.addView(previewCard,pvp);
  previewCard.setOnClickListener(v->watchPreview());
  details=label("",18,ink);details.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);details.setMaxLines(2);details.setEllipsize(android.text.TextUtils.TruncateAt.END);root.addView(details);
  previewMeta=label("",13,dim);previewMeta.setVisibility(8);previewMeta.setPadding(dp(4),0,dp(4),dp(4));root.addView(previewMeta);
  choose=button(row(),"Video quality",false,v->pick());choose.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);choose.setPadding(dp(14),0,dp(12),0);
  find=button(row(),"Refresh link",false,v->scan());
  extra=row();button(extra,"Open in Chrome",false,v->open());button(extra,"Copy link",false,v->{getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("MP4",found.get(index)));toast("Link copied");});
  shortcuts=new LinearLayout(this);shortcuts.setOrientation(LinearLayout.VERTICAL);root.addView(shortcuts,-1,-2);
  TextView tools=label("QUICK TOOLS",11,dim);tools.setLetterSpacing(.13f);tools.setPadding(dp(4),dp(20),0,dp(6));shortcuts.addView(tools);
  LinearLayout toolsRow=new LinearLayout(this);shortcuts.addView(toolsRow);
  button(toolsRow,"File → MP3",false,v->{try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("video/*"),42);}catch(Exception e){toast("No file picker available");}});
  button(toolsRow,"WhatsApp",false,v->LocalMedia.menu(this));
  TextView supported=label("Supported sites   ›",14,mint);supported.setMinHeight(dp(44));supported.setGravity(Gravity.CENTER_VERTICAL);shortcuts.addView(supported);
  supported.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("Supported links").setMessage("Public videos from YouTube, Instagram, Facebook, X, Pinterest, Reddit, Vimeo, Dailymotion, LinkedIn, Snapchat Spotlight, TikTok and Telegram. Other public HTTPS links use site-specific or generic extraction first, then the in-app browser. Standard unencrypted HLS videos are supported. Private and protected streams are unavailable.").setPositiveButton("Done",null).show());
  footer=row();count=label("",12,dim);footer.addView(count,new LinearLayout.LayoutParams(0,-2,1));
  TextView privacy=label("Browser settings",13,mint);privacy.setGravity(Gravity.CENTER);privacy.setMinHeight(dp(48));privacy.setOnClickListener(v->privacySettings());footer.addView(privacy);
  LinearLayout nav=new LinearLayout(this);outer.addView(nav,-1,-2);
  homeTab=button(nav,"Home",false,v->tab(false));filesTab=button(nav,"Downloads",false,v->tab(true));
  tab(false);job.post(refresh);
  toggle.setOnCheckedChangeListener((b,on)->{blocking=on;getPreferences(0).edit().putBoolean("block",on).apply();if(web!=null)scan();else counter();});
  clear();
  url.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence t,int a,int b,int c){} public void onTextChanged(CharSequence t,int a,int b,int c){paste.setText(t.length()>0?"Clear":"Paste");if(filling)return;clear();String input=Links.extractUrl(t);if(c>1&&Links.valid(input)&&(Links.mp4(input)||!Links.platform(input).isEmpty()||Links.publicPage(input))){long delay=!Links.platform(input).isEmpty()||Links.mp4(input)?0:150;if(delay==0)autoLookup.run();else url.postDelayed(autoLookup,delay);}} public void afterTextChanged(android.text.Editable t){}});
  Resolver.warmAsync(this);
  if(Intent.ACTION_SEND.equals(getIntent().getAction()))fill(getIntent().getCharSequenceExtra(Intent.EXTRA_TEXT));
 }
 TextView job,video; LinearLayout shortcuts;
 protected void onNewIntent(Intent i){
  super.onNewIntent(i);setIntent(i);
  if(Intent.ACTION_SEND.equals(i.getAction())){home.scrollTo(0,0);tab(false);fill(i.getCharSequenceExtra(Intent.EXTRA_TEXT));}
 }
 boolean thirdParty;
 void privacySettings(){
  Switch cookies=new Switch(this);
  cookies.setText("Third-party cookies  ");
  cookies.setChecked(thirdParty);cookies.setPadding(dp(23),dp(14),dp(23),dp(10));
  new AlertDialog.Builder(this).setTitle("Browser settings")
   .setMessage("Off by default. Some embedded players need cookies. Enabling them can allow tracking across sites for this session. Ad Block stays independent.")
   .setView(cookies).setNegativeButton("Cancel",null).setPositiveButton("Apply",(d,k)->{
    boolean changed=thirdParty!=cookies.isChecked();
    thirdParty=cookies.isChecked();
    if(changed&&web!=null){CookieManager.getInstance().setAcceptThirdPartyCookies(web,thirdParty);web.reload();}
   }).show();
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
  boolean live=running!=null;
  int pct=live?running.percent:-1;
  String state=VideoJob.display();
  if(live!=orbit.live){orbit.live=live;orbit.invalidate();}
  meter.setVisibility(live?0:8);meter.setIndeterminate(pct<0);if(pct>=0)meter.setProgress(pct,true);
  heading.setText(live?(running.paused?"Paused":VideoJob.merging?"Finishing…":"Downloading"):VideoJob.saved!=null?"Video saved":"Save a video");
  sub.setText(live?state:VideoJob.saved!=null?"Tap to play  ›":"Paste a link to get started");
  video.setVisibility(state.isEmpty()?8:0);video.setTextColor(!live&&VideoJob.saved==null?0xffffbd94:mint);
  video.setText(live?"Manage download  ›":VideoJob.saved!=null?"Open video  ↗":state+"   ×");
  String msg=AudioJob.display();job.setVisibility(msg.isEmpty()?8:0);
  job.setText(msg+(AudioJob.busy?"    •    Tap to cancel":AudioJob.saved!=null?"    •    Play  ↗":"    ×"));
  looking.setVisibility(resolver!=null?0:8);
  if(resolver!=null)pendingStatus();
  if(lastVideo!=VideoJob.saved||lastAudio!=AudioJob.saved){lastVideo=VideoJob.saved;lastAudio=AudioJob.saved;if(library.getVisibility()==0)library.load();}
  job.postDelayed(this,500);
 }};
 protected void onActivityResult(int request,int result,Intent i){
  super.onActivityResult(request,result,i);
  if(result==RESULT_OK&&i!=null&&i.getData()!=null){
   if(request==51)LocalMedia.folder(this,i.getData());
   if(request==52||request==53)LocalMedia.save(this,i.getData(),request==53);
  }
  if(request==42&&result==RESULT_OK&&i!=null&&i.getData()!=null)audio(i.getData(),"{}");
 }
 void audio(Uri u,String h){audio(u,h,false,false);}
 void audio(Uri u,String h,boolean dedicated,boolean hls){
  if(AudioJob.busy){toast("One conversion is already running.");return;}
  if(Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=0&&!getPreferences(0).getBoolean("asked",false)){
   getPreferences(0).edit().putBoolean("asked",true).apply();
   requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},9);
  }
  try{startForegroundService(new Intent(this,AudioJob.class).setData(u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).putExtra("headers",h).putExtra("dedicated",dedicated||hls).putExtra("hls",hls));}
  catch(Exception e){toast("Unable to start conversion. Keep LocalClip open and retry.");}
 }
 boolean filling;
 void fill(CharSequence s){if(s==null)return;String a=Links.extractUrl(s);filling=true;try{url.setText(a);url.setSelection(a.length());}finally{filling=false;}if(Links.valid(a)&&(Links.mp4(a)||!Links.platform(a).isEmpty()||Links.publicPage(a)))scan(0,false);else clear();}
 void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
 void counter(){count.setText(blocking?blocked+" blocked  ·  In-app only":"Off");}
 int waiting;
 final Runnable autoLookup=()->{if(!isDestroyed()&&!isFinishing()&&found.isEmpty()&&resolver==null)scan(0,false);};
 void requestSave(int type){
  if(type==1&&VideoJob.active!=null){manage();return;}
  if(type==2&&AudioJob.busy){toast("MP3 conversion is already running");return;}
  if(!found.isEmpty()){waiting=0;saveChoice(type);return;}
  if(resolver!=null){
   waiting=waiting==type?0:type;
   pendingStatus();
   return;
  }
  if(web!=null){
   waiting=waiting==type?0:type;
   browserStatus();
   if(waiting!=0)inspectPage(web);
   return;
  }
  scan(type,false);
 }
 long lookupStart;
 String checking;
 long browserTicket;
 void browserStatus(){
  final long ticket=++browserTicket;
  if(waiting!=0)status.postDelayed(()->{
   if(web!=null&&browserTicket==ticket&&waiting!=0){
    waiting=0;
    status.setText("No confirmed video. Check the page or refresh the link.");
   }
  },20000);
  status.setText(waiting==0?"Scanning page for video…":(waiting==1?"Video":"MP3")+" queued • Scanning page. Tap again to cancel.");
 }
 void pendingStatus(){
  long seconds=(android.os.SystemClock.elapsedRealtime()-lookupStart)/1000;
  String phase=seconds==0?"Starting check…":"Checking "+checking+"  •  "+seconds+"s";
  status.setText(phase+(waiting==0?"":(waiting==1?"  •  Video":"  •  MP3")+" queued. Tap again to cancel."));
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
 void clear(){
  exitFullscreen();
  saveVideo.setText("↓  Download video");url.removeCallbacks(autoLookup);waiting=0;find.setVisibility(8);
  if(resolver!=null){resolver.stop();resolver=null;}
  if(picker!=null)picker.dismiss();
  previewId=null;lastElapsedMs=0;
  previewCard.setVisibility(8);previewThumb.setImageDrawable(null);previewMeta.setVisibility(8);previewBadge.setText("Tap to play");
  shortcuts.setVisibility(0);blocked=0;counter();info.clear();extra.setVisibility(8);
  if(web!=null){WebView old=web;web=null;root.removeView(old);old.stopLoading();old.destroy();}
  stopNativePlayer();
  found.clear();index=0;actions.setVisibility(0);choose.setVisibility(8);details.setVisibility(8);
  status.setText("Auto quality  •  Highest available video with audio");
 }
 VideoView nativePlayer;
 LinearLayout playerWrap;
 void stopNativePlayer(){
  if(nativePlayer!=null){try{nativePlayer.stopPlayback();}catch(Exception ignored){}nativePlayer=null;}
  if(playerWrap!=null){root.removeView(playerWrap);playerWrap=null;}
 }
 TextView clipChip,previewBadge,previewMeta;FrameLayout previewCard;ImageView previewThumb;
 String clipOffer="",lastOfferedClip="",previewId;
 long lastElapsedMs;
 void showPreview(String id){
  if(id==null||id.isEmpty())return;
  previewId=id;
  previewBadge.setText("Tap to play");
  previewThumb.setImageDrawable(null);
  previewCard.setVisibility(0);
  final String targetId=id;
  new Thread(()->{
   android.graphics.Bitmap bmp=null;
   java.net.HttpURLConnection conn=null;
   try{
    conn=(java.net.HttpURLConnection)java.net.URI.create(FastYouTube.thumbUrl(targetId)).toURL().openConnection();
    conn.setConnectTimeout(3500);conn.setReadTimeout(4500);
    if(conn.getResponseCode()==200){
     try(java.io.InputStream in=conn.getInputStream()){bmp=android.graphics.BitmapFactory.decodeStream(in);}
    }
   }catch(Exception ignored){}
   finally{if(conn!=null)conn.disconnect();}
   final android.graphics.Bitmap ready=bmp;
   if(ready!=null)runOnUiThread(()->{
    if(!isDestroyed()&&targetId.equals(previewId))previewThumb.setImageBitmap(ready);
   });
  }).start();
 }
 JSONObject findPlayableStream(){
  JSONObject best=null;int bestQ=-1;
  for(String u:found){
   JSONObject o=info.get(u);
   if(o==null||o.has("audio")||o.optBoolean("hls"))continue;
   int q=o.optInt("quality",0);
   if(best==null||(q<=720&&q>bestQ)||(bestQ>720&&q>0&&q<=720)){best=o;bestQ=q;}
  }
  return best;
 }
 void playNative(JSONObject stream,final String fallbackYtId){
  stopNativePlayer();
  if(web!=null){WebView old=web;web=null;root.removeView(old);old.stopLoading();old.destroy();}
  previewCard.setVisibility(8);
  LinearLayout wrap=new LinearLayout(this);wrap.setOrientation(LinearLayout.VERTICAL);wrap.setBackground(box(0xff000000));
  int playerH=Math.max(dp(200),(getResources().getDisplayMetrics().widthPixels-dp(30))*9/16);
  final VideoView vv=new VideoView(this);
  MediaController mc=new MediaController(this);mc.setAnchorView(vv);vv.setMediaController(mc);
  wrap.addView(vv,new LinearLayout.LayoutParams(-1,Math.min(playerH,dp(270))));
  LinearLayout bar=new LinearLayout(this);bar.setBackgroundColor(0xff0f172a);
  if(fallbackYtId!=null){
   button(bar,"Web player",false,v->{stopNativePlayer();openYouTubeEmbed(fallbackYtId);});
   button(bar,"Open in YouTube",false,v->{
    try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://www.youtube.com/watch?v="+fallbackYtId)));}catch(Exception e){toast("No player found");}
   });
  }
  button(bar,"Close",false,v->{stopNativePlayer();if(previewId!=null)previewCard.setVisibility(0);});
  wrap.addView(bar,-1,-2);
  playerWrap=wrap;nativePlayer=vv;
  root.addView(wrap,root.indexOfChild(previewCard)+1,new LinearLayout.LayoutParams(-1,-2));
  vv.setOnPreparedListener(mp->{mp.setLooping(false);vv.start();});
  vv.setOnErrorListener((mp,what,extra)->{
   stopNativePlayer();
   if(fallbackYtId!=null){openYouTubeEmbed(fallbackYtId);return true;}
   toast("Could not preview video. Try downloading instead.");
   return true;
  });
  try{
   Map<String,String> hdrs=VideoJob.headers(stream.optJSONObject("headers"));
   vv.setVideoURI(Uri.parse(stream.getString("url")),hdrs);
  }catch(Exception e){
   stopNativePlayer();
   if(fallbackYtId!=null)openYouTubeEmbed(fallbackYtId);
  }
 }
 void openYouTubeEmbed(String id){
  stopNativePlayer();
  previewCard.setVisibility(8);
  if(web!=null){WebView old=web;web=null;root.removeView(old);old.stopLoading();old.destroy();}
  int savedWaiting=waiting;
  browse(FastYouTube.embedUrl(id));
  waiting=savedWaiting;
  if(lastElapsedMs>0&&!found.isEmpty())showResult();
 }
 void watchPreview(){
  String id=previewId;
  if(id==null||id.isEmpty())return;
  JSONObject stream=findPlayableStream();
  if(stream!=null){playNative(stream,id);return;}
  openYouTubeEmbed(id);
 }
 String name(int i){JSONObject result=info.get(found.get(i));if(result!=null)return result.optString("label")+"  ·  "+Links.host(found.get(i));Uri a=Uri.parse(found.get(i));String n=a.getLastPathSegment();return a.getHost()+"  /  "+(n==null?"video":n.replaceAll("[\\p{Cntrl}\\p{Cf}]",""));}
 void showResult(){
  boolean split=info.containsKey(found.get(index))&&info.get(found.get(index)).has("audio");
  JSONObject obj=info.get(found.get(index));
  extra.setVisibility(split||obj!=null&&obj.optBoolean("hls")?8:0);details.setText(obj==null?name(index):obj.optString("title","Video"));
  details.setVisibility(0);actions.setVisibility(0);choose.setVisibility(0);
  if(obj!=null){
   String author=obj.optString("author","");
   String dur=FastYouTube.formatDuration(obj.optLong("duration",0));
   if(!dur.isEmpty())previewBadge.setText(dur+"  •  Play");
   String meta=author.isEmpty()?dur:(dur.isEmpty()?author:author+"   •   "+dur);
   if(!meta.isEmpty()){previewMeta.setText(meta);previewMeta.setVisibility(0);}
  }
  choose.setText((index==0&&obj!=null?"Auto  •  Best available     ":"Quality     ")+quality(index)+(found.size()>1?"     ▾":""));
  find.setVisibility(0);
  choose.setEnabled(found.size()>1);
  String speed=lastElapsedMs>0?String.format(Locale.US,"   •   %.1fs",lastElapsedMs/1000.0):"";
  status.setText(specs(index)+(split?"   •   Audio included automatically":"")+speed);
 }
 void add(String u){if(!Links.valid(u)||(blocking&&Links.ad(Links.host(u),Uri.parse(u).getPath()))||found.contains(u)||found.size()>=40)return;found.add(u);showResult();}
 void addHls(String u){
  if(!Links.valid(u)||(blocking&&Links.ad(Links.host(u),Uri.parse(u).getPath()))||found.contains(u)||found.size()>=40)return;
  try{info.put(u,new JSONObject().put("url",u).put("label","HLS").put("title","Stream video").put("hls",true).put("verify",true));}catch(JSONException ignored){}
  found.add(u);showResult();
 }
 void applyItems(JSONArray items){
  if(items==null)return;
  for(int j=0;j<items.length();j++){
   JSONObject item=items.optJSONObject(j);if(item==null)continue;
   String link=item.optString("url");if(!Links.valid(link))continue;
   if((!blocking||!Links.ad(Links.host(link),Uri.parse(link).getPath()))&&!found.contains(link)&&found.size()<40){info.put(link,item);found.add(link);}
  }
 }
 void social(String input,String platform,boolean fresh){
  clipChip.setVisibility(8);
  String ytId="YouTube".equals(platform)?FastYouTube.videoId(input):null;
  if(ytId!=null)showPreview(ytId);
  if(!fresh){
   try{
    JSONArray hit=Resolver.cached(input);
    if(hit!=null&&hit.length()>0){
     applyItems(hit);
     if(!found.isEmpty()){
      lastElapsedMs=0;
      showResult();
      int choice=waiting;waiting=0;
      if(choice!=0)saveChoice(choice);
      return;
     }
    }
   }catch(JSONException ignored){}
  }
  Resolver task=new Resolver();resolver=task;checking=ytId!=null?"YouTube fast API":platform;lookupStart=android.os.SystemClock.elapsedRealtime();looking.setVisibility(0);
  pendingStatus();
  new Thread(()->{
   JSONArray results=null;
   if(ytId!=null){
    try{
     JSONArray fast=new FastYouTube().resolve(input,()->task.stopped);
     if(fast!=null&&fast.length()>0){
      results=fast;
      Resolver.remember(input,fast);
     }
    }catch(Exception ignored){}
   }
   if((results==null||results.length()==0)&&!task.stopped){
    if(ytId!=null)runOnUiThread(()->{if(resolver==task&&!isDestroyed()){checking="YouTube full engine";pendingStatus();}});
    try{results=task.find(getApplicationContext(),input,fresh);}catch(Exception ignored){}
   }
   final JSONArray items=results;
   final long elapsed=android.os.SystemClock.elapsedRealtime()-lookupStart;
   runOnUiThread(()->{
    if(resolver!=task||isDestroyed())return;
    resolver=null;
    lastElapsedMs=elapsed;
    applyItems(items);
    int choice=waiting;waiting=0;
    if(!found.isEmpty()){
     showResult();
     if(choice!=0)saveChoice(choice);
    }else if("YouTube".equals(platform)){
     find.setVisibility(0);
     saveVideo.setText("↓  Retry video");
     status.setText("YouTube returned no usable stream. Tap Retry video or play preview above.");
    }else{
     waiting=choice;
     browse(input);
    }
   });
  }).start();
 }
 void scan(){scan(0,true);}
 void scan(int choice,boolean fresh){
  String input=Links.extractUrl(url.getText());clear();if(input.isEmpty()){status.setText("Paste a public video link first.");return;}
  if(!input.contains("://"))input="https://"+input;
  if(!Links.valid(input)){status.setText("Enter a valid public https:// link.");return;}
  getSystemService(InputMethodManager.class).hideSoftInputFromWindow(url.getWindowToken(),0);url.clearFocus();
  if(blocking&&Links.ad(Links.host(input),Uri.parse(input).getPath())){status.setText("Blocked by Ad Block. Check the link.");return;}
  shortcuts.setVisibility(8);
  if(Links.mp4(input)){add(input);if(choice!=0&&!found.isEmpty())saveChoice(choice);return;}
  String platform=Links.platform(input);
  if(!platform.isEmpty()||Links.publicPage(input)){
   waiting=choice;
   social(Links.videoLink(input),platform.isEmpty()?"Website":platform,fresh);
   return;
  }
  waiting=choice;
  browse(input);
 }
 void browse(String input){
  find.setVisibility(0);
  browserStatus();
  final WebView w=new WebView(this);web=w;root.addView(w,root.indexOfChild(footer),new LinearLayout.LayoutParams(-1,Math.max(dp(370),getResources().getDisplayMetrics().heightPixels*2/3)));
  WebSettings s=w.getSettings();s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setMediaPlaybackRequiresUserGesture(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
  String ua=s.getUserAgentString();if(ua!=null&&ua.contains("; wv"))s.setUserAgentString(ua.replace("; wv",""));
  boolean ytEmbed=input.contains("/embed/")&&(Links.is(Links.host(input),"youtube.com")||Links.is(Links.host(input),"youtube-nocookie.com"));
  CookieManager.getInstance().setAcceptThirdPartyCookies(w,ytEmbed||thirdParty);
  final java.util.concurrent.atomic.AtomicReference<String> page=new java.util.concurrent.atomic.AtomicReference<>(Links.host(input));
  s.setSupportMultipleWindows(true);
  // Let the page scroll inside the outer ScrollView.
  w.setOnTouchListener(new View.OnTouchListener(){
   float last;
   public boolean onTouch(View v,MotionEvent event){
    int action=event.getActionMasked();
    float y=event.getY();
    boolean inner=action==MotionEvent.ACTION_DOWN||event.getPointerCount()>1||
      (action==MotionEvent.ACTION_MOVE&&v.canScrollVertically(y<last?1:-1));
    if(v.getParent()!=null)v.getParent().requestDisallowInterceptTouchEvent(inner);
    last=y;return false;
   }
  });
  w.setWebChromeClient(new WebChromeClient(){
   public android.graphics.Bitmap getDefaultVideoPoster(){
    android.graphics.Bitmap b=android.graphics.Bitmap.createBitmap(1,1,android.graphics.Bitmap.Config.ARGB_8888);b.eraseColor(bg);return b;
   }
   public void onShowCustomView(View view,CustomViewCallback callback){
    if(web!=w||fullscreen!=null){callback.onCustomViewHidden();return;}
    fullscreen=view;fullscreenDone=callback;view.setBackgroundColor(0xff000000);
    ((ViewGroup)getWindow().getDecorView()).addView(view,new ViewGroup.LayoutParams(-1,-1));
    getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
   }
   public void onHideCustomView(){exitFullscreen();}
   public boolean onCreateWindow(WebView v,boolean dialog,boolean gesture,android.os.Message m){
   if(blocking){blocked++;counter();}return false;
  }});
  s.setSupportMultipleWindows(blocking);
  w.setWebViewClient(new WebViewClient(){
   public void onPageStarted(WebView view,String link,android.graphics.Bitmap icon){page.set(Links.host(link));}
   public void onPageFinished(WebView view,String link){
    if(web==view)inspectPage(view);
    if(web==view&&blocking)view.evaluateJavascript("(()=>{let s=document.createElement('style');s.textContent='ins.adsbygoogle,iframe[src*=doubleclick],div[id^=div-gpt-ad],.ad-banner,.adsbygoogle,.ad-container,[data-ad-slot],.advertisement{display:none!important}';document.documentElement.appendChild(s)})()",null);
    if(web==view&&blocking&&!Filters.css.isEmpty())view.evaluateJavascript("(()=>{let s=document.createElement('style');s.textContent="+JSONObject.quote(Filters.css)+";document.documentElement.appendChild(s)})()",null);
    if(web==view&&blocking){
     String site=Filters.siteCss(Links.host(link));
     if(!site.isEmpty())view.evaluateJavascript("(()=>{let s=document.createElement('style');s.textContent="+JSONObject.quote(site)+";document.documentElement.appendChild(s)})()",null);
    }
   }
   public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest r){if(web==view&&r.isForMainFrame()&&r.hasGesture()){waiting=0;found.clear();info.clear();index=0;choose.setVisibility(8);details.setVisibility(8);extra.setVisibility(8);browserStatus();}if(blocking&&Links.ad(r.getUrl().getHost(),r.getUrl().getPath())){blocked++;counter();return true;}return !Links.valid(r.getUrl().toString());}
   public WebResourceResponse shouldInterceptRequest(WebView view,WebResourceRequest r){
    if(blocking&&!r.isForMainFrame()&&Filters.blocked(r.getUrl().getHost(),r.getUrl().getPath(),page.get())){
     runOnUiThread(()->{if(web==w){blocked++;counter();}});
     return new WebResourceResponse("text/plain","UTF-8",new java.io.ByteArrayInputStream(new byte[0]));
    }
    String link=r.getUrl().toString();
    if("GET".equals(r.getMethod())){
     if(Links.mp4(link))runOnUiThread(()->{if(web==w)add(link);});
     else if(Links.hls(link))runOnUiThread(()->{if(web==w)addHls(link);});
    }
    return null;
   }
   public void onReceivedError(WebView view,WebResourceRequest r,WebResourceError e){if(web==w&&r.isForMainFrame()&&found.isEmpty())status.setText("Page unavailable. Check the link or your connection.");}
  });
  w.setDownloadListener((link,agent,disposition,mime,size)->{if(web==w&&(Links.mp4(link)||"video/mp4".equalsIgnoreCase(mime)))add(link);});
  if(ytEmbed){
   String ytId=FastYouTube.videoId(input);
   if(ytId!=null){
    String html="<!DOCTYPE html><html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'>"
     +"<meta name='referrer' content='strict-origin-when-cross-origin'>"
     +"<style>html,body,iframe{margin:0;padding:0;width:100%;height:100%;background:#000;border:0;}</style></head><body>"
     +"<iframe src='https://www.youtube-nocookie.com/embed/"+ytId+"?autoplay=1&playsinline=1&rel=0'"
     +" referrerpolicy='strict-origin-when-cross-origin'"
     +" allow='accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; fullscreen'"
     +" allowfullscreen></iframe></body></html>";
    w.loadDataWithBaseURL("https://app.localclip.mp4/",html,"text/html","UTF-8",null);
   }else{
    Map<String,String> hdr=new HashMap<>();hdr.put("Referer","https://app.localclip.mp4/");
    w.loadUrl(input,hdr);
   }
  }else{
   w.loadUrl(input);
  }
  w.postDelayed(new Runnable(){public void run(){
   if(w!=web)return;
   inspectPage(w);
   w.postDelayed(this,1800);
  }},300);
  w.postDelayed(()->{
   if(web==w&&found.isEmpty()&&waiting==0){
    status.setText("No direct MP4 found. Try Refresh link or start playback if the site requires it.");
   }
  },20000);
 }
 // Network requests may be ads or previews. Only queue a unique video identified on the page.
 void inspectPage(WebView w){
  final String pageUrl=w.getUrl();
  if(!Links.publicPage(pageUrl))return;
  final long ticket=browserTicket;
  w.evaluateJavascript("Array.from(document.querySelectorAll('video,video source,meta[property=\"og:video\"],meta[property=\"og:video:url\"],meta[property=\"og:video:secure_url\"]')).slice(0,30).map(v=>[v.currentSrc||v.src||v.content,v.type||''])",value->{
   if(ticket!=browserTicket||web!=w||!pageUrl.equals(w.getUrl())||value==null)return;
   try{
    JSONArray a=new JSONArray(value);
    for(int i=0;i<a.length();i++){
     JSONArray item=a.getJSONArray(i);String link=item.getString(0);
     if(Links.publicPage(link)&&(Links.mp4(link)||item.optString(1).equalsIgnoreCase("video/mp4")))add(link);
    }
    if(waiting!=0&&!found.isEmpty()){
     int choice=waiting;waiting=0;
     if(found.size()==1&&a.length()>0&&pageContains(a,found.get(0)))saveChoice(choice);
     else status.setText("Check the detected video and tap download to confirm.");
    }
   }catch(JSONException ignored){}
  });
 }
 boolean pageContains(JSONArray items,String link)throws JSONException{
  for(int i=0;i<items.length();i++)if(link.equals(items.getJSONArray(i).optString(0)))return true;
  return false;
 }
 void open(){
  Intent i=new Intent(Intent.ACTION_VIEW,Uri.parse(found.get(index))).setPackage("com.android.chrome");
  try{startActivity(i);}catch(ActivityNotFoundException e){try{startActivity(i.setPackage(null));}catch(Exception x){toast("Install a browser to open this link.");}}
 }
 void download(){
  if(VideoJob.active!=null){manage();return;}
  home.smoothScrollTo(0,0);
  try{
   if(Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=0&&!getPreferences(0).getBoolean("asked",false)){
    getPreferences(0).edit().putBoolean("asked",true).apply();
    requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},9);
   }
   String link=found.get(index);JSONObject item=info.get(link);if(item==null)item=new JSONObject().put("url",link);
   startForegroundService(new Intent(this,VideoJob.class).putExtra("item",item.toString()));
  }catch(Exception e){toast("Could not start download. Try again.");}
 }
 void checkClipboard(){
  try{
   ClipboardManager c=getSystemService(ClipboardManager.class);
   if(c==null||!c.hasPrimaryClip())return;
   ClipData d=c.getPrimaryClip();
   if(d==null||d.getItemCount()==0)return;
   String link=Links.extractUrl(d.getItemAt(0).coerceToText(this));
   String cur=Links.extractUrl(url.getText());
   if(!Links.valid(link)||link.equals(cur)||link.equals(lastOfferedClip))return;
   String plat=Links.platform(link);
   if(plat.isEmpty()&&!Links.mp4(link))return;
   lastOfferedClip=link;
   clipOffer=link;
   clipChip.setText("Copied "+(plat.isEmpty()?"video":plat)+" link  •  Tap to fetch & preview  ›");
   clipChip.setVisibility(0);
  }catch(Exception ignored){}
 }
 protected void onPause(){if(web!=null)web.onPause();if(nativePlayer!=null&&nativePlayer.isPlaying())nativePlayer.pause();if(waiting!=0){waiting=0;if(web!=null)browserStatus();else pendingStatus();}super.onPause();}
 protected void onResume(){super.onResume();Resolver.warmAsync(this);if(web!=null)web.onResume();if(library.getVisibility()==0)library.load();url.post(this::checkClipboard);}
 protected void onDestroy(){job.removeCallbacks(refresh);library.pool.shutdownNow();clear();super.onDestroy();}
}
