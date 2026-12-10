package dev.donutmoney.config;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import dev.donutmoney.DonutMoneyClient;
import dev.donutmoney.data.JsonFiles;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Global settings, stored in {@code .minecraft/config/donutmoney/config.json}.
 * Per-account data (history and goals) lives in {@code config/donutmoney/accounts/<uuid>/}.
 */
public final class ModConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static ModConfig instance = new ModConfig();

    // ---- Feature toggles ----
    public boolean trackSent = true;
    public boolean trackReceived = true;
    public boolean trackBalance = true;
    /** Also read the balance from the sidebar scoreboard / tab list header & footer. */
    public boolean readScoreboard = true;
    public boolean readTabList = true;
    public boolean chartMarkers = true;
    public boolean hudEnabled = true;
    public boolean goalBarEnabled = true;
    /** Toasts for incoming / outgoing payments. */
    public boolean notifications = true;

    // ---- HUD ----
    public boolean hudShowBalance = true;
    public boolean hudShowToday = true;
    /** Hide the HUD widgets when you're not on Donut SMP. */
    public boolean hudOnlyOnDonut = true;
    public HudWidget trackerWidget = new HudWidget(4, 40, 0x1E3A5F);
    public HudWidget goalWidget = new HudWidget(4, 80, 0x2E7D32);

    // ---- Tracker window ----
    public String chartRange = "DAY";
    /** Where the tracker window is and how big it is (w/h of 0 = default size, centred). */
    public WindowBox trackerWindow = new WindowBox();

    /** Position and size of a movable window, in GUI-scaled pixels. */
    public static class WindowBox {
        public int x;
        public int y;
        public int w;
        public int h;
    }

    // ---- Server detection: tracking only runs when the server address contains one of these ----
    public List<String> serverAddresses = new ArrayList<>(List.of("donutsmp.net"));

    // ---- Regex patterns (case-insensitive, run on text with colours and small caps removed) ----
    public List<String> sentPatterns = new ArrayList<>(Defaults.SENT);
    public List<String> receivedPatterns = new ArrayList<>(Defaults.RECEIVED);
    public List<String> balancePatterns = new ArrayList<>(Defaults.BALANCE);
    public List<String> scoreboardPatterns = new ArrayList<>(Defaults.SCOREBOARD);

    /** Default patterns. Named groups: {@code amount} (always) and {@code player} (payments). */
    public static final class Defaults {
        private Defaults() {}

        /** A player name: optional Bedrock "." / "*" prefix, then 1-20 word characters. */
        public static final String PLAYER = "(?<player>[.*]?\\w{1,20})";
        /** An amount like "$1,500", "1.5M", "2 b". The suffix must not be the start of a word. */
        public static final String AMOUNT = "\\$?(?<amount>[0-9][0-9,]*(?:\\.[0-9]+)?(?:\\s?[kmbt](?![a-z]))?)";

        public static final List<String> SENT = List.of(
                "^you (?:have )?paid " + PLAYER + " " + AMOUNT,
                "^you (?:have )?sent " + AMOUNT + " to " + PLAYER,
                "^" + AMOUNT + " (?:has been )?(?:sent|paid) to " + PLAYER);
        public static final List<String> RECEIVED = List.of(
                "^" + PLAYER + " (?:has )?paid you " + AMOUNT,
                "^you (?:have )?received " + AMOUNT + " from " + PLAYER,
                "^" + PLAYER + " (?:has )?sent you " + AMOUNT);
        public static final List<String> BALANCE = List.of(
                "^(?:your )?(?:balance|bal|money)(?: is)?\\s*[:»>-]?\\s*" + AMOUNT,
                "^you (?:currently )?have \\$(?<amount>[0-9][0-9,]*(?:\\.[0-9]+)?(?:\\s?[kmbt](?![a-z]))?)");
        public static final List<String> SCOREBOARD = List.of(
                "^\\W*(?:money|balance|bal|purse)\\s*[:»>-]?\\s*" + AMOUNT);
    }

    public static ModConfig get() {
        return instance;
    }

    public static Path dir() {
        return FabricLoader.getInstance().getConfigDir().resolve("donutmoney");
    }

    private static Path file() {
        return dir().resolve("config.json");
    }

    public static void load() {
        Path f = file();
        if (Files.exists(f)) {
            try (Reader r = Files.newBufferedReader(f)) {
                ModConfig loaded = GSON.fromJson(r, ModConfig.class);
                if (loaded != null) instance = loaded;
            } catch (Exception e) {
                DonutMoneyClient.LOGGER.error("Could not read {}, using defaults", f, e);
            }
        }
        save();
    }

    public static void save() {
        instance.clamp();
        JsonFiles.writeAtomic(file(), GSON.toJson(instance));
    }

    private void clamp() {
        if (trackerWidget == null) trackerWidget = new HudWidget(4, 40, 0x1E3A5F);
        if (goalWidget == null) goalWidget = new HudWidget(4, 80, 0x2E7D32);
        trackerWidget.clamp();
        goalWidget.clamp();
        if (serverAddresses == null) serverAddresses = new ArrayList<>();
        if (sentPatterns == null) sentPatterns = new ArrayList<>(Defaults.SENT);
        if (receivedPatterns == null) receivedPatterns = new ArrayList<>(Defaults.RECEIVED);
        if (balancePatterns == null) balancePatterns = new ArrayList<>(Defaults.BALANCE);
        if (scoreboardPatterns == null) scoreboardPatterns = new ArrayList<>(Defaults.SCOREBOARD);
        if (chartRange == null) chartRange = "DAY";
        if (trackerWindow == null) trackerWindow = new WindowBox();
    }
}
