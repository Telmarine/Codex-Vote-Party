package com.tac5studios.codexvoteparty.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.tac5studios.codexvoteparty.CodexVoteParty;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Premium currency balances: world/data/codex_vote_party/shards.json. Whole numbers, never below zero. */
public final class Shards {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Map<UUID, Long> BALANCES = new HashMap<>();
    private static Path file;
    private static boolean loaded, dirty;

    private Shards() {}

    private static void ensure() {
        if (loaded) return;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        file = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(CodexVoteParty.MOD_ID).resolve("shards.json");
        BALANCES.clear();
        try {
            if (Files.exists(file)) {
                JsonObject o = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
                for (Map.Entry<String, com.google.gson.JsonElement> e : o.entrySet()) {
                    try {
                        long v = e.getValue().getAsLong();
                        if (v > 0) BALANCES.put(UUID.fromString(e.getKey()), v);
                    } catch (Exception ignored) {
                    }
                }
            }
        } catch (Exception e) {
            CodexVoteParty.LOGGER.error("[VoteParty] Couldn't read {}", file, e);
        }
        loaded = true;
    }

    public static synchronized long balance(UUID player) {
        ensure();
        return BALANCES.getOrDefault(player, 0L);
    }

    /** Adds to the balance. Returns the new balance. */
    public static synchronized long add(UUID player, long amount) {
        ensure();
        if (amount <= 0) return balance(player);
        long now = BALANCES.getOrDefault(player, 0L);
        long next = now > Long.MAX_VALUE - amount ? Long.MAX_VALUE : now + amount;
        BALANCES.put(player, next);
        dirty = true;
        return next;
    }

    /** Takes from the balance. False (and nothing changes) when the player doesn't have enough. */
    public static synchronized boolean take(UUID player, long amount) {
        ensure();
        if (amount <= 0) return false;
        long now = BALANCES.getOrDefault(player, 0L);
        if (now < amount) return false;
        if (now == amount) BALANCES.remove(player);
        else BALANCES.put(player, now - amount);
        dirty = true;
        save();
        return true;
    }

    public static synchronized void set(UUID player, long amount) {
        ensure();
        if (amount <= 0) BALANCES.remove(player);
        else BALANCES.put(player, amount);
        dirty = true;
        save();
    }

    /** Highest balances first. */
    public static synchronized List<Map.Entry<UUID, Long>> top(int limit) {
        ensure();
        List<Map.Entry<UUID, Long>> all = new ArrayList<>();
        for (Map.Entry<UUID, Long> e : BALANCES.entrySet()) all.add(Map.entry(e.getKey(), e.getValue()));
        all.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
        return all.size() > limit ? all.subList(0, Math.max(0, limit)) : all;
    }

    public static synchronized void saveIfDirty() {
        if (dirty) save();
    }

    public static synchronized void save() {
        if (!loaded || file == null) return;
        try {
            JsonObject o = new JsonObject();
            for (Map.Entry<UUID, Long> e : BALANCES.entrySet()) o.addProperty(e.getKey().toString(), e.getValue());
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling("shards.json.tmp");
            Files.writeString(tmp, GSON.toJson(o), StandardCharsets.UTF_8);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            dirty = false;
        } catch (Exception e) {
            CodexVoteParty.LOGGER.error("[VoteParty] Couldn't save {}", file, e);
        }
    }

    /** Saves and forgets the world (server stopping). */
    public static synchronized void close() {
        save();
        BALANCES.clear();
        loaded = false;
        file = null;
    }
}
