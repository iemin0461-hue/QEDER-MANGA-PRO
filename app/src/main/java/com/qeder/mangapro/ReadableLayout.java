package com.qeder.mangapro;

final class ReadableLayout {
 static int minimum(int sourceHeight,int pageShortSide){
  return Math.max(12,Math.max((int)Math.ceil(sourceHeight*.82),(int)Math.ceil(pageShortSide*.014)));
 }
 static int preferred(int sourceHeight,int pageShortSide){
  return Math.max(minimum(sourceHeight,pageShortSide),(int)Math.ceil(sourceHeight*1.45));
 }
 // White holes enclosed by erased glyphs are safe after the glyph is removed.
 // Do not join a hole to another balloon, a surviving contour or a blocked region.
 static boolean[] enclosedHoles(boolean[] candidate,boolean[] erased,int w,int h,int maxArea){
  if(w<=0||h<=0||(long)w*h!=candidate.length||candidate.length!=erased.length)throw new IllegalArgumentException("mask");
  boolean[] seen=new boolean[candidate.length],out=new boolean[candidate.length];int[] q=new int[candidate.length];
  for(int i=0;i<candidate.length;i++){
   if(!candidate[i]||erased[i]||seen[i])continue;
   int head=0,tail=1;boolean closed=true;q[0]=i;seen[i]=true;
   while(head<tail){int k=q[head++],x=k%w,y=k/w;
    if(x==0||y==0||x==w-1||y==h-1)closed=false;
    for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++){
     if(Math.abs(dx)+Math.abs(dy)!=1)continue;
     int xx=x+dx,yy=y+dy;if(xx<0||yy<0||xx>=w||yy>=h)continue;
     int j=yy*w+xx;if(erased[j])continue;
     if(!candidate[j]){closed=false;continue;}
     if(!seen[j]){seen[j]=true;q[tail++]=j;}
    }
   }
   if(closed&&tail<=maxArea)for(int j=0;j<tail;j++)out[q[j]]=true;
  }
  return out;
 }
}
