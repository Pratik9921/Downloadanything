package app.secure.browser

import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger

class PolicyTest {
    @Test fun addressAndSearch() {
        assertEquals("https://m.youtube.com/",Policy.address("m.youtube.com"))
        assertEquals("https://example.org/video?a=b",Policy.address("http://example.org/video?a=b&utm_source=x&fbclid=1"))
        assertEquals("https://www.google.com/search?q=fast+browser",Policy.address("fast browser"))
        assertEquals("https://example.org/x",Policy.shared("Video https://example.org/x."))
    }
    @Test fun noActiveLocalOrCredentialLinks() {
        listOf("file:///sdcard/a","content://app/a","intent://app","javascript:alert(1)",
            "https://user:pass@evil.test","data:text/html,hello","https://valid.test\\@fake.com").forEach {
            assertNull(it,Policy.address(it))
        }
        assertNull(Policy.https("http://example.org/"))
    }
    @Test fun trustOnlyExplicitServer() {
        assertEquals("http://proxy.example.org:9090",Policy.proxy("proxy.example.org:9090"))
        for (s in listOf("https://server","server:65536","server:0","name@server:12","a:8080/","DIRECT"))
            assertNull(Policy.proxy(s))
    }
    @Test fun directMediaPreservesSignedQuery() {
        val url="https://site.org/movie.MP4?sig=x%2Fy&foo=1&utm_source=3"
        assertEquals(url,Policy.media(url)?.url)
        assertEquals("mp4",Policy.media(url)?.ext)
        assertEquals(url,Policy.address(url))
        assertEquals("m4a",Policy.media("https://site.org/download","audio/mp4")?.ext)
    }
    @Test fun playlistIsNotAFile() {
        assertEquals(true,Policy.media("https://site.org/v.m3u8")?.list)
        assertEquals(true,Policy.media("https://site.org/v.mpd")?.list)
        listOf("blob:https://song.com/x","https://cdn.example/part.mp4?range=1-9",
            "https://cdn.example/segment_190.mp4","https://cdn.example/init.mp4",
            "https://cdn.example/chunk.m4s","https://cdn.example/n.mp4?bytestart=2&byteend=4").forEach { assertNull(Policy.media(it)) }
    }
    @Test fun fileNamesStayLocal() {
        val name=Policy.fileName("../2026/मराठी  a\\b? #.mp4")
        assertFalse('/' in name || '\\' in name)
        assertTrue("मराठी" in name)
    }
}

class TransferTest {
    private val bytes = ByteArray(5*1024*1024+37){ (it*23+it/1024).toByte() }
    private val url="https://media.test/video.mp4"
    private fun client(respond:(String?)->Response.Builder) = OkHttpClient.Builder()
        .addInterceptor { chain ->
            val request=chain.request()
            respond(request.header("Range")).protocol(Protocol.HTTP_1_1).message("test").request(request).build()
        }.build()
    private fun whole() = Response.Builder().code(200).body(bytes.toResponseBody())
    private fun partial(header: String, etag: String="\"v1\""):Response.Builder {
        val (a,b) = header.removePrefix("bytes=").split('-').map(String::toInt)
        return Response.Builder().code(206).header("Content-Range","bytes $a-$b/"+bytes.size)
            .header("ETag",etag).body(bytes.copyOfRange(a,b+1).toResponseBody())
    }
    private fun get(http:OkHttpClient,dir:File):ByteArray = runBlocking {
        RangeFile(http,url,"Secure Test",dir,{false}){_,_->}.run().readBytes()
    }
    private fun inDir(test:(File)->Unit) {
        val d=Files.createTempDirectory("secure").toFile()
        try { test(d) } finally { d.deleteRecursively() }
    }
    @Test fun correctlyAssemblesLastShortPart()=inDir { dir ->
        val seen=AtomicInteger()
        val actual=get(client { seen.incrementAndGet(); partial(it!!) },dir)
        assertArrayEquals(bytes,actual)
        assertEquals(4,seen.get())
    }
    @Test fun serverIgnoringRangesUsesOneResponse()=inDir { dir ->
        val hits=AtomicInteger()
        assertArrayEquals(bytes,get(client { hits.incrementAndGet(); whole() },dir))
        assertEquals(1,hits.get())
    }
    @Test fun wrongRangeRestartsSafely()=inDir { dir ->
        val server=client { when(it) {
            null -> whole()
            "bytes=0-0" -> partial(it)
            else -> partial(it).header("Content-Range","bytes 0-1/500")
        } }
        assertArrayEquals(bytes,get(server,dir))
    }
    @Test fun weakTagForcesSingleStream()=inDir { dir ->
        val server=client { if(it==null) whole() else partial(it,"W/\"changed\"") }
        assertArrayEquals(bytes,get(server,dir))
    }
    @Test fun refusesHtmlAsVideo()=inDir { dir ->
        val server=client { whole().header("Content-Type","text/html; charset=UTF-8") }
        assertThrows(IOException::class.java) { get(server,dir) }
    }
    @Test fun restoresVerifiedChunksAndRestartsIfTagChanges()=inDir { dir ->
        val calls=AtomicInteger()
        val server=client { partial(it!!).also { calls.incrementAndGet() } }
        assertArrayEquals(bytes,get(server,dir))
        File(dir,"ranges").writeText(bytes.size.toString()+" \"v1\"\n0,2")
        calls.set(0)
        assertArrayEquals(bytes,get(server,dir))
        assertEquals(2,calls.get())
        val updated=client { partial(it!!,"\"v2\"").also { calls.incrementAndGet() } }
        calls.set(0)
        assertArrayEquals(bytes,get(updated,dir))
        assertEquals(4,calls.get())
    }
}
