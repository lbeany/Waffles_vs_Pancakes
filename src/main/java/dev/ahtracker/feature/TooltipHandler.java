package dev.ahtracker.feature;

import java.util.Locale;

import dev.ahtracker.config.AhConfig;
import dev.ahtracker.data.PriceDatabase;
import dev.ahtracker.data.PriceStats;
import dev.ahtracker.parse.AhParser;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Adds "Avg: $X | Low: $Y | Seen: N times" to every item tooltip that has price history. */
public final class TooltipHandler {
    private TooltipHandler() {}

    public static void register() {
        ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
            AhConfig cfg = AhConfig.get();
            if (!cfg.tooltipEnabled || stack.isEmpty()) return;

            PriceDatabase db = PriceDatabase.get();
            String key = AhParser.itemKey(stack);
            PriceStats day = db.stats24h(key);
            PriceStats week = db.stats7d(key);
            if (day.isEmpty() && week.isEmpty()) return;

            PriceStats shown = day.isEmpty() ? week : day;
            String window = day.isEmpty() ? " (7d)" : "";
            lines.add(Component.literal("Avg: $" + AhParser.formatMoney(shown.average())
                    + " | Low: $" + AhParser.formatMoney(shown.lowest())
                    + " | Seen: " + shown.count() + " times" + window).withStyle(ChatFormatting.GOLD));

            // On an AH listing, say how this one compares to the median.
            if (AuctionScanner.isAuctionOpen() && !day.isEmpty() && day.median() > 0) {
                AhParser.Listing l = AhParser.parseListing(stack);
                if (l != null) {
                    double diff = (l.unitPrice() - day.median()) / day.median() * 100.0;
                    ChatFormatting color = diff <= -cfg.dealThresholdPercent ? ChatFormatting.GREEN
                            : diff >= cfg.overpricedThresholdPercent ? ChatFormatting.RED : ChatFormatting.GRAY;
                    lines.add(Component.literal(String.format(Locale.ROOT, "%s%.0f%% vs 24h median ($%s each)",
                            diff >= 0 ? "+" : "", diff, AhParser.formatMoney(day.median()))).withStyle(color));
                }
            }

            if (cfg.tooltipShowWeekOnShift) {
                if (Minecraft.getInstance().hasShiftDown() && !week.isEmpty()) {
                    lines.add(Component.literal("7d  Avg: $" + AhParser.formatMoney(week.average())
                            + " | Low: $" + AhParser.formatMoney(week.lowest())
                            + " | Median: $" + AhParser.formatMoney(week.median())
                            + " | Seen: " + week.count()).withStyle(ChatFormatting.YELLOW));
                } else if (!week.isEmpty()) {
                    lines.add(Component.literal("Hold Shift for 7-day stats").withStyle(ChatFormatting.DARK_GRAY));
                }
            }
        });
    }
}
