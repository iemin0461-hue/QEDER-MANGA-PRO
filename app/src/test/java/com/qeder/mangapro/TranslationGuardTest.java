package com.qeder.mangapro;
import org.junit.Test;
import static org.junit.Assert.*;
public class TranslationGuardTest {
 @Test public void contextualOcrCorrections(){assertEquals("I'LL NEVER FORGET THAT DAY",TranslationGuard.normalize("ILL NEVER PORGET THAT DAY"));assertEquals("I FEEL ILL",TranslationGuard.normalize("I FEEL ILL"));assertEquals("SELFISH",TranslationGuard.normalize("SELPISH"));}
 @Test public void fragments(){assertTrue(TranslationGuard.fragment("DO"));assertFalse(TranslationGuard.fragment("DO!"));assertTrue(TranslationGuard.dangling("YOU LACK DISCIPLINE. A"));assertFalse(TranslationGuard.dangling("I AM A STUDENT."));}
 @Test public void geometry(){assertTrue(TranslationGuard.near(new int[]{468,1077,523,1111},new int[]{448,1035,538,1071}));assertTrue(TranslationGuard.near(new int[]{345,1263,385,1286},new int[]{293,1291,439,1320}));assertFalse(TranslationGuard.near(new int[]{345,1263,385,1286},new int[]{977,1264,1089,1284}));}
 @Test public void mergeCoverage(){assertTrue(TranslationGuard.covers("WHAT TIME YOU THINK IT IS?!","DO","WHAT TIME DO YOU THINK IT IS?!"));assertTrue(TranslationGuard.covers("WHAT YOU NEED TO DO, MUTSUKI.","DO","DO WHAT YOU NEED TO DO, MUTSUKI."));assertFalse(TranslationGuard.covers("WHAT TIME YOU THINK IT IS?!","DO","WHAT DO YOU THINK?"));assertFalse(TranslationGuard.covers("NE","DO","DONE"));}
 @Test public void idioms(){assertEquals("O günü asla unutmayacağım.",TranslationGuard.phrase("I'LL NEVER FORGET THAT DAY"));assertEquals("Ailen meraktan ölüyordur!",TranslationGuard.phrase("YOUR PARENTS ARE PROBABLY WORRIED SICK!"));assertEquals("İç çeker",TranslationGuard.phrase("*sIGH*"));assertEquals("Hahaha!",TranslationGuard.phrase("HAHAHA"));}
 @Test public void badOutputNotAccepted(){assertFalse(TranslationGuard.reason("ILL NEVER PORGET THAT DAY","Hasta asla o gün porget").isEmpty());assertFalse(TranslationGuard.reason("YOUR PARENTS ARE PROBABLY WORRIED SICK!","Ailen muhtemelen hasta endişeli!").isEmpty());assertFalse(TranslationGuard.reason("DO","Yapmak").isEmpty());assertEquals("",TranslationGuard.reason("YES YOU, YABE","Evet sen, Yabe"));}
}
