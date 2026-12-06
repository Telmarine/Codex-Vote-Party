package com.tac5studios.codexvoteparty.party.styles;

import com.tac5studios.codexvoteparty.CodexVoteParty;
import com.tac5studios.codexvoteparty.compat.V;
import com.tac5studios.codexvoteparty.config.Configs;
import com.tac5studios.codexvoteparty.config.Toml;
import com.tac5studios.codexvoteparty.party.PartyUtil;
import com.tac5studios.codexvoteparty.party.Style;
import com.tac5studios.codexvoteparty.party.StyleRun;
import com.tac5studios.codexvoteparty.util.Msg;
import net.minecraft.core.Holder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Buff: potion effects for everyone online, wherever they are. */
public final class BuffRun implements StyleRun {

    private record Buff(Holder<MobEffect> effect, int amplifier, int seconds) {}

    @Override
    public void start(MinecraftServer server) {
        Toml t = Configs.style(Style.BUFF);
        List<Buff> buffs = new ArrayList<>();
        for (String line : t.getList("effects", List.of("minecraft:haste:1:600", "minecraft:speed:0:600", "minecraft:luck:0:600"))) {
            // "namespace:effect:amplifier:seconds" (amplifier 0 = level I)
            String[] p = line.trim().split(":");
            if (p.length < 3) continue;
            try {
                int seconds = Integer.parseInt(p[p.length - 1]);
                int amp = Integer.parseInt(p[p.length - 2]);
                String id = String.join(":", java.util.Arrays.copyOf(p, p.length - 2));
                Holder<MobEffect> e = V.C.effect(id);
                if (e == null) {
                    CodexVoteParty.LOGGER.warn("[VoteParty] Unknown effect in buff.toml: {}", id);
                    continue;
                }
                buffs.add(new Buff(e, Math.max(0, amp), Math.max(1, seconds)));
            } catch (NumberFormatException ex) {
                CodexVoteParty.LOGGER.warn("[VoteParty] Bad effect line in buff.toml: {}", line);
            }
        }
        boolean random = "random".equalsIgnoreCase(t.getString("mode", "all"));
        int count = Math.max(1, t.getInt("random_count", 2));
        Random rnd = new Random();
        for (ServerPlayer p : PartyUtil.eligible(server)) {
            List<Buff> give = new ArrayList<>(buffs);
            if (random) {
                Collections.shuffle(give, rnd);
                give = give.subList(0, Math.min(count, give.size()));
            }
            for (Buff b : give) p.addEffect(new MobEffectInstance(b.effect(), b.seconds() * 20, b.amplifier()));
            if (!give.isEmpty()) Msg.send(p, "buff_got");
        }
    }

    @Override
    public boolean tick(MinecraftServer server) {
        return true;
    }

    @Override
    public void stop(MinecraftServer server) {}
}
