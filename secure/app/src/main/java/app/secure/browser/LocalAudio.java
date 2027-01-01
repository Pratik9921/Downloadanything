package app.secure.browser;

import android.media.*;
import java.io.*;
import java.nio.*;
import java.util.function.BooleanSupplier;

/** Decode local audio as PCM and stream it to the dynamically linked LAME encoder. */
final class LocalAudio {
 static void convert(File input, OutputStream output, BooleanSupplier cancel) throws Exception {
  MediaExtractor x=new MediaExtractor();MediaCodec dec=null;Encoder enc=null;
  try {
   x.setDataSource(input.getAbsolutePath());
   MediaFormat f=null;
   for(int t=0;t<x.getTrackCount();t++){MediaFormat a=x.getTrackFormat(t);if(a.getString(MediaFormat.KEY_MIME).startsWith("audio/")){x.selectTrack(t);f=a;break;}}
   if(f==null||f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)>2)throw new UnsupportedOperationException();
   long total=f.containsKey(MediaFormat.KEY_DURATION)?f.getLong(MediaFormat.KEY_DURATION):-1;
   dec=MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME));dec.configure(f,null,null,0);dec.start();
   MediaCodec.BufferInfo bi=new MediaCodec.BufferInfo();
   boolean ended=false;long pts=0;short[] samples=new short[16384];
   while(!cancel.getAsBoolean()){
    if(!ended){
     int k=dec.dequeueInputBuffer(10000);
     if(k>=0){
      ByteBuffer in=dec.getInputBuffer(k);in.clear();int n=x.readSampleData(in,0);
      if(n<0){dec.queueInputBuffer(k,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);ended=true;}
      else{dec.queueInputBuffer(k,0,n,x.getSampleTime(),0);x.advance();}
     }
    }
    int k=dec.dequeueOutputBuffer(bi,10000);
    if(k<0)continue;
    if(bi.size>0&&(bi.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0){
     if(enc==null){
      MediaFormat actual=dec.getOutputFormat();
      if(actual.containsKey(MediaFormat.KEY_PCM_ENCODING)&&actual.getInteger(MediaFormat.KEY_PCM_ENCODING)!=AudioFormat.ENCODING_PCM_16BIT)throw new UnsupportedOperationException();
      enc=new Encoder("mp3lame",actual.getInteger(MediaFormat.KEY_SAMPLE_RATE),actual.getInteger(MediaFormat.KEY_CHANNEL_COUNT),output);
     }
     ByteBuffer buf=dec.getOutputBuffer(k);buf.position(bi.offset);buf.limit(bi.offset+bi.size);
     ShortBuffer pcm=buf.order(ByteOrder.nativeOrder()).asShortBuffer();
     while(pcm.hasRemaining()){int n=Math.min(samples.length,pcm.remaining());pcm.get(samples,0,n);enc.write(samples,n);}
     pts=Math.max(pts,bi.presentationTimeUs);
    }
    dec.releaseOutputBuffer(k,false);if((bi.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0)break;
   }
   if(cancel.getAsBoolean()||enc==null||total>0&&pts+Math.max(3000000L,total/100)<total)throw new IOException();
   enc.finish();
  }finally{if(enc!=null)enc.close();if(dec!=null)dec.release();x.release();}
 }
}
