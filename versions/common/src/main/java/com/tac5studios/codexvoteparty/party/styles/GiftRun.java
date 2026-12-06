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
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Gift: every player gets a Present holding up to 9 rewards. */
public final class GiftRun implements StyleRun {

    @Override
    public void start(MinecraftServer server) {
        int rolls = Math.max(1, Math.min(9, Configs.style(Style.GIFT).getInt("rolls", 3)));
        for (ServerPlayer p : PartyUtil.eligible(server)) {
            List<Rewards.Result> results = Rewards.roll(server, "gift", Math.min(9, rolls + PartyUtil.bonus(p)));
            List<ItemStack> items = new ArrayList<>();
            List<Rewards.Result> other = new ArrayList<>();
            for (Rewards.Result r : results) {
                if (r.isItem() && items.size() < 9) items.add(r.stack());
                else other.add(r);
            }
            if (!other.isEmpty()) Rewards.give(p, other);
            if (items.isEmpty()) continue;
            Rewards.give(p, List.of(new Rewards.Result(PartyItems.present(items), null, 0)));
            Msg.send(p, "gift_got");
        }
    }

    @Override
    public boolean tick(MinecraftServer server) {
        return true;
    }

    @Override
    public void stop(MinecraftServer server) {}
}
