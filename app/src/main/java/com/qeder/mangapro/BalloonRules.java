package com.qeder.mangapro;
final class BalloonRules {
 static boolean acceptComponent(boolean edge,int pixels,long area,int page,int width,int height){
  return !edge&&pixels>=40&&area>0&&area<=page/7&&pixels<=area&&pixels>=area*.32&&width>=18&&height>=18;
 }
 static boolean acceptClipped(int edges,int pixels,long area,int page,int width,int height){
  return Integer.bitCount(edges)==1&&pixels>=40&&area>0&&area<=page/7&&pixels<=area&&pixels>=area*.42&&width>=18&&height>=18;
 }
 static boolean agrees(int count,int total){return total>0&&count>=Math.max(4,total*.65)&&count<=total;}
 static int unsafeCount(int[] sum,int stride,int l,int t,int r,int b){
  return sum[b*stride+r]-sum[t*stride+r]-sum[b*stride+l]+sum[t*stride+l];
 }
}
