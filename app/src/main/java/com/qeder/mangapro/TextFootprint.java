package com.qeder.mangapro;

final class TextFootprint {
 // Coordinates are page pixels, not preview pixels.
 static boolean raster(boolean[] dst,int w,int h,int ox,int oy,int[] poly){
  if(w<=0||h<=0||(long)w*h!=dst.length||poly==null||poly.length!=8)return false;
  int l=Integer.MAX_VALUE,t=l,r=Integer.MIN_VALUE,b=r;
  for(int i=0;i<8;i+=2){l=Math.min(l,poly[i]);r=Math.max(r,poly[i]);t=Math.min(t,poly[i+1]);b=Math.max(b,poly[i+1]);}
  l=Math.max(0,l-ox);r=Math.min(w,r-ox+1);t=Math.max(0,t-oy);b=Math.min(h,b-oy+1);
  boolean hit=false;
  for(int y=t;y<b;y++)for(int x=l;x<r;x++){
   double px=x+ox+.5,py=y+oy+.5;boolean inside=false;
   for(int i=0,j=6;i<8;j=i,i+=2){
    double ax=poly[i],ay=poly[i+1],bx=poly[j],by=poly[j+1];
    if((ay>py)!=(by>py)&&px<(bx-ax)*(py-ay)/(by-ay)+ax)inside=!inside;
   }
   if(inside){dst[y*w+x]=true;hit=true;}
  }
  return hit;
 }
 static boolean[] grow(boolean[] src,int w,int h,int radius){
  if(w<=0||h<=0||(long)w*h!=src.length||radius<0||radius>20)throw new IllegalArgumentException("mask");
  boolean[] xpass=new boolean[src.length],out=new boolean[src.length];
  for(int y=0;y<h;y++){
   int count=0;for(int x=0;x<Math.min(w,radius+1);x++)if(src[y*w+x])count++;
   for(int x=0;x<w;x++){
    xpass[y*w+x]=count>0;
    int leave=x-radius,enter=x+radius+1;
    if(leave>=0&&src[y*w+leave])count--;if(enter<w&&src[y*w+enter])count++;
   }
  }
  for(int x=0;x<w;x++){
   int count=0;for(int y=0;y<Math.min(h,radius+1);y++)if(xpass[y*w+x])count++;
   for(int y=0;y<h;y++){
    out[y*w+x]=count>0;
    int leave=y-radius,enter=y+radius+1;
    if(leave>=0&&xpass[leave*w+x])count--;if(enter<h&&xpass[enter*w+x])count++;
   }
  }
  return out;
 }
}
