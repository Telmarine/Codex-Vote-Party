package com.tac5studios.codexvoteparty.party.styles;

import com.tac5studios.codexvoteparty.compat.V;
import com.tac5studios.codexvoteparty.config.Configs;
import com.tac5studios.codexvoteparty.config.Toml;
import com.tac5studios.codexvoteparty.data.PartyData;
import com.tac5studios.codexvoteparty.party.FightBar;
import com.tac5studios.codexvoteparty.party.PartyManager;
import com.tac5studios.codexvoteparty.party.PopFx;
import com.tac5studios.codexvoteparty.party.PartyUtil;
import com.tac5studios.codexvoteparty.party.Style;
import com.tac5studios.codexvoteparty.party.StyleRun;
import com.tac5studios.codexvoteparty.reward.Rewards;
import com.tac5studios.codexvoteparty.util.Msg;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.SwellGoal;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.LargeFireball;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.Difficulty;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Boss: a charged creeper with a rainbow glow and sparkles (a cow on Peaceful, where creepers can't exist). It never explodes; its blasts only knock players back,
 * nobody can die in the fight, and loot is shared by damage dealt.
 */
public final class BossRun implements StyleRun {

    public static final String TAG = "codex_vote_party_boss";
    /** Tag on the boss's fireballs: they hurt players but never break blocks. */
    public static final String FIREBALL_TAG = "codex_vote_party_fireball";
    private static final ChatFormatting[] RAINBOW = {ChatFormatting.RED, ChatFormatting.GOLD, ChatFormatting.YELLOW,
            ChatFormatting.GREEN, ChatFormatting.AQUA, ChatFormatting.BLUE, ChatFormatting.LIGHT_PURPLE, ChatFormatting.DARK_PURPLE};
    private static final int[] SPARKLES = {0xFF3B3B, 0xFF9F1C, 0xFFE33B, 0x4CFF5A, 0x3BE7FF, 0x3B6BFF, 0xC73BFF, 0xFF5FD2, 0xFFFFFF};

    private static BossRun active;

    private final RandomSource rnd = RandomSource.create();
    private final Map<UUID, Float> damage = new HashMap<>();
    private Mob boss;
    private ServerLevel level;
    private Vec3 home;
    private int ticks, timeLimit, blastEvery, colorEvery, colorIndex, baseRolls, bonusRolls, protectRadius;
    private int fireballEvery, fireballTargets, fireballPower;
    /** Knockout: a lethal fireball sends the player to the knockout spot, out of the boss loot. */
    private boolean knockout;
    private int restoreRadius, restoreLevel;
    private final java.util.Set<UUID> knockedOut = new java.util.HashSet<>();
    public static final String KNOCKOUT_SPOT = "knockout";
    private final java.util.List<LargeFireball> fireballs = new java.util.ArrayList<>();
    private int thrown;
    private double blastRadius, blastStrength;
    private boolean ended;
    // Balloon pop when beaten: ticks since the killing hit (-1 = not popping)
    private int popTick = -1, popFireworks;
    private double popScale = 1;
    private boolean popOn = true;
    private FightBar bar;
    private String barName = "boss_bar_creeper";

    public static BossRun active() {
        return active;
    }

    @Override
    public void start(MinecraftServer server) {
        Toml t = Configs.style(Style.BOSS);
        double health = Math.max(1, t.getDouble("health", 1000));
        timeLimit = Math.max(30, t.getInt("time_limit", 300)) * 20;
        blastEvery = Math.max(1, t.getInt("blast_every", 6)) * 20;
        blastRadius = Math.max(1, t.getDouble("blast_radius", 6));
        blastStrength = Math.max(0, t.getDouble("blast_strength", 1.5));
        colorEvery = Math.max(1, t.getInt("color_every_ticks", 8));
        baseRolls = Math.max(0, t.getInt("base_rolls", 1));
        bonusRolls = Math.max(0, t.getInt("bonus_rolls", 5));
        protectRadius = Math.max(8, t.getInt("protect_radius", 32));
        fireballEvery = Math.max(0, t.getInt("fireball_every", 3)) * 20;
        fireballTargets = Math.max(1, t.getInt("fireball_targets", 5));
        fireballPower = Math.max(0, Math.min(4, t.getInt("fireball_power", 1)));
        knockout = t.getBool("knockout", true);
        popOn = t.getBool("pop", true);
        popFireworks = Math.max(0, Math.min(10, t.getInt("fireworks", 3)));
        restoreRadius = Math.max(1, t.getInt("restore_radius", 8));
        restoreLevel = Math.max(1, Math.min(10, t.getInt("restore_level", 5)));
        PartyData.Spot spot = PartyManager.spot(Style.BOSS);
        level = PartyUtil.spotLevel(server, spot);
        if (level == null) return;
        home = PartyUtil.spotPos(spot);
        // Peaceful removes every hostile mob, so the boss is a cow there
        boolean cow = level.getDifficulty() == Difficulty.PEACEFUL;
        if (cow) {
            boss = V.C.create(EntityType.COW, level);
        } else {
            boss = V.C.create(EntityType.CREEPER, level);
        }
        if (boss == null) return;
        V.C.moveTo(boss, spot.x, spot.y, spot.z, spot.yaw, 0f);
        java.util.Objects.requireNonNull(boss.getAttribute(Attributes.MAX_HEALTH)).setBaseValue(health);
        boss.setHealth((float) health);
        // size: how tall the boss is in blocks (0 = normal size); "height" is the older name
        double height = Math.max(0, t.getDouble("size", t.getDouble("height", 8)));
        var scale = boss.getAttribute(Attributes.SCALE);
        if (height > 0 && scale != null && boss.getBbHeight() > 0) {
            scale.setBaseValue(Math.max(0.0625, Math.min(16, height / boss.getBbHeight())));
        }
        // speed: walking speed compared to normal (1 = normal)
        var speedAttr = boss.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speedAttr != null) speedAttr.setBaseValue(speedAttr.getBaseValue() * Math.max(0.1, Math.min(5, t.getDouble("speed", 1))));
        // knockback: how far a hit pushes it (1 = normal, 0 = not at all)
        var kbAttr = boss.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        if (kbAttr != null) kbAttr.setBaseValue(1 - Math.max(0, Math.min(1, t.getDouble("knockback", 1))));
        if (boss instanceof Creeper creeper) {
            V.C.powerCreeper(creeper);
            creeper.goalSelector.removeAllGoals(g -> g instanceof SwellGoal);
        }
        boss.setPersistenceRequired();
        boss.setGlowingTag(true);
        boss.addTag(TAG);
        boss.setCustomName(Msg.plain(cow ? "&d&lParty Cow" : "&d&lParty Creeper"));
        boss.setCustomNameVisible(true);
        if (boss instanceof PathfinderMob pm) V.C.restrictTo(pm, PartyUtil.spotBlock(spot), Math.max(6, protectRadius / 3));
        active = this;
        level.addFreshEntity(boss);
        Scoreboard sb = server.getScoreboard();
        for (int i = 0; i < RAINBOW.length; i++) {
            PlayerTeam team = sb.getPlayerTeam(teamName(i));
            if (team == null) team = sb.addPlayerTeam(teamName(i));
            team.setColor(RAINBOW[i]);
        }
        PlayerTeam first = sb.getPlayerTeam(teamName(0));
        if (first != null) sb.addPlayerToTeam(boss.getScoreboardName(), first);
        if (t.getBool("boss_bar", true)) {
            bar = new FightBar(t.getString("boss_bar_color", "red"), net.minecraft.world.BossEvent.BossBarColor.RED, t.getInt("boss_bar_range", 64));
            barName = cow ? "boss_bar_cow" : "boss_bar_creeper";
        }
        Msg.broadcast(server, "boss_spawn");
    }

    private static String teamName(int i) {
        return "cvp_rainbow_" + i;
    }

    public boolean isBoss(Entity e) {
        return e == boss;
    }

    /** The boss joining the world (spawned, or its chunk loaded again). */
    public boolean adopt(net.minecraft.world.entity.Entity e) {
        if (boss == null || !boss.getUUID().equals(e.getUUID())) return false;
        if (e instanceof Mob m) boss = m;
        return true;
    }

    // ---------- rainbow glow, shared with the Piñata ----------

    public static int rainbowSize() {
        return RAINBOW.length;
    }

    /** Makes the rainbow glow teams if they aren't there yet. */
    public static void ensureTeams(MinecraftServer server) {
        Scoreboard sb = server.getScoreboard();
        for (int i = 0; i < RAINBOW.length; i++) {
            PlayerTeam team = sb.getPlayerTeam(teamName(i));
            if (team == null) team = sb.addPlayerTeam(teamName(i));
            team.setColor(RAINBOW[i]);
        }
    }

    /** Sets an entity's glow to rainbow color i. */
    public static void paint(MinecraftServer server, Entity e, int i) {
        Scoreboard sb = server.getScoreboard();
        PlayerTeam team = sb.getPlayerTeam(teamName(Math.floorMod(i, RAINBOW.length)));
        if (team != null) sb.addPlayerToTeam(e.getScoreboardName(), team);
    }

    /** Colored sparkles around an entity, sized to it. */
    public static void sparkle(ServerLevel level, RandomSource rnd, Entity e, int ticks) {
        if (ticks % 2 != 0) return;
        double w = Math.max(1.4, e.getBbWidth() * 1.2), h = Math.max(1.9, e.getBbHeight());
        int count = (int) Math.max(3, Math.min(12, w * h / 2));
        for (int i = 0; i < count; i++) {
            int color = SPARKLES[rnd.nextInt(SPARKLES.length)];
            V.C.particles(level, V.C.dust(color, 1.2f), e.getX() + (rnd.nextDouble() - 0.5) * w,
                    e.getY() + rnd.nextDouble() * h, e.getZ() + (rnd.nextDouble() - 0.5) * w, 1, 0, 0, 0, 0);
        }
        if (ticks % 10 == 0) V.C.particles(level, ParticleTypes.END_ROD, e.getX(), e.getY() + h / 2, e.getZ(), 4, w / 3, h / 3, w / 3, 0.02);
    }

    /** Removes the rainbow teams left behind if the server stopped mid-fight. */
    public static void clearTeams(MinecraftServer server) {
        Scoreboard sb = server.getScoreboard();
        for (int i = 0; i < RAINBOW.length; i++) {
            PlayerTeam team = sb.getPlayerTeam(teamName(i));
            if (team != null) sb.removePlayerTeam(team);
        }
    }

    public void onHit(ServerPlayer p, float amount) {
        // Knocked out players keep what they earned, but get no share of the boss loot
        if (knockedOut.contains(p.getUUID())) return;
        damage.merge(p.getUUID(), amount, Float::sum);
    }

    /**
     * A fireball took a player's last heart: they go to the knockout spot (or back where they came from when none is
     * set) with half a heart, and are out of the boss loot. False when knockout is off, so they just stay at half a heart.
     */
    public boolean knockOut(ServerPlayer p) {
        if (!knockout || !protects(p)) return false;
        knockedOut.add(p.getUUID());
        damage.remove(p.getUUID());
        p.setHealth(1f);
        p.clearFire();
        PartyData.Spot spot = PartyData.get().spots.get(KNOCKOUT_SPOT);
        ServerLevel to = spot == null ? null : PartyUtil.spotLevel(com.tac5studios.codexvoteparty.CodexVoteParty.server(), spot);
        if (to != null) {
            if (p.isPassenger()) p.stopRiding();
            V.C.teleport(p, to, spot.x, spot.y, spot.z, spot.yaw, spot.pitch);
        } else {
            PartyManager.sendHome(p);
        }
        Msg.send(p, "boss_knocked_out");
        com.tac5studios.codexvoteparty.data.History.log("boss: " + p.getName().getString() + " knocked out");
        return true;
    }

    /** Fireballs thrown so far this fight. */
    public int fireballsThrown() {
        return thrown;
    }

    public boolean isKnockedOut(UUID player) {
        return knockedOut.contains(player);
    }

    /** Players at the knockout spot get their hearts back fast while the fight runs. */
    private void restore(MinecraftServer server) {
        PartyData.Spot spot = PartyData.get().spots.get(KNOCKOUT_SPOT);
        ServerLevel at = spot == null ? null : PartyUtil.spotLevel(server, spot);
        if (at == null) return;
        var regen = V.C.effect("minecraft:regeneration");
        if (regen == null) return;
        for (ServerPlayer p : PartyUtil.near(at, PartyUtil.spotPos(spot), restoreRadius)) {
            if (p.getHealth() < p.getMaxHealth()) {
                p.addEffect(new net.minecraft.world.effect.MobEffectInstance(regen, 50, restoreLevel - 1, true, true));
            }
        }
    }

    /** Players near the fight can't die. */
    @SuppressWarnings("resource")
    public boolean protects(ServerPlayer p) {
        return level != null && p.level() == level && p.position().distanceToSqr(home) <= protectRadius * (double) protectRadius;
    }

    @Override
    public boolean tick(MinecraftServer server) {
        if (level == null || boss == null) return true;
        if (ended) return true;
        ticks++;
        if (boss.isRemoved() && (boss.getRemovalReason() == null || !boss.getRemovalReason().shouldDestroy())) {
            // Chunk unloaded: the fight waits (and the clock keeps running)
            if (ticks >= timeLimit) {
                Msg.broadcast(server, "boss_timeout");
                reward(server);
                stop(server);
                return true;
            }
            return false;
        }
        if (popTick >= 0) {
            popTick++;
            PopFx.swell(level, boss, popTick, popScale);
            if (bar != null) bar.update(server, level, home, Msg.text(barName), 0f);
            if (popTick >= PopFx.POP_TICKS) {
                Vec3 at = boss.position();
                PopFx.pop(level, boss);
                boss.discard();
                if (popFireworks > 0) PopFx.fireworks(level, at, popFireworks);
                Msg.broadcast(server, "boss_defeated");
                reward(server);
                cleanup(server);
                return true;
            }
            return false;
        }
        if (boss.isDeadOrDying() || boss.isRemoved()) {
            Msg.broadcast(server, "boss_defeated");
            reward(server);
            cleanup(server);
            return true;
        }
        if (ticks >= timeLimit) {
            Msg.broadcast(server, "boss_timeout");
            reward(server);
            stop(server);
            return true;
        }
        if (bar != null && ticks % 5 == 0) {
            bar.update(server, level, home, Msg.text(barName), boss.getHealth() / Math.max(1f, boss.getMaxHealth()));
        }
        if (boss instanceof Creeper creeper) creeper.setSwellDir(-1);
        if (ticks % colorEvery == 0) {
            colorIndex = (colorIndex + 1) % RAINBOW.length;
            Scoreboard sb = server.getScoreboard();
            PlayerTeam team = sb.getPlayerTeam(teamName(colorIndex));
            if (team != null) sb.addPlayerToTeam(boss.getScoreboardName(), team);
        }
        if (ticks % 2 == 0) {
            for (int i = 0; i < 3; i++) {
                int color = SPARKLES[rnd.nextInt(SPARKLES.length)];
                V.C.particles(level, V.C.dust(color, 1.2f), boss.getX() + (rnd.nextDouble() - 0.5) * 1.4,
                        boss.getY() + rnd.nextDouble() * 1.9, boss.getZ() + (rnd.nextDouble() - 0.5) * 1.4, 1, 0, 0, 0, 0);
            }
            if (ticks % 10 == 0) {
                V.C.particles(level, ParticleTypes.END_ROD, boss.getX(), boss.getY() + 1, boss.getZ(), 4, 0.5, 0.8, 0.5, 0.02);
            }
        }
        if (ticks % blastEvery == 0) blast();
        if (fireballEvery > 0 && ticks % fireballEvery == 0) fireballs();
        if (ticks % 20 == 0) restore(server);
        return false;
    }

    /** A harmless blast: knockback and a show, no damage, no block damage. */
    private void blast() {
        Vec3 c = boss.position();
        V.C.playSound(level, c.x, c.y, c.z, SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, SoundSource.HOSTILE, 2f, 0.7f);
        V.C.particles(level, ParticleTypes.EXPLOSION, c.x, c.y + 1, c.z, 3, 1, 0.5, 1, 0);
        for (int i = 0; i < 24; i++) {
            V.C.particles(level, V.C.dust(SPARKLES[rnd.nextInt(SPARKLES.length)], 2f),
                    c.x + (rnd.nextDouble() - 0.5) * blastRadius, c.y + rnd.nextDouble() * 2, c.z + (rnd.nextDouble() - 0.5) * blastRadius,
                    1, 0, 0, 0, 0);
        }
        for (ServerPlayer p : PartyUtil.near(level, c, blastRadius)) {
            Vec3 d = p.position().subtract(c);
            double dist = Math.max(0.5, d.length());
            Vec3 push = new Vec3(d.x / dist, 0, d.z / dist).scale(blastStrength * (1 - dist / (blastRadius + 1)));
            p.push(push.x, 0.4 * blastStrength, push.z);
            p.hurtMarked = true;
        }
    }

    /** Ghast fireballs at up to fireball_targets random players near the fight. Normal damage, no block damage. */
    private void fireballs() {
        fireballs.removeIf(Entity::isRemoved);
        List<ServerPlayer> near = new java.util.ArrayList<>();
        for (ServerPlayer p : PartyUtil.near(level, home, protectRadius)) {
            if (!p.isSpectator() && !p.isCreative() && p.isAlive()) near.add(p);
        }
        java.util.Collections.shuffle(near, new java.util.Random(rnd.nextLong()));
        Vec3 from = new Vec3(boss.getX(), boss.getY() + boss.getBbHeight() * 0.75, boss.getZ());
        for (int i = 0; i < Math.min(fireballTargets, near.size()); i++) {
            ServerPlayer p = near.get(i);
            if (knockedOut.contains(p.getUUID())) continue;
            Vec3 dir = p.getEyePosition().subtract(from).normalize();
            LargeFireball fb = new LargeFireball(level, boss, dir, fireballPower);
            // Start just outside the boss so it doesn't hit itself
            Vec3 start = from.add(dir.scale(boss.getBbWidth() * 0.6 + 1));
            fb.setPos(start.x, start.y, start.z);
            fb.addTag(FIREBALL_TAG);
            level.addFreshEntity(fb);
            fireballs.add(fb);
            thrown++;
        }
        if (!near.isEmpty()) V.C.playSound(level, from.x, from.y, from.z, SoundEvents.GHAST_SHOOT, SoundSource.HOSTILE, 3f, 0.8f);
    }

    private void reward(MinecraftServer server) {
        if (ended) return;
        ended = true;
        float total = 0;
        for (float f : damage.values()) total += f;
        if (total <= 0) return;
        for (Map.Entry<UUID, Float> e : damage.entrySet()) {
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            double share = e.getValue() / total;
            int rolls = baseRolls + (int) Math.round(share * bonusRolls) + (p != null ? PartyUtil.bonus(p) : 0);
            String name = p != null ? p.getName().getString() : e.getKey().toString();
            Rewards.giveOrStore(server, e.getKey(), name, Rewards.roll(server, "boss", rolls));
            if (p != null) Msg.send(p, "boss_share", "percent", Math.round(share * 100));
        }
    }

    /**
     * A player landed the killing hit: instead of falling over, the boss swells up like a creeper about to blow and
     * pops like a party balloon. False when pop is off in boss.toml (it just dies).
     */
    public boolean startPop() {
        if (!popOn || boss == null || level == null) return false;
        if (popTick >= 0) return true;
        popTick = 0;
        popScale = PopFx.start(level, boss);
        for (LargeFireball f : fireballs) if (!f.isRemoved()) f.discard();
        fireballs.clear();
        return true;
    }

    /** True while this fight's health bar is showing to the player. */
    public boolean barShows(ServerPlayer p) {
        return bar != null && bar.shows(p);
    }

    private void cleanup(MinecraftServer server) {
        if (bar != null) bar.remove();
        bar = null;
        // The Piñata uses the same glow teams; leave them while it's still running
        if (PinataRun.active() == null) clearTeams(server);
        active = null;
    }

    @Override
    public void end(MinecraftServer server, boolean rewards) {
        if (rewards) reward(server);
        stop(server);
    }

    @Override
    public void stop(MinecraftServer server) {
        if (boss != null && !boss.isRemoved()) boss.discard();
        for (LargeFireball f : fireballs) if (!f.isRemoved()) f.discard();
        fireballs.clear();
        cleanup(server);
    }
}
