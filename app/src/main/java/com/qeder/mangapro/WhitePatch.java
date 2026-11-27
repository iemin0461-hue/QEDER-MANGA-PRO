package com.qeder.mangapro;
final class WhitePatch {
 static boolean[] select(int[] p,int w,int h,int[][] lines,boolean[] blocked){
  if(w<5||h<5||p.length!=w*h||blocked.length!=p.length||lines.length==0)return null;
  boolean[] mask=new boolean[p.length];int ink=0;
  for(int[] box:lines){
   if(box.length!=4||box[0]>=box[2]||box[1]>=box[3])return null;
   boolean found=false;
   for(int pad:new int[]{2,4,6}){
    int l=box[0]-pad,t=box[1]-pad,r=box[2]+pad,b=box[3]+pad;
    if(l<1||t<1||r>=w||b>=h)continue;
    boolean ok=true;int light=0,dark=0,min=255,max=0;
    for(int y=t;y<b&&ok;y++)for(int x=l;x<r;x++){
     int k=y*w+x,v=p[k],red=(v>>>16)&255,g=(v>>>8)&255,blue=v&255;
     int gray=(red+g+blue)/3;
     if(blocked[k]||(v>>>24)!=255||Math.max(red,Math.max(g,blue))-Math.min(red,Math.min(g,blue))>22){ok=false;break;}
     boolean rim=x==l||y==t||x==r-1||y==b-1;
     if(rim){if(gray<240){ok=false;break;}min=Math.min(min,gray);max=Math.max(max,gray);}
     if(gray>=225)light++;else dark++;
    }
    if(!ok||max-min>15||light<(r-l)*(b-t)*.55||dark==0)continue;
    for(int y=t+1;y<b-1;y++)for(int x=l+1;x<r-1;x++)mask[y*w+x]=true;
    ink+=dark;found=true;break;
   }
   if(!found)return null;
  }
  return ink>=2?mask:null;
 }
}
