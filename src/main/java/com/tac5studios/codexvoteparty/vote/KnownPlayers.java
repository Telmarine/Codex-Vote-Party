package com.tac5studios.codexvoteparty.vote;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.tac5studios.codexvoteparty.data.PartyData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Who counts as a player on this server: anyone online, anyone who has logged in since the mod was added, or anyone
 * in the server's usercache.json (players who joined before). Never asks Mojang, so it never stalls the server.
 */
public final class KnownPlayers {

    private static final Map<String, UUID> CACHE = new HashMap<>();
    private static long cacheRead;

    private KnownPlayers() {}

    /** Remembers a player at login. */
    public static void remember(ServerPlayer p) {
        PartyData.get().known.put(p.getName().getString().toLowerCase(Locale.ROOT), p.getUUID().toString());
        PartyData.dirty();
    }

    /** The UUID of a player who has been on this server, or null when the name isn't one of them. */
    public static UUID find(MinecraftServer server, String name) {
        if (name == null || name.isBlank()) return null;
        ServerPlayer online = server.getPlayerList().getPlayerByName(name);
        if (online != null) return online.getUUID();
        String key = name.toLowerCase(Locale.ROOT);
        String id = PartyData.get().known.get(key);
        if (id != null) {
            try {
                return UUID.fromString(id);
            } catch (IllegalArgumentException ignored) {
            }
        }
        if (System.currentTimeMillis() - cacheRead > 600_000L) readUserCache(server);
        return CACHE.get(key);
    }

    private static void readUserCache(MinecraftServer server) {
        cacheRead = System.currentTimeMillis();
        CACHE.clear();
        try {
            Path f = Path.of("usercache.json");
            if (!Files.exists(f)) return;
            JsonArray arr = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonArray();
            for (JsonElement el : arr) {
                JsonObject o = el.getAsJsonObject();
                if (o.has("name") && o.has("uuid")) CACHE.put(o.get("name").getAsString().toLowerCase(Locale.ROOT), UUID.fromString(o.get("uuid").getAsString()));
            }
        } catch (Exception ignored) {
        }
    }
}
