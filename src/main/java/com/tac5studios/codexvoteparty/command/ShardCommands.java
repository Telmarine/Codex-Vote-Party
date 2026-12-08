package com.tac5studios.codexvoteparty.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.tac5studios.codexvoteparty.CodexVoteParty;
import com.tac5studios.codexvoteparty.config.Configs;
import com.tac5studios.codexvoteparty.config.Features;
import com.tac5studios.codexvoteparty.data.Shards;
import com.tac5studios.codexvoteparty.hooks.ShardCurrency;
import com.tac5studios.codexvoteparty.reward.PartyItems;
import com.tac5studios.codexvoteparty.util.Msg;
import com.tac5studios.codexvoteparty.util.Perm;
import com.tac5studios.codexvoteparty.vote.KnownPlayers;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.UUID;

/** /shards (premium currency balance) and /voteparty shards (staff). */
@EventBusSubscriber(modid = CodexVoteParty.MOD_ID)
public final class ShardCommands {

    private ShardCommands() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent e) {
        if (!Features.on(Features.Switch.CURRENCY)) return;
        CommandDispatcher<CommandSourceStack> d = e.getDispatcher();
        d.register(Commands.literal("shards").requires(s -> Perm.has(s, Perm.SHARDS))
                .executes(c -> balance(c.getSource()))
                .then(Commands.literal("deposit").requires(s -> Perm.has(s, Perm.SHARDS_DEPOSIT))
                        .executes(c -> deposit(c.getSource().getPlayerOrException()))));
        d.register(Commands.literal("voteparty").then(Commands.literal("shards").requires(s -> Perm.has(s, Perm.SHARDS_ADMIN))
                .then(Commands.literal("check").then(player().executes(c -> check(c.getSource(), StringArgumentType.getString(c, "player")))))
                .then(change("give"))
                .then(change("take"))
                .then(change("set"))));
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String> player() {
        return Commands.argument("player", StringArgumentType.word())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(c.getSource().getOnlinePlayerNames(), b));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> change(String how) {
        return Commands.literal(how).then(player().then(Commands.argument("amount", LongArgumentType.longArg(0))
                .executes(c -> change(c.getSource(), how, StringArgumentType.getString(c, "player"), LongArgumentType.getLong(c, "amount")))));
    }

    private static int balance(CommandSourceStack src) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = src.getPlayerOrException();
        Msg.send(p, "shards_balance", "amount", ShardCurrency.format(Shards.balance(p.getUUID())));
        return 1;
    }

    /** Turns strike reward items in the inventory into balance. */
    private static int deposit(ServerPlayer p) {
        if (!Configs.settings().currencyDeposit) {
            Msg.send(p, "shards_deposit_off");
            return 0;
        }
        long total = 0;
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!PartyItems.isStrike(s)) continue;
            total += s.getCount();
            inv.setItem(i, ItemStack.EMPTY);
        }
        if (total == 0) {
            Msg.send(p, "shards_nothing", "currency", Configs.settings().currencyName);
            return 0;
        }
        long now = Shards.add(p.getUUID(), total);
        Shards.save();
        com.tac5studios.codexvoteparty.data.History.log("shards " + p.getName().getString() + ": deposited " + total);
        Msg.send(p, "shards_deposited", "amount", ShardCurrency.format(total), "balance", ShardCurrency.format(now));
        return 1;
    }

    private static int check(CommandSourceStack src, String name) {
        UUID id = KnownPlayers.find(src.getServer(), name);
        if (id == null) {
            Msg.send(src, "admin_shards_unknown", "player", name);
            return 0;
        }
        Msg.send(src, "admin_shards_balance", "player", name, "amount", ShardCurrency.format(Shards.balance(id)));
        return 1;
    }

    private static int change(CommandSourceStack src, String how, String name, long amount) {
        UUID id = KnownPlayers.find(src.getServer(), name);
        if (id == null) {
            Msg.send(src, "admin_shards_unknown", "player", name);
            return 0;
        }
        switch (how) {
            case "give" -> {
                Shards.add(id, amount);
                Shards.save();
            }
            case "take" -> {
                long now = Shards.balance(id);
                Shards.set(id, Math.max(0, now - amount));
            }
            default -> Shards.set(id, amount);
        }
        com.tac5studios.codexvoteparty.data.History.log("shards " + name + ": " + how + " " + amount + " by " + src.getTextName());
        Msg.send(src, "admin_shards_balance", "player", name, "amount", ShardCurrency.format(Shards.balance(id)));
        return 1;
    }
}
