package dev.redstonefps.debug;

import dev.redstonefps.RedstoneFpsClient;
import dev.redstonefps.chunk.ChunkRebuildThrottle;
import dev.redstonefps.config.RfConfig;
import dev.redstonefps.core.Feature;
import dev.redstonefps.core.Log;
import dev.redstonefps.core.Stats;
import dev.redstonefps.core.Stats.Counter;
import dev.redstonefps.item.ItemEntityLimiter;
import dev.redstonefps.light.LightUpdateBatcher;
import dev.redstonefps.piston.MovingBlockLimiter;
import dev.redstonefps.tnt.TntLimiter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.debug.DebugEntryCategory;
import net.minecraft.client.gui.components.debug.DebugScreenDisplayer;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.gui.components.debug.DebugScreenEntry;
import net.minecraft.client.gui.components.debug.DebugScreenEntryStatus;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.ArrayList;
import java.util.List;

/**
 * The "Redstone FPS" section of the F3 screen.
 *
 * <p>Uses vanilla's debug entry registry (26.x), so it also appears in the F3 "Debug Options"
 * screen where it can be pinned or hidden like any vanilla entry. The config option
 * {@code debugOverlay} switches it between "shown in F3" and "never".
 */
public final class RedstoneFpsDebugEntry implements DebugScreenEntry {
    public static final Identifier ID = Identifier.fromNamespaceAndPath(RedstoneFpsClient.MOD_ID, "stats");
    private static final Identifier GROUP = ID;
    /** Last value of {@code debugOverlay} we pushed into vanilla's entry list; null = not yet. */
    private static Boolean appliedVisibility;

    public static void register() {
        try {
            DebugScreenEntries.register(ID, new RedstoneFpsDebugEntry());
        } catch (Throwable t) {
            Log.LOGGER.warn("[Redstone FPS] Could not register the F3 entry: {}", t.toString());
        }
    }

    /** Keep vanilla's per-entry status in sync with our config toggle (checked once per tick). */
    public static void syncVisibility(Minecraft mc) {
        boolean want = RfConfig.get().debugOverlay;
        if (appliedVisibility != null && appliedVisibility == want) return;
        try {
            if (mc.debugEntries == null) return;
            mc.debugEntries.setStatus(ID, want ? DebugScreenEntryStatus.IN_OVERLAY : DebugScreenEntryStatus.NEVER);
            appliedVisibility = want;
        } catch (Throwable t) {
            appliedVisibility = want; // do not retry every tick
            Log.LOGGER.warn("[Redstone FPS] Could not toggle the F3 entry: {}", t.toString());
        }
    }

    @Override
    public void display(DebugScreenDisplayer displayer, Level serverOrClientLevel, LevelChunk clientChunk, LevelChunk serverChunk) {
        List<String> lines = new ArrayList<>();
        boolean on = RfConfig.get().enabled;
        lines.add("Redstone FPS: " + (on ? "ON" : "OFF (A/B)"));

        lines.add(String.format("Section rebuilds/s: %d (%d dirty marks)",
                Stats.perSecond(Counter.SECTION_REBUILDS),
                Stats.perSecond(Counter.SECTION_DIRTY_TOTAL)));
        lines.add(String.format("Redstone sections/s: %d now, %d throttled, %d released, %d pending",
                Stats.perSecond(Counter.REDSTONE_REBUILD_IMMEDIATE),
                Stats.perSecond(Counter.REDSTONE_REBUILD_THROTTLED),
                Stats.perSecond(Counter.REDSTONE_REBUILD_FLUSHED),
                ChunkRebuildThrottle.pendingCount()));
        lines.add(String.format("Light sources/s: %d toggles -> %d checks (%d now, %d released) | %d batched, %d pending",
                Stats.perSecond(Counter.LIGHT_SOURCE_TOGGLES),
                Stats.perSecond(Counter.LIGHT_CHECK_IMMEDIATE) + Stats.perSecond(Counter.LIGHT_CHECK_RELEASED),
                Stats.perSecond(Counter.LIGHT_CHECK_IMMEDIATE),
                Stats.perSecond(Counter.LIGHT_CHECK_RELEASED),
                Stats.perSecond(Counter.LIGHT_CHECK_BATCHED),
                Stats.perSecond(Counter.LIGHT_CHECK_RELEASED),
                LightUpdateBatcher.pendingCount()));
        lines.add(String.format("Light section changes/s: %d (%d rebuilds throttled)",
                Stats.perSecond(Counter.LIGHT_SECTION_CHANGED),
                Stats.perSecond(Counter.LIGHT_REBUILD_THROTTLED)));
        lines.add(String.format("Moving block draws/s: %d drawn (%d last frame), %d culled far, %d culled over limit, %d snapped",
                Stats.perSecond(Counter.MOVING_RENDERED),
                MovingBlockLimiter.lastFrameRendered(),
                Stats.perSecond(Counter.MOVING_CULLED_DISTANCE),
                Stats.perSecond(Counter.MOVING_CULLED_LIMIT),
                Stats.perSecond(Counter.MOVING_SNAPPED)));
        lines.add(String.format("Toggle sounds/s: %d requested, %d muted (rate), %d muted (cap) | toggle particles/s: %d shown, %d suppressed",
                Stats.perSecond(Counter.TOGGLE_SOUNDS),
                Stats.perSecond(Counter.TOGGLE_SOUNDS_RATE_LIMITED),
                Stats.perSecond(Counter.TOGGLE_SOUNDS_CAPPED),
                Stats.perSecond(Counter.TOGGLE_PARTICLES_SHOWN),
                Stats.perSecond(Counter.TOGGLE_PARTICLES_SUPPRESSED)));
        lines.add(String.format("Item entities/s: %d drawn (%d last frame), %d hidden, %d grouped, %d culled far, %d over limit",
                Stats.perSecond(Counter.ITEMS_RENDERED),
                ItemEntityLimiter.lastFrameRendered(),
                Stats.perSecond(Counter.ITEMS_HIDDEN),
                Stats.perSecond(Counter.ITEMS_GROUPED),
                Stats.perSecond(Counter.ITEMS_CULLED_DISTANCE),
                Stats.perSecond(Counter.ITEMS_CULLED_LIMIT)));
        lines.add(String.format("Explosion particles/s: %d shown, %d suppressed | TNT drawn %d (%d culled/s) | falling blocks drawn %d (%d culled/s)",
                Stats.perSecond(Counter.EXPLOSION_PARTICLES_SHOWN),
                Stats.perSecond(Counter.EXPLOSION_PARTICLES_SUPPRESSED),
                TntLimiter.lastFrameTnt(),
                Stats.perSecond(Counter.TNT_CULLED),
                TntLimiter.lastFrameFalling(),
                Stats.perSecond(Counter.FALLING_CULLED)));
        lines.add(String.format("Dust particles/s: %d shown, %d suppressed",
                Stats.perSecond(Counter.DUST_SPAWNED),
                Stats.perSecond(Counter.DUST_SUPPRESSED)));

        for (Feature f : Feature.values()) {
            if (!f.healthy()) lines.add("! " + f.displayName + " disabled (mixin failed, see log)");
        }
        displayer.addToGroup(GROUP, lines);
    }

    @Override
    public boolean isAllowed(boolean reducedDebugInfo) {
        return true; // only client-side counters, no world info that reduced-debug-info hides
    }

    @Override
    public DebugEntryCategory category() {
        return DebugEntryCategory.RENDERER;
    }
}
