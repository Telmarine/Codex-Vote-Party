package com.tac5studios.codexvoteparty.vote;

import com.tac5studios.codexvoteparty.CodexVoteParty;
import com.tac5studios.codexvoteparty.compat.V;
import com.tac5studios.codexvoteparty.config.Configs;
import com.tac5studios.codexvoteparty.config.Features;
import com.tac5studios.codexvoteparty.data.PartyData;
import com.tac5studios.codexvoteparty.party.PartyManager;
import com.tac5studios.codexvoteparty.reward.Rewards;
import com.tac5studios.codexvoteparty.top.TopVoters;
import com.tac5studios.codexvoteparty.util.Msg;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.time.LocalDate;
import java.util.Locale;
import java.util.UUID;

/** Counts one vote: meter, raffle entries, monthly top, streaks. Server thread only. */
public final class VoteCounter {

    private VoteCounter() {}

    public static void count(MinecraftServer server, String username, String service) {
        // Names that don't match a player on this server are disqualified: no meter, raffle, top or streak
        if (KnownPlayers.find(server, username) == null) {
            CodexVoteParty.LOGGER.info("[VoteParty] Vote from {} ({}) disqualified: not a player on this server.", username, service);
            com.tac5studios.codexvoteparty.data.History.log("vote from " + username + " (" + service + ") disqualified: not a player on this server");
            return;
        }
        PartyData d = PartyData.get();
        String key = username.toLowerCase(Locale.ROOT);
        ServerPlayer online = server.getPlayerList().getPlayerByName(username);
        String shown = online != null ? online.getName().getString() : username;
        d.names.put(key, shown);

        d.meter++;
        d.raffle.merge(key, 1, Integer::sum);
        TopVoters.rollMonth(server);
        d.monthly.merge(key, 1, Integer::sum);
        if (Features.on(Features.Switch.STREAKS)) streak(server, key, shown);
        PartyData.dirty();

        int goal = Configs.settings().goal;
        // The running total is only announced once the party is close
        if (PartyManager.closeToGoal() && d.meter < goal) {
            Msg.broadcast(server, "vote_counted", "player", shown, "count", d.meter, "goal", goal, "site", service, "remaining", goal - d.meter);
        }
        CodexVoteParty.LOGGER.info("[VoteParty] Vote from {} ({}), meter {}/{}", shown, service, d.meter, goal);
        PartyManager.onMeterChanged(server);
    }

    private static void streak(MinecraftServer server, String key, String shown) {
        PartyData.Streak s = PartyData.get().streaks.computeIfAbsent(key, k -> new PartyData.Streak());
        long today = LocalDate.now().toEpochDay();
        if (s.lastDay == today) return;
        long gap = today - s.lastDay;
        s.days = gap <= 1L + Configs.settings().streakGraceDays ? s.days + 1 : 1;
        s.lastDay = today;
        int every = Configs.settings().streakRewardEvery;
        if (s.days % every == 0) {
            UUID uuid = V.C.uuidForName(server, shown);
            Rewards.giveOrStore(server, uuid, shown, Rewards.roll(server, "streak"));
            ServerPlayer p = uuid == null ? null : server.getPlayerList().getPlayer(uuid);
            if (p != null) Msg.send(p, "streak_reward", "days", s.days);
        }
    }
}
