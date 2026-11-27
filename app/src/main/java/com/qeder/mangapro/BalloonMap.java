package com.qeder.mangapro;

import android.graphics.Bitmap;
import android.graphics.Rect;
import java.util.*;

final class BalloonMap {
 final int width,height,step;
 final int[] labels;
 final ArrayList<Rect> boxes=new ArrayList<>();
 final ArrayList<Boolean> valid=new ArrayList<>();
 BalloonMap(Bitmap src){
  step=Math.max(1,(Math.max(src.getWidth(),src.getHeight())+1799)/1800);
  width=(src.getWidth()+step-1)/step;height=(src.getHeight()+step-1)/step;
  int n=width*height;labels=new int[n];int[] queue=new int[n];
  int[] row=new int[src.getWidth()];
  for(int y=0;y<height;y++){
   src.getPixels(row,0,row.length,0,Math.min(src.getHeight()-1,y*step),row.length,1);
   for(int x=0;x<width;x++)if(!Quality.lightBackground(row[Math.min(row.length-1,x*step)]))labels[y*width+x]=-1;
  }
  boxes.add(new Rect());valid.add(false);
  for(int i=0;i<n;i++){
   if(labels[i]!=0)continue;
   int id=boxes.size(),head=0,tail=0,minX=width,minY=height,maxX=0,maxY=0;boolean edge=false;int edgeMask=0;
   queue[tail++]=i;labels[i]=id;
   while(head<tail){
    int k=queue[head++],x=k%width,y=k/width;
    minX=Math.min(minX,x);minY=Math.min(minY,y);maxX=Math.max(maxX,x);maxY=Math.max(maxY,y);
    if(x==0){edge=true;edgeMask|=1;}if(x==width-1){edge=true;edgeMask|=2;}if(y==0){edge=true;edgeMask|=4;}if(y==height-1){edge=true;edgeMask|=8;}
    if(x>0&&labels[k-1]==0){labels[k-1]=id;queue[tail++]=k-1;}
    if(x+1<width&&labels[k+1]==0){labels[k+1]=id;queue[tail++]=k+1;}
    if(y>0&&labels[k-width]==0){labels[k-width]=id;queue[tail++]=k-width;}
    if(y+1<height&&labels[k+width]==0){labels[k+width]=id;queue[tail++]=k+width;}
   }
   Rect b=new Rect(minX*step,minY*step,Math.min(src.getWidth(),(maxX+1)*step),Math.min(src.getHeight(),(maxY+1)*step));
   boxes.add(b);
   long area=(long)(maxX-minX+1)*(maxY-minY+1);
   valid.add(BalloonRules.acceptComponent(edge,tail,area,n,b.width(),b.height())||BalloonRules.acceptClipped(edgeMask,tail,area,n,b.width(),b.height())||BalloonSplit.corner(edgeMask,tail,area,n,b.width(),b.height()));
  }
 }
 int at(int x,int y){if(x<0||y<0||x/step>=width||y/step>=height)return -1;return labels[(y/step)*width+x/step];}
 boolean good(int id){return id>0&&id<valid.size()&&valid.get(id);}
 int identify(Rect r){
  HashMap<Integer,Integer> votes=new HashMap<>();int total=0;
  for(int y=Math.max(0,r.top);y<r.bottom;y+=step)for(int x=Math.max(0,r.left);x<r.right;x+=step){
   int id=at(x,y);if(id<=0)continue;total++;
   if(good(id))votes.put(id,votes.getOrDefault(id,0)+1);
  }
  int best=0,count=0;for(Map.Entry<Integer,Integer> e:votes.entrySet())if(e.getValue()>count){best=e.getKey();count=e.getValue();}
  if(best==0||!BalloonRules.agrees(count,total))return 0;
  Rect b=boxes.get(best);
  int tolerance=Math.max(step,Math.min(6,Math.min(r.width(),r.height())/5));
  if(r.left<b.left-tolerance||r.top<b.top-tolerance||r.right>b.right+tolerance||r.bottom>b.bottom+tolerance)return 0;
  return best;
 }
}
