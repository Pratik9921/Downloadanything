package app.secure.browser

import android.app.*
import android.content.*
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import android.text.format.Formatter
import androidx.compose.runtime.*
import java.io.*
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import org.json.*

fun Context.pretty(bytes: Long): String = Formatter.formatShortFileSize(this,bytes.coerceAtLeast(0))

fun Context.saveToPhone(name: String, mime: String, gallery: Boolean = false,
                        write: (OutputStream) -> Unit): Uri {
    val (where, folder) = when {
        gallery && mime.startsWith("image/") -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI to "Pictures/Secure/Status"
        gallery -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI to "Movies/Secure/Status"
        else -> MediaStore.Downloads.EXTERNAL_CONTENT_URI to "Download/Secure"
    }
    val meta = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME,name)
        put(MediaStore.MediaColumns.MIME_TYPE,mime)
        put(MediaStore.MediaColumns.RELATIVE_PATH,folder)
        put(MediaStore.MediaColumns.IS_PENDING,1)
    }
    val uri = contentResolver.insert(where,meta) ?: throw IOException("Storage unavailable")
    try {
        val os = contentResolver.openOutputStream(uri) ?: throw IOException("Cannot write file")
        os.buffered(131072).use(write)
        meta.clear()
        meta.put(MediaStore.MediaColumns.IS_PENDING,0)
        if (contentResolver.update(uri,meta,null,null) != 1) throw IOException("Cannot publish file")
        return uri
    } catch (e: Throwable) {
        contentResolver.delete(uri,null,null)
        throw e
    }
}

class JobInfo(val id: String, val name: String, var url: String, val type: String,
              val ua: String, val mp3: Boolean, saved: String = "") {
    var status by mutableStateOf(if (saved.isEmpty()) "Paused" else "Saved")
    var uri by mutableStateOf(saved)
    var bytes by mutableLongStateOf(0L)
    var total by mutableLongStateOf(-1L)
    var speed by mutableLongStateOf(0L)
    var running by mutableStateOf(false)
    var queued by mutableStateOf(false)
    @Volatile var stopped = false
    val mime get() = if (mp3) "audio/mpeg" else android.webkit.MimeTypeMap.getSingleton()
        .getMimeTypeFromExtension(type) ?: "application/octet-stream"
}

object Transfers {
    val rows = mutableStateListOf<JobInfo>()
    private var loaded = false
    var active by mutableStateOf<JobInfo?>(null)
    private val prefsKey = "local_transfers"
    fun restore(c: Context) {
        if (loaded) return
        loaded = true
        val raw = c.getSharedPreferences(prefsKey,0).getString("list","[]")
        runCatching {
            val a = JSONArray(raw)
            for (i in 0 until a.length()) {
                val r = a.getJSONArray(i)
                rows.add(JobInfo(r.getString(0),r.getString(1),r.getString(2),r.getString(3),
                    r.getString(4),r.getBoolean(5),r.getString(6)))
            }
        }
    }
    fun persist(c: Context) {
        val all = JSONArray()
        rows.forEach { j ->
            all.put(JSONArray().put(j.id).put(j.name).put(j.url).put(j.type).put(j.ua).put(j.mp3).put(j.uri))
        }
        c.getSharedPreferences(prefsKey,0).edit().putString("list",all.toString()).apply()
    }
    fun add(a: BrowserActivity, p: Page, media: Media, mp3: Boolean) {
        if (!a.normal || media.list || Policy.https(media.url) == null) return
        if (rows.any { it.url == media.url && it.mp3 == mp3 }) {
            a.panel = Panel.DOWNLOADS
            return a.say("Already in Downloads")
        }
        val title = Policy.fileName(p.title.ifBlank { Uri.parse(media.url).lastPathSegment.orEmpty().substringBeforeLast('.') })
        val job = JobInfo(UUID.randomUUID().toString(),title + "." + if(mp3)"mp3" else media.ext,
            media.url,media.ext,p.view.settings.userAgentString,mp3)
        rows.add(0,job)
        resume(a,job)
        a.panel = Panel.DOWNLOADS
    }
    fun resume(c: Context, job: JobInfo) {
        if (job.running || job.queued || job.uri.isNotEmpty()) return
        job.stopped = false
        job.status = "Queued"
        job.queued = true
        persist(c)
        runCatching { c.startForegroundService(Intent(c,TransferService::class.java)) }.onFailure {
            job.status = "Reopen Secure to retry"
            job.queued = false
        }
    }
    fun pause(job: JobInfo) {
        job.queued = false
        job.stopped = true
        job.status = if (job.running) "Pausing…" else "Paused"
        if (job.running) TransferService.http.dispatcher.cancelAll()
    }
    fun remove(c: Context, j: JobInfo, deleteFile: Boolean) {
        if (j.running) return
        if (deleteFile && j.uri.isNotBlank()) {
            try { c.contentResolver.delete(Uri.parse(j.uri),null,null) }
            catch (_: Exception) { j.status = "Delete from Files"; return }
        }
        rows.remove(j)
        persist(c)
        File(c.filesDir,j.id).deleteRecursively()
    }
}

