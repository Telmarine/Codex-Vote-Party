package com.tac5studios.codexvoteparty.util;

import com.tac5studios.codexvoteparty.CodexVoteParty;
import com.tac5studios.codexvoteparty.compat.V;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.server.permission.PermissionAPI;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import net.neoforged.neoforge.server.permission.nodes.PermissionTypes;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Permission nodes "codex_vote_party.<path>" (shown as voteparty.* in the docs), registered at start through the
 * NeoForge permission API, so they work with LuckPerms, FTB Ranks, Elements: Nexus or plain OP levels.
 */
@EventBusSubscriber(modid = CodexVoteParty.MOD_ID)
public final class Perm {

    private record Entry(PermissionNode<Boolean> node, int opLevel) {}

    private static final Map<String, Entry> NODES = new LinkedHashMap<>();

    public static final String VOTE = node("vote", 0);
    public static final String STATUS = node("status", 0);
    public static final String CLAIM = node("claim", 0);
    public static final String JOIN = node("join", 0);
    public static final String TOP = node("top", 0);
    public static final String SHARDS = node("shards", 0);
    public static final String SHARDS_DEPOSIT = node("shards.deposit", 0);
    public static final String SHARDS_ADMIN = node("admin.shards", 2);
    public static final String STOP = node("admin.stop", 2);
    public static final String PAUSE = node("admin.pause", 2);
    public static final String QUEUE = node("admin.queue", 2);
    public static final String CLEANUP = node("admin.cleanup", 3);
    public static final String HISTORY = node("admin.history", 2);
    public static final String START = node("admin.start", 2);
    public static final String ADD = node("admin.add", 2);
    public static final String SET = node("admin.set", 2);
    public static final String SETSPOT = node("admin.setspot", 2);
    public static final String SETHOLOGRAM = node("admin.sethologram", 2);
    public static final String FAKEVOTE = node("admin.fakevote", 2);
    public static final String SETUP = node("admin.setup", 3);
    public static final String RELOAD = node("admin.reload", 3);

    /** Extra reward rolls per party, e.g. give a rank bonus_rolls = 2. */
    public static final PermissionNode<Integer> BONUS_ROLLS = new PermissionNode<>(CodexVoteParty.MOD_ID, "bonus_rolls",
            PermissionTypes.INTEGER, (player, uuid, ctx) -> 0);

    static {
        BONUS_ROLLS.setInformation(Component.literal("codex_vote_party.bonus_rolls"),
                Component.literal("Extra reward rolls per party. Default 0."));
    }

    private Perm() {}

    private static String node(String path, int opLevel) {
        PermissionNode<Boolean> n = new PermissionNode<>(CodexVoteParty.MOD_ID, path, PermissionTypes.BOOLEAN,
                (player, uuid, ctx) -> opLevel == 0 || (player != null && V.C.hasOp(player, opLevel)));
        n.setInformation(Component.literal(CodexVoteParty.MOD_ID + "." + path),
                Component.literal("Default: " + (opLevel == 0 ? "everyone" : "OP level " + opLevel + "+")));
        NODES.put(n.getNodeName(), new Entry(n, opLevel));
        return n.getNodeName();
    }

    @SubscribeEvent
    public static void onGatherNodes(PermissionGatherEvent.Nodes event) {
        List<PermissionNode<?>> all = new ArrayList<>();
        for (Entry e : NODES.values()) all.add(e.node());
        all.add(BONUS_ROLLS);
        event.addNodes(all.toArray(PermissionNode<?>[]::new));
        CodexVoteParty.LOGGER.info("[VoteParty] {} permission nodes registered.", all.size());
    }

    public static boolean has(CommandSourceStack source, String node) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            Entry e = NODES.get(node);
            return V.C.hasOp(source, Math.max(e == null ? 3 : e.opLevel(), 2));
        }
        return has(player, node);
    }

    public static boolean has(ServerPlayer player, String node) {
        Entry e = NODES.get(node);
        if (e == null) return false;
        try {
            return PermissionAPI.getPermission(player, e.node());
        } catch (RuntimeException ex) {
            return e.opLevel() == 0 || V.C.hasOp(player, e.opLevel());
        }
    }

    public static int bonusRolls(ServerPlayer player) {
        try {
            return Math.max(0, PermissionAPI.getPermission(player, BONUS_ROLLS));
        } catch (RuntimeException ex) {
            return 0;
        }
    }
}
