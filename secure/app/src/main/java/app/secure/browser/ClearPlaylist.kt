package app.secure.browser

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.net.Proxy

object DownloadRoute {
    /** A missing/malformed proxy may never turn a queued proxy transfer into a normal request. */
    fun bind(base:OkHttpClient,proxyWindow:Boolean,server:String):OkHttpClient {
        if (!proxyWindow && server.isEmpty()) return base
        val endpoint=Policy.proxy(server)?.toHttpUrl()
        if (!proxyWindow || endpoint==null) throw IOException("Missing proxy route")
        val address=InetSocketAddress.createUnresolved(endpoint.host,endpoint.port)
        return base.newBuilder().proxy(Proxy(Proxy.Type.HTTP,address)).build()
    }
}

class PlaylistError(message:String):IOException(message)

/** Same-origin, unencrypted finite HLS. Preserve the source container, never label TS as MP4. */
class ClearPlaylist(private val client:OkHttpClient,private val ua:String,private val folder:File,
                    private val stopped:()->Boolean,private val report:(Long,Long)->Unit) {
    private val http=client.newBuilder().followRedirects(false).build()
    private val variantRate=Regex("(?:^|[:,])BANDWIDTH=([0-9]+)")
    private val mapUri=Regex("""(?:^|[:,])URI="([^"]+)"""")
    private val rangePattern=Regex("""(\d+)(?:@(\d+))?""")
    private val limit=2L*1024*1024
    private var written=0L
    private var lastReport=0L
    private data class Segment(val url:HttpUrl,val start:Long=0,val length:Long=-1)
    private fun checkRunning() { if(stopped())throw InterruptedIOException() }
    private fun requireList(valid:Boolean,message:String="Invalid or unsupported playlist") {
        if (!valid) throw PlaylistError(message)
    }
    private fun resolve(base:HttpUrl,path:String):HttpUrl {
        val link=base.resolve(path) ?: throw PlaylistError("Invalid media address")
        requireList(link.isHttps && link.host==base.host && link.port==base.port &&
            link.username.isEmpty() && link.password.isEmpty(),"Playlist uses another server")
        return link
    }
    private fun get(s:Segment):okhttp3.Response {
        checkRunning()
        val r=Request.Builder().url(s.url).header("User-Agent",ua).header("Accept-Encoding","identity")
        if (s.length>0) r.header("Range","bytes="+s.start+"-"+(s.start+s.length-1))
        val result=http.newCall(r.build()).execute()
        val ok=if(s.length>0) result.code==206 && result.header("Content-Range")?.startsWith(
            "bytes "+s.start+"-"+(s.start+s.length-1)+"/")==true else result.code==200
        if (!ok || result.header("Content-Encoding","identity")!="identity") {
            result.close()
            throw PlaylistError("Playlist item unavailable (HTTP "+result.code+")")
        }
        return result
    }
    private fun readList(url:HttpUrl):List<String> = get(Segment(url)).use { response ->
        val source=response.body?.source() ?: throw PlaylistError("Empty playlist")
        requireList(!source.request(limit+1),"Playlist too long")
        val list=source.readUtf8().removePrefix("\uFEFF").lineSequence().map(String::trim)
            .filter { it.isNotBlank() }.toList()
        requireList(list.firstOrNull()=="#EXTM3U")
        requireList(list.none { it.startsWith("#EXT-X-KEY:") && it!="#EXT-X-KEY:METHOD=NONE" ||
            it.startsWith("#EXT-X-SESSION-KEY") },"Protected playlist unavailable")
        list
    }
    private fun segments(url:HttpUrl,lines:List<String>):List<Segment> {
        requireList(lines.lastOrNull()=="#EXT-X-ENDLIST","Live or incomplete playlist")
        val pieces=mutableListOf<Segment>()
        var expecting=false
        var range:String?=null
        for(line in lines) when {
            line.startsWith("#EXT-X-MAP:") -> {
                requireList(pieces.isEmpty() && !line.contains("BYTERANGE="))
                val init=mapUri.find(line)?.groupValues?.get(1) ?: throw PlaylistError("Invalid media header")
                pieces.add(Segment(resolve(url,init)))
            }
            line.startsWith("#EXTINF:") -> {
                requireList(!expecting)
                expecting=true
            }
            line.startsWith("#EXT-X-BYTERANGE:") -> range=line.substringAfter(':')
            line=="#EXT-X-GAP" || line=="#EXT-X-DISCONTINUITY" -> throw PlaylistError("Discontinuous playlist")
            line.startsWith("#") -> Unit
            else -> {
                requireList(expecting)
                val address=resolve(url,line)
                if (range==null) pieces.add(Segment(address))
                else {
                    val m=rangePattern.matchEntire(range) ?: throw PlaylistError("Invalid byte range")
                    val len=m.groupValues[1].toLongOrNull() ?: -1
                    val last=pieces.lastOrNull()
                    val from=m.groupValues[2].toLongOrNull() ?: if(m.groupValues[2].isEmpty() && last!=null &&
                        last.url==address && last.length>0) last.start+last.length else -1
                    requireList(len>0 && from>=0 && from<=Long.MAX_VALUE-len)
                    pieces.add(Segment(address,from,len))
                }
                range=null
                expecting=false
            }
        }
        requireList(!expecting && range==null && pieces.isNotEmpty() && lines.any {it.startsWith("#EXTINF:")})
        return pieces
    }
    fun save(address:String):File {
        val root=address.toHttpUrl()
        requireList(root.isHttps && root.username.isEmpty() && root.password.isEmpty())
        var url=root
        var list=readList(url)
        if(list.any { it.startsWith("#EXT-X-STREAM-INF:") }) {
            requireList(list.none { it.startsWith("#EXT-X-MEDIA:") && it.contains("TYPE=AUDIO") && it.contains("URI=") },
                "Separate audio tracks are unsupported")
            val best=list.indices.filter { i->list[i].startsWith("#EXT-X-STREAM-INF:") &&
                i+1<list.size && !list[i+1].startsWith("#") }
                .maxByOrNull { i->variantRate.find(list[i])?.groupValues?.get(1)?.toLongOrNull() ?: 0L }
                ?: throw PlaylistError("No video quality available")
            url=resolve(url,list[best+1])
            list=readList(url)
        }
        val chunks=segments(url,list)
        val mp4=list.any { it.startsWith("#EXT-X-MAP:") }
        folder.mkdirs()
        val target=File(folder,if(mp4)"stream.mp4" else "stream.ts")
        RandomAccessFile(target,"rw").use { f ->
            f.setLength(0)
            val buf=ByteArray(131072)
            for ((index,s) in chunks.withIndex()) get(s).use { response ->
                val body=response.body ?: throw PlaylistError("Empty media segment")
                val input=body.source()
                requireList(input.request(8),"Empty media segment")
                val header=input.peek().readByteArray(8)
                val box=String(header,4,4,Charsets.US_ASCII)
                requireList(if(!mp4) header[0]==0x47.toByte() else if(index==0) box=="ftyp"
                    else box in setOf("styp","moof","sidx","emsg","prft","free"),"Unsupported media segment")
                val before=written
                while(true) {
                    checkRunning()
                    val size=input.read(buf)
                    if(size==-1)break
                    f.write(buf,0,size)
                    written+=size
                    val now=System.nanoTime()
                    if(now-lastReport>350_000_000L) { report(written,-1L); lastReport=now }
                }
                requireList(s.length<0 || written-before==s.length,"Incomplete media segment")
            }
            f.fd.sync()
        }
        report(written,written)
        return target
    }
}
