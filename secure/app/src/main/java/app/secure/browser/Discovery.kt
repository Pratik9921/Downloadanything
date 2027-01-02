package app.secure.browser

import org.json.JSONArray

/** One bounded read of public media sources, without hooking page APIs or taking credentials. */
object Discovery {
    var snapshot = ""
        private set
    fun load(context:android.content.Context) {
        val script=context.assets.open("secure-video/inspect.js").bufferedReader().use { it.readText() }
        snapshot=script.substringAfter("= ").trim().removeSuffix(";")+"()"
    }
    data class Found(val hasPlayer:Boolean,val files:List<Media>)
    fun decode(raw: String): Found {
        val parsed=JSONArray(raw)
        val entries=parsed.getJSONArray(1)
        val media=buildList {
            for (i in 0 until minOf(32,entries.length())) {
                val row=entries.optJSONArray(i) ?: continue
                val width=row.optInt(2)
                val height=row.optInt(3)
                val size=if(width in 1..16384 && height in 1..16384) "$width × $height" else ""
                val detail=if(row.optBoolean(4)) listOf("Playing",size).filter(String::isNotBlank).joinToString(" · ") else size
                Policy.media(row.optString(0),row.optString(1),detail)?.let { add(it) }
            }
        }
        return Found(parsed.optBoolean(0),media)
    }
}
