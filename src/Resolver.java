package app.localclip.mp4;
import android.content.Context;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.util.concurrent.TimeUnit;
import org.json.*;
class Resolver {
 private volatile Process process;
 volatile boolean stopped;
 void stop(){stopped=true;Process p=process;if(p!=null)p.destroyForcibly();}
 static synchronized File runtime(Context c)throws Exception{
  return unpack(c,"runtime.zip","engine4");
 }
 static synchronized File unpack(Context c,String asset,String name)throws Exception{
  File dir=new File(c.getNoBackupFilesDir(),name);
  File done=new File(dir,"ready");
  if(done.exists())return dir;
  dir.mkdirs();
  try(ZipInputStream in=new ZipInputStream(new BufferedInputStream(c.getAssets().open(asset)))){
   ZipEntry entry;byte[] buf=new byte[32768];
   while((entry=in.getNextEntry())!=null){
    File file=new File(dir,entry.getName());
    if(!file.getCanonicalPath().startsWith(dir.getCanonicalPath()+"/"))throw new IOException();
    if(entry.isDirectory())continue;
    file.getParentFile().mkdirs();
    if(file.exists()&&!file.delete())throw new IOException();
    try(FileOutputStream out=new FileOutputStream(file)){
     int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);
    }
    file.setReadOnly();
   }
  }
  done.createNewFile();return dir;
 }
 static synchronized File installScript(Context c,File dir)throws IOException{
  File script=new File(dir,"mods/lookup51.py");
  if(script.isFile())return script;
  File tmp=File.createTempFile("resolve",".tmp",script.getParentFile());
  try{
   try(InputStream in=c.getAssets().open("lookup.py");OutputStream out=new FileOutputStream(tmp)){
    byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);
   }
   tmp.setReadOnly();
   if(!tmp.renameTo(script))throw new IOException("Resolver update failed");
   return script;
  }finally{tmp.delete();}
 }
 private static final LinkedHashMap<String,String> recent=new LinkedHashMap<>();
 private static final Map<String,Long> expiry=new HashMap<>();
 static synchronized JSONArray cached(String url)throws JSONException{
  if(!recent.containsKey(url)||android.os.SystemClock.elapsedRealtime()>=expiry.get(url))return null;
  return new JSONArray(recent.get(url));
 }
 static synchronized void remember(String url,JSONArray data){
  if(data.length()==0)return;
  recent.put(url,data.toString());
  expiry.put(url,android.os.SystemClock.elapsedRealtime()+120000);
  if(recent.size()>6){String first=recent.keySet().iterator().next();recent.remove(first);expiry.remove(first);}
 }
 JSONArray find(Context c,String url,boolean fresh)throws Exception{
  JSONArray hit=fresh?null:cached(url);
  if(hit!=null)return hit;
  File dir=runtime(c);if(stopped)return new JSONArray();
  // Keep the large runtime from 4.0. Install the updated resolver alongside the bundled modules.
  File script=installScript(c,dir);
  String bin=c.getApplicationInfo().nativeLibraryDir;
  ProcessBuilder b=new ProcessBuilder(bin+"/libpython.so","-B",script.getAbsolutePath(),bin+"/libqjs.so",url);
  b.directory(dir);
  Map<String,String> env=b.environment();
  env.put("LOCALCLIP_CACHE",new File(c.getCacheDir(),"resolver").getPath());env.put("HOME",dir.toString());env.put("PYTHONHOME",dir+"/usr");env.put("PYTHONUTF8","1");
  env.put("LD_LIBRARY_PATH",dir+"/usr/lib");env.put("SSL_CERT_FILE",dir+"/usr/etc/tls/cert.pem");env.put("TMPDIR",c.getCacheDir().toString());
  File result=File.createTempFile("clips",".json",c.getCacheDir());
  try{
   b.redirectError(new File("/dev/null"));b.redirectOutput(result);
   process=b.start();if(stopped||!process.waitFor(65,TimeUnit.SECONDS))return new JSONArray();
   if(process.exitValue()!=0||result.length()>1000000)return new JSONArray();
   byte[] data=new byte[(int)result.length()];
   try(DataInputStream input=new DataInputStream(new FileInputStream(result))){input.readFully(data);}
   JSONArray items=new JSONArray(new String(data,"UTF-8"));
   if(!stopped)remember(url,items);
   return items;
  }finally{if(process!=null)process.destroyForcibly();result.delete();}
 }
}
