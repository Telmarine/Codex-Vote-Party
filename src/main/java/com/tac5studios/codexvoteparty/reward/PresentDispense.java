package com.tac5studios.codexvoteparty.reward;

import net.minecraft.core.dispenser.DefaultDispenseItemBehavior;
import net.minecraft.core.dispenser.DispenseItemBehavior;
import net.minecraft.core.dispenser.ShulkerBoxDispenseBehavior;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;

/** A dispenser never places a Present as a block; it spits it out as an item instead. Other shulker boxes work as normal. */
public final class PresentDispense {

    private PresentDispense() {}

    public static void register() {
        Item item = PartyItems.presentItem();
        if (!(item instanceof BlockItem block) || !(block.getBlock() instanceof ShulkerBoxBlock)) return;
        DispenseItemBehavior place = new ShulkerBoxDispenseBehavior();
        DispenseItemBehavior drop = new DefaultDispenseItemBehavior();
        DispenserBlock.registerBehavior(item, (source, stack) -> PartyItems.isPresent(stack) ? drop.dispense(source, stack) : place.dispense(source, stack));
    }
}
