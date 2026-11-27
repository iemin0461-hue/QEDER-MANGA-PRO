package com.qeder.mangapro;
import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;
public class PlacementOffsetTest {
 @Test public void smallOverlayFits(){int[] p=new int[100];Arrays.fill(p,0xffffffff);int[] a={0,0,0,0xff000000};assertTrue(InkMask.placementAt(p,10,10,a,2,2,4,4));}
 @Test public void adjacentInkBlocks(){int[] p=new int[100];Arrays.fill(p,0xffffffff);p[54]=0xff000000;int[] a={0,0,0,0xff000000};assertFalse(InkMask.placementAt(p,10,10,a,2,2,4,4));}
 @Test public void outsideRejected(){int[] p=new int[100];Arrays.fill(p,0xffffffff);int[] a={0xff000000};assertFalse(InkMask.placementAt(p,10,10,a,1,1,0,0));assertFalse(InkMask.placementAt(p,10,10,a,1,1,10,5));}
}
