package com.qeder.mangapro;
import org.junit.Test;
import static org.junit.Assert.*;
public class QualityTest {
 @Test public void highConfidenceAccepted(){assertTrue(Quality.acceptable(.95f,0,"Hello","Merhaba"));}
 @Test public void lowConfidencePreserved(){assertFalse(Quality.acceptable(.3f,0,"Hello","Merhaba"));}
 @Test public void tiltedPreserved(){assertFalse(Quality.acceptable(.99f,25,"Hello","Merhaba"));}
 @Test public void unchangedPreserved(){assertFalse(Quality.acceptable(.99f,0,"Hello","Hello"));}
 @Test public void replacementCharacterRejected(){assertFalse(Quality.acceptable(.99f,0,"Hello","Mer\uFFFDhaba"));}
 @Test public void whiteOpaqueOnly(){assertTrue(Quality.white(0xffffffff));assertFalse(Quality.white(0xffdedede));assertFalse(Quality.white(0x00ffffff));}
 @Test public void hugeAreaRejected(){assertFalse(Quality.safeArea(900,900,1_000_000));assertTrue(Quality.safeArea(100,60,1_000_000));}
 @Test public void invalidNumbersRejected(){assertFalse(Quality.acceptable(Float.NaN,0,"Hello","Merhaba"));} 
 @Test public void moderateConfidenceAccepted(){assertTrue(Quality.acceptable(.60f,8,"Hello","Merhaba"));}
 @Test public void uncertainConfidenceRejected(){assertFalse(Quality.acceptable(.49f,0,"Hello","Merhaba"));}
 @Test public void rotationStillRejected(){assertFalse(Quality.acceptable(.95f,13,"Hello","Merhaba"));}
 @Test public void acceptsLightGrayBalloon(){assertTrue(Quality.lightBackground(0xffe6e6e6));assertFalse(Quality.lightBackground(0xffc0c0c0));}
 @Test public void rejectsColoredAndTransparentBackground(){assertFalse(Quality.lightBackground(0xffffe0ff));assertFalse(Quality.lightBackground(0x00ffffff));}
}
