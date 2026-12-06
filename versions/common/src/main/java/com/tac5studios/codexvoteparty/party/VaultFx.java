package com.tac5studios.codexvoteparty.party;

import com.tac5studios.codexvoteparty.CodexVoteParty;
import com.tac5studios.codexvoteparty.compat.V;
import com.tac5studios.codexvoteparty.config.Configs;
import com.tac5studios.codexvoteparty.data.PartyData;
import com.tac5studios.codexvoteparty.reward.Rewards;
import com.tac5studios.codexvoteparty.util.Msg;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The party Vault's hologram and its opening animation: items cycle above the Vault, slow down, and land on
 * the reward, which then goes to the player.
 */
public final class VaultFx {

    public static final String HOLO_TAG = "codex_vote_party_vault_holo";
    public static final String SPIN_TAG = "codex_vote_party_vault_spin";
    /** Ticks between item changes as the cycle slows down; the reward shows after the last one. */
    private static final int[] STEPS = {2, 2, 2, 2, 2, 3, 3, 3, 4, 4, 5, 6, 7, 9};
    private static final int SHOW_TICKS = 20;

    private static final Map<UUID, Spin> SPINS = new HashMap<>();
    private static Method setItem, setInterp;

    private VaultFx() {}

    private static final class Spin {
        final UUID player;
        final String name;
        final ServerLevel level;
        final BlockPos pos;
        final List<Rewards.Result> result;
        final Display.ItemDisplay display;
        int step, wait, show = -1;

        Spin(ServerPlayer p, ServerLevel level, BlockPos pos, List<Rewards.Result> result, Display.ItemDisplay display) {
            this.player = p.getUUID();
            this.name = p.getName().getString();
            this.level = level;
            this.pos = pos;
            this.result = result;
            this.display = display;
        }
    }

    // ---------- hologram ----------

    /** Puts the hologram over the party Vault (or updates its text). Nothing when the hologram list is empty. */
    public static void hologram(ServerLevel level, PartyData.Spot spot) {
        BlockPos pos = VaultBlock.pos(spot);
        if (!level.isLoaded(pos)) return;
        List<Display.TextDisplay> found = level.getEntitiesOfClass(Display.TextDisplay.class, new AABB(pos).inflate(1, 3, 1),
                e -> e.getTags().contains(HOLO_TAG));
        // One line of text per entry in the list (styles/vault.toml); an empty list means no hologram
        List<String> lines = Configs.style(Style.VAULT).getList("hologram", List.of("&6&lParty Vault"));
        String raw = String.join("\n", lines).replace("{key}", Configs.settings().keyName);
        if (raw.isBlank()) {
            for (Display.TextDisplay d : found) d.discard();
            return;
        }
        Component text = Msg.plain(raw);
        Display.TextDisplay display;
        if (found.isEmpty()) {
            display = V.C.create(EntityType.TEXT_DISPLAY, level);
            if (display == null) return;
            V.C.moveTo(display, pos.getX() + 0.5, pos.getY() + hologramHeight(), pos.getZ() + 0.5, 0, 0);
            display.addTag(HOLO_TAG);
            V.C.setDisplayText(display, text);
            level.addFreshEntity(display);
        } else {
            display = found.getFirst();
            for (int i = 1; i < found.size(); i++) found.get(i).discard();
            V.C.setDisplayText(display, text);
            // Follows hologram_height after a reload
            V.C.moveTo(display, pos.getX() + 0.5, pos.getY() + hologramHeight(), pos.getZ() + 0.5, 0, 0);
        }
    }

    /** Blocks above the bottom of the Vault block (the Vault is 1 block tall). */
    private static double itemHeight() {
        return Configs.style(Style.VAULT).getDouble("item_height", 1.75);
    }

    private static double hologramHeight() {
        return Configs.style(Style.VAULT).getDouble("hologram_height", 2.5);
    }

    public static void removeHologram(ServerLevel level, PartyData.Spot spot) {
        BlockPos pos = VaultBlock.pos(spot);
        if (!level.isLoaded(pos)) return;
        for (Display.TextDisplay d : level.getEntitiesOfClass(Display.TextDisplay.class, new AABB(pos).inflate(1, 3, 1),
                e -> e.getTags().contains(HOLO_TAG))) {
            d.discard();
        }
    }

    // ---------- opening animation ----------

    /** True while this player's Vault is still cycling (a second key isn't used until it lands). */
    public static boolean spinning(ServerPlayer p) {
        return SPINS.containsKey(p.getUUID());
    }

