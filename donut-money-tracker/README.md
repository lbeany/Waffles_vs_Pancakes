# Donut Money Tracker (Fabric, Minecraft Java 26.3)

A **client-side, read-only** Fabric mod for **Donut SMP**. It reads the chat messages, sidebar
scoreboard and tab list your client already receives, and records:

- payments you **send** (after `/pay <player> <amount>`),
- payments you **receive**,
- your **balance** (from `/bal` output, the scoreboard or the tab list).

It then shows a balance chart, stats, a searchable history, top players, money goals and a movable
HUD. It **never** sends chat messages, commands or packets, and it never automates anything.

| Balance chart | History | Top players |
|---|---|---|
| ![](docs/chart.png) | ![](docs/history.png) | ![](docs/top-players.png) |
| **Settings** | **Goal** | **Pattern test box** |
| ![](docs/settings-general.png) | ![](docs/settings-goal.png) | ![](docs/settings-patterns.png) |

![HUD edit mode](docs/hud-edit.png)

*(Screenshots are from a real 26.3 client running test data.)*

## Download

**Ready-made jar:** [`release/donut-money-tracker-1.0.0.jar`](release/donut-money-tracker-1.0.0.jar).
Put it in `.minecraft/mods` together with Fabric API for 26.3. You can also build it yourself
(see below).

## Versions

| Thing | Version |
|---|---|
| Minecraft | 26.3 (unobfuscated: official Mojang names, no `mappings` line) |
| Java | **25** |
| Gradle | 9.6.0 (wrapper included) |
| Fabric Loom | 1.17.21 (`net.fabricmc.fabric-loom`, the non-remapping plugin) |
| Fabric Loader | 0.20.1 (works with ≥ 0.19.5) |
| Fabric API | 0.167.0+26.3 |
| Mod Menu (optional) | 21.0.1 |

All version numbers are in `gradle.properties`.

**Cloth Config is not used.** The settings need things Cloth can't do well (a live regex test box,
goal setup with completed-goal history, clear/export buttons), so the mod has its own settings
screen. Mod Menu is optional: if it's installed, its **Configure** button opens the same screen.

## Build the .jar

1. **Install a Java 25 JDK**, e.g. [Eclipse Temurin 25](https://adoptium.net/) (Windows/macOS
   installer, or `sudo apt install openjdk-25-jdk` on Ubuntu). Check with `java -version`.
   If you have more than one JDK, set `JAVA_HOME` to the 25 one.
2. Open a terminal in this folder (`donut-money-tracker/`, the one that contains `gradlew`).
3. Build:
   - Windows: `gradlew.bat build`
   - macOS/Linux: `./gradlew build`

   The first build downloads Gradle 9.6.0, Minecraft 26.3 and the dependencies, which takes a few
   minutes.
4. The mod is **`build/libs/donut-money-tracker-1.0.0.jar`**.

Optional: `./gradlew test` runs the unit tests for the amount parser and the default patterns.
`./gradlew runClient` starts a development client with the mod (and Mod Menu) loaded.

## Install

1. Install **Fabric Loader** (0.19.5 or newer) for **Minecraft 26.3** with the installer from
   <https://fabricmc.net/use/installer/>.
2. Put these in `.minecraft/mods` (`%appdata%\.minecraft\mods` on Windows,
   `~/Library/Application Support/minecraft/mods` on macOS, `~/.minecraft/mods` on Linux):
   - `donut-money-tracker-1.0.0.jar`
   - **Fabric API** for 26.3 (required): <https://modrinth.com/mod/fabric-api>
   - *(optional)* **Mod Menu**: <https://modrinth.com/mod/modmenu>
3. Start the game with the Fabric profile and join `donutsmp.net`.

## Using it

| What | How |
|---|---|
| Settings | **M** (rebind it in Options → Controls → Donut Money Tracker) or Mod Menu → Configure |
| Tracker (chart, stats, history) | Open chat (**T**) and click the HUD button, use **Open tracker** in settings, or bind the "Open tracker" key (unbound by default) |
| Move / resize / recolour the HUD | **Edit HUD** in the settings or tracker screen |
| Your balance on the chart | Run `/bal` once in a while. If your balance is on the scoreboard or tab list, it's read automatically |

### Tracker screen

The tracker is a floating window over the game, so it can go anywhere on the screen:

