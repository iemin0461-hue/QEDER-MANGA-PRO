package com.qeder.mangapro;
import android.graphics.*;
import android.graphics.text.LineBreaker;
import android.text.*;
import java.util.*;

final class GlyphRenderer {
 interface CleanVerifier { boolean clear(int[] pixels,int width,int height,Rect localBounds); }
 private static int typicalHeight(List<Rect> lines,Rect bounds,List<int[]> polygons){
  if(lines.isEmpty())return Math.max(8,bounds.height());
  int[] h=new int[lines.size()];for(int i=0;i<h.length;i++)h[i]=Math.min(lines.get(i).height(),lines.get(i).width());
  Arrays.sort(h);return WordHeight.estimate(polygons.toArray(new int[0][]),h[h.length/2]);
 }
 static String apply(Bitmap source,Bitmap result,Bitmap cleanedPage,Rect bounds,List<Rect> lines,List<int[]> polygons,String text,List<Rect> other,Rect balloon,BalloonMap map,int id,CleanVerifier verifier,int[] fontInfo){
  int lineHeight=typicalHeight(lines,bounds,polygons);
  int pageShort=Math.min(source.getWidth(),source.getHeight());
  int minimum=ReadableLayout.minimum(lineHeight,pageShort);
  fontInfo[0]=0;fontInfo[1]=minimum;
  Set<String> reasons=new LinkedHashSet<>();
  for(int pad:new int[]{Math.min(120,Math.max(24,lineHeight*3)),Math.min(90,Math.max(12,lineHeight*2)),Math.max(8,lineHeight),4}){
   String reason=attempt(source,result,cleanedPage,bounds,lines,polygons,text,other,balloon,pad,map,id,verifier,fontInfo);
   if(reason.isEmpty()||reason.startsWith("Temizleme sonrası OCR"))return reason;
   reasons.add(reason);
   if(balloon!=null){reason=attempt(source,result,cleanedPage,bounds,lines,polygons,text,other,null,pad,map,id,verifier,fontInfo);if(reason.isEmpty()||reason.startsWith("Temizleme sonrası OCR"))return reason;reasons.add(reason);}
  }
  return String.join(" / ",reasons);
 }
 private static String attempt(Bitmap source,Bitmap result,Bitmap cleanedPage,Rect bounds,List<Rect> lines,List<int[]> polygons,String text,List<Rect> other,Rect balloon,int pad,BalloonMap map,int id,CleanVerifier verifier,int[] fontInfo){
  if(lines.isEmpty()||bounds.isEmpty())return "OCR geometrisi boş";
  int lineHeight=typicalHeight(lines,bounds,polygons);
  Rect area=new Rect(bounds);area.inset(-pad,-pad);
  if(balloon!=null){Rect expanded=new Rect(balloon);expanded.inset(-2,-2);area.union(expanded);}
  if(!area.intersect(0,0,source.getWidth(),source.getHeight()))return "Sayfa dışında";
  int w=area.width(),h=area.height();
  if(w<14||h<14||(long)w*h>Math.min(650000L,(long)source.getWidth()*source.getHeight()/4))return "Alan boyut sınırı: "+w+"×"+h;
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
  boolean precise=false;boolean[] wordCore=new boolean[w*h];
  for(int[] polygon:polygons)precise|=TextFootprint.raster(wordCore,w,h,area.left,area.top,polygon);
  if(precise){
   core=TextFootprint.grow(wordCore,w,h,1);
   allowed=TextFootprint.grow(wordCore,w,h,Math.max(4,Math.min(12,lineHeight/2)));
  }
  boolean[] footprint=core.clone(),blocked=new boolean[w*h];
  for(Rect otherBox:other){
   Rect b=new Rect(otherBox);
   if(!b.intersect(area))continue;
   for(int y=b.top;y<b.bottom;y++)for(int x=b.left;x<b.right;x++){
    int k=(y-area.top)*w+x-area.left;core[k]=false;allowed[k]=false;blocked[k]=true;
   }
  }
  boolean mapped=map.good(id);int[] labels=null;
  if(mapped){labels=new int[w*h];for(int y=0;y<h;y++)for(int x=0;x<w;x++)labels[y*w+x]=map.at(area.left+x,area.top+y);}
  boolean[] mask=mapped?BalloonInk.select(pixels,labels,id,w,h,core,allowed):InkMask.select(pixels,w,h,core,allowed);
  int[] clean=pixels.clone();long sum=0;int n=0;
  for(int k=0;k<pixels.length;k++)if(allowed[k]&&Quality.lightBackground(pixels[k])){sum+=(Color.red(pixels[k])+Color.green(pixels[k])+Color.blue(pixels[k]))/3;n++;}
  if(n==0)return "Açık zemin yok";
  int gray=(int)(sum/n),fill=Color.rgb(gray,gray,gray);
  if(mask!=null)for(int k=0;k<clean.length;k++)if(mask[k])clean[k]=fill;
  boolean[] auditFootprint=footprint;boolean recovered=false;
  Rect isolated=map.good(id)?new Rect(map.boxes.get(id)):null;
  if(isolated!=null){if(!area.contains(isolated))isolated=null;else for(Rect neighbor:other)if(Rect.intersects(isolated,neighbor)){isolated=null;break;}}
  if(mask==null||!CleanAudit.verified(pixels,clean,footprint)){
   int[][] lineBoxes=new int[lines.size()][4];
   for(int i=0;i<lines.size();i++){Rect l=lines.get(i);lineBoxes[i]=new int[]{l.left-area.left,l.top-area.top,l.right-area.left,l.bottom-area.top};}
   for(int k=0;k<blocked.length;k++)if(current[k]!=pixels[k])blocked[k]=true;
   mask=precise?null:WhitePatch.select(pixels,w,h,lineBoxes,blocked);
   clean=pixels.clone();
   if(mask!=null)for(int k=0;k<clean.length;k++)if(mask[k])clean[k]=fill;
   if(mask==null||!CleanAudit.verified(pixels,clean,footprint)){
    // A line rectangle may include a speech outline. Classify connected strokes
    // rather than wiping every dark pixel. This fallback requires a second OCR pass.
    if(verifier==null)return "Temizleme doğrulanmadı: harf/sınır/örtüşme";
    boolean[] envelope=new boolean[w*h];Rect box=new Rect(bounds);box.inset(-8,-8);box.intersect(area);
    for(int y=box.top;y<box.bottom;y++)for(int x=box.left;x<box.right;x++){
     int k=(y-area.top)*w+x-area.left;envelope[k]=!blocked[k];
    }
    if(precise){for(int k=0;k<envelope.length;k++)envelope[k]=allowed[k]&&!blocked[k];}
    mask=ComponentCleaner.select(pixels,w,h,footprint,envelope,blocked,lineHeight);
    if(mask==null&&precise&&(mapped||lines.size()>1)){
     boolean[] recovery=TextFootprint.grow(footprint,w,h,Math.min(20,Math.max(8,lineHeight/2)));
     boolean[] recoveryCore=isolated==null?footprint:TextFootprint.grow(footprint,w,h,Math.min(10,Math.max(4,lineHeight/4)));
     mask=StrokeRecovery.select(pixels,w,h,recoveryCore,recovery,blocked,lineHeight);recovered=mask!=null;
    }
    if(mask==null)return "Bağlı harf temizleme güvenlik kontrolünü geçemedi";
    clean=pixels.clone();for(int k=0;k<clean.length;k++)if(mask[k])clean[k]=fill;
    auditFootprint=mask;
   }
  }
  if(!CleanAudit.verified(pixels,clean,auditFootprint))return "Eski koyu piksel kaldı: "+CleanAudit.residual(pixels,clean,auditFootprint);
  for(int k=0;k<clean.length;k++)if(mask[k]&&current[k]!=pixels[k])return "Önceki dizgiyle çakışma";
  // Protected pixels include neighboring OCR and previous overlays.
  int[] safe=clean.clone();
  boolean[] holes=null;
  if(mapped){
   boolean[] candidates=new boolean[w*h];
   for(int k=0;k<candidates.length;k++)candidates[k]=labels[k]!=id&&!blocked[k]&&current[k]==pixels[k]&&Quality.lightBackground(pixels[k]);
   holes=ReadableLayout.enclosedHoles(candidates,mask,w,h,lineHeight*lineHeight*2);
  }
  for(int k=0;k<safe.length;k++)if(current[k]!=pixels[k]||(mapped&&labels[k]!=id&&!mask[k]&&!holes[k]))safe[k]=Color.BLACK;
  for(Rect otherBox:other){
   Rect b=new Rect(otherBox);if(!b.intersect(area))continue;
   for(int y=b.top;y<b.bottom;y++)Arrays.fill(safe,(y-area.top)*w+b.left-area.left,(y-area.top)*w+b.right-area.left,Color.BLACK);
  }
  {
   TextPaint paint=new TextPaint(Paint.ANTI_ALIAS_FLAG);paint.setColor(Color.BLACK);paint.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));
   int cx=bounds.centerX()-area.left,cy=bounds.centerY()-area.top;
   int maxWidth=Math.min(w-8,bounds.width()+lineHeight*6);if(balloon!=null)maxWidth=Math.min(w-8,balloon.width()-6);
   int maxHeight=Math.min(h-8,bounds.height()+lineHeight*6);if(balloon!=null)maxHeight=Math.min(h-8,balloon.height()-6);
   int pageShort=Math.min(source.getWidth(),source.getHeight());
   int minimum=ReadableLayout.minimum(lineHeight,pageShort);
   int preferred=Math.max(minimum,Math.min(160,ReadableLayout.preferred(lineHeight,pageShort)));
   if(preferred>240)return "Kaynak yazı boyutu olağandışı; elle kontrol gerekli";
   int[] centersX=balloon==null?new int[]{cx}:new int[]{cx,balloon.centerX()-area.left};
   int[] centersY=balloon==null?new int[]{cy}:new int[]{cy,balloon.centerY()-area.top};
   int shift=Math.max(3,lineHeight/2);
   for(int size=preferred;size>=minimum;size--){
    paint.setTextSize(size);
    for(int pct:new int[]{85,70,100,55,45,95}){
     int usable=maxWidth*pct/100;if(usable<12)continue;
     StaticLayout layout=StaticLayout.Builder.obtain(text,0,text.length(),paint,usable).setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).setLineSpacing(0f,1f).setBreakStrategy(LineBreaker.BREAK_STRATEGY_BALANCED).setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE).build();
     if(layout.getHeight()>maxHeight)continue;
     boolean fits=true;
     for(int i=0;i<layout.getLineCount();i++){
      int end=layout.getLineEnd(i);
      if(layout.getLineWidth(i)>usable||(end<text.length()&&end>0&&!Character.isWhitespace(text.charAt(end-1))&&!Character.isWhitespace(text.charAt(end))))fits=false;
     }
     if(!fits)continue;
     int lh=layout.getHeight();
     if(lh<=0||usable>w-4||lh>h-4)continue;
     Bitmap overlay=Bitmap.createBitmap(usable,lh,Bitmap.Config.ARGB_8888);
     try{
      layout.draw(new Canvas(overlay));
      int[] over=new int[usable*lh];overlay.getPixels(over,0,usable,0,0,usable,lh);
      for(int c=0;c<centersX.length;c++)for(int dy:new int[]{0,-shift,shift,-shift*2,shift*2,-shift*3,shift*3})for(int dx:new int[]{0,-shift,shift,-shift*2,shift*2}){
       int left=centersX[c]+dx-usable/2,top=centersY[c]+dy-lh/2;
       if(!InkMask.placementAt(safe,w,h,over,usable,lh,left,top))continue;
       if(verifier!=null){
        Rect check=new Rect(bounds);check.inset(-4,-4);if(recovered&&isolated!=null)check.union(isolated);check.intersect(area);check.offset(-area.left,-area.top);
        if(!verifier.clear(clean,w,h,check))return "Temizleme sonrası OCR: yazı kalmış veya doğrulama alınamadı";
       }
       int[] staged=current.clone();
       for(int k=0;k<staged.length;k++)if(mask[k])staged[k]=clean[k];
       result.setPixels(staged,0,w,area.left,area.top,w,h);
       result.getPixels(staged,0,w,area.left,area.top,w,h);
       if(!CleanAudit.verified(pixels,staged,auditFootprint)){
        result.setPixels(current,0,w,area.left,area.top,w,h);
        return "Bitmap temizleme doğrulaması başarısız";
       }
       if(cleanedPage!=null){
        int[] snapshot=new int[w*h];cleanedPage.getPixels(snapshot,0,w,area.left,area.top,w,h);
        for(int k=0;k<snapshot.length;k++)if(mask[k])snapshot[k]=staged[k];
        cleanedPage.setPixels(snapshot,0,w,area.left,area.top,w,h);
       }
       Rect dest=new Rect(area.left+left,area.top+top,area.left+left+usable,area.top+top+lh);
       new Canvas(result).drawBitmap(overlay,null,dest,null);
       fontInfo[0]=size;fontInfo[1]=minimum;
       return "";
      }
     }finally{overlay.recycle();}
    }
   }
  }
  return "Okunabilir boyutta Türkçe yazı sığmadı veya çizimle çakıştı (en az "+fontInfo[1]+" px)";
 }
}
