package com.qeder.mangapro;
import org.junit.Test;
import static org.junit.Assert.*;
public class BalloonRulesTest {
 @Test public void closedBalloonAccepted(){assertTrue(BalloonRules.acceptComponent(false,700,1000,10000,25,40));}
 @Test public void pageExteriorRejected(){assertFalse(BalloonRules.acceptComponent(true,700,1000,10000,25,40));}
 @Test public void largeOrSparseRejected(){assertFalse(BalloonRules.acceptComponent(false,7000,8000,10000,80,100));assertFalse(BalloonRules.acceptComponent(false,100,1000,10000,25,40));}
 @Test public void ambiguousBalloonRejected(){assertFalse(BalloonRules.agrees(6,10));assertTrue(BalloonRules.agrees(7,10));assertFalse(BalloonRules.agrees(3,3));}
 @Test public void integralImageDetectsUnsafePixels(){int[] s={0,0,0,0,0,0,0,1,0,1,1,2,0,1,1,2};assertEquals(0,BalloonRules.unsafeCount(s,4,1,1,2,3));assertEquals(2,BalloonRules.unsafeCount(s,4,0,0,3,3));}
}
