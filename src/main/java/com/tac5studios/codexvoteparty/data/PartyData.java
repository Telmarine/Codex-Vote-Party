package com.tac5studios.codexvoteparty.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.tac5studios.codexvoteparty.CodexVoteParty;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Everything the mod keeps between restarts: world/data/codex_vote_party/data.json. */
public final class PartyData {

    /** A spot in the world (dimension + position + facing). */
    public static final class Spot {
        public String dim;
        public double x, y, z;
        public float yaw, pitch;

        public Spot() {}

        public Spot(String dim, double x, double y, double z, float yaw, float pitch) {
            this.dim = dim;
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = pitch;
        }
    }

    /** One reward waiting in /voteparty claim: an item (SNBT) or a command. */
    public static final class Pending {
        public String item;
        public String command;

        public Pending() {}

        public static Pending item(String snbt) {
            Pending p = new Pending();
            p.item = snbt;
            return p;
        }

        public static Pending command(String cmd) {
            Pending p = new Pending();
            p.command = cmd;
            return p;
        }
    }

    public static final class Streak {
        public long lastDay;
        public int days;
    }

    public int meter;
    public int rotationIndex;
    public Set<Integer> milestonesDone = new HashSet<>();
    /** Raffle entries since the last raffle, by lower-case name. One vote = one entry. */
    public Map<String, Integer> raffle = new LinkedHashMap<>();
    /** Display names for raffle/top entries, by lower-case name. */
    public Map<String, String> names = new HashMap<>();
    /** This month's votes, by lower-case name. */
    public Map<String, Integer> monthly = new LinkedHashMap<>();
    public String month = "";
    public Map<String, Streak> streaks = new HashMap<>();
    /** Waiting rewards by player UUID. */
    public Map<String, List<Pending>> claims = new HashMap<>();
    public Map<String, Spot> spots = new HashMap<>();
    public Map<String, Spot> holograms = new HashMap<>();
    /** Where players go back to after a party, by UUID. Kept across logouts and restarts. */
    public Map<String, Spot> returns = new HashMap<>();
    /** Parties still waiting to run: a style id or "" (pick one), with "!" in front for a milestone. */
    public List<String> queued = new ArrayList<>();
    /** Players seen at login since the mod was added, lower-case name to UUID (votes from anyone else don't count). */
    public Map<String, String> known = new HashMap<>();
    /** Staff paused parties: votes still count and parties wait until resumed. */
    public boolean paused;
    /** The reason staff gave for the pause, shown on the hold bar. */
    public String pauseReason;
    /** Detected items the owner already dealt with, so the login alert stops. */
    public boolean setupSeen;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static PartyData data = new PartyData();
    private static Path file;
    private static boolean dirty;

    public static PartyData get() {
        return data;
    }

    public static void dirty() {
        dirty = true;
    }

    public List<Pending> claimsFor(String uuid) {
        return claims.computeIfAbsent(uuid, k -> new ArrayList<>());
    }

    public static void load(MinecraftServer server) {
        file = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(CodexVoteParty.MOD_ID).resolve("data.json");
        data = new PartyData();
        if (Files.exists(file)) {
            try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                PartyData d = GSON.fromJson(r, PartyData.class);
                if (d != null) data = d;
            } catch (Exception e) {
                CodexVoteParty.LOGGER.error("[VoteParty] Couldn't read {}, starting fresh (old file kept as .broken)", file, e);
                try {
                    Files.copy(file, file.resolveSibling("data.json.broken"), StandardCopyOption.REPLACE_EXISTING);
                } catch (Exception ignored) {
                }
            }
        }
        dirty = false;
    }

    public static void saveIfDirty() {
        if (dirty) save();
    }

    public static synchronized void save() {
        if (file == null) return;
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling("data.json.tmp");
            try (Writer w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                GSON.toJson(data, w);
            }
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            dirty = false;
        } catch (Exception e) {
            CodexVoteParty.LOGGER.error("[VoteParty] Couldn't save {}", file, e);
        }
    }
}
