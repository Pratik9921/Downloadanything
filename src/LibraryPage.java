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
  super(main);m=main;setOrientation(VERTICAL);
  TextView heading=m.label("Downloads",27,m.ink);heading.setTypeface(Typeface.DEFAULT_BOLD);addView(heading);
  summary=m.label("Downloads / LocalClip",13,m.dim);addView(summary);
  empty=m.label("",16,m.dim);empty.setGravity(Gravity.CENTER);addView(empty,-1,-2);
  list=new ListView(m);list.setDivider(null);list.setDividerHeight(m.dp(9));list.setEmptyView(empty);
  addView(list,new LayoutParams(-1,0,1));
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
      LinearLayout row=new LinearLayout(m);row.setGravity(Gravity.CENTER_VERTICAL);row.setBackground(m.box(m.panel));int p=m.dp(10);row.setPadding(p,p,p,p);
      ImageView image=new ImageView(m);image.setScaleType(ImageView.ScaleType.CENTER_CROP);image.setBackground(m.box(m.bg));image.setClipToOutline(true);
      image.setImageResource(item.mime.startsWith("audio")?android.R.drawable.ic_media_play:android.R.drawable.ic_menu_gallery);
      row.addView(image,m.dp(60),m.dp(60));
      String key=item.uri.toString();Bitmap bmp=cache.get(key);
      if(bmp!=null)image.setImageBitmap(bmp);
      else if(!item.mime.startsWith("audio")&&!pool.isShutdown())pool.execute(()->{
       try{Bitmap b=m.getContentResolver().loadThumbnail(item.uri,new Size(180,180),null);cache.put(key,b);image.post(()->image.setImageBitmap(b));}catch(Exception ignored){}
      });
      LinearLayout col=new LinearLayout(m);col.setOrientation(VERTICAL);col.setPadding(p,0,0,0);
      TextView name=m.label(item.name,14,m.ink);name.setMaxLines(2);name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);col.addView(name);
      TextView meta=m.label(item.meta,12,m.dim);meta.setPadding(m.dp(4),0,0,m.dp(5));col.addView(meta);row.addView(col,new LayoutParams(0,-2,1));
      TextView share=m.label("Share",13,m.mint);share.setMinHeight(m.dp(48));share.setGravity(Gravity.CENTER);
      share.setOnClickListener(v->{
       Intent send=new Intent(Intent.ACTION_SEND).setType(item.mime).putExtra(Intent.EXTRA_STREAM,item.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
       m.startActivity(Intent.createChooser(send,"Share file"));
      });
      row.addView(share);row.setOnClickListener(v->open(m,item.uri,item.mime));return row;
     }
    });
   });
  });
 }
}
