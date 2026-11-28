# Test world: measuring Redstone FPS

A reproducible benchmark world with stress rigs for each feature, so you can measure FPS with and without the
mod. All commands below are **verified**: the automated client test
(`./gradlew runClientGameTest`, see `src/gametest/.../TestRigs.java`) runs exactly these commands
in a fresh world and checks that each rig works (clocks toggle, lamps flicker, entities appear).

## 1. Create the world

- Singleplayer → Create New World → **Game Mode: Creative**, **World Type: Superflat**
  (default "Classic Flat" preset; the walking surface is y = -60), cheats on.
- Then run:

```mcfunction
/gamerule advance_time false
/time set day
/gamerule spawn_mobs false
```

  (The automated test also uses these gamerule names, so they are correct for 26.3.)
- Video settings for measuring: Render Distance 12, **Max Framerate: Unlimited**, VSync **off**.
  Keep the same window size for every run.

The rigs are spread out around 0 -60 0 so you can measure them one at a time. Build only the
rig you are measuring, or stand so that only it is on screen.

## 2. The rigs

### Rig 1: 1-tick clock wall (feature #1)

512 observer pairs (32 wide × 16 high). Each pair re-triggers itself forever, so every observer
flips its `powered` state every other game tick. That is the worst case for chunk section rebuilds.

```mcfunction
/fill 0 -60 30 31 -45 30 observer[facing=south]
/fill 0 -60 31 31 -45 31 observer[facing=north]
```

To stop it: `/fill 0 -60 30 31 -45 31 air`.

### Rig 1b: powered dust field (feature #4)

33 × 33 redstone dust, kept powered by stripes of redstone blocks: lots of dust particles.

```mcfunction
/fill -8 -61 -8 24 -61 24 smooth_stone
/fill -8 -60 -8 24 -60 24 redstone_wire
/fill -8 -60 -8 24 -60 -8 redstone_block
/fill -8 -60 -2 24 -60 -2 redstone_block
/fill -8 -60 4 24 -60 4 redstone_block
/fill -8 -60 10 24 -60 10 redstone_block
/fill -8 -60 16 24 -60 16 redstone_block
/fill -8 -60 22 24 -60 22 redstone_block
```

**Viewpoint for rigs 1 and 1b:** `/tp @s 8 -50 -12 0 20` (stand on a block, e.g.
`/fill 6 -51 -14 10 -51 -10 glass`). Both rigs fill the view. This is the view in the README
screenshots.

### Rig 1c: note block and trapdoor spam (feature #5)

10 note blocks and 10 oak trapdoors, each on its own vertical observer clock. Each note block plays
(with a note particle) and each trapdoor opens and closes about 5 times per second.

```mcfunction
/fill 0 -61 -20 9 -61 -20 observer[facing=up]
/fill 0 -60 -20 9 -60 -20 observer[facing=down]
/fill 0 -59 -20 9 -59 -20 note_block
/fill 0 -61 -18 9 -61 -18 observer[facing=up]
/fill 0 -60 -18 9 -60 -18 observer[facing=down]
/fill 0 -59 -18 9 -59 -18 oak_trapdoor
```

**Viewpoint:** the rigs 1/1b viewpoint (it is about 12 blocks away; block sounds are only sent
to players within 16 blocks). Turn sound on and compare with `]`. To stop it:
`/fill 0 -61 -20 9 -60 -18 grass_block`.

### Rig 2: 100-lamp display (feature #2, light-driven rebuilds)

A 1 Hz torch/repeater clock (2-tick torch + 8-tick repeater per half period) drives a 10 × 10 floor
of redstone lamps, each with dust on top. All 100 lamps switch every half second, and every switch
is a light update. Place the torch last; it starts the clock.

```mcfunction
/fill 40 -61 -6 54 -60 5 smooth_stone
/fill 40 -60 -6 54 -60 5 air
/setblock 40 -60 0 stone
/setblock 42 -60 0 redstone_wire
/setblock 42 -60 1 redstone_wire
/setblock 42 -60 2 redstone_wire
/setblock 41 -60 2 repeater[facing=east,delay=4]
/setblock 40 -60 2 redstone_wire
/setblock 40 -60 1 redstone_wire
/setblock 43 -60 0 repeater[facing=west]
/fill 44 -61 -5 53 -61 4 redstone_lamp
/fill 44 -60 -5 53 -60 4 redstone_wire
/setblock 41 -60 0 redstone_wall_torch[facing=east]
```

**Viewpoint:** `/tp @s 48 -45 -14 0 45`.

This display toggles slower than the default 400 ms light delay, so it mostly measures the
*light-driven rebuild* limit. Rig 2b measures the light *check* batching.

### Rig 2b: fast copper bulb display (feature #2)

100 waxed copper bulbs, each on its own vertical observer clock. A copper bulb flips on every
rising edge, so each bulb toggles its light about 5 times per second (500 light updates/s).

```mcfunction
/fill 60 -61 -5 69 -61 4 observer[facing=up]
/fill 60 -60 -5 69 -60 4 observer[facing=down]
/fill 60 -59 -5 69 -59 4 waxed_copper_bulb
```

**Viewpoint:** `/tp @s 64 -45 -14 0 45`. To stop it: `/fill 60 -61 -5 69 -60 4 grass_block`
(the bulbs keep their last state).

The automated test also stops rigs 2 and 2b this way, waits 2 s, and checks that the client's
block light equals the server's at every position around both displays.

