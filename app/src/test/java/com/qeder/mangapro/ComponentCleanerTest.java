package com.qeder.mangapro;
import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;
public class ComponentCleanerTest {
 static int[] page(){int[] p=new int[900];Arrays.fill(p,-1);return p;}
 static boolean[] area(int l,int t,int r,int b){boolean[] m=new boolean[900];for(int y=t;y<b;y++)for(int x=l;x<r;x++)m[y*30+x]=true;return m;}
 @Test public void isolatedInkAndFaintHalo(){int[] p=page();p[465]=p[466]=0xff000000;p[467]=0xffeeeeee;boolean[] m=ComponentCleaner.select(p,30,30,area(12,12,19,19),area(10,10,21,21),new boolean[900],8);assertNotNull(m);assertTrue(m[465]);assertTrue(m[467]);assertFalse(m[400]);}
 @Test public void blockedInkRejected(){int[] p=page();p[465]=p[466]=0xff000000;boolean[] b=new boolean[900];b[466]=true;assertNull(ComponentCleaner.select(p,30,30,area(12,12,19,19),area(10,10,21,21),b,8));}
 @Test public void attachedOutlineRejected(){int[] p=page();for(int x=0;x<20;x++)p[450+x]=0xff000000;assertNull(ComponentCleaner.select(p,30,30,area(12,12,19,19),area(10,10,21,21),new boolean[900],8));}
 @Test public void residualOcr(){assertTrue(Dialogue.residualText("Y"));assertTrue(Dialogue.residualText("..."));assertTrue(Dialogue.residualText("漢"));assertFalse(Dialogue.residualText(" \n"));}
 @Test public void sharedExclamation(){assertTrue(Quality.acceptable(.8f,0,"HEY!","Hey!"));assertFalse(Quality.acceptable(.8f,0,"HELLO","Hello"));}
}
