package com.qeder.mangapro;
import org.junit.Test;
import static org.junit.Assert.*;
public class DialogueTest {
 @Test public void joinBrokenWord(){assertEquals("HAHA! SERIOUSLY?",Dialogue.join("HAHA! SERIO-","USLY?"));}
 @Test public void normalization(){assertEquals("YOU IDIOT!",Dialogue.normalize("YOU DIOT!"));assertEquals("SERIOUSLY?",Dialogue.normalize("SERIO- USLY?"));}
 @Test public void shortDialogue(){assertEquals("Of ya!",Dialogue.shortTranslation("JEEZ..."));assertEquals("Ne?",Dialogue.shortTranslation("WHAT?"));assertNull(Dialogue.shortTranslation("What is it?"));}
 @Test public void residualWordsRejected(){assertTrue(Dialogue.suspicious("YOU IDIOT!","Siz Diot!"));assertTrue(Dialogue.suspicious("HAHA! SERIO-","Haha"));assertFalse(Dialogue.suspicious("WHAT?","Ne?"));}
 @Test public void columnsSeparated(){assertTrue(Dialogue.sameColumn(10,50,15,45));assertFalse(Dialogue.sameColumn(10,50,55,95));}
 @Test public void smallerFontsAlwaysReachable(){int[] s=Dialogue.sizes(42);assertEquals(42,s[0]);assertEquals(8,s[s.length-1]);assertEquals(35,s.length);}
}
