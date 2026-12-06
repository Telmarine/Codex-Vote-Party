package com.tac5studios.codexvoteparty.party.styles;

import com.tac5studios.codexvoteparty.compat.V;
import com.tac5studios.codexvoteparty.config.Configs;
import com.tac5studios.codexvoteparty.config.Toml;
import com.tac5studios.codexvoteparty.data.PartyData;
import com.tac5studios.codexvoteparty.party.PartyManager;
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
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.Difficulty;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Boss: a charged creeper with a rainbow glow and sparkles (a cow on Peaceful, where creepers can't exist). It never explodes; its blasts only knock players back,
 * nobody can die in the fight, and loot is shared by damage dealt.
 */
public final class BossRun implements StyleRun {

    public static final String TAG = "codex_vote_party_boss";
    private static final ChatFormatting[] RAINBOW = {ChatFormatting.RED, ChatFormatting.GOLD, ChatFormatting.YELLOW,
            ChatFormatting.GREEN, ChatFormatting.AQUA, ChatFormatting.BLUE, ChatFormatting.LIGHT_PURPLE, ChatFormatting.DARK_PURPLE};
    private static final int[] SPARKLES = {0xFF3B3B, 0xFF9F1C, 0xFFE33B, 0x4CFF5A, 0x3BE7FF, 0x3B6BFF, 0xC73BFF, 0xFF5FD2, 0xFFFFFF};

    private static BossRun active;

    private final RandomSource rnd = RandomSource.create();
    private final Map<UUID, Float> damage = new HashMap<>();
    private Mob boss;
    private boolean cow;
    private ServerLevel level;
    private Vec3 home;
    private int ticks, timeLimit, blastEvery, colorEvery, colorIndex, baseRolls, bonusRolls, protectRadius;
    private double blastRadius, blastStrength;
    private boolean ended;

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
        PartyData.Spot spot = PartyManager.spot(Style.BOSS);
        level = PartyUtil.spotLevel(server, spot);
        if (level == null) return;
        home = PartyUtil.spotPos(spot);
        // Peaceful removes every hostile mob, so the boss is a cow there
        cow = level.getDifficulty() == Difficulty.PEACEFUL;
        if (cow) {
            boss = V.C.create(EntityType.COW, level);
        } else {
            boss = V.C.create(EntityType.CREEPER, level);
        }
        if (boss == null) return;
        V.C.moveTo(boss, spot.x, spot.y, spot.z, spot.yaw, 0f);
        boss.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
        boss.setHealth((float) health);
        // Grow the boss to the set height in blocks (0 = normal size)
        double height = Math.max(0, t.getDouble("height", 8));
        var scale = boss.getAttribute(Attributes.SCALE);
        if (height > 0 && scale != null && boss.getBbHeight() > 0) {
            scale.setBaseValue(Math.max(0.0625, Math.min(16, height / boss.getBbHeight())));
        }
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
        sb.addPlayerToTeam(boss.getScoreboardName(), sb.getPlayerTeam(teamName(0)));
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

    /** Removes the rainbow teams left behind if the server stopped mid-fight. */
    public static void clearTeams(MinecraftServer server) {
        Scoreboard sb = server.getScoreboard();
        for (int i = 0; i < RAINBOW.length; i++) {
            PlayerTeam team = sb.getPlayerTeam(teamName(i));
            if (team != null) sb.removePlayerTeam(team);
        }
    }

    public void onHit(ServerPlayer p, float amount) {
        damage.merge(p.getUUID(), amount, Float::sum);
    }

    /** Players near the fight can't die. */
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

    private void cleanup(MinecraftServer server) {
        clearTeams(server);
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
        cleanup(server);
    }
}
