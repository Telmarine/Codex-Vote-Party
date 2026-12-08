package com.tac5studios.codexvoteparty.party.styles;

import com.tac5studios.codexvoteparty.compat.V;
import com.tac5studios.codexvoteparty.config.Configs;
import com.tac5studios.codexvoteparty.config.Toml;
import com.tac5studios.codexvoteparty.data.PartyData;
import com.tac5studios.codexvoteparty.hooks.Hooks;
import com.tac5studios.codexvoteparty.party.FightBar;
import com.tac5studios.codexvoteparty.party.OwnedItems;
import com.tac5studios.codexvoteparty.party.PartyManager;
import com.tac5studios.codexvoteparty.party.PartyUtil;
import com.tac5studios.codexvoteparty.party.PopFx;
import com.tac5studios.codexvoteparty.party.Style;
import com.tac5studios.codexvoteparty.party.StyleRun;
import com.tac5studios.codexvoteparty.reward.Rewards;
import com.tac5studios.codexvoteparty.util.Msg;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.RangedAttackGoal;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/** Piñata: up to 5 wandering llamas, each a different carpet color. Hitting one knocks out loot only you can see. */
public final class PinataRun implements StyleRun {

    public static final String TAG = "codex_vote_party_pinata";
    private static final ItemStack[] CARPETS = {
            new ItemStack(Items.WHITE_CARPET), new ItemStack(Items.ORANGE_CARPET), new ItemStack(Items.MAGENTA_CARPET),
            new ItemStack(Items.LIGHT_BLUE_CARPET), new ItemStack(Items.YELLOW_CARPET), new ItemStack(Items.LIME_CARPET),
            new ItemStack(Items.PINK_CARPET), new ItemStack(Items.GRAY_CARPET), new ItemStack(Items.LIGHT_GRAY_CARPET),
            new ItemStack(Items.CYAN_CARPET), new ItemStack(Items.PURPLE_CARPET), new ItemStack(Items.BLUE_CARPET),
            new ItemStack(Items.BROWN_CARPET), new ItemStack(Items.GREEN_CARPET), new ItemStack(Items.RED_CARPET),
            new ItemStack(Items.BLACK_CARPET)};

    private static PinataRun active;

    private final RandomSource rnd = RandomSource.create();
    private final List<Llama> llamas = new ArrayList<>();
    /** Damage per llama per player, toward the next loot drop. */
    private final Map<UUID, Map<UUID, Float>> progress = new HashMap<>();
    /** Everyone who hit a given llama, for its final burst. */
    private final Map<UUID, Map<UUID, Boolean>> hitters = new HashMap<>();
    private ServerLevel level;
    private int ticks, timeLimit, dropEvery, burstRolls, colorEvery, colorIndex;
    private boolean glow;
    /** One health bar per llama, named after its carpet color. */
    private final Map<UUID, FightBar> bars = new HashMap<>();
    private final Map<UUID, String> barNames = new HashMap<>();
    private net.minecraft.world.phys.Vec3 center;
    // Llamas popping like party balloons: ticks since the killing hit, and the size they started at
    private final Map<UUID, Integer> popTicks = new HashMap<>();
    private final Map<UUID, Double> popScales = new HashMap<>();
    private boolean popOn = true;

    public static PinataRun active() {
        return active;
    }

