package com.tac5studios.codexvoteparty.compat.v26;

import com.tac5studios.codexvoteparty.compat.Compat;
import com.tac5studios.codexvoteparty.compat.Fields;

import com.mojang.brigadier.StringReader;
import com.mojang.authlib.GameProfile;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.item.ItemParser;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.equine.Llama;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The Minecraft 26.x calls. */
public final class Compat26 implements Compat {


    public Compat26() {}

    @Override
    public MutableComponent runCommand(MutableComponent text, String command, Component hover) {
        return text.withStyle(s -> s.withClickEvent(new ClickEvent.RunCommand(command))
                .withHoverEvent(new HoverEvent.ShowText(hover)));
    }

    @Override
    public MutableComponent openUrl(MutableComponent text, String url, Component hover) {
        return text.withStyle(s -> {
            net.minecraft.network.chat.Style st = s.withHoverEvent(new HoverEvent.ShowText(hover));
            try {
                return st.withClickEvent(new ClickEvent.OpenUrl(java.net.URI.create(url)));
            } catch (IllegalArgumentException e) {
                return st;
            }
        });
    }

    @Override
    public boolean hasOp(CommandSourceStack source, int level) {
        return opLevel(source.permissions(), level);
    }

    @Override
    public boolean hasOp(ServerPlayer player, int level) {
        return opLevel(player.permissions(), level);
    }

    /** 1.21.11 checks op levels through permission sets instead of a number. */
    private static boolean opLevel(net.minecraft.server.permissions.PermissionSet permissions, int level) {
        return permissions.hasPermission(new net.minecraft.server.permissions.Permission.HasCommandLevel(
                net.minecraft.server.permissions.PermissionLevel.byId(level)));
    }

    @Override
    public UUID uuidForName(MinecraftServer server, String name) {
        ServerPlayer online = server.getPlayerList().getPlayerByName(name);
        if (online != null) return online.getUUID();
        return server.services().nameToIdCache().get(name).map(net.minecraft.server.players.NameAndId::id).orElse(null);
    }

    @Override
    public ItemStack parseItem(MinecraftServer server, String spec) throws Exception {
        net.minecraft.commands.arguments.item.ItemInput r = new ItemParser(server.registryAccess()).parse(new StringReader(spec));
        ItemStack stack = new ItemStack(r.item(), 1);
        stack.applyComponents(r.components());
        return stack;
    }

    @Override
    public Item item(String id) {
        Identifier rl = Identifier.tryParse(id);
        return rl == null ? null : BuiltInRegistries.ITEM.getOptional(rl).orElse(null);
    }

    @Override
    public String saveItem(MinecraftServer server, ItemStack stack) {
        return ItemStack.CODEC.encodeStart(server.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), stack)
                .result().map(Object::toString).orElse("");
    }

    @Override
    public ItemStack loadItem(MinecraftServer server, String snbt) {
        try {
            return ItemStack.CODEC.parse(server.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE),
                    TagParser.parseCompoundFully(snbt)).result().orElse(ItemStack.EMPTY);
        } catch (Exception e) {
            return ItemStack.EMPTY;
        }
    }

    @Override
    public Holder<MobEffect> effect(String id) {
        Identifier rl = Identifier.tryParse(id);
        if (rl == null) return null;
        return BuiltInRegistries.MOB_EFFECT.get(rl).map(h -> (Holder<MobEffect>) h).orElse(null);
    }

    @Override
    public void teleport(ServerPlayer player, ServerLevel level, double x, double y, double z, float yaw, float pitch) {
        player.teleportTo(level, x, y, z, java.util.Set.of(), yaw, pitch, false);
    }

    @Override
    public <T extends Entity> T create(EntityType<T> type, ServerLevel level) {
        return type.create(level, net.minecraft.world.entity.EntitySpawnReason.MOB_SUMMONED);
    }

    @Override
    public void particles(ServerLevel level, ParticleOptions options, double x, double y, double z, int count,
                          double dx, double dy, double dz, double speed) {
        level.sendParticles(options, x, y, z, count, dx, dy, dz, speed);
    }

    @Override
    public ParticleOptions dust(int rgb, float scale) {
        return new DustParticleOptions(rgb, scale);
    }

    @Override
    public void powerCreeper(Creeper creeper) {
        Fields.powerCreeper(creeper);
    }

    @Override
    public void setCarpet(Llama llama, ItemStack carpet) {
        llama.setBodyArmorItem(carpet);
    }

    @Override
    public void setDisplayText(Display.TextDisplay display, Component text) {
        Fields.setDisplayText(display, text);
    }

    @Override
    public boolean flag(ItemStack stack, String key) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getBooleanOr(key, false);
    }

    @Override
    public void setFlag(ItemStack stack, String key) {
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        tag.putBoolean(key, true);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    @Override
    public void setName(ItemStack stack, Component name) {
        stack.set(DataComponents.ITEM_NAME, name);
    }

    @Override
    public void setLore(ItemStack stack, List<Component> lore) {
        stack.set(DataComponents.LORE, new ItemLore(lore));
    }

    @Override
    public ServerLevel level(ServerPlayer player) {
        return player.level();
    }

    @Override
    public ServerLevel level(MinecraftServer server, String dimension) {
        Identifier rl = Identifier.tryParse(dimension);
        return rl == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, rl));
    }

    @Override
    public String dimensionId(ServerLevel level) {
        return level.dimension().identifier().toString();
    }

    @Override
    public boolean hurt(Entity entity, ServerLevel level, float amount) {
        return entity.hurtServer(level, level.damageSources().generic(), amount);
    }

    @Override
    public void moveTo(Entity entity, double x, double y, double z, float yaw, float pitch) {
        entity.snapTo(x, y, z, yaw, pitch);
    }

    @Override
    public void restrictTo(net.minecraft.world.entity.PathfinderMob mob, net.minecraft.core.BlockPos pos, int radius) {
        mob.setHomeTo(pos, radius);
    }

    @Override
    public int selectedSlot(ServerPlayer player) {
        return player.getInventory().getSelectedSlot();
    }

    @Override
    public void playSound(ServerLevel level, double x, double y, double z, net.minecraft.sounds.SoundEvent sound,
                          net.minecraft.sounds.SoundSource source, float volume, float pitch) {
        level.playSound(null, x, y, z, sound, source, volume, pitch);
    }
}
