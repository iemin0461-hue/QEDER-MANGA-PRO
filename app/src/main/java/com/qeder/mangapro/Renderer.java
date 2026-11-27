package com.qeder.mangapro;

import android.graphics.*;
import android.graphics.text.LineBreaker;
import android.text.*;
import java.util.*;

final class Renderer {
 static boolean apply(Bitmap source, Bitmap result, Rect bounds, List<Rect> lines, String text, List<Rect> other) {
  if(lines.isEmpty()||bounds.isEmpty())return false;
  int margin=Math.max(4,Math.min(24,bounds.height()/Math.max(1,lines.size())/2));
  // Try larger safe placement areas before falling back to the text footprint.
  for(int pad:new int[]{margin*2,margin,4,2}){
   Rect r=new Rect(bounds);r.inset(-pad,-pad);
   if(r.left<1||r.top<1||r.right>=source.getWidth()||r.bottom>=source.getHeight()||
      !Quality.safeArea(r.width(),r.height(),(long)source.getWidth()*source.getHeight()))continue;
   boolean overlap=false;
   for(Rect x:other)if(Rect.intersects(r,x)){overlap=true;break;}
   if(overlap)continue;
   int w=r.width(),h=r.height();int[] pixels=new int[w*h];source.getPixels(pixels,0,w,r.left,r.top,w,h);
   int[] current=new int[w*h];result.getPixels(current,0,w,r.left,r.top,w,h);
   if(!Arrays.equals(current,pixels))continue; // Never overwrite a prior translated region.
   boolean[] mask=new boolean[w*h];
   for(Rect line:lines){
    Rect m=new Rect(line);m.inset(-2,-2);
    if(!m.intersect(r))continue;
    for(int y=m.top;y<m.bottom;y++)Arrays.fill(mask,(y-r.top)*w+m.left-r.left,(y-r.top)*w+m.right-r.left,true);
   }
   int light=0,ink=0,background=0;boolean unsafe=false;
   for(int y=0;y<h&&!unsafe;y++)for(int x=0;x<w;x++){
    int k=y*w+x,p=pixels[k];int red=Color.red(p),green=Color.green(p),blue=Color.blue(p);
    boolean neutral=Quality.neutral(p);
    if(!neutral){unsafe=true;break;}
    int gray=(red+green+blue)/3;
    if(Quality.lightBackground(p)){light++;background+=gray;continue;}
    // Dark pixels outside OCR line masks or at the perimeter may be drawing.
    if(!mask[k]||x==0||y==0||x==w-1||y==h-1){unsafe=true;break;}
    ink++;
   }
   if(unsafe||light<pixels.length*.54||ink<2)continue;
   int bg=background/light;
   TextPaint paint=new TextPaint(Paint.ANTI_ALIAS_FLAG);
   paint.setColor(Color.BLACK);paint.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));
   int usable=w-6;if(usable<12)continue;
   StaticLayout fit=null;
   int lineHeight=Math.max(10,bounds.height()/Math.max(1,lines.size()));
   for(int size=Math.min(120,Math.max(10,(int)(lineHeight*1.25)));size>=8;size--){
    paint.setTextSize(size);
    StaticLayout layout=StaticLayout.Builder.obtain(text,0,text.length(),paint,usable)
      .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(true)
      .setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE).setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE).build();
    boolean fits=layout.getHeight()<=h-4;
    for(int i=0;i<layout.getLineCount();i++){
     if(layout.getLineWidth(i)>usable)fits=false;
     int end=layout.getLineEnd(i);
     if(end<text.length()&&end>0&&!Character.isWhitespace(text.charAt(end-1))&&!Character.isWhitespace(text.charAt(end)))fits=false;
    }
    if(fits){fit=layout;break;}
   }
   if(fit==null)continue;
   // Only erase within OCR line masks. The source and all pixels outside r are untouched.
   int fill=Color.rgb(bg,bg,bg);
   for(int k=0;k<pixels.length;k++)if(mask[k])pixels[k]=fill;
   result.setPixels(pixels,0,w,r.left,r.top,w,h);
   Canvas c=new Canvas(result);int save=c.save();c.clipRect(r);
   c.translate(r.left+3,r.top+(h-fit.getHeight())/2f);fit.draw(c);c.restoreToCount(save);
   return true;
  }
  return false;
 }
}
