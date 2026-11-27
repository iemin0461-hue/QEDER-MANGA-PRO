package com.qeder.mangapro;
import java.util.*;
final class BalloonSplit {
 static boolean corner(int edges,int pixels,long area,int page,int w,int h){
  return Integer.bitCount(edges)==2&&(edges&3)!=0&&(edges&12)!=0&&area>0&&area<=page/12&&pixels>=40&&pixels<=area&&pixels>=area*.48&&w>=18&&h>=18;
 }
 static int[] competing(int[] labels,int w,int h,boolean[] valid){
  if(w<8||h<5||(long)w*h!=labels.length||w<h*1.5)return new int[0];
  Map<Integer,int[]> counts=new HashMap<>();int total=0;
  for(int k=0;k<labels.length;k++){int id=labels[k];if(id<=0)continue;total++;if(id>=valid.length||!valid[id])continue;int[] c=counts.computeIfAbsent(id,z->new int[2]);c[0]++;c[1]+=k%w;}
  List<Map.Entry<Integer,int[]>> ranked=new ArrayList<>(counts.entrySet());ranked.sort((a,b)->Integer.compare(b.getValue()[0],a.getValue()[0]));
  if(ranked.size()<2||total==0)return new int[0];
  int[] a=ranked.get(0).getValue(),b=ranked.get(1).getValue();
  if(a[0]<total*.20||b[0]<total*.20||a[0]+b[0]<total*.80||Math.abs((double)a[1]/a[0]-(double)b[1]/b[0])<w*.22)return new int[0];
  return new int[]{ranked.get(0).getKey(),ranked.get(1).getKey()};
 }
 static int[] owners(int[] labels,int w,int h,int a,int b){
  if(w<=0||h<=0||(long)w*h!=labels.length||a<=0||b<=0||a==b)throw new IllegalArgumentException("labels");
  int[] out=new int[labels.length],q=new int[labels.length];int head=0,tail=0;
  for(int k=0;k<labels.length;k++)if(labels[k]==a||labels[k]==b){out[k]=labels[k];q[tail++]=k;}
  while(head<tail){int k=q[head++],x=k%w,y=k/w,id=out[k];
   if(x>0&&out[k-1]==0){out[k-1]=id;q[tail++]=k-1;}
   if(x+1<w&&out[k+1]==0){out[k+1]=id;q[tail++]=k+1;}
   if(y>0&&out[k-w]==0){out[k-w]=id;q[tail++]=k-w;}
   if(y+1<h&&out[k+w]==0){out[k+w]=id;q[tail++]=k+w;}
  }
  return out;
 }
}
