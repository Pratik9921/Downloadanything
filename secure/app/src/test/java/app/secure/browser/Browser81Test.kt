package app.secure.browser

import java.net.Proxy
import java.net.InetSocketAddress
import java.nio.file.Files
import java.io.IOException
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class Browser81Test {
    @Test fun googleWithoutProxy() {
        assertEquals("https://www.google.com/search?q=cats+and+dogs",Policy.address("cats and dogs"))
        assertEquals(Policy.google,Policy.address("www.google.com"))
        assertNull(Policy.proxy(""))
    }
    @Test fun watchPageOnMobile() {
        assertEquals("https://m.youtube.com/watch?v=abcdefghijk",Policy.mobileLink("https://youtu.be/abcdefghijk"))
        assertEquals("https://m.youtube.com/shorts/example",Policy.mobileLink("https://www.youtube.com/shorts/example"))
        assertNull(Policy.mobileLink("https://www.youtube.com.spoof.example/watch"))
        assertFalse(Policy.playbackHost("googlevideo.com.example.org"))
        assertTrue(Policy.playbackHost("cdn.googlevideo.com"))
    }
    @Test fun extensionlessAndLateSources() {
        assertEquals("mp4",Policy.media("https://site.org/get?filename=a.mp4")?.ext)
        assertEquals("m4a",Policy.media("https://site.org/get?mime=audio%2Fmp4")?.ext)
        assertEquals("mp4",Policy.typeHint("/watch",null,"video","video/mp4").let {
            Policy.media("https://site.org/watch",it.orEmpty())?.ext
        })
        assertNull(Policy.media("https://site.org/part-2.mp4","video/mp4"))
        assertNull(Policy.media("https://site.org/piece.m4s","video/mp4"))
    }
    @Test fun proxyCannotFallBackToNormal() {
        val base=OkHttpClient()
        assertSame(base,DownloadRoute.bind(base,false,""))
        val p=DownloadRoute.bind(base,true,"proxy.example.org:2345").proxy!!
        assertEquals(Proxy.Type.HTTP,p.type())
        assertEquals(2345,(p.address() as InetSocketAddress).port)
        assertThrows(IOException::class.java) { DownloadRoute.bind(base,true,"") }
        assertThrows(IOException::class.java) { DownloadRoute.bind(base,false,"proxy.example.org:2345") }
        assertThrows(IOException::class.java) { DownloadRoute.bind(base,true,"a:99999") }
    }
    @Test fun shieldTargets() {
        assertTrue(Shields.knownAd("ads.doubleclick.net","/img"))
        assertTrue(Shields.knownAd("www.youtube.com","/pagead/adview"))
        assertFalse(Shields.knownAd("m.youtube.com","/youtubei/v1/player"))
        assertFalse(Shields.knownAd("notdoubleclick.net","/img"))
    }
}
class ClearPlaylistTest {
    private val media=ByteArray(376) { if (it%188==0) 0x47 else (it%80).toByte() }
    private val header="#EXTM3U\n"
    private val end="#EXT-X-ENDLIST\n"
    private val master=header+"#EXT-X-STREAM-INF:BANDWIDTH=800\nlow.m3u8\n#EXT-X-STREAM-INF:BANDWIDTH=9000\nhigh.m3u8"
    private fun runTest(list:String, other:String="", badRange:Boolean=false, segment:ByteArray=media):ByteArray {
        val root=Files.createTempDirectory("hlsTest").toFile()
        val client=OkHttpClient.Builder().addInterceptor { chain ->
            val r=chain.request()
            val range=r.header("Range")
            val result=Response.Builder().protocol(Protocol.HTTP_1_1).request(r).message("test").code(200)
            val data=when(r.url.encodedPath) {
                "/main.m3u8" -> list.toByteArray()
                "/high.m3u8" -> other.toByteArray()
                "/a.ts" -> if(range==null || badRange) segment else {
                    val (from,to)=range.substringAfter('=').split('-').map(String::toInt)
                    result.code(206).header("Content-Range","bytes $from-$to/"+segment.size)
                    segment.copyOfRange(from,to+1)
                }
                "/init.mp4" -> "0000ftypdata".toByteArray()
                "/a.m4s" -> "0000moofdata".toByteArray()
                else -> error("Unexpected request")
            }
            result.body(data.toResponseBody()).build()
        }.build()
        return try {
            ClearPlaylist(client,"Secure",root,{false}){_,_->}.save("https://media.test/main.m3u8").readBytes()
        } finally { root.deleteRecursively() }
    }
    @Test fun highestVodVariant() {
        assertArrayEquals(media+media,runTest(master,header+"#EXTINF:3,\na.ts\n#EXTINF:3,\na.ts\n"+end))
    }
    @Test fun exactByteRanges() {
        val list=header+"#EXTINF:2,\n#EXT-X-BYTERANGE:188@0\na.ts\n#EXTINF:2,\n#EXT-X-BYTERANGE:188\na.ts\n"+end
        assertArrayEquals(media,runTest(list))
        assertThrows(PlaylistError::class.java) { runTest(list,badRange=true) }
    }
    @Test fun fragmentedMp4IncludesHeader() {
        assertArrayEquals("0000ftypdata0000moofdata".toByteArray(),runTest(
            header+"#EXT-X-MAP:URI=\"init.mp4\"\n#EXTINF:4,\na.m4s\n"+end))
    }
    @Test fun refusesPrivateKeysAndUnfinishedStreams() {
        for(s in listOf("#EXT-X-KEY:METHOD=AES-128,URI=\"private.key\"\n#EXTINF:2,\na.ts\n"+end,
                "#EXTINF:1,\na.ts\n", "#EXTINF:2,\n//somewhere-else.test/clip.ts\n"+end,
                "#EXT-X-GAP\n#EXTINF:2,\na.ts\n"+end)) {
            assertThrows(PlaylistError::class.java) { runTest(header+s) }
        }
    }
    @Test fun htmlResponseIsNotMedia() {
        assertThrows(PlaylistError::class.java) {
            runTest(header+"#EXTINF:2,\na.ts\n"+end,segment="<html>oops</html>".toByteArray())
        }
    }
}
