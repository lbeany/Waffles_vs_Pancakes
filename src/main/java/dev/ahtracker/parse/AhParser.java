package dev.ahtracker.parse;

import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

/**
 * ALL text parsing for AH Tracker lives in this one class.
 *
 * If Donut SMP changes the wording of its auction house or chat messages, this is
 * the only file you should need to edit. Every pattern is applied to text that has
 * already been through {@link #normalize(String)}: formatting codes stripped,
 * "small caps" letters (ᴘʀɪᴄᴇ) turned into plain ASCII, and whitespace collapsed.
 * Matching is case-insensitive.
 */
public final class AhParser {
    private AhParser() {}

    // ---------------------------------------------------------------------
    // 1) Which screens count as the auction house?
    //    Matched against the chest GUI title, e.g. "Auction House (Page 2)", "AH - Page 1".
    // ---------------------------------------------------------------------
    public static final Pattern AH_TITLE = Pattern.compile(
            "(?i)(auction|\\bah\\b|\\bauctions?\\b)");

    /** Titles that look like the AH but are NOT listing pages (your own listings, confirm dialogs...). */
    public static final Pattern AH_TITLE_EXCLUDE = Pattern.compile(
            "(?i)(confirm|your (auctions|listings)|my (auctions|listings)|sell item|collect)");

    // ---------------------------------------------------------------------
    // 2) Listing lore lines.
    //    A money amount: optional "$", digits with optional "," grouping and decimals,
    //    then an optional K/M/B/T suffix.  Examples: "$1.5K", "$2.3M", "$1B", "1,250,000"
    // ---------------------------------------------------------------------
    public static final String MONEY = "\\$?\\s*([0-9][0-9,]*(?:\\.[0-9]+)?)\\s*([kmbt])?\\b";

    /** Primary price line, e.g. "Price: $1.5K", "Buy it now: $2.3M", "Cost $1B". */
    public static final Pattern PRICE_LINE = Pattern.compile(
            "(?i)\\b(?:price|cost|buy(?:\\s*it\\s*now)?|bin)\\b\\s*[:»>\\-]?\\s*" + MONEY);

    /** Fallback: the first "$..." amount in any lore line (only used if no PRICE_LINE matched). */
    public static final Pattern PRICE_FALLBACK = Pattern.compile("(?i)\\$\\s*([0-9][0-9,]*(?:\\.[0-9]+)?)\\s*([kmbt])?\\b");

    /** Seller line, e.g. "Seller: Steve". Used only to de-duplicate listings. */
    public static final Pattern SELLER_LINE = Pattern.compile("(?i)(?:seller|sold by|owner)\\s*[:»>\\-]?\\s*([A-Za-z0-9_]{1,16})");

    /** Optional explicit quantity line, e.g. "Amount: 64". Otherwise the stack size is used. */
    public static final Pattern QUANTITY_LINE = Pattern.compile("(?i)(?:amount|quantity|qty)\\s*[:»>\\-]?\\s*x?([0-9][0-9,]*)");

    // ---------------------------------------------------------------------
    // 3) Chat messages for the earnings HUD. Group 1 = number, group 2 = optional suffix.
    //    INCOME patterns add to the session total, EXPENSE patterns subtract from it.
    // ---------------------------------------------------------------------
    public static final List<Pattern> CHAT_INCOME = List.of(
            Pattern.compile("(?i)you sold .+? for " + MONEY),
            Pattern.compile("(?i)^\\s*\\+\\s*" + MONEY),                       // "+$1.2K"
            Pattern.compile("(?i)(?:sold|purchased) your .+? for " + MONEY),  // "Steve purchased your Diamond for $5K"
            Pattern.compile("(?i)you received " + MONEY)
    );
    public static final List<Pattern> CHAT_EXPENSE = List.of(
            Pattern.compile("(?i)you (?:bought|purchased) .+? for " + MONEY),
            Pattern.compile("(?i)^\\s*-\\s*" + MONEY)                          // "-$1.2K"
    );

    // ---------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------

    /** Strip § codes, map small-caps / full-width letters to ASCII, collapse whitespace. */
    public static String normalize(String s) {
        if (s == null) return "";
        String stripped = ChatFormatting.stripFormatting(s);
        if (stripped == null) stripped = s;
        StringBuilder out = new StringBuilder(stripped.length());
        for (int i = 0; i < stripped.length(); i++) {
            char c = stripped.charAt(i);
            int idx = SMALL_CAPS.indexOf(c);
            if (idx >= 0) {
                out.append((char) ('a' + idx));
            } else if (c >= '！' && c <= '～') { // full-width ASCII
                out.append((char) (c - 0xFEE0));
            } else if (c == ' ') {
                out.append(' ');
            } else {
                out.append(c);
            }
        }
        return out.toString().replaceAll("\\s+", " ").trim();
    }

    /** Index i is the small-caps form of 'a'+i (x has no small-caps glyph, so plain x is used). */
    private static final String SMALL_CAPS = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘꞯʀꜱᴛᴜᴠᴡxʏᴢ";

