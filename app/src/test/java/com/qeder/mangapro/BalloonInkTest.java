package com.qeder.mangapro;
import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;
public class BalloonInkTest {
 @Test public void acceptsSmallClippedBalloon(){assertTrue(BalloonRules.acceptClipped(1,700,1000,10000,25,40));assertFalse(BalloonRules.acceptClipped(3,700,1000,10000,25,40));assertFalse(BalloonRules.acceptClipped(1,7000,8000,10000,80,100));}
 @Test public void isolatedStrokeInsideKnownBalloon(){int[] p=new int[100],l=new int[100];boolean[] core=new boolean[100],allowed=new boolean[100];Arrays.fill(p,0xffffffff);Arrays.fill(l,2);Arrays.fill(allowed,true);p[44]=p[45]=0xff000000;l[44]=l[45]=-1;core[44]=core[45]=true;boolean[] m=BalloonInk.select(p,l,2,10,10,core,allowed);assertNotNull(m);assertTrue(m[44]);assertTrue(m[45]);assertFalse(m[0]);}
 @Test public void otherBalloonRejected(){int[] p=new int[100],l=new int[100];boolean[] core=new boolean[100],allowed=new boolean[100];Arrays.fill(p,0xffffffff);Arrays.fill(l,3);Arrays.fill(allowed,true);p[44]=p[45]=0xff000000;core[44]=core[45]=true;assertNull(BalloonInk.select(p,l,2,10,10,core,allowed));}
 @Test public void connectedEdgeRejected(){int[] p=new int[100],l=new int[100];boolean[] core=new boolean[100],allowed=new boolean[100];Arrays.fill(p,0xffffffff);Arrays.fill(l,2);Arrays.fill(allowed,true);for(int i=40;i<=45;i++)p[i]=0xff000000;core[44]=core[45]=true;assertNull(BalloonInk.select(p,l,2,10,10,core,allowed));}
}
