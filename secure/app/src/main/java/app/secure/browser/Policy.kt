package app.secure.browser

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URLEncoder

enum class Mode { NORMAL, PRIVATE, PROXY }
data class Link(val title: String, val url: String)
data class Media(val url: String, val ext: String, val detail: String = "", val companionAudio:String = "") {
    val savable get() = ext != "mpd"
    val list get() = ext in setOf("m3u8", "mpd")
    val audio get() = ext in setOf("m4a","mp3","ogg","wav","opus","aac")
}
object Policy {
    const val google = "https://www.google.com/"
    const val youtube = "https://m.youtube.com/"
    fun search(s: String): String = google + "search?q=" + URLEncoder.encode(s.trim(),"UTF-8")
    fun isYouTube(host: String?) = host != null && (host=="youtu.be" || host=="youtube.com" || host.endsWith(".youtube.com"))
    fun playbackHost(h: String?) = h != null && (h=="googlevideo.com" || h.endsWith(".googlevideo.com"))
    fun youtubeImage(h: String?) = h != null && (h=="i.ytimg.com" || h=="i1.ytimg.com" || h=="yt3.ggpht.com")
    private val segment = Regex("""/(?:init|chunk|seg(?:ment)?|frag(?:ment)?|part|slice)[-_.]?\d*\.([a-z0-9]+)$""")
    private val partialFields = setOf("range","bytestart","byteend","startbyte","endbyte","sq")
    private val downloadHints = listOf("filename","file","download","name")
    fun videoPage(s: String): Boolean {
        val u = s.toHttpUrlOrNull() ?: return false
        return isYouTube(u.host) && (u.host=="youtu.be" || u.encodedPath=="/watch" ||
            u.encodedPath.startsWith("/shorts/") || u.encodedPath.startsWith("/embed/"))
    }
    private val youtubeSites = setOf("m.youtube.com","www.youtube.com","youtube.com","music.youtube.com")
    fun videoId(page:String):String? {
        val u=page.toHttpUrlOrNull() ?: return null
        if (!u.isHttps || u.host !in youtubeSites || u.port!=443) return null
        return (when(u.pathSegments.first()) {
            "watch" -> u.queryParameter("v")
            "shorts","embed" -> u.pathSegments.getOrNull(1)
            else -> null
        })?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) }
    }
    fun theaterPage(page:String) = videoId(page)!=null
    fun mobileLink(input:String):String? {
        val u = input.toHttpUrlOrNull() ?: return null
        if (!u.isHttps || u.username.isNotEmpty() || u.password.isNotEmpty()) return null
        return when {
            u.host == "youtu.be" -> {
                val id = u.pathSegments.first().takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) } ?: return null
                u.newBuilder().host("m.youtube.com").encodedPath("/watch").setQueryParameter("v", id).build().toString()
            }
            u.host in setOf("youtube.com","www.youtube.com") &&
                (u.encodedPath == "/" || videoPage(input) || u.encodedPath == "/results") ->
                    u.newBuilder().host("m.youtube.com").build().toString()
            else -> null
        }
    }
    private val scheme = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")
    private val server = Regex("""^([a-zA-Z0-9.-]+|\[[a-fA-F0-9:]+]):([0-9]{1,5})$""")
    private val types = mapOf("video/mp4" to "mp4", "video/webm" to "webm", "video/quicktime" to "mov",
        "audio/mpeg" to "mp3", "audio/mp4" to "m4a", "audio/ogg" to "ogg",
        "application/vnd.apple.mpegurl" to "m3u8", "application/x-mpegurl" to "m3u8",
        "application/dash+xml" to "mpd")
    private val formats = types.values.toSet() + listOf("mkv","wav","opus","aac","m4v")
    private val trackers = setOf("fbclid","gclid","msclkid","igshid","mc_cid","mc_eid")
    fun https(s: String): String? {
        if (s.length > 16384 || s.any { it < ' ' || it == '\\' }) return null
        val u = s.toHttpUrlOrNull() ?: return null
        if (!u.isHttps || u.username.isNotEmpty() || u.password.isNotEmpty()) return null
        return u.toString()
    }
    fun address(text: String): String? {
        val s = text.trim()
        if (s.isEmpty() || s.length > 16384) return null
        val u = when {
            s.startsWith("http://", true) -> "https://" + s.drop(7)
            s.startsWith("https://", true) -> s
            scheme.containsMatchIn(s) && !server.matches(s.substringBefore('/')) -> return null
            '.' in s && s.none(Char::isWhitespace) -> "https://$s"
            else -> return search(s)
        }
        val link = https(u)?.toHttpUrlOrNull() ?: return null
        if (link.query == null || media(link.toString()) != null ||
            link.queryParameterNames.any { it.lowercase() in setOf("sig","signature","token","x-amz-signature") })
            return link.toString()
        val b = link.newBuilder()
        link.queryParameterNames.filter { it.lowercase() in trackers || it.startsWith("utm_",true) }
            .forEach { b.removeAllQueryParameters(it) }
        return b.build().toString()
    }
    fun shared(text: String): String? =
        Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE).find(text)?.value
            ?.trimEnd('.', ',', ')', ']')?.let(::address)
    fun proxyAddress(text:String):String {
        val input=text.trim()
        return if(input.startsWith("http://",true)) input.drop(7).removeSuffix("/") else input
    }
    fun proxy(text: String): String? {
        val m = server.matchEntire(proxyAddress(text)) ?: return null
        if (m.groupValues[2].toInt() !in 1..65535) return null
        val endpoint = "http://" + proxyAddress(text)
        return endpoint.takeIf { endpoint.toHttpUrlOrNull() != null }
    }
    fun pathLooksLikeMedia(segment:String?):Boolean =
        segment?.substringAfterLast('.', "")?.lowercase() in formats
    fun typeHint(path: String, query:String?, dest:String?, accept:String?):String? {
        if (pathLooksLikeMedia(path)) return ""
        if (query != null && (query.contains("mime=",true) || query.contains("filename=",true) ||
                query.contains(".mp4",true) || query.contains("m3u8",true))) return ""
        if (dest=="video" || dest=="audio") {
            val mime = accept?.substringBefore(',')?.substringBefore(';')?.trim()?.lowercase()
            return mime?.takeIf { it in types }
        }
        return null
    }
    // Player metadata can offer whole, unencrypted files. Never infer one from a segment.
    private fun offer(link:String,kind:String):String? {
        val u=https(link)?.toHttpUrlOrNull() ?: return null
        if (!playbackHost(u.host) || u.port!=443 || u.encodedPath!="/videoplayback" ||
            u.fragment!=null || u.queryParameterNames.any {
                it.lowercase() in partialFields || it.lowercase() in setOf("s","cipher","signaturecipher","drm","live","ump","sabr")
            }) return null
        val actual=u.queryParameter("mime")?.substringBefore(';')?.lowercase()
        if (actual!=null && actual!=kind) return null
        return u.toString()
    }
    fun watchFile(page:String, id:String, url:String, mime:String, kind:String, audio:String, detail:String):Media? {
        if (id.isBlank() || videoId(page)!=id) return null
        val type=mime.substringBefore(';').lowercase().trim()
        val link=offer(url,type) ?: return null
        return when {
            kind=="combined" && type in setOf("video/mp4","video/webm") ->
                Media(link,if(type=="video/mp4")"mp4" else "webm",detail)
            kind=="pair" && type=="video/mp4" && audio!=url ->
                Media(link,"mp4",detail,offer(audio,"audio/mp4") ?: return null)
            kind=="audio" && type=="audio/mp4" -> Media(link,"m4a",detail)
            else -> null
        }
    }
    fun media(s: String, mime: String = "", detail: String = ""): Media? {
        val u = https(s)?.toHttpUrlOrNull() ?: return null
        if (playbackHost(u.host)) return null
        if (u.queryParameterNames.any { it.lowercase() in partialFields }) return null
        val path = u.encodedPath.lowercase()
        if (path.endsWith(".m4s") || path.endsWith(".ts") || segment.containsMatchIn(path)) return null
        val ext = path.substringAfterLast('.', "").takeIf { it in formats }
            ?: types[mime.substringBefore(';').trim().lowercase()]
            ?: types[u.queryParameter("mime")?.lowercase()]
            ?: types[u.queryParameter("type")?.lowercase()]
            ?: downloadHints.firstNotNullOfOrNull { key ->
                u.queryParameter(key)?.substringAfterLast('.', "")?.lowercase()?.takeIf { it in formats }
            } ?: return null
        return Media(u.newBuilder().fragment(null).build().toString(), ext, detail)
    }
    fun fileName(title: String): String =
        title.replace(Regex("""[^\p{L}\p{M}\p{N} ._()-]"""), " ").trim(' ','.').take(80).ifEmpty { "Secure" }
}
