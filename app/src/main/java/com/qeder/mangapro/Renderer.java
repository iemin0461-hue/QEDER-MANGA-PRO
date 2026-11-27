package com.qeder.mangapro;

import android.graphics.*;
import android.graphics.text.LineBreaker;
import android.text.*;
import java.util.List;

final class Renderer {
 static boolean apply(Bitmap source, Bitmap result, Rect bounds, String text, List<Rect> other) {
  Rect r=new Rect(bounds); r.inset(-4,-4);
  if(r.left<1||r.top<1||r.right>=source.getWidth()||r.bottom>=source.getHeight()||
      !Quality.safeArea(r.width(),r.height(),(long)source.getWidth()*source.getHeight()))return false;
  for(Rect x:other){Rect padded=new Rect(x);padded.inset(-4,-4);if(Rect.intersects(r,padded))return false;}
  int w=r.width(),h=r.height();int[] pixels=new int[w*h];source.getPixels(pixels,0,w,r.left,r.top,w,h);
  int ink=0;
  for(int y=0;y<h;y++)for(int x=0;x<w;x++){
   int p=pixels[y*w+x];boolean white=Quality.white(p);
   if(!white){ink++;
    if(x<2||y<2||x>=w-2||y>=h-2)return false;
    int red=Color.red(p),green=Color.green(p),blue=Color.blue(p);
    if(Color.alpha(p)!=255 || Math.max(red,Math.max(green,blue))-Math.min(red,Math.min(green,blue))>14)return false;
   }
  }
  if(ink<3 || ink>pixels.length*.38)return false;
  TextPaint paint=new TextPaint(Paint.ANTI_ALIAS_FLAG);paint.setColor(Color.BLACK);
  paint.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));
  int usable=w-10; if(usable<12)return false;
  StaticLayout fit=null;
  for(int size=Math.min(120,h-6);size>=10;size--){
   paint.setTextSize(size);
   StaticLayout layout=StaticLayout.Builder.obtain(text,0,text.length(),paint,usable)
    .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(true)
    .setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE).setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE).build();
   boolean fits=layout.getHeight()<=h-6;
   for(int i=0;i<layout.getLineCount();i++){
    if(layout.getLineWidth(i)>usable)fits=false;
    int end=layout.getLineEnd(i);
    if(end<text.length()&&end>0&&!Character.isWhitespace(text.charAt(end-1))&&!Character.isWhitespace(text.charAt(end)))fits=false;
   }
   if(fits){fit=layout;break;}
  }
  if(fit==null)return false;
  Canvas c=new Canvas(result);int save=c.save();c.clipRect(r);c.drawColor(Color.WHITE);
  c.translate(r.left+5,r.top+(h-fit.getHeight())/2f);fit.draw(c);c.restoreToCount(save);
  return true;
 }
}
