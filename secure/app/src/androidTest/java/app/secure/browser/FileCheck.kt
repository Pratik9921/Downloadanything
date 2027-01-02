package app.secure.browser

import android.app.Activity
import android.app.Instrumentation
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Bundle
import android.content.Intent
import android.content.Context
import android.webkit.WebView
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.io.File
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody

/** Host-generated silent fixtures live only in the test APK. Test with no external traffic. */
class FileCheck : Instrumentation() {
    private fun awaitUi(description:String,condition:()->Boolean) {
        repeat(100){
            var ok=false
            runOnMainSync { ok=condition() }
            if(ok)return
            Thread.sleep(100)
        }
        error(description)
    }
    private fun js(w:WebView,expression:String):String {
        val answer=ArrayBlockingQueue<String>(1)
        runOnMainSync { w.evaluateJavascript(expression){ answer.offer(it?:"") } }
        return answer.poll(5,TimeUnit.SECONDS) ?: error("No WebView response")
    }
    /** Supply a local video and an extensionless download button, with the network disabled. */
    private fun browserCheck(clip:File){
        val prefs=targetContext.getSharedPreferences("browser_NORMAL",Context.MODE_PRIVATE)
        prefs.edit().putBoolean("light",true).commit()
        val intent=Intent(targetContext,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val a=startActivitySync(intent) as MainActivity
        try {
            awaitUi("Browser startup"){ a.ready && a.hasWindowFocus() }
            val data=android.util.Base64.encodeToString(clip.readBytes(),android.util.Base64.NO_WRAP)
            val html="""<html><body><video loop playsinline autoplay src="data:video/mp4;base64,$data"></video>
                <a href="/export" download="saved.mp4">Save</a></body></html>"""
            lateinit var p:Page
            lateinit var w:WebView
            val pageUrl="https://fixture.test/watch"
            runOnMainSync {
                w=WebView(a)
                w.settings.javaScriptEnabled=true
                w.settings.blockNetworkLoads=true
                w.settings.mediaPlaybackRequiresUserGesture=false
                p=Page(w)
                a.pages.add(p)
                a.select(p)
                a.begin(p,pageUrl)
                w.loadDataWithBaseURL(pageUrl,html,"text/html","utf-8",null)
            }
            awaitUi("Fixture load"){w.progress==100 && w.url==pageUrl}
            runOnMainSync { a.showMedia(p) }
            awaitUi("Download sheet did not detect the file"){ !p.scanning && p.media.any { it.url=="https://fixture.test/export" && it.ext=="mp4" } }
            runOnMainSync { a.panel=null }
            val media="document.querySelector('video')"
            js(w,"window.ticks=0;$media.ontimeupdate=()=>window.ticks++;$media.play();true")
            Thread.sleep(1200)
            check(js(w,"!$media.paused")=="true"){"Local player not ready"}
            runOnMainSync { check(a.moveTaskToBack(true)) }
            awaitUi("Activity did not stop"){ !a.hasWindowFocus() && p.audible }
            Thread.sleep(850)
            val before=js(w,"window.ticks").toInt()
            Thread.sleep(1800)
            check(js(w,"window.ticks").toInt()>before && js(w,"!$media.paused")=="true"){"Background player stalled"}
            runOnMainSync {
                val bundle=Bundle()
                a.saveTabs(bundle)
                val saved=bundle.getBundle("normalTabs")!!
                check(saved.getInt("selected")==0 && TabState.read(saved.getBundle("tab0")!!)?.url==pageUrl)
                check(!TabState.eligible("https://fixture.test/video?token=secret"))
                a.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            }
            awaitUi("Return to the playing tab"){ a.hasWindowFocus() && a.current===p }
            check(js(w,"window.ticks").toInt()>=before){"Page reloaded on return"}
            runOnMainSync { p.pauseMedia() }
            check(js(w,"$media.paused")=="true")
        } finally {
            runOnMainSync { a.finish() }
            prefs.edit().remove("light").commit()
        }
    }
    override fun onCreate(arguments:Bundle?) { super.onCreate(arguments); start() }
    override fun onStart(){
        val results=Bundle()
        try {
            val folder=File(targetContext.cacheDir,"filecheck").apply { mkdirs() }
            val client=OkHttpClient.Builder().addInterceptor { chain ->
                val request=chain.request()
                check(request.url.host=="fixture.test")
                val payload=context.assets.open(request.url.pathSegments.last()).use { it.readBytes() }
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                    .code(200).message("Local test").body(payload.toResponseBody()).build()
            }.build()
            fun get(file:String):File=runBlocking {
                RangeFile(client,"https://fixture.test/$file","Secure",File(folder,file),{false}) { _,_-> }.run()
            }
            val video=get("picture.mp4")
            val audio=get("sound.m4a")
            val merged=TrackJoin.mp4(video,audio,File(folder,"merged.mp4")){false}
            browserCheck(merged)
            val saved=targetContext.saveToPhone("Secure-test.mp4","video/mp4"){out->merged.inputStream().use{it.copyTo(out)}}
            val reader=MediaExtractor()
            try {
                reader.setDataSource(targetContext,saved,null)
                check(reader.trackCount==2)
                val formats=(0..1).map{reader.getTrackFormat(it).getString(MediaFormat.KEY_MIME)}.toSet()
                check(formats==setOf("video/avc","audio/mp4a-latm"))
                for(i in 0..1){
                    reader.selectTrack(i)
                    check(reader.sampleSize>0)
                    reader.unselectTrack(i)
                }
            } finally {
                reader.release()
                targetContext.contentResolver.delete(saved,null,null)
                folder.deleteRecursively()
            }
            results.putString("stream","PASS: saved and reopened the MP4 with AVC and AAC. File discovery, background playback and return verified.")
            finish(Activity.RESULT_OK,results)
        }catch(e:Throwable){
            results.putString("stream",e.stackTraceToString())
            finish(Activity.RESULT_CANCELED,results)
        }
    }
}
