package com.qeder.mangapro;

import android.graphics.*;
import android.graphics.text.LineBreaker;
import android.text.*;
import java.util.*;

final class Renderer {
 static boolean applyBalloon(Bitmap source,Bitmap result,BalloonMap map,int id,Rect bounds,List<Rect> lines,String text,List<Rect> other){
  if(!map.good(id)||map.identify(bounds)!=id)return false;
  Rect area=new Rect(map.boxes.get(id));
  int w=area.width(),h=area.height();
  if(!Quality.safeArea(w,h,(long)source.getWidth()*source.getHeight()))return false;
  int[] original=new int[w*h],current=new int[w*h];
  source.getPixels(original,0,w,area.left,area.top,w,h);result.getPixels(current,0,w,area.left,area.top,w,h);
  if(!Arrays.equals(original,current))return false;
  // Erase only OCR footprints surrounded by the same bright component.
  boolean[] ink=new boolean[w*h];int removed=0;long lightSum=0;int lightCount=0;
  for(int y=0;y<h;y++)for(int x=0;x<w;x++){
   int k=y*w+x,p=original[k],gx=area.left+x,gy=area.top+y;
   if(map.at(gx,gy)==id&&Quality.lightBackground(p)){lightSum+=(Color.red(p)+Color.green(p)+Color.blue(p))/3;lightCount++;}
  }
  if(lightCount==0)return false;
  int bg=(int)(lightSum/lightCount);
  for(Rect line:lines){
   Rect box=new Rect(line);box.inset(-2,-2);
   if(!area.contains(box))return false;
   for(Rect x:other)if(Rect.intersects(box,x))return false;
   for(int y=box.top;y<box.bottom;y++)for(int x=box.left;x<box.right;x++){
    int k=(y-area.top)*w+x-area.left,p=original[k];
    if(!Quality.neutral(p))return false;
    if(Quality.lightBackground(p))continue;
    // Reject strokes close to component boundary rather than erase outlines.
    int d=Math.max(2,map.step*2);
    if(x-d<=area.left||x+d>=area.right||y-d<=area.top||y+d>=area.bottom)return false;
    if(map.at(x-d,y)!=id&&map.at(x+d,y)!=id&&map.at(x,y-d)!=id&&map.at(x,y+d)!=id){
     // Thick letters may have dark interiors: require component on opposite sides within line.
     if(map.at(box.left,y)!=id||map.at(box.right-1,y)!=id)return false;
    }
    if(!ink[k]){ink[k]=true;removed++;}
   }
  }
  if(removed<2)return false;
  // Candidate text rectangle must be inside the balloon; original ink is allowed only if erased.
  int[] clean=original.clone();int fill=Color.rgb(bg,bg,bg);
  for(int k=0;k<clean.length;k++)if(ink[k])clean[k]=fill;
  // Integral image of unsafe pixels makes candidate rectangle checks O(1).
  int stride=w+1;int[] bad=new int[(w+1)*(h+1)];
  for(int y=0;y<h;y++){int sum=0;for(int x=0;x<w;x++){
   int k=y*w+x;boolean safe=ink[k]||(Quality.lightBackground(clean[k])&&map.at(area.left+x,area.top+y)==id);
   sum+=safe?0:1;bad[(y+1)*stride+x+1]=bad[y*stride+x+1]+sum;
  }}
  TextPaint paint=new TextPaint(Paint.ANTI_ALIAS_FLAG);paint.setColor(Color.BLACK);paint.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));
  int cx=bounds.centerX()-area.left,cy=bounds.centerY()-area.top;
  int desired=Math.max(10,bounds.height()/Math.max(1,lines.size()));
  for(int size=Math.min(100,desired+2);size>=8;size--){
   paint.setTextSize(size);
   for(int pct:new int[]{80,70,60,50,40}){
    int usable=w*pct/100;if(usable<12)continue;
    StaticLayout fit=StaticLayout.Builder.obtain(text,0,text.length(),paint,usable).setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(true).setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE).setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE).build();
    if(fit.getHeight()+4>=h)continue;
    boolean wraps=true;
    for(int i=0;i<fit.getLineCount();i++){int end=fit.getLineEnd(i);if(fit.getLineWidth(i)>usable||(end<text.length()&&end>0&&!Character.isWhitespace(text.charAt(end-1))&&!Character.isWhitespace(text.charAt(end)))){wraps=false;break;}}
    if(!wraps)continue;
    for(int ox:new int[]{0,-w/10,w/10})for(int oy:new int[]{0,-h/10,h/10,-h/5,h/5}){
     int l=cx+ox-usable/2-2,t=cy+oy-fit.getHeight()/2-2,r=l+usable+4,b=t+fit.getHeight()+4;
     if(l<1||t<1||r>=w||b>=h)continue;
     if(bad[b*stride+r]-bad[t*stride+r]-bad[b*stride+l]+bad[t*stride+l]!=0)continue;
     Rect target=new Rect(area.left+l,area.top+t,area.left+r,area.top+b);boolean overlaps=false;
     for(Rect x:other)if(Rect.intersects(target,x)){overlaps=true;break;}
     if(overlaps)continue;
     result.setPixels(clean,0,w,area.left,area.top,w,h);
     Canvas canvas=new Canvas(result);int save=canvas.save();canvas.clipRect(target);canvas.translate(target.left+2,target.top+2);fit.draw(canvas);canvas.restoreToCount(save);return true;
    }
   }
  }
  return false;
 }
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
