package dev.redstonefps.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.redstonefps.core.Log;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * All settings, stored as JSON in {@code config/redstonefps.json}.
 *
 * <p>Every feature has its own nested section with an {@code enabled} toggle plus its limits.
 * Values are clamped in {@link #sanitize()} so a hand-edited file can never put a feature into a
 * nonsensical state (e.g. a negative interval).
 *
 * <p>The instance is swapped atomically on load/save; hot-path code calls {@link #get()} and
 * reads plain fields.
 */
public final class RfConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static volatile RfConfig instance = new RfConfig();

    // ---- global ------------------------------------------------------------------------------

    /** Master switch. Flipped by the A/B keybind. When off, every feature falls through to vanilla. */
    public boolean enabled = true;

    /** Show the "Redstone FPS" section on the F3 screen. */
    public boolean debugOverlay = true;

    // ---- #1 chunk section rebuild throttling -------------------------------------------------

    public Chunk chunk = new Chunk();

    public static final class Chunk {
        public boolean enabled = true;
        /** A section touched only by redstone state changes is rebuilt at most once per this many ms. */
        public int minIntervalMs = 150;
        /** Off-screen sections wait {@code minIntervalMs * offscreenMultiplier}. 1 = no extra delay. */
        public int offscreenMultiplier = 4;
        /** Upper bound on deferred rebuilds released per frame (nearest / in view first). */
        public int maxFlushPerFrame = 64;
        /** Sections within this many sections of the camera always count as "in view". */
        public int nearRadiusSections = 1;
    }

    // ---- #2 light update batching ------------------------------------------------------------

    public Light light = new Light();

    public static final class Light {
        public boolean enabled = true;
        /** A toggling light source is re-lit at most once per this many ms (first toggle: immediately). */
        public int delayMs = 400;
        /** Off-screen light sources wait {@code delayMs * offscreenMultiplier}. */
        public int offscreenMultiplier = 2;
        /** Upper bound on deferred light checks released per light pass (nearest / in view first). */
        public int maxChecksPerPass = 256;
        /** Also rate limit the chunk rebuilds that light changes cause (uses #1's per-section limiter). */
        public boolean throttleLightRebuilds = true;
    }

    // ---- #3 piston / moving block rendering --------------------------------------------------

    public Piston piston = new Piston();

    public static final class Piston {
        public boolean enabled = true;
        /** At most this many moving blocks are drawn per frame, nearest first (0 = no limit). */
        public int maxRendered = 256;
        /** Moving blocks farther than this (blocks) are not drawn. Vanilla's own limit is 64. */
        public int cullDistance = 48;
        /** Skip the extend/retract animation everywhere: draw moving blocks at their final position. */
        public boolean snapAnimation = false;
        /** Beyond this distance (blocks) moving blocks are drawn simplified (snapped, no animation). 0 = never. */
        public int simplifyDistance = 24;
    }

    // ---- #5 rapid-toggle sound and particle spam --------------------------------------------

    public Sound sound = new Sound();

    public static final class Sound {
        public boolean enabled = true;
        /** A block position plays at most one toggle sound per this many ms (faster toggles are muted). */
        public int minIntervalMs = 250;
        /** At most this many toggle sounds start per client tick, across the whole world (0 = no cap). */
        public int maxSoundsPerTick = 16;
        /** Also rate limit particles spawned by block toggles (note block notes, dispenser smoke, ...). */
        public boolean limitParticles = true;
        /** A block position spawns toggle particles at most once per this many ms. */
        public int particleMinIntervalMs = 250;
    }

    // ---- #6 item entity rendering -----------------------------------------------------------

    public Item item = new Item();

    public static final class Item {
        public boolean enabled = true;
        /** Do not draw dropped item entities at all (rendering only: pickup, hoppers etc. unchanged). */
        public boolean hideAll = true;
        /** When not hidden: items farther than this (blocks) are not drawn. */
        public int renderDistance = 32;
        /** When not hidden: at most this many item stacks/groups drawn per frame, nearest first (0 = no limit). */
        public int maxRendered = 256;
        /** When not hidden: draw identical items lying close together as one stack with a count label. */
        public boolean groupItems = true;
        /** Items within the same cell of this size (blocks) are grouped. */
        public int groupDistance = 1;
        /** Show the "xN" count label above grouped stacks. */
        public boolean showCountLabel = true;
        /** Draw items still: no bobbing, no spinning. */
        public boolean disableBobbing = false;
    }

    // ---- #7 TNT and slime contraptions --------------------------------------------------------

    public Tnt tnt = new Tnt();

    public static final class Tnt {
        public boolean enabled = true;
        /** Explosion particles (blast, emitter puffs, debris) spawned per client tick, world-wide (0 = no cap). */
        public int maxExplosionParticlesPerTick = 64;
        /** Primed TNT entities drawn per frame, nearest first (0 = no limit). */
        public int maxPrimedTnt = 64;
        /** Falling block entities (sand, gravel, concrete powder, ...) drawn per frame, nearest first (0 = no limit). */
        public int maxFallingBlocks = 128;
    }

    // ---- #4 redstone dust particles ----------------------------------------------------------

    public Dust dust = new Dust();

    public static final class Dust {
        /** Master toggle for this feature (limits apply only when true). */
        public boolean enabled = true;
        /** When true, redstone dust spawns no particles at all. */
        public boolean disableCompletely = false;
        /** Percent of vanilla dust particles that are kept (100 = vanilla). */
        public int spawnChancePercent = 50;
        /** Hard cap on dust particles spawned per client tick (0 = no cap). */
        public int maxPerTick = 100;
    }

    // ---- lifecycle ---------------------------------------------------------------------------

    public static RfConfig get() {
        return instance;
    }

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("redstonefps.json");
    }

    public static void load() {
        Path p = path();
        RfConfig loaded = null;
        if (Files.exists(p)) {
            try (Reader r = Files.newBufferedReader(p)) {
                loaded = GSON.fromJson(r, RfConfig.class);
            } catch (Exception e) {
                Log.LOGGER.warn("[Redstone FPS] Could not read {}, using defaults: {}", p, e.toString());
            }
        }
        if (loaded == null) loaded = new RfConfig();
        loaded.sanitize();
        instance = loaded;
        save();
    }

    public static void save() {
        RfConfig cfg = instance;
        cfg.sanitize();
        Path p = path();
        try {
            Files.createDirectories(p.getParent());
            Path tmp = p.resolveSibling(p.getFileName() + ".tmp");
            try (Writer w = Files.newBufferedWriter(tmp)) {
                GSON.toJson(cfg, w);
            }
            Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Log.LOGGER.warn("[Redstone FPS] Could not save {}: {}", p, e.toString());
        }
    }

    /** Clamp everything into the ranges the config screen offers. Also fills sections missing from old files. */
    public void sanitize() {
        if (chunk == null) chunk = new Chunk();
        chunk.minIntervalMs = clamp(chunk.minIntervalMs, 0, 1000);
        chunk.offscreenMultiplier = clamp(chunk.offscreenMultiplier, 1, 10);
        chunk.maxFlushPerFrame = clamp(chunk.maxFlushPerFrame, 1, 1024);
        chunk.nearRadiusSections = clamp(chunk.nearRadiusSections, 0, 4);

        if (light == null) light = new Light();
        light.delayMs = clamp(light.delayMs, 0, 1000);
        light.offscreenMultiplier = clamp(light.offscreenMultiplier, 1, 10);
        light.maxChecksPerPass = clamp(light.maxChecksPerPass, 1, 4096);

        if (piston == null) piston = new Piston();
        piston.maxRendered = clamp(piston.maxRendered, 0, 4096);
        piston.cullDistance = clamp(piston.cullDistance, 8, 64);
        piston.simplifyDistance = clamp(piston.simplifyDistance, 0, 64);

        if (sound == null) sound = new Sound();
        sound.minIntervalMs = clamp(sound.minIntervalMs, 0, 2000);
        sound.maxSoundsPerTick = clamp(sound.maxSoundsPerTick, 0, 256);
        sound.particleMinIntervalMs = clamp(sound.particleMinIntervalMs, 0, 2000);

        if (item == null) item = new Item();
        item.renderDistance = clamp(item.renderDistance, 4, 128);
        item.maxRendered = clamp(item.maxRendered, 0, 4096);
        item.groupDistance = clamp(item.groupDistance, 1, 4);

        if (tnt == null) tnt = new Tnt();
        tnt.maxExplosionParticlesPerTick = clamp(tnt.maxExplosionParticlesPerTick, 0, 4096);
        tnt.maxPrimedTnt = clamp(tnt.maxPrimedTnt, 0, 4096);
        tnt.maxFallingBlocks = clamp(tnt.maxFallingBlocks, 0, 4096);

        if (dust == null) dust = new Dust();
        dust.spawnChancePercent = clamp(dust.spawnChancePercent, 0, 100);
        dust.maxPerTick = clamp(dust.maxPerTick, 0, 2000);
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
