package app.secure.browser

import android.annotation.SuppressLint
import android.content.*
import android.graphics.Bitmap
import android.net.Uri
import android.os.*
import android.view.*
import android.webkit.*
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.core.view.*
import androidx.lifecycle.lifecycleScope
import androidx.webkit.*
import java.util.concurrent.ConcurrentHashMap
import java.util.Locale
import org.json.JSONArray
import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicInteger

class MainActivity : BrowserActivity()
class PrivateActivity : BrowserActivity()
class ProxyActivity : BrowserActivity()

enum class Panel { TABS, SHIELD, MEDIA, DOWNLOADS, SAVED, PROXY, SHORTCUT, STATUS, PRIVACY, HISTORY }

class Page(val surface: View, val engine: GeckoTab? = null) {
    val view get() = surface as WebView
    val userAgent get() = engine?.ua ?: view.settings.userAgentString
    var engineReady by mutableStateOf(false)
    var engineError by mutableStateOf(false)
    var immersive by mutableStateOf(false)
    var playing by mutableStateOf(false)
    var audible=false
    var position=0
    var scroll=0
    var deferred=false
    var resumePoint:TabState?=null
    fun pauseMedia(){
        audible=false
        if(engine!=null)engine.pauseMedia()
        else if(Discovery.tab.isNotEmpty())view.evaluateJavascript(Discovery.tab+"('pause')",null)
    }
    var toolbarPinned by mutableStateOf(false)
    val collapsed get() = playing && !toolbarPinned && !desktop && !failure && Policy.theaterPage(url)
    fun playback(at:String,active:Boolean) {
        if(Policy.videoId(at)==null || Policy.videoId(at)!=Policy.videoId(origin))return
        playing=active
        if(!active)toolbarPinned=false
    }
    var blockBadge by mutableStateOf("")
    fun reload() { if(engine!=null) engine.reload() else view.reload() }
    fun canBack() = engine?.back ?: view.canGoBack()
    fun back() { if(engine!=null) engine.goBack() else view.goBack() }
    fun awake(on:Boolean) {
        if(engine!=null)engine.activate(on) else if(on)view.onResume() else view.onPause()
    }
    var url by mutableStateOf("")
    var title by mutableStateOf("")
    var progress by mutableIntStateOf(0)
    var failure by mutableStateOf(false)
    var hasPlayer by mutableStateOf(false)
    var playbackBridge=false
    var siteAction by mutableStateOf(false)
    var scanning by mutableStateOf(false)
    var scanIssue by mutableStateOf<Discovery.Issue?>(null)
    var scanId=0
    var startScript: ScriptHandler?=null
    var startHost=""
    var injected=false
    val seen=ConcurrentHashMap.newKeySet<String>()
    var desktop by mutableStateOf(false)
    val media = mutableStateListOf<Media>()
    val hits = AtomicInteger()
    var displayedHits by mutableIntStateOf(0)
    private val counting = java.util.concurrent.atomic.AtomicBoolean()
    fun blocked() {
        hits.incrementAndGet()
        if (counting.compareAndSet(false,true)) {
            view.postDelayed({
                counting.set(false)
                displayedHits=hits.get()
            },600)
        }
    }
    @Volatile var origin = ""
    var filtering by mutableStateOf(true)
    @Volatile var networkShield = true
    fun add(item: Media) {
        val index = media.indexOfFirst { it.url == item.url }
        if (index >= 0) {
            if (item.detail.isNotEmpty() && media[index]!=item) media[index] = item
        } else if (media.size < 24) media.add(item)
        else if (item.detail.startsWith("Playing")) media[media.lastIndex]=item
    }
    fun acceptSources(result:Discovery.Found,explicit:Boolean){
        if(explicit)scanning=false
        hasPlayer=result.hasPlayer
        siteAction=result.siteAction
        if(explicit)scanIssue=result.issue
        if(explicit && Policy.theaterPage(origin)){
            media.clear()
        }
        result.files.forEach(::add)
    }
    fun destroy() {
        (surface.parent as? ViewGroup)?.removeView(surface)
        if(engine!=null){engine.destroy();return}
        startScript?.remove()
        view.stopLoading()
        view.destroy()
    }
}