### Rig 3: piston wall (feature #3, moving blocks)

100 pistons facing up, each on its own vertical observer clock, so all piston heads extend and
retract constantly. Every moving head is a moving block entity (about 100 on screen at all times).

```mcfunction
/fill 26 -61 0 35 -61 9 observer[facing=up]
/fill 26 -60 0 35 -60 9 observer[facing=down]
/fill 26 -59 0 35 -59 9 piston[facing=up]
```

**Viewpoint:** the rigs 1/1b viewpoint (`/tp @s 8 -50 -12 0 20`) has the wall 25–40 blocks away,
which is how the automated test uses it. Turn on F3 and watch "Moving block draws/s" while you
change the #3 sliders. To stop it: `/fill 26 -61 0 35 -60 9 grass_block`.

### Rig 3b: flying machines (feature #3, optional)

Not command-built (pistons need a correctly ordered build). Use any standard one-way slime
flying machine. For example, the common 2-piston engine: a sticky piston and a normal piston
facing opposite ways, joined by slime blocks, with an observer that fires the second piston.
Build a row of **10 machines side by side** at 70 -55 0 heading +x, add a few slime blocks with
extra blocks attached to each (more moving blocks), and start them all at once by placing a
block in front of the observers. For a repeatable test, run them inside a 100-block long
corridor of obsidian so they stop at the same place each time.

**Viewpoint:** stand at 75 -50 -15 looking at the row as it passes.

### Rig 4: big item farm (feature #6, item entities)

16 droppers on a vertical observer clock, each holding 9 different items (different items do not
merge), throw ~80 items/s into the air. About 9,000 items in total. Items despawn after 5 minutes.

```mcfunction
/fill 0 -61 -30 15 -61 -30 observer[facing=up]
/fill 0 -60 -30 15 -60 -30 observer[facing=down]
/fill 0 -59 -30 15 -59 -30 dropper[facing=up]{Items:[{Slot:0b,id:"minecraft:cobblestone",count:64},{Slot:1b,id:"minecraft:dirt",count:64},{Slot:2b,id:"minecraft:sand",count:64},{Slot:3b,id:"minecraft:gravel",count:64},{Slot:4b,id:"minecraft:oak_log",count:64},{Slot:5b,id:"minecraft:stone",count:64},{Slot:6b,id:"minecraft:andesite",count:64},{Slot:7b,id:"minecraft:diorite",count:64},{Slot:8b,id:"minecraft:granite",count:64}]}
```

The dropper command is longer than the 256 characters chat allows. Paste it into a command
block instead (`/give @s command_block`, place it, paste without the leading `/`, set it to
"Always Active"), then break the block. Refill: trigger it again.

Note: the mod hides item entities by default (#6 `hideAll`). To compare grouping, the cap and
render distance, turn `hideAll` off in the config; to compare with vanilla, press `]`. **Viewpoint:** `/tp @s 8 -55 -18 180 30`.

### Rig 5: TNT duper (feature #7, TNT entities and explosion particles)

16 dispensers on a vertical observer clock fire TNT straight up into a sealed water tank. TNT that
explodes in water breaks no blocks, so the rig runs until the 4,096 TNT run out, about 50 s at
~80 TNT/s. This produces the same entity and particle load as a real TNT duper without the
build effort.

```mcfunction
/fill -1 -59 -42 16 -54 -38 glass hollow
/fill 0 -58 -41 15 -55 -39 water
/fill 0 -61 -40 15 -61 -40 observer[facing=up]
/fill 0 -60 -40 15 -60 -40 observer[facing=down]
/fill 0 -59 -40 15 -59 -40 dispenser[facing=up]{Items:[{Slot:0b,id:"minecraft:tnt",count:64},{Slot:1b,id:"minecraft:tnt",count:64},{Slot:2b,id:"minecraft:tnt",count:64},{Slot:3b,id:"minecraft:tnt",count:64}]}
```

Rig 5b: falling blocks, 400 sand blocks dropped from 30 blocks up (repeat as needed):

```mcfunction
/fill 20 -30 -70 39 -30 -51 sand
```

**Viewpoint:** `/tp @s 8 -50 -52 0 25` for the TNT tank, `/tp @s 30 -45 -80 0 20` for the sand.
The automated test watches both at once from `/tp @s 18 -35 -82 0 35` (stand on a block,
e.g. `/fill 16 -36 -84 20 -36 -80 glass`), refilling the dispensers and dropping sand again for
each measurement.

## 3. How to measure

1. Build one rig and go to its viewpoint. Open F3 (or F3 + 2 for the frame time chart).
2. Wait 10 s for things to settle.
3. Note the FPS (top left of F3) over 30 s; take the average, or the 1% low from the chart.
4. Press **`]`** (A/B key). "Redstone FPS: OFF" appears and the mod behaves like vanilla.
   Repeat step 3.
5. Alternate ON/OFF three times and average.

Also note the "Redstone FPS" section on the right of F3. It shows *why* the FPS changed:
section rebuilds per second, how many were throttled, dust particles suppressed, and so on.

Tips:

- In singleplayer the integrated server shares your CPU. For cleaner numbers, run the same rigs
  on a local dedicated server, which also proves the mod is client-only.
- With Sodium, compare against Sodium alone (mod OFF via `]`), not against vanilla.
- Results depend heavily on FPS. Vanilla rebuilds a section at most once per frame, so the higher
  your FPS, the more rebuilds the throttle saves.
