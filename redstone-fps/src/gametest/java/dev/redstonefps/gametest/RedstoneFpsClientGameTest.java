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
            setEnabled(ctx, true);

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
                Stats.perSecond(Counter.DUST_SUPPRESSED)});
    }
}
