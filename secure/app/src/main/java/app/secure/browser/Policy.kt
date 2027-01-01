package app.secure.browser

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URLEncoder

enum class Mode { NORMAL, PRIVATE, PROXY }
data class Link(val title: String, val url: String)
data class Media(val url: String, val ext: String, val detail: String = "") {
    val list get() = ext in setOf("m3u8", "mpd")
    val audio get() = ext in setOf("m4a","mp3","ogg","wav","opus","aac")
}
object Policy {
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
            else -> return "https://duckduckgo.com/?q=" + URLEncoder.encode(s, "UTF-8")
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
    fun proxy(text: String): String? {
        val m = server.matchEntire(text.trim()) ?: return null
        if (m.groupValues[2].toInt() !in 1..65535) return null
        val endpoint = "http://" + text.trim()
        return endpoint.takeIf { endpoint.toHttpUrlOrNull() != null }
    }
    fun media(s: String, mime: String = "", detail: String = ""): Media? {
        val u = https(s)?.toHttpUrlOrNull() ?: return null
        if (u.host == "googlevideo.com" || u.host.endsWith(".googlevideo.com")) return null
        if (u.queryParameterNames.any { it.lowercase() in setOf("range", "bytestart", "byteend","startbyte","endbyte") }) return null
        val path = u.encodedPath.lowercase()
        val ext = path.substringAfterLast('.', "").takeIf { it in formats }
            ?: types[mime.substringBefore(';').trim().lowercase()] ?: return null
        if (ext !in listOf("m3u8","mpd") &&
            Regex("""/(?:init|chunk|seg(?:ment)?|frag(?:ment)?)[-_.]?\d*\.([a-z0-9]+)$""").containsMatchIn(path)) return null
        return Media(u.newBuilder().fragment(null).build().toString(), ext, detail)
    }
    fun fileName(title: String): String =
        title.replace(Regex("""[^\p{L}\p{M}\p{N} ._()-]"""), " ").trim(' ','.').take(80).ifEmpty { "Secure" }
}
