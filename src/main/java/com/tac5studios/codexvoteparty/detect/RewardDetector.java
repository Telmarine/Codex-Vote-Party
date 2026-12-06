package com.tac5studios.codexvoteparty.detect;

import com.tac5studios.codexvoteparty.CodexVoteParty;
import com.tac5studios.codexvoteparty.compat.V;
import com.tac5studios.codexvoteparty.config.Configs;
import com.tac5studios.codexvoteparty.config.Features;
import com.tac5studios.codexvoteparty.data.PartyData;
import com.tac5studios.codexvoteparty.util.Msg;
import com.tac5studios.codexvoteparty.util.Perm;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Lists the vanilla reward items from settings.toml (vanilla_items), then looks through every installed mod's items for things that are usually handed out as rewards (crate keys, coins,
 * tokens, vouchers, title scrolls...) and lists them in detected.toml. Owners get a login notice with a button that
 * opens the reward setup.
 */
public final class RewardDetector {

    private static final String[] WORDS = {"key", "coin", "token", "voucher", "currency", "money", "cash", "scroll",
            "ticket", "crate", "lootbox", "loot_box", "credit"};
    private static final String[] NOT = {"keyboard", "monkey", "turkey", "donkey", "jockey", "hockey", "keystone",
            "coin_slot", "notebook", "notepad"};

    private static final List<String> FOUND = new ArrayList<>();

    private RewardDetector() {}

    public static List<String> found() {
        return FOUND;
    }

    public static void scan() {
        FOUND.clear();
        // Top tier vanilla items first, always offered in the setup menu
        for (String id : Configs.settings().vanillaItems) {
            if (V.C.item(id) != null && !FOUND.contains(id)) FOUND.add(id);
        }
        int vanilla = FOUND.size();
        Map<String, List<String>> byMod = new TreeMap<>();
        if (Features.on(Features.Switch.AUTO_DETECT)) for (Item item : BuiltInRegistries.ITEM) {
            String id = BuiltInRegistries.ITEM.getKey(item).toString();
            String ns = id.substring(0, id.indexOf(':'));
            if (ns.equals("minecraft") || ns.equals(CodexVoteParty.MOD_ID) || FOUND.contains(id)) continue;
            String path = id.substring(id.indexOf(':') + 1).toLowerCase(Locale.ROOT);
            // detect_mods lists every item from that mod; otherwise the name has to look like a reward
            if (!Configs.settings().detectMods.contains(ns) && !looksLikeReward(path)) continue;
            FOUND.add(id);
            byMod.computeIfAbsent(ns, k -> new ArrayList<>()).add(id);
        }
        StringBuilder b = new StringBuilder();
        b.append("# Items from installed mods that look like rewards. Written at every start.\n");
        b.append("# Use /voteparty setup to put them into reward pools. Editing this file does nothing.\n\n");
        for (Map.Entry<String, List<String>> e : byMod.entrySet()) {
            b.append(e.getKey()).append(" = [");
            for (int i = 0; i < e.getValue().size(); i++) {
                b.append(i == 0 ? "\n" : ",\n").append("    \"").append(e.getValue().get(i)).append('"');
            }
            b.append("\n]\n");
        }
        try {
            Path f = Configs.dir().resolve("detected.toml");
            Files.createDirectories(f.getParent());
            Files.writeString(f, b.toString(), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            CodexVoteParty.LOGGER.warn("[VoteParty] Couldn't write detected.toml: {}", ex.toString());
        }
        CodexVoteParty.LOGGER.info("[VoteParty] {} possible reward items found in {} mods, plus {} vanilla items.",
                FOUND.size() - vanilla, byMod.size(), vanilla);
    }

    static boolean looksLikeReward(String path) {
        for (String n : NOT) if (path.contains(n)) return false;
        List<String> words = new ArrayList<>(List.of(WORDS));
        words.addAll(Configs.settings().detectWords);
        for (String w : words) {
            for (String form : new String[] {w, w + "s"}) {
                if (path.equals(form) || path.startsWith(form + "_") || path.endsWith("_" + form) || path.contains("_" + form + "_")) {
                    return true;
                }
            }
        }
        return false;
    }

    public static void notifyOnLogin(ServerPlayer p) {
        if (!Features.on(Features.Switch.AUTO_DETECT) || FOUND.isEmpty() || PartyData.get().setupSeen) return;
        if (!Perm.has(p, Perm.SETUP)) return;
        MutableComponent line = Msg.prefixed("setup_found", "count", FOUND.size());
        line.append(V.C.runCommand(Msg.text("setup_button"), "/voteparty setup", Msg.text("setup_hover")));
        p.sendSystemMessage(line);
    }
}
