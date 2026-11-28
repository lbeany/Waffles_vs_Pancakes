package dev.redstonefps.gametest;

import dev.redstonefps.config.RfConfig;
import dev.redstonefps.core.Feature;
import dev.redstonefps.core.Stats;
import dev.redstonefps.core.Stats.Counter;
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
