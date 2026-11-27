package com.qeder.mangapro;
import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;
public class InkMaskTest {
 static int[] white(int n){int[] p=new int[n];Arrays.fill(p,0xffffffff);return p;}
 static boolean[] box(int w,int h,int l,int t,int r,int b){boolean[] m=new boolean[w*h];for(int y=t;y<b;y++)for(int x=l;x<r;x++)m[y*w+x]=true;return m;}
 @Test public void isolatedLettersErasedButOtherDrawingPreserved(){
  int[] p=white(100);p[44]=p[45]=0xff000000;p[88]=0xff000000;
  boolean[] m=InkMask.select(p,10,10,box(10,10,3,3,7,7),box(10,10,2,2,8,8));
  assertNotNull(m);assertTrue(m[44]);assertTrue(m[45]);assertFalse(m[88]);
 }
 @Test public void connectedBorderRejected(){
  int[] p=white(100);for(int x=0;x<=5;x++)p[40+x]=0xff000000;
  assertNull(InkMask.select(p,10,10,box(10,10,3,3,7,7),box(10,10,2,2,8,8)));
 }
 @Test public void glyphCanFitDespiteDarkRectangleCorner(){
  int[] p=white(100),overlay=new int[100];p[22]=0xff000000;overlay[55]=0xff000000;
  assertTrue(InkMask.placementSafe(p,overlay,p,10,10));
  p[54]=0xff000000;assertFalse(InkMask.placementSafe(p,overlay,p,10,10));
 }
 @Test public void coloredStrokeRejected(){
  int[] p=white(100);p[44]=0xffff0000;p[45]=0xff000000;
  assertNull(InkMask.select(p,10,10,box(10,10,3,3,7,7),box(10,10,2,2,8,8)));
 }
 @Test public void emptyOverlayRejected(){int[] p=white(100);assertFalse(InkMask.placementSafe(p,new int[100],p,10,10));}
}
