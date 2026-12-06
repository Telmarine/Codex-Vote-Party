package com.tac5studios.codexvoteparty.menu;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.tac5studios.codexvoteparty.CodexVoteParty;
import com.tac5studios.codexvoteparty.compat.V;
import com.tac5studios.codexvoteparty.config.Configs;
import com.tac5studios.codexvoteparty.detect.RewardDetector;
import com.tac5studios.codexvoteparty.reward.Rewards;
import com.tac5studios.codexvoteparty.util.Msg;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The reward setup: every detected reward item in a chest menu. Click an item to add it to the chosen pool
 * (glowing = already in it), click again to take it out. Changes are written to the pool file right away.
 */
public final class SetupMenu extends AbstractContainerMenu {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final int PER_PAGE = 45;

    private final SimpleContainer view = new SimpleContainer(54);
    private final String pool;
    private int page;

    private SetupMenu(int id, Inventory inv, String pool) {
        super(MenuType.GENERIC_9x6, id);
        this.pool = pool;
        for (int i = 0; i < 54; i++) {
            addSlot(new Slot(view, i, 8 + (i % 9) * 18, 18 + (i / 9) * 18) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return false;
                }

                @Override
                public boolean mayPickup(Player player) {
                    return false;
                }
            });
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) addSlot(new Slot(inv, col + row * 9 + 9, 8 + col * 18, 140 + row * 18));
        }
        for (int col = 0; col < 9; col++) addSlot(new Slot(inv, col, 8 + col * 18, 198));
        draw();
    }

    public static void open(ServerPlayer p, String pool) {
        p.openMenu(new SimpleMenuProvider((id, inv, pl) -> new SetupMenu(id, inv, pool),
                Msg.text("setup_menu_title", "pool", pool)));
    }

    private void draw() {
        Set<String> inPool = itemsInPool();
        List<String> found = RewardDetector.found();
        for (int i = 0; i < 54; i++) view.setItem(i, ItemStack.EMPTY);
        for (int i = 0; i < PER_PAGE; i++) {
            int idx = page * PER_PAGE + i;
            if (idx >= found.size()) break;
            Item item = V.C.item(found.get(idx));
            if (item == null) continue;
            ItemStack s = new ItemStack(item);
            if (inPool.contains(found.get(idx))) s.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
            V.C.setLore(s, List.of(Component.literal(found.get(idx)).withStyle(st -> st.withItalic(false))));
            view.setItem(i, s);
        }
        if (page > 0) view.setItem(45, named(Items.ARROW, "&e« Previous"));
        view.setItem(49, named(Items.BOOK, "&6Pool: &e" + pool));
        if ((page + 1) * PER_PAGE < found.size()) view.setItem(53, named(Items.ARROW, "&eNext »"));
        broadcastChanges();
    }

    private static ItemStack named(Item item, String name) {
        ItemStack s = new ItemStack(item);
        V.C.setName(s, Msg.plain(name));
        return s;
    }

    @Override
    public void clicked(int slot, int button, ClickType type, Player player) {
        if (slot < 0 || slot >= 54) {
            if (type != ClickType.QUICK_MOVE) super.clicked(slot, button, type, player);
            return;
        }
        if (type != ClickType.PICKUP) return;
        if (slot == 45 && page > 0) {
            page--;
            draw();
            return;
        }
        if (slot == 53 && (page + 1) * PER_PAGE < RewardDetector.found().size()) {
            page++;
            draw();
            return;
        }
        if (slot >= PER_PAGE) return;
        int idx = page * PER_PAGE + slot;
        if (idx >= RewardDetector.found().size()) return;
        String id = RewardDetector.found().get(idx);
        boolean added = toggle(id);
        if (player instanceof ServerPlayer sp) Msg.send(sp, added ? "setup_added" : "setup_removed", "item", id, "pool", pool);
        draw();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return true;
    }

    private Path file() {
        return Configs.dir().resolve("rewards").resolve(pool + ".json");
    }

    private JsonObject readPool() {
        try {
            if (Files.exists(file())) return JsonParser.parseString(Files.readString(file(), StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            CodexVoteParty.LOGGER.warn("[VoteParty] Couldn't read {}: {}", file(), e.toString());
        }
        JsonObject o = new JsonObject();
        o.addProperty("rolls", 1);
        o.add("entries", new JsonArray());
        return o;
    }

    private Set<String> itemsInPool() {
        Set<String> out = new HashSet<>();
        JsonObject o = readPool();
        if (!o.has("entries")) return out;
        for (JsonElement el : o.getAsJsonArray("entries")) {
            JsonObject e = el.getAsJsonObject();
            if (e.has("item")) out.add(e.get("item").getAsString());
        }
        return out;
    }

    /** Adds the item to the pool, or takes it out if it's already there. True when added. */
    private boolean toggle(String id) {
        JsonObject o = readPool();
        JsonArray entries = o.has("entries") ? o.getAsJsonArray("entries") : new JsonArray();
        boolean removed = false;
        JsonArray kept = new JsonArray();
        for (JsonElement el : entries) {
            JsonObject e = el.getAsJsonObject();
            if (e.has("item") && e.get("item").getAsString().equals(id)) removed = true;
            else kept.add(e);
        }
        if (!removed) {
            JsonObject e = new JsonObject();
            e.addProperty("type", "item");
            e.addProperty("item", id);
            e.addProperty("min", 1);
            e.addProperty("max", 1);
            e.addProperty("rarity", "common");
            kept.add(e);
        }
        o.add("entries", kept);
        try {
            Files.createDirectories(file().getParent());
            Files.writeString(file(), GSON.toJson(o), StandardCharsets.UTF_8);
            Rewards.load(Configs.dir().resolve("rewards"));
        } catch (Exception e) {
            CodexVoteParty.LOGGER.warn("[VoteParty] Couldn't write {}: {}", file(), e.toString());
        }
        return !removed;
    }
}
