package com.qeder.mangapro;
import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;
public class CleanAuditTest {
 @Test public void unchangedIsNotClean(){int[] p={0xff000000,0xff000000};assertFalse(CleanAudit.verified(p,p,new boolean[]{true,true}));}
 @Test public void oneRemainingPixelFails(){int[] p={0xff000000,0xff000000},c={-1,0xff000000};assertEquals(1,CleanAudit.residual(p,c,new boolean[]{true,true}));}
 @Test public void twoRemovedPixelsPass(){int[] p={0xff000000,0xff000000},c={-1,-1};assertTrue(CleanAudit.verified(p,c,new boolean[]{true,true}));}
 @Test public void emptyFootprintFails(){int[] p={-1,-1};assertFalse(CleanAudit.verified(p,p,new boolean[]{true,true}));}
 @Test public void whitePatchProtectsBorder(){
  int[] p=new int[400];Arrays.fill(p,-1);p[189]=p[190]=0xff000000;boolean[] blocked=new boolean[400];
  int[][] b={{8,8,12,12}};boolean[] m=WhitePatch.select(p,20,20,b,blocked);assertNotNull(m);assertTrue(m[189]);assertFalse(m[50]);
  blocked[190]=true;assertNull(WhitePatch.select(p,20,20,b,blocked));blocked[190]=false;
  for(int x=0;x<20;x++)p[180+x]=0xff000000;assertNull(WhitePatch.select(p,20,20,b,blocked));
 }
}
