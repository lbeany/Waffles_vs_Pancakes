package dev.ahtracker.parse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Run with ./gradlew test after changing any pattern in AhParser. */
class AhParserTest {
    private static double money(String s) {
        return AhParser.parseMoney(s).orElse(-1);
    }

    @Test
    void parsesSuffixes() {
        assertEquals(1_500, money("$1.5K"), 1e-6);
        assertEquals(2_300_000, money("$2.3M"), 1e-6);
        assertEquals(1_000_000_000, money("$1B"), 1e-6);
        assertEquals(1_234_567, money("1,234,567"), 1e-6);
        assertEquals(750, money("$750"), 1e-6);
        assertEquals(2_500, money("2.5k"), 1e-6);
    }

    @Test
    void normalizesSmallCapsAndFormatting() {
        assertEquals("price: $1.5k", AhParser.normalize("§6ᴘʀɪᴄᴇ: §a$1.5k"));
    }

    @Test
    void priceLinePattern() {
        var m = AhParser.PRICE_LINE.matcher(AhParser.normalize("ᴘʀɪᴄᴇ: $2.3M"));
        assertTrue(m.find());
        assertEquals(2_300_000, AhParser.parseMoney(m.group(1), m.group(2)).orElse(-1), 1e-6);
    }

    @Test
    void chatIncomeAndExpense() {
        assertEquals(1_200, AhParser.parseChatMoney("You sold Diamond x64 for $1.2K").orElse(0), 1e-6);
        assertEquals(5_000_000, AhParser.parseChatMoney("+$5M").orElse(0), 1e-6);
        assertEquals(-300, AhParser.parseChatMoney("You bought Iron Ingot for $300").orElse(0), 1e-6);
        assertEquals(-2_000, AhParser.parseChatMoney("-$2K").orElse(0), 1e-6);
        assertTrue(AhParser.parseChatMoney("Steve: hello there").isEmpty());
    }

    @Test
    void formatting() {
        assertEquals("1.5K", AhParser.formatMoney(1_500));
        assertEquals("2.3M", AhParser.formatMoney(2_300_000));
        assertEquals("1B", AhParser.formatMoney(1_000_000_000));
        assertEquals("999", AhParser.formatMoney(999));
    }
}
