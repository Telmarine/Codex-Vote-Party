package com.tac5studios.codexvoteparty.top;

import com.tac5studios.codexvoteparty.compat.V;
import com.tac5studios.codexvoteparty.config.Configs;
import com.tac5studios.codexvoteparty.config.Features;
import com.tac5studios.codexvoteparty.data.PartyData;
import com.tac5studios.codexvoteparty.reward.Rewards;
import com.tac5studios.codexvoteparty.util.Msg;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.AABB;

import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Monthly top voters (hologram + prizes) and the meter hologram. Holograms are plain text display entities. */
public final class TopVoters {

    public static final String TOP = "top", METER = "meter";
    private static int refresh;
    /** What each Nexus hologram shows right now, so it's only rebuilt when the text changes. */
    private static final java.util.Map<String, String> NEXUS_SHOWN = new java.util.HashMap<>();

    private TopVoters() {}

    /** Starts a new month when the calendar moves on: prizes for last month's top spots, then the board resets. */
    public static void rollMonth(MinecraftServer server) {
        PartyData d = PartyData.get();
        String now = YearMonth.now().toString();
        if (now.equals(d.month)) return;
        if (!d.month.isEmpty() && Features.on(Features.Switch.MONTHLY_PRIZES)) {
            List<Map.Entry<String, Integer>> top = ranked(d);
            int spots = Math.min(Configs.settings().prizeSpots, top.size());
            for (int i = 0; i < spots; i++) {
                String key = top.get(i).getKey();
                String name = d.names.getOrDefault(key, key);
                UUID uuid = V.C.uuidForName(server, name);
                Rewards.giveOrStore(server, uuid, name, Rewards.roll(server, "top_" + (i + 1)));
                Msg.broadcast(server, "top_prize", "player", name, "place", i + 1);
                net.minecraft.server.level.ServerPlayer winner = uuid == null ? null : server.getPlayerList().getPlayer(uuid);
                if (winner != null) Msg.send(winner, "top_you_won", "place", i + 1);
            }
        }
        d.month = now;
        d.monthly.clear();
        PartyData.dirty();
    }

    /** This month's voters, most votes first. */
    public static List<Map.Entry<String, Integer>> ranked() {
        return ranked(PartyData.get());
    }

    private static List<Map.Entry<String, Integer>> ranked(PartyData d) {
        List<Map.Entry<String, Integer>> list = new ArrayList<>(d.monthly.entrySet());
        list.sort((a, b) -> b.getValue().compareTo(a.getValue()));
        return list;
    }

    public static void tick(MinecraftServer server) {
        if (++refresh % 5 != 0) return;
        rollMonth(server);
        PartyData d = PartyData.get();
        if (Features.on(Features.Switch.TOP_VOTERS)) show(server, TOP, d.holograms.get(TOP), topLines(d));
        if (Features.on(Features.Switch.METER_HOLOGRAM)) {
            int goal = Configs.settings().goal;
            show(server, METER, d.holograms.get(METER), Msg.raw("meter_hologram", "count", Math.min(d.meter, goal), "goal", goal));
        }
    }

    private static String topLines(PartyData d) {
        String month = YearMonth.now().getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
        StringBuilder b = new StringBuilder(Configs.settings().topHeader.replace("{month}", month));
        List<Map.Entry<String, Integer>> top = ranked(d);
        if (top.isEmpty()) b.append('\n').append(Configs.message("top_empty"));
        for (int i = 0; i < Math.min(Configs.settings().topSize, top.size()); i++) {
            String key = top.get(i).getKey();
            b.append('\n').append(Msg.raw("top_line", "place", i + 1, "player", d.names.getOrDefault(key, key),
                    "votes", top.get(i).getValue()));
        }
        return b.toString();
    }

    private static String tag(String which) {
        return "codex_vote_party_holo_" + which;
    }

    /** Elements: Nexus holograms are used when Nexus is installed and its /holo createat is on. */
    private static boolean nexus(MinecraftServer server) {
        if (!net.neoforged.fml.ModList.get().isLoaded("elements_nexus")) return false;
        var holo = server.getCommands().getDispatcher().getRoot().getChild("holo");
        return holo != null && holo.getChild("createat") != null && holo.getChild("line") != null;
    }

    private static void console(MinecraftServer server, String cmd) {
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), cmd);
    }

    private static void show(MinecraftServer server, String which, PartyData.Spot spot, String raw) {
        if (spot == null) return;
        if (nexus(server)) {
            if (raw.equals(NEXUS_SHOWN.get(which))) return;
            String id = "voteparty_" + which;
            String[] lines = raw.split("\n");
            console(server, "holo delete " + id);
            console(server, "holo createat " + id + " " + spot.dim + " " + spot.x + " " + spot.y + " " + spot.z + " " + lines[0]);
            for (int i = 1; i < lines.length; i++) console(server, "holo line " + id + " add " + lines[i]);
            NEXUS_SHOWN.put(which, raw);
            return;
        }
        Component text = Msg.plain(raw);
        ServerLevel level = V.C.level(server, spot.dim);
        if (level == null) return;
        BlockPos pos = BlockPos.containing(spot.x, spot.y, spot.z);
        if (!level.isLoaded(pos)) return;
        List<Display.TextDisplay> found = level.getEntitiesOfClass(Display.TextDisplay.class,
                new AABB(pos).inflate(2), e -> e.getTags().contains(tag(which)));
        Display.TextDisplay display;
        if (found.isEmpty()) {
            display = V.C.create(EntityType.TEXT_DISPLAY, level);
            if (display == null) return;
            V.C.moveTo(display, spot.x, spot.y, spot.z, 0, 0);
            display.addTag(tag(which));
            V.C.setDisplayText(display, text);
            level.addFreshEntity(display);
        } else {
            display = found.get(0);
            for (int i = 1; i < found.size(); i++) found.get(i).discard();
            V.C.setDisplayText(display, text);
        }
    }

    /** Removes a hologram before it moves. */
    public static void remove(MinecraftServer server, String which) {
        PartyData.Spot spot = PartyData.get().holograms.get(which);
        if (spot == null) return;
        NEXUS_SHOWN.remove(which);
        if (nexus(server)) {
            console(server, "holo delete voteparty_" + which);
            return;
        }
        ServerLevel level = V.C.level(server, spot.dim);
        if (level == null) return;
        BlockPos pos = BlockPos.containing(spot.x, spot.y, spot.z);
        if (!level.isLoaded(pos)) return;
        for (Display.TextDisplay e : level.getEntitiesOfClass(Display.TextDisplay.class, new AABB(pos).inflate(2),
                e -> e.getTags().contains(tag(which)))) {
            e.discard();
        }
    }
}
