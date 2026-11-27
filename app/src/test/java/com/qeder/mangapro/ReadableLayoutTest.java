package com.qeder.mangapro;
import org.junit.Test;
import static org.junit.Assert.*;
public class ReadableLayoutTest {
 @Test public void noTinyFontsOnMangaPage(){assertEquals(17,ReadableLayout.minimum(8,1152));assertEquals(17,ReadableLayout.minimum(20,1152));assertEquals(31,ReadableLayout.minimum(30,2160));}
 @Test public void preferredTracksSource(){assertEquals(29,ReadableLayout.preferred(20,1152));assertTrue(ReadableLayout.preferred(8,1152)>=ReadableLayout.minimum(8,1152));}
 @Test public void enclosedLetterHoleBecomesUsable(){boolean[] c=new boolean[49],e=new boolean[49];c[24]=true;e[17]=e[23]=e[25]=e[31]=true;assertTrue(ReadableLayout.enclosedHoles(c,e,7,7,9)[24]);e[25]=false;assertFalse(ReadableLayout.enclosedHoles(c,e,7,7,9)[24]);}
 @Test public void openOrOversizedHolesAreNotAccepted(){boolean[] c=new boolean[49],e=new boolean[49];c[0]=c[24]=true;e[1]=e[7]=e[17]=e[23]=e[25]=e[31]=true;assertFalse(ReadableLayout.enclosedHoles(c,e,7,7,9)[0]);assertFalse(ReadableLayout.enclosedHoles(c,e,7,7,0)[24]);}
}
