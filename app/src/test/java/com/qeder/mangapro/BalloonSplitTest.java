package com.qeder.mangapro;
import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;
public class BalloonSplitTest {
 @Test public void smallAdjacentCornerAllowedButNotOppositeEdges(){
  assertTrue(BalloonSplit.corner(5,38616,67151,1920000,181,371));
  assertFalse(BalloonSplit.corner(3,38616,67151,1920000,181,371));
  assertFalse(BalloonSplit.corner(5,80000,200000,1920000,400,500));
 }
 @Test public void mixedLineHasTwoIndependentOwners(){
  int[] l=new int[120];for(int y=0;y<6;y++)for(int x=0;x<20;x++)l[y*20+x]=x<8?1:x>11?2:-1;
  boolean[] valid={false,true,true};assertEquals(2,BalloonSplit.competing(l,20,6,valid).length);
  int[] o=BalloonSplit.owners(l,20,6,1,2);assertEquals(1,o[8]);assertEquals(2,o[11]);
  assertEquals(0,BalloonSplit.competing(l,20,6,new boolean[]{false,true,false}).length);
  Arrays.fill(l,1);assertEquals(0,BalloonSplit.competing(l,20,6,valid).length);
 }
 @Test public void framePreprocessingDoesNotChangeSource(){
  int[] p=new int[100];Arrays.fill(p,-1);for(int y=0;y<10;y++)p[y*10+1]=0xff000000;p[55]=p[56]=0xff000000;
  int[] o=OcrFrame.clear(p,10,10);assertEquals(-1,o[51]);assertEquals(0xff000000,o[55]);assertEquals(0xff000000,p[51]);
  assertTrue(OcrFrame.oneEdit("JAH!","AH!"));assertFalse(OcrFrame.oneEdit("JAH!","OH NO!"));assertFalse(OcrFrame.oneEdit("","AH"));
 }
}
