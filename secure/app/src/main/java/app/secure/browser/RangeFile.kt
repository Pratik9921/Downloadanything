package app.secure.browser

import java.io.*
import java.util.concurrent.atomic.*
import kotlinx.coroutines.*
import okhttp3.*

/** Persist only complete, verified ranges. Never append a 200 reply to a partial file. */
class RangeFile(private val client: OkHttpClient, private val url: String, private val ua: String,
                private val dir: File, private val stopped: () -> Boolean,
                private val report: (Long,Long) -> Unit) {
    private val part = File(dir,"item.part")
    private val state = File(dir,"ranges")
    private val chunk = 2L * 1024 * 1024
    private val received = AtomicLong()
    private var total = -1L
    private var validator = ""
    private var identity = ""
    private val completed = sortedSetOf<Int>()
    private var last = 0L
    private class Changed : IOException("File changed. Retry this link.")
    private fun checkRunning() {
        if (stopped() || Thread.interrupted()) throw InterruptedIOException()
    }
    private fun fetch(a: Long? = null, b: Long? = null): Response {
        checkRunning()
        val builder = Request.Builder().url(url).header("User-Agent",ua)
            .header("Accept-Encoding","identity")
        if (a != null) builder.header("Range","bytes=$a-$b")
        if (validator.isNotBlank() && a != null) builder.header("If-Range",validator)
        val response = client.newCall(builder.build()).execute()
        if (a==0L && b==0L && response.code in setOf(400,405,416,501)) {
            // Some public file hosts reject a range probe but allow an ordinary GET.
            response.close()
            return fetch()
        }
        if (response.request.url.isHttps && response.isSuccessful) {
            val mime = response.header("Content-Type").orEmpty().substringBefore(';').lowercase()
            if (!mime.startsWith("text/") && !mime.contains("json") && !mime.contains("mpegurl") &&
                !mime.contains("html") && !mime.contains("xml") && !mime.startsWith("image/") &&
                response.header("Content-Encoding","identity") == "identity") return response
        }
        response.close()
        throw IOException(when (response.code) {
            401,403,410 -> "Link expired or restricted. Reopen the page."
            429,503 -> "Server busy. Retry in a few minutes."
            else -> "No direct media response (HTTP " + response.code + ")"
        })
    }
    @Synchronized private fun tick(force: Boolean = false) {
        val now = System.nanoTime()
        if (force || now-last > 300_000_000) { report(received.get(),total); last = now }
    }
    private fun write(response: Response, offset: Long, count: Long) {
        val body = response.body ?: throw EOFException()
        RandomAccessFile(part,"rw").use { dest ->
            dest.seek(offset)
            val buf = ByteArray(128 * 1024)
            var wrote = 0L
            val stream = body.byteStream()
            while (true) {
                checkRunning()
                val n = stream.read(buf)
                if (n == -1) break
                if (count >= 0 && wrote + n > count) throw Changed()
                dest.write(buf,0,n)
                wrote += n
                received.addAndGet(n.toLong())
                tick()
            }
            if (wrote == 0L || count >= 0 && wrote != count) throw EOFException("Incomplete file. Retry.")
            dest.fd.sync()
        }
    }
    private fun single(response: Response): File {
        if (response.code != 200) throw Changed()
        state.delete()
        part.delete()
        total = response.body?.contentLength() ?: -1
        received.set(0)
        write(response,0,total)
        tick(true)
        return part
    }
    @Synchronized private fun record(index: Int) {
        completed.add(index)
        val temp = File(dir,"ranges.tmp")
        temp.writeText(identity+"\n"+completed.joinToString(","))
        if (!temp.renameTo(state)) throw IOException("Cannot save progress")
    }
    suspend fun run(): File = withContext(Dispatchers.IO) {
        dir.mkdirs()
        fetch(0,0).use { probe ->
            if (probe.code == 200) return@withContext single(probe)
            val range = Regex("bytes 0-0/([0-9]+)").matchEntire(probe.header("Content-Range").orEmpty())
            total = range?.groupValues?.get(1)?.toLongOrNull() ?: -1
            validator = probe.header("ETag").orEmpty()
        }
        if (total < chunk || total > chunk*500000 || !validator.startsWith('"') || !validator.endsWith('"')) {
            return@withContext fetch().use(::single)
        }
        identity = "$total $validator"
        val count = ((total-1)/chunk + 1).toInt()
        val previous = if (state.isFile) state.readLines() else emptyList()
        if (previous.firstOrNull() == identity && part.length() == total) {
            previous.getOrNull(1)?.split(',')?.mapNotNull(String::toIntOrNull)
                ?.filter { it in 0 until count }?.let(completed::addAll)
        } else {
            state.delete()
            part.delete()
            RandomAccessFile(part,"rw").use { it.setLength(total) }
        }
        received.set(completed.sumOf { minOf(chunk,total-it*chunk) })
        val todo = (0 until count).filterNot(completed::contains)
        val head = AtomicInteger()
        tick(true)
        try {
            coroutineScope {
                repeat(if (total >= 32*1024*1024) 4 else 2) {
                    launch {
                        while (isActive) {
                            val i = todo.getOrNull(head.getAndIncrement()) ?: break
                            val a = i*chunk
                            val b = minOf(total-1,a+chunk-1)
                            fetch(a,b).use { r ->
                                if (r.code != 206 || r.header("Content-Range")!="bytes $a-$b/$total" ||
                                    r.header("ETag") != validator) throw Changed()
                                write(r,a,b-a+1)
                            }
                            record(i)
                        }
                    }
                }
            }
        } catch (_: Changed) {
            checkRunning()
            return@withContext fetch().use(::single)
        }
        if (completed.size != count || received.get() != total || part.length() != total) throw EOFException()
        tick(true)
        part
    }
}