open class BrowserActivity : ComponentActivity() {
    val mode by lazy { when (this) {
        is PrivateActivity -> Mode.PRIVATE
        is ProxyActivity -> Mode.PROXY
        else -> Mode.NORMAL
    } }
    val prefs by lazy { getSharedPreferences("browser_" + mode.name, MODE_PRIVATE) }
    val pages = mutableStateListOf<Page>()
    var current by mutableStateOf<Page?>(null)
    var panel by mutableStateOf<Panel?>(null)
    var extension by mutableStateOf<ExtensionPanel?>(null)
    var light by mutableStateOf(false)
    var background by mutableStateOf(true)
        private set
    fun allowBackground(enabled:Boolean) {
        background=enabled && normal
        prefs.edit().putBoolean("background",background).apply()
    }
    fun useLight(value:Boolean) {
        light=value
        prefs.edit().putBoolean("light",value).apply()
    }
    fun dismissExtension() {
        val existing=extension ?: return
        extension=null
        existing.close()
    }
    var full by mutableStateOf<View?>(null)
    var ready by mutableStateOf(false)
    var problem by mutableStateOf("")
    var shieldReady by mutableStateOf(false)
    var pendingProxy = ""
    fun launchProxy(input:String,server:String) {
        if(!normal)return
        val address=Policy.proxyAddress(server)
        if(Policy.proxy(address)==null)return say("Enter a valid proxy host and port")
        val target=Policy.address(input.ifBlank { Policy.google }) ?: return say("Check the address")
        prefs.edit().putString("server",address).apply()
        startActivity(Intent(this,ProxyActivity::class.java).putExtra("server",address).putExtra("page",target))
        panel=null
    }
    var folderRefresh by mutableIntStateOf(0)
    val saved = mutableStateListOf<Link>()
    val history = mutableStateListOf<Link>()
    val dials = mutableStateListOf<Link>()
    private var profile: String? = null
    private var customCallback: WebChromeClient.CustomViewCallback? = null
    private var resumed = false
    private var stopped=false
    private var webRead=0
    private var webPending=false
    private var savedTabs:Bundle?=null
    private var launchUrl: String? = null
    val canSave get() = mode != Mode.PRIVATE
    val proxyServer get() = if(proxy) intent.getStringExtra("server").orEmpty().trim() else ""
    val normal get() = mode == Mode.NORMAL
    val proxy get() = mode == Mode.PROXY

