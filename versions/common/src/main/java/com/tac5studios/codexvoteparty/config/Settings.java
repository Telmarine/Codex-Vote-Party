package com.tac5studios.codexvoteparty.config;

import com.tac5studios.codexvoteparty.party.Style;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** settings.toml, read once per load/reload. */
public final class Settings {

    /** Top tier vanilla items offered in the reward setup by default. */
    private static final String[] VANILLA_DEFAULT = {"netherite_ingot", "netherite_block", "ancient_debris", "netherite_upgrade_smithing_template", "netherite_sword", "netherite_pickaxe", "netherite_axe", "netherite_shovel", "netherite_hoe", "netherite_helmet", "netherite_chestplate", "netherite_leggings", "netherite_boots", "diamond", "diamond_block", "emerald", "emerald_block", "gold_block", "elytra", "totem_of_undying", "enchanted_golden_apple", "golden_apple", "nether_star", "beacon", "conduit", "heart_of_the_sea", "trident", "mace", "heavy_core", "shulker_box", "experience_bottle", "dragon_head", "wither_skeleton_skull", "echo_shard", "trial_key", "ominous_trial_key", "sniffer_egg", "name_tag"};

    public int goal;
    public boolean carryOver;
    public final Map<Integer, Style> milestones = new LinkedHashMap<>();
    public String bossBarColor, bossBarStyle;

    public int minOnline, defaultCountdown;
    public List<Integer> announceAt;

    public int warmupSeconds;
    public boolean useHub;
    /** Longest a running party may last before it's ended for safety, in minutes (0 = no limit). */
    public int maxPartyMinutes;
    /** The meter bar and vote count only show once the party is this many votes away (0 = always). */
    public int showWithin;
    /** Color of the countdown bar. */
    public String countdownBarColor;
    /** Color of the "on hold" bar while parties are paused. */
    public String holdBarColor;
    /** Seconds of break after a party before the next one starts. */
    public int breakSeconds;
    /** Most parties that can wait at once (0 = no limit). */
    public int maxQueued;
    public boolean cancelOnMove, cancelOnDamage;

    public String pickMode;
    public Style fixedStyle;
    public final List<Style> rotation = new ArrayList<>();
    public final Map<Style, Double> weights = new LinkedHashMap<>();
    public int voteChoices;
    public Style comboStyle;

    public Map<String, Double> rarities;
    public int maxBonusRolls;
    /** Vanilla items listed in the reward setup menu. */
    public List<String> vanillaItems;
    /** Mods whose every item is listed in the reward setup, and extra words that mark an item as a reward. */
    public List<String> detectMods, detectWords;

    public String presentItem, presentName, keyItem, keyName;
    /** The item handed out for every hit on a Piñata llama or the Boss (strike_reward switches in features.toml). */
    public String strikeItem, strikeName;
    public int strikeAmount;

    /** Premium currency (premium_currency switch in features.toml). */
    public String currencyName, currencyNameOne, currencyColor, currencySymbol;
    public boolean currencyStrikes, currencyDeposit;

    public int streakGraceDays, streakRewardEvery;
    public int topSize, prizeSpots;
    public String topHeader;

    public String fireworksShow;

    public String listenerHost, listenerToken;
    public int listenerPort;

    private Settings() {}

