package com.tac5studios.codexvoteparty.menu;

import com.tac5studios.codexvoteparty.compat.V;
import com.tac5studios.codexvoteparty.reward.PartyItems;
import com.tac5studios.codexvoteparty.util.Msg;
import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** A Present opened: 9 slots of rewards to take out. Nothing can be put in. Used up once it's empty. */
public final class PresentMenu extends AbstractContainerMenu {

    private final SimpleContainer box = new SimpleContainer(9);
    private final ItemStack present;
    private final int lockedSlot;

    private PresentMenu(int id, Inventory inv, ItemStack present, int presentInvSlot) {
        super(MenuType.GENERIC_9x1, id);
        this.present = present;
        NonNullList<ItemStack> items = PartyItems.contents(present);
        for (int i = 0; i < 9; i++) box.setItem(i, items.get(i).copy());
        for (int i = 0; i < 9; i++) {
            addSlot(new Slot(box, i, 8 + i * 18, 18) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return false;
                }
            });
        }
        int locked = -1;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inv, col + row * 9 + 9, 8 + col * 18, 50 + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            Slot s = addSlot(new Slot(inv, col, 8 + col * 18, 108));
            if (col == presentInvSlot) locked = s.index;
        }
        this.lockedSlot = locked;
    }

    public static void open(ServerPlayer p, InteractionHand hand) {
        ItemStack present = p.getItemInHand(hand);
        if (!PartyItems.isPresent(present)) return;
        int invSlot = hand == InteractionHand.MAIN_HAND ? V.C.selectedSlot(p) : -1;
        p.openMenu(new SimpleMenuProvider((id, inv, pl) -> new PresentMenu(id, inv, present, invSlot), Msg.text("present_title")));
    }

    @Override
    public void clicked(int slot, int button, ClickType type, Player player) {
        // The Present itself can't be moved while it's open
        if (slot == lockedSlot && lockedSlot >= 0) return;
        if (type == ClickType.SWAP && button >= 0 && button < 9 && slots.get(slot).container != box) {
            if (player.getInventory().getItem(button) == present) return;
        }
        if (type == ClickType.SWAP && button == 40) return;
        super.clicked(slot, button, type, player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (slot.container != box || !slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        if (!moveItemStackTo(stack, 9, slots.size(), true)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        return copy;
    }

    @Override
    public boolean stillValid(Player player) {
        return !present.isEmpty() && PartyItems.isPresent(present);
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (present.isEmpty()) return;
        List<ItemStack> left = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            if (!box.getItem(i).isEmpty()) left.add(box.getItem(i));
        }
        if (left.isEmpty()) {
            present.shrink(1);
        } else {
            PartyItems.setContents(present, left);
        }
    }

    Container box() {
        return box;
    }
}
