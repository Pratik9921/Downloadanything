package app.secure.browser

import org.json.JSONArray

/** One bounded read of public media sources, without hooking page APIs or taking credentials. */
object Discovery {
    var snapshot = ""
        private set
    var playback = ""
        private set
    fun load(context:android.content.Context) {
        playback=context.assets.open("secure-video/playback.js").bufferedReader().use { it.readText() }
        val script=context.assets.open("secure-video/inspect.js").bufferedReader().use { it.readText() }
        snapshot=script.substringAfter("= ").trim().removeSuffix(";")+"()"
    }
    data class Found(val hasPlayer:Boolean,val files:List<Media>,val siteAction:Boolean=false)
    fun decode(raw: String, page:String=""): Found {
        val parsed=JSONArray(raw)
        val entries=parsed.getJSONArray(1)
        val media=buildList {
            for (i in 0 until minOf(32,entries.length())) {
                val row=entries.optJSONArray(i) ?: continue
                val width=row.optInt(2)
                val height=row.optInt(3)
                val size=if(width in 1..16384 && height in 1..16384) "$width × $height" else ""
                val detail=if(row.optBoolean(4)) listOf("Playing",size).filter(String::isNotBlank).joinToString(" · ") else size
                val url=row.optString(0)
                val type=row.optString(1)
                val source=if(row.optString(5).isNotEmpty())
                    Policy.watchFile(page,parsed.optString(2),url,type,row.optString(5),row.optString(6),detail)
                else Policy.media(url,type,detail)
                source?.let { add(it) }
            }
        }
        return Found(parsed.optBoolean(0),media,parsed.optBoolean(3) && Policy.theaterPage(page))
    }
}
