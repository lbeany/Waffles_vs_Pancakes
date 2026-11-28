package dev.redstonefps.item;

import dev.redstonefps.config.RfConfig;
import dev.redstonefps.core.Feature;
import dev.redstonefps.core.Stats;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;

/**
 * Feature #6: item entity rendering (farms, hoppers, droppers).
 *
 * <p>Every dropped item is an entity that is extracted and drawn every frame, as up to five item
 * models each. Item farms and dropper/hopper contraptions can keep thousands around.
 *
 * <ul>
 *   <li><b>Hide all</b> (default on): item entities are not drawn at all. They are skipped before
 *       extraction, so neither extraction nor drawing is paid.</li>
 *   <li><b>Render distance:</b> items farther away are skipped the same way.</li>
 *   <li><b>Grouping:</b> identical items (same item and components) lying in the same small cell
 *       are drawn once, as a bigger stack with an "xN" label showing the total count.</li>
 *   <li><b>Cap:</b> at most {@code maxRendered} stacks/groups per frame, nearest first.</li>
 *   <li><b>No bobbing:</b> items are drawn still (no bob, no spin).</li>
 * </ul>
 * Rendering only: the item entities themselves (pickup, hoppers, despawn timers, merging) are
 * never touched, and nothing is sent to the server.
 */
public final class ItemEntityLimiter {
    /** Render state of each item entity extracted this frame -> its stack (for grouping). */
    private static final IdentityHashMap<ItemEntityRenderState, ItemStack> frameItems = new IdentityHashMap<>();
    private static final Long2ObjectOpenHashMap<IntArrayList> cells = new Long2ObjectOpenHashMap<>();
    private static int lastFrameRendered;

    private ItemEntityLimiter() {
    }

    /**
     * Before an item entity is extracted.
     *
     * @return false to skip it (hidden or too far)
     */
    public static boolean shouldExtract(ItemEntity item, double camX, double camY, double camZ) {
        if (!Feature.ITEM_RENDERING.active()) return true;
        RfConfig.Item cfg = RfConfig.get().item;
        if (cfg.hideAll) {
            Stats.inc(Stats.Counter.ITEMS_HIDDEN);
            return false;
        }
        double dx = item.getX() - camX, dy = item.getY() - camY, dz = item.getZ() - camZ;
        if (dx * dx + dy * dy + dz * dz > (double) cfg.renderDistance * cfg.renderDistance) {
            Stats.inc(Stats.Counter.ITEMS_CULLED_DISTANCE);
            return false;
        }
        return true;
    }

    /** An item entity was extracted into {@code state}. */
    public static void onExtracted(ItemEntity item, EntityRenderState state) {
        if (!(state instanceof ItemEntityRenderState itemState) || !Feature.ITEM_RENDERING.active()) return;
        RfConfig.Item cfg = RfConfig.get().item;
        if (cfg.disableBobbing) {
            // The item renderer derives bob height and spin angle from exactly these two values.
            itemState.bobOffset = 0f;
            itemState.ageInTicks = 0f;
        }
        if (cfg.groupItems || cfg.maxRendered > 0) frameItems.put(itemState, item.getItem());
    }

    /** After all entities were extracted: group identical items, then cap to the nearest N. */
    public static void afterExtraction(List<EntityRenderState> states, Vec3 camera) {
        try {
            if (Feature.ITEM_RENDERING.active() && !frameItems.isEmpty()) process(states);
            else lastFrameRendered = countItems(states);
        } finally {
            frameItems.clear();
        }
    }

    private static void process(List<EntityRenderState> states) {
        RfConfig.Item cfg = RfConfig.get().item;
        List<ItemEntityRenderState> items = new ArrayList<>();
        for (EntityRenderState s : states) {
            if (s instanceof ItemEntityRenderState is && frameItems.containsKey(is)) items.add(is);
        }
        IdentityHashMap<ItemEntityRenderState, Boolean> removed = new IdentityHashMap<>();

        // 1. Group identical items per cell. The first item of a group represents it.
        if (cfg.groupItems) {
            cells.clear();
            int[] totals = new int[items.size()];
            int[] members = new int[items.size()];
            double size = cfg.groupDistance;
            for (int i = 0; i < items.size(); i++) {
                ItemEntityRenderState s = items.get(i);
                ItemStack stack = frameItems.get(s);
                long cell = BlockPos.asLong(Mth.floor(s.x / size), Mth.floor(s.y / size), Mth.floor(s.z / size));
                IntArrayList reps = cells.computeIfAbsent(cell, k -> new IntArrayList(2));
                int match = -1;
                for (int r = 0; r < reps.size(); r++) {
                    if (ItemStack.isSameItemSameComponents(frameItems.get(items.get(reps.getInt(r))), stack)) {
                        match = reps.getInt(r);
                        break;
                    }
                }
                if (match < 0) {
                    reps.add(i);
                    totals[i] = stack.getCount();
                    members[i] = 1;
                } else {
                    totals[match] += stack.getCount();
                    members[match]++;
                    removed.put(s, Boolean.TRUE);
                    Stats.inc(Stats.Counter.ITEMS_GROUPED);
                }
            }
            for (int i = 0; i < items.size(); i++) {
                if (members[i] > 1) {
                    ItemEntityRenderState rep = items.get(i);
                    rep.count = totals[i]; // more item models in the drawn stack (vanilla caps it at 5)
                    if (cfg.showCountLabel) {
                        rep.nameTag = Component.literal("x" + totals[i]);
                        rep.nameTagAttachment = new Vec3(0, 0.75, 0);
                    }
                }
            }
        }

        // 2. Cap: keep the nearest maxRendered of what is left.
        int left = items.size() - removed.size();
        if (cfg.maxRendered > 0 && left > cfg.maxRendered) {
            double[] d = new double[left];
            int k = 0;
            for (ItemEntityRenderState s : items) if (!removed.containsKey(s)) d[k++] = s.distanceToCameraSq;
            Arrays.sort(d);
            double cut = d[cfg.maxRendered - 1];
            int kept = 0;
            for (ItemEntityRenderState s : items) {
                if (removed.containsKey(s)) continue;
                if (s.distanceToCameraSq < cut) kept++;
            }
            for (ItemEntityRenderState s : items) {
                if (removed.containsKey(s)) continue;
                boolean keep = s.distanceToCameraSq < cut || (s.distanceToCameraSq == cut && kept++ < cfg.maxRendered);
                if (!keep) {
                    removed.put(s, Boolean.TRUE);
                    Stats.inc(Stats.Counter.ITEMS_CULLED_LIMIT);
                }
            }
        }

        // 3. Remove merged/capped states from the frame, keeping everything else in order.
        if (!removed.isEmpty()) states.removeIf(s -> s instanceof ItemEntityRenderState is && removed.containsKey(is));
        lastFrameRendered = items.size() - removed.size();
        Stats.add(Stats.Counter.ITEMS_RENDERED, lastFrameRendered);
    }

    private static int countItems(List<EntityRenderState> states) {
        int n = 0;
        for (EntityRenderState s : states) if (s instanceof ItemEntityRenderState) n++;
        Stats.add(Stats.Counter.ITEMS_RENDERED, n);
        return n;
    }

    /** Item stacks/groups drawn in the last frame (for F3 and tests). */
    public static int lastFrameRendered() {
        return lastFrameRendered;
    }
}
