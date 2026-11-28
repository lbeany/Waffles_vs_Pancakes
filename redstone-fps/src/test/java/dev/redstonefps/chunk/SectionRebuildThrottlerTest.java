package dev.redstonefps.chunk;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static dev.redstonefps.chunk.SectionRebuildThrottler.Decision.*;
import static org.junit.jupiter.api.Assertions.*;

class SectionRebuildThrottlerTest {
    private static final long MS = 1_000_000L;
    private static final long INTERVAL = 100 * MS;

    /** Every section in view, distance = key (so lower keys are "nearer"). */
    private static final SectionRebuildThrottler.Prioritizer ALL_VISIBLE = new SectionRebuildThrottler.Prioritizer() {
        public double distanceSq(long key) { return key; }
        public boolean inView(long key) { return true; }
    };

    @Test
    void firstChangeRebuildsImmediately() {
        var t = new SectionRebuildThrottler();
        assertEquals(REBUILD_NOW, t.onRedstoneChange(1, 0, INTERVAL));
        assertEquals(0, t.pendingCount());
    }

    @Test
    void changesInsideWindowAreCoalescedIntoOneTrailingRebuild() {
        var t = new SectionRebuildThrottler();
        assertEquals(REBUILD_NOW, t.onRedstoneChange(1, 0, INTERVAL));
        // A 1-tick clock: 10 more toggles inside the window.
        for (int i = 1; i <= 10; i++) {
            assertEquals(DEFERRED, t.onRedstoneChange(1, i * 5 * MS, INTERVAL));
        }
        assertEquals(1, t.pendingCount());

        LongArrayList out = new LongArrayList();
        assertEquals(0, t.flush(60 * MS, INTERVAL, 1, 100, ALL_VISIBLE, out::add), "not due yet");
        assertEquals(1, t.flush(100 * MS, INTERVAL, 1, 100, ALL_VISIBLE, out::add), "due at interval");
        assertEquals(LongArrayList.of(1L), out);
        assertEquals(0, t.pendingCount(), "final state was released, nothing left behind");
    }

    @Test
    void slowClockIsNeverDelayed() {
        var t = new SectionRebuildThrottler();
        for (int i = 0; i < 5; i++) {
            assertEquals(REBUILD_NOW, t.onRedstoneChange(7, i * 200 * MS, INTERVAL));
        }
        assertEquals(0, t.pendingCount());
    }

    @Test
    void offscreenSectionsWaitLongerButAreAlwaysReleased() {
        var t = new SectionRebuildThrottler();
        var offscreen = new SectionRebuildThrottler.Prioritizer() {
            public double distanceSq(long key) { return 0; }
            public boolean inView(long key) { return false; }
        };
        t.onRedstoneChange(3, 0, INTERVAL);
        t.onRedstoneChange(3, 10 * MS, INTERVAL);
        LongArrayList out = new LongArrayList();
        assertEquals(0, t.flush(150 * MS, INTERVAL, 4, 100, offscreen, out::add));
        assertEquals(1, t.flush(400 * MS, INTERVAL, 4, 100, offscreen, out::add));
    }

    @Test
    void budgetReleasesVisibleThenNearestFirst() {
        var t = new SectionRebuildThrottler();
        Set<Long> visible = Set.of(50L, 40L);
        var prio = new SectionRebuildThrottler.Prioritizer() {
            public double distanceSq(long key) { return key; }
            public boolean inView(long key) { return visible.contains(key); }
        };
        for (long k : new long[]{10, 50, 20, 40, 30}) {
            t.onRedstoneChange(k, 0, INTERVAL);      // immediate
            t.onRedstoneChange(k, 1 * MS, INTERVAL); // pending
        }
        LongArrayList out = new LongArrayList();
        // Long enough for off-screen ones too; budget 3 → both visible (nearest first), then nearest off-screen.
        assertEquals(3, t.flush(1000 * MS, INTERVAL, 2, 3, prio, out::add));
        assertEquals(LongArrayList.of(40L, 50L, 10L), out);
        assertEquals(2, t.pendingCount());
        out.clear();
        assertEquals(2, t.flush(1001 * MS, INTERVAL, 2, 3, prio, out::add), "leftovers go next frame");
        assertEquals(LongArrayList.of(20L, 30L), out);
    }

    @Test
    void unthrottledRebuildDropsPending() {
        var t = new SectionRebuildThrottler();
        t.onRedstoneChange(5, 0, INTERVAL);
        t.onRedstoneChange(5, 1 * MS, INTERVAL);
        assertTrue(t.isPending(5));
        t.onUnthrottledRebuild(5, 2 * MS);
        assertFalse(t.isPending(5));
    }

    @Test
    void flushAllReleasesEverything() {
        var t = new SectionRebuildThrottler();
        for (long k = 0; k < 20; k++) {
            t.onRedstoneChange(k, 0, INTERVAL);
            t.onRedstoneChange(k, 1 * MS, INTERVAL);
        }
        LongArrayList out = new LongArrayList();
        assertEquals(20, t.flushAll(out::add));
        assertEquals(20, out.size());
        assertEquals(0, t.pendingCount());
    }

    @Test
    void zeroIntervalMeansNoThrottling() {
        var t = new SectionRebuildThrottler();
        for (int i = 0; i < 10; i++) assertEquals(REBUILD_NOW, t.onRedstoneChange(1, i, 0));
    }

    @Test
    void secondMarkInSameFrameIsFree() {
        var t = new SectionRebuildThrottler();
        t.beginFrame(0, INTERVAL);
        // 26.3 reports one block change through two paths in the same frame.
        assertEquals(REBUILD_NOW, t.onRedstoneChange(1, 1 * MS, INTERVAL));
        assertEquals(ALREADY_DIRTY, t.onRedstoneChange(1, 1 * MS, INTERVAL));
        assertEquals(0, t.pendingCount(), "no extra trailing rebuild");
        // Next frame inside the window: deferred as usual.
        t.beginFrame(16 * MS, INTERVAL);
        assertEquals(DEFERRED, t.onRedstoneChange(1, 17 * MS, INTERVAL));
    }

    @Test
    void vanillaRebuildCountsTowardsInterval() {
        var t = new SectionRebuildThrottler();
        t.beginFrame(0, INTERVAL);
        t.onUnthrottledRebuild(9, 1 * MS); // e.g. a block placed in that section
        assertEquals(ALREADY_DIRTY, t.onRedstoneChange(9, 2 * MS, INTERVAL));
        t.beginFrame(16 * MS, INTERVAL);
        assertEquals(DEFERRED, t.onRedstoneChange(9, 17 * MS, INTERVAL));
    }
}
