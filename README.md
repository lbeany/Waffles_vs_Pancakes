# AH Tracker (Fabric, Minecraft Java 26.3)

A **client-side, read-only** Fabric mod for the Donut SMP `/ah` (auction house). It reads the chest
screens **you open yourself**, logs prices, and displays information. It never clicks slots, never
buys, never runs commands, and never sends packets.

| Deal highlighting | Tooltip | Flip calculator |
|---|---|---|
| ![](docs/ah-highlights.png) | ![](docs/ah-tooltip.png) | ![](docs/flip-calculator.png) |

*(Screenshots come from a real 26.3 client running test data.)*

## Download

**Ready-made mod:** [`release/ah-tracker-1.0.0.jar`](release/ah-tracker-1.0.0.jar). Open it and click the
**Download raw file** button (the download arrow). Put it in `.minecraft/mods` together with Fabric API for 26.3.

## Versions

| Thing | Version |
|---|---|
| Minecraft | 26.3 (unobfuscated: official Mojang names, no `mappings` line) |
| Java | **25** (required by Minecraft 26.x) |
| Gradle | 9.6.0 (wrapper included) |
| Fabric Loom | 1.17.21 (`net.fabricmc.fabric-loom`, the non-remapping plugin for unobfuscated versions) |
| Fabric Loader | 0.20.1 (newest stable; requires ≥ 0.19.5) |
| Fabric API | 0.167.0+26.3 |
| Mod Menu (optional) | 21.0.1 |
| Cloth Config (optional) | 26.3.161 |

Both Mod Menu and Cloth Config have 26.3 builds, so the mod uses them. Both are **optional**:
without Cloth Config, a built-in settings screen opens instead. Settings are always stored in
`config/ahtracker/config.json`.

## Features

1. **Price logging**: when a chest titled like the AH (`Auction House`, `AH`, ...) is open, each
   listing's name, quantity and price are read from the lore (`$1.5K`, `$2.3M`, `$1B`, `1,250,000`,
   including Donut's small-caps `ᴘʀɪᴄᴇ:` text). Entries go to `config/ahtracker/prices.json` with
   timestamps. If the same listing (item, quantity, price and seller) shows up again within 30
   minutes, it is not counted again. You can change that window.
2. **Price history**: average, lowest and median **unit** price for the last 24 h and the last 7 days.
3. **Deal highlighting**: green outline when a listing is ≥ 20 % below the 24 h median, red when
   it is ≥ 20 % above. Both thresholds, the colours and the minimum sample count are configurable.
4. **Tooltip**: `Avg: $X | Low: $Y | Seen: N times` on any item with history, in the AH or your
   own inventory. On AH listings, it also shows `-25% vs 24h median`. Hold Shift for 7-day stats.
5. **Flip calculator** (**K**): search an item, see 24 h and 7 d stats, the trend and a 7-day chart
   of daily medians, then the profit after AH tax. Buy defaults to the 24 h low and sell to the
   median; you can type your own prices (`1.5k`, `2m`, ...) and a quantity.
6. **Earnings HUD**: net balance change this session, read from chat lines such as
   `You sold X for $Y`, `+$Y`, `You bought X for $Y` and `-$Y`. You can turn it on or off and drag it
   (key binds, flip calculator buttons, or the settings screen).
7. **Config**: Mod Menu + Cloth Config, or the built-in screen plus a JSON file.

## Project structure

```
build.gradle                 Loom build: MC 26.3, Fabric API, compileOnly Mod Menu/Cloth, JUnit tests
gradle.properties            All version numbers in one place (edit here to update)
settings.gradle              Plugin repositories (Fabric maven) + project name
gradlew, gradlew.bat,
gradle/wrapper/*             Gradle 9.6.0 wrapper (no Gradle install needed)
LICENSE                      MIT

src/main/resources/
  fabric.mod.json            Mod metadata: client-only, entrypoints (client + modmenu), mixins, deps
  ahtracker.mixins.json      Mixin config (one client accessor)
  assets/ahtracker/lang/en_us.json   Key-binding / screen titles
  assets/ahtracker/icon.png  Mod icon

src/main/java/dev/ahtracker/
  AhTrackerClient.java       Entry point: loads config + history, registers key binds (K / unbound
                             toggle / unbound move), events, saves history every 30 s and on exit
  parse/AhParser.java        *** ALL regex patterns and text parsing ***: AH title detection, price /
                             seller / quantity lore lines, chat income/expense lines, $1.5K parsing,
                             small-caps normalisation, number formatting, item keys
  data/PriceEntry.java       One logged listing (record) as stored in prices.json
  data/PriceStats.java       Count / average / lowest / median over a list of entries
  data/PriceDatabase.java    In-memory history, de-duplication, pruning, 24 h/7 d stats with
                             caching, daily medians, search, atomic background saving
  feature/AuctionScanner.java   Detects AH screens, rescans when slot contents change (4×/s),
                             logs listings, works out and draws green/red slot outlines
  feature/TooltipHandler.java   Adds the Avg/Low/Seen line (+ % vs median, + Shift 7-day line)
  feature/EarningsTracker.java  Parses chat for money in/out, draws the HUD (Fabric HUD API)
  gui/FlipCalculatorScreen.java Search + stats + trend chart + profit-after-tax calculator
  gui/HudEditScreen.java     Drag the HUD with the mouse; Esc saves
  config/AhConfig.java       Settings POJO + JSON load/save (config/ahtracker/config.json)
  config/ConfigScreens.java  Opens Cloth Config's screen if installed, else the built-in one
  config/ClothConfigScreen.java  Cloth Config screen (only class-loaded when Cloth is present)
  config/SimpleConfigScreen.java Built-in fallback settings screen
  compat/ModMenuIntegration.java Mod Menu "Configure" button (only loaded if Mod Menu present)
  mixin/AbstractContainerScreenAccessor.java  Read-only @Accessor for leftPos/topPos so outlines line
                             up with slots

src/test/java/dev/ahtracker/parse/AhParserTest.java  Unit tests for the parser (./gradlew test)
```