    static Settings read(Toml t) {
        Settings s = new Settings();
        s.goal = Math.max(1, t.getInt("meter.goal", 50));
        s.carryOver = t.getBool("meter.carry_over", true);
        for (String m : t.getList("meter.milestones", List.of("25=buff"))) {
            String[] p = m.split("=", 2);
            if (p.length != 2) continue;
            try {
                Style st = Style.byId(p[1]);
                int at = Integer.parseInt(p[0].trim());
                if (st != null && at > 0 && at < s.goal) s.milestones.put(at, st);
            } catch (NumberFormatException ignored) {
            }
        }
        s.bossBarColor = t.getString("meter.boss_bar_color", "pink");
        s.bossBarStyle = t.getString("meter.boss_bar_style", "notched_10");
        s.showWithin = Math.max(0, t.getInt("meter.show_within", 10));

        // A party runs with anyone online; it only waits when the server is empty
        s.minOnline = 1;
        s.maxPartyMinutes = Math.max(0, t.getInt("party.max_minutes", 15));
        s.breakSeconds = Math.max(0, t.getInt("party.break_seconds", 60));
        s.countdownBarColor = t.getString("party.countdown_bar_color", "purple");
        s.holdBarColor = t.getString("party.hold_bar_color", "yellow");
        s.maxQueued = Math.max(0, t.getInt("party.max_queued", 5));
        s.defaultCountdown = Math.max(0, t.getInt("party.default_countdown", 60));
        s.announceAt = new ArrayList<>();
        for (String a : t.getList("party.announce_at", List.of())) {
            try {
                s.announceAt.add(Integer.parseInt(a.trim()));
            } catch (NumberFormatException ignored) {
            }
        }

        s.warmupSeconds = Math.max(0, t.getInt("teleport.warmup_seconds", 3));
        s.useHub = t.getBool("teleport.use_hub", true);
        s.cancelOnMove = t.getBool("teleport.cancel_on_move", true);
        s.cancelOnDamage = t.getBool("teleport.cancel_on_damage", true);

        s.pickMode = t.getString("pick.mode", "rotation").toLowerCase();
        s.fixedStyle = orDefault(Style.byId(t.getString("pick.fixed_style", "gift")), Style.GIFT);
        for (String r : t.getList("pick.rotation", Style.ids())) {
            Style st = Style.byId(r);
            if (st != null) s.rotation.add(st);
        }
        Map<String, Double> w = t.getNumberTable("pick.weights", Map.of());
        for (Style st : Style.values()) s.weights.put(st, w.getOrDefault(st.id(), 10.0));
        s.voteChoices = Math.max(2, Math.min(5, t.getInt("pick.vote_choices", 3)));
        s.comboStyle = orDefault(Style.byId(t.getString("pick.combo_style", "buff")), Style.BUFF);

        Map<String, Double> rar = new LinkedHashMap<>();
        rar.put("common", 60.0);
        rar.put("uncommon", 25.0);
        rar.put("rare", 10.0);
        rar.put("epic", 4.0);
        rar.put("legendary", 1.0);
        s.rarities = t.getNumberTable("rewards.rarities", rar);
        s.maxBonusRolls = Math.max(0, t.getInt("rewards.max_bonus_rolls", 5));
        s.detectMods = new ArrayList<>();
        for (String m : t.getList("rewards.detect_mods", List.of())) if (!m.isBlank()) s.detectMods.add(m.trim().toLowerCase(java.util.Locale.ROOT));
        s.detectWords = new ArrayList<>();
        for (String dw : t.getList("rewards.detect_words", List.of())) if (!dw.isBlank()) s.detectWords.add(dw.trim().toLowerCase(java.util.Locale.ROOT));
        s.vanillaItems = new ArrayList<>();
        for (String v : t.getList("rewards.vanilla_items", List.of(VANILLA_DEFAULT))) {
            String id = v.trim();
            if (!id.isEmpty()) s.vanillaItems.add(id.contains(":") ? id : "minecraft:" + id);
        }

        s.presentItem = t.getString("present.item", "minecraft:red_shulker_box");
        s.presentName = t.getString("present.name", "&d&lPresent");
        s.keyItem = t.getString("party_key.item", "minecraft:trial_key");
        s.keyName = t.getString("party_key.name", "&6&lParty Key");
        s.strikeItem = t.getString("strike_reward.item", "minecraft:amethyst_shard");
        s.strikeName = t.getString("strike_reward.name", "&d&lCrystal Shard");
        s.strikeAmount = Math.max(1, t.getInt("strike_reward.amount", 1));

        s.streakGraceDays = Math.max(0, t.getInt("streaks.grace_days", 1));
        s.streakRewardEvery = Math.max(1, t.getInt("streaks.reward_every", 7));

        s.topSize = Math.max(1, Math.min(20, t.getInt("top_voters.size", 10)));
        s.prizeSpots = Math.max(0, Math.min(10, t.getInt("top_voters.prize_spots", 3)));
        s.topHeader = t.getString("top_voters.header", "&6&lTop Voters &7- &e{month}");

        s.fireworksShow = t.getString("fireworks.show", "");

        s.currencyName = t.getString("currency.name", "Crystal Shards");
        s.currencyNameOne = t.getString("currency.name_one", "Crystal Shard");
        s.currencyColor = t.getString("currency.color", "&d");
        s.currencySymbol = t.getString("currency.symbol", "");
        s.currencyStrikes = t.getBool("currency.strikes", false);
        s.currencyDeposit = t.getBool("currency.deposit", true);

        s.listenerHost = t.getString("listener.host", "0.0.0.0");
        s.listenerPort = t.getInt("listener.port", 8192);
        s.listenerToken = t.getString("listener.token", "");
        return s;
    }

    private static <T> T orDefault(T v, T def) {
        return v != null ? v : def;
    }
}
