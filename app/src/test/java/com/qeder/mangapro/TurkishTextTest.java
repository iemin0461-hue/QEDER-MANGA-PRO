package com.qeder.mangapro;
import org.junit.Test;
import static org.junit.Assert.*;
public class TurkishTextTest {
 @Test public void ocrSpelling(){assertEquals("I WENT TO APOLOGIZE TO HER",TurkishText.normalize("I WENT TO APPOLOGIZE TO HER"));}
 @Test public void idiomAndNegative(){assertEquals("Yok artık!",TurkishText.phrase("NO.. WAY..."));assertNull(TurkishText.phrase("NO WAY TO THE STATION"));}
 @Test public void commonPhrases(){assertEquals("Gönderenin adresi yok.",TurkishText.phrase("THERE'S NO RETURN ADDRESS)"));assertEquals("Sana bir mektup geldi.",TurkishText.phrase("A LETTER CAME FOR YOu."));assertEquals("Ondan özür dilemeye gittim.",TurkishText.phrase("I WENT TO APOLOGIZE TO HER"));assertEquals("Hazır mısın?",TurkishText.phrase("READY?"));assertNull(TurkishText.phrase("READY"));}
 @Test public void punctuation(){assertEquals("Lütfen dur",TurkishText.polish("(Lütfen dur"));assertEquals("Adres yok",TurkishText.polish("Adres yok)"));assertEquals("(Not)",TurkishText.polish("(Not)"));assertEquals("Hayır…",TurkishText.polish("Hayır ..."));}
 @Test public void literalGuard(){assertTrue(TurkishText.literalIdiom("NO.. WAY...","Hayır .. Yol ..."));assertTrue(TurkishText.literalIdiom("MY SPIRITS WERE DASHED","Ruhlarım kesildi"));assertFalse(TurkishText.literalIdiom("THE ROAD IS LONG","Yol uzun"));}
}
