package com.qeder.mangapro;
final class OcrFrame {
 static int[] clear(int[] pixels,int w,int h){
  if(w<3||h<3||(long)w*h!=pixels.length)throw new IllegalArgumentException("crop");
  int[] out=pixels.clone(),q=new int[pixels.length];boolean[] seen=new boolean[pixels.length];int head=0,tail=0;
  for(int k=0;k<pixels.length;k++){int x=k%w,y=k/w;if((x==0||y==0||x==w-1||y==h-1)&&dark(pixels[k])){seen[k]=true;q[tail++]=k;}}
  while(head<tail){int k=q[head++],x=k%w,y=k/w;out[k]=0xffffffff;
   for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++){if(dx==0&&dy==0)continue;int xx=x+dx,yy=y+dy;if(xx<0||yy<0||xx>=w||yy>=h)continue;int j=yy*w+xx;if(!seen[j]&&dark(pixels[j])){seen[j]=true;q[tail++]=j;}}
  }
  for(int k=0;k<out.length;k++)out[k]=dark(out[k])?0xff000000:0xffffffff;
  return out;
 }
 private static boolean dark(int p){return (((p>>>16)&255)+((p>>>8)&255)+(p&255))/3<125;}
 static String key(String s){return s.toUpperCase(java.util.Locale.ROOT).replaceAll("[^A-Z0-9]","");}
 static boolean oneEdit(String a,String b){
  a=key(a);b=key(b);if(a.isEmpty()||b.isEmpty()||Math.abs(a.length()-b.length())>1)return false;
  int i=0,j=0,edits=0;while(i<a.length()&&j<b.length()){if(a.charAt(i)==b.charAt(j)){i++;j++;continue;}if(++edits>1)return false;if(a.length()>=b.length())i++;if(b.length()>=a.length())j++;}
  return edits+(a.length()-i)+(b.length()-j)<=1;
 }
}
