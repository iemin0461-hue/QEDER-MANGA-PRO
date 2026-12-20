package com.qeder.baloncuk;

import org.junit.Test;

/** CI'da çekirdek testlerini (balon algılama, dil seçimi, metin, efekt, sözlük, dilimleme) çalıştırır. */
public class CoreTest {
    @Test
    public void coreSelfTest() {
        CoreSelfTest.runAll();
    }
}
