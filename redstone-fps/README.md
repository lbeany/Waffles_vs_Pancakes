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

## Status

| # | Feature | Status |
|---|---|---|
| 1 | Chunk section rebuild throttling (fast clocks) | **Done**, tested in game (vanilla + Sodium) |
| 4 | Redstone dust particles | **Done**, tested in game (vanilla + Sodium) |
| 2 | Light update batching | Planned (next) |
| 3 | Piston / moving block rendering | Planned |
| 5 | Rapid-toggle sound and particle spam | Planned |
| 6 | Item entity rendering (grouping) | Planned |
| 7 | TNT and slime contraptions | Planned |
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
./gradlew build             # → build/libs/redstone-fps-0.1.0.jar (also runs the unit tests)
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
| `dust.enabled` | `true` | | Feature #4 on/off (off = vanilla particles) |
| `dust.disableCompletely` | `false` | | No dust particles at all |
| `dust.spawnChancePercent` | `50` | 0–100 | Percent of dust particles kept |
| `dust.maxPerTick` | `100` | 0–1000 (0 = no cap) | Dust particles per client tick |

## F3 overlay and A/B testing

- **F3**: a "Redstone FPS" section appears on the right side, with:
  - `Section rebuilds/s`: distinct sections rebuilt per second (all causes), plus raw dirty marks
  - `Redstone sections/s`: rebuilt immediately / throttled (merged) / released later / pending now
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
│   ├── core/       Feature (toggles + health), RedstoneFpsMixinPlugin (fail-safe), Stats, Compat, Log
│   ├── config/     RfConfig (JSON), ClothConfigScreen
│   ├── compat/     ModMenuIntegration
│   ├── debug/      RedstoneFpsDebugEntry (F3)
│   ├── chunk/      #1 SectionRebuildThrottler (pure logic), RedstoneStateChanges, ChunkRebuildThrottle
│   ├── particle/   #4 DustParticleLimiter
│   └── mixin/
│       ├── chunk/     ClientLevelMixin, LevelExtractorMixin
│       ├── particle/  RedstoneWireBlockMixin
│       └── debug/     LevelExtractorStatsMixin
├── src/test/       JUnit tests for the throttler (./gradlew test)
├── src/gametest/   in-game client test (./gradlew runClientGameTest)
└── docs/TEST_WORLD.md   how to build the benchmark world
```

Planned packages: `light/` (#2), `piston/` (#3), `sound/` (#5), `item/` (#6), `tnt/` (#7),
each with a matching `mixin/<name>/` package.

## Testing done

- `./gradlew build`: 10 JUnit tests for the throttler (coalescing, leading edge, trailing
  edge, off-screen delay, budget/priority order, same-frame dedupe, flush-all).
- `./gradlew runClientGameTest` (vanilla renderer **and** `-PwithSodium`): creates a world, builds
  every rig from [docs/TEST_WORLD.md](docs/TEST_WORLD.md) with the documented commands, and checks
  that each rig works (clock wall and lamps toggle, items/TNT/falling sand appear). It then measures
  with the mod ON and OFF and asserts that both features engage, that the mod OFF changes nothing,
  and that the fail-safe disabled no feature. Latest output (software rendering at ~15-20 FPS, so
  vanilla's own rebuild rate is already capped by the low FPS; the clock wall, dust field and lamp
  display are all on screen):

  ```
  vanilla  mod ON : sectionRebuilds/s=132  redstone throttled/s=13368  dust shown/s=21 suppressed/s=25
  vanilla  mod OFF: sectionRebuilds/s=178
  Sodium   mod ON : sectionRebuilds/s=122  redstone throttled/s=16920  dust shown/s=24 suppressed/s=28
  Sodium   mod OFF: sectionRebuilds/s=183
  ```
  The remaining rebuilds with the mod ON come mostly from the lamp display's **light** updates,
  which is feature #2's job.

## Known limitations

- **Visual latency is the trade-off.** Fast redstone in a throttled section looks up to
  `minIntervalMs` behind (× `offscreenMultiplier` off screen). Logic, timing and what the server
  sees are unaffected. Set `minIntervalMs` to 0 for a build where you need frame-exact visuals.
- Only signal-property changes are throttled. Rebuilds caused by **light** changes (lamps) are
  feature #2; pistons and moving blocks are #3.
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