    /** Starts the animation for a reward already rolled. Returns false when it can't run, so the caller gives it now. */
    public static boolean open(ServerPlayer p, ServerLevel level, BlockPos pos, List<Rewards.Result> result) {
        if (!Configs.style(Style.VAULT).getBool("animation", true)) return false;
        Display.ItemDisplay d = V.C.create(EntityType.ITEM_DISPLAY, level);
        if (d == null || !styleDisplay(d)) return false;
        V.C.moveTo(d, pos.getX() + 0.5, pos.getY() + itemHeight(), pos.getZ() + 0.5, 0, 0);
        d.addTag(SPIN_TAG);
        Spin s = new Spin(p, level, pos, result, d);
        setItem(d, preview(CodexVoteParty.server()));
        // Registered before it joins the world, so the leftover check doesn't take it for a crash leftover
        SPINS.put(p.getUUID(), s);
        level.addFreshEntity(d);
        sound(level, pos, SoundEvents.VAULT_OPEN_SHUTTER, 1f, 1f);
        return true;
    }

    public static void tick(MinecraftServer server) {
        if (SPINS.isEmpty()) return;
        Iterator<Spin> it = SPINS.values().iterator();
        while (it.hasNext()) {
            Spin s = it.next();
            if (s.display.isRemoved() && s.show < 0) {
                finish(server, s);
                it.remove();
                continue;
            }
            s.display.setYRot(s.display.getYRot() + 12f);
            if (s.show >= 0) {
                if (--s.show <= 0) {
                    finish(server, s);
                    it.remove();
                }
                continue;
            }
            if (--s.wait > 0) continue;
            if (s.step < STEPS.length) {
                setItem(s.display, preview(server));
                sound(s.level, s.pos, SoundEvents.VAULT_INSERT_ITEM, 0.6f, 0.8f + s.step * 0.05f);
                s.wait = STEPS[s.step++];
            } else {
                // Lands on the reward
                setItem(s.display, shown(s.result));
                sound(s.level, s.pos, SoundEvents.VAULT_EJECT_ITEM, 1f, 1f);
                sound(s.level, s.pos, SoundEvents.PLAYER_LEVELUP, 0.6f, 1.4f);
                V.C.particles(s.level, ParticleTypes.HAPPY_VILLAGER, s.pos.getX() + 0.5, s.pos.getY() + itemHeight(), s.pos.getZ() + 0.5,
                        12, 0.4, 0.3, 0.4, 0.02);
                s.show = SHOW_TICKS;
            }
        }
    }

    /** Hands out every reward still cycling (server stopping). */
    public static void finishAll(MinecraftServer server) {
        for (Spin s : SPINS.values()) finish(server, s);
        SPINS.clear();
    }

    /** A cycling item left behind by a crash: removed when it loads. */
    public static boolean orphan(Entity e) {
        if (!e.getTags().contains(SPIN_TAG)) return false;
        for (Spin s : SPINS.values()) if (s.display.getUUID().equals(e.getUUID())) return false;
        return true;
    }

    // Sounds go through the version calls (playSound changed in 1.21.5)
    private static void sound(ServerLevel level, BlockPos pos, net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
        V.C.playSound(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, sound, SoundSource.BLOCKS, volume, pitch);
    }

    private static void finish(MinecraftServer server, Spin s) {
        if (!s.display.isRemoved()) s.display.discard();
        Rewards.giveOrStore(server, s.player, s.name, s.result);
    }

    private static ItemStack preview(MinecraftServer server) {
        List<Rewards.Result> r = Rewards.roll(server, "vault", 1);
        return r.isEmpty() ? new ItemStack(Items.TRIAL_KEY) : shown(r);
    }

    /** What a reward looks like above the Vault: the item itself, or a stand-in for commands and coins. */
    private static ItemStack shown(List<Rewards.Result> r) {
        for (Rewards.Result x : r) if (x.isItem()) return x.stack().copy();
        for (Rewards.Result x : r) if (x.coins() > 0) return new ItemStack(Items.GOLD_NUGGET);
        return new ItemStack(Items.NETHER_STAR);
    }

    // The item and interpolation setters are private; these names are the same from 1.21.1 through 26.x
    private static boolean styleDisplay(Display.ItemDisplay d) {
        try {
            if (setInterp == null) {
                setInterp = Display.class.getDeclaredMethod("setPosRotInterpolationDuration", int.class);
                setInterp.setAccessible(true);
            }
            // Smooth spin between ticks
            setInterp.invoke(d, 1);
            return true;
        } catch (ReflectiveOperationException e) {
            CodexVoteParty.LOGGER.warn("[VoteParty] Vault animation off: {}", e.toString());
            return false;
        }
    }

    private static void setItem(Display.ItemDisplay d, ItemStack stack) {
        try {
            if (setItem == null) {
                setItem = Display.ItemDisplay.class.getDeclaredMethod("setItemStack", ItemStack.class);
                setItem.setAccessible(true);
            }
            setItem.invoke(d, stack);
        } catch (ReflectiveOperationException e) {
            CodexVoteParty.LOGGER.warn("[VoteParty] Couldn't show the Vault item: {}", e.toString());
        }
    }
}
