package com.qeder.mangapro;
import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;
public class WordGeometryTest {
 @Test public void rotatedWordHeightNotBoundingBox(){assertEquals(43,WordHeight.estimate(new int[][]{{556,67,631,122,605,156,530,101}},89));assertEquals(43,WordHeight.estimate(new int[][]{{491,68,521,162,480,175,450,81}},71));}
 @Test public void invalidPolygonsFallBack(){assertEquals(21,WordHeight.estimate(new int[][]{null,new int[]{1,2}},21));}
 @Test public void isolatedGlyphAndProtectedNeighbor(){
  int w=40,h=40;int[] p=new int[w*h];Arrays.fill(p,-1);boolean[] core=new boolean[w*h],allowed=new boolean[w*h],blocked=new boolean[w*h];
  for(int y=8;y<32;y++)for(int x=8;x<32;x++)allowed[y*w+x]=true;
  for(int y=12;y<28;y++)for(int x=12;x<28;x++)core[y*w+x]=true;
  p[820]=p[821]=0xff000000;p[822]=0xffeeeeee;
  boolean[] m=StrokeRecovery.select(p,w,h,core,allowed,blocked,8);assertNotNull(m);assertTrue(m[820]);assertTrue(m[822]);assertFalse(m[400]);
  blocked[821]=true;assertNull(StrokeRecovery.select(p,w,h,core,allowed,blocked,8));blocked[821]=false;
  for(int x=0;x<40;x++)p[480+x]=0xff000000;assertNull(StrokeRecovery.select(p,w,h,core,allowed,blocked,8));
 }
 @Test public void shortPronoun(){assertEquals("Sen!",Dialogue.shortTranslation("YOU!"));}
}