- **Move it**: drag the title bar.
- **Resize it**: drag the grip in the bottom-right corner (minimum 330×190).
- **Reset it**: double-click the title bar to go back to the default size, centred.
- **Close it**: the **×** button or Esc.

Its position and size are saved in `config.json` (`trackerWindow`) and kept between sessions. If
you change the window size or GUI scale, it's moved back onto the screen automatically. In a
narrow window, the History tab hides the "Balance after" column.

- **Chart** tab: your balance over time. Green squares are payments you received, red ones are
  payments you sent. Hover one to see the player, amount and time. The active goal is a dashed gold
  line. On the right: total received, total sent and net for the range, plus your balance, the
  balance change over the range, today's change and goal progress.
- **History** tab: every payment in the range, newest first. Type in the search box to filter by
  player name. Scroll with the mouse wheel.
- **Top players** tab: who you paid the most, and who paid you the most.
- Range buttons: **1h, 24h, 7d, 30d, All**. They apply to all three tabs.

If you haven't run `/bal` yet and there's no balance on the scoreboard, the chart shows the running
total of your payments instead and says so.

### HUD

- **Tracker button**: shows "Money Tracker", plus your balance and today's change (each can be
  turned off). Click it while chat is open to open the tracker.
- **Goal bar**: `Elytra fund` / `32.4M / 50M — 64%` / `$17.6M to go`.

In **Edit HUD**: drag a widget to move it. Drag the square in its bottom-right corner, or use the
**Size** slider, to resize it. Use the hue strip, the swatches or the hex box (`#1E3A5F`) to
recolour it, and the **Opacity** slider for transparency. **Panel ▲/▼** moves the control panel
if it covers a widget. Press **Done** or Esc to save.

### Goals

Open **Settings → Goal**, enter an amount (`50M`, `2.5B`, `750,000`) and an optional name, then pick
the progress mode:

- **Total balance**: progress is your whole balance.
- **Earned since set**: progress is your balance now minus your balance when you set the goal. If
  your balance isn't known yet, it uses the first balance seen afterwards; until then it counts
  payments received minus payments sent.

When you reach the goal, a toast pops up and the challenge-complete sound plays. The goal then
moves to the **Completed goals** list with its date, and you can set a new one. The goal alert
always shows; the **Notifications** toggle only controls the toasts for each payment.

### Settings

- **General**: turn each feature on or off: tracking sent payments, tracking received payments,
  balance tracking (with scoreboard and tab list reading as sub-options), chart markers, the HUD,
  the goal bar, notifications, the balance/today lines of the HUD, and "HUD only on Donut".
- **Goal**: see above.
- **Patterns**: edit the regex patterns (see below) and test them.
- **Data**: the server addresses to track on, **Export history to CSV**, and **Clear history...**
  (asks for confirmation first).

## Fixing patterns when the server changes its messages

Every message type has a list of regex patterns (up to 5 in the settings screen; the config file
can hold more). The first pattern that matches wins.

| List | Must contain | Default examples it matches |
|---|---|---|
| Sent | `(?<player>...)` and `(?<amount>...)` | `You paid Steve $1.5M.` · `You sent $2B to Alex` |
| Received | `(?<player>...)` and `(?<amount>...)` | `Steve paid you $1.5M.` · `You received $500 from Alex` |
| Balance (chat) | `(?<amount>...)` | `Balance: $12.3M` · `Your balance is $1,234,567` · `You have $5.5B` |
| Scoreboard/Tab | `(?<amount>...)` | `Money: 1.2M` · `$ Balance 12,345` |

Rules:

- Matching ignores case, and runs on the text **after** colour codes are removed and Donut's
  small-caps letters (`ᴘᴀɪᴅ`) are turned into normal letters.
- Payment patterns start with `^` on purpose: a fake "Steve paid you $1B" typed in chat by another
  player starts with their name or rank, so it doesn't match. Only server (system) messages are
  read, never signed player chat.
- Amounts can use `K`, `M`, `B`, `T` and commas: `1.5M` = 1,500,000.

How to fix one: copy the real message from chat into the **test box** at the bottom of the
Patterns tab. It shows which pattern matched and the player and amount it read, or "No pattern
matched". Edit a pattern until it matches. A ✔ or ✘ next to each box shows whether it's valid.
Changes save immediately. **Reset to defaults** restores the built-in patterns for that list.

