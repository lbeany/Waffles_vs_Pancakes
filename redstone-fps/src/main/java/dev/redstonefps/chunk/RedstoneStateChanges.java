package dev.redstonefps.chunk;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.Set;

/**
 * Decides whether a client-side block change is a "redstone signal" change that is safe to
 * throttle.
 *
 * <p>A change qualifies when the block stays the same and <em>only</em> signal-style properties
 * differ: {@code power} (dust, daylight detector, target, sculk...), {@code powered} (repeater,
 * comparator, observer, lever, button, rail, note block...), {@code lit} (redstone torch, lamp),
 * {@code triggered} (dropper/dispenser), {@code enabled} (hopper) and {@code locked} (repeater).
 *
 * <p>Anything else (a block placed or broken, a wire changing shape, a door opening, a piston
 * extending, a player rotating a repeater) is never throttled: those go straight to vanilla.
 */
public final class RedstoneStateChanges {
    private static final Set<Property<?>> SIGNAL_PROPERTIES = Set.of(
            BlockStateProperties.POWER,
            BlockStateProperties.POWERED,
            BlockStateProperties.LIT,
            BlockStateProperties.TRIGGERED,
            BlockStateProperties.ENABLED,
            BlockStateProperties.LOCKED
    );

    private RedstoneStateChanges() {
    }

    public static boolean isSignalOnlyChange(BlockState oldState, BlockState newState) {
        if (oldState == newState) return false; // nothing changed visually; leave vanilla alone
        if (oldState.getBlock() != newState.getBlock()) return false;
        boolean sawSignalChange = false;
        for (Property<?> p : oldState.getProperties()) {
            if (!oldState.getValue(p).equals(newState.getValue(p))) {
                if (!SIGNAL_PROPERTIES.contains(p)) return false;
                sawSignalChange = true;
            }
        }
        return sawSignalChange;
    }
}