    @Override
    public void start(MinecraftServer server) {
        Toml t = Configs.style(Style.PINATA);
        int maxLlamas = Math.max(1, Math.min(5, t.getInt("llama_count", 5)));
        int playersPerLlama = Math.max(1, t.getInt("players_per_llama", 5));
        double healthPerPlayer = Math.max(1, t.getDouble("health_per_player", 50));
        // How big the llamas are (1 = normal size)
        double size = Math.max(0.1, Math.min(16, t.getDouble("size", t.getDouble("scale", 2))));
        // Walking speed compared to a normal llama (1 = normal, 1.25 = 25% faster)
        double speed = Math.max(0.1, Math.min(5, t.getDouble("speed", 1.25)));
        // How far a hit pushes it (1 = normal, 0 = not at all)
        double knockback = Math.max(0, Math.min(1, t.getDouble("knockback", 1)));
        glow = t.getBool("rainbow_glow", true);
        popOn = t.getBool("pop", true);
        colorEvery = Math.max(1, t.getInt("color_every_ticks", 8));
        if (glow) BossRun.ensureTeams(server);
        int radius = Math.max(3, t.getInt("radius", 12));
        timeLimit = Math.max(30, t.getInt("time_limit", 300)) * 20;
        dropEvery = Math.max(1, t.getInt("drop_every_damage", 50));
        burstRolls = Math.max(0, t.getInt("burst_rolls", 3));
        PartyData.Spot spot = PartyManager.spot(Style.PINATA);
        level = PartyUtil.spotLevel(server, spot);
        if (level == null) return;
        active = this;
        BlockPos home = PartyUtil.spotBlock(spot);
        // Llamas and health grow with the players at the party: one llama per players_per_llama (up to llama_count),
        // health_per_player for each player, up to a hard cap of 1000
        java.util.Set<ServerPlayer> there = new java.util.HashSet<>(PartyUtil.near(level, PartyUtil.spotPos(spot), radius + 16));
        PartyData.Spot hub = PartyManager.hub();
        if (hub != null && PartyUtil.spotLevel(server, hub) == level) there.addAll(PartyUtil.near(level, PartyUtil.spotPos(hub), radius + 16));
        int players = Math.max(1, there.size());
        int count = Math.max(1, Math.min(maxLlamas, (players + playersPerLlama - 1) / playersPerLlama));
        double health = Math.min(1000, healthPerPlayer * players);
        com.tac5studios.codexvoteparty.data.History.log("pinata: " + players + " player(s) at the spot, " + count + " llama(s), " + (int) health + " health each");
        boolean spotClaimed = Hooks.isClaimed(level, home);
        List<ItemStack> colors = new ArrayList<>(List.of(CARPETS));
        Collections.shuffle(colors, new Random(rnd.nextLong()));
        for (int i = 0; i < count; i++) {
            Llama l = V.C.create(EntityType.LLAMA, level);
            if (l == null) continue;
            double x = spot.x + (rnd.nextDouble() - 0.5) * 4, z = spot.z + (rnd.nextDouble() - 0.5) * 4;
            if (!Hooks.canSpawnAt(level, BlockPos.containing(x, spot.y, z), spotClaimed)) {
                x = spot.x;
                z = spot.z;
            }
            l.moveTo(x, spot.y, z, rnd.nextFloat() * 360f, 0f);
            java.util.Objects.requireNonNull(l.getAttribute(Attributes.MAX_HEALTH)).setBaseValue(health);
            l.setHealth((float) health);
            var scaleAttr = l.getAttribute(Attributes.SCALE);
            if (scaleAttr != null) scaleAttr.setBaseValue(size);
            var speedAttr = l.getAttribute(Attributes.MOVEMENT_SPEED);
            if (speedAttr != null) speedAttr.setBaseValue(speedAttr.getBaseValue() * speed);
            var kbAttr = l.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
            if (kbAttr != null) kbAttr.setBaseValue(1 - knockback);
            V.C.setCarpet(l, colors.get(i).copy());
            l.setPersistenceRequired();
            l.restrictTo(home, radius);
            l.addTag(TAG);
            l.setCustomName(Msg.plain("&d&lPiñata"));
            l.targetSelector.removeAllGoals(g -> true);
            l.goalSelector.removeAllGoals(g -> g instanceof RangedAttackGoal);
            if (glow) l.setGlowingTag(true);
            llamas.add(l);
            // Bar name from the carpet: "Red Carpet" -> "Red"
            barNames.put(l.getUUID(), colors.get(i).getHoverName().getString().replaceAll("(?i)\\s*carpet$", ""));
            level.addFreshEntity(l);
            if (glow) BossRun.paint(server, l, i * 2);
        }
        center = PartyUtil.spotPos(spot);
        if (t.getBool("boss_bar", true)) {
            String color = t.getString("boss_bar_color", "pink");
            int range = t.getInt("boss_bar_range", 64);
            for (Llama l : llamas) bars.put(l.getUUID(), new FightBar(color, net.minecraft.world.BossEvent.BossBarColor.PINK, range));
        }
        Msg.broadcast(server, "pinata_spawn");
    }

    /** One of this party's llamas joining the world (spawned, or its chunk loaded again). */
    public boolean adopt(net.minecraft.world.entity.Entity e) {
        for (int i = 0; i < llamas.size(); i++) {
            if (llamas.get(i).getUUID().equals(e.getUUID())) {
                if (e instanceof Llama l) llamas.set(i, l);
                return true;
            }
        }
        return false;
    }

    /** A player hit a Piñata: count the damage and drop that player's loot. */
    public void onHit(Llama llama, ServerPlayer p, float amount) {
        if (!llamas.contains(llama)) return;
        hitters.computeIfAbsent(llama.getUUID(), k -> new HashMap<>()).put(p.getUUID(), true);
        Map<UUID, Float> m = progress.computeIfAbsent(llama.getUUID(), k -> new HashMap<>());
        float total = m.getOrDefault(p.getUUID(), 0f) + amount;
        while (total >= dropEvery) {
            total -= dropEvery;
            dropFor(llama, p, 1);
        }
        m.put(p.getUUID(), total);
    }