### 26.3 API notes (if you compare with older 1.21.x tutorials)

These were checked against the actual 26.3 jars and are what the code uses:

- `GuiGraphics` is now **`GuiGraphicsExtractor`**. Screens override `extractRenderState(...)`
  instead of `render(...)`, and use `g.text(...)`, `g.centeredText(...)`, `g.outline(...)` and `g.fill(...)`.
- The current screen is **`Minecraft.gui.screen()` / `gui.setScreen(...)`**. `Minecraft.setScreen`
  is gone. F1 state is `mc.gui.hud.isHidden()`.
- Mouse/keyboard handlers take `MouseButtonEvent` / `KeyEvent` objects.
- `KeyMapping` uses a `KeyMapping.Category`, and `InputConstants.Type.KEYSYM` is now `KEYBOARD`.
  Fabric's helper is `KeyMappingHelper.registerKeyMapping` (module `fabric-key-mapping-api-v1`).
- Fabric screen events are `ScreenEvents.afterBackground / afterExtract / afterTick`. The HUD uses
  `HudElementRegistry` with `HudElement.extractRenderState(GuiGraphicsExtractor, DeltaTracker)`.
- `ResourceLocation` is `Identifier`, and item lore is `DataComponents.LORE` → `ItemLore.lines()`.

## Build the .jar

1. **Install a Java 25 JDK**, e.g. [Eclipse Temurin 25](https://adoptium.net/) (Windows/macOS
   installer, or `sudo apt install openjdk-25-jdk` on Ubuntu). Check with `java -version`.
   If you have several JDKs, set `JAVA_HOME` to the 25 one.
2. Open a terminal in this folder (the one containing `gradlew`).
3. Build:
   - Windows: `gradlew.bat build`
   - macOS/Linux: `./gradlew build`

   The first build downloads Gradle 9.6.0, Minecraft 26.3 and the dependencies, which takes a few
   minutes.
4. The mod is at **`build/libs/ah-tracker-1.0.0.jar`**. Ignore the `-sources.jar`.

Optional: `./gradlew test` runs the parser tests, and `./gradlew runClient` starts a dev client with
the mod, Mod Menu and Cloth Config loaded.

## Install

1. Install **Fabric Loader 0.20.1** (or newer) for **Minecraft 26.3** with the installer from
   <https://fabricmc.net/use/installer/>.
2. Open your `.minecraft/mods` folder (`%appdata%\.minecraft\mods` on Windows,
   `~/Library/Application Support/minecraft/mods` on macOS, `~/.minecraft/mods` on Linux).
3. Put in:
   - `ah-tracker-1.0.0.jar` (this mod)
   - **Fabric API** for 26.3 (required): <https://modrinth.com/mod/fabric-api>
   - *(optional)* **Mod Menu** 21.x: <https://modrinth.com/mod/modmenu>
   - *(optional)* **Cloth Config** 26.3.x: <https://modrinth.com/mod/cloth-config>
4. Start the game with the **Fabric** profile, join Donut SMP, and browse `/ah` normally. Prices
   build up as you look at pages; highlights start once an item has 3 samples from the last 24 h.

## Using it

| Action | How |
|---|---|
| Flip calculator | **K** (rebind in Options → Controls → AH Tracker) |
| Toggle / move HUD | Key binds (unbound by default), or the buttons in the flip calculator |
| Settings | Mod Menu → AH Tracker → Configure, or the **Settings** button in the flip calculator |
| Reset session earnings | **Reset session** button in the flip calculator |
| Data files | `.minecraft/config/ahtracker/prices.json` and `config.json` |

## When the server changes its formats

Edit **`src/main/java/dev/ahtracker/parse/AhParser.java`** only:

- `AH_TITLE` / `AH_TITLE_EXCLUDE`: which chest titles count as AH listing pages.
- `PRICE_LINE` (and `PRICE_FALLBACK`), `SELLER_LINE`, `QUANTITY_LINE`: listing lore.
- `CHAT_INCOME` / `CHAT_EXPENSE`: chat lines for the earnings HUD.

All patterns run on normalised text: no colour codes, small caps turned into ASCII, and
case-insensitive matching. Add a test case to `AhParserTest`, run `./gradlew test`, then
`./gradlew build`.

**Tip:** the default AH tax is 5 %. Check the server's real rate and set it in the config.
