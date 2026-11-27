package com.qeder.mangapro;
import org.junit.Test;
import static org.junit.Assert.*;
public class TextFootprintTest {
 @Test public void rotatedPolygonExcludesCorners(){boolean[] m=new boolean[100];assertTrue(TextFootprint.raster(m,10,10,0,0,new int[]{2,4,5,1,8,4,5,7}));assertTrue(m[44]);assertFalse(m[12]);assertFalse(m[78]);}
 @Test public void pageOffsetAndClipping(){boolean[] m=new boolean[25];assertTrue(TextFootprint.raster(m,5,5,100,200,new int[]{98,198,103,198,103,203,98,203}));assertTrue(m[0]);assertTrue(m[12]);assertFalse(m[24]);}
 @Test public void dilationUsesBothAxes(){boolean[] m=new boolean[49];m[24]=true;boolean[] g=TextFootprint.grow(m,7,7,1);int n=0;for(boolean x:g)if(x)n++;assertEquals(9,n);assertTrue(g[16]);assertFalse(g[8]);}
 @Test public void edgeDilationClips(){boolean[] m=new boolean[9];m[0]=true;boolean[] g=TextFootprint.grow(m,3,3,1);int n=0;for(boolean x:g)if(x)n++;assertEquals(4,n);assertFalse(g[8]);}
 @Test public void outsidePolygonRejected(){assertFalse(TextFootprint.raster(new boolean[9],3,3,0,0,new int[]{8,8,9,8,9,9,8,9}));}
}
