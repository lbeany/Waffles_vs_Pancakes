package dev.donutmoney.track;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import dev.donutmoney.config.ModConfig;
import dev.donutmoney.util.Money;

/**
 * Compiles the regex patterns from the config and matches text against them.
 * Pure Java (no Minecraft classes) so it can be unit-tested.
 */
public final class MessagePatterns {
    public enum Kind { SENT, RECEIVED, BALANCE, SCOREBOARD }

    /** A successful match. {@code player} is null for balance lines. */
    public record Match(Kind kind, String player, double amount, String amountText, String pattern) {}

    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;

    private static List<Pattern> sent = List.of();
    private static List<Pattern> received = List.of();
    private static List<Pattern> balance = List.of();
    private static List<Pattern> scoreboard = List.of();

    private MessagePatterns() {}

    /** Recompiles from the config. Invalid patterns are skipped (see {@link #validate}). */
    public static void reload() {
        ModConfig c = ModConfig.get();
        sent = compileAll(c.sentPatterns);
        received = compileAll(c.receivedPatterns);
        balance = compileAll(c.balancePatterns);
        scoreboard = compileAll(c.scoreboardPatterns);
    }

    public static void reload(List<String> s, List<String> r, List<String> b, List<String> sb) {
        sent = compileAll(s);
        received = compileAll(r);
        balance = compileAll(b);
        scoreboard = compileAll(sb);
    }

    private static List<Pattern> compileAll(List<String> src) {
        List<Pattern> out = new ArrayList<>();
        if (src == null) return out;
        for (String p : src) {
            if (p == null || p.isBlank()) continue;
            try {
                out.add(Pattern.compile(p, FLAGS));
            } catch (PatternSyntaxException ignored) {
                // shown in the settings screen
            }
        }
        return out;
    }

    /**
     * Checks a pattern typed in the settings screen. Returns null if it is fine, otherwise a short
     * error message.
     */
    public static String validate(String regex, boolean needsPlayer) {
        if (regex == null || regex.isBlank()) return null;
        try {
            Pattern.compile(regex, FLAGS);
        } catch (PatternSyntaxException e) {
            return "Invalid regex: " + e.getDescription();
        }
        if (!regex.contains("(?<amount>")) return "Missing (?<amount>...) group";
        if (needsPlayer && !regex.contains("(?<player>")) return "Missing (?<player>...) group";
        return null;
    }

    /** Matches a chat line against the sent, received and balance patterns (in that order). */
    public static Match matchChat(String raw) {
        String text = Money.normalize(raw);
        Match m = first(Kind.SENT, sent, text);
        if (m == null) m = first(Kind.RECEIVED, received, text);
        if (m == null) m = first(Kind.BALANCE, balance, text);
        return m;
    }

    /** Matches a scoreboard / tab list line against the scoreboard patterns. */
    public static Match matchScoreboard(String raw) {
        return first(Kind.SCOREBOARD, scoreboard, Money.normalize(raw));
    }

    /** For the "test pattern" box: tries every list, chat ones first. */
    public static Match matchAny(String raw) {
        Match m = matchChat(raw);
        return m != null ? m : matchScoreboard(raw);
    }

    private static Match first(Kind kind, List<Pattern> patterns, String text) {
        for (Pattern p : patterns) {
            Matcher m = p.matcher(text);
            if (!m.find()) continue;
            String amountText;
            String player = null;
            try {
                amountText = m.group("amount");
                if (kind == Kind.SENT || kind == Kind.RECEIVED) player = m.group("player");
            } catch (IllegalArgumentException missingGroup) {
                continue;
            }
            if (amountText == null) continue;
            if ((kind == Kind.SENT || kind == Kind.RECEIVED) && (player == null || player.isBlank())) continue;
            OptionalDouble amount = Money.parse(amountText);
            if (amount.isEmpty()) continue;
            return new Match(kind, player, amount.getAsDouble(), amountText.trim(), p.pattern());
        }
        return null;
    }
}
