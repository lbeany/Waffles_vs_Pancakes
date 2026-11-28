package dev.redstonefps.sound;

import dev.redstonefps.config.RfConfig;
import dev.redstonefps.core.Feature;
import dev.redstonefps.core.Stats;
import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2BooleanOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;

/**
 * Feature #5: rapid-toggle sound and particle spam.
 *
 * <p>Redstone-driven blocks make a sound (and sometimes particles) every time they toggle: doors,
 * trapdoors and fence gates open/close, note blocks play (with a note particle), pistons
 * extend/retract, dispensers click and smoke, copper bulbs click, and so on. On a fast clock that
 * is dozens to hundreds of sound instances per second, each costing a sound channel and mixing
 * work, plus particles that must be ticked and drawn. (Observers themselves are silent; they make
 * the blocks above spam.)
 *
 * <h2>Sounds</h2>
 * Every positional world sound ends in {@code ClientLevel.playSound(x, y, z, ...)}. For "toggle"
 * sounds (see {@link #isToggleSound}) we apply:
 * <ul>
 *   <li><b>Per block position:</b> at most one sound per {@code minIntervalMs}. A block that
 *       toggles slower than that is never affected; one that toggles faster plays at the
 *       interval's rate instead of every toggle.</li>
 *   <li><b>Global cap:</b> at most {@code maxSoundsPerTick} toggle sounds start per client tick.</li>
 * </ul>
 *
 * <h2>Particles</h2>
 * Toggle particles are spawned while the client processes a block event (note block, piston) or a
 * level event (dispenser smoke, torch burnout). Those two entry points set an "event context" for
 * the block position; a particle spawned inside it is limited per position to one event's worth
 * per {@code particleMinIntervalMs}. Particles spawned anywhere else are never touched.
 *
 * <p>Purely client-side effects: the blocks still toggle, the server and other players are
 * unaffected. All methods run on the client thread.
 */
public final class ToggleEffectLimiter {
    private static final String[] TOGGLE_SOUND_KEYWORDS = {
            "door",            // doors and trapdoors (all wood/copper/iron variants)
            "fence_gate",
            "note_block",
            "piston",
            "dispenser",       // dispensers and droppers
            "copper_bulb",
            "crafter",
            "redstone_torch",  // burnout fizz
            "comparator",
            "lever",
            "button",
            "pressure_plate",
            "tripwire",
            "bell",
    };

    private static final Reference2BooleanOpenHashMap<SoundEvent> classifierCache = new Reference2BooleanOpenHashMap<>();
    private static final Long2LongOpenHashMap lastSound = new Long2LongOpenHashMap();
    private static final Long2LongOpenHashMap lastParticleEvent = new Long2LongOpenHashMap();
    private static int soundsThisTick;
    private static int lastTickSounds;
    private static long lastSweepNanos;

    // Event context (block/level event being processed) for particle limiting.
    private static int eventDepth;
    private static long eventPos;
    /** 0 = not decided yet for this event, 1 = particles allowed, 2 = suppressed. */
    private static int eventDecision;

    private ToggleEffectLimiter() {
    }

    // ---- sounds -----------------------------------------------------------------------------

    /** @return whether this sound may play */
    public static boolean allowSound(double x, double y, double z, SoundEvent sound) {
        if (!isToggleSound(sound)) return true;
        Stats.inc(Stats.Counter.TOGGLE_SOUNDS);
        if (!Feature.TOGGLE_SPAM.active()) return true;
        RfConfig.Sound cfg = RfConfig.get().sound;
        long now = System.nanoTime();
        long key = BlockPos.asLong(Mth.floor(x), Mth.floor(y), Mth.floor(z));
        long last = lastSound.get(key);
        if (last != Long.MIN_VALUE && now - last < cfg.minIntervalMs * 1_000_000L) {
            Stats.inc(Stats.Counter.TOGGLE_SOUNDS_RATE_LIMITED);
            return false;
        }
        if (cfg.maxSoundsPerTick > 0 && soundsThisTick >= cfg.maxSoundsPerTick) {
            Stats.inc(Stats.Counter.TOGGLE_SOUNDS_CAPPED);
            return false;
        }
        lastSound.put(key, now);
        soundsThisTick++;
        return true;
    }

    /** Sounds made by redstone-driven blocks when they toggle (matched by sound id, cached). */
    public static boolean isToggleSound(SoundEvent sound) {
        if (sound == null) return false;
        if (classifierCache.containsKey(sound)) return classifierCache.getBoolean(sound);
        boolean match = false;
        try {
            String path = sound.location().getPath();
            if (path.startsWith("block.")) {
                for (String k : TOGGLE_SOUND_KEYWORDS) {
                    if (path.contains(k)) {
                        match = true;
                        break;
                    }
                }
            }
        } catch (Throwable ignored) {
            // unusual SoundEvent implementation: leave it alone
        }
        classifierCache.put(sound, match);
        return match;
    }

    // ---- particles --------------------------------------------------------------------------

    /** A block or level event at {@code pos} starts being processed on the client. */
    public static void beginEvent(BlockPos pos) {
        if (eventDepth++ == 0) {
            eventPos = pos.asLong();
            eventDecision = 0;
        }
    }

    public static void endEvent() {
        if (eventDepth > 0) eventDepth--;
    }

    /** @return whether a particle may spawn (always true outside a block/level event) */
    public static boolean allowParticle() {
        if (eventDepth == 0) return true;
        if (!Feature.TOGGLE_SPAM.active() || !RfConfig.get().sound.limitParticles) {
            Stats.inc(Stats.Counter.TOGGLE_PARTICLES_SHOWN); // counted when off too, for A/B
            return true;
        }
        if (eventDecision == 0) {
            long now = System.nanoTime();
            long last = lastParticleEvent.get(eventPos);
            long interval = RfConfig.get().sound.particleMinIntervalMs * 1_000_000L;
            if (last != Long.MIN_VALUE && now - last < interval) {
                eventDecision = 2;
            } else {
                eventDecision = 1;
                lastParticleEvent.put(eventPos, now);
            }
        }
        if (eventDecision == 2) {
            Stats.inc(Stats.Counter.TOGGLE_PARTICLES_SUPPRESSED);
            return false;
        }
        Stats.inc(Stats.Counter.TOGGLE_PARTICLES_SHOWN);
        return true;
    }

    // ---- housekeeping -----------------------------------------------------------------------

    /** End of every client tick: reset the per-tick cap and prune old positions. */
    public static void onClientTick() {
        lastTickSounds = soundsThisTick;
        soundsThisTick = 0;
        long now = System.nanoTime();
        if (now - lastSweepNanos < 1_000_000_000L) return;
        lastSweepNanos = now;
        prune(lastSound, now);
        prune(lastParticleEvent, now);
    }

    /** Toggle sounds started in the last complete tick (for tests). */
    public static int lastTickSounds() {
        return lastTickSounds;
    }

    private static void prune(Long2LongOpenHashMap map, long now) {
        for (var it = map.long2LongEntrySet().fastIterator(); it.hasNext(); ) {
            Long2LongMap.Entry e = it.next();
            if (now - e.getLongValue() > 5_000_000_000L) it.remove();
        }
    }

    static {
        lastSound.defaultReturnValue(Long.MIN_VALUE);
        lastParticleEvent.defaultReturnValue(Long.MIN_VALUE);
    }
}
