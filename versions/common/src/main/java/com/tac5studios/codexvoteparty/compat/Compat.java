package com.tac5studios.codexvoteparty.compat;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;

/** Everything that's called differently between Minecraft versions goes through here. */
public interface Compat {

    MutableComponent runCommand(MutableComponent text, String command, Component hover);

    MutableComponent openUrl(MutableComponent text, String url, Component hover);

    boolean hasOp(CommandSourceStack source, int level);

    boolean hasOp(ServerPlayer player, int level);

    UUID uuidForName(MinecraftServer server, String name);

    ItemStack parseItem(MinecraftServer server, String spec) throws Exception;

    Item item(String id);

    String saveItem(MinecraftServer server, ItemStack stack);

    ItemStack loadItem(MinecraftServer server, String snbt);

    Holder<MobEffect> effect(String id);

    void teleport(ServerPlayer player, ServerLevel level, double x, double y, double z, float yaw, float pitch);

    <T extends Entity> T create(EntityType<T> type, ServerLevel level);

    void particles(ServerLevel level, ParticleOptions options, double x, double y, double z, int count,
                   double dx, double dy, double dz, double speed);

    ParticleOptions dust(int rgb, float scale);

    void powerCreeper(Creeper creeper);

    void setCarpet(Llama llama, ItemStack carpet);

    void setDisplayText(Display.TextDisplay display, Component text);

    /** A true/false mark in the item's custom data. */
    boolean flag(ItemStack stack, String key);

    void setFlag(ItemStack stack, String key);

    void setName(ItemStack stack, Component name);

    void setLore(ItemStack stack, java.util.List<Component> lore);

    ServerLevel level(ServerPlayer player);

    ServerLevel level(MinecraftServer server, String dimension);

    String dimensionId(ServerLevel level);

    boolean hurt(Entity entity, ServerLevel level, float amount);

    void moveTo(Entity entity, double x, double y, double z, float yaw, float pitch);

    void restrictTo(net.minecraft.world.entity.PathfinderMob mob, net.minecraft.core.BlockPos pos, int radius);

    int selectedSlot(ServerPlayer player);

    void playSound(ServerLevel level, double x, double y, double z, net.minecraft.sounds.SoundEvent sound,
                   net.minecraft.sounds.SoundSource source, float volume, float pitch);
}
