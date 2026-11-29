package dev.donutmoney.track;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.donutmoney.config.ModConfig.Defaults;
import dev.donutmoney.track.MessagePatterns.Kind;
import dev.donutmoney.track.MessagePatterns.Match;

class MessagePatternsTest {
    @BeforeAll
    static void load() {
        MessagePatterns.reload(Defaults.SENT, Defaults.RECEIVED, Defaults.BALANCE, Defaults.SCOREBOARD);
    }

    private static void expect(String line, Kind kind, String player, double amount) {
        Match m = MessagePatterns.matchChat(line);
        assertNotNull(m, "no match for: " + line);
        assertEquals(kind, m.kind(), line);
        assertEquals(player, m.player(), line);
        assertEquals(amount, m.amount(), 1e-6, line);
    }

    @Test
    void sent() {
        expect("You paid Steve $1.5M.", Kind.SENT, "Steve", 1_500_000);
        expect("You paid .BedrockGuy $250k", Kind.SENT, ".BedrockGuy", 250_000);
        expect("ʏᴏᴜ ᴘᴀɪᴅ Notch $1,000", Kind.SENT, "Notch", 1_000);
        expect("You sent $2B to Alex", Kind.SENT, "Alex", 2_000_000_000d);
        expect("You paid Steve $1,000 today", Kind.SENT, "Steve", 1_000); // "t" of "today" is not a suffix
    }

    @Test
    void received() {
        expect("Steve paid you $1.5M.", Kind.RECEIVED, "Steve", 1_500_000);
        expect("You received $500 from Alex_99", Kind.RECEIVED, "Alex_99", 500);
        expect("Notch has sent you $3.2K", Kind.RECEIVED, "Notch", 3_200);
    }

    @Test
    void balance() {
        expect("Balance: $12.34M", Kind.BALANCE, null, 12_340_000);
        expect("Your balance is $1,234,567", Kind.BALANCE, null, 1_234_567);
        expect("You have $5.5B", Kind.BALANCE, null, 5_500_000_000d);
        Match sb = MessagePatterns.matchScoreboard(" $ Money: 1.2M");
        assertNotNull(sb);
        assertEquals(1_200_000, sb.amount(), 1e-6);
    }

    @Test
    void ignoresPlayerChatAndOthers() {
        // Someone typing a fake payment in chat: the line starts with their name/rank.
        assertNull(MessagePatterns.matchChat("[VIP] Griefer: Steve paid you $1B"));
        assertNull(MessagePatterns.matchChat("<Griefer> You paid Steve $1B"));
        assertNull(MessagePatterns.matchChat("Steve has $5M")); // /bal of someone else
        assertNull(MessagePatterns.matchChat("You have 3 homes"));
    }

    @Test
    void validation() {
        assertNull(MessagePatterns.validate(Defaults.SENT.get(0), true));
        assertNotNull(MessagePatterns.validate("^paid (", true));
        assertNotNull(MessagePatterns.validate("^paid (?<amount>\\d+)", true)); // no player group
        assertNull(MessagePatterns.validate("^bal (?<amount>\\d+)", false));
    }
}
