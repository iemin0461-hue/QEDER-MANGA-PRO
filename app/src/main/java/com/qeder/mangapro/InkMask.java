package com.qeder.mangapro;

import java.util.Arrays;

// Pure Java pixel mask. A stroke touching the edge of the allowed OCR footprint is never erased.
final class InkMask {
 static boolean[] select(int[] pixels,int w,int h,boolean[] core,boolean[] allowed){
  if(w<3||h<3||pixels.length!=w*h||core.length!=pixels.length||allowed.length!=pixels.length)return null;
  int n=pixels.length;
  boolean[] seen=new boolean[n],erase=new boolean[n];
  int[] queue=new int[n];
  int light=0,covered=0,removed=0;
  for(int i=0;i<n;i++)if(core[i]){covered++;if(Quality.lightBackground(pixels[i]))light++;}
  if(covered==0||light<covered*.36)return null;
  for(int start=0;start<n;start++){
   if(!core[start]||seen[start]||Quality.lightBackground(pixels[start]))continue;
   int head=0,tail=1;queue[0]=start;seen[start]=true;boolean safe=true;
   while(head<tail){
    int k=queue[head++],x=k%w,y=k/w;
    if(!allowed[k]||!Quality.neutral(pixels[k])||x==0||y==0||x==w-1||y==h-1)safe=false;
    for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++){
     if(dx==0&&dy==0)continue;
     int xx=x+dx,yy=y+dy;if(xx<0||xx>=w||yy<0||yy>=h)continue;
     int j=yy*w+xx;
     if(!seen[j]&&!Quality.lightBackground(pixels[j])){seen[j]=true;queue[tail++]=j;}
    }
   }
   // Never erase only part of a connected border or drawing.
   if(!safe||tail>covered*.35)return null;
   for(int j=0;j<tail;j++){erase[queue[j]]=true;removed++;}
  }
  return removed>=2?erase:null;
 }
 static boolean placementAt(int[] clean,int w,int h,int[] overlay,int ow,int oh,int left,int top){
  if(clean.length!=w*h||overlay.length!=ow*oh||left<0||top<0||left+ow>w||top+oh>h)return false;
  boolean any=false;
  for(int y=0;y<oh;y++)for(int x=0;x<ow;x++){
   if((overlay[y*ow+x]>>>24)==0)continue;
   any=true;int gx=left+x,gy=top+y;
   if(gx<2||gy<2||gx>=w-2||gy>=h-2)return false;
   int k=gy*w+gx;
   for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++)if(!Quality.lightBackground(clean[k+dy*w+dx]))return false;
  }
  return any;
 }
 static boolean placementSafe(int[] clean,int[] overlay,int[] original,int w,int h){
  if(clean.length!=w*h||overlay.length!=clean.length||original.length!=clean.length)return false;
  boolean any=false;
  for(int k=0;k<overlay.length;k++){
   if((overlay[k]>>>24)==0)continue;
   any=true;int x=k%w,y=k/w;
   if(x<2||y<2||x>=w-2||y>=h-2)return false;
   // Every painted pixel and its immediate safety margin must be bright.
   for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++){
    int j=k+dy*w+dx;
    if(!Quality.lightBackground(clean[j]))return false;
   }
  }
  return any;
 }
}
