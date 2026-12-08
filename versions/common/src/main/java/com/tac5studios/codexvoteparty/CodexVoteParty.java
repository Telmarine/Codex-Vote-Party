package com.tac5studios.codexvoteparty;

import com.mojang.logging.LogUtils;
import com.tac5studios.codexvoteparty.config.Features;
import com.tac5studios.codexvoteparty.config.Configs;
import com.tac5studios.codexvoteparty.data.PartyData;
import com.tac5studios.codexvoteparty.detect.RewardDetector;
import com.tac5studios.codexvoteparty.party.OwnedItems;
import com.tac5studios.codexvoteparty.party.PartyManager;
import com.tac5studios.codexvoteparty.top.TopVoters;
import com.tac5studios.codexvoteparty.vote.BuiltInListener;
import com.tac5studios.codexvoteparty.vote.VoteHooks;
import net.minecraft.server.MinecraftServer;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/** Codex: Vote Party. Votes fill a server-wide meter; a full meter starts a party for everyone online. */
@Mod(CodexVoteParty.MOD_ID)
public final class CodexVoteParty {

    public static final String MOD_ID = "codex_vote_party";
    public static final Logger LOGGER = LogUtils.getLogger();

    private static MinecraftServer server;

    public CodexVoteParty(ModContainer container) {
        Features.register(container);
        NeoForge.EVENT_BUS.addListener(CodexVoteParty::onStarted);
        NeoForge.EVENT_BUS.addListener(CodexVoteParty::onStopping);
        NeoForge.EVENT_BUS.addListener(CodexVoteParty::onTick);
        if (net.neoforged.fml.ModList.get().isLoaded("elements_vault")) com.tac5studios.codexvoteparty.hooks.ShardCurrency.listen();
    }

    public static MinecraftServer server() {
        return server;
    }

    private static void onStarted(ServerStartedEvent e) {
        server = e.getServer();
        Configs.loadAll();
        PartyData.load(server);
        com.tac5studios.codexvoteparty.data.History.init(server);
        PartyManager.restore();
        com.tac5studios.codexvoteparty.reward.PresentDispense.register();
        com.tac5studios.codexvoteparty.party.styles.BossRun.clearTeams(server);
        RewardDetector.scan();
        VoteHooks.install(server);
        if (Features.on(Features.Switch.BUILTIN_LISTENER)) BuiltInListener.start();
        LOGGER.info("[VoteParty] Ready. Meter {}/{}.", PartyData.get().meter, Configs.settings().goal);
    }

    private static void onStopping(ServerStoppingEvent e) {
        BuiltInListener.stop();
        PartyManager.shutdown();
        com.tac5studios.codexvoteparty.party.VaultFx.finishAll(e.getServer());
        PartyData.save();
        com.tac5studios.codexvoteparty.data.Shards.close();
        com.tac5studios.codexvoteparty.data.History.close();
        server = null;
    }

    private static void onTick(ServerTickEvent.Post e) {
        if (server == null) return;
        VoteHooks.drain(server);
        OwnedItems.tick();
        PartyManager.tick(server);
        com.tac5studios.codexvoteparty.party.VaultFx.tick(server);
        if (server.getTickCount() % 20 == 0) TopVoters.tick(server);
        if (server.getTickCount() % 1200 == 0) PartyData.saveIfDirty();
        if (server.getTickCount() % 100 == 0) com.tac5studios.codexvoteparty.data.Shards.saveIfDirty();
    }
}
