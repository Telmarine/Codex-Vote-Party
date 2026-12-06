package com.tac5studios.codexvoteparty.party.styles;

import com.tac5studios.codexvoteparty.config.Configs;
import com.tac5studios.codexvoteparty.config.Toml;
import com.tac5studios.codexvoteparty.data.PartyData;
import com.tac5studios.codexvoteparty.hooks.Hooks;
import com.tac5studios.codexvoteparty.party.OwnedItems;
import com.tac5studios.codexvoteparty.party.PartyManager;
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
 * Drop: each player's share rains down around them at the party spot. Only the owner sees and picks up their items.
 * Players who aren't at the spot when the rain ends get the rest of their share straight to inventory (or claim).
 */
public final class DropRun implements StyleRun {

    private final RandomSource rnd = RandomSource.create();
    private final Map<UUID, Deque<ItemStack>> shares = new HashMap<>();
    private final List<ItemEntity> spawned = new ArrayList<>();
    private ServerLevel level;
    private Vec3 center;
    private boolean spotClaimed;
    private int ticks, duration, interval, despawn, radius, height;

    @Override
    public void start(MinecraftServer server) {
        Toml t = Configs.style(Style.DROP);
        duration = Math.max(1, t.getInt("duration", 20)) * 20;
        despawn = Math.max(5, t.getInt("despawn_seconds", 60)) * 20;
        radius = Math.max(1, t.getInt("radius", 8));
        height = Math.max(2, t.getInt("height", 10));
        int perPlayer = Math.max(1, t.getInt("items_per_player", 10));
        PartyData.Spot spot = PartyManager.spot(Style.DROP);
        level = PartyUtil.spotLevel(server, spot);
        if (level != null) {
            center = PartyUtil.spotPos(spot);
            spotClaimed = Hooks.isClaimed(level, PartyUtil.spotBlock(spot));
        }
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
                if (p == null || level == null || p.level() != level || p.position().distanceToSqr(center) > (radius + 8.0) * (radius + 8.0)) continue;
                Vec3 pos = rainSpot(p);
                if (pos == null) continue;
                e.getValue().poll();
                spawned.add(OwnedItems.spawn(level, pos, next, p.getUUID(), new Vec3(0, -0.1, 0)));
            }
        }
        if (ticks == duration) {
            // Anyone not at the spot gets what's left of their share directly
            for (Map.Entry<UUID, Deque<ItemStack>> e : shares.entrySet()) {
                ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
                if (p == null) continue;
                List<Rewards.Result> rest = new ArrayList<>();
                for (ItemStack s : e.getValue()) rest.add(new Rewards.Result(s, null, 0));
                e.getValue().clear();
                if (!rest.isEmpty()) Rewards.give(p, rest);
            }
        }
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

    private Vec3 rainSpot(ServerPlayer p) {
        for (int i = 0; i < 6; i++) {
            double x = p.getX() + (rnd.nextDouble() - 0.5) * 6, z = p.getZ() + (rnd.nextDouble() - 0.5) * 6;
            if ((x - center.x) * (x - center.x) + (z - center.z) * (z - center.z) > radius * radius) {
                x = center.x + (rnd.nextDouble() - 0.5) * radius;
                z = center.z + (rnd.nextDouble() - 0.5) * radius;
            }
            BlockPos bp = BlockPos.containing(x, p.getY(), z);
            if (!Hooks.canSpawnAt(level, bp, spotClaimed)) continue;
            return new Vec3(x, p.getY() + height, z);
        }
        return null;
    }

    @Override
    public void end(MinecraftServer server, boolean rewards) {
        if (rewards) {
            // What hadn't rained down yet goes straight to each player
            for (Map.Entry<UUID, Deque<ItemStack>> e : shares.entrySet()) {
                ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
                if (p == null) continue;
                List<Rewards.Result> rest = new ArrayList<>();
                for (ItemStack s : e.getValue()) rest.add(new Rewards.Result(s, null, 0));
                e.getValue().clear();
                if (!rest.isEmpty()) Rewards.give(p, rest);
            }
        }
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
