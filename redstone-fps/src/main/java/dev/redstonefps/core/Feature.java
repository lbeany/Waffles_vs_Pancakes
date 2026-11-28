package dev.redstonefps.core;

import dev.redstonefps.config.RfConfig;

import java.util.function.Predicate;

/**
 * The independently switchable features of the mod.
 *
 * <p>A feature is <em>active</em> when all three hold:
 * <ol>
 *   <li>the master switch is on ({@code enabled} in the config, flipped by the A/B keybind),</li>
 *   <li>the feature's own config toggle is on,</li>
 *   <li>the feature is <em>healthy</em>: none of its mixins failed to apply. The mixin plugin
 *       ({@link RedstoneFpsMixinPlugin}) calls {@link #markBroken} if a target class or injection
 *       point is missing in this Minecraft build (or was taken over by another mod).</li>
 * </ol>
 *
 * <p>Each feature owns the mixins in {@code dev.redstonefps.mixin.<mixinPackage>}. That mapping is
 * how a failed mixin disables exactly one feature and nothing else.
 */
public enum Feature {
    /** #1 Chunk section rebuild throttling. */
    CHUNK_THROTTLE("chunk", "Chunk rebuild throttling", c -> c.chunk.enabled),
    /** #2 Light update batching. */
    LIGHT_BATCH("light", "Light update batching", c -> c.light.enabled),
    /** #3 Piston / moving block rendering. */
    MOVING_BLOCKS("piston", "Moving block rendering", c -> c.piston.enabled),
    /** #5 Rapid-toggle sound and particle spam. */
    TOGGLE_SPAM("sound", "Toggle sound/particle limits", c -> c.sound.enabled),
    /** #6 Item entity rendering. */
    ITEM_RENDERING("item", "Item entity rendering", c -> c.item.enabled),
    /** #7 TNT and slime contraptions. */
    TNT("tnt", "TNT / falling block limits", c -> c.tnt.enabled),
    /** #4 Redstone dust particles. */
    DUST_PARTICLES("particle", "Redstone dust particles", c -> c.dust.enabled),
    /** Measurement-only hooks used by the F3 entry; failure only hides a stat line. */
    DEBUG_STATS("debug", "Debug statistics", c -> true);

    public final String mixinPackage;
    public final String displayName;
    private final Predicate<RfConfig> configToggle;

    /** Set once at mixin-apply time; volatile because class loading can happen off-thread. */
    private volatile String brokenReason;

    Feature(String mixinPackage, String displayName, Predicate<RfConfig> configToggle) {
        this.mixinPackage = mixinPackage;
        this.displayName = displayName;
        this.configToggle = configToggle;
    }

    /** Hot path: called from mixin handlers, so keep it to a few field reads. */
    public boolean active() {
        RfConfig cfg = RfConfig.get();
        return brokenReason == null && cfg.enabled && configToggle.test(cfg);
    }

    public boolean healthy() {
        return brokenReason == null;
    }

    public String brokenReason() {
        return brokenReason;
    }

    /** Disable this feature for the rest of the session. Logs once. */
    public void markBroken(String reason) {
        if (brokenReason == null) {
            brokenReason = reason;
            Log.LOGGER.warn("[Redstone FPS] Feature '{}' disabled: {}", displayName, reason);
        }
    }

    /** Find the feature owning a mixin class, e.g. {@code dev.redstonefps.mixin.chunk.Foo} → CHUNK_THROTTLE. */
    public static Feature forMixin(String mixinClassName) {
        String prefix = "dev.redstonefps.mixin.";
        if (mixinClassName.startsWith(prefix)) {
            String rest = mixinClassName.substring(prefix.length());
            int dot = rest.indexOf('.');
            if (dot > 0) {
                String pkg = rest.substring(0, dot);
                for (Feature f : values()) {
                    if (f.mixinPackage.equals(pkg)) return f;
                }
            }
        }
        return null;
    }
}