    fun say(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    private fun restore(key: String, list: MutableList<Link>) {
        if (!normal) return
        runCatching {
            val json = JSONArray(prefs.getString(key,"[]"))
            for (i in 0 until json.length()) {
                val row = json.getJSONArray(i)
                Policy.https(row.getString(1))?.let { list.add(Link(row.getString(0),it)) }
            }
        }
    }
    fun persist(key: String, list: List<Link>) {
        if (!normal) return
        val array = JSONArray()
        list.forEach { array.put(JSONArray().put(it.title).put(it.url)) }
        prefs.edit().putString(key, array.toString()).apply()
    }
    fun bookmark() {
        val p = current ?: return
        if (Policy.https(p.url) == null) return
        if (saved.removeAll { it.url == p.url }) say("Bookmark removed")
        else {
            saved.add(0, Link(p.title.ifBlank { Uri.parse(p.url).host.orEmpty() },p.url))
            say("Bookmark saved")
        }
        persist("saved",saved)
    }
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge()
        if (!normal) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        light=!normal || prefs.getBoolean("light",false)
        background=normal && prefs.getBoolean("background",true)
        if(normal)savedTabs=state?.getBundle("normalTabs")
        restore("saved", saved)
        restore("history", history)
        restore("dials",dials)
        if (!normal || !prefs.contains("dials")) dials.addAll(listOf(
            Link("YouTube",Policy.youtube),Link("Instagram","https://www.instagram.com/"),
            Link("Facebook","https://m.facebook.com/"),Link("X","https://x.com/"),
            Link("Pinterest","https://www.pinterest.com/"), Link("Reddit","https://www.reddit.com/"),
            Link("Google",Policy.google)))
        if (canSave) Transfers.restore(this)
        if (canSave && intent.action == "app.secure.browser.DOWNLOADS") panel=Panel.DOWNLOADS
        setContent { SecureBrowser(this) }
        launchUrl = when {
            normal -> if(savedTabs==null)readLink(intent) else null
            proxy -> intent.getStringExtra("page")?.let(Policy::https) ?: if (intent.action==null) Policy.google else null
            else -> null
        }
        if(normal && !light){
            // The normal browser does not depend on WebView's native rule database.
            activate()
            if(current==null)window.decorView.postOnAnimation {
                if(!isDestroyed && !isFinishing && !light && current==null && panel==null)
                    GeckoEngine.start(applicationContext)
            }
        }
        lifecycleScope.launch {
            shieldReady = Shields.ready.await()
            try {
                when (mode) {
                    Mode.NORMAL -> activate()
                    Mode.PRIVATE -> {
                        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                            problem = "Private tabs need a newer Android System WebView. Update it and try again."
                            return@launch
                        }
                        val store = ProfileStore.getInstance()
                        store.allProfileNames.filter { it.startsWith("session_") }.forEach {
                            runCatching { store.deleteProfile(it) }
                        }
                        profile = "session_" + java.util.UUID.randomUUID().toString()
                        activate()
                    }
                    Mode.PROXY -> {
                        val endpoint = Policy.proxy(proxyServer)
                        if (endpoint == null || !WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
                            problem = "Proxy mode unavailable. No page was opened."
                            return@launch
                        }
                        val cfg = ProxyConfig.Builder().addProxyRule(endpoint).removeImplicitRules().build()
                        ProxyController.getInstance().setProxyOverride(cfg,mainExecutor) {
                            if (!isDestroyed && !isFinishing) activate()
                        }
                    }
                }
            } catch (_: Exception) { problem = "Browser setup failed. Check Android System WebView." }
        }
    }
    private fun activate() {
        if (!ready) {
            ready = true
            savedTabs?.let { state ->
                savedTabs=null
                for(i in 0 until state.getInt("count").coerceIn(0,10)) {
                    val point=state.getBundle("tab$i")?.let { TabState.read(it) } ?: continue
                    val p=newPage(point.gecko)
                    p.deferred=true
                    p.url=point.url
                    p.origin=point.url
                    p.position=point.seconds
                    p.scroll=point.scroll
                    p.resumePoint=point
                    pages.add(p)
                }
                pages.getOrNull(state.getInt("selected",-1))?.let(::select)
            }
            launchUrl?.let { go(it) }
            launchUrl = null
        }
    }
    private fun readLink(i: Intent?): String? = when(i?.action) {
        Intent.ACTION_VIEW -> i.dataString?.let(Policy::https)
        Intent.ACTION_SEND -> Policy.shared(i.getStringExtra(Intent.EXTRA_TEXT).orEmpty())
        else -> null
    }
    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        setIntent(i)
        if (normal && i.action == "app.secure.browser.DOWNLOADS") panel=Panel.DOWNLOADS
        readLink(i)?.let { if (ready) go(it,true) else launchUrl = it }
    }
    override fun onResume() {
        super.onResume()
        stopped=false
        webRead++
        webPending=false
        resumed = true
        if(normal)current?.let { PlaybackService.release(this,it) }
        current?.awake(true)
        folderRefresh++
    }
    fun audioChanged(p:Page,audible:Boolean) {
        p.audible=audible
        if(!audible && normal)PlaybackService.release(this,p)
        if(audible && current!==p)p.pauseMedia()
    }
    private fun webCheckpoint(p:Page) {
        if(!normal || p.engine!=null || Discovery.tab.isEmpty())return
        val at=p.url
        val request=++webRead
        webPending=true
        p.view.evaluateJavascript(Discovery.tab+"()") { raw ->
            if(request!=webRead)return@evaluateJavascript
            webPending=false
            if(current!==p || p.url!=at || isDestroyed || resumed)return@evaluateJavascript
            val state=runCatching { JSONArray(raw) }.getOrNull()
            if(state!=null)p.checkpoint(state)
            audioChanged(p,state?.optBoolean(2)==true)
            if(p.audible && background) {
                if(!PlaybackService.keep(this,p))p.pauseMedia()
                // WebView has no Gecko media session delegate. Only check while a
                // background sound is active, so the service can stop when it ends.
                else lifecycleScope.launch {
                    delay(4000)
                    if(request==webRead && !resumed && current===p && p.audible && p.url==at)webCheckpoint(p)
                }
            }
            if(stopped && !p.audible)p.awake(false)
        }
    }
    override fun onUserLeaveHint() {
        // Ask while the page is still visible. onStop can otherwise race the
        // WebView callback and pause a video before we know it has sound.
        if(normal && background)current?.takeIf{it.engine==null && Discovery.tab.isNotEmpty()}?.let { p ->
            val at=p.url
            val request=webRead
            p.view.evaluateJavascript(Discovery.tab+"()"){ raw->
                if(!resumed || request!=webRead || isDestroyed || current!==p || p.url!=at)return@evaluateJavascript
                val state=runCatching{JSONArray(raw)}.getOrNull() ?: return@evaluateJavascript
                p.checkpoint(state)
                audioChanged(p,state.optBoolean(2))
            }
        }
        super.onUserLeaveHint()
    }
    override fun onPause() {
        resumed = false
        if(normal)current?.let {
            if(it.engine!=null)it.engine.checkpoint() else webCheckpoint(it)
            if(background && it.audible && !PlaybackService.keep(this,it))it.pauseMedia()
        }
        super.onPause()
    }
    override fun onStop() {
        stopped=true
        current?.let {
            val awaitingAudio=it.engine==null && webPending && background && !isFinishing
            if(!background || isFinishing || (!it.audible && !awaitingAudio)) {
                it.pauseMedia()
                if(normal)PlaybackService.release(this,it)
            }
            if(!awaitingAudio && (it.engine!=null || !it.audible))it.awake(false)
        }
        super.onStop()
    }
    override fun onSaveInstanceState(outState:Bundle) {
        super.onSaveInstanceState(outState)
        saveTabs(outState)
    }
    override fun onDestroy() {
        if(normal)current?.let { PlaybackService.release(this,it) }
        dismissExtension()
        exitVideo()
        pages.forEach(Page::destroy)
        pages.clear()
        profile?.let { name -> runCatching { ProfileStore.getInstance().deleteProfile(name) } }
        super.onDestroy()
    }
    fun changeFull(p:Page,on:Boolean){
        p.immersive=on
        val controller=WindowCompat.getInsetsController(window,window.decorView)
        if(on){
            controller.systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else controller.show(WindowInsetsCompat.Type.systemBars())
    }
    fun exitVideo() {
        current?.takeIf { it.immersive }?.let {
            it.engine?.exitFull()
            changeFull(it,false)
        }
        if (full == null) return
        full = null
        val cb = customCallback
        customCallback = null
        cb?.onCustomViewHidden()
        WindowCompat.getInsetsController(window,window.decorView).show(WindowInsetsCompat.Type.systemBars())
    }
    fun normalGoogle() {
        if (normal) { go(Policy.google,true); return }
        startActivity(Intent(this,MainActivity::class.java).setAction(Intent.ACTION_VIEW)
            .setData(Uri.parse(Policy.google)).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }
    fun openProxy(url: String = "") {
        pendingProxy = url
        panel = Panel.PROXY
    }
    fun select(page: Page?) {
        panel = null
        if (page === current) return
        exitVideo()
        // A hidden video should not compete with the active player for the decoder.
        dismissExtension()
        current?.let {
            if(normal)PlaybackService.release(this,it)
            it.pauseMedia()
            it.awake(false)
        }
        current = page
        if(page!=null && page.deferred){
            page.deferred=false
            page.engine?.initialize(page)
            navigate(page,page.url)
        }
        if (resumed) page?.awake(true)
    }
    fun close(page: Page) {
        pages.remove(page)
        if (current === page) select(pages.lastOrNull())
        page.destroy()
        if (!normal && pages.isEmpty()) finish()
    }
    private fun newPage(gecko:Boolean):Page {
        if(!normal || !gecko)return makePage()
        val tab=GeckoTab(this)
        return Page(tab.widget,tab)
    }
    fun go(text: String, new: Boolean = false) {
        if (!ready) return
        val requested = Policy.address(text) ?: return say("Enter an HTTPS address or search term")
        val url = if(new || current?.desktop!=true) Policy.mobileLink(requested) ?: requested else requested
        val p = if (new || current == null) {
            if (pages.size >= 10) { panel = Panel.TABS; return say("Close a tab to free memory") }
            val next=newPage(!light)
            next.engine?.initialize(next)
            next.also { pages.add(it); select(it) }
        } else current!!
        panel = null
        navigate(p,url)
    }
    private fun navigate(p:Page,url:String){
        if(p.engine!=null) {
            begin(p,url)
            p.failure=p.engineError
            p.engine.load(url)
            return
        }
        prepare(p,url)
        begin(p, url)
        p.view.loadUrl(url)
    }
    private fun enabled(host:String):Boolean = if (normal)
        !prefs.getBoolean("allow.$host",false) else temporaryAllow[host]!=true

    private fun prepare(p:Page,url:String) {
        val host=Uri.parse(url).host?.lowercase(Locale.ROOT) ?: return
        val shield=enabled(host)
        val yt=Policy.isYouTube(host)
        p.view.settings.mediaPlaybackRequiresUserGesture=!yt
        if (p.startHost==host && shield==(p.startScript!=null)) return
        p.startScript?.remove()
        p.startHost=host
        p.startScript=null
        if (shield) runCatching {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                p.startScript=WebViewCompat.addDocumentStartJavaScript(p.view,Shields.css(host),setOf("https://$host"))
            }
        }
    }
    private fun resetSources(p:Page,url:String) {
        if(p.origin!=url){
            p.position=0
            p.scroll=0
            p.resumePoint=null
        }
        audioChanged(p,false)
        if(Policy.videoId(p.origin)!=Policy.videoId(url)){
            p.playing=false
            p.toolbarPinned=false
        }
        p.origin=url
        p.scanId++
        p.scanning=false
        p.scanIssue=null
        p.siteAction=false
        p.hasPlayer=false
        p.media.clear()
        p.seen.clear()
        if (canSave) Policy.media(url)?.let(p::add)
    }
    fun begin(p: Page, url: String) {
        val host=Uri.parse(url).host.orEmpty().lowercase(Locale.ROOT)
        p.url = url
        p.playing=false
        p.toolbarPinned=false
        p.title = ""
        p.failure = false
        p.injected=false
        p.filtering = p.engine!=null || enabled(host)
        p.networkShield=p.filtering
        resetSources(p,url)
    }
    private fun decorate(p:Page,url:String) {
        if (p.injected || !p.filtering || p.failure || p.origin!=url) return
        val host=Uri.parse(url).host?.lowercase(Locale.ROOT) ?: return
        p.injected=true
        p.view.evaluateJavascript(Shields.css(host),null)
        // Keep the big generic stylesheet off video playback and Google search pages.
        if (!Policy.isYouTube(host) && host!="www.google.com" && !Policy.pathLooksLikeMedia(Uri.parse(url).lastPathSegment)
            && Shields.genericScript.isNotEmpty()) p.view.evaluateJavascript(Shields.genericScript,null)
    }
    fun toggleSite(p: Page) {
        if(p.engine!=null) { if(p.engineReady)p.engine.openControls();return }
        val host = Uri.parse(p.url).host ?: return
        if (normal) prefs.edit().putBoolean("allow.$host",p.filtering).apply()
        p.filtering = !p.filtering
        if (!normal) temporaryAllow[host] = !p.filtering
        p.networkShield=p.filtering
        prepare(p,p.url)
        panel = null
        p.view.reload()
    }
    private val temporaryAllow = mutableMapOf<String,Boolean>()
    fun desktop(p: Page) {
        p.desktop = !p.desktop
        if(p.engine!=null) { p.engine.desktop(p.desktop);return }
        val settings = p.view.settings
        settings.userAgentString = if (p.desktop) WebSettings.getDefaultUserAgent(this)
            .replace(Regex("""\([^)]*Android[^)]*\)"""),"(X11; Linux x86_64)").replace(" Mobile","")
            else WebSettings.getDefaultUserAgent(this)
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = p.desktop
        p.view.reload()
    }
    fun showMedia(p:Page) {
        if (!canSave) return
        if(current!==p)return
        panel=Panel.MEDIA
        scan(p,true)
    }
    fun siteDownload(p:Page) {
        if(!canSave || p!==current || !p.siteAction || !Policy.theaterPage(p.url))return
        panel=null
        if(p.engine!=null) p.engine.siteDownload(p.url)
        else {
            val at=org.json.JSONObject.quote(p.url)
            p.view.evaluateJavascript("location.href===$at && "+Discovery.snapshot.dropLast(2)+"(true)") {
                if(it!="true")say("Reopen the video to check available downloads")
            }
        }
    }
    fun scan(p: Page, explicit:Boolean=false) {
        if (!canSave || p.url.isBlank() || !pages.contains(p)) return
        if (!explicit && p.scanning) return
        val at = p.origin
        val id=++p.scanId
        p.scanning=explicit
        if (explicit) {
            p.scanIssue=null
            p.surface.postDelayed({
                if (p.scanId==id && p.scanning && pages.contains(p)){
                    p.scanId++
                    p.scanning=false
                    p.scanIssue=Discovery.Issue.TIMEOUT
                }
            },if(Policy.theaterPage(at))6800 else 2500)
        }
        if(p.engine!=null){p.engine.scan(id);return}
        if(explicit && p.playbackBridge && Policy.theaterPage(at)) {
            val fn=Discovery.snapshot.dropLast(2)
            p.view.evaluateJavascript("""
                (()=>{const url=location.href;
                Promise.resolve().then(()=>$fn(false,true)).catch(()=>[false,[],'',false,'incomplete']).then(sources=>{
                    SecurePlayback.postMessage(JSON.stringify({url,sources,scanId:$id}));
                });})()
            """.trimIndent(),null)
            return
        }
        p.view.evaluateJavascript(Discovery.snapshot) { raw ->
            if (id!=p.scanId || !pages.contains(p)) return@evaluateJavascript
            runCatching { Discovery.decode(raw,at) }.onSuccess {
                p.acceptSources(it,explicit)
            }.onFailure {
                if(explicit){p.scanning=false;p.scanIssue=Discovery.Issue.INCOMPLETE}
            }
        }
    }

    fun location(p:Page,url:String) {
        if(p.url==url || Policy.https(url)==null)return
        val old=Policy.videoId(p.origin)
        if (p.origin.substringBefore('#') != url.substringBefore('#') && (old==null || old!=Policy.videoId(url)))
            resetSources(p,url)
        else p.origin=url
        p.url=url
    }
    fun recordHistory(p:Page,url:String) {
        if (!normal || !prefs.getBoolean("historyOn",false) || Policy.https(url)==null || Policy.media(url)!=null) return
        history.removeAll { it.url==url }
        history.add(0,Link(p.title.ifEmpty { Uri.parse(url).host.orEmpty() },url))
        while(history.size>80)history.removeAt(history.lastIndex)
        persist("history",history)
    }
    @SuppressLint("SetJavaScriptEnabled")
    private fun makePage(): Page {
        val w = WebView(this)
        w.setBackgroundColor(0xff0a0e14.toInt())
        w.overScrollMode=View.OVER_SCROLL_IF_CONTENT_SCROLLS
        w.isVerticalScrollBarEnabled=false
        profile?.let { WebViewCompat.setProfile(w,it) }
        val p = Page(w)
        w.settings.apply {
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            safeBrowsingEnabled = true
            javaScriptEnabled = true
            domStorageEnabled = true
            setGeolocationEnabled(false)
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(true)
            mediaPlaybackRequiresUserGesture = true
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = true
            if (!normal) cacheMode = WebSettings.LOAD_NO_CACHE
        }
        val cookies = if (profile != null) WebViewCompat.getProfile(w).cookieManager else CookieManager.getInstance()
        cookies.setAcceptThirdPartyCookies(w,false)
        val playbackOrigins=setOf("https://m.youtube.com","https://www.youtube.com","https://youtube.com","https://music.youtube.com")
        val canWatch=WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
        p.playbackBridge=canWatch
        if(canWatch) WebViewCompat.addWebMessageListener(w,"SecurePlayback",playbackOrigins) { _,message,_,main,_ ->
            if(main && current===p)runCatching {
                val data=message.data?.takeIf { it.length<=240000 } ?: return@runCatching
                val event=org.json.JSONObject(data)
                val url=event.optString("url")
                if(event.has("playing"))p.playback(url,event.optBoolean("playing"))
                else if(p.scanning && event.optInt("scanId")==p.scanId && Policy.theaterPage(p.origin) &&
                        Policy.videoId(url)==Policy.videoId(p.origin)) {
                    val found=Discovery.decode(event.getJSONArray("sources").toString(),p.origin)
                    p.acceptSources(found,true)
                }
            }
        }
        w.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) = request.deny()
            override fun onCreateWindow(view: WebView,dialog:Boolean,userGesture:Boolean,result:Message):Boolean {
                if (p.filtering) p.blocked()
                return false
            }
            override fun onReceivedTitle(view: WebView, title: String?) { p.title = title.orEmpty().take(140) }
            override fun onProgressChanged(view: WebView, value: Int) { if(value==100 || value<5 || value>=p.progress+5) p.progress = value }
            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                if (full != null || current !== p) { callback.onCustomViewHidden(); return }
                customCallback = callback
                full = view
                WindowCompat.getInsetsController(window,window.decorView).apply {
                    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    hide(WindowInsetsCompat.Type.systemBars())
                }
            }
            override fun onHideCustomView() = exitVideo()
        }
        w.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val s = request.url.toString()
                if (request.url.scheme == "http" && request.isForMainFrame && request.method == "GET") {
                    Policy.address(s)?.let(view::loadUrl)
                    return true
                }
                if (!request.isForMainFrame && request.url.scheme in listOf("blob","data","about")) return false
                if (Policy.https(s)==null) return true
                if (p.filtering && Shields.knownAd(request.url.host.orEmpty(),request.url.encodedPath.orEmpty())) {
                    p.blocked()
                    return true
                }
                if (request.isForMainFrame) {
                    if (!p.desktop && request.method=="GET" && request.hasGesture()) {
                        Policy.mobileLink(s)?.let { prepare(p,it); view.loadUrl(it); return true }
                    }
                    prepare(p,s)
                }
                return false
            }
            override fun onPageStarted(view: WebView,url: String,icon: Bitmap?) {
                begin(p,url)
                if (p.startHost != Uri.parse(url).host) prepare(p,url)
            }
            override fun doUpdateVisitedHistory(v: WebView,url: String,reload: Boolean) {
                location(p,url)
            }
            override fun onPageCommitVisible(view:WebView,url:String) { decorate(p,url) }
            override fun onPageFinished(view: WebView,url: String) {
                if (p.failure || url != view.url || Policy.https(url)==null) return
                decorate(p,url)
                p.resumePoint?.takeIf { it.url==url && Discovery.tab.isNotBlank() }?.let {
                    p.resumePoint=null
                    w.evaluateJavascript(Discovery.tab+"('restore',"+it.seconds+","+it.scroll+")",null)
                }
                if(canWatch && Policy.isYouTube(Uri.parse(url).host)) w.evaluateJavascript(Discovery.playback,null)
                if (current===p && !Policy.isYouTube(Uri.parse(url).host)) scan(p)
                recordHistory(p,url)
            }
            override fun shouldInterceptRequest(view: WebView,r: WebResourceRequest): WebResourceResponse? {
                val at = p.origin
                val u=r.url
                if (u.scheme!="https") return null
                if (Policy.playbackHost(u.host) || Policy.youtubeImage(u.host)) return null
                if (p.networkShield && Shields.blocks(r, at)) {
                    p.blocked()
                    return WebResourceResponse("text/plain","utf-8",204,"No Content",emptyMap(),null)
                }
                if (!canSave || r.method!="GET" || p.seen.size>=64) return null
                val hint=Policy.typeHint(u.encodedPath.orEmpty(),u.encodedQuery,
                    r.requestHeaders["Sec-Fetch-Dest"],r.requestHeaders["Accept"]) ?: return null
                val raw=u.toString()
                if (raw.length<=16384 && p.seen.add(raw)) Policy.media(raw,hint)?.let { m ->
                    view.post { if (at==p.origin && pages.contains(p)) p.add(m) }
                }
                return null
            }
            override fun onReceivedError(view: WebView,r: WebResourceRequest,e: WebResourceError) {
                if (r.isForMainFrame && p.origin==r.url.toString()) { p.failure = true; p.progress = 100 }
            }
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                close(p)
                say("This tab stopped. Open it again.")
                return true
            }
        }
        w.setDownloadListener { url,_,_,mime,_ ->
            val m = Policy.media(url,mime.orEmpty())
            if (m != null && canSave && p === current) {
                p.add(m)
                panel = Panel.MEDIA
            } else say("No direct media file in this tab")
        }
        return p
    }
}
