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

/** Test media lives only in the test APK. No live media or user account is needed. */
class FileCheck : Instrumentation() {
    private fun awaitUi(description:String,condition:()->Boolean) {
        repeat(200){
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
    private fun returnToBrowser() {
        val component=targetContext.packageName+"/"+MainActivity::class.java.name
        uiAutomation.executeShellCommand("am start -W -f 0x20020000 -n "+component)
            .let { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).use { stream->stream.readBytes() } }
    }
    private fun tap(view:android.view.View) {
        val xy=IntArray(2)
        runOnMainSync {
            view.getLocationOnScreen(xy)
            xy[0]+=view.width/2
            xy[1]+=view.height/2
        }
        val now=android.os.SystemClock.uptimeMillis()
        for(action in listOf(android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_UP)){
            val touch=android.view.MotionEvent.obtain(now,android.os.SystemClock.uptimeMillis(),action,
                xy[0].toFloat(),xy[1].toFloat(),0)
            touch.source=android.view.InputDevice.SOURCE_TOUCHSCREEN
            sendPointerSync(touch)
            touch.recycle()
            Thread.sleep(80)
        }
    }
    private fun geckoCheck(a:MainActivity) {
        val video=context.assets.open("loop.webm").use { android.util.Base64.encodeToString(it.readBytes(),android.util.Base64.NO_WRAP) }
        val html="""<html><head><meta name="viewport" content="width=device-width"><title>ready</title></head>
            <body style="margin:0"><video loop playsinline style="width:100vw;height:100vh" src="data:video/webm;base64,$video"></video>
            <script>const v=document.querySelector('video');
            document.onclick=()=>v.play().catch(e=>document.title=e.name);
            v.ontimeupdate=()=>document.title='time'+Math.floor(v.currentTime*1000);
            v.onerror=()=>document.title='media-error';</script></body></html>"""
        lateinit var tab:GeckoTab
        lateinit var p:Page
        runOnMainSync {
            tab=GeckoTab(a)
            p=Page(tab.widget,tab)
            tab.initialize(p)
            a.pages.add(p)
            a.select(p)
        }
        awaitUi("Gecko startup"){p.engineReady}
        runOnMainSync {
            val session=tab.widget.session!!
            // The test document lives entirely in memory. No site, account or network fixture.
            session.navigationDelegate=null
            session.load(org.mozilla.geckoview.GeckoSession.Loader().data(html.toByteArray(),"text/html"))
        }
        awaitUi("Local Gecko player"){(p.title=="ready" || p.title.startsWith("time")) && tab.widget.width>0}
        Thread.sleep(650)
        tap(tab.widget)
        fun elapsed()=p.title.removePrefix("time").toIntOrNull()?:0
        try { awaitUi("Gecko media session"){ p.audible && elapsed()>400 } }
        catch (failure:Throwable){ error("Gecko did not start, title="+p.title.take(40)+", playing="+p.audible) }
        runOnMainSync { check(a.moveTaskToBack(true)) }
        Thread.sleep(1200)
        val first=elapsed()
        Thread.sleep(2500)
        returnToBrowser()
        awaitUi("Gecko return"){a.hasWindowFocus() && a.current===p}
        Thread.sleep(450)
        check(elapsed()>first+1750 && p.audible){"Gecko stopped in background "+first+" to "+elapsed()}
        runOnMainSync { p.pauseMedia() }
    }
    /** Supply a local video and an extensionless download button, with the network disabled. */
    private fun browserCheck(){
        val prefs=targetContext.getSharedPreferences("browser_NORMAL",Context.MODE_PRIVATE)
        prefs.edit().putBoolean("light",true).commit()
        val intent=Intent(targetContext,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val a=startActivitySync(intent) as MainActivity
        try {
            awaitUi("Browser startup"){ a.ready && a.hasWindowFocus() }
            if(gecko){
                geckoCheck(a)
                return
            }
            val data=context.assets.open("loop.mp4").use { android.util.Base64.encodeToString(it.readBytes(),android.util.Base64.NO_WRAP) }
            val html="""<html><head><meta name="viewport" content="width=device-width"></head>
                <body style="margin:0" onclick="document.querySelector('video').play()">
                <video loop playsinline style="width:100vw;height:95vh" src="data:video/mp4;base64,$data"></video>
                <a href="https://fixture.test/export" download="saved.mp4">Save</a></body></html>"""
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
                w.loadDataWithBaseURL(pageUrl,html,"text/html","utf-8",pageUrl)
            }
            val loaded="!!(document.querySelector('video') && document.querySelector('a[download]'))"
            check((1..70).any { Thread.sleep(100); js(w,loaded)=="true" }){"Player or file link missing from test document"}
            runOnMainSync { a.showMedia(p) }
            awaitUi("Download sheet did not detect the file"){ !p.scanning && p.media.any { it.url=="https://fixture.test/export" && it.ext=="mp4" } }
            runOnMainSync { a.panel=null }
            val media="document.querySelector('video')"
            awaitUi("Player focus"){a.hasWindowFocus() && w.width>0}
            Thread.sleep(550)
            tap(w)
            js(w,"$media.play().catch(e=>window.failure=e.name);true")
            check((1..80).any {
                Thread.sleep(125)
                js(w,"!$media.paused && $media.currentTime>0.6")=="true"
            }){"MP4 playback did not start "+js(w,"[$media.readyState,$media.error?.code,window.failure,$media.paused]")}
            val before=js(w,"$media.currentTime").toDouble()
            runOnMainSync { check(a.moveTaskToBack(true)) }
            awaitUi("Activity did not stop"){ !a.hasWindowFocus() }
            // Measure the pause while the window is hidden. Some WebView versions
            // automatically resume their own player as soon as it becomes visible.
            Thread.sleep(900)
            val hidden=js(w,"$media.currentTime").toDouble()
            Thread.sleep(1300)
            val stoppedAt=js(w,"$media.currentTime").toDouble()
            check(kotlin.math.abs(stoppedAt-hidden)<0.25){"WebView kept playing on Home: $hidden to $stoppedAt"}
            runOnMainSync {
                val bundle=Bundle()
                a.saveTabs(bundle)
                val saved=bundle.getBundle("normalTabs")!!
                check(saved.getInt("selected")==0 && TabState.read(saved.getBundle("tab0")!!)?.url==pageUrl)
                check(!TabState.eligible("https://fixture.test/video?token=secret"))
            }
            returnToBrowser()
            awaitUi("Return to the playing tab"){ a.hasWindowFocus() && a.current===p }
            check(js(w,"$media.currentTime").toDouble()>=before-0.1){"Page reloaded on return"}
            js(w,"if($media.paused)$media.play();true")
            check((1..60).any {Thread.sleep(150);js(w,"$media.currentTime").toDouble()>stoppedAt+0.35}){"WebView did not resume"}
            runOnMainSync { p.pauseMedia() }
            check(js(w,"$media.paused")=="true")
        } finally {
            runOnMainSync { a.finish() }
            prefs.edit().remove("light").commit()
        }
    }
    private var gecko=false
    override fun onCreate(arguments:Bundle?) {
        super.onCreate(arguments)
        gecko=arguments?.getString("engine")=="gecko"
        start()
    }
    override fun onStart(){
        val results=Bundle()
        try {
            if(gecko){
                browserCheck()
                results.putString("stream","PASS: GeckoView Home, background playback and return")
                finish(Activity.RESULT_OK,results)
                return
            }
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
            browserCheck()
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
            results.putString("stream","PASS: saved and reopened the MP4 with AVC and AAC. File discovery, WebView pause, return and resume verified.")
            finish(Activity.RESULT_OK,results)
        }catch(e:Throwable){
            results.putString("stream",e.stackTraceToString())
            finish(Activity.RESULT_CANCELED,results)
        }
    }
}