    /**
     * A player landed the killing hit: the llama swells up like a creeper about to blow, then pops like a party
     * balloon and gives its final burst. False when pop is off in pinata.toml (it just breaks).
     */
    public boolean startPop(Llama l) {
        if (!popOn || level == null || !llamas.contains(l)) return false;
        if (popTicks.containsKey(l.getUUID())) return true;
        popScales.put(l.getUUID(), PopFx.start(level, l));
        popTicks.put(l.getUUID(), 0);
        return true;
    }

    /** A Piñata broke: every player who hit it gets a final burst. */
    public void onBreak(Llama llama, MinecraftServer server) {
        if (!llamas.contains(llama)) return;
        Map<UUID, Boolean> hit = hitters.getOrDefault(llama.getUUID(), Map.of());
        for (UUID id : hit.keySet()) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null) dropFor(llama, p, burstRolls + PartyUtil.bonus(p));
        }
    }

    private void dropFor(Llama llama, ServerPlayer p, int rolls) {
        List<Rewards.Result> other = new ArrayList<>();
        for (Rewards.Result r : Rewards.roll(p.getServer(), "pinata", rolls)) {
            if (!r.isItem()) {
                other.add(r);
                continue;
            }
            Vec3 motion = new Vec3((rnd.nextDouble() - 0.5) * 0.4, 0.35, (rnd.nextDouble() - 0.5) * 0.4);
            OwnedItems.spawn(level, llama.position().add(0, 1.2, 0), r.stack(), p.getUUID(), motion);
        }
        if (!other.isEmpty()) Rewards.give(p, other);
    }

    @Override
    public boolean tick(MinecraftServer server) {
        if (level == null) return true;
        ticks++;
        if (!popTicks.isEmpty()) {
            for (Llama l : new ArrayList<>(llamas)) {
                Integer pt = popTicks.get(l.getUUID());
                if (pt == null || l.isRemoved()) continue;
                pt++;
                PopFx.swell(level, l, pt, popScales.getOrDefault(l.getUUID(), 1.0));
                if (pt >= PopFx.POP_TICKS) {
                    popTicks.remove(l.getUUID());
                    onBreak(l, server);
                    PopFx.pop(level, l);
                    l.discard();
                } else {
                    popTicks.put(l.getUUID(), pt);
                }
            }
        }
        // Gone for good when broken or removed; a llama in an unloaded chunk still counts
        llamas.removeIf(l -> l.isDeadOrDying() || (l.isRemoved() && l.getRemovalReason() != null && l.getRemovalReason().shouldDestroy()));
        if (!bars.isEmpty() && ticks % 5 == 0) {
            java.util.Set<UUID> alive = new java.util.HashSet<>();
            for (Llama l : llamas) {
                alive.add(l.getUUID());
                FightBar b = bars.get(l.getUUID());
                if (b != null) b.update(server, level, center, Msg.text("pinata_bar", "color", barNames.getOrDefault(l.getUUID(), "")),
                        l.getHealth() / Math.max(1f, l.getMaxHealth()));
            }
            // A broken llama's bar goes away
            bars.entrySet().removeIf(e -> {
                if (alive.contains(e.getKey())) return false;
                e.getValue().remove();
                return true;
            });
        }
        if (llamas.isEmpty()) {
            removeBar();
            Msg.broadcast(server, "pinata_done");
            active = null;
            if (BossRun.active() == null) BossRun.clearTeams(server);
            return true;
        }
        if (ticks >= timeLimit) {
            Msg.broadcast(server, "pinata_timeout");
            stop(server);
            return true;
        }
        if (glow) {
            // Rainbow glow and sparkles, like the Boss; each llama a few colors apart
            if (ticks % colorEvery == 0) colorIndex++;
            for (int i = 0; i < llamas.size(); i++) {
                Llama l = llamas.get(i);
                if (l.isRemoved()) continue;
                if (ticks % colorEvery == 0) BossRun.paint(server, l, colorIndex + i * 2);
                BossRun.sparkle(level, rnd, l, ticks);
            }
        }
        return false;
    }

    /** True while this fight's health bar is showing to the player. */
    public boolean barShows(ServerPlayer p) {
        for (FightBar b : bars.values()) if (b.shows(p)) return true;
        return false;
    }

    /** Damage protection from players, 4% per level (like the Protection enchantment), up to 80%. */
    public static double protection() {
        return Math.max(0, Math.min(20, Configs.style(Style.PINATA).getInt("protection", 0))) * 0.04;
    }

    /** How many llama health bars are up right now. */
    public int barCount() {
        return bars.size();
    }

    private void removeBar() {
        for (FightBar b : bars.values()) b.remove();
        bars.clear();
    }

    @Override
    public void stop(MinecraftServer server) {
        removeBar();
        for (Llama l : llamas) if (!l.isRemoved()) l.discard();
        llamas.clear();
        active = null;
        if (BossRun.active() == null) BossRun.clearTeams(server);
    }
}
