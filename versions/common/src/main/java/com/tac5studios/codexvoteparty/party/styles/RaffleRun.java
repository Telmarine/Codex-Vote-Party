package com.tac5studios.codexvoteparty.party.styles;

import com.tac5studios.codexvoteparty.compat.V;
import com.tac5studios.codexvoteparty.config.Configs;
import com.tac5studios.codexvoteparty.data.PartyData;
import com.tac5studios.codexvoteparty.party.PartyUtil;
import com.tac5studios.codexvoteparty.party.Style;
import com.tac5studios.codexvoteparty.party.StyleRun;
import com.tac5studios.codexvoteparty.reward.Rewards;
import com.tac5studios.codexvoteparty.util.Msg;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Raffle: every vote since the last raffle is one entry, however many parties have run in between.
 * Winners are drawn by entries (more votes, better odds), then the count is cleared.
 */
public final class RaffleRun implements StyleRun {

    @Override
    public void start(MinecraftServer server) {
        PartyData d = PartyData.get();
        Map<String, Integer> entries = new LinkedHashMap<>(d.raffle);
        int total = 0;
        for (int n : entries.values()) total += Math.max(0, n);
        if (total <= 0) {
            Msg.broadcast(server, "raffle_none");
            return;
        }
        Msg.broadcast(server, "raffle_entries", "entries", total, "players", entries.size());
        int winners = Math.max(1, Configs.style(Style.RAFFLE).getInt("winners", 3));
        int rolls = Math.max(1, Configs.style(Style.RAFFLE).getInt("rolls", 3));
        RandomSource rnd = RandomSource.create();
        for (int w = 0; w < winners && !entries.isEmpty(); w++) {
            int x = rnd.nextInt(total);
            String winner = null;
            for (Map.Entry<String, Integer> e : entries.entrySet()) {
                x -= e.getValue();
                if (x < 0) {
                    winner = e.getKey();
                    break;
                }
            }
            if (winner == null) break;
            total -= entries.remove(winner);
            String name = d.names.getOrDefault(winner, winner);
            UUID uuid = V.C.uuidForName(server, name);
            ServerPlayer online = uuid == null ? null : server.getPlayerList().getPlayer(uuid);
            int r = rolls + (online != null ? PartyUtil.bonus(online) : 0);
            Rewards.giveOrStore(server, uuid, name, Rewards.roll(server, "raffle", r));
            Msg.broadcast(server, "raffle_winner", "player", name);
            if (online != null) Msg.send(online, "raffle_you_won");
        }
        d.raffle.clear();
        PartyData.dirty();
    }

    @Override
    public boolean tick(MinecraftServer server) {
        return true;
    }

    @Override
    public void stop(MinecraftServer server) {}
}