If you edit `config.json` by hand, backslashes have to be doubled (`\\$`, `\\s`).

**I couldn't check the exact wording of Donut SMP's current payment messages, so check the
defaults against your real chat with the test box the first time you play.**

## Where data is stored

```
.minecraft/config/donutmoney/
  config.json                      settings, patterns, HUD positions/sizes/colours
  accounts/<minecraft-uuid>/
    history.json                   payments + balance readings for that account
    goals.json                     active goal + completed goals
  exports/<name>-<date>.csv        CSV exports
```

Each Minecraft account gets its own folder, so alts don't mix. Files are written every 30 seconds
when something changed, and when you disconnect or quit. Each write goes to a temporary file that is
then renamed, so a crash can't corrupt the old file.

**Transaction format** (history.json):

```json
{ "time": 1764432000000, "type": "RECEIVED", "player": "Steve", "amount": 1500000.0, "balanceAfter": 33900000.0 }
```

`balanceAfter` is your last known balance plus or minus the payment. It's empty if your balance
wasn't known yet.

**CSV columns:** `timestamp,date,type,player,amount,balance_after`

## How the balance is kept accurate

The scoreboard usually shows rounded values (`1.23M`). The mod works out how precise each reading is
(`1.23M` = ±5,000) and ignores a reading that agrees with the balance it already tracked from
payments. That way a rounded scoreboard doesn't overwrite an exact balance, and real changes from
selling, the auction house and so on still show up.

## Tracking only on Donut SMP

Tracking runs only while the server address contains `donutsmp.net`. You can add other addresses
(comma-separated) in **Settings → Data**. Singleplayer and other servers are never tracked.

## Project structure

```
donut-money-tracker/
  build.gradle                Loom build (non-remapping), Fabric API, compile-only Mod Menu, JUnit
  gradle.properties           all version numbers
  settings.gradle             plugin repositories
  gradlew, gradlew.bat, gradle/wrapper/   Gradle 9.6.0 wrapper
  src/main/resources/
    fabric.mod.json           client-only metadata, entrypoints, dependencies
    donutmoney.mixins.json    one read-only accessor mixin
    assets/donutmoney/lang/en_us.json, icon.png
  src/main/java/dev/donutmoney/
    DonutMoneyClient.java     entry point: key binds (M), tick, periodic saving
    util/Money.java           parse "1.5M"/"1,234", format, precision, small-caps cleanup
    config/ModConfig.java     settings + default regex patterns (config.json)
    config/HudWidget.java     position / scale / colour / opacity of a HUD widget
    data/Transaction.java     one payment
    data/BalancePoint.java    one balance reading (chart point)
    data/Goal.java            a goal (active or completed)
    data/AccountStore.java    per-account history + goals, JSON load/save, CSV export, clear
    data/Stats.java           totals, top players, today's change, goal progress
    data/TimeRange.java       1h / 24h / 7d / 30d / All
    data/JsonFiles.java       safe file writing (temp file + rename)
    track/MessagePatterns.java   compiles + matches the configurable patterns (no MC classes)
    track/MoneyTracker.java   chat / scoreboard / tab list reading, Donut detection, goal alerts
    hud/HudRenderer.java      draws the tracker button + goal bar; click-to-open in chat
    gui/TrackerScreen.java    chart, stats, history with search, top players
    gui/SettingsScreen.java   toggles, goal, patterns + test box, data (export / clear)
    gui/HudEditScreen.java    drag / resize / colour picker / opacity for the HUD widgets
    gui/Slider.java           value slider
    mixin/PlayerTabOverlayAccessor.java   read-only access to the tab list header/footer
    compat/ModMenuIntegration.java        Mod Menu "Configure" button
  src/test/java/dev/donutmoney/
    util/MoneyTest.java, track/MessagePatternsTest.java
```

### 26.3 API notes (for comparing with older 1.21 tutorials)

- `GuiGraphics` is now `GuiGraphicsExtractor`, and screens override `extractRenderState(...)`.
- The current screen is `Minecraft.gui.screen()` / `gui.setScreen(...)`, and toasts are
  `gui.toastManager()`.
- Fabric's HUD API is `HudElementRegistry`. Key binds use `KeyMappingHelper` and
  `KeyMapping.Category`.
- `ResourceLocation` is now `Identifier`.
