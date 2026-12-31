package app.localclip.mp4;
import android.app.*;
import android.content.*;
import android.net.Uri;
import android.provider.*;
import android.database.Cursor;
import android.webkit.MimeTypeMap;
import java.io.*;
import java.util.*;

class LocalMedia {
 static void menu(Main m){
  new AlertDialog.Builder(m).setTitle("WhatsApp media").setItems(new String[]{"Browse saved statuses","Pick status photo or video","Save a shared profile photo","How it works"},(d,k)->{
   try{
    if(k==0){
     Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
     i.putExtra(DocumentsContract.EXTRA_INITIAL_URI,DocumentsContract.buildDocumentUri("com.android.externalstorage.documents","primary:Android/media/com.whatsapp/WhatsApp/Media/.Statuses"));
     m.startActivityForResult(i,51);
    }else if(k==3)new AlertDialog.Builder(m).setTitle("Save a local copy").setMessage("Choose the .Statuses folder in Android/media/com.whatsapp/WhatsApp/Media, or its Media parent. If hidden, use Show hidden files in the system picker if available. Only media already available to you can be copied. For a profile photo, select an image shared with you. Contact lookup is unavailable.").setPositiveButton("OK",null).show();
    else{
     Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(k==1?"*/*":"image/*");
     if(k==1)pick.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"image/*","video/*"});
     m.startActivityForResult(pick,k==1?52:53);
    }
   }catch(Exception e){m.toast("File picker unavailable");}
  }).show();
 }
 static void folder(Main m,Uri tree){
  new Thread(()->{
   ArrayList<Uri> uris=new ArrayList<>();ArrayList<String> names=new ArrayList<>();
   try{
    String id=DocumentsContract.getTreeDocumentId(tree);
    if(id.endsWith("/Media"))id+="/.Statuses";
    if(!id.endsWith("/.Statuses"))throw new IOException();
    Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,id);
    try(Cursor c=m.getContentResolver().query(children,new String[]{"document_id","_display_name","mime_type","last_modified"},null,null,null)){
     while(c!=null&&c.moveToNext()){
      String type=c.getString(2);if(type==null||(!type.startsWith("image/")&&!type.startsWith("video/")))continue;
      uris.add(DocumentsContract.buildDocumentUriUsingTree(tree,c.getString(0)));
      names.add((type.startsWith("video/")?"Video":"Photo")+"  ·  "+android.text.format.DateFormat.format("dd MMM, HH:mm",c.getLong(3))+"\n"+c.getString(1));
     }
    }
   }catch(Exception ignored){}
   m.runOnUiThread(()->{
    if(m.isFinishing()||m.isDestroyed())return;
    if(names.isEmpty()){m.toast("No accessible statuses. Select .Statuses or pick a file instead.");return;}
    new AlertDialog.Builder(m).setTitle("Choose a status to save").setItems(names.toArray(new String[0]),(d,k)->save(m,uris.get(k),false)).show();
   });
  }).start();
 }
 static void save(Main m,Uri src,boolean profile){
  m.toast("Copying to Downloads/LocalClip…");
  new Thread(()->{
   ContentResolver r=m.getContentResolver();Uri target=null;
   try{
    String mime=r.getType(src);
    if(mime==null||!mime.matches(profile?"image/.*":"(image|video)/.*"))throw new IOException();
    String ext=MimeTypeMap.getSingleton().getExtensionFromMimeType(mime);
    if(ext==null)throw new IOException();
    ContentValues v=new ContentValues();v.put("_display_name",(profile?"Profile-":"Status-")+System.currentTimeMillis()+"."+ext);
    v.put("mime_type",mime);v.put("relative_path","Download/LocalClip");v.put("is_pending",1);
    target=r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,v);
    try(InputStream in=r.openInputStream(src);OutputStream out=r.openOutputStream(target)){
     byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);
    }
    v.clear();v.put("is_pending",0);if(r.update(target,v,null,null)!=1)throw new IOException();target=null;
    m.runOnUiThread(()->m.toast("Saved in Downloads/LocalClip"));
   }catch(Exception e){m.runOnUiThread(()->m.toast("Unable to copy this file."));}
   finally{if(target!=null)try{r.delete(target,null,null);}catch(Exception ignored){}}
  }).start();
 }
}
