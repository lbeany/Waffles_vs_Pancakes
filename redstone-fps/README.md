# Redstone FPS (Fabric, Minecraft Java 26.3)

A **client-side only** Fabric mod that reduces the FPS cost of redstone contraptions. It changes
only **what your client draws, and when**. It never touches game logic, block states, entities,
or packets. It works on any vanilla or modded server, and in singleplayer.

| Mod ON (F3 section on the right) | Mod OFF |
|---|---|
| ![](docs/gametest-on.png) | ![](docs/gametest-off.png) |

*Screenshots from the automated in-game test (`./gradlew runClientGameTest`) on a real 26.3
client: an observer clock wall behind a powered dust field. The sandbox renders on the CPU
(Vulkan/llvmpipe), so FPS values in the screenshots mean nothing.*

## Download

**Ready-made mod:** [`release/redstone-fps-1.0.0.jar`](release/redstone-fps-1.0.0.jar). Put it in
`.minecraft/mods` together with **Fabric API** for 26.3 (Fabric Loader ≥ 0.20.1, Java 25).
Optional: **Mod Menu** + **Cloth Config** for the in-game settings screen, and Sodium.

Defaults to know: dropped items are hidden (#6, rendering only) and everything else is limited
moderately. Press **`]`** in game to switch the whole mod off and on for comparison.

## Status

| # | Feature | Status |
|---|---|---|
| 1 | Chunk section rebuild throttling (fast clocks) | **Done**, tested in game (vanilla + Sodium) |
| 4 | Redstone dust particles | **Done**, tested in game (vanilla + Sodium) |
| 2 | Light update batching | **Done**, tested in game (vanilla + Sodium), lighting verified against the server |
| 3 | Piston / moving block rendering | **Done**, tested in game (vanilla + Sodium), nearest-first verified per frame |
| 5 | Rapid-toggle sound and particle spam | **Done**, tested in game (vanilla + Sodium) |
| 6 | Item entity rendering (hide all by default; grouping, cap, distance, no bobbing) | **Done**, tested in game (vanilla + Sodium) |
| 7 | TNT and slime contraptions | **Done**, tested in game (vanilla + Sodium), nearest-first verified per frame |
| – | F3 overlay, A/B keybind, config screen, fail-safe mixins | **Done** (grows with each feature) |

## Versions

| Thing | Version |
|---|---|
| Minecraft | 26.3 (unobfuscated: official Mojang names, **no `mappings` line**, as in the official template) |
| Java | **25** (required by Minecraft 26.x) |
| Gradle | 9.8.2 (wrapper included) |
| Fabric Loom | 1.19.6 (`net.fabricmc.fabric-loom`, the non-remapping plugin) |
| Fabric Loader | 0.20.1 |
| Fabric API | 0.167.0+26.3 |
| Mod Menu (optional) | 21.0.1 |
| Cloth Config (optional) | 26.3.161 |
| Tested with | Sodium 0.9.4-beta.2 (26.3) |

## Build

```sh
cd redstone-fps
./gradlew build             # → build/libs/redstone-fps-1.0.0.jar (also runs the unit tests)
./gradlew runClient         # dev client with Mod Menu + Cloth Config
./gradlew runClient -PwithSodium        # same, plus Sodium
./gradlew runClientGameTest             # automated in-game test (needs a display or xvfb-run)
./gradlew runClientGameTest -PwithSodium
```

Install: put the jar in `.minecraft/mods` with Fabric API. Mod Menu + Cloth Config are optional
(they provide the config screen). Without them, edit `config/redstonefps.json`.

## Features

### #1 Chunk section rebuild throttling

A 1-tick clock flips block states 20 times per second. Every flip makes the client rebuild the
16×16×16 mesh section around it (plus neighbours), which costs CPU time on the render thread and
upload bandwidth.

- **What gets throttled:** only changes where the block stays the same and *only* signal
  properties change: `power`, `powered`, `lit`, `triggered`, `enabled`, `locked`. That covers dust
  power levels, repeaters, comparators, observers, torches, lamps, droppers/dispensers, hoppers
  and so on. Block placement/removal, wire shape changes, doors, pistons, and anything you do
  yourself (flag "immediate") go straight to vanilla.
- **How:** per section, at most one rebuild per `minIntervalMs`. The first change rebuilds
  **immediately** (slow clocks get no delay at all). Changes inside the window are merged into
  one trailing rebuild. The renderer reads the current block states when it builds, so the
  **latest state is always shown**, and nothing is ever left stale.
- **Priority:** deferred sections in view go first, then nearest first. Off-screen sections wait
  `interval × offscreenMultiplier`. At most `maxFlushPerFrame` are released per frame, so a burst
  cannot cause a frame spike.
- **Hook:** `ClientLevel.sendBlockUpdated → LevelExtractor.blockChanged` and
  `ClientLevel.setBlocksDirty → LevelExtractor.setBlockDirty` (26.3 marks every change through
  both). Deferred sections are released through `LevelExtractor.setSectionDirty(x, y, z)`.
- **Sodium:** Sodium `@Overwrite`s the internal `LevelExtractor.setSectionDirty(IIIZ)` and
  `setBlockDirty(BlockPos, boolean)`, but not the hooks above. We sit upstream of Sodium, and
  the public method we call routes into Sodium's renderer. One code path, no special case.

Expected effect: a section next to a 1-tick clock is rebuilt up to 20×/s in vanilla (once per
game tick). With the default 150 ms it's at most ~6.7×/s, and at 250 ms 4×/s. Off screen it's
less still.

### #2 Light update batching

Every time a lamp, redstone torch or copper bulb flips, the client recalculates light up to 15
blocks around it (`checkBlock` + `runLightUpdates`). Then every section whose light changed is
rebuilt, which can be up to 27 sections per toggle. A blinking display repeats this for every
toggle.

- **Light checks:** for signal-only toggles on the client (same block, only `lit`/`powered`/...
  changed), the light check per position goes through the same leading-edge + merge limiter as
  #1. The first toggle is lit **immediately**. Toggles within `delayMs` are merged into one check
  at the end of the window, released right before the next light pass, in view and nearest first,
  at most `maxChecksPerPass` per pass. A lamp that went on and off inside the window costs one
  check instead of two.
- **Light-driven rebuilds:** `ClientChunkCache.onLightUpdate` marks the section dirty. That call
  now goes through #1's per-section limiter, with #1's interval.
- **Never wrong for long:** the check reads the *current* block state when it runs, so lighting
  always settles to the correct final value. The in-game test stops all light rigs and then
  compares the client's block light with the server's independently computed light at 7,735
  positions: **0 mismatches**, with and without Sodium.
- **Server untouched:** `LevelChunk.setBlockState` is shared with the integrated server. The hook
  only acts when the chunk belongs to a `ClientLevel`. Light data sent by the server is applied
  exactly as in vanilla.
- **Hooks:** `LevelChunk.setBlockState → LevelLightEngine.checkBlock` (wrapped), head/tail of
  `ClientLevel.update` (light pass boundaries), `ClientChunkCache.onLightUpdate →
  LevelExtractor.setSectionDirty` (wrapped). Sodium touches none of them.

### #3 Piston / moving block rendering

While pistons move, every moved block (and each piston head) is a `PistonMovingBlockEntity`.
Unlike terrain, these are meshed and drawn one by one every frame, sliding between start and end.
Flying machines, piston walls and slime contraptions can put thousands on screen.

- **Distance cutoff (`cullDistance`):** moving blocks farther away are not extracted at all. They
  reappear as normal terrain as soon as they stop (a move lasts 2–3 ticks).
- **Count cap (`maxRendered`), nearest first:** after the frame's block entities have been
  extracted, the moving block render states are trimmed to the nearest N. This happens before
  anything is meshed or drawn. The cut is exact for the current frame; the in-game test checks
  every capped frame and finds no frame where a drawn block is farther than a dropped one.
- **Simplified drawing (`simplifyDistance`) and `snapAnimation`:** moving blocks are drawn at
  their final position (offset 0, progress 1) instead of sliding. Beyond `simplifyDistance` by
  default, or everywhere with `snapAnimation`.
- **Hooks:** `BlockEntityRenderDispatcher.tryExtractRenderState → renderer.shouldRender` (cutoff),
  `LevelExtractor.extract` right after the `extractVisibleBlockEntities` call (cap), and the
  offset/progress reads in `PistonHeadRenderer.extractRenderState` (snap). Sodium extracts block
  entities through the same dispatcher into the same list, and the cap hooks the *call site*,
  which still runs when Sodium replaces that method's body. No Sodium special case.
- Rendering only: the block entities, the movement itself, collisions and entity pushing are
  untouched.

### #5 Rapid-toggle sound and particle spam

Redstone-driven blocks make a sound, and sometimes particles, every time they toggle. That
includes doors, trapdoors and fence gates opening/closing, note blocks (plus a note particle),
pistons, dispensers/droppers (plus smoke), copper bulbs, crafters, bells, and redstone torch
burnout. On a fast clock that is hundreds of sound instances per second, each needing a sound
channel and mixing time. Observers are silent; they make the blocks they power spam.

- **Per block position:** at most one toggle sound per `minIntervalMs`. Blocks toggling slower
  than that are never affected; faster ones play at that rate instead of on every toggle.
- **Global cap:** at most `maxSoundsPerTick` toggle sounds start per client tick, world-wide.
- **Particles:** particles spawned *by a block toggle* (while the client processes a block event
  or level event for that position) are limited to one event's worth per block per
  `particleMinIntervalMs`. Torch flames, campfire smoke, #4 dust, explosions and all other
  particles are not touched by this feature.
- **Which sounds:** `block.*` sounds whose id contains door, fence_gate, note_block, piston,
  dispenser, copper_bulb, crafter, redstone_torch, comparator, lever, button, pressure_plate,
  tripwire or bell. Footsteps, mobs, music and so on are never touched.
- **Hooks:** `ClientLevel.playSound(x, y, z, ...)` (private method all positional world sounds go
  through), `ClientLevel.doAddParticle` (only inside an event), and the event contexts
  `ClientPacketListener.handleBlockEvent → ClientLevel.blockEvent` and `ClientLevel.levelEvent →
  LevelEventHandler.levelEvent`. The events themselves (e.g. a piston starting to move) always run
  in full; only their sound/particle output is limited.

### #6 Item entity rendering

Every dropped item is an entity that is extracted and drawn every frame, as up to five item
models. Item farms and dropper/hopper contraptions can keep thousands around.

- **Hide all item entities (`hideAll`, on by default):** dropped items are not drawn at all.
  They are skipped *before* extraction, so neither extraction nor drawing is paid. The entities
  still exist: you can pick them up, hoppers collect them, they despawn normally. The in-game test
  confirms the client still has every item entity while none is drawn.
- With `hideAll` off:
  - **Grouping:** identical items (same item and components) lying in the same cell
    (`groupDistance`, default 1 block) are drawn once, as a bigger stack with an "xN" label showing
    the total count.
  - **Cap:** at most `maxRendered` stacks/groups per frame, nearest first.
  - **Render distance:** items farther than `renderDistance` are not drawn.
  - **No bobbing/spinning:** `disableBobbing` draws items still.
- **Hooks:** in `LevelExtractor.extractVisibleEntities`, the `isEntityVisible` call (hide/distance)
  and the `extractEntity` call (record item states, no bobbing). Grouping and the cap run right
  after the `extractVisibleEntities` call in `extract`, on the frame's entity render state list.
  Sodium does not replace entity extraction.

### #7 TNT and slime contraptions

TNT dupers, world eaters and sand/gravel/concrete machines put hundreds of primed TNT and falling
block entities on screen, and every explosion spawns a burst of particles.

- **Explosion particles (`maxExplosionParticlesPerTick`):** an explosion spawns a blast particle
  (`ClientPacketListener.handleExplosion`), then debris particles over the following ticks
  (`ClientExplosionTracker`), and big explosions an emitter that spawns more puffs for several
  ticks (`HugeExplosionSeedParticle`). All three share one budget per client tick, world-wide.
  Over budget, further explosion particles that tick are skipped. Explosion sounds, knockback
  and all other particles are untouched.
- **Primed TNT / falling blocks (`maxPrimedTnt`, `maxFallingBlocks`):** right after the frame's
  entities are extracted, the primed TNT and falling block render states are each trimmed to the
  nearest N, before anything is drawn (same hook point as #6). The in-game test checks that no
  drawn one is ever farther than a dropped one.
- Rendering only: fuses, explosions, block damage, falling and landing all happen exactly as in
  vanilla.

### #4 Redstone dust particles

Powered dust spawns particles from `RedstoneWireBlock.animateTick`, a client-only display hook.
Big wire fields produce thousands per second.

- `disableCompletely`: skips `animateTick` for dust entirely.
- `spawnChancePercent`: keeps each particle with this probability.
- `maxPerTick`: hard cap per client tick.

## Config options

File: `config/redstonefps.json` (also editable in Mod Menu → Redstone FPS with Cloth Config).
Changes apply instantly.

| Key | Default | Range | Meaning |
|---|---|---|---|
| `enabled` | `true` | | Master switch (also on the A/B key) |
| `debugOverlay` | `true` | | Show the "Redstone FPS" section in F3 |
| `chunk.enabled` | `true` | | Feature #1 on/off |
| `chunk.minIntervalMs` | `150` | 0–500 (file: ≤1000) | Max one redstone rebuild per section per interval. 0 = off |
| `chunk.offscreenMultiplier` | `4` | 1–10 | Off-screen sections wait interval × this |
| `chunk.maxFlushPerFrame` | `64` | 1–512 | Deferred rebuilds released per frame |
| `chunk.nearRadiusSections` | `1` | 0–4 | Sections this close always count as "in view" |
| `light.enabled` | `true` | | Feature #2 on/off |
| `light.delayMs` | `400` | 0–1000 | A toggling light source is recalculated at most once per delay. 0 = off |
| `light.offscreenMultiplier` | `2` | 1–10 | Light sources whose light area is off screen wait delay × this |
| `light.maxChecksPerPass` | `256` | 1–2048 (file: ≤4096) | Deferred light checks released per light pass |
| `light.throttleLightRebuilds` | `true` | | Rate-limit light-driven section rebuilds (uses `chunk.minIntervalMs`) |
| `piston.enabled` | `true` | | Feature #3 on/off |
| `piston.maxRendered` | `256` | 0–2048 (file: ≤4096; 0 = no limit) | Moving blocks drawn per frame, nearest first |
| `piston.cullDistance` | `48` | 8–64 | Moving blocks farther than this (blocks) are not drawn. Vanilla's limit is 64 |
| `piston.simplifyDistance` | `24` | 0–64 (0 = never) | Beyond this, moving blocks are drawn at their final position |
| `piston.snapAnimation` | `false` | | Skip the extend/retract animation everywhere |
| `sound.enabled` | `true` | | Feature #5 on/off |
| `sound.minIntervalMs` | `250` | 0–1000 (file: ≤2000) | One toggle sound per block position per interval |
| `sound.maxSoundsPerTick` | `16` | 0–128 (file: ≤256; 0 = no cap) | Toggle sounds started per client tick, world-wide |
| `sound.limitParticles` | `true` | | Also limit particles spawned by block toggles |
| `sound.particleMinIntervalMs` | `250` | 0–1000 (file: ≤2000) | Toggle particles per block position per interval |
| `item.enabled` | `true` | | Feature #6 on/off (off = vanilla item rendering) |
| `item.hideAll` | `true` | | Do not draw item entities at all. Turn off to use the options below |
| `item.renderDistance` | `32` | 4–128 | Items farther than this (blocks) are not drawn |
| `item.maxRendered` | `256` | 0–2048 (file: ≤4096; 0 = no limit) | Item stacks/groups drawn per frame, nearest first |
| `item.groupItems` | `true` | | Draw identical nearby items as one stack |
| `item.groupDistance` | `1` | 1–4 | Grouping cell size (blocks) |
| `item.showCountLabel` | `true` | | "xN" label above grouped stacks |
| `item.disableBobbing` | `false` | | Draw items without bobbing/spinning |
| `tnt.enabled` | `true` | | Feature #7 on/off |
| `tnt.maxExplosionParticlesPerTick` | `64` | 0–512 (file: ≤4096; 0 = no cap) | Explosion particles per client tick, world-wide |
| `tnt.maxPrimedTnt` | `64` | 0–1024 (file: ≤4096; 0 = no limit) | Primed TNT drawn per frame, nearest first |
| `tnt.maxFallingBlocks` | `128` | 0–2048 (file: ≤4096; 0 = no limit) | Falling blocks drawn per frame, nearest first |
| `dust.enabled` | `true` | | Feature #4 on/off (off = vanilla particles) |
| `dust.disableCompletely` | `false` | | No dust particles at all |
| `dust.spawnChancePercent` | `50` | 0–100 | Percent of dust particles kept |
| `dust.maxPerTick` | `100` | 0–1000 (0 = no cap) | Dust particles per client tick |

## F3 overlay and A/B testing

- **F3**: a "Redstone FPS" section appears on the right side, with:
  - `Section rebuilds/s`: distinct sections rebuilt per second (all causes), plus raw dirty marks
  - `Redstone sections/s`: rebuilt immediately / throttled (merged) / released later / pending now
  - `Light sources/s`: toggles → light checks actually computed (now + released later), batched, pending
  - `Light section changes/s`: sections whose light changed, and how many rebuilds were throttled
  - `Moving block draws/s`: drawn (and in the last frame), culled by distance, dropped by the cap, snapped
  - `Toggle sounds/s`: requested, muted by the per-block limit, muted by the per-tick cap; toggle
    particles shown / suppressed
  - `Item entities/s`: drawn (and in the last frame), hidden, grouped, culled by distance, over the cap
  - `Explosion particles/s`: shown / suppressed; primed TNT and falling blocks drawn (last frame) and culled/s
  - `Dust particles/s`: shown / suppressed
  - a warning line for any feature disabled by the fail-safe

  It is a normal 26.3 debug entry (`redstonefps:stats`), so you can also pin or hide it in
  F3 + F6. The `debugOverlay` option switches it on or off.
- **A/B key**: `]` (rebindable under Controls → Redstone FPS) flips the master switch instantly
  and shows "Redstone FPS: ON/OFF" above the hotbar. Turning it off releases all deferred
  rebuilds at once, so you immediately see true vanilla behaviour.

## Fail-safe design

- The mixin config is `"required": false` with `defaultRequire: 0`: a missing target never
  crashes the game.
- `RedstoneFpsMixinPlugin` checks every mixin. If a target class is missing, an `@Inject` found
  no injection point, or the code that a `@WrapOperation` wraps has gone (a Minecraft update, or
  another mod rewrote it), **only that feature** is disabled. The log gets a warning like
  `Feature 'Chunk rebuild throttling' disabled: ...`, and F3 shows it.
- Every mixin handler checks `Feature.active()` and otherwise falls through to vanilla.

## Project structure

```
redstone-fps/
├── build.gradle / gradle.properties / settings.gradle   (official template layout)
├── src/main/resources/
│   ├── fabric.mod.json            environment "client"
│   ├── redstonefps.mixins.json    client mixins only, fail-safe plugin
│   └── assets/redstonefps/        lang + icon
├── src/main/java/dev/redstonefps/
│   ├── RedstoneFpsClient.java     entrypoint: config, A/B keybind, F3 entry, tick hooks
│   ├── core/       Feature (toggles + health), RedstoneFpsMixinPlugin (fail-safe), Stats, Compat, Log,
│   │               CoalescingThrottler (shared limiter), CameraView, RedstoneStateChanges
│   ├── config/     RfConfig (JSON), ClothConfigScreen
│   ├── compat/     ModMenuIntegration
│   ├── debug/      RedstoneFpsDebugEntry (F3)
│   ├── chunk/      #1 ChunkRebuildThrottle
│   ├── light/      #2 LightUpdateBatcher
│   ├── piston/     #3 MovingBlockLimiter
│   ├── sound/      #5 ToggleEffectLimiter
│   ├── item/       #6 ItemEntityLimiter
│   ├── tnt/        #7 TntLimiter
│   ├── particle/   #4 DustParticleLimiter
│   └── mixin/
│       ├── chunk/     ClientLevelMixin, LevelExtractorMixin
│       ├── light/     LevelChunkMixin, ClientLevelLightMixin, ClientChunkCacheMixin
│       ├── piston/    BlockEntityRenderDispatcherMixin, LevelExtractorPistonMixin, PistonHeadRendererMixin
│       ├── sound/     ClientLevelSoundMixin, ClientPacketListenerMixin
│       ├── item/      LevelExtractorItemMixin
│       ├── tnt/       ClientPacketListenerExplosionMixin, ClientExplosionTrackerMixin,
│       │              HugeExplosionSeedParticleMixin, LevelExtractorTntMixin
│       ├── particle/  RedstoneWireBlockMixin
│       └── debug/     LevelExtractorStatsMixin
├── src/test/       JUnit tests for the shared limiter (./gradlew test)
├── src/gametest/   in-game client test (./gradlew runClientGameTest)
└── docs/TEST_WORLD.md   how to build the benchmark world
```

All seven feature packages are in place, each with a matching `mixin/<name>/` package.

## Testing done

- `./gradlew build`: 10 JUnit tests for the shared limiter (coalescing, leading edge, trailing
  edge, off-screen delay, budget/priority order, same-frame dedupe, flush-all).
- `./gradlew runClientGameTest` (vanilla renderer **and** `-PwithSodium`): creates a world, builds
  every rig from [docs/TEST_WORLD.md](docs/TEST_WORLD.md) with the documented commands, and checks
  that each rig works (clock wall and lamps toggle, items/TNT/falling sand appear). It then measures
  with the mod ON and OFF and asserts that both features engage, that the mod OFF changes nothing,
  and that the fail-safe disabled no feature. It also stops the light rigs and checks that the
  client's lighting matches the server's. Latest output (software rendering at ~15-20 FPS, so
  vanilla's own rebuild rate is already capped by the low FPS; all redstone rigs on screen):

  ```
  vanilla  mod ON : sectionRebuilds/s=149  redstone throttled/s=20875  dust shown/s=31 suppressed/s=25
                    light: 493 toggles/s -> 357 checks/s, light rebuilds 48/s of which 27 throttled
  vanilla  mod OFF: sectionRebuilds/s=234  light: 474 toggles/s -> 474 checks/s, light rebuilds 72/s
  light settled: 7735 positions compared, 0 mismatches

  Sodium   mod ON : sectionRebuilds/s=160  redstone throttled/s=23166  dust shown/s=32 suppressed/s=33
                    light: 499 toggles/s -> 423 checks/s, light rebuilds 66/s of which 25 throttled
  Sodium   mod OFF: sectionRebuilds/s=240  light: 472 toggles/s -> 472 checks/s, light rebuilds 77/s
  light settled: 7735 positions compared, 0 mismatches
  ```
  In the slow test client the game runs below 20 ticks/s, so the bulbs toggle less often than
  on real hardware. At a full 20 TPS each bulb toggles 5×/s and the 400 ms delay halves its checks.

  Moving blocks (rig 3, a 100-piston wall 25–40 blocks away, each limit tested on its own):

  ```
                      vanilla                                   Sodium
  no limits:          1440 draws/s, 100 per frame               2064 draws/s, 100 per frame
  cap 10:             max 10 per frame, nearest first 35/35     max 10 per frame, nearest first 39/39
  cutoff 16 blocks:   0 drawn, 1797/s culled                    0 drawn, 2349/s culled
  snap:               every draw snapped (1488/s)               every draw snapped (2377/s)
  ```

  Toggle spam (rig 1c: 10 note blocks + 10 trapdoors on observer clocks, ~12 blocks away):

  ```
                                  vanilla                          Sodium
  defaults, mod ON:               108 sounds/s -> 69 played        109 sounds/s -> 69 played
  mod OFF:                        87 sounds/s, all played          88 sounds/s, all played
  particles, 1/block/s:           10 shown/s, 20 suppressed/s      10 shown/s, 30 suppressed/s
  cap 3 sounds/tick:              max 3 per tick                   max 3 per tick
  ```
  With the defaults (250 ms), most muted sounds here are trapdoor *close* sounds (100 ms after
  open). The slow test client fires each note block every ~350 ms, slower than the default, so
  the particle limit is checked with 1 s. At a real 20 TPS the note blocks fire every 200 ms
  and the default limit halves them.

  Item entities (rig 4 seen from its viewpoint, ~140-220 items in view, each setting on its own):

  ```
                              vanilla                               Sodium
  hide all (default):         0 drawn, 3058/s hidden                0 drawn, 3433/s hidden
  mod OFF:                    225 per frame drawn                   213 per frame drawn
  grouping (hideAll off):     179 per frame, 792/s merged           173 per frame, 870/s merged
  cap 20:                     max 20 per frame                      max 20 per frame
  render distance 4:          0 drawn                               0 drawn
  ```

  TNT and falling blocks (rig 5 refilled + rig 5b sand rain, viewed from above, each setting on
  its own):

  ```
                              vanilla                                 Sodium
  no limits:                  2204 expl. particles/s,                 2054 expl. particles/s,
                              224 TNT + 400 falling per frame         224 TNT + 400 falling per frame
  caps 10/tick, 10, 20:       max 10 particles/tick, 10 TNT,          max 10 particles/tick, 10 TNT,
                              20 falling; nearest first 24/24         20 falling; nearest first 25/25
  mod OFF:                    nothing limited                         nothing limited
  ```

## Known limitations

- **Visual latency is the trade-off.** Fast redstone in a throttled section looks up to
  `minIntervalMs` behind (× `offscreenMultiplier` off screen). Logic, timing and what the server
  sees are unaffected. Set `minIntervalMs` to 0 for a build where you need frame-exact visuals.
- Only signal-property changes are throttled by #1. Pistons are covered by #3.
- **#3 hides or simplifies moving blocks, by design.** Beyond `cullDistance` a moving block is
  invisible for the 2–3 ticks it moves. Over the cap, the farthest ones are. Beyond
  `simplifyDistance` they jump instead of sliding. Close up and under the cap, everything looks
  vanilla. The cap saves meshing and drawing; the (cheap) extraction still runs for every moving
  block within the cutoff.
- **Light can lag the lamp texture.** A rapidly blinking light source's glow can be up to
  `light.delayMs` (× `offscreenMultiplier` off screen) behind its texture. Light that changes
  because a block was placed or broken is never delayed. Light sources toggling slower than the
  delay (e.g. a 1 Hz lamp display) see no delay and no batching. For those, the gain comes from
  the light-driven rebuild limit.
- **#5 can mute sounds you might want.** On a fast clock you hear every other toggle (or less)
  instead of every toggle, and the per-tick cap can mute distant toggles while many play at
  once. Player-caused toggles at normal speed are unaffected. Set `sound.minIntervalMs` to 0
  and `maxSoundsPerTick` to 0 to switch both limits off.
- **#6 hides dropped items by default**, as requested. You will not see items on the ground
  (including your own drops) until you turn `item.hideAll` off or press `]`. Grouping only merges
  items in the same cell, so two identical items on either side of a cell border stay separate.
  The cap and grouping save drawing; extraction still runs for items that are not hidden or out
  of range.
- **#7 thins out explosions and hides far TNT / falling blocks.** With many simultaneous
  explosions, some (or most) blasts show fewer particles. Over the caps, the farthest primed TNT
  and falling blocks are not drawn while they exist. Set the sliders to 0 for vanilla visuals.
- Mods that replace the light engine and remove the `checkBlock` call in
  `LevelChunk.setBlockState` disable feature #2 through the fail-safe (logged, nothing breaks).
- Rebuilds are counted when a section is marked dirty. With Sodium, some of Sodium's internal
  paths are not seen by the raw "dirty marks" figure. The distinct "rebuilds/s" figure covers
  all redstone-related paths.
- The dust counters only count while feature #4 is active.
- Not yet measured on real GPUs. The in-game tests ran with software rendering, which caps FPS
  (and therefore vanilla's own rebuild rate). On real hardware with high FPS the difference is
  larger. Please measure with the [test world](docs/TEST_WORLD.md).
- **Iris is untested.** Iris 1.11.7 for 26.3 (with its pinned Sodium 0.9.2) requires OpenGL,
  which the test sandbox cannot provide. Iris renders terrain through Sodium's pipeline, so the
  same hooks should apply; `./gradlew runClient -PwithIris` is there to check on a real machine.
