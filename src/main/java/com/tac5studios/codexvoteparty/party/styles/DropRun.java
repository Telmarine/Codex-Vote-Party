package com.tac5studios.codexvoteparty.party.styles;

import com.tac5studios.codexvoteparty.config.Configs;
import com.tac5studios.codexvoteparty.config.Toml;
import com.tac5studios.codexvoteparty.compat.V;
import com.tac5studios.codexvoteparty.party.OwnedItems;
import com.tac5studios.codexvoteparty.party.PartyUtil;
import com.tac5studios.codexvoteparty.party.Style;
import com.tac5studios.codexvoteparty.party.StyleRun;
import com.tac5studios.codexvoteparty.reward.Rewards;
import com.tac5studios.codexvoteparty.util.Msg;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Drop: each player's share rains down around them, wherever they are (no party spot, no teleport). Only the owner
 * sees and picks up their items. Claims don't stop it: the items are only ever for the player they fall around.
 * Anything that hasn't fallen when the rain ends (a player who logged off, say) goes straight to inventory or claim.
 */
public final class DropRun implements StyleRun {

    private final RandomSource rnd = RandomSource.create();
    private final Map<UUID, Deque<ItemStack>> shares = new HashMap<>();
    private final Map<UUID, String> names = new HashMap<>();
    private final List<ItemEntity> spawned = new ArrayList<>();
    private int ticks, duration, interval, despawn, radius, height;

    @Override
    public void start(MinecraftServer server) {
        Toml t = Configs.style(Style.DROP);
        duration = Math.max(1, t.getInt("duration", 20)) * 20;
        despawn = Math.max(5, t.getInt("despawn_seconds", 60)) * 20;
        radius = Math.max(1, t.getInt("radius", 4));
        height = Math.max(2, t.getInt("height", 10));
        int perPlayer = Math.max(1, t.getInt("items_per_player", 10));
        int most = 1;
        for (ServerPlayer p : PartyUtil.eligible(server)) {
            Deque<ItemStack> items = new ArrayDeque<>();
            List<Rewards.Result> other = new ArrayList<>();
            for (Rewards.Result r : Rewards.roll(server, "drop", perPlayer + PartyUtil.bonus(p))) {
                if (r.isItem()) items.add(r.stack());
                else other.add(r);
            }
            if (!other.isEmpty()) Rewards.give(p, other);
            shares.put(p.getUUID(), items);
            names.put(p.getUUID(), p.getName().getString());
            most = Math.max(most, items.size());
        }
        interval = Math.max(1, duration / most);
        Msg.broadcast(server, "drop_start");
    }

    @Override
    public boolean tick(MinecraftServer server) {
        ticks++;
        if (ticks <= duration && ticks % interval == 0) {
            for (Map.Entry<UUID, Deque<ItemStack>> e : shares.entrySet()) {
                ItemStack next = e.getValue().peek();
                if (next == null) continue;
                ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
                if (p == null || !p.isAlive()) continue;
                ServerLevel level = V.C.level(p);
                e.getValue().poll();
                spawned.add(OwnedItems.spawn(level, rainSpot(level, p), next, p.getUUID(), new Vec3(0, -0.1, 0)));
            }
        }
        if (ticks == duration) giveRest(server);
        if (ticks >= duration + despawn) {
            stop(server);
            return true;
        }
        if (ticks > duration) {
            spawned.removeIf(i -> !i.isAlive());
            if (spawned.isEmpty()) return true;
        }
        return false;
    }

    /** A spot around the player, up to `height` blocks above them but under any roof, so it works indoors and in caves too. */
    private Vec3 rainSpot(ServerLevel level, ServerPlayer p) {
        double x = p.getX() + (rnd.nextDouble() - 0.5) * 2 * radius, z = p.getZ() + (rnd.nextDouble() - 0.5) * 2 * radius;
        int base = (int) Math.floor(p.getY()) + 1;
        int top = base;
        for (int dy = 1; dy <= height; dy++) {
            BlockPos bp = BlockPos.containing(x, base + dy, z);
            if (!level.getBlockState(bp).getCollisionShape(level, bp).isEmpty()) break;
            top = base + dy;
        }
        return new Vec3(x, top, z);
    }

    /** Whatever hasn't fallen yet goes straight to the player (or /voteparty claim when they're offline). */
    private void giveRest(MinecraftServer server) {
        for (Map.Entry<UUID, Deque<ItemStack>> e : shares.entrySet()) {
            List<Rewards.Result> rest = new ArrayList<>();
            for (ItemStack s : e.getValue()) rest.add(new Rewards.Result(s, null, 0));
            e.getValue().clear();
            if (!rest.isEmpty()) Rewards.giveOrStore(server, e.getKey(), names.getOrDefault(e.getKey(), e.getKey().toString()), rest);
        }
    }

    @Override
    public void end(MinecraftServer server, boolean rewards) {
        if (rewards) giveRest(server);
        stop(server);
    }

    @Override
    public void stop(MinecraftServer server) {
        for (ItemEntity i : spawned) {
            OwnedItems.forget(i.getId());
            if (i.isAlive()) i.discard();
        }
        spawned.clear();
    }
}
