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
 final int bg=0xff0b1623, panel=0xff1c3045, mint=0xff68eaca, ink=0xffeff6ff, dim=0xffabc2d6;
 EditText url; TextView status,details; LinearLayout root,actions; Button choose;
 volatile boolean blocking; Switch toggle; TextView count; int blocked; LinearLayout footer,extra; Resolver resolver;
 HashMap<String,JSONObject> info=new HashMap<>();
 WebView web; ArrayList<String> found=new ArrayList<>(); int index;
 int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 GradientDrawable box(int color){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(14));return g;}
 LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setGravity(Gravity.CENTER_VERTICAL);root.addView(l,-1,-2);return l;}
 TextView label(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextColor(color);t.setTextSize(size);t.setPadding(dp(4),dp(7),dp(4),dp(7));return t;}
 Button button(LinearLayout l,String s,boolean primary,View.OnClickListener f){
  Button b=new Button(this);b.setAllCaps(false);b.setText(s);b.setTextSize(14);b.setTextColor(primary?bg:ink);b.setBackground(box(primary?mint:panel));b.setOnClickListener(f);
  LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(48),1);p.setMargins(dp(3),dp(4),dp(3),dp(4));l.addView(b,p);return b;
 }
 public void onCreate(Bundle state){
  super.onCreate(state);getWindow().setStatusBarColor(bg);getWindow().setNavigationBarColor(bg);
  root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(12),dp(4),dp(12),dp(8));root.setBackgroundColor(bg);setContentView(root);
  new Thread(()->{try(java.io.InputStream input=getAssets().open("domains.txt")){Links.load(input);}catch(Exception ignored){}}).start();
  LinearLayout top=row();TextView title=label("▶  LocalClip",20,mint);title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);top.addView(title,new LinearLayout.LayoutParams(0,-2,1));
  button(top,"File → MP3",false,v->{try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("video/*"),42);}catch(Exception e){toast("No file picker available");}});
  video=label("",14,mint);video.setVisibility(8);root.addView(video);video.setOnClickListener(v->manage());
  job=label("",14,mint);job.setVisibility(8);root.addView(job);
  job.setOnClickListener(v->{if(AudioJob.busy)AudioJob.cancel=true;else AudioJob.status="";});
  job.post(refresh);
  url=new EditText(this);url.setSingleLine();url.setTextSize(16);url.setTextColor(ink);url.setHintTextColor(dim);url.setHint("Paste a webpage or MP4 link");url.setBackground(box(panel));url.setPadding(dp(14),0,dp(14),0);url.setInputType(17);url.setImeOptions(EditorInfo.IME_ACTION_GO);root.addView(url,-1,dp(52));
  url.setOnEditorActionListener((t,a,e)->{if(a==EditorInfo.IME_ACTION_GO){scan();return true;}return false;});
  LinearLayout controls=row();
  button(controls,"Paste",false,v->{ClipboardManager c=getSystemService(ClipboardManager.class);ClipData d=c.getPrimaryClip();if(d!=null&&d.getItemCount()>0)fill(d.getItemAt(0).coerceToText(this));else toast("Copy a link first");});
  button(controls,"Find MP4",true,v->scan());
  button(controls,"Clear",false,v->{clear();url.setText("");});
  shortcuts=row();button(shortcuts,"WhatsApp",false,v->LocalMedia.menu(this));button(shortcuts,"Supported links",false,v->new AlertDialog.Builder(this).setTitle("Public video links").setMessage("YouTube & Shorts, Instagram Reels, Facebook, X, Pinterest, Reddit, Vimeo, Dailymotion, LinkedIn posts, Snapchat Spotlight, TikTok and public Telegram posts.\n\nShareChat, Moj, Josh and Threads use public page detection. Tap Play if prompted.\n\nAvailable quality depends on the source. Merge needs temporary space for both tracks plus the final MP4. Private, live and DRM streams are unsupported.").setPositiveButton("OK",null).show());
  status=label("",14,dim);root.addView(status);
  details=label("",15,ink);details.setMaxLines(2);details.setEllipsize(android.text.TextUtils.TruncateAt.END);root.addView(details);
  actions=row();button(actions,"Open in Chrome",false,v->open());button(actions,"Save video",true,v->download());
  choose=button(row(),"Quality & video",false,v->{String[] names=new String[found.size()];for(int i=0;i<names.length;i++)names[i]=(i+1)+". "+name(i);new AlertDialog.Builder(this).setTitle("Select video quality").setItems(names,(d,i)->{index=i;showResult();}).show();});
  extra=row();button(extra,"Copy MP4 link",false,v->{getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("MP4",found.get(index)));toast("Link copied. It may expire.");});
  button(extra,"Save MP3",true,v->{String link=found.get(index);JSONObject obj=info.get(link);boolean separate=obj!=null&&obj.has("audio");JSONObject h=obj==null?null:obj.optJSONObject(separate?"audioHeaders":"headers");if(separate)link=obj.optString("audio");audio(Uri.parse(link),h==null?"{}":h.toString());});
  root.addView(new View(this),new LinearLayout.LayoutParams(1,0,0.001f));
  footer=row();footer.setBackground(box(panel));footer.setPadding(dp(10),0,dp(10),0);
  toggle=new Switch(this);toggle.setText("Ad Block   ");toggle.setTextColor(mint);toggle.setTextSize(16);toggle.setMinHeight(dp(50));
  blocking=getPreferences(0).getBoolean("block",true);toggle.setChecked(blocking);footer.addView(toggle);
  count=label("",13,dim);count.setGravity(Gravity.END);footer.addView(count,new LinearLayout.LayoutParams(0,-2,1));
  toggle.setOnCheckedChangeListener((b,on)->{blocking=on;getPreferences(0).edit().putBoolean("block",on).apply();if(web!=null)scan();else counter();});
  clear();
  url.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence t,int a,int b,int c){} public void onTextChanged(CharSequence t,int a,int b,int c){if(resolver!=null||web!=null||!found.isEmpty())clear();} public void afterTextChanged(android.text.Editable t){}});
  if(Intent.ACTION_SEND.equals(getIntent().getAction()))fill(getIntent().getCharSequenceExtra(Intent.EXTRA_TEXT));
 }
 TextView job,video; LinearLayout shortcuts;
 void manage(){
  Transfer t=VideoJob.active;
  if(t==null){VideoJob.result="";return;}
  boolean canPause=!VideoJob.merging;
  new AlertDialog.Builder(this).setTitle("Video transfer").setItems(canPause?new String[]{t.paused?"Resume":"Pause","Cancel download"}:new String[]{"Cancel merge"},(d,n)->{
   if(!canPause||n==1){t.cancelled=true;t.paused=false;}
   else if(!VideoJob.merging)t.paused=!t.paused;
  }).show();
 }
 final Runnable refresh=new Runnable(){public void run(){
  String state=VideoJob.display();video.setVisibility(state.isEmpty()?8:0);video.setText(state+(VideoJob.active==null?"  ×":"   •   Manage"));
  String msg=AudioJob.status;job.setVisibility(msg.length()>0?0:8);
  job.setText(msg+(AudioJob.busy?"    •    Tap to cancel":"    ×"));job.postDelayed(this,800);
 }};
 protected void onActivityResult(int request,int result,Intent i){
  super.onActivityResult(request,result,i);
  if(result==RESULT_OK&&i!=null&&i.getData()!=null){
   if(request==51)LocalMedia.folder(this,i.getData());
   if(request==52||request==53)LocalMedia.save(this,i.getData(),request==53);
  }
  if(request==42&&result==RESULT_OK&&i!=null&&i.getData()!=null)audio(i.getData(),"{}");
 }
 void audio(Uri u,String h){
  if(AudioJob.busy){toast("One conversion is already running.");return;}
  if(Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=0&&!getPreferences(0).getBoolean("asked",false)){
   getPreferences(0).edit().putBoolean("asked",true).apply();
   requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},9);
  }
  try{startForegroundService(new Intent(this,AudioJob.class).setData(u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).putExtra("headers",h));}
  catch(Exception e){toast("Unable to start conversion. Keep LocalClip open and retry.");}
 }
 void fill(CharSequence s){if(s==null)return;clear();String a=s.toString().trim();int pos=a.indexOf("https://");if(pos>=0)a=a.substring(pos).split("\\s+")[0];url.setText(a);url.setSelection(a.length());}
 void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
 void counter(){count.setText(blocking?blocked+" blocked  ·  In-app only":"Off");}
 void clear(){
  if(resolver!=null){resolver.stop();resolver=null;}
  shortcuts.setVisibility(0);blocked=0;counter();info.clear();extra.setVisibility(8);
  if(web!=null){WebView old=web;web=null;root.removeView(old);old.stopLoading();old.destroy();}
  found.clear();index=0;actions.setVisibility(8);choose.setVisibility(8);details.setVisibility(8);
  status.setText("LocalClip 4.1  •  MP4, MP3 & 4K merging\n\nPaste a public video link or share it to LocalClip. Save only videos you have permission to download.");
 }
 String name(int i){JSONObject result=info.get(found.get(i));if(result!=null)return result.optString("label")+"  ·  "+Links.host(found.get(i));Uri a=Uri.parse(found.get(i));String n=a.getLastPathSegment();return a.getHost()+"  /  "+(n==null?"video":n.replaceAll("[\\p{Cntrl}\\p{Cf}]",""));}
 void showResult(){
  boolean split=info.containsKey(found.get(index))&&info.get(found.get(index)).has("audio");
  actions.getChildAt(0).setVisibility(split?8:0);extra.getChildAt(0).setVisibility(split?8:0);
  ((Button)actions.getChildAt(1)).setText(split?"Download & merge":"Save video");
  extra.setVisibility(0);details.setText(name(index));details.setVisibility(0);actions.setVisibility(0);choose.setVisibility(found.size()>1?0:8);
  if(split){status.setText("Separate tracks. Allow about twice the final size in free space.");return;}
  status.setText("MP4 link "+(index+1)+" of "+found.size()+"  •  Check the source before saving.");
 }
 void add(String u){if(!Links.valid(u)||(blocking&&Links.ad(Links.host(u),Uri.parse(u).getPath()))||found.contains(u)||found.size()>=40)return;found.add(u);showResult();}
 void social(String input,String platform){
  Resolver task=new Resolver();resolver=task;
  status.setText("Looking for a public MP4 on "+platform+"…\nFirst use may take a minute. Clear to cancel.");
  new Thread(()->{
   JSONArray results=null;
   try{results=task.find(getApplicationContext(),input);}catch(Exception ignored){}
   final JSONArray items=results;
   runOnUiThread(()->{
    if(resolver!=task||isDestroyed())return;
    resolver=null;
    if(items!=null)for(int j=0;j<items.length();j++){
     JSONObject item=items.optJSONObject(j);if(item==null)continue;
     String link=item.optString("url");if(!Links.valid(link))continue;
     info.put(link,item);add(link);
    }
    if(found.isEmpty()){
     browse(input);
     if("Instagram".equals(platform))status.setText("Instagram did not return an MP4. Tap Play below or try the original public Reel link.");
    }
   });
  }).start();
 }
 void scan(){
  String input=url.getText().toString().trim();clear();
  if(!input.contains("://"))input="https://"+input;
  if(!Links.valid(input)){status.setText("Enter a valid public https:// link.");return;}
  getSystemService(InputMethodManager.class).hideSoftInputFromWindow(url.getWindowToken(),0);url.clearFocus();
  shortcuts.setVisibility(8);
  if(Links.mp4(input)){add(input);return;}
  String platform=Links.platform(input);if(!platform.isEmpty()){social(Links.cleanReel(input),platform);return;}browse(input);
 }
 void browse(String input){
  status.setText("Tap Play below to detect a public MP4.");
  final WebView w=new WebView(this);web=w;root.addView(w,root.indexOfChild(footer)-1,new LinearLayout.LayoutParams(-1,0,1));
  WebSettings s=w.getSettings();s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
  CookieManager.getInstance().setAcceptThirdPartyCookies(w,false);
  s.setSupportMultipleWindows(true);
  w.setWebChromeClient(new WebChromeClient(){public boolean onCreateWindow(WebView v,boolean dialog,boolean gesture,android.os.Message m){
   if(blocking){blocked++;counter();}return false;
  }});
  s.setSupportMultipleWindows(blocking);
  w.setWebViewClient(new WebViewClient(){
   public void onPageFinished(WebView view,String link){
    if(web==view&&blocking)view.evaluateJavascript("(()=>{let s=document.createElement('style');s.textContent='ins.adsbygoogle,iframe[src*=doubleclick],div[id^=div-gpt-ad],.ad-banner,.adsbygoogle,.ad-container,[data-ad-slot],.advertisement{display:none!important}';document.documentElement.appendChild(s)})()",null);
   }
   public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest r){if(blocking&&Links.ad(r.getUrl().getHost(),r.getUrl().getPath())){blocked++;counter();return true;}return !Links.valid(r.getUrl().toString());}
   public WebResourceResponse shouldInterceptRequest(WebView view,WebResourceRequest r){
    if(blocking&&Links.ad(r.getUrl().getHost(),r.getUrl().getPath())){
     runOnUiThread(()->{if(web==w){blocked++;counter();}});
     return new WebResourceResponse("text/plain","UTF-8",new java.io.ByteArrayInputStream(new byte[0]));
    }
    String link=r.getUrl().toString();if("GET".equals(r.getMethod())&&Links.mp4(link))runOnUiThread(()->{if(web==w)add(link);});return null;
   }
   public void onReceivedError(WebView view,WebResourceRequest r,WebResourceError e){if(web==w&&r.isForMainFrame()&&found.isEmpty())status.setText("Page unavailable. Check the link or your connection.");}
  });
  w.setDownloadListener((link,agent,disposition,mime,size)->{if(web==w&&(Links.mp4(link)||"video/mp4".equalsIgnoreCase(mime)))add(link);});
  w.loadUrl(input);
  w.postDelayed(new Runnable(){public void run(){
   if(w!=web)return;
   w.evaluateJavascript("Array.from(document.querySelectorAll('video,video source,meta[property=\"og:video\"],meta[property=\"og:video:url\"],meta[property=\"og:video:secure_url\"]')).slice(0,30).map(v=>[v.currentSrc||v.src||v.content,v.type||''])",value->{
    if(web!=w)return;
    try{JSONArray a=new JSONArray(value);for(int i=0;i<a.length();i++){JSONArray item=a.getJSONArray(i);String link=item.getString(0);if(Links.mp4(link)||item.optString(1).equalsIgnoreCase("video/mp4"))add(link);}}catch(Exception ignored){}
   });w.postDelayed(this,1800);
  }},800);
  w.postDelayed(()->{if(web==w&&found.isEmpty()&&w.getProgress()==100)status.setText("Instagram".equals(Links.platform(input))?"No video detected. Check whether this is a photo, a restricted post or a Reel. Try Play or Find MP4 again.":"No direct MP4 yet. Try Play. Protected and segmented streams are unsupported.");},14000);
 }
 void open(){
  Intent i=new Intent(Intent.ACTION_VIEW,Uri.parse(found.get(index))).setPackage("com.android.chrome");
  try{startActivity(i);}catch(ActivityNotFoundException e){try{startActivity(i.setPackage(null));}catch(Exception x){toast("Install a browser to open this link.");}}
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
  }catch(Exception e){toast("Could not start download. Try again.");}
 }
 protected void onPause(){if(web!=null)web.onPause();super.onPause();}
 protected void onResume(){super.onResume();if(web!=null)web.onResume();}
 protected void onDestroy(){job.removeCallbacks(refresh);clear();super.onDestroy();}
}
