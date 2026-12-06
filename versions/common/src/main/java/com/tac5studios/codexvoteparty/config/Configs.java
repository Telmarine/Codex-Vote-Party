package com.tac5studios.codexvoteparty.config;

import com.tac5studios.codexvoteparty.CodexVoteParty;
import com.tac5studios.codexvoteparty.party.Style;
import com.tac5studios.codexvoteparty.reward.Rewards;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Loads everything in config/codex_vote_party/ except features.toml. All of it reloads with /voteparty reload. */
public final class Configs {

    public static final String[] DEFAULT_POOLS = {"gift", "drop", "pinata", "vault", "boss", "raffle",
            "streak", "top_1", "top_2", "top_3"};

    private static Settings settings = Settings.read(Toml.read(Path.of("missing")));
    private static final Map<Style, Toml> STYLES = new EnumMap<>(Style.class);
    private static final List<Site> SITES = new ArrayList<>();
    private static final Map<String, String> MESSAGES = new LinkedHashMap<>();

    public record Site(String name, String url) {}

    private Configs() {}

    public static Path dir() {
        return FMLPaths.CONFIGDIR.get().resolve(CodexVoteParty.MOD_ID);
    }

    public static Settings settings() {
        return settings;
    }

    public static Toml style(Style s) {
        Toml t = STYLES.get(s);
        return t != null ? t : Toml.read(Path.of("missing"));
    }

    /** Countdown in seconds for a style; falls back to settings.toml's default_countdown. */
    public static int countdown(Style s) {
        return Math.max(0, style(s).getInt("countdown", settings.defaultCountdown));
    }

    public static List<Site> sites() {
        return SITES;
    }

    public static String message(String key) {
        String m = MESSAGES.get(key);
        return m != null ? m : DefaultMessages.get(key);
    }

    public static void loadAll() {
        Path dir = dir();
        try {
            Files.createDirectories(dir.resolve("styles"));
            Files.createDirectories(dir.resolve("rewards"));
        } catch (IOException e) {
            CodexVoteParty.LOGGER.error("[VoteParty] Couldn't create {}", dir, e);
        }
        copyDefault("settings.toml", dir.resolve("settings.toml"));
        copyDefault("sites.toml", dir.resolve("sites.toml"));
        copyDefault("messages.toml", dir.resolve("messages.toml"));
        for (Style s : Style.values()) copyDefault("styles/" + s.id() + ".toml", dir.resolve("styles").resolve(s.id() + ".toml"));
        for (String pool : DEFAULT_POOLS) copyDefault("rewards/" + pool + ".json", dir.resolve("rewards").resolve(pool + ".json"));
        // Settings and messages added in a newer version go into files that already exist (nothing there is changed)
        ConfigMerge.addMissing("settings.toml", dir.resolve("settings.toml"));
        ConfigMerge.addMissing("messages.toml", dir.resolve("messages.toml"));
        for (Style s : Style.values()) ConfigMerge.addMissing("styles/" + s.id() + ".toml", dir.resolve("styles").resolve(s.id() + ".toml"));

        settings = Settings.read(Toml.read(dir.resolve("settings.toml")));
        STYLES.clear();
        for (Style s : Style.values()) STYLES.put(s, Toml.read(dir.resolve("styles").resolve(s.id() + ".toml")));
        SITES.clear();
        for (Toml t : Toml.read(dir.resolve("sites.toml")).getTables("site")) {
            String name = t.getString("name", "");
            if (!name.isBlank()) SITES.add(new Site(name, t.getString("url", "")));
        }
        MESSAGES.clear();
        MESSAGES.putAll(Toml.read(dir.resolve("messages.toml")).strings());
        Rewards.load(dir.resolve("rewards"));
    }

    private static void copyDefault(String resource, Path target) {
        if (Files.exists(target)) return;
        try (InputStream in = Configs.class.getResourceAsStream("/defaults/" + resource)) {
            if (in == null) return;
            Files.createDirectories(target.getParent());
            Files.copy(in, target);
        } catch (IOException e) {
            CodexVoteParty.LOGGER.error("[VoteParty] Couldn't write default {}", target, e);
        }
    }
}
