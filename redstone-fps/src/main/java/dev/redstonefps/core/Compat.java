package dev.redstonefps.core;

import net.fabricmc.loader.api.FabricLoader;

/**
 * Detection of renderer mods. Features that would conflict with a renderer check these flags and
 * either pick a compatible hook or switch themselves off with a log line.
 *
 * <p>Currently implemented features are compatible with both: #1 hooks upstream of Sodium's
 * chunk renderer (see {@code chunk.ChunkRebuildThrottle}), #2 hooks the client light engine and
 * {@code ClientChunkCache}, which Sodium does not modify, and #4 only touches particle spawning.
 */
public final class Compat {
    public static final boolean SODIUM = FabricLoader.getInstance().isModLoaded("sodium");
    public static final boolean IRIS = FabricLoader.getInstance().isModLoaded("iris");

    private Compat() {
    }

    public static void logEnvironment() {
        Log.LOGGER.info("[Redstone FPS] Renderer: {}{}",
                SODIUM ? "Sodium" : "vanilla",
                IRIS ? " + Iris" : "");
    }
}
