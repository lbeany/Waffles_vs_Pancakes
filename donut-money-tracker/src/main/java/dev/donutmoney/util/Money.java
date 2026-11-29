package dev.donutmoney.util;

import java.util.Locale;
import java.util.OptionalDouble;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parsing and formatting of money amounts such as "1.5M", "$2,300,000" or "750k". */
public final class Money {
    private Money() {}

    private static final Pattern AMOUNT = Pattern.compile(
            "(?i)^\\s*\\$?\\s*([0-9][0-9,]*(?:\\.[0-9]+)?|\\.[0-9]+)\\s*([kmbt])?\\s*\\.?\\s*$");

    /** Index i is the small-caps form of 'a'+i (x has no small-caps glyph, so plain x is used). */
    private static final String SMALL_CAPS = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘꞯʀꜱᴛᴜᴠᴡxʏᴢ";

    /** Parses "1.5M" -> 1500000, "1,234" -> 1234, "$2b" -> 2e9. Empty if not a positive amount. */
    public static OptionalDouble parse(String text) {
        if (text == null) return OptionalDouble.empty();
        Matcher m = AMOUNT.matcher(normalize(text));
        if (!m.matches()) return OptionalDouble.empty();
        try {
            double v = Double.parseDouble(m.group(1).replace(",", ""));
            v *= multiplier(m.group(2));
            return v >= 0 && Double.isFinite(v) ? OptionalDouble.of(v) : OptionalDouble.empty();
        } catch (NumberFormatException e) {
            return OptionalDouble.empty();
        }
    }

    /**
     * How exactly a displayed amount is known. "1.23M" is only accurate to 10,000, so a
     * scoreboard showing "1.23M" agrees with a tracked balance of 1,234,567. Returns 1 for
     * full numbers like "1,234,567".
     */
    public static double precision(String text) {
        Matcher m = AMOUNT.matcher(normalize(text));
        if (!m.matches()) return 1;
        String num = m.group(1);
        int dot = num.indexOf('.');
        int decimals = dot < 0 ? 0 : num.length() - dot - 1;
        return Math.pow(10, -decimals) * multiplier(m.group(2));
    }

    private static double multiplier(String suffix) {
        if (suffix == null || suffix.isEmpty()) return 1;
        return switch (Character.toLowerCase(suffix.charAt(0))) {
            case 'k' -> 1e3;
            case 'm' -> 1e6;
            case 'b' -> 1e9;
            case 't' -> 1e12;
            default -> 1;
        };
    }

    /** 1500 -> "1.5K", 32400000 -> "32.4M", 999 -> "999". */
    public static String format(double v) {
        double a = Math.abs(v);
        String sign = v < 0 ? "-" : "";
        if (a >= 1e12) return sign + trim(a / 1e12) + "T";
        if (a >= 1e9) return sign + trim(a / 1e9) + "B";
        if (a >= 1e6) return sign + trim(a / 1e6) + "M";
        if (a >= 1e3) return sign + trim(a / 1e3) + "K";
        return sign + trim(a);
    }

    /** Like {@link #format} but always with a sign: "+1.5K" / "-200". */
    public static String formatSigned(double v) {
        return (v >= 0 ? "+" : "-") + format(Math.abs(v));
    }

    /** Full number with thousands separators: 1500000 -> "1,500,000". */
    public static String formatFull(double v) {
        if (v == Math.rint(v)) return String.format(Locale.ROOT, "%,d", (long) v);
        return String.format(Locale.ROOT, "%,.2f", v);
    }

    private static String trim(double v) {
        String s = String.format(Locale.ROOT, v >= 100 ? "%.1f" : "%.2f", v);
        if (s.contains(".")) s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        return s;
    }

    /** Strips § formatting codes, maps small-caps / full-width letters to ASCII, collapses spaces. */
    public static String normalize(String s) {
        if (s == null) return "";
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '§' && i + 1 < s.length()) { // formatting code
                i++;
                continue;
            }
            int idx = SMALL_CAPS.indexOf(c);
            if (idx >= 0) {
                out.append((char) ('a' + idx));
            } else if (c >= '！' && c <= '～') { // full-width ASCII
                out.append((char) (c - 0xFEE0));
            } else if (Character.isWhitespace(c) || c == ' ') {
                out.append(' ');
            } else {
                out.append(c);
            }
        }
        return out.toString().replaceAll(" +", " ").trim();
    }
}
