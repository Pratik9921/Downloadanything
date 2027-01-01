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
        if (suffix.isNotEmpty()) WebView.setDataDirectorySuffix(suffix)
    }
    override fun onCreate() {
        super.onCreate()
        CoroutineScope(Dispatchers.IO).launch { Shields.load(this@SecureApp) }
    }
}

object Shields {
    private external fun initialize(data: ByteArray): Boolean
    private external fun matches(url: String, page: String, kind: String, method: String): Boolean
    val ready = CompletableDeferred<Boolean>()
    @Volatile private var active = false
    @Volatile private var selectors = emptyMap<String, List<String>>()
    private val baseline = listOf("doubleclick.net","googlesyndication.com","google-analytics.com",
        "adservice.google.com", "adsrvr.org", "adnxs.com", "scorecardresearch.com","taboola.com","outbrain.com")
    fun load(context: Context) {
        active = runCatching {
            System.loadLibrary("secure_shields")
            context.assets.open("network.dat").use { initialize(it.readBytes()) }
        }.getOrDefault(false)
        ready.complete(active)
        val css = hashMapOf<String, MutableList<String>>()
        for (name in listOf("easylist.txt","ublock.txt")) {
            context.assets.open(name).bufferedReader().useLines { lines ->
                lines.filter { it.startsWith("S ") }.forEach { line ->
                    val rule = line.drop(2)
                    val filter = rule.substringAfter(' ', "")
                    if (filter.isNotEmpty() && filter.none { it in "{}@" })
                        css.getOrPut(rule.substringBefore(' ')) { mutableListOf() }.add(filter)
                }
            }
        }
        selectors = css
    }
    fun blocks(r: WebResourceRequest, page: String): Boolean {
        if (r.isForMainFrame || r.url.scheme != "https") return false
        val host = r.url.host ?: return false
        if (!active) return baseline.any { host == it || host.endsWith(".$it") }
        val path = r.url.path.orEmpty()
        val kind = r.requestHeaders.entries.firstOrNull { it.key.equals("Sec-Fetch-Dest", true) }?.value
        val type = when {
            kind == "script" || path.endsWith(".js") -> "script"
            kind == "style" || path.endsWith(".css") -> "stylesheet"
            kind == "iframe" -> "subdocument"
            kind == "font" -> "font"
            kind == "image" || r.requestHeaders["Accept"]?.startsWith("image/") == true -> "image"
            kind in listOf("video","audio") -> "media"
            kind == "empty" || r.method == "POST" -> "xmlhttprequest"
            else -> "other"
        }
        return matches(r.url.toString(), page, type, r.method)
    }
    fun css(host: String): String {
        val rules = mutableListOf(".adsbygoogle","ins[data-ad-client]","iframe[src*='doubleclick.net']",
            "[id^='div-gpt-ad-']","[data-ad-slot]","[aria-label='Advertisement']")
        if (host == "youtube.com" || host.endsWith(".youtube.com"))
            rules.addAll(listOf("ytm-promoted-sparkles-web-renderer","ytm-ad-slot-renderer","ytd-ad-slot-renderer","#masthead-ad"))
        var domain = host
        while (domain.contains('.')) {
            selectors[domain]?.let(rules::addAll)
            domain = domain.substringAfter('.')
        }
        val text = rules.distinct().joinToString("\n") { "$it{display:none!important}" }
        return """(()=>{if(document.getElementById('secure-css'))return;const s=document.createElement('style');
            s.id='secure-css';s.textContent=${JSONObject.quote(text)};document.documentElement.appendChild(s)})()"""
    }
}
