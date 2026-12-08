package com.tac5studios.codexvoteparty.reward;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.tac5studios.codexvoteparty.CodexVoteParty;
import com.tac5studios.codexvoteparty.compat.V;
import com.tac5studios.codexvoteparty.config.Configs;
import com.tac5studios.codexvoteparty.config.Features;
import com.tac5studios.codexvoteparty.data.PartyData;
import com.tac5studios.codexvoteparty.hooks.Hooks;
import com.tac5studios.codexvoteparty.util.Msg;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/** Reward pools (config/codex_vote_party/rewards/<pool>.json), rolling and handing out. */
public final class Rewards {

    /** One line of a pool file. */
    public record Entry(String type, String value, int min, int max, String rarity, double weight, double chance) {}

    public record Pool(String id, int rolls, List<Entry> entries) {}

    /** A rolled reward: an item, or a console command (coins/titles are turned into these). */
    public record Result(ItemStack stack, String command, long coins) {
        public boolean isItem() {
            return stack != null && !stack.isEmpty();
        }
    }

    private static final Map<String, Pool> POOLS = new LinkedHashMap<>();
    private static final RandomSource RANDOM = RandomSource.create();

    private Rewards() {}

    public static void load(Path dir) {
        POOLS.clear();
        if (!Files.isDirectory(dir)) return;
        try (Stream<Path> files = Files.list(dir)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".json")).toList()) {
                String id = f.getFileName().toString().replace(".json", "").toLowerCase(Locale.ROOT);
                try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
                    POOLS.put(id, parse(id, JsonParser.parseReader(r).getAsJsonObject()));
                } catch (Exception e) {
                    CodexVoteParty.LOGGER.error("[VoteParty] Reward pool {} has an error and was skipped: {}", f, e.getMessage());
                }
            }
        } catch (Exception e) {
            CodexVoteParty.LOGGER.error("[VoteParty] Couldn't read {}", dir, e);
        }
        CodexVoteParty.LOGGER.info("[VoteParty] {} reward pools loaded.", POOLS.size());
        for (Pool p : POOLS.values()) {
            if (p.entries().stream().noneMatch(e -> e.type().equals("coins"))) continue;
            if (!Features.on(Features.Switch.COINS)) {
                CodexVoteParty.LOGGER.warn("[VoteParty] Pool {} has coin rewards, but coins are switched off in features.toml; they give nothing.", p.id());
            } else if (!net.neoforged.fml.ModList.get().isLoaded("elements_vault")) {
                CodexVoteParty.LOGGER.warn("[VoteParty] Pool {} has coin rewards, but Elements: Vault isn't installed; they give nothing.", p.id());
            }
        }
    }

    private static Pool parse(String id, JsonObject o) {
        int rolls = o.has("rolls") ? o.get("rolls").getAsInt() : 1;
        List<Entry> entries = new ArrayList<>();
        JsonArray arr = o.has("entries") ? o.getAsJsonArray("entries") : new JsonArray();
        for (JsonElement el : arr) {
            JsonObject e = el.getAsJsonObject();
            String type = str(e, "type", "item").toLowerCase(Locale.ROOT);
            String value = switch (type) {
                case "command" -> str(e, "command", "");
                case "coins" -> str(e, "amount", "0");
                // Premium currency; min/max is the amount
                case "shards" -> "";
                case "title" -> str(e, "title", "");
                // An exact copy of an item (added with /voteparty additem), and a loot table from any datapack or mod
                case "stack" -> str(e, "stack", "");
                case "loot" -> str(e, "table", "");
                default -> str(e, "item", "minecraft:air");
            };
            int min = e.has("min") ? e.get("min").getAsInt() : (e.has("count") ? e.get("count").getAsInt() : 1);
            int max = e.has("max") ? e.get("max").getAsInt() : min;
            entries.add(new Entry(type, value, Math.max(1, min), Math.max(Math.max(1, min), max),
                    str(e, "rarity", "common").toLowerCase(Locale.ROOT),
                    e.has("weight") ? e.get("weight").getAsDouble() : 1.0,
                    e.has("chance") ? e.get("chance").getAsDouble() : 1.0));
        }
        return new Pool(id, Math.max(0, rolls), entries);
    }

    private static String str(JsonObject o, String key, String def) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : def;
    }

    public static Pool pool(String id) {
        return POOLS.get(id.toLowerCase(Locale.ROOT));
    }

    public static List<String> poolIds() {
        return new ArrayList<>(POOLS.keySet());
    }

    /** Rolls a pool: rarity first (settings weights), then an entry inside that rarity. */
    public static List<Result> roll(MinecraftServer server, String poolId, int rolls) {
        List<Result> out = new ArrayList<>();
        Pool pool = pool(poolId);
        if (pool == null || pool.entries().isEmpty()) return out;
        for (int i = 0; i < rolls; i++) {
            Entry e = pick(pool.entries());
            if (e == null || RANDOM.nextDouble() >= e.chance()) continue;
            if (e.type().equals("loot")) {
                out.addAll(loot(server, e.value()));
                continue;
            }
            Result r = make(server, e);
            if (r != null) out.add(r);
        }
        return out;
    }

    public static List<Result> roll(MinecraftServer server, String poolId) {
        Pool p = pool(poolId);
        return p == null ? List.of() : roll(server, poolId, p.rolls());
    }

    private static Entry pick(List<Entry> entries) {
        Map<String, Double> rarities = Configs.settings().rarities;
        Map<String, List<Entry>> byRarity = new HashMap<>();
        for (Entry e : entries) byRarity.computeIfAbsent(e.rarity(), k -> new ArrayList<>()).add(e);
        double total = 0;
        for (String r : byRarity.keySet()) total += rarities.getOrDefault(r, 1.0);
        double x = RANDOM.nextDouble() * total;
        List<Entry> chosen = null;
        for (Map.Entry<String, List<Entry>> en : byRarity.entrySet()) {
            x -= rarities.getOrDefault(en.getKey(), 1.0);
            if (x <= 0) {
                chosen = en.getValue();
                break;
            }
        }
        if (chosen == null) chosen = byRarity.values().iterator().next();
        double sum = 0;
        for (Entry e : chosen) sum += Math.max(0, e.weight());
        double y = RANDOM.nextDouble() * sum;
        for (Entry e : chosen) {
            y -= Math.max(0, e.weight());
            if (y <= 0) return e;
        }
        return chosen.getLast();
    }

    private static Result make(MinecraftServer server, Entry e) {
        int amount = e.min() + (e.max() > e.min() ? RANDOM.nextInt(e.max() - e.min() + 1) : 0);
        switch (e.type()) {
            case "command":
                return new Result(null, e.value(), 0);
            case "coins":
                try {
                    return new Result(null, null, Long.parseLong(e.value().trim()) * amount);
                } catch (NumberFormatException ex) {
                    return null;
                }
            case "shards":
                return new Result(null, "shards:" + amount, 0);
            case "title":
                return new Result(null, "titlescroll give {player} \"" + e.value().replace("\"", "") + "\" 1", 0);
            case "stack":
                try {
                    ItemStack s = V.C.loadItem(server, e.value());
                    if (s.isEmpty()) throw new IllegalArgumentException("unknown or empty item");
                    s.setCount(Math.min(amount, s.getMaxStackSize()));
                    return new Result(s, null, 0);
                } catch (Exception ex) {
                    CodexVoteParty.LOGGER.warn("[VoteParty] Bad saved item in a reward pool ({})", ex.getMessage());
                    return null;
                }
            default:
                try {
                    ItemStack s = V.C.parseItem(server, e.value());
                    s.setCount(Math.min(amount, s.getMaxStackSize()));
                    return new Result(s, null, 0);
                } catch (Exception ex) {
                    CodexVoteParty.LOGGER.warn("[VoteParty] Bad item in a reward pool: {} ({})", e.value(), ex.getMessage());
                    return null;
                }
        }
    }

    /**
     * Rolls a loot table (a datapack's own custom items, a mod's tables, or vanilla ones like chests/end_city_treasure)
     * and turns what comes out into normal reward items.
     */
    private static List<Result> loot(MinecraftServer server, String table) {
        List<Result> out = new ArrayList<>();
        net.minecraft.resources.ResourceLocation id = net.minecraft.resources.ResourceLocation.tryParse(table);
        if (id == null) {
            CodexVoteParty.LOGGER.warn("[VoteParty] Bad loot table name in a reward pool: {}", table);
            return out;
        }
        try {
            net.minecraft.world.level.storage.loot.LootTable t = server.reloadableRegistries().getLootTable(
                    net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.LOOT_TABLE, id));
            if (t == net.minecraft.world.level.storage.loot.LootTable.EMPTY) {
                CodexVoteParty.LOGGER.warn("[VoteParty] Loot table {} doesn't exist (is its datapack loaded?)", table);
                return out;
            }
            net.minecraft.world.level.storage.loot.LootParams params = new net.minecraft.world.level.storage.loot.LootParams.Builder(server.overworld())
                    .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.ORIGIN, net.minecraft.world.phys.Vec3.ZERO)
                    .create(net.minecraft.world.level.storage.loot.parameters.LootContextParamSets.CHEST);
            for (ItemStack s : t.getRandomItems(params)) if (!s.isEmpty()) out.add(new Result(s, null, 0));
        } catch (Exception ex) {
            CodexVoteParty.LOGGER.warn("[VoteParty] Couldn't roll loot table {}: {}", table, ex.toString());
        }
        return out;
    }

    /**
     * /voteparty additem: saves an exact copy of the item (name, lore, enchantments, model, custom data, modded
     * components) into a pool file. Returns false when the pool file can't be written.
     */
    public static boolean addStack(MinecraftServer server, String pool, ItemStack stack, String rarity) {
        Path file = Configs.dir().resolve("rewards").resolve(pool + ".json");
        try {
            JsonObject o = Files.exists(file) ? JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject() : new JsonObject();
            if (!o.has("rolls")) o.addProperty("rolls", 1);
            JsonArray entries = o.has("entries") ? o.getAsJsonArray("entries") : new JsonArray();
            JsonObject e = new JsonObject();
            e.addProperty("type", "stack");
            e.addProperty("stack", V.C.saveItem(server, stack.copyWithCount(1)));
            e.addProperty("min", stack.getCount());
            e.addProperty("max", stack.getCount());
            e.addProperty("rarity", rarity);
            entries.add(e);
            o.add("entries", entries);
            Files.createDirectories(file.getParent());
            Files.writeString(file, new com.google.gson.GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(o), StandardCharsets.UTF_8);
            load(Configs.dir().resolve("rewards"));
            return true;
        } catch (Exception ex) {
            CodexVoteParty.LOGGER.warn("[VoteParty] Couldn't add the item to {}: {}", file, ex.toString());
            return false;
        }
    }

    /** Hands rewards to an online player. Anything that doesn't fit goes to /voteparty claim. */
    public static void give(ServerPlayer p, List<Result> results) {
        boolean overflow = false;
        for (Result r : results) {
            if (r.isItem()) {
                if (!giveItem(p, r.stack().copy())) overflow = true;
            } else {
                apply(com.tac5studios.codexvoteparty.CodexVoteParty.server(), p.getUUID(), p.getName().getString(), r);
            }
        }
        if (!results.isEmpty()) {
            com.tac5studios.codexvoteparty.data.History.log("reward " + p.getName().getString() + ": " + describe(results)
                    + (overflow ? " (some to /voteparty claim)" : ""));
        }
        if (overflow) {
            Msg.send(p, "claim_waiting");
            PartyData.dirty();
        }
    }

    /** Puts an item in the inventory, or into the claim list when it doesn't fit. True when it all fit. */
    public static boolean giveItem(ServerPlayer p, ItemStack stack) {
        ItemStack copy = stack.copy();
        p.getInventory().add(copy);
        if (copy.isEmpty()) return true;
        PartyData.get().claimsFor(p.getUUID().toString()).add(PartyData.Pending.item(V.C.saveItem(com.tac5studios.codexvoteparty.CodexVoteParty.server(), copy)));
        PartyData.dirty();
        return false;
    }

    /** Rewards for a player who may be offline: online gets them now, offline waits in the claim list. */
    public static void giveOrStore(MinecraftServer server, UUID uuid, String name, List<Result> results) {
        ServerPlayer online = uuid == null ? null : server.getPlayerList().getPlayer(uuid);
        if (online != null) {
            give(online, results);
            return;
        }
        if (uuid == null) {
            CodexVoteParty.LOGGER.warn("[VoteParty] {} isn't a player on this server; their rewards were not given.", name);
            return;
        }
        List<PartyData.Pending> list = PartyData.get().claimsFor(uuid.toString());
        if (!results.isEmpty()) com.tac5studios.codexvoteparty.data.History.log("reward " + name + " (offline, to /voteparty claim): " + describe(results));
        for (Result r : results) {
            if (r.isItem()) list.add(PartyData.Pending.item(V.C.saveItem(server, r.stack())));
            else if (r.coins() > 0) list.add(PartyData.Pending.command("coins:" + r.coins()));
            else if (r.command() != null) list.add(PartyData.Pending.command(r.command()));
        }
        PartyData.dirty();
    }

    /** Rewards as one readable line for the history. */
    public static String describe(List<Result> results) {
        List<String> parts = new ArrayList<>();
        for (Result r : results) {
            if (r.isItem()) parts.add(r.stack().getCount() + "x " + r.stack().getHoverName().getString());
            else if (r.coins() > 0) parts.add(r.coins() + " coins");
            else if (r.command() != null && r.command().startsWith("shards:")) parts.add(r.command().substring(7) + " " + Configs.settings().currencyName);
            else if (r.command() != null) parts.add("/" + r.command());
        }
        return String.join(", ", parts);
    }

    /** Runs a non-item reward. */
    public static void apply(MinecraftServer server, UUID uuid, String name, Result r) {
        if (r.coins() > 0) {
            if (Features.on(Features.Switch.COINS)) Hooks.deposit(uuid, r.coins());
            return;
        }
        if (r.command() != null && !r.command().isBlank()) runCommand(server, r.command(), name, uuid);
    }

    public static void runCommand(MinecraftServer server, String command, String name, UUID uuid) {
        if (command.startsWith("coins:")) {
            try {
                if (Features.on(Features.Switch.COINS)) Hooks.deposit(uuid, Long.parseLong(command.substring(6)));
            } catch (NumberFormatException ignored) {
            }
            return;
        }
        if (command.startsWith("shards:")) {
            try {
                if (uuid != null && Features.on(Features.Switch.CURRENCY)) com.tac5studios.codexvoteparty.data.Shards.add(uuid, Long.parseLong(command.substring(7)));
            } catch (NumberFormatException ignored) {
            }
            return;
        }
        if (command.startsWith("titlescroll ") && !Features.on(Features.Switch.TITLES)) return;
        String cmd = command.replace("{player}", name).replace("{uuid}", String.valueOf(uuid));
        if (cmd.startsWith("/")) cmd = cmd.substring(1);
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), cmd);
    }
}
