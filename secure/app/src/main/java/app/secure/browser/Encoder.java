package app.secure.browser;
import com.sun.jna.*;
import java.io.*;
public final class Encoder implements AutoCloseable {
 public interface API extends Library {
  Pointer lame_init();
  int lame_set_in_samplerate(Pointer p,int rate);
  int lame_set_num_channels(Pointer p,int n);
  int lame_set_brate(Pointer p,int k);
  int lame_set_bWriteVbrTag(Pointer p,int k);
  int lame_init_params(Pointer p);
  int lame_encode_buffer_interleaved(Pointer p,short[] data,int n,byte[] out,int size);
  int lame_encode_buffer(Pointer p,short[] l,short[] r,int n,byte[] out,int size);
  int lame_encode_flush(Pointer p,byte[] out,int size);
  int lame_close(Pointer p);
 }
 final API api; Pointer p; final int channels; final OutputStream dest;
 private final byte[] buf=new byte[65536];
 Encoder(String library,int rate,int ch,OutputStream out)throws IOException{
  if(ch<1||ch>2)throw new IOException("Mono or stereo audio required");
  api=Native.load(library,API.class);dest=out;channels=ch;p=api.lame_init();
  if(p==null)throw new IOException("Encoder unavailable");
  if(api.lame_set_in_samplerate(p,rate)<0||api.lame_set_num_channels(p,ch)<0||api.lame_set_brate(p,192)<0||api.lame_set_bWriteVbrTag(p,0)<0||api.lame_init_params(p)<0){close();throw new IOException("Audio format unsupported");}
 }
 void write(short[] samples,int len)throws IOException{
  int n=len/channels;
  send(channels==2?api.lame_encode_buffer_interleaved(p,samples,n,buf,buf.length):api.lame_encode_buffer(p,samples,samples,n,buf,buf.length));
 }
 void send(int n)throws IOException{if(n<0)throw new IOException("MP3 encoding failed");dest.write(buf,0,n);}
 void finish()throws IOException{send(api.lame_encode_flush(p,buf,buf.length));dest.flush();}
 public void close(){if(p!=null){api.lame_close(p);p=null;}}
}
