package app.localclip.mp4;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.net.Uri;
import android.provider.MediaStore;
import android.util.Size;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;

final class LibraryPage extends LinearLayout {
 final Main m;
 final ListView list;
 final TextView empty, summary;
 final ExecutorService pool=Executors.newFixedThreadPool(2);
 final android.util.LruCache<String,Bitmap> cache=new android.util.LruCache<>(32);
 int generation;
 static class Item {
  String name,mime,meta; Uri uri;
 }
 static void open(Main m,Uri u,String mime){
  try{m.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(u,mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));}
  catch(Exception ex){m.toast("No compatible player found. Check Downloads/LocalClip.");}
 }
 LibraryPage(Main main){
  super(main);m=main;setOrientation(VERTICAL);setPadding(m.dp(14),m.dp(10),m.dp(14),0);setBackgroundColor(m.bg);
  TextView heading=m.label("Downloads",24,m.ink);heading.setTypeface(Typeface.DEFAULT_BOLD);addView(heading);
  summary=m.label("Downloads / LocalClip",13,m.dim);addView(summary);
  empty=m.label("",15,m.dim);empty.setGravity(Gravity.CENTER);empty.setPadding(m.dp(20),m.dp(40),m.dp(20),m.dp(40));addView(empty,-1,-2);
  list=new ListView(m);list.setDivider(null);list.setDividerHeight(m.dp(10));list.setEmptyView(empty);list.setClipToPadding(false);list.setPadding(0,m.dp(6),0,m.dp(12));
  addView(list,new LayoutParams(-1,0,1));
 }
 private class Row {
  final LinearLayout view=new LinearLayout(m);
  final ImageView image=new ImageView(m);
  final TextView name=m.label("",14,m.ink),meta=m.label("",12,m.dim),share=action("Share",m.mint),delete=action("Delete",0xffffbd94);
  Row(){
   int p=m.dp(10);
   view.setGravity(Gravity.CENTER_VERTICAL);view.setBackground(m.box(m.panel));view.setPadding(p,p,p,p);
   image.setScaleType(ImageView.ScaleType.CENTER_CROP);image.setBackground(m.box(m.bg));image.setClipToOutline(true);
   view.addView(image,m.dp(60),m.dp(60));
   LinearLayout col=new LinearLayout(m);col.setOrientation(VERTICAL);col.setPadding(p,0,0,0);
   name.setMaxLines(2);name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);col.addView(name);
   meta.setPadding(m.dp(4),0,0,m.dp(5));col.addView(meta);
   view.addView(col,new LayoutParams(0,-2,1));
   view.addView(share);view.addView(delete);view.setTag(this);
  }
 }
 private TextView action(String text,int color){
  TextView t=m.label(text,13,color);t.setMinHeight(m.dp(48));t.setMinWidth(m.dp(48));t.setGravity(Gravity.CENTER);return t;
 }
 private void confirmDelete(Item item){
  new android.app.AlertDialog.Builder(m).setTitle("Delete this file?").setMessage(item.name+"\n\nThis removes the file from your phone.")
   .setNegativeButton("Cancel",null)
   .setPositiveButton("Delete",(d,w)->{
    if(pool.isShutdown())return;
    pool.execute(()->{
     try{
      if(m.getContentResolver().delete(item.uri,null,null)!=1)throw new IllegalStateException();
      cache.remove(item.uri.toString());
      m.runOnUiThread(()->{
       if(item.uri.equals(VideoJob.saved)){VideoJob.saved=null;VideoJob.result="";}
       if(item.uri.equals(AudioJob.saved)){AudioJob.saved=null;AudioJob.status="";}
       if(!m.isDestroyed()&&!pool.isShutdown()){load();m.toast("File deleted");}
      });
     }catch(Exception e){m.runOnUiThread(()->m.toast("Cannot delete here. Use the Files app."));}
    });
   }).show();
 }
 void load(){
  int seq=++generation;empty.setText("Loading saved files…");
  pool.execute(()->{
   ArrayList<Item> data=new ArrayList<>();
   Uri collection=MediaStore.Downloads.EXTERNAL_CONTENT_URI;
   String error="Your saved videos, photos and MP3s will appear here.";
   try(Cursor c=m.getContentResolver().query(collection,new String[]{"_id","_display_name","mime_type","_size","date_added"},"relative_path = ? AND is_pending = 0",new String[]{"Download/LocalClip/"},"date_added DESC, _id DESC")){
    while(c!=null&&c.moveToNext()){
     Item item=new Item();item.uri=ContentUris.withAppendedId(collection,c.getLong(0));
     item.name=c.getString(1);item.mime=c.getString(2);
     if(item.mime==null)continue;
     item.meta=android.text.format.Formatter.formatShortFileSize(m,c.getLong(3))+"  •  "+android.text.format.DateFormat.format("dd MMM, HH:mm",c.getLong(4)*1000L);
     data.add(item);
    }
   }catch(Exception e){error="Open the Files app and look in Download/LocalClip.";}
   final String msg=error;
   m.runOnUiThread(()->{
    if(m.isDestroyed()||seq!=generation)return;
    empty.setText(msg);summary.setText(data.size()+" saved   •   Downloads / LocalClip");
    list.setAdapter(new BaseAdapter(){
     public int getCount(){return data.size();}
     public long getItemId(int pos){return pos;}
     public Item getItem(int pos){return data.get(pos);}
     public View getView(int pos,View old,ViewGroup parent){
      Item item=getItem(pos);
      Row h=old==null?new Row():(Row)old.getTag();
      String key=item.uri.toString();
      h.image.setTag(key);
      Bitmap bmp=cache.get(key);
      if(bmp!=null)h.image.setImageBitmap(bmp);
      else{
       h.image.setImageResource(item.mime.startsWith("audio")?android.R.drawable.ic_media_play:android.R.drawable.ic_menu_gallery);
       final ImageView image=h.image;
       if(!item.mime.startsWith("audio")&&!pool.isShutdown())pool.execute(()->{
        try{Bitmap b=m.getContentResolver().loadThumbnail(item.uri,new Size(180,180),null);cache.put(key,b);image.post(()->{if(key.equals(image.getTag()))image.setImageBitmap(b);});}catch(Exception ignored){}
       });
      }
      h.name.setText(item.name);h.meta.setText(item.meta);
      h.share.setOnClickListener(v->{
       Intent send=new Intent(Intent.ACTION_SEND).setType(item.mime).putExtra(Intent.EXTRA_STREAM,item.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
       m.startActivity(Intent.createChooser(send,"Share file"));
      });
      h.delete.setOnClickListener(v->confirmDelete(item));
      h.view.setOnClickListener(v->open(m,item.uri,item.mime));
      return h.view;
     }
    });
   });
  });
 }
}