class TransferService : Service() {
    companion object {
        val http = OkHttpClient.Builder().followSslRedirects(false).connectTimeout(12,TimeUnit.SECONDS)
            .readTimeout(30,TimeUnit.SECONDS).build()
    }
    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private var worker: Job? = null
    private val notifications get() = getSystemService(NotificationManager::class.java)
    private fun notice(text: String) = Notification.Builder(this,"download")
        .setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle("Secure")
        .setContentText(text).setOngoing(true).setOnlyAlertOnce(true)
        .setContentIntent(PendingIntent.getActivity(this,1,Intent(this, MainActivity::class.java)
            .setAction("app.secure.browser.DOWNLOADS"),PendingIntent.FLAG_IMMUTABLE)).build()
    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        notifications.createNotificationChannel(NotificationChannel("download","Downloads",NotificationManager.IMPORTANCE_LOW))
        startForeground(9,notice("Preparing download"))
        if (worker?.isActive != true) worker = scope.launch {
            while (isActive) {
                val job = Transfers.rows.lastOrNull { it.queued } ?: break
                job.queued = false
                job.running = true
                job.status = "Connecting…"
                Transfers.active = job
                try {
                    val uri = withContext(Dispatchers.IO) { download(job) }
                    job.uri = uri.toString()
                    job.url = ""
                    job.status = "Saved · Downloads/Secure"
                    Transfers.persist(this@TransferService)
                } catch (e: Exception) {
                    job.status = when {
                        job.stopped -> "Paused"
                        e is UnsupportedOperationException -> "Audio format unavailable"
                        e is IOException && e.message?.startsWith("Link expired")==true -> "Link expired or restricted"
                        e is IOException && e.message?.startsWith("Server busy")==true -> "Server busy · retry later"
                        e is IOException && e.message?.contains("ENOSPC")==true -> "Free up some storage"
                        e is IOException && e.message?.startsWith("No direct")==true -> "No direct media file"
                        else -> "Interrupted · tap retry"
                    }
                } finally {
                    job.running = false
                    job.speed = 0
                    Transfers.active = null
                }
            }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        return START_NOT_STICKY
    }
    private suspend fun download(j: JobInfo): Uri {
        val dir = File(filesDir,j.id)
        var last = 0L
        var since = 0L
        val file = RangeFile(http,j.url,j.ua,dir,{ j.stopped }) { bytes,total ->
            val now = SystemClock.elapsedRealtime()
            val rate = if (since > 0 && now>since) (bytes-last)*1000/(now-since) else 0L
            if (now-since>600) { last=bytes; since=now }
            scope.launch {
                if (j.running && !j.stopped) {
                    j.bytes=bytes
                    j.total=total
                    j.speed=rate.coerceAtLeast(0)
                    j.status = "Downloading"
                    notifications.notify(9,notice(pretty(bytes)+" downloaded"))
                }
            }
        }.run()
        if (j.stopped) throw InterruptedIOException()
        withContext(Dispatchers.Main) { j.status = if (j.mp3) "Converting to MP3" else "Saving"; j.speed=0 }
        val uri = saveToPhone(j.name,j.mime) { out ->
            if (j.mp3) LocalAudio.convert(file,out) { j.stopped }
            else file.inputStream().buffered().use { input ->
                val buf = ByteArray(262144)
                while (true) {
                    if (j.stopped) throw InterruptedIOException()
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf,0,n)
                }
            }
        }
        dir.deleteRecursively()
        return uri
    }
    override fun onTimeout(startId: Int, fgsType: Int) {
        Transfers.active?.let(Transfers::pause)
        stopSelf()
    }
    override fun onDestroy() {
        Transfers.active?.let(Transfers::pause)
        scope.cancel()
        super.onDestroy()
    }
}
