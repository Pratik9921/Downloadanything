package app.secure.browser

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import java.io.File
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],qualifiers="w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RenderTest {
    @Test fun browserStart(){
        val c=Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val a=c.get()
        fun settle(){
            repeat(6){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(90))}
        }
        val view=a.window.decorView
        fun capture(tag: String){
            val w = 780
            val h = 1688
            settle()
            view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
            view.layout(0,0,w,h)
            settle()
            val b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
            view.draw(Canvas(b))
            val dir=File("build/reports/secure")
            dir.mkdirs()
            File(dir,"$tag.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG,95,it) }
            check(b.getPixel(30,800) != 0)
            if(tag.startsWith("player")) {
                val red=(w-108 until w-15).sumOf { x ->
                    (h/2 until h-130).count { y ->
                        val color=b.getPixel(x,y)
                        android.graphics.Color.red(color)>185 && android.graphics.Color.green(color)<100
                    }
                }
                check(red<20) { "A floating red button reappeared on $tag" }
                val mint=(w/2-90..w/2+90).sumOf { x ->
                    (h-175 until h).count { y ->
                        val color=b.getPixel(x,y)
                        android.graphics.Color.green(color)>150 && android.graphics.Color.red(color)<70
                    }
                }
                check(mint>4000) { "Missing bottom download on $tag" }
            }
        }
        capture("home")
        check(a.ready)
        check(!a.light && a.dials.first().url=="https://m.youtube.com/")
        a.useLight(true) // Robolectric has no Android Gecko native runtime.
        a.go("https://example.org/article")
        capture("player-before-detection")
        check(a.current!!.media.isEmpty())
        val dir=File("build/reports/secure")
        check(Shields.genericCount>12000)
        File(dir,"generic.js").writeText(Shields.genericScript)
        File(dir,"site.js").writeText(Shields.css("example.org"))
        File(dir,"yt.js").writeText(Shields.css("m.youtube.com"))
        File(dir,"discover.js").writeText(Discovery.snapshot)
        val found=Discovery.decode("""[true,[["https://video.example/out.mp4","video/mp4",1280,720,true],["blob:https://example.org/one","video/mp4",0,0,false]]]""")
        check(found.files.single().detail=="Playing · 1280 × 720")
        val tab=a.current!!
        fun request(s:String)=object:android.webkit.WebResourceRequest {
            override fun getUrl()=android.net.Uri.parse(s)
            override fun isForMainFrame()=false
            override fun isRedirect()=false
            override fun hasGesture()=false
            override fun getMethod()="GET"
            override fun getRequestHeaders()=mutableMapOf("Sec-Fetch-Dest" to "script")
        }
        val client=tab.view.webViewClient
        val ad=request("https://ad.doubleclick.net/show")
        check(client.shouldInterceptRequest(tab.view,ad)?.statusCode==204)
        check(client.shouldInterceptRequest(tab.view,request("https://example.org/api/video"))==null)
        check(client.shouldInterceptRequest(tab.view,request("https://r1.googlevideo.com/videoplayback"))==null)
        check(tab.hits.get()==1)
        a.toggleSite(tab)
        check(client.shouldInterceptRequest(tab.view,ad)==null)
        a.toggleSite(tab)
        check(client.shouldInterceptRequest(tab.view,ad)?.statusCode==204)
        a.go("https://example.org/movie.mp4")
        check(a.pages.size==1)
        check(a.current!!.media.single().ext=="mp4")
        capture("player")
        a.showMedia(tab)
        settle()
        check(a.panel==Panel.MEDIA)
        check(tab.media.single().ext=="mp4")
        a.panel=null
        a.bookmark()
        check(a.saved.size==1)
        a.go("https://example.com",true)
        check(a.pages.size==2)
        a.close(a.current!!)
        check(a.pages.size==1)
        val video="https://m.youtube.com/watch?v=abcdef12345"
        a.go(video)
        tab.playback(video,true)
        check(tab.collapsed)
        capture("player-theater")
        tab.toolbarPinned=true
        check(!tab.collapsed)
        tab.playback(video,false)
        check(!tab.collapsed && !tab.toolbarPinned)
        tab.playback(video,true)
        a.location(tab,"https://m.youtube.com/watch?v=zxcvbnmasdf")
        check(!tab.collapsed)
        tab.playback(video,true)
        check(!tab.collapsed)
        a.select(null)
        check(a.current==null)
        a.panel=Panel.STATUS
        settle()
        a.panel=Panel.DOWNLOADS
        settle()
        a.panel=Panel.PROXY
        settle()
        a.panel=Panel.SHIELD
        settle()
        c.pause().stop().destroy()
    }
}
