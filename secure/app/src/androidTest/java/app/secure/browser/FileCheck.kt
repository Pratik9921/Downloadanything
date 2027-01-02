package app.secure.browser

import android.app.Activity
import android.app.Instrumentation
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Bundle
import java.io.File
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody

/** Host-generated silent fixtures live only in the test APK. Test with no external traffic. */
class FileCheck : Instrumentation() {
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
            results.putString("stream","PASS: saved and reopened the MP4 with AVC and AAC")
            finish(Activity.RESULT_OK,results)
        }catch(e:Throwable){
            results.putString("stream",e.stackTraceToString())
            finish(Activity.RESULT_CANCELED,results)
        }
    }
}