    /** "1.5K" -> 1500, "2.3M" -> 2300000, "1,234" -> 1234. Returns empty if unparseable. */
    public static OptionalDouble parseMoney(String number, String suffix) {
        if (number == null) return OptionalDouble.empty();
        try {
            double v = Double.parseDouble(number.replace(",", ""));
            if (suffix != null && !suffix.isEmpty()) {
                switch (Character.toLowerCase(suffix.charAt(0))) {
                    case 'k' -> v *= 1_000d;
                    case 'm' -> v *= 1_000_000d;
                    case 'b' -> v *= 1_000_000_000d;
                    case 't' -> v *= 1_000_000_000_000d;
                    default -> { }
                }
            }
            return v > 0 && Double.isFinite(v) ? OptionalDouble.of(v) : OptionalDouble.empty();
        } catch (NumberFormatException e) {
            return OptionalDouble.empty();
        }
    }

    /** Parse a single free-form money string like "$1.5K" (used by the calculator input boxes). */
    public static OptionalDouble parseMoney(String text) {
        Matcher m = Pattern.compile("(?i)^\\s*" + MONEY + "\\s*$").matcher(normalize(text));
        return m.find() ? parseMoney(m.group(1), m.group(2)) : OptionalDouble.empty();
    }

    /** 1500 -> "1.5K", 2300000 -> "2.3M". */
    public static String formatMoney(double v) {
        double a = Math.abs(v);
        String sign = v < 0 ? "-" : "";
        if (a >= 1e12) return sign + trim(a / 1e12) + "T";
        if (a >= 1e9) return sign + trim(a / 1e9) + "B";
        if (a >= 1e6) return sign + trim(a / 1e6) + "M";
        if (a >= 1e3) return sign + trim(a / 1e3) + "K";
        return sign + trim(a);
    }

    private static String trim(double v) {
        String s = String.format(Locale.ROOT, v >= 100 ? "%.0f" : "%.2f", v);
        if (s.contains(".")) s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        return s;
    }

    /** True if a chest GUI title looks like an auction-house listing page. */
    public static boolean isAuctionTitle(Component title) {
        String t = normalize(title.getString());
        return AH_TITLE.matcher(t).find() && !AH_TITLE_EXCLUDE.matcher(t).find();
    }

    /**
     * Stable key used to group prices for "the same item": registry id + visible name,
     * e.g. "minecraft:diamond_sword|Sharp Sword". Works the same in the AH and in your inventory.
     */
    public static String itemKey(ItemStack stack) {
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        return id + "|" + displayName(stack);
    }

    public static String displayName(ItemStack stack) {
        return normalize(stack.getHoverName().getString());
    }

    /** Lore lines of a stack, already normalized. */
    public static List<String> loreLines(ItemStack stack) {
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore == null) return List.of();
        return lore.lines().stream().map(c -> normalize(c.getString())).toList();
    }

    /** A listing parsed from an AH slot. {@code price} is the total price for the whole stack. */
    public record Listing(String key, String name, int quantity, double price, String seller) {
        public double unitPrice() {
            return price / Math.max(1, quantity);
        }
    }

    /** Parse an AH slot. Returns null if the item has no recognizable price in its lore. */
    public static Listing parseListing(ItemStack stack) {
        if (stack.isEmpty()) return null;
        List<String> lines = loreLines(stack);
        if (lines.isEmpty()) return null;

        Double price = null;
        for (String line : lines) {
            Matcher m = PRICE_LINE.matcher(line);
            if (m.find()) {
                OptionalDouble v = parseMoney(m.group(1), m.group(2));
                if (v.isPresent()) { price = v.getAsDouble(); break; }
            }
        }
        if (price == null) {
            for (String line : lines) {
                Matcher m = PRICE_FALLBACK.matcher(line);
                if (m.find()) {
                    OptionalDouble v = parseMoney(m.group(1), m.group(2));
                    if (v.isPresent()) { price = v.getAsDouble(); break; }
                }
            }
        }
        if (price == null) return null;

        String seller = "";
        int quantity = stack.getCount();
        for (String line : lines) {
            Matcher s = SELLER_LINE.matcher(line);
            if (seller.isEmpty() && s.find()) seller = s.group(1);
            Matcher q = QUANTITY_LINE.matcher(line);
            if (q.find()) {
                try { quantity = Math.max(1, Integer.parseInt(q.group(1).replace(",", ""))); } catch (NumberFormatException ignored) { }
            }
        }
        return new Listing(itemKey(stack), displayName(stack), quantity, price, seller);
    }

    /**
     * Parse a chat line. Returns +amount for income, -amount for expenses, or empty if
     * the line is not a money message.
     */
    public static OptionalDouble parseChatMoney(String raw) {
        String line = normalize(raw);
        for (Pattern p : CHAT_EXPENSE) {
            Matcher m = p.matcher(line);
            if (m.find()) {
                OptionalDouble v = parseMoney(m.group(1), m.group(2));
                if (v.isPresent()) return OptionalDouble.of(-v.getAsDouble());
            }
        }
        for (Pattern p : CHAT_INCOME) {
            Matcher m = p.matcher(line);
            if (m.find()) {
                OptionalDouble v = parseMoney(m.group(1), m.group(2));
                if (v.isPresent()) return v;
            }
        }
        return OptionalDouble.empty();
    }
}
