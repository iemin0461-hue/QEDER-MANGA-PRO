package com.qeder.mangapro;
import java.util.Arrays;
final class WordHeight {
 static int estimate(int[][] polygons,int fallback){
  int[] heights=new int[polygons.length];int n=0;
  for(int[] p:polygons){if(p==null||p.length!=8)continue;
   double h=(Math.hypot((double)p[4]-p[2],(double)p[5]-p[3])+Math.hypot((double)p[6]-p[0],(double)p[7]-p[1]))/2;
   if(h>=5&&h<=240)heights[n++]=(int)Math.round(h);
  }
  if(n==0)return Math.max(8,fallback);
  Arrays.sort(heights,0,n);return Math.max(8,heights[n/2]);
 }
}
