package app.localclip.mp4;

import android.content.ContentResolver;
import android.media.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.*;
import java.nio.ByteBuffer;

/** Combine encoded packets without decoding the video. */
final class Mux {
 static int track(MediaExtractor e,String prefix)throws IOException{
  for(int j=0;j<e.getTrackCount();j++){
   String mime=e.getTrackFormat(j).getString(MediaFormat.KEY_MIME);
   if(mime!=null&&mime.startsWith(prefix))return j;
  }
  throw new IOException("Missing "+prefix+" track");
 }
 static void check(File file)throws IOException{
  MediaExtractor e=new MediaExtractor();
  try{
   e.setDataSource(file.getAbsolutePath());
   verifyTracks(e);
  }finally{e.release();}
 }
 static void check(ContentResolver r,Uri uri)throws IOException{
  try(ParcelFileDescriptor fd=r.openFileDescriptor(uri,"r")){
   MediaExtractor e=new MediaExtractor();
   try{
    e.setDataSource(fd.getFileDescriptor());
    verifyTracks(e);
   }finally{e.release();}
  }
 }
 private static void verifyTracks(MediaExtractor e)throws IOException{
  for(String type:new String[]{"video/","audio/"}){
   int t=track(e,type);e.selectTrack(t);
   e.seekTo(0,MediaExtractor.SEEK_TO_CLOSEST_SYNC);
   if(e.getSampleSize()<=0)throw new IOException("Empty track");
   e.unselectTrack(t);
  }
 }
 static void write(ContentResolver r,Uri uri,File video,File audio,Transfer job)throws Exception{
  MediaExtractor[] inputs={new MediaExtractor(),new MediaExtractor()};
  MediaMuxer mux=null;
  try(ParcelFileDescriptor fd=r.openFileDescriptor(uri,"rwt")){
   try{
    mux=new MediaMuxer(fd.getFileDescriptor(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
    int[] target=new int[2];
    long[] last={-1,-1};
    for(int k=0;k<2;k++){
     MediaExtractor e=inputs[k];
     e.setDataSource((k==0?video:audio).getAbsolutePath());
     int n=track(e,k==0?"video/":"audio/");
     e.selectTrack(n);
     MediaFormat f=e.getTrackFormat(n);
     String mime=f.getString(MediaFormat.KEY_MIME);
     if(k==1&&(mime==null||!mime.equals("audio/mp4a-latm")))throw new IOException("Audio conversion required");
     if(k==0&&mime!=null&&(mime.contains("vp8")||mime.contains("vp9")||mime.contains("av01")))throw new IOException("Codec requires FFmpeg");
     if(k==0&&f.containsKey(MediaFormat.KEY_ROTATION))mux.setOrientationHint(f.getInteger(MediaFormat.KEY_ROTATION));
     target[k]=mux.addTrack(f);
    }
    mux.start();
    ByteBuffer data=ByteBuffer.allocateDirect(1024*1024);
    MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
    long size=video.length()+audio.length(),written=0;
    while(true){
     if(job.cancelled)throw new InterruptedException();
     // Some AAC encoders include a negative-time priming packet before frame zero.
     while(inputs[1].getSampleTrackIndex()>=0&&inputs[1].getSampleTime()<0){
      if(!inputs[1].advance())break;
     }
     if(inputs[0].getSampleTrackIndex()>=0&&inputs[0].getSampleTime()<0)throw new IOException("Video edit list requires FFmpeg");
     long a=inputs[0].getSampleTime(),b=inputs[1].getSampleTime();
     if(a<0&&b<0)break;
     int k=(b<0||a>=0&&a<=b)?0:1;
     MediaExtractor e=inputs[k];
     long bytes=e.getSampleSize(),pts=e.getSampleTime();
     if(bytes<=0||bytes>32*1024*1024||(e.getSampleFlags()&MediaExtractor.SAMPLE_FLAG_ENCRYPTED)!=0)throw new IOException("Unsupported sample");
     if(bytes>data.capacity())data=ByteBuffer.allocateDirect((int)bytes);
     data.clear();
     int n=e.readSampleData(data,0);
     if(n!=bytes)throw new IOException("Incomplete sample");
     int flag=(e.getSampleFlags()&MediaExtractor.SAMPLE_FLAG_SYNC)!=0?MediaCodec.BUFFER_FLAG_KEY_FRAME:0;
     info.set(0,n,pts,flag);
     mux.writeSampleData(target[k],data,info);
     written+=n;last[k]=Math.max(pts,last[k]);
     job.percent=(int)Math.min(99,written*100.0/size);
     e.advance();
    }
    if(last[0]<0||last[1]<0)throw new IOException("Missing media");
    mux.stop();
   }finally{if(mux!=null)mux.release();}
  }finally{for(MediaExtractor e:inputs)e.release();}
 }
}
