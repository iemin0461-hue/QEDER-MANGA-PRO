package com.qeder.mangapro;
import android.graphics.*;
import android.graphics.text.LineBreaker;
import android.text.*;
import java.util.*;

final class GlyphRenderer {
 private static int typicalHeight(List<Rect> lines,Rect bounds){
  if(lines.isEmpty())return Math.max(8,bounds.height());
  int[] h=new int[lines.size()];for(int i=0;i<h.length;i++)h[i]=Math.min(lines.get(i).height(),lines.get(i).width());
  Arrays.sort(h);return Math.max(8,h[h.length/2]);
 }
 static String apply(Bitmap source,Bitmap result,Rect bounds,List<Rect> lines,String text,List<Rect> other,Rect balloon,BalloonMap map,int id){
  int lineHeight=typicalHeight(lines,bounds);
  Set<String> reasons=new LinkedHashSet<>();
  for(int pad:new int[]{Math.min(90,Math.max(12,lineHeight*2)),Math.max(8,lineHeight),Math.max(4,lineHeight/2),4}){
   String reason=attempt(source,result,bounds,lines,text,other,balloon,pad,map,id);
   if(reason.isEmpty())return "";
   reasons.add(reason);
   if(balloon!=null){reason=attempt(source,result,bounds,lines,text,other,null,pad,map,id);if(reason.isEmpty())return "";reasons.add(reason);}
  }
  return String.join(" / ",reasons);
 }
 private static String attempt(Bitmap source,Bitmap result,Rect bounds,List<Rect> lines,String text,List<Rect> other,Rect balloon,int pad,BalloonMap map,int id){
  if(lines.isEmpty()||bounds.isEmpty())return "OCR geometrisi boş";
  int lineHeight=typicalHeight(lines,bounds);
  Rect area=new Rect(bounds);area.inset(-pad,-pad);
  if(balloon!=null){Rect expanded=new Rect(balloon);expanded.inset(-2,-2);area.union(expanded);}
  if(!area.intersect(0,0,source.getWidth(),source.getHeight()))return "Sayfa dışında";
  int w=area.width(),h=area.height();
  if(!Quality.safeArea(w,h,(long)source.getWidth()*source.getHeight()))return "Alan boyut sınırı: "+w+"×"+h;
  int[] pixels=new int[w*h],current=new int[w*h];
  source.getPixels(pixels,0,w,area.left,area.top,w,h);result.getPixels(current,0,w,area.left,area.top,w,h);
  boolean[] core=new boolean[w*h],allowed=new boolean[w*h];
  for(Rect line:lines){
   Rect c=new Rect(line);c.inset(-1,-1);
   if(!c.intersect(area))return "Satır alan dışında";
   Rect b=new Rect(line);int margin=Math.max(4,Math.min(14,line.height()/3));b.inset(-margin,-margin);
   if(!b.intersect(area))return "Satır kesişmiyor";
   for(int y=c.top;y<c.bottom;y++)Arrays.fill(core,(y-area.top)*w+c.left-area.left,(y-area.top)*w+c.right-area.left,true);
   for(int y=b.top;y<b.bottom;y++)Arrays.fill(allowed,(y-area.top)*w+b.left-area.left,(y-area.top)*w+b.right-area.left,true);
  }
  for(Rect otherBox:other){
   Rect b=new Rect(otherBox);
   if(!b.intersect(area))continue;
   for(int y=b.top;y<b.bottom;y++)for(int x=b.left;x<b.right;x++){
    int k=(y-area.top)*w+x-area.left;core[k]=false;allowed[k]=false;
   }
  }
  boolean mapped=map.good(id);int[] labels=null;
  if(mapped){labels=new int[w*h];for(int y=0;y<h;y++)for(int x=0;x<w;x++)labels[y*w+x]=map.at(area.left+x,area.top+y);}
  boolean[] mask=mapped?BalloonInk.select(pixels,labels,id,w,h,core,allowed):InkMask.select(pixels,w,h,core,allowed);
  if(mask==null)return mapped?"Balon harf maskesi eksik veya sınırla birleşik":"Harf maskesi reddedildi";
  int[] clean=pixels.clone();long sum=0;int n=0;
  for(int k=0;k<pixels.length;k++)if(allowed[k]&&Quality.lightBackground(pixels[k])){sum+=(Color.red(pixels[k])+Color.green(pixels[k])+Color.blue(pixels[k]))/3;n++;}
  if(n==0)return "Açık zemin yok";
  int gray=(int)(sum/n),fill=Color.rgb(gray,gray,gray);
  for(int k=0;k<clean.length;k++)if(mask[k]){if(current[k]!=pixels[k])return "Önceki dizgiyle çakışma";clean[k]=fill;}
  // Protected pixels include neighboring OCR and previous overlays.
  int[] safe=clean.clone();
  for(int k=0;k<safe.length;k++)if(current[k]!=pixels[k]||(mapped&&labels[k]!=id&&!mask[k]))safe[k]=Color.BLACK;
  for(Rect otherBox:other){
   Rect b=new Rect(otherBox);if(!b.intersect(area))continue;
   for(int y=b.top;y<b.bottom;y++)Arrays.fill(safe,(y-area.top)*w+b.left-area.left,(y-area.top)*w+b.right-area.left,Color.BLACK);
  }
  Bitmap overlay=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
  try{
   Canvas canvas=new Canvas(overlay);TextPaint paint=new TextPaint(Paint.ANTI_ALIAS_FLAG);paint.setColor(Color.BLACK);paint.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));
   int cx=bounds.centerX()-area.left,cy=bounds.centerY()-area.top;
   int maxWidth=balloon==null?Math.min(w-8,bounds.width()+lineHeight):Math.min(w-8,Math.min(balloon.width()-6,bounds.width()+lineHeight*2));
   int maxHeight=balloon==null?Math.min(h-8,bounds.height()+lineHeight):Math.min(h-8,Math.min(balloon.height()-6,bounds.height()+lineHeight*2));
   int[] over=new int[w*h];
   for(int size:Dialogue.sizes(lineHeight+2)){
    paint.setTextSize(size);
    for(int pct:new int[]{100,85,70,55}){
     int usable=maxWidth*pct/100;if(usable<12)continue;
     StaticLayout layout=StaticLayout.Builder.obtain(text,0,text.length(),paint,usable).setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).setLineSpacing(0f,.93f).setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE).setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE).build();
     if(layout.getHeight()>maxHeight)continue;
     boolean fits=true;
     for(int i=0;i<layout.getLineCount();i++){
      int end=layout.getLineEnd(i);
      if(layout.getLineWidth(i)>usable||(end<text.length()&&end>0&&!Character.isWhitespace(text.charAt(end-1))&&!Character.isWhitespace(text.charAt(end))))fits=false;
     }
     if(!fits)continue;
     for(int dy:new int[]{0,-lineHeight/2,lineHeight/2,-lineHeight,lineHeight})for(int dx:new int[]{0,-lineHeight/2,lineHeight/2}){
      int left=cx+dx-usable/2,top=cy+dy-layout.getHeight()/2;
      if(left<2||top<2||left+usable>w-2||top+layout.getHeight()>h-2)continue;
      overlay.eraseColor(Color.TRANSPARENT);int save=canvas.save();canvas.translate(left,top);layout.draw(canvas);canvas.restoreToCount(save);
      overlay.getPixels(over,0,w,0,0,w,h);
      if(!InkMask.placementSafe(safe,over,pixels,w,h))continue;
      // Write only the erased strokes and rendered glyphs, retaining every other pixel.
      for(int k=0;k<current.length;k++)if(mask[k])current[k]=clean[k];
      result.setPixels(current,0,w,area.left,area.top,w,h);
      new Canvas(result).drawBitmap(overlay,null,area,null);
      return "";
     }
    }
   }
  }finally{overlay.recycle();}
  return "Türkçe yazı sığmadı veya çizimle çakıştı";
 }
}
