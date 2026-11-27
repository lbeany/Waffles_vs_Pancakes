package dev.ahtracker.data;

/**
 * One observed AH listing, as written to prices.json.
 *
 * @param key       item key from {@link dev.ahtracker.parse.AhParser#itemKey}
 * @param name      visible item name
 * @param quantity  stack size of the listing
 * @param price     total listing price
 * @param seller    seller name if the lore showed one, otherwise ""
 * @param timestamp epoch milliseconds when it was seen
 */
public record PriceEntry(String key, String name, int quantity, double price, String seller, long timestamp) {
    public double unitPrice() {
        return price / Math.max(1, quantity);
    }
}
