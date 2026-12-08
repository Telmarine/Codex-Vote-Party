package com.tac5studios.codexvoteparty.config;

import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Master control file: config/codex_vote_party/features.toml. One switch per feature.
 * These are the only settings that need a restart.
 */
public final class Features {

    public enum Switch {
        VOTIFIER_HOOKS("votes", "votifier_hooks", true, "Listen for votes from Modded Votifier and Votifier for NeoForge."),
        BUILTIN_LISTENER("votes", "builtin_listener", false, "Built-in vote listener (Votifier V1 + V2) for servers with no vote mod.",
                "The overlap guard keeps it off while another vote mod is installed."),
        VOTE_COMMAND("votes", "vote_command", true, "/vote with clickable vote site links (sites.toml).",
                "The overlap guard turns it off when Elements: Nexus is installed, since Nexus has its own /vote."),
        BOSS_BAR("meter", "boss_bar", true, "Show the meter on a boss bar."),
        METER_HOLOGRAM("meter", "meter_hologram", false, "Meter hologram (placed with /voteparty sethologram meter)."),
        MILESTONES("meter", "milestones", false, "Mini-parties partway up the meter. Points are set in settings.toml."),
        COUNTDOWN_BAR("party", "countdown_bar", true, "Show the party countdown as a bar at the top of the screen."),
        TELEPORT("party", "teleport", true, "Players can teleport to the party spot during the countdown."),
        GIFT("styles", "gift", true, "Gift: every player gets a Present."),
        DROP("styles", "drop", true, "Drop: items rain down; each player only sees and picks up their own."),
        PINATA("styles", "pinata", true, "Pinata: llamas that drop loot when hit."),
        PINATA_STRIKE("styles", "pinata_strike_reward", true, "Pinata sub-switch: every hit on a llama puts a strike reward item straight into the",
                "player's inventory (a Crystal Shard by default; set the item in settings.toml under [strike_reward])."),
        VAULT("styles", "vault", true, "Vault: Party Keys open the party Vault block."),
        BUFF("styles", "buff", true, "Buff: potion effects for everyone online."),
        BOSS("styles", "boss", true, "Boss: a rainbow creeper (a cow on Peaceful) that throws fireballs, loot shared by damage."),
        BOSS_STRIKE("styles", "boss_strike_reward", true, "Boss sub-switch: every hit on the boss puts a strike reward item straight into the",
                "player's inventory (a Crystal Shard by default; set the item in settings.toml under [strike_reward])."),
        RAFFLE("styles", "raffle", true, "Raffle: winners drawn from every vote since the last raffle."),
        PICK_FIXED("pick", "fixed", true, "Pick mode: the same style every time."),
        PICK_RANDOM("pick", "random", true, "Pick mode: weighted random."),
        PICK_ROTATION("pick", "rotation", true, "Pick mode: styles in a set order."),
        PICK_VOTE("pick", "player_vote", true, "Pick mode: players vote from 3 styles during the countdown."),
        COMBO("pick", "combo", false, "Run a second style alongside the picked one (combo_style in settings.toml)."),
        STREAKS("voters", "streaks", false, "Daily vote streak rewards."),
        TOP_VOTERS("voters", "top_voters", true, "Monthly top voters hologram."),
        MONTHLY_PRIZES("voters", "monthly_prizes", true, "Prizes for the top voters at the end of each month."),
        AUTO_DETECT("setup", "auto_detect", true, "Scan installed mods for reward items at start and tell owners on login."),
        CLAIMS_CHECK("hooks", "claims", true, "Piñata llamas never spawn inside claims (Elements: Claims, Open Parties and Claims, FTB Chunks). Party loot is never blocked by claims."),
        FIREWORKS("hooks", "fireworks", true, "Codex: Fireworks show when a party starts (show name in settings.toml)."),
        COINS("hooks", "coins", true, "Coin rewards through Elements: Vault."),
        TITLES("hooks", "titles", true, "Title rewards through Codex: Title Scrolls."),
        CURRENCY("currency", "premium_currency", false, "A premium currency kept as a balance for each player (name and options in settings.toml under [currency]).",
                "Strike rewards can go into it, reward pools can hand it out (type \"shards\"), and players check it with /shards.",
                "With Elements: Vault installed it is registered as a currency, so economy shops can charge it.");

        final String section, key;
        final boolean def;
        final String[] comment;

        Switch(String section, String key, boolean def, String... comment) {
            this.section = section;
            this.key = key;
            this.def = def;
            this.comment = comment;
        }

        public String key() {
            return key;
        }
    }

    private static final ModConfigSpec SPEC;
    private static final Map<Switch, ModConfigSpec.BooleanValue> VALUES = new EnumMap<>(Switch.class);
    private static final ModConfigSpec.BooleanValue GUARD;
    private static final ModConfigSpec.ConfigValue<List<? extends String>> FORCE_ON;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.comment("Codex: Vote Party master control file. Every feature has its own switch.",
                "Changes here need a restart. Everything else reloads with /voteparty reload.");
        String section = null;
        for (Switch s : Switch.values()) {
            if (!s.section.equals(section)) {
                if (section != null) b.pop();
                b.push(s.section);
                section = s.section;
            }
            VALUES.put(s, b.comment(s.comment).define(s.key, s.def));
        }
        b.pop();
        b.comment("Turns a feature off when another installed mod already does the job.").push("overlap_guard");
        GUARD = b.comment("Use the overlap guard at all.").define("enabled", true);
        FORCE_ON = b.comment("Features to keep on even when the guard would turn them off, e.g. [\"builtin_listener\"].")
                .defineListAllowEmpty("force_on", List.of(), () -> "", o -> o instanceof String);
        b.pop();
        SPEC = b.build();
    }

    private Features() {}

    public static void register(ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, SPEC, "codex_vote_party/features.toml");
    }

    public static boolean switchedOn(Switch s) {
        try {
            return VALUES.get(s).get();
        } catch (IllegalStateException notLoaded) {
            return s.def;
        }
    }

    /** Switched on and not turned off by the overlap guard. */
    public static boolean on(Switch s) {
        return switchedOn(s) && !guarded(s);
    }

    /** Why the overlap guard turns this off, or null. */
    public static String guardReason(Switch s) {
        if (s == Switch.BUILTIN_LISTENER && ModList.get().isLoaded("votifier")) return "votifier";
        if (s == Switch.VOTE_COMMAND && ModList.get().isLoaded("elements_nexus")) return "elements_nexus";
        return null;
    }

    private static boolean guarded(Switch s) {
        try {
            if (!GUARD.get() || FORCE_ON.get().contains(s.key)) return false;
        } catch (IllegalStateException notLoaded) {
            return false;
        }
        return guardReason(s) != null;
    }
}
