package app.secure.browser

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.nio.ByteBuffer

/** Remux two complete, clear local tracks. No transcoding or network access. */
object TrackJoin {
    class Unsupported : IOException("Incompatible tracks")
    private class Track(val reader:MediaExtractor,file:File,mime:String) {
        val format:MediaFormat
        var output=0
        var samples=0
        init {
            reader.setDataSource(file.path)
            val track=(0 until reader.trackCount).firstOrNull {
                reader.getTrackFormat(it).getString(MediaFormat.KEY_MIME)==mime
            } ?: throw Unsupported()
            format=reader.getTrackFormat(track)
            reader.selectTrack(track)
            if(reader.psshInfo?.isNotEmpty()==true)throw Unsupported()
            // AAC encoders can emit priming samples before time zero.
            // sampleTrackIndex, not a negative timestamp, identifies end of input.
            if(mime==MediaFormat.MIMETYPE_AUDIO_AAC) {
                while(reader.sampleTrackIndex>=0 && reader.sampleTime<0) {
                    if(reader.sampleFlags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED!=0)throw Unsupported()
                    if(!reader.advance())break
                }
            }
            if(reader.sampleTrackIndex<0 || reader.sampleTime<0)throw Unsupported()
        }
        val time get()=if(reader.sampleTrackIndex<0)Long.MAX_VALUE else reader.sampleTime
    }
    fun mp4(video:File,audio:File,dest:File,stopped:()->Boolean):File {
        val v=MediaExtractor()
        val a=MediaExtractor()
        var writer:MediaMuxer?=null
        var ok=false
        try {
            val picture=Track(v,video,MediaFormat.MIMETYPE_VIDEO_AVC)
            val sound=Track(a,audio,MediaFormat.MIMETYPE_AUDIO_AAC)
            val mux=MediaMuxer(dest.path,MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            writer=mux
            val tracks=listOf(picture,sound)
            for(t in tracks)t.output=mux.addTrack(t.format)
            if(picture.format.containsKey(MediaFormat.KEY_ROTATION))
                mux.setOrientationHint(picture.format.getInteger(MediaFormat.KEY_ROTATION))
            mux.start()
            val info=MediaCodec.BufferInfo()
            var buf=ByteBuffer.allocateDirect(1024*1024)
            while(true){
                if(stopped())throw InterruptedIOException()
                val t=if(picture.time<=sound.time)picture else sound
                if(t.time==Long.MAX_VALUE)break
                val input=t.reader
                val flags=input.sampleFlags
                if(flags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED!=0 || flags and MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME!=0)throw Unsupported()
                val size=input.sampleSize
                if(size !in 1..(32L*1024*1024))throw Unsupported()
                if(buf.capacity()<size)buf=ByteBuffer.allocateDirect(size.toInt())
                buf.clear()
                val read=input.readSampleData(buf,0)
                if(read.toLong()!=size)throw Unsupported()
                info.set(0,read,t.time,if(flags and MediaExtractor.SAMPLE_FLAG_SYNC!=0)MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                mux.writeSampleData(t.output,buf,info)
                t.samples++
                input.advance()
            }
            if(tracks.any {it.samples==0})throw Unsupported()
            mux.stop()
            ok=true
            return dest
        } catch(_:RuntimeException){ throw Unsupported() }
        finally {
            runCatching {writer?.release()}
            v.release()
            a.release()
            if(!ok)dest.delete()
        }
    }
}
