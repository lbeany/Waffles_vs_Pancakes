package dev.redstonefps.gametest;

import java.util.List;

/**
 * The benchmark rigs from docs/TEST_WORLD.md, as the exact commands printed there. The client
 * gametest runs these, so the documented commands are verified to build working contraptions.
 *
 * <p>All coordinates assume a default superflat world (walking surface y = -60) and that you
 * stand near 0 -60 0.
 */
final class TestRigs {
    private TestRigs() {
    }

    /** Rig 1: 1-tick clock wall. 32 x 16 observer pairs that pulse every other game tick. */
    static final List<String> CLOCK_WALL = List.of(
            "fill 0 -60 30 31 -45 30 observer[facing=south]",
            "fill 0 -60 31 31 -45 31 observer[facing=north]");

    /** Rig 1b: powered redstone dust field (33 x 33 dust, kept powered by redstone block stripes). */
    static final List<String> DUST_FIELD = List.of(
            "fill -8 -61 -8 24 -61 24 smooth_stone",
            "fill -8 -60 -8 24 -60 24 redstone_wire",
            "fill -8 -60 -8 24 -60 -8 redstone_block",
            "fill -8 -60 -2 24 -60 -2 redstone_block",
            "fill -8 -60 4 24 -60 4 redstone_block",
            "fill -8 -60 10 24 -60 10 redstone_block",
            "fill -8 -60 16 24 -60 16 redstone_block",
            "fill -8 -60 22 24 -60 22 redstone_block");

    /**
     * Rig 2: 100-lamp display. A 1 Hz torch/repeater clock drives a 10 x 10 floor of lamps, each
     * with dust on top, so all 100 lamps switch on and off every half second.
     */
    static final List<String> LAMP_DISPLAY = List.of(
            "fill 40 -61 -6 54 -60 5 smooth_stone",                    // clean foundation
            "fill 40 -60 -6 54 -60 5 air",
            "setblock 40 -60 0 stone",                                  // block the torch hangs on
            "setblock 42 -60 0 redstone_wire",                          // clock loop
            "setblock 42 -60 1 redstone_wire",
            "setblock 42 -60 2 redstone_wire",
            "setblock 41 -60 2 repeater[facing=east,delay=4]",
            "setblock 40 -60 2 redstone_wire",
            "setblock 40 -60 1 redstone_wire",
            "setblock 43 -60 0 repeater[facing=west]",                  // feed into the display
            "fill 44 -61 -5 53 -61 4 redstone_lamp",
            "fill 44 -60 -5 53 -60 4 redstone_wire",
            "setblock 41 -60 0 redstone_wall_torch[facing=east]");      // last: starts the clock

    /**
     * Rig 2b: fast light display. 100 waxed copper bulbs, each on its own vertical observer clock.
     * A bulb flips on every rising edge, so every bulb toggles its light ~5 times per second.
     */
    static final List<String> BULB_DISPLAY = List.of(
            "fill 60 -61 -5 69 -61 4 observer[facing=up]",
            "fill 60 -60 -5 69 -60 4 observer[facing=down]",
            "fill 60 -59 -5 69 -59 4 waxed_copper_bulb");

    /** Stops rigs 2 and 2b (used before checking that lighting settled correctly). */
    static final List<String> STOP_LIGHT_RIGS = List.of(
            "setblock 41 -60 0 air",
            "fill 60 -61 -5 69 -60 4 grass_block");

    /**
     * Rig 3: piston wall. 100 pistons facing up, each on its own vertical observer clock, so the
     * piston heads extend and retract all the time (each moving head is a moving block).
     */
    static final List<String> PISTON_WALL = List.of(
            "fill 26 -61 0 35 -61 9 observer[facing=up]",
            "fill 26 -60 0 35 -60 9 observer[facing=down]",
            "fill 26 -59 0 35 -59 9 piston[facing=up]");

    /**
     * Rig 1c: toggle spam. 10 note blocks and 10 oak trapdoors, each on its own vertical observer
     * clock: every note block plays (with a note particle) and every trapdoor opens/closes about 5
     * times per second. Within 16 blocks of the rigs 1/1b viewpoint, so the sounds are heard there.
     */
    static final List<String> TOGGLE_SPAM = List.of(
            "fill 0 -61 -20 9 -61 -20 observer[facing=up]",
            "fill 0 -60 -20 9 -60 -20 observer[facing=down]",
            "fill 0 -59 -20 9 -59 -20 note_block",
            "fill 0 -61 -18 9 -61 -18 observer[facing=up]",
            "fill 0 -60 -18 9 -60 -18 observer[facing=down]",
            "fill 0 -59 -18 9 -59 -18 oak_trapdoor");

    /** Rig 4: item spam. 16 droppers fed by a vertical observer clock, each holding 9 item types. */
    static final List<String> ITEM_SPAMMER = List.of(
            "fill 0 -61 -30 15 -61 -30 observer[facing=up]",
            "fill 0 -60 -30 15 -60 -30 observer[facing=down]",
            "fill 0 -59 -30 15 -59 -30 dropper[facing=up]{Items:["
                    + "{Slot:0b,id:\"minecraft:cobblestone\",count:64},{Slot:1b,id:\"minecraft:dirt\",count:64},"
                    + "{Slot:2b,id:\"minecraft:sand\",count:64},{Slot:3b,id:\"minecraft:gravel\",count:64},"
                    + "{Slot:4b,id:\"minecraft:oak_log\",count:64},{Slot:5b,id:\"minecraft:stone\",count:64},"
                    + "{Slot:6b,id:\"minecraft:andesite\",count:64},{Slot:7b,id:\"minecraft:diorite\",count:64},"
                    + "{Slot:8b,id:\"minecraft:granite\",count:64}]}");

    /**
     * Rig 5: TNT spam. 16 dispensers fire TNT up into a sealed water tank (explosions in water break
     * nothing), driven by a vertical observer clock.
     */
    static final List<String> TNT_SPAMMER = List.of(
            "fill -1 -59 -42 16 -54 -38 glass hollow",
            "fill 0 -58 -41 15 -55 -39 water",
            "fill 0 -61 -40 15 -61 -40 observer[facing=up]",
            "fill 0 -60 -40 15 -60 -40 observer[facing=down]",
            "fill 0 -59 -40 15 -59 -40 dispenser[facing=up]{Items:["
                    + "{Slot:0b,id:\"minecraft:tnt\",count:64},{Slot:1b,id:\"minecraft:tnt\",count:64},"
                    + "{Slot:2b,id:\"minecraft:tnt\",count:64},{Slot:3b,id:\"minecraft:tnt\",count:64}]}");

    /** Rig 5b: 400 falling sand blocks (dropped from 30 blocks up). Re-run to repeat. */
    static final List<String> SAND_RAIN = List.of(
            "fill 20 -30 -70 39 -30 -51 sand");
}
