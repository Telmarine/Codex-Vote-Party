package com.tac5studios.codexvoteparty.party.styles;

import com.tac5studios.codexvoteparty.config.Configs;
import com.tac5studios.codexvoteparty.party.PartyUtil;
import com.tac5studios.codexvoteparty.party.Style;
import com.tac5studios.codexvoteparty.party.StyleRun;
import com.tac5studios.codexvoteparty.reward.PartyItems;
import com.tac5studios.codexvoteparty.reward.Rewards;
import com.tac5studios.codexvoteparty.util.Msg;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Vault: every player gets Party Keys for the party Vault block. Opening it is handled in PartyEvents. */
public final class VaultRun implements StyleRun {

    @Override
    public void start(MinecraftServer server) {
        int keys = Math.max(1, Configs.style(Style.VAULT).getInt("keys_per_player", 1));
        for (ServerPlayer p : PartyUtil.eligible(server)) {
            Rewards.giveItem(p, PartyItems.key(keys));
            com.tac5studios.codexvoteparty.data.History.log("reward " + p.getName().getString() + ": " + keys + "x Party Key");
            Msg.send(p, "vault_got", "count", keys);
        }
    }

    @Override
    public boolean tick(MinecraftServer server) {
        return true;
    }

    @Override
    public void stop(MinecraftServer server) {}
}
