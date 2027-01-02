package app.secure.browser

import android.app.Application
import android.content.Context
import android.webkit.WebResourceRequest
import android.webkit.WebView
import kotlinx.coroutines.*
import org.json.JSONObject

class SecureApp : Application() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        val suffix = getProcessName().substringAfter(':', "")
        if (suffix=="proxy" || suffix=="private") WebView.setDataDirectorySuffix(suffix)
    }
    override fun onCreate() {
        super.onCreate()
        if (getProcessName() !in setOf(packageName,"$packageName:private","$packageName:proxy")) return
        CoroutineScope(Dispatchers.IO).launch { Shields.load(this@SecureApp) }
    }
}

object Shields {
    private external fun initialize(data: ByteArray): Boolean
    private external fun matches(url: String, page: String, kind: String, method: String): Boolean
    val ready = CompletableDeferred<Boolean>()
    @Volatile private var active = false

    @Volatile private var selectors = emptyMap<String, List<String>>()
    @Volatile var genericScript = ""
        private set
    @Volatile var genericCount = 0
        private set
    private val domains = setOf("doubleclick.net", "googlesyndication.com", "googleadservices.com",
        "adservice.google.com","adsrvr.org","adnxs.com","scorecardresearch.com","taboola.com","outbrain.com",
        "popads.net","popcash.net","propellerads.com","adsterra.com","adform.net","exoclick.com",
        "adroll.com","criteo.com","criteo.net","ads-twitter.com","googletagservices.com")
    private val telemetry = setOf("google-analytics.com","connect.facebook.net","bat.bing.com","hotjar.com")
    private val adPaths = listOf("/pagead/","/api/stats/ads","/youtubei/v1/player/ad_break",
        "/pcs/activeview", "/gampad/ads", "/ads/track/", "/adserver/", "/adsbygoogle.js")
    private fun listed(host: String, groups: Set<String>): Boolean {
        var h=host
        while (true) {
            if (h in groups) return true
            val dot=h.indexOf('.')
            if (dot<0) return false
            h=h.substring(dot+1)
        }
    }
    fun adDestination(host: String): Boolean = listed(host.lowercase(),domains)
    fun knownAd(host:String,path:String):Boolean {
        return adDestination(host) || adPaths.any { path.startsWith(it,true) } ||
            host=="www.google.com" && path.startsWith("/aclk")
    }
    fun load(context: Context) {
        active = runCatching {
            System.loadLibrary("secure_shields")
            context.assets.open("network.dat").use { initialize(it.readBytes()) }
        }.getOrDefault(false)
        Discovery.load(context)
        ready.complete(active)
        val css = hashMapOf<String, MutableList<String>>()
        val generic = linkedSetOf<String>()
        val simple = Regex("[.#][A-Za-z_][A-Za-z0-9_-]{0,100}")
        for (name in listOf("easylist.txt","ublock.txt")) {
            context.assets.open(name).bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    if (line.startsWith("C ")) {
                        val rule = line.drop(2)
                        if (simple.matches(rule)) generic.add(rule)
                    } else if (line.startsWith("S ")) {
                        val rule = line.drop(2)
                        val filter = rule.substringAfter(' ', "")
                        if (filter.isNotEmpty() && filter.none { it in "{}@" })
                            css.getOrPut(rule.substringBefore(' ')) { mutableListOf() }.add(filter)
                    }
                }
            }
        }
        selectors = css
        // Simple class / ID selectors can be indexed by the browser. No DOM polling.
        val text = generic.chunked(96).joinToString("\n") { it.joinToString(",") + "{display:none!important}" }
        genericScript = style("generic", text, true)
        genericCount = generic.size
    }
    fun blocks(r: WebResourceRequest, page: String): Boolean {
        if (r.isForMainFrame || r.url.scheme != "https") return false
        val host = r.url.host?.lowercase() ?: return false
        val path = r.url.encodedPath.orEmpty()
        if (knownAd(host,path)) return true
        if (Policy.playbackHost(host) || Policy.youtubeImage(host)) return false
        if (!active) return listed(host,telemetry)
        val headers = r.requestHeaders
        val kind = headers["Sec-Fetch-Dest"] ?: headers["sec-fetch-dest"]
        val type = when {
            kind == "script" || path.endsWith(".js") -> "script"
            kind == "style" || path.endsWith(".css") -> "stylesheet"
            kind == "iframe" -> "subdocument"
            kind == "font" -> "font"
            kind == "image" || headers["Accept"]?.startsWith("image/") == true -> "image"
            kind == "video" || kind=="audio" -> "media"
            kind == "empty" || r.method == "POST" -> "xmlhttprequest"
            else -> "other"
        }
        return matches(r.url.toString(), page, type, r.method)
    }

    fun style(id:String,text:String,idle:Boolean=false):String {
        val schedule = if (idle) "if(window.requestIdleCallback)requestIdleCallback(install,{timeout:1800});else setTimeout(install,120);"
            else "install();"
        return """(()=>{if(self!==top)return;
            const key='secure-$id';
            const install=()=>{if(document.getElementById(key))return;
              const root=document.head||document.documentElement;
              if(!root){document.addEventListener('DOMContentLoaded',install,{once:true});return}
              const css=${JSONObject.quote(text)};
              const s=document.createElement('style');s.id=key;s.textContent=css;root.appendChild(s);
              if(!s.sheet && 'adoptedStyleSheets' in document)try{
                const set=new CSSStyleSheet();set.replaceSync(css);document.adoptedStyleSheets=[...document.adoptedStyleSheets,set];
              }catch(e){}
            };$schedule})()"""
    }
    fun css(host: String): String {
        val rules = mutableListOf(".adsbygoogle","ins[data-ad-client]","iframe[src*='doubleclick.net']",
            "[id^='div-gpt-ad-']","[id^='google_ads_iframe']","[data-ad-slot]","[data-ad-unit]",
            "[aria-label='Advertisement']", ".ad-container",".ad-banner",".ad-wrapper",".ad-placement",
            "iframe[src*='googlesyndication.com']", "a[href*='doubleclick.net/aclk']")
        if (Policy.isYouTube(host)) {
            rules.addAll(listOf("ytm-promoted-sparkles-web-renderer","ytm-ad-slot-renderer","ytd-ad-slot-renderer",
                "ytm-display-ad-renderer","ytm-promoted-video-renderer","ytm-promoted-sparkles-text-search-renderer",
                "ytm-companion-ad-renderer","ytm-in-feed-ad-layout-renderer","ytd-display-ad-renderer",
                "ytd-in-feed-ad-layout-renderer","ytd-promoted-video-renderer","ytd-companion-slot-renderer",
                "#masthead-ad","#player-ads",".ytp-ad-overlay-container",".ytp-ad-image-overlay"))
        }
        var domain = host
        while (domain.contains('.')) {
            selectors[domain]?.let(rules::addAll)
            domain = domain.substringAfter('.')
        }
        val text = rules.distinct().joinToString("\n") { "$it{display:none!important}" }
        return style("site",text)
    }
}
