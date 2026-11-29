package dev.donutmoney.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MoneyTest {
    private static double p(String s) {
        return Money.parse(s).orElseThrow();
    }

    @Test
    void parsesSuffixesAndCommas() {
        assertEquals(1_500_000, p("1.5M"));
        assertEquals(1_500_000, p("$1.5m"));
        assertEquals(2_000_000_000d, p("2B"));
        assertEquals(750_000, p("750k"));
        assertEquals(1_234_567, p("1,234,567"));
        assertEquals(1_000, p("$1,000."));
        assertEquals(3_000_000_000_000d, p("3T"));
        assertEquals(2_500, p("2.5 K"));
    }

    @Test
    void rejectsGarbage() {
        assertTrue(Money.parse("abc").isEmpty());
        assertTrue(Money.parse("").isEmpty());
        assertTrue(Money.parse("1.5X").isEmpty());
    }

    @Test
    void formats() {
        assertEquals("32.4M", Money.format(32_400_000));
        assertEquals("50M", Money.format(50_000_000));
        assertEquals("1.5K", Money.format(1_500));
        assertEquals("999", Money.format(999));
        assertEquals("-2.25B", Money.format(-2_250_000_000d));
        assertEquals("+1K", Money.formatSigned(1000));
        assertEquals("1,500,000", Money.formatFull(1_500_000));
    }

    @Test
    void precision() {
        assertEquals(10_000, Money.precision("1.23M"), 1e-6);
        assertEquals(100_000, Money.precision("$1.2M"), 1e-6);
        assertEquals(1, Money.precision("1,234,567"), 1e-9);
        assertEquals(1_000_000, Money.precision("5M"), 1e-6);
    }

    @Test
    void normalizesSmallCapsAndColours() {
        assertEquals("you paid Steve $1k", Money.normalize("§aʏᴏᴜ ᴘᴀɪᴅ §fSteve §a$1ᴋ"));
    }
}
