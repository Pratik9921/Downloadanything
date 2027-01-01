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
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONTokener
import java.util.concurrent.atomic.AtomicInteger

class MainActivity : BrowserActivity()
class PrivateActivity : BrowserActivity()
class ProxyActivity : BrowserActivity()

enum class Panel { TABS, SHIELD, MEDIA, DOWNLOADS, SAVED, PROXY, SHORTCUT, STATUS, PRIVACY, HISTORY }

class Page(val view: WebView) {
    var url by mutableStateOf("")
    var title by mutableStateOf("")
    var progress by mutableIntStateOf(0)
    var failure by mutableStateOf(false)
    var desktop by mutableStateOf(false)
    val media = mutableStateListOf<Media>()
    val hits = AtomicInteger()
    @Volatile var origin = ""
    @Volatile var filtering = true
    fun add(item: Media) {
        val index = media.indexOfFirst { it.url == item.url }
        if (index >= 0) {
            if (item.detail.isNotEmpty()) media[index] = item
        } else if (media.size < 24) media.add(item)
    }
    fun destroy() {
        (view.parent as? ViewGroup)?.removeView(view)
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
    var full by mutableStateOf<View?>(null)
    var ready by mutableStateOf(false)
    var problem by mutableStateOf("")
    var shieldReady by mutableStateOf(false)
    var pendingProxy = ""
    var folderRefresh by mutableIntStateOf(0)
    val saved = mutableStateListOf<Link>()
    val history = mutableStateListOf<Link>()
    val dials = mutableStateListOf<Link>()
    private var profile: String? = null
    private var customCallback: WebChromeClient.CustomViewCallback? = null
    private var resumed = false
    private var launchUrl: String? = null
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
        restore("saved", saved)
        restore("history", history)
        restore("dials",dials)
        if (!normal || !prefs.contains("dials")) dials.addAll(listOf(
            Link("YouTube","https://m.youtube.com/"),Link("Instagram","https://www.instagram.com/"),
            Link("Facebook","https://m.facebook.com/"),Link("X","https://x.com/"),
            Link("Pinterest","https://www.pinterest.com/"), Link("Reddit","https://www.reddit.com/")))
        if (normal) Transfers.restore(this)
        if (normal && intent.action == "app.secure.browser.DOWNLOADS") panel=Panel.DOWNLOADS
        setContent { SecureBrowser(this) }
        launchUrl = when {
            normal -> readLink(intent)
            proxy -> intent.getStringExtra("page")?.let(Policy::https)
            else -> null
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
                        val endpoint = Policy.proxy(intent.getStringExtra("server").orEmpty())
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
        resumed = true
        current?.view?.onResume()
        folderRefresh++
    }
    override fun onPause() {
        current?.view?.onPause()
        resumed = false
        super.onPause()
    }
    override fun onDestroy() {
        exitVideo()
        pages.forEach(Page::destroy)
        pages.clear()
        profile?.let { name -> runCatching { ProfileStore.getInstance().deleteProfile(name) } }
        super.onDestroy()
    }
    fun exitVideo() {
        if (full == null) return
        full = null
        val cb = customCallback
        customCallback = null
        cb?.onCustomViewHidden()
        WindowCompat.getInsetsController(window,window.decorView).show(WindowInsetsCompat.Type.systemBars())
    }
    fun openProxy(url: String = "") {
        pendingProxy = url
        panel = Panel.PROXY
    }
    fun select(page: Page?) {
        panel = null
        if (page === current) return
        exitVideo()
        current?.view?.onPause()
        current = page
        if (resumed) page?.view?.onResume()
    }
    fun close(page: Page) {
        pages.remove(page)
        if (current === page) select(pages.lastOrNull())
        page.destroy()
        if (!normal && pages.isEmpty()) finish()
    }
    fun go(text: String, new: Boolean = false) {
        if (!ready) return
        val url = Policy.address(text) ?: return say("Enter an HTTPS address or search term")
        val p = if (new || current == null) {
            if (pages.size >= 10) { panel = Panel.TABS; return say("Close a tab to free memory") }
            makePage().also { pages.add(it); select(it) }
        } else current!!
        panel = null
        begin(p, url)
        p.view.loadUrl(url)
    }
    private fun begin(p: Page, url: String) {
        p.origin = url
        p.url = url
        p.title = ""
        p.failure = false
        p.media.clear()
        p.filtering = prefs.getBoolean("shield",true) && !prefs.getBoolean("allow." + Uri.parse(url).host,false)
        if (normal) Policy.media(url)?.let(p::add)
    }
    fun toggleSite(p: Page) {
        val host = Uri.parse(p.url).host ?: return
        if (normal) prefs.edit().putBoolean("allow.$host",p.filtering).apply()
        p.filtering = !p.filtering
        if (!normal) temporaryAllow[host] = !p.filtering
        panel = null
        p.view.reload()
    }
    private val temporaryAllow = mutableMapOf<String,Boolean>()
    fun desktop(p: Page) {
        p.desktop = !p.desktop
        val settings = p.view.settings
        settings.userAgentString = if (p.desktop) WebSettings.getDefaultUserAgent(this)
            .replace(Regex("""\([^)]*Android[^)]*\)"""),"(X11; Linux x86_64)").replace(" Mobile","")
            else WebSettings.getDefaultUserAgent(this)
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = p.desktop
        p.view.reload()
    }
    fun scan(p: Page) {
        if (!normal || p.url.isBlank()) return
        val at = p.origin
        // One snapshot on navigation or explicit tap. No JS-to-Android bridge.
        p.view.evaluateJavascript("""Array.from(document.querySelectorAll('video,audio,video source,audio source'))
          .slice(0,20).map(e=>[String(e.currentSrc||e.src||'').slice(0,16385),
            e.type||'',e.videoWidth||0,e.videoHeight||0])""") { raw ->
            if (at != p.origin || !pages.contains(p)) return@evaluateJavascript
            runCatching {
                val a = JSONTokener(raw).nextValue() as JSONArray
                for (i in 0 until a.length()) {
                    val row = a.getJSONArray(i)
                    val detail = if (row.optInt(2)>0) row.optInt(2).toString()+" × "+row.optInt(3) else ""
                    Policy.media(row.getString(0), row.optString(1),detail)?.let(p::add)
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun makePage(): Page {
        val w = WebView(this)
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
        w.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) = request.deny()
            override fun onReceivedTitle(view: WebView, title: String?) { p.title = title.orEmpty().take(140) }
            override fun onProgressChanged(view: WebView, value: Int) { p.progress = value }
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
                return Policy.https(s) == null
            }
            override fun onPageStarted(view: WebView,url: String,icon: Bitmap?) {
                begin(p,url)
                if (!normal) p.filtering = temporaryAllow[Uri.parse(url).host] != true
            }
            override fun doUpdateVisitedHistory(v: WebView,url: String,reload: Boolean) {
                if (p.url != url && Policy.https(url)!=null) {
                    p.origin = url
                    p.url = url
                    p.media.clear()
                }
            }
            override fun onPageFinished(view: WebView,url: String) {
                if (p.failure || url != view.url || Policy.https(url)==null) return
                if (p.filtering) view.evaluateJavascript(Shields.css(Uri.parse(url).host.orEmpty()),null)
                scan(p)
                if (normal && prefs.getBoolean("historyOn",false) && Policy.media(url)==null) {
                    history.removeAll { it.url == url }
                    history.add(0,Link(p.title.ifEmpty { Uri.parse(url).host.orEmpty() },url))
                    while (history.size>80) history.removeAt(history.lastIndex)
                    persist("history",history)
                }
            }
            override fun shouldInterceptRequest(view: WebView,r: WebResourceRequest): WebResourceResponse? {
                val at = p.origin
                if (p.filtering && Shields.blocks(r, at)) {
                    p.hits.incrementAndGet()
                    return WebResourceResponse("text/plain","utf-8",204,"No Content",emptyMap(),null)
                }
                if (normal && r.method == "GET" && r.url.scheme == "https" &&
                    r.url.lastPathSegment?.substringAfterLast('.')?.lowercase() in setOf("mp4","mov","webm","mkv","m3u8","mpd","m4a","mp3","m4v","ogg","aac")) {
                    Policy.media(r.url.toString())?.let { m ->
                        view.post { if (at == p.origin && pages.contains(p)) p.add(m) }
                    }
                }
                return null
            }
            override fun onReceivedError(view: WebView,r: WebResourceRequest,e: WebResourceError) {
                if (r.isForMainFrame) { p.failure = true; p.progress = 100 }
            }
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                close(p)
                say("This tab stopped. Open it again.")
                return true
            }
        }
        w.setDownloadListener { url,_,_,mime,_ ->
            val m = Policy.media(url,mime.orEmpty())
            if (m != null && normal && p === current) {
                p.add(m)
                panel = Panel.MEDIA
            } else say("Only direct media in normal tabs can be saved")
        }
        return p
    }
}
