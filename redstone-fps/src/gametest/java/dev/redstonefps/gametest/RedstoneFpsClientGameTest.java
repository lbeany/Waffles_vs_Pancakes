package dev.redstonefps.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.redstonefps.compat.ModMenuIntegration;
import dev.redstonefps.config.RfConfig;
import dev.redstonefps.core.Feature;
import dev.redstonefps.core.Stats;
import dev.redstonefps.core.Stats.Counter;
import dev.redstonefps.item.ItemEntityLimiter;
import dev.redstonefps.piston.MovingBlockLimiter;
import dev.redstonefps.sound.ToggleEffectLimiter;
import dev.redstonefps.tnt.TntLimiter;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Automated in-game test on a real 26.3 client.
 *
 * <ol>
 *   <li>Builds rigs 1, 1b and 2 from docs/TEST_WORLD.md and checks that they actually run.</li>
 *   <li>Measures the mod's counters with the mod ON and OFF and checks features #1 and #4 engage.</li>
 *   <li>Builds rigs 4, 5 and 5b and checks that they produce entities (validates the doc).</li>
 * </ol>
 */
public class RedstoneFpsClientGameTest implements FabricClientGameTest {
    private static final Logger LOG = LoggerFactory.getLogger("redstonefps-gametest");

    @Override
    public void runTest(ClientGameTestContext ctx) {
        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            sp.getConnection().waitForChunksRender();
            TestServerContext server = sp.getServer();
            run(server, List.of(
                    "gamerule advance_time false",
                    "gamerule spawn_mobs false",
                    "time set day",
                    "gamemode creative @a",
                    "fill 6 -51 -14 10 -51 -10 glass",
                    "tp @a 8 -50 -12 0 20"));

            run(server, TestRigs.DUST_FIELD);
            run(server, TestRigs.CLOCK_WALL);
            run(server, TestRigs.LAMP_DISPLAY);
            run(server, TestRigs.BULB_DISPLAY);
            ctx.waitTicks(10);                       // let the block updates reach the client
            sp.getConnection().waitForChunksRender();
            ctx.runOnClient(mc -> mc.debugEntries.setOverlayVisible(true));

            for (Feature f : Feature.values()) {
                if (!f.healthy()) throw new AssertionError("Feature " + f + " broken: " + f.brokenReason());
            }
            testKeybindConfigScreenAndSaving(ctx);

            // The documented rigs must actually run (sampled on the client).
            assertToggles(ctx, new BlockPos(5, -55, 30), BlockStateProperties.POWERED, 10, "clock wall observer");
            assertToggles(ctx, new BlockPos(48, -61, 0), BlockStateProperties.LIT, 60, "lamp display (centre)");
            assertToggles(ctx, new BlockPos(53, -61, 4), BlockStateProperties.LIT, 60, "lamp display (far corner)");
            assertToggles(ctx, new BlockPos(64, -59, 0), BlockStateProperties.LIT, 20, "copper bulb display");

            // ---- mod ON ----
            setEnabled(ctx, true);
            ctx.waitTicks(60);
            long[] on = snapshot(ctx);
            ctx.takeScreenshot("redstonefps-on");

            // ---- mod OFF (vanilla behaviour) ----
            setEnabled(ctx, false);
            ctx.waitTicks(60);
            long[] off = snapshot(ctx);
            ctx.takeScreenshot("redstonefps-off");

            LOG.info("RESULT mod ON : sectionRebuilds/s={} redstoneNow/s={} throttled/s={} released/s={} dustShown/s={} dustSuppressed/s={}",
                    on[0], on[1], on[2], on[3], on[4], on[5]);
            LOG.info("RESULT mod OFF: sectionRebuilds/s={} redstoneNow/s={} throttled/s={} released/s={} dustShown/s={} dustSuppressed/s={}",
                    off[0], off[1], off[2], off[3], off[4], off[5]);

            if (on[2] == 0) throw new AssertionError("chunk throttle never engaged with the mod ON");
            if (on[5] == 0) throw new AssertionError("no dust particles suppressed with the mod ON");
            if (off[2] != 0 || off[5] != 0) throw new AssertionError("mod OFF still throttled something");
            // Note: total rebuilds/s are not asserted. Vanilla can rebuild a section at most once per
            // frame, so in a slow (software-rendered) CI client both numbers are capped by the FPS.

            LOG.info("RESULT light ON : toggles/s={} checksComputed/s={} (now {} + released {}) batched/s={} lightSectionChanges/s={} lightRebuildsThrottled/s={}",
                    on[11], on[6] + on[8], on[6], on[8], on[7], on[9], on[10]);
            LOG.info("RESULT light OFF: toggles/s={} checksComputed/s={} lightSectionChanges/s={}",
                    off[11], off[11], off[9]);
            if (on[7] == 0) throw new AssertionError("no light checks batched with the mod ON");
            if (on[10] == 0) throw new AssertionError("no light-driven rebuilds throttled with the mod ON");
            if (off[7] != 0 || off[10] != 0) throw new AssertionError("mod OFF still batched light");

            // Lighting must settle to exactly what the server computed once the sources stop.
            setEnabled(ctx, true);
            ctx.waitTicks(20);
            run(server, TestRigs.STOP_LIGHT_RIGS);
            ctx.waitTicks(40); // > delay x offscreen multiplier, plus the lamps' 4-tick off delay
            assertLightMatchesServer(ctx, sp, new BlockPos(38, -62, -8), new BlockPos(72, -50, 8));

            // ---- #3 moving blocks ----
            testMovingBlocks(ctx, server);

            // ---- #5 toggle sound / particle spam ----
            testToggleSpam(ctx, server);

            // ---- entity rigs from the test world doc ----
            run(server, TestRigs.ITEM_SPAMMER);
            run(server, TestRigs.TNT_SPAMMER);
            run(server, TestRigs.SAND_RAIN);
            ctx.waitTicks(15);
            int falling = count(ctx, FallingBlockEntity.class);
            ctx.waitTicks(60);
            int items = count(ctx, ItemEntity.class);
            int tnt = count(ctx, PrimedTnt.class);
            LOG.info("RESULT entity rigs: fallingBlocks={} items={} primedTnt={}", falling, items, tnt);
            if (falling < 100) throw new AssertionError("sand rain produced only " + falling + " falling blocks");
            if (items < 50) throw new AssertionError("item spammer produced only " + items + " items");
            if (tnt < 10) throw new AssertionError("TNT spammer produced only " + tnt + " primed TNT");
            ctx.takeScreenshot("redstonefps-entity-rigs");

            // ---- #6 item entities (looking at the item spammer) ----
            testItems(ctx, server);

            // ---- #7 TNT, explosions, falling blocks ----
            testTnt(ctx, server);
        }
    }

    private static void run(TestServerContext server, List<String> commands) {
        for (String c : commands) server.runCommand(c);
    }

    private static void assertToggles(ClientGameTestContext ctx, BlockPos pos, BooleanProperty prop, int ticks, String what) {
        boolean sawTrue = false, sawFalse = false;
        for (int i = 0; i < ticks && !(sawTrue && sawFalse); i++) {
            Boolean v = ctx.computeOnClient(mc -> {
                var state = mc.level.getBlockState(pos);
                return state.hasProperty(prop) ? state.getValue(prop) : null;
            });
            if (v == null) throw new AssertionError(what + ": no " + prop.getName() + " block at " + pos);
            if (v) sawTrue = true; else sawFalse = true;
            ctx.waitTick();
        }
        if (!(sawTrue && sawFalse)) throw new AssertionError(what + " at " + pos + " did not toggle");
        LOG.info("RESULT rig ok: {}", what);
    }

    /**
     * Builds the piston wall (about 25-40 blocks from the camera) and checks the count cap, the
     * distance cutoff and snapping, each in isolation.
     */
    private static void testMovingBlocks(ClientGameTestContext ctx, TestServerContext server) {
        run(server, TestRigs.PISTON_WALL);
        ctx.waitTicks(20);
        RfConfig.Piston cfg = RfConfig.get().piston;
        int savedMax = cfg.maxRendered, savedCull = cfg.cullDistance, savedSimplify = cfg.simplifyDistance;
        try {
            // Baseline: no limits.
            setPiston(ctx, 0, 64, 0, false);
            ctx.waitTicks(50); // > one full stats window in the new mode
            long[] base = pistonStats(ctx);
            int maxSeen = maxFrameRendered(ctx, 30);
            LOG.info("RESULT pistons unlimited: drawn/s={} maxPerFrame={}", base[0], maxSeen);
            if (base[0] == 0) throw new AssertionError("piston wall produced no moving block draws");

            // Count cap.
            setPiston(ctx, 10, 64, 0, false);
            ctx.waitTicks(50); // > one full stats window in the new mode
            long[] capped = pistonStats(ctx);
            int maxCapped = maxFrameRendered(ctx, 30);
            LOG.info("RESULT pistons cap 10: drawn/s={} culledLimit/s={} maxPerFrame={}", capped[0], capped[2], maxCapped);
            if (capped[2] == 0) throw new AssertionError("count cap never culled");
            if (maxCapped > 10) throw new AssertionError("count cap exceeded: " + maxCapped);
            // Nearest first: in every frame the farthest drawn moving block is no farther than the
            // nearest one the cap dropped.
            int ordered = 0, frames = 0;
            for (int i = 0; i < 40; i++) {
                double[] o = ctx.computeOnClient(mc -> MovingBlockLimiter.lastFrameOrdering());
                if (o[1] != Double.POSITIVE_INFINITY) {
                    frames++;
                    if (o[0] <= o[1] + 1e-6) ordered++;
                }
                ctx.waitTick();
            }
            LOG.info("RESULT pistons nearest-first: {} of {} capped frames ordered", ordered, frames);
            if (frames == 0 || ordered < frames) throw new AssertionError("cap does not keep the nearest: " + ordered + "/" + frames);

            // Distance cutoff (the wall is farther than 16 blocks).
            setPiston(ctx, 0, 16, 0, false);
            ctx.waitTicks(50); // > one full stats window in the new mode
            long[] far = pistonStats(ctx);
            LOG.info("RESULT pistons cull 16: drawn/s={} culledFar/s={}", far[0], far[1]);
            if (far[1] == 0) throw new AssertionError("distance cutoff never culled");

            // Snapping everywhere.
            setPiston(ctx, 0, 64, 0, true);
            ctx.waitTicks(50); // > one full stats window in the new mode
            long[] snap = pistonStats(ctx);
            LOG.info("RESULT pistons snap: drawn/s={} snapped/s={}", snap[0], snap[3]);
            if (snap[3] == 0) throw new AssertionError("snap never applied");
            ctx.takeScreenshot("redstonefps-pistons-snap");
        } finally {
            int m = savedMax, c = savedCull, sd = savedSimplify;
            ctx.runOnClient(mc -> {
                RfConfig.Piston p = RfConfig.get().piston;
                p.maxRendered = m;
                p.cullDistance = c;
                p.simplifyDistance = sd;
                p.snapAnimation = false;
            });
        }
    }

    /** The A/B key (real key press), the Mod Menu config screen and the JSON config round trip. */
    private static void testKeybindConfigScreenAndSaving(ClientGameTestContext ctx) {
        // A/B key: the default binding is "]"; press it through the real input path.
        boolean before = ctx.computeOnClient(mc -> RfConfig.get().enabled);
        ctx.getInput().pressKey(InputConstants.KEY_RBRACKET);
        ctx.waitTicks(2);
        boolean afterOne = ctx.computeOnClient(mc -> RfConfig.get().enabled);
        ctx.getInput().pressKey(InputConstants.KEY_RBRACKET);
        ctx.waitTicks(2);
        boolean afterTwo = ctx.computeOnClient(mc -> RfConfig.get().enabled);
        LOG.info("RESULT keybind: {} -> {} -> {}", before, afterOne, afterTwo);
        if (afterOne == before || afterTwo != before) throw new AssertionError("A/B key did not toggle the mod");

        // Config screen, opened the way Mod Menu opens it.
        ctx.setScreen(() -> new ModMenuIntegration().getModConfigScreenFactory().create(null));
        ctx.waitTicks(5);
        String screen = ctx.computeOnClient(mc -> mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getName());
        ctx.takeScreenshot("redstonefps-config-screen");
        LOG.info("RESULT config screen: {}", screen);
        if (!screen.contains("clothconfig")) throw new AssertionError("Mod Menu did not open the Cloth Config screen: " + screen);
        ctx.setScreen(() -> null);
        ctx.waitTicks(2);

        // JSON round trip: change one value in every section, save, reload, compare.
        ctx.runOnClient(mc -> {
            RfConfig c = RfConfig.get();
            int[] old = {c.chunk.minIntervalMs, c.light.delayMs, c.piston.maxRendered, c.sound.minIntervalMs,
                    c.item.renderDistance, c.tnt.maxPrimedTnt, c.dust.maxPerTick};
            c.chunk.minIntervalMs = 123;
            c.light.delayMs = 321;
            c.piston.maxRendered = 77;
            c.sound.minIntervalMs = 222;
            c.item.renderDistance = 21;
            c.tnt.maxPrimedTnt = 33;
            c.dust.maxPerTick = 44;
            RfConfig.save();
            RfConfig.load();
            RfConfig r = RfConfig.get();
            boolean ok = r.chunk.minIntervalMs == 123 && r.light.delayMs == 321 && r.piston.maxRendered == 77
                    && r.sound.minIntervalMs == 222 && r.item.renderDistance == 21 && r.tnt.maxPrimedTnt == 33
                    && r.dust.maxPerTick == 44;
            r.chunk.minIntervalMs = old[0];
            r.light.delayMs = old[1];
            r.piston.maxRendered = old[2];
            r.sound.minIntervalMs = old[3];
            r.item.renderDistance = old[4];
            r.tnt.maxPrimedTnt = old[5];
            r.dust.maxPerTick = old[6];
            RfConfig.save();
            if (!ok) throw new AssertionError("config did not survive save + load");
        });
        LOG.info("RESULT config save/load: ok");
    }

    /**
     * Refills the TNT rig and drops sand repeatedly while looking at both, then checks the
     * explosion particle cap and the nearest-first TNT / falling block caps.
     */
    private static void testTnt(ClientGameTestContext ctx, TestServerContext server) {
        run(server, List.of("fill 16 -36 -84 20 -36 -80 glass", "tp @a 18 -35 -82 0 35"));
        run(server, TestRigs.TNT_SPAMMER);
        RfConfig.Tnt c = RfConfig.get().tnt;
        int sP = c.maxExplosionParticlesPerTick, sT = c.maxPrimedTnt, sF = c.maxFallingBlocks;
        try {
            // No limits.
            setTnt(ctx, 0, 0, 0);
            run(server, TestRigs.SAND_RAIN);
            ctx.waitTicks(25);
            int[] free = maxTntFrame(ctx, 15);
            long[] freeStats = tntStats(ctx);
            LOG.info("RESULT tnt unlimited: explosionParticles/s={} maxTntPerFrame={} maxFallingPerFrame={}",
                    freeStats[0], free[0], free[1]);
            if (freeStats[0] == 0) throw new AssertionError("TNT rig produced no explosion particles");
            if (free[0] <= 10 || free[1] <= 20) throw new AssertionError("not enough TNT / falling blocks on screen to test caps");

            // Caps: 10 particles per tick, 10 TNT, 20 falling blocks.
            setTnt(ctx, 10, 10, 20);
            run(server, TestRigs.SAND_RAIN);
            ctx.waitTicks(25);
            int[] capped = maxTntFrame(ctx, 15);
            int maxParticlesPerTick = 0, ordered = 0, frames = 0;
            for (int i = 0; i < 20; i++) {
                maxParticlesPerTick = Math.max(maxParticlesPerTick, ctx.computeOnClient(mc -> TntLimiter.lastTickParticles()));
                double[] o = ctx.computeOnClient(mc -> TntLimiter.lastFrameOrdering());
                for (int t = 0; t < 4; t += 2) {
                    if (o[t + 1] != Double.POSITIVE_INFINITY) {
                        frames++;
                        if (o[t] <= o[t + 1] + 1e-6) ordered++;
                    }
                }
                ctx.waitTick();
            }
            long[] cappedStats = tntStats(ctx);
            ctx.takeScreenshot("redstonefps-tnt-capped");
            LOG.info("RESULT tnt capped: explosionParticles/s={} suppressed/s={} maxParticlesPerTick={} maxTntPerFrame={} maxFallingPerFrame={} nearestFirst={}/{}",
                    cappedStats[0], cappedStats[1], maxParticlesPerTick, capped[0], capped[1], ordered, frames);
            if (cappedStats[1] == 0) throw new AssertionError("explosion particle cap never applied");
            if (maxParticlesPerTick > 10) throw new AssertionError("explosion particle cap exceeded: " + maxParticlesPerTick);
            if (capped[0] > 10 || capped[1] > 20) throw new AssertionError("TNT/falling cap exceeded: " + capped[0] + "/" + capped[1]);
            if (frames == 0 || ordered < frames) throw new AssertionError("TNT/falling cap not nearest first: " + ordered + "/" + frames);

            // Mod OFF: nothing limited.
            setEnabled(ctx, false);
            run(server, TestRigs.SAND_RAIN);
            ctx.waitTicks(50);
            long[] off = tntStats(ctx);
            setEnabled(ctx, true);
            LOG.info("RESULT tnt mod OFF: explosionParticles/s={} suppressed/s={} tntCulled/s={} fallingCulled/s={}",
                    off[0], off[1], off[2], off[3]);
            if (off[1] != 0 || off[2] != 0 || off[3] != 0) throw new AssertionError("mod OFF still limited TNT effects");
        } finally {
            setTnt(ctx, sP, sT, sF);
        }
    }

    private static void setTnt(ClientGameTestContext ctx, int particles, int tnt, int falling) {
        ctx.runOnClient(mc -> {
            RfConfig.Tnt t = RfConfig.get().tnt;
            t.maxExplosionParticlesPerTick = particles;
            t.maxPrimedTnt = tnt;
            t.maxFallingBlocks = falling;
        });
    }

    private static long[] tntStats(ClientGameTestContext ctx) {
        return ctx.computeOnClient(mc -> new long[]{
                Stats.perSecond(Counter.EXPLOSION_PARTICLES_SHOWN),
                Stats.perSecond(Counter.EXPLOSION_PARTICLES_SUPPRESSED),
                Stats.perSecond(Counter.TNT_CULLED),
                Stats.perSecond(Counter.FALLING_CULLED)});
    }

    private static int[] maxTntFrame(ClientGameTestContext ctx, int ticks) {
        int[] max = new int[2];
        for (int i = 0; i < ticks; i++) {
            int[] f = ctx.computeOnClient(mc -> new int[]{TntLimiter.lastFrameTnt(), TntLimiter.lastFrameFalling()});
            max[0] = Math.max(max[0], f[0]);
            max[1] = Math.max(max[1], f[1]);
            ctx.waitTick();
        }
        return max;
    }

    /** Looks at the item spammer (rig 4) and checks hide-all, grouping, the cap, distance and mod OFF. */
    private static void testItems(ClientGameTestContext ctx, TestServerContext server) {
        run(server, List.of("fill 6 -56 -20 10 -56 -16 glass", "tp @a 8 -55 -18 180 30"));
        ctx.waitTicks(20);
        RfConfig.Item c = RfConfig.get().item;
        boolean sHide = c.hideAll, sGroup = c.groupItems, sLabel = c.showCountLabel;
        int sMax = c.maxRendered, sDist = c.renderDistance;
        try {
            // Default: hidden entirely.
            setItems(ctx, true, true, 0, 64);
            ctx.waitTicks(50);
            long[] hidden = itemStats(ctx);
            int hiddenFrame = maxItemFrame(ctx, 10);
            LOG.info("RESULT items hidden (default): drawn/s={} hidden/s={} maxPerFrame={}", hidden[0], hidden[1], hiddenFrame);
            if (hidden[1] == 0 || hiddenFrame != 0) throw new AssertionError("hide-all did not hide item entities");

            // Mod OFF: vanilla draws every item in view.
            setEnabled(ctx, false);
            ctx.waitTicks(50);
            long[] vanilla = itemStats(ctx);
            int vanillaFrame = maxItemFrame(ctx, 10);
            setEnabled(ctx, true);
            LOG.info("RESULT items mod OFF: drawn/s={} maxPerFrame={}", vanilla[0], vanillaFrame);
            if (vanilla[1] != 0 || vanilla[2] != 0) throw new AssertionError("mod OFF still hid/grouped items");

            // Grouping, no cap.
            setItems(ctx, false, true, 0, 64);
            ctx.waitTicks(50);
            long[] grouped = itemStats(ctx);
            int groupedFrame = maxItemFrame(ctx, 10);
            ctx.takeScreenshot("redstonefps-items-grouped");
            LOG.info("RESULT items grouped: drawn/s={} grouped/s={} maxPerFrame={}", grouped[0], grouped[2], groupedFrame);
            if (grouped[2] == 0) throw new AssertionError("no items were grouped");

            // Cap of 20 stacks, no grouping.
            setItems(ctx, false, false, 20, 64);
            ctx.waitTicks(50);
            long[] capped = itemStats(ctx);
            int cappedFrame = maxItemFrame(ctx, 20);
            LOG.info("RESULT items cap 20: drawn/s={} overLimit/s={} maxPerFrame={}", capped[0], capped[4], cappedFrame);
            if (capped[4] == 0) throw new AssertionError("item cap never applied");
            if (cappedFrame > 20) throw new AssertionError("item cap exceeded: " + cappedFrame);

            // Render distance 4 blocks (the droppers are ~12 blocks away).
            setItems(ctx, false, false, 0, 4);
            ctx.waitTicks(50);
            long[] far = itemStats(ctx);
            LOG.info("RESULT items distance 4: drawn/s={} culledFar/s={}", far[0], far[3]);
            if (far[3] == 0) throw new AssertionError("item render distance never applied");
        } finally {
            ctx.runOnClient(mc -> {
                RfConfig.Item i = RfConfig.get().item;
                i.hideAll = sHide;
                i.groupItems = sGroup;
                i.showCountLabel = sLabel;
                i.maxRendered = sMax;
                i.renderDistance = sDist;
            });
        }
    }

    private static void setItems(ClientGameTestContext ctx, boolean hide, boolean group, int max, int distance) {
        ctx.runOnClient(mc -> {
            RfConfig.Item i = RfConfig.get().item;
            i.hideAll = hide;
            i.groupItems = group;
            i.showCountLabel = true;
            i.maxRendered = max;
            i.renderDistance = distance;
        });
    }

    private static long[] itemStats(ClientGameTestContext ctx) {
        return ctx.computeOnClient(mc -> new long[]{
                Stats.perSecond(Counter.ITEMS_RENDERED),
                Stats.perSecond(Counter.ITEMS_HIDDEN),
                Stats.perSecond(Counter.ITEMS_GROUPED),
                Stats.perSecond(Counter.ITEMS_CULLED_DISTANCE),
                Stats.perSecond(Counter.ITEMS_CULLED_LIMIT)});
    }

    private static int maxItemFrame(ClientGameTestContext ctx, int ticks) {
        int max = 0;
        for (int i = 0; i < ticks; i++) {
            max = Math.max(max, ctx.computeOnClient(mc -> ItemEntityLimiter.lastFrameRendered()));
            ctx.waitTick();
        }
        return max;
    }

    /** Builds the note block + trapdoor rig and checks the per-block limit, the per-tick cap and particles. */
    private static void testToggleSpam(ClientGameTestContext ctx, TestServerContext server) {
        run(server, TestRigs.TOGGLE_SPAM);
        ctx.waitTicks(20);
        assertToggles(ctx, new BlockPos(4, -59, -18), BlockStateProperties.OPEN, 20, "trapdoor spam");
        RfConfig.Sound cfg = RfConfig.get().sound;
        int savedInterval = cfg.minIntervalMs, savedCap = cfg.maxSoundsPerTick, savedParticles = cfg.particleMinIntervalMs;
        try {
            // Defaults (per-block interval + cap), mod ON vs OFF.
            setEnabled(ctx, true);
            ctx.waitTicks(50);
            long[] on = soundStats(ctx);
            setEnabled(ctx, false);
            ctx.waitTicks(50);
            long[] off = soundStats(ctx);
            setEnabled(ctx, true);
            LOG.info("RESULT sounds ON : requested/s={} played/s={} mutedRate/s={} mutedCap/s={} particles shown/s={} suppressed/s={}",
                    on[0], on[0] - on[1] - on[2], on[1], on[2], on[3], on[4]);
            LOG.info("RESULT sounds OFF: requested/s={} played/s={} particles shown/s={}", off[0], off[0], off[3]);
            if (on[0] == 0) throw new AssertionError("toggle spam rig made no toggle sounds");
            if (on[1] == 0) throw new AssertionError("per-block sound limit never applied");
            if (off[1] != 0 || off[2] != 0 || off[4] != 0) throw new AssertionError("mod OFF still limited sounds/particles");

            // Particle limit on its own, with an interval longer than the rig's toggle period
            // (the slow test client runs below 20 TPS, so a fixed 1 s makes this deterministic).
            ctx.runOnClient(mc -> RfConfig.get().sound.particleMinIntervalMs = 1000);
            ctx.waitTicks(50);
            long[] particles = soundStats(ctx);
            LOG.info("RESULT toggle particles, 1 per block per s: shown/s={} suppressed/s={} (10 note blocks)",
                    particles[3], particles[4]);
            if (particles[4] == 0) throw new AssertionError("toggle particles never suppressed");
            if (particles[3] > 15) throw new AssertionError("toggle particles over the per-block limit: " + particles[3]);

            // Global per-tick cap on its own: no per-block limit, cap of 3.
            ctx.runOnClient(mc -> {
                RfConfig.get().sound.minIntervalMs = 0;
                RfConfig.get().sound.maxSoundsPerTick = 3;
            });
            ctx.waitTicks(50);
            long[] capped = soundStats(ctx);
            int maxPerTick = 0;
            for (int i = 0; i < 40; i++) {
                maxPerTick = Math.max(maxPerTick, ctx.computeOnClient(mc -> ToggleEffectLimiter.lastTickSounds()));
                ctx.waitTick();
            }
            LOG.info("RESULT sounds cap 3/tick: requested/s={} mutedCap/s={} maxPlayedPerTick={}", capped[0], capped[2], maxPerTick);
            if (capped[2] == 0) throw new AssertionError("per-tick sound cap never applied");
            if (maxPerTick > 3) throw new AssertionError("per-tick sound cap exceeded: " + maxPerTick);
        } finally {
            int iv = savedInterval, cap = savedCap, pv = savedParticles;
            ctx.runOnClient(mc -> {
                RfConfig.get().sound.minIntervalMs = iv;
                RfConfig.get().sound.particleMinIntervalMs = pv;
                RfConfig.get().sound.maxSoundsPerTick = cap;
            });
        }
    }

    private static long[] soundStats(ClientGameTestContext ctx) {
        return ctx.computeOnClient(mc -> new long[]{
                Stats.perSecond(Counter.TOGGLE_SOUNDS),
                Stats.perSecond(Counter.TOGGLE_SOUNDS_RATE_LIMITED),
                Stats.perSecond(Counter.TOGGLE_SOUNDS_CAPPED),
                Stats.perSecond(Counter.TOGGLE_PARTICLES_SHOWN),
                Stats.perSecond(Counter.TOGGLE_PARTICLES_SUPPRESSED)});
    }

    private static void setPiston(ClientGameTestContext ctx, int max, int cull, int simplify, boolean snap) {
        ctx.runOnClient(mc -> {
            RfConfig.Piston p = RfConfig.get().piston;
            p.maxRendered = max;
            p.cullDistance = cull;
            p.simplifyDistance = simplify;
            p.snapAnimation = snap;
        });
    }

    private static long[] pistonStats(ClientGameTestContext ctx) {
        return ctx.computeOnClient(mc -> new long[]{
                Stats.perSecond(Counter.MOVING_RENDERED),
                Stats.perSecond(Counter.MOVING_CULLED_DISTANCE),
                Stats.perSecond(Counter.MOVING_CULLED_LIMIT),
                Stats.perSecond(Counter.MOVING_SNAPPED)});
    }

    private static int maxFrameRendered(ClientGameTestContext ctx, int ticks) {
        int max = 0;
        for (int i = 0; i < ticks; i++) {
            max = Math.max(max, ctx.computeOnClient(mc -> MovingBlockLimiter.lastFrameRendered()));
            ctx.waitTick();
        }
        return max;
    }

    /** Compare client and server block light at every position in the box. */
    private static void assertLightMatchesServer(ClientGameTestContext ctx, TestSingleplayerContext sp, BlockPos min, BlockPos max) {
        int[] client = ctx.computeOnClient(mc -> sampleLight(mc.level, min, max));
        int[] serverLight = sp.getServer().computeOnServer(srv -> sampleLight(srv.overworld(), min, max));
        int mismatches = 0;
        for (int i = 0; i < client.length; i++) if (client[i] != serverLight[i]) mismatches++;
        LOG.info("RESULT light settled: {} positions compared, {} mismatches", client.length, mismatches);
        if (mismatches > 0) throw new AssertionError(mismatches + " positions have wrong client light after settling");
    }

    private static int[] sampleLight(Level level, BlockPos min, BlockPos max) {
        int[] out = new int[(max.getX() - min.getX() + 1) * (max.getY() - min.getY() + 1) * (max.getZ() - min.getZ() + 1)];
        int i = 0;
        for (BlockPos p : BlockPos.betweenClosed(min, max)) out[i++] = level.getBrightness(LightLayer.BLOCK, p);
        return out;
    }

    private static int count(ClientGameTestContext ctx, Class<? extends Entity> type) {
        return ctx.computeOnClient(mc -> {
            int n = 0;
            for (Entity e : mc.level.entitiesForRendering()) if (type.isInstance(e)) n++;
            return n;
        });
    }

    private static void setEnabled(ClientGameTestContext ctx, boolean on) {
        ctx.runOnClient(mc -> RfConfig.get().enabled = on);
    }

    private static long[] snapshot(ClientGameTestContext ctx) {
        return ctx.computeOnClient(mc -> new long[]{
                Stats.perSecond(Counter.SECTION_REBUILDS),
                Stats.perSecond(Counter.REDSTONE_REBUILD_IMMEDIATE),
                Stats.perSecond(Counter.REDSTONE_REBUILD_THROTTLED),
                Stats.perSecond(Counter.REDSTONE_REBUILD_FLUSHED),
                Stats.perSecond(Counter.DUST_SPAWNED),
                Stats.perSecond(Counter.DUST_SUPPRESSED),
                Stats.perSecond(Counter.LIGHT_CHECK_IMMEDIATE),
                Stats.perSecond(Counter.LIGHT_CHECK_BATCHED),
                Stats.perSecond(Counter.LIGHT_CHECK_RELEASED),
                Stats.perSecond(Counter.LIGHT_SECTION_CHANGED),
                Stats.perSecond(Counter.LIGHT_REBUILD_THROTTLED),
                Stats.perSecond(Counter.LIGHT_SOURCE_TOGGLES)});
    }
}
