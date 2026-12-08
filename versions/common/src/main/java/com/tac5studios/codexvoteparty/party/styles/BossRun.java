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
    /** One fighter per boss: the mob, its health bar and its balloon pop. */
    private static final class Fighter {
        Mob mob;
        FightBar bar;
        int popTick = -1;
        double popScale = 1;

        Fighter(Mob mob) {
            this.mob = mob;
        }

        boolean popping() {
            return popTick >= 0;
        }
    }

    private final List<Fighter> bosses = new java.util.ArrayList<>();
    private ServerLevel level;
    private Vec3 home;
    private int ticks, timeLimit, blastEvery, colorEvery, colorIndex, baseRolls, bonusRolls, protectRadius;
    private int fireballEvery, fireballTargets, fireballPower;
    /** Knockout: a lethal fireball sends the player to the knockout spot, out of the boss loot. */
    private boolean knockout;
    private int restoreRadius, restoreLevel;
    // Knocked out players stay in the knockout area until the fight ends
    private boolean hold;
    private double holdRadius;
    private final java.util.Set<UUID> knockedOut = new java.util.HashSet<>();
    public static final String KNOCKOUT_SPOT = "knockout";
    private final java.util.List<LargeFireball> fireballs = new java.util.ArrayList<>();
    private int thrown;
    private double blastRadius, blastStrength;
    private boolean ended;
    private int popFireworks;
    private boolean popOn = true;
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
        hold = t.getBool("hold", true);
        holdRadius = Math.max(2, t.getDouble("hold_radius", 8));
        PartyData.Spot spot = PartyManager.spot(Style.BOSS);
        level = PartyUtil.spotLevel(server, spot);
        if (level == null) return;
        home = PartyUtil.spotPos(spot);
        // Peaceful removes every hostile mob, so the boss is a cow there
        boolean cow = level.getDifficulty() == Difficulty.PEACEFUL;
        // How many bosses: a fixed number, or one more for every players_per_boss players near the fight
        int count = Math.max(1, t.getInt("bosses", 1));
        int perBoss = Math.max(0, t.getInt("players_per_boss", 0));
        if (perBoss > 0) {
            int players = Math.max(1, PartyUtil.near(level, home, protectRadius).size());
            count = (players + perBoss - 1) / perBoss;
        }
        count = Math.max(1, Math.min(Math.max(1, Math.min(10, t.getInt("max_bosses", 3))), count));
        boolean barOn = t.getBool("boss_bar", true);
        String barColor = t.getString("boss_bar_color", "red");
        int barRange = t.getInt("boss_bar_range", 64);
        barName = cow ? "boss_bar_cow" : "boss_bar_creeper";
        active = this;
        ensureTeams(server);
        for (int n = 0; n < count; n++) {
            PathfinderMob boss = cow ? V.C.create(EntityType.COW, level) : V.C.create(EntityType.CREEPER, level);
            if (boss == null) continue;
            // The first boss stands on the spot, the others in a ring around it
            double angle = Math.PI * 2 * n / count, ring = n == 0 && count == 1 ? 0 : 6;
            double bx = spot.x + Math.cos(angle) * ring, bz = spot.z + Math.sin(angle) * ring;
            V.C.moveTo(boss, bx, spot.y, bz, spot.yaw, 0f);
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
            V.C.restrictTo(boss, PartyUtil.spotBlock(spot), Math.max(6, protectRadius / 3));
            Fighter f = new Fighter(boss);
            if (barOn) f.bar = new FightBar(barColor, net.minecraft.world.BossEvent.BossBarColor.RED, barRange);
            bosses.add(f);
            level.addFreshEntity(boss);
            paint(server, boss, n * 2);
        }
        if (bosses.isEmpty()) {
            active = null;
            return;
        }
        com.tac5studios.codexvoteparty.data.History.log("boss: " + bosses.size() + " boss(es), " + (int) health + " health each");
        Msg.broadcast(server, "boss_spawn");
    }

    private static String teamName(int i) {
        return "cvp_rainbow_" + i;
    }

    private Fighter fighter(Entity e) {
        for (Fighter f : bosses) if (f.mob == e || f.mob.getUUID().equals(e.getUUID())) return f;
        return null;
    }

    public boolean isBoss(Entity e) {
        return fighter(e) != null;
    }

    /** How many bosses are in this fight right now. */
    public int bossCount() {
        return bosses.size();
    }

    /** A boss joining the world (spawned, or its chunk loaded again). */
    public boolean adopt(net.minecraft.world.entity.Entity e) {
        Fighter f = fighter(e);
        if (f == null) return false;
        if (e instanceof Mob m) f.mob = m;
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

    /** Knocked out players who wander more than hold_radius from the knockout spot are put back on it. */
    @SuppressWarnings("resource")
    private void holdKnockedOut(MinecraftServer server) {
        if (knockedOut.isEmpty()) return;
        PartyData.Spot spot = PartyData.get().spots.get(KNOCKOUT_SPOT);
        ServerLevel to = spot == null ? null : PartyUtil.spotLevel(server, spot);
        if (to == null) return;
        Vec3 at = PartyUtil.spotPos(spot);
        for (UUID id : knockedOut) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null || !p.isAlive() || p.isSpectator()) continue;
            if (V.C.level(p) == to && p.position().distanceToSqr(at) <= holdRadius * holdRadius) continue;
            if (p.isPassenger()) p.stopRiding();
            V.C.teleport(p, to, spot.x, spot.y, spot.z, p.getYRot(), p.getXRot());
            Msg.send(p, "boss_knockout_hold");
        }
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
        if (level == null || bosses.isEmpty()) return true;
        if (ended) return true;
        ticks++;
        // A boss is gone for good when it's dead or destroyed; one in an unloaded chunk still counts and waits
        bosses.removeIf(f -> {
            if (f.popping()) return false;
            boolean gone = f.mob.isDeadOrDying() || (f.mob.isRemoved() && f.mob.getRemovalReason() != null && f.mob.getRemovalReason().shouldDestroy());
            if (gone && f.bar != null) f.bar.remove();
            return gone;
        });
        Vec3 lastPop = null;
        var it = bosses.iterator();
        while (it.hasNext()) {
            Fighter f = it.next();
            if (!f.popping() || f.mob.isRemoved()) continue;
            f.popTick++;
            PopFx.swell(level, f.mob, f.popTick, f.popScale);
            if (f.bar != null) f.bar.update(server, level, f.mob.position(), Msg.text(barName), 0f);
            if (f.popTick >= PopFx.POP_TICKS) {
                lastPop = f.mob.position();
                PopFx.pop(level, f.mob);
                f.mob.discard();
                if (f.bar != null) f.bar.remove();
                it.remove();
            }
        }
        if (bosses.isEmpty()) {
            if (lastPop != null && popFireworks > 0) PopFx.fireworks(level, lastPop, popFireworks);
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
        boolean colorTick = ticks % colorEvery == 0;
        if (colorTick) colorIndex = (colorIndex + 1) % RAINBOW.length;
        for (int n = 0; n < bosses.size(); n++) {
            Fighter f = bosses.get(n);
            Mob boss = f.mob;
            // Chunk unloaded: this boss waits (and the clock keeps running)
            if (boss.isRemoved() || f.popping()) continue;
            if (f.bar != null && ticks % 5 == 0) {
                f.bar.update(server, level, home, Msg.text(barName), boss.getHealth() / Math.max(1f, boss.getMaxHealth()));
            }
            if (boss instanceof Creeper creeper) creeper.setSwellDir(-1);
            if (colorTick) paint(server, boss, colorIndex + n * 2);
            sparkle(level, rnd, boss, ticks);
        }
        if (ticks % blastEvery == 0) for (Fighter f : bosses) if (!f.mob.isRemoved() && !f.popping()) blast(f.mob);
        if (fireballEvery > 0 && ticks % fireballEvery == 0) fireballs();
        if (ticks % 20 == 0) restore(server);
        if (hold && ticks % 5 == 0) holdKnockedOut(server);
        return false;
    }

    /** A harmless blast: knockback and a show, no damage, no block damage. */
    private void blast(Mob boss) {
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
        List<Mob> throwers = new java.util.ArrayList<>();
        for (Fighter f : bosses) if (!f.mob.isRemoved() && !f.popping()) throwers.add(f.mob);
        if (throwers.isEmpty()) return;
        // Each throw comes from one of the bosses still standing
        Mob boss = throwers.get(rnd.nextInt(throwers.size()));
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
     * A player landed the killing hit on a boss: instead of falling over, it swells up like a creeper about to blow and
     * pops like a party balloon. False when pop is off in boss.toml (it just dies).
     */
    public boolean startPop(Entity e) {
        Fighter f = fighter(e);
        if (!popOn || f == null || level == null) return false;
        if (f.popping()) return true;
        f.popTick = 0;
        f.popScale = PopFx.start(level, f.mob);
        // The last boss standing: clear the fireballs still in the air
        boolean last = true;
        for (Fighter o : bosses) {
            if (o != f && !o.popping()) {
                last = false;
                break;
            }
        }
        if (last) {
            for (LargeFireball fb : fireballs) if (!fb.isRemoved()) fb.discard();
            fireballs.clear();
        }
        return true;
    }

    /** True while this fight's health bar is showing to the player. */
    public boolean barShows(ServerPlayer p) {
        for (Fighter f : bosses) if (f.bar != null && f.bar.shows(p)) return true;
        return false;
    }

    /** Damage protection from players, 4% per level (like the Protection enchantment), up to 80%. */
    public static double protection() {
        return Math.max(0, Math.min(20, Configs.style(Style.BOSS).getInt("protection", 0))) * 0.04;
    }

    private void cleanup(MinecraftServer server) {
        for (Fighter f : bosses) if (f.bar != null) f.bar.remove();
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
        for (Fighter f : bosses) if (!f.mob.isRemoved()) f.mob.discard();
        bosses.forEach(f -> {
            if (f.bar != null) f.bar.remove();
        });
        bosses.clear();
        for (LargeFireball f : fireballs) if (!f.isRemoved()) f.discard();
        fireballs.clear();
        cleanup(server);
    }
}
