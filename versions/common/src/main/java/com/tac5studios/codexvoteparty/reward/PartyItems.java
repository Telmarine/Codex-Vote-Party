package com.tac5studios.codexvoteparty.reward;

import com.tac5studios.codexvoteparty.compat.V;
import com.tac5studios.codexvoteparty.config.Configs;
import com.tac5studios.codexvoteparty.util.Msg;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;

import java.util.List;

/** The Present and the Party Key: plain vanilla items marked with custom data, so players need nothing installed. */
public final class PartyItems {

    private static final String PRESENT = "codex_vote_party_present";
    private static final String KEY = "codex_vote_party_key";

    private PartyItems() {}

    /** The item a Present is made from (settings.toml present_item, red shulker box if that's not a real item). */
    public static Item presentItem() {
        Item item = V.C.item(Configs.settings().presentItem);
        if (item == null || item == Items.AIR) item = V.C.item("minecraft:red_shulker_box");
        return item;
    }

    public static ItemStack present(List<ItemStack> contents) {
        ItemStack stack = new ItemStack(presentItem());
        V.C.setFlag(stack, PRESENT);
        V.C.setName(stack, Msg.plain(Configs.settings().presentName));
        setContents(stack, contents);
        return stack;
    }

    public static boolean isPresent(ItemStack stack) {
        return !stack.isEmpty() && V.C.flag(stack, PRESENT);
    }

    public static NonNullList<ItemStack> contents(ItemStack present) {
        NonNullList<ItemStack> list = NonNullList.withSize(9, ItemStack.EMPTY);
        ItemContainerContents c = present.get(DataComponents.CONTAINER);
        if (c != null) c.copyInto(list);
        return list;
    }

    public static void setContents(ItemStack present, List<ItemStack> items) {
        NonNullList<ItemStack> list = NonNullList.withSize(9, ItemStack.EMPTY);
        for (int i = 0; i < Math.min(9, items.size()); i++) list.set(i, items.get(i));
        present.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(list));
    }

    public static ItemStack key(int count) {
        Item item = V.C.item(Configs.settings().keyItem);
        ItemStack stack = new ItemStack(item == null || item == Items.AIR ? Items.TRIAL_KEY : item, Math.max(1, count));
        V.C.setFlag(stack, KEY);
        V.C.setName(stack, Msg.plain(Configs.settings().keyName));
        return stack;
    }

    /** Strike reward: given for every hit on a Piñata llama or the Boss. Marked so it can be told apart. */
    public static final String STRIKE = "codex_vote_party_strike";

    public static ItemStack strike() {
        Item item = V.C.item(Configs.settings().strikeItem);
        ItemStack stack = new ItemStack(item == null || item == Items.AIR ? Items.AMETHYST_SHARD : item, Configs.settings().strikeAmount);
        V.C.setFlag(stack, STRIKE);
        V.C.setName(stack, Msg.plain(Configs.settings().strikeName));
        return stack;
    }

    /** Puts a strike reward in the player's inventory, or at their feet when it's full. */
    @SuppressWarnings("resource")
    public static void giveStrike(net.minecraft.server.level.ServerPlayer p) {
        if (com.tac5studios.codexvoteparty.config.Features.on(com.tac5studios.codexvoteparty.config.Features.Switch.CURRENCY)
                && Configs.settings().currencyStrikes) {
            // Premium currency: the strike goes into the balance instead
            int amount = Configs.settings().strikeAmount;
            com.tac5studios.codexvoteparty.data.Shards.add(p.getUUID(), amount);
            if (!Configs.message("shards_strike").isBlank()) {
                p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket(
                        Msg.text("shards_strike", "amount", amount, "currency",
                                amount == 1 ? Configs.settings().currencyNameOne : Configs.settings().currencyName)));
            }
            return;
        }
        ItemStack s = strike();
        if (!p.getInventory().add(s) && !s.isEmpty()) {
            net.minecraft.world.entity.item.ItemEntity drop = new net.minecraft.world.entity.item.ItemEntity(V.C.level(p), p.getX(), p.getY(), p.getZ(), s);
            drop.setNoPickUpDelay();
            V.C.level(p).addFreshEntity(drop);
        }
    }

    public static boolean isStrike(ItemStack stack) {
        return !stack.isEmpty() && V.C.flag(stack, STRIKE);
    }

    public static boolean isKey(ItemStack stack) {
        return !stack.isEmpty() && V.C.flag(stack, KEY);
    }
}
