package app.localclip.mp4;
import java.io.*;
public class CheckEnc{
 public static void main(String[] a)throws Exception{
  for(int ch=1;ch<=2;ch++){
   try(OutputStream out=new FileOutputStream("test"+ch+".mp3");Encoder enc=new Encoder("mp3lame",48000,ch,out)){
    short[] data=new short[ch*1024];for(int i=0;i<100;i++)enc.write(data,data.length);enc.finish();
   }
  }
 }
}
