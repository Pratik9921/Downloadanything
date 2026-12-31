package app.localclip.mp4;
import android.view.View;
import android.graphics.*;
import android.content.Context;
final class Orbit extends View {
 final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
 boolean live;
 Orbit(Context c){super(c);}
 protected void onDraw(Canvas c){
  float s=Math.min(getWidth()/124f,getHeight()/100f);c.scale(s,s);
  p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1);
  for(int i=0;i<3;i++){p.setColor(0x334bc8ed);c.drawCircle(72,47,26+12*i,p);}
  p.setStyle(Paint.Style.FILL);
  for(int i=0;i<13;i++){p.setColor(i%2==0?0xff79fbe2:0xff919fff);c.drawCircle((19+i*37)%119,7+(i*19)%86,i%3==0?1.6f:.8f,p);}
  c.translate(65,48);c.rotate(39);
  if(live){c.translate(0,(float)Math.sin(android.os.SystemClock.uptimeMillis()/130.)*2);postInvalidateDelayed(42);}
  p.setShader(new LinearGradient(0,15,0,65,0xff53ffcc,0x0049cbea,Shader.TileMode.CLAMP));
  Path fire=new Path();fire.moveTo(-9,16);fire.lineTo(0,68);fire.lineTo(9,16);fire.close();c.drawPath(fire,p);p.setShader(null);
  p.setColor(0xff7e8eff);
  Path fins=new Path();fins.moveTo(0,-4);fins.quadTo(-26,0,-23,25);fins.lineTo(0,13);fins.lineTo(23,25);fins.quadTo(26,0,0,-4);c.drawPath(fins,p);
  Path body=new Path();body.moveTo(0,-39);body.quadTo(-22,-17,-10,17);body.lineTo(10,17);body.quadTo(22,-17,0,-39);
  p.setShader(new LinearGradient(-14,0,14,0,0xffffffff,0xff78d9fc,Shader.TileMode.CLAMP));c.drawPath(body,p);p.setShader(null);
  p.setColor(0xff14243f);c.drawCircle(0,-10,7.5f,p);p.setColor(0xff4ceac4);c.drawCircle(0,-10,5,p);
 }
}
