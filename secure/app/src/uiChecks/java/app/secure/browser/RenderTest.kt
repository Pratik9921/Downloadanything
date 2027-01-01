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
        }
        capture("home")
        check(a.ready)
        a.go("https://example.org/movie.mp4")
        check(a.pages.size==1)
        check(a.current!!.media.single().ext=="mp4")
        capture("player")
        a.panel=Panel.MEDIA
        settle()
        a.panel=null
        a.bookmark()
        check(a.saved.size==1)
        a.go("https://example.com",true)
        check(a.pages.size==2)
        a.close(a.current!!)
        check(a.pages.size==1)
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
