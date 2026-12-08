package com.tac5studios.codexvoteparty.party;

import com.tac5studios.codexvoteparty.CodexVoteParty;
import com.tac5studios.codexvoteparty.compat.V;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The party balloon pop for a beaten Boss or Piñata llama: it swells up like a creeper about to blow (a creeper uses
 * its real fuse animation), then pops in a burst of confetti and sparks instead of falling over.
 */
public final class PopFx {

    /** Ticks from the killing hit to the pop. A creeper's fuse is 30 ticks, so this stays under it. */
    public static final int POP_TICKS = 24;
    /** On a mob that is popping: nothing a player or mob does can hurt it any more. */
    public static final String TAG = "codex_vote_party_popping";

    private static final int[] CONFETTI = {0xFF3B3B, 0xFF9F1C, 0xFFE33B, 0x4CFF5A, 0x3BE7FF, 0x3B6BFF, 0xC73BFF, 0xFF5FD2, 0xFFFFFF};
    private static final RandomSource RND = RandomSource.create();

    private PopFx() {}

    /** Freezes it in place and starts the swell. Returns the size it started at. */
    public static double start(ServerLevel level, Mob mob) {
        mob.setHealth(1f);
        mob.addTag(TAG);
        mob.setNoAi(true);
        mob.setDeltaMovement(Vec3.ZERO);
        if (mob instanceof Creeper c) c.setSwellDir(1);
        sound(level, mob.position(), SoundEvents.CREEPER_PRIMED, 1.5f, 1.2f);
        var scale = mob.getAttribute(Attributes.SCALE);
        return scale == null ? 1 : scale.getBaseValue();
    }

    /** One tick of the swell: grows and throbs, with white sparks, faster as it gets close. */
    public static void swell(ServerLevel level, Mob mob, int tick, double baseScale) {
        if (mob instanceof Creeper c) c.setSwellDir(1);
        var scale = mob.getAttribute(Attributes.SCALE);
        if (scale != null) {
            double grow = 1 + 0.35 * tick / POP_TICKS;
            double throb = (tick / Math.max(1, 4 - tick * 3 / POP_TICKS)) % 2 == 0 ? 1.06 : 1;
            scale.setBaseValue(Math.min(16, baseScale * grow * throb));
        }
        double w = mob.getBbWidth(), h = mob.getBbHeight();
        V.C.particles(level, ParticleTypes.END_ROD, mob.getX(), mob.getY() + h / 2, mob.getZ(), 2, w / 2, h / 3, w / 2, 0.02);
    }

    /** The pop: confetti, sparks and a bang. The caller removes the mob. */
    public static void pop(ServerLevel level, LivingEntity e) {
        double w = Math.max(1, e.getBbWidth()), h = Math.max(1, e.getBbHeight());
        double x = e.getX(), y = e.getY() + h / 2, z = e.getZ();
        int confetti = (int) Math.min(400, 80 + w * h * 12);
        for (int i = 0; i < confetti; i++) {
            int color = CONFETTI[RND.nextInt(CONFETTI.length)];
            V.C.particles(level, V.C.dust(color, 1.5f), x + (RND.nextDouble() - 0.5) * w * 2.2, y + (RND.nextDouble() - 0.5) * h * 1.6,
                    z + (RND.nextDouble() - 0.5) * w * 2.2, 1, 0, 0, 0, 0);
        }
        V.C.particles(level, ParticleTypes.FIREWORK, x, y, z, (int) Math.min(200, 40 + w * h * 4), w / 3, h / 3, w / 3, 0.35);
        V.C.particles(level, ParticleTypes.EXPLOSION, x, y, z, 3, w / 3, h / 4, w / 3, 0);
        V.C.particles(level, ParticleTypes.END_ROD, x, y, z, 30, w / 2, h / 2, w / 2, 0.15);
        sound(level, e.position(), SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, 3f, 1.4f);
        sound(level, e.position(), SoundEvents.FIREWORK_ROCKET_TWINKLE, 2f, 1.2f);
    }

    /**
     * Fires off some rockets around a spot: random Codex: Fireworks rocket presets when that mod is installed,
     * plain colorful rockets otherwise.
     */
    public static void fireworks(ServerLevel level, Vec3 at, int count) {
        List<ItemStack> codex = codexRockets(count);
        for (int i = 0; i < count; i++) {
            ItemStack rocket = i < codex.size() ? codex.get(i) : vanillaRocket();
            double x = at.x + (RND.nextDouble() - 0.5) * 8, z = at.z + (RND.nextDouble() - 0.5) * 8;
            level.addFreshEntity(new FireworkRocketEntity(level, x, at.y + 1, z, rocket));
        }
    }

    private static ItemStack vanillaRocket() {
        FireworkExplosion.Shape[] shapes = {FireworkExplosion.Shape.LARGE_BALL, FireworkExplosion.Shape.STAR, FireworkExplosion.Shape.BURST};
        IntArrayList colors = new IntArrayList();
        for (int i = 0; i < 3; i++) colors.add(CONFETTI[RND.nextInt(CONFETTI.length)]);
        FireworkExplosion boom = new FireworkExplosion(shapes[RND.nextInt(shapes.length)], colors, new IntArrayList(new int[]{0xFFFFFF}), true, true);
        ItemStack stack = new ItemStack(Items.FIREWORK_ROCKET);
        stack.set(DataComponents.FIREWORKS, new Fireworks(1 + RND.nextInt(2), List.of(boom)));
        return stack;
    }

    /** Random rocket presets from Codex: Fireworks, found by reflection so the mod stays optional. */
    private static List<ItemStack> codexRockets(int count) {
        List<ItemStack> out = new ArrayList<>();
        if (count <= 0 || !ModList.get().isLoaded("codex_fireworks")) return out;
        try {
            Class<?> presets = Class.forName("com.tac5studios.codexfireworks.shell.RocketPresets");
            Class<?> preset = Class.forName("com.tac5studios.codexfireworks.shell.RocketPreset");
            Class<?> factory = Class.forName("com.tac5studios.codexfireworks.shell.RocketFactory");
            Map<?, ?> all = (Map<?, ?>) presets.getMethod("all").invoke(null);
            if (all == null || all.isEmpty()) return out;
            List<Object> list = new ArrayList<>(all.values());
            Method rocket = factory.getMethod("rocket", preset, int.class);
            for (int i = 0; i < count; i++) {
                Object stack = rocket.invoke(null, list.get(RND.nextInt(list.size())), 1);
                if (stack instanceof ItemStack s && !s.isEmpty()) out.add(s);
            }
        } catch (Throwable t) {
            CodexVoteParty.LOGGER.debug("[VoteParty] Codex: Fireworks rockets unavailable: {}", t.toString());
        }
        return out;
    }

    private static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.NEUTRAL, volume, pitch);
    }
}
