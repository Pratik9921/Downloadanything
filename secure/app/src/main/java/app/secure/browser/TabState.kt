package app.secure.browser

import android.os.Bundle
import org.json.JSONArray

/** A compact task checkpoint, not a second browsing-history database. */
data class TabState(val url:String,val gecko:Boolean,val seconds:Int=0,val scroll:Int=0) {
    fun save()=Bundle().apply {
        putString("url",url)
        putBoolean("gecko",gecko)
        putInt("seconds",seconds)
        putInt("scroll",scroll)
    }
    companion object {
        private val sensitive=Regex("""(?:[?&#])(?:access_token|id_token|token|code|password|signature|sig|x-amz-signature)=""",RegexOption.IGNORE_CASE)
        fun eligible(url:String) = url.length<=4096 && Policy.https(url)!=null &&
            !sensitive.containsMatchIn(url) && !Policy.playbackHost(android.net.Uri.parse(url).host)
        fun read(bundle:Bundle):TabState? {
            val url=bundle.getString("url")?.takeIf(::eligible)?:return null
            return TabState(url,bundle.getBoolean("gecko"),bundle.getInt("seconds").coerceIn(0,604800),
                bundle.getInt("scroll").coerceIn(0,10000000))
        }
    }
}
fun Page.checkpoint(data:JSONArray) {
    position=data.optInt(0,0).coerceIn(0,604800)
    scroll=data.optInt(1,0).coerceIn(0,10000000)
}
fun BrowserActivity.saveTabs(out:Bundle) {
    if(!normal || !ready)return
    val tabs=Bundle()
    for(p in pages){
        if(!TabState.eligible(p.url))continue
        val index=tabs.getInt("count")
        if(index>=10)break
        tabs.putBundle("tab$index",TabState(p.url,p.engine!=null,p.position,p.scroll).save())
        if(p===current)tabs.putInt("selected",index)
        tabs.putInt("count",index+1)
    }
    out.putBundle("normalTabs",tabs)
}
