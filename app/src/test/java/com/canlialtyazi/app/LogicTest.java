package com.canlialtyazi.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Locale;
import org.junit.Before;
import org.junit.Test;

/**
 * Saf Java mantık testleri. GitHub derlemesinde her seferinde otomatik çalışır;
 * biri bozulursa APK üretilmez (regresyon koruması).
 * Telefon dili Türkçe olduğunda "I -> ı" hatası çıkmasın diye Türkçe yerel ayarla çalışır.
 */
public class LogicTest {

    @Before
    public void turkceTelefon() {
        Locale.setDefault(Locale.forLanguageTag("tr-TR"));
    }

    private static void eq(String name, Object got, Object want) {
        assertEquals(name, String.valueOf(want), String.valueOf(got));
    }

    private static void ok(String name, boolean cond) {
        assertTrue(name, cond);
    }

    @Test
    public void tumMantik() {


            // --- clean ---
            eq("clean1", TextUtil.clean("AND THAT'S HOW |\nENDED UP"), "AND THAT'S HOW I ENDED UP");
            eq("clean2", TextUtil.clean("  HER DAUGHTER , AND MY DAD ,  "), "HER DAUGHTER, AND MY DAD,");
            eq("clean3", TextUtil.clean("| WAS"), "I WAS");
            eq("clean4", TextUtil.clean("IT\u2019S OK"), "IT'S OK");
            eq("clean5", TextUtil.clean(null), "");

            // --- upper / sentence case (TR varsayılan dilde) ---
            ok("upper1", TextUtil.isMostlyUpper("SO MY DAD GOT A NEW JOB."));
            ok("upper2", !TextUtil.isMostlyUpper("So my dad got a new job."));
            eq("case1", TextUtil.sentenceCase("SO MY DAD GOT A NEW JOB. HE PACKED THE CAR", "en"),
                    "So my dad got a new job. He packed the car");
            eq("case2", TextUtil.sentenceCase("AND THAT'S HOW I ENDED UP", "en"), "And that's how I ended up");
            eq("case3", TextUtil.sentenceCase("I'M FINE. I THINK", "en"), "I'm fine. I think");
            eq("case4-noDotlessI", TextUtil.sentenceCase("THIS IS IT", "en"), "This is it");
            eq("case5-es", TextUtil.sentenceCase("HOLA. MI PADRE", "es"), "Hola. Mi padre");

            // --- similarity ---
            ok("sim-same", TextUtil.similarity("HE PACKED THE CAR", "HE PACKED THE CAR") == 1.0);
            ok("sim-ocrNoise", TextUtil.similarity("HE PACKED THE CAR TO THE ROOF", "HE PACKFD THE CAR TO THE R00F") > 0.85);
            ok("sim-diff", TextUtil.similarity("HE PACKED THE CAR", "AND THAT'S HOW I ENDED UP") < 0.5);
            ok("sim-empty", TextUtil.similarity("", "") == 1.0);

            // --- endsSentence ---
            ok("end1", TextUtil.endsSentence("SO MY DAD GOT A NEW JOB."));
            ok("end2", !TextUtil.endsSentence("HER DAUGHTER, AND MY DAD,"));
            ok("end3", TextUtil.endsSentence("WHAT?\""));
            ok("end4", !TextUtil.endsSentence("HE PACKED THE CAR TO THE ROOF"));

            // --- looksLikeText (arayüz yazılarını ele) ---
            ok("ui1", !TextUtil.looksLikeText("9.6K"));
            ok("ui2", !TextUtil.looksLikeText("0:05 / 1:37"));
            ok("ui3", TextUtil.looksLikeText("HE PACKED THE CAR"));
            ok("ui4", TextUtil.looksLikeText("OK"));

            // --- Assembler: cümle modu, ekran görüntülerindeki gerçek akış ---
            SubtitleAssembler s = new SubtitleAssembler(true, 3000);
            long t = 0;
            eq("as1", s.feed("SO MY DAD GOT A NEW JOB.", t), "SO MY DAD GOT A NEW JOB.");
            eq("as2-flicker", s.feed("SO MY DAD G0T A NEW JOB.", t += 700), null);
            eq("as3-newSentence", s.feed("HE PACKED THE CAR TO THE ROOF", t += 700), "HE PACKED THE CAR TO THE ROOF");
            eq("as4-continue", s.feed("AND THAT'S HOW I ENDED UP", t += 700),
                    "HE PACKED THE CAR TO THE ROOF AND THAT'S HOW I ENDED UP");
            eq("as5-blankShort", s.feed("", t += 700), null);
            eq("as6-sameAgain", s.feed("AND THAT'S HOW I ENDED UP", t += 700), null);
            eq("as7-grow", s.feed("AND THAT'S HOW I ENDED UP IN THE CAR WITH", t += 700),
                    "HE PACKED THE CAR TO THE ROOF AND THAT'S HOW I ENDED UP IN THE CAR WITH");
            eq("as8-partialIgnored", s.feed("AND THAT'S HOW", t += 700), null);
            eq("as9-ui", s.feed("9.6K", t += 100), null);
            eq("as10-clear", s.feed("", t += 3100), "");
            ok("as10b-empty", !s.hasText());
            eq("as11-after", s.feed("HER DAUGHTER, AND MY DAD,", t += 700), "HER DAUGHTER, AND MY DAD,");

            // Anlık mod: her parça ayrı
            SubtitleAssembler s2 = new SubtitleAssembler(false, 3000);
            s2.feed("HE PACKED THE CAR TO THE ROOF", 0);
            eq("inst1", s2.feed("AND THAT'S HOW I ENDED UP", 700), "AND THAT'S HOW I ENDED UP");

            // Kelime sınırı: 40 kelimeyi aşınca sıfırla
            SubtitleAssembler s3 = new SubtitleAssembler(true, 3000);
            long tt = 0;
            String last = null;
            for (int i = 0; i < 12; i++) last = s3.feed("WORD" + i + " ALPHA BETA GAMMA DELTA", tt += 700);
            ok("maxWords", TextUtil.wordCount(last) <= 40);

            // --- FrameDiff ---
            int w = 64, h = 16;
            byte[] img1 = new byte[w * h * 4];
            byte[] img2 = new byte[w * h * 4];
            byte[] img3 = new byte[w * h * 4];
            for (int i = 0; i < img1.length; i++) { img1[i] = 40; img2[i] = 41; img3[i] = 40; }
            // img3: bölgenin ortasında beyaz "yazı"
            for (int y = 5; y < 11; y++) for (int x = 10; x < 50; x++) {
                int p = (y * w + x) * 4; img3[p] = (byte) 255; img3[p + 1] = (byte) 255; img3[p + 2] = (byte) 255;
            }
            FrameDiff fd = new FrameDiff(32, 4);
            ok("fd-first", fd.changed(fd.signature(img1, w, h), 12));
            ok("fd-noise", !fd.changed(fd.signature(img2, w, h), 12));
            ok("fd-text", fd.changed(fd.signature(img3, w, h), 12));
            ok("fd-sameText", !fd.changed(fd.signature(img3, w, h), 12));
            ok("fd-textGone", fd.changed(fd.signature(img1, w, h), 12));
            // Siyah kare algılama (DRM / güvenli pencere engeli)
            byte[] black = new byte[w * h * 4];
            ok("black1", FrameDiff.isBlack(fd.signature(black, w, h)));
            ok("black2", !FrameDiff.isBlack(fd.signature(img1, w, h)));
            ok("black3", !FrameDiff.isBlack(fd.signature(img3, w, h)));
            eq("lum", FrameDiff.meanLuminance(fd.signature(img1, w, h)), 40);


            // --- LineJoiner: Hanimax ekranındaki gerçek düzen (1080 genişlik, bölge kırpılmış) ---
            java.util.List<LineJoiner.Item> L = new java.util.ArrayList<>();
            L.add(new LineJoiner.Item("TO THE ROOF", 380, 160, 230));      // 2. satır (önce eklendi)
            L.add(new LineJoiner.Item("HE PACKED THE CAR", 140, 80, 150));  // 1. satır
            L.add(new LineJoiner.Item("9.6K", 950, 30, 70));                // beğeni sayısı
            L.add(new LineJoiner.Item("Series", 940, 230, 262));            // küçük arayüz yazısı
            L.add(new LineJoiner.Item("0:03 / 1:37", 900, 300, 330));       // süre
            eq("join1", LineJoiner.join(L), "HE PACKED THE CAR TO THE ROOF");

            java.util.List<LineJoiner.Item> L2 = new java.util.ArrayList<>();
            L2.add(new LineJoiner.Item("DAD,", 700, 82, 150));               // aynı satır, sağ parça
            L2.add(new LineJoiner.Item("HER DAUGHTER, AND MY", 150, 80, 152));
            eq("join2-sameRow", LineJoiner.join(L2), "HER DAUGHTER, AND MY DAD,");
            eq("join3-empty", LineJoiner.join(new java.util.ArrayList<>()), "");

            // TimSort sözleşme ihlali olmamalı: 300 rastgele kutu
            java.util.Random rnd = new java.util.Random(7);
            java.util.List<LineJoiner.Item> L3 = new java.util.ArrayList<>();
            for (int i = 0; i < 300; i++) { int top = rnd.nextInt(400); L3.add(new LineJoiner.Item("WORD" + i, rnd.nextInt(1000), top, top + 40 + rnd.nextInt(30))); }
            boolean okSort = true;
            try { LineJoiner.join(L3); } catch (Exception ex) { okSort = false; }
            ok("join4-sortSafe", okSort);

        
    }
}
