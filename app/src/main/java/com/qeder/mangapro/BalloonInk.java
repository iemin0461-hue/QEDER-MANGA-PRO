package com.qeder.mangapro;
final class BalloonInk {
 static boolean bright(int p){int r=(p>>>16)&255,g=(p>>>8)&255,b=p&255;return (p>>>24)==255&&Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b))<=22&&(r+g+b)/3>=225;}
 static boolean neutral(int p){int r=(p>>>16)&255,g=(p>>>8)&255,b=p&255;return (p>>>24)==255&&Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b))<=22;}
 static boolean[] select(int[] pixels,int[] labels,int id,int w,int h,boolean[] core,boolean[] allowed){
  int n=w*h;if(w<3||h<3||id<=0||pixels.length!=n||labels.length!=n||core.length!=n||allowed.length!=n)return null;
  boolean[] seen=new boolean[n],erase=new boolean[n];int[] q=new int[n];int total=0,removed=0;
  for(int k=0;k<n;k++)if(core[k]&&!bright(pixels[k]))total++;
  if(total<2)return null;
  for(int i=0;i<n;i++){
   if(!core[i]||seen[i]||bright(pixels[i]))continue;
   int head=0,tail=1,hit=0,own=0,adj=0;boolean safe=true;q[0]=i;seen[i]=true;
   while(head<tail){int k=q[head++],x=k%w,y=k/w;if(core[k])hit++;
    if(!allowed[k]||!neutral(pixels[k])||x==0||y==0||x==w-1||y==h-1)safe=false;
    for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++){
     if(dx==0&&dy==0)continue;int xx=x+dx,yy=y+dy;if(xx<0||xx>=w||yy<0||yy>=h)continue;int j=yy*w+xx;
     if(bright(pixels[j])){adj++;if(labels[j]==id)own++;}
     else if(!seen[j]){seen[j]=true;q[tail++]=j;}
    }
   }
   if(safe&&adj>0&&own>=adj*.55&&hit>=tail*.25){for(int j=0;j<tail;j++)erase[q[j]]=true;removed+=hit;}
  }
  if(removed<2||removed<total*.90)return null;
  boolean[] base=erase.clone();
  for(int k=0;k<n;k++)if(base[k]){int x=k%w,y=k/w;for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++){
   int xx=x+dx,yy=y+dy;if(xx<=0||xx>=w-1||yy<=0||yy>=h-1)continue;int j=yy*w+xx;
   if(allowed[j]&&labels[j]==id&&bright(pixels[j]))erase[j]=true;
  }}
  return erase;
 }
}
