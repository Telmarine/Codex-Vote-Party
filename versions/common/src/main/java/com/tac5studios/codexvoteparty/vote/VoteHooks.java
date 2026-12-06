package com.tac5studios.codexvoteparty.vote;

import com.tac5studios.codexvoteparty.CodexVoteParty;
import com.tac5studios.codexvoteparty.config.Features;
import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;

/**
 * Where votes come in. Vote mods call us from their own threads, so votes are queued and counted on the server
 * thread. Nothing here touches the vote mod's own rewards; it only listens.
 */
public final class VoteHooks {

    public record IncomingVote(String username, String service) {}

    private static final Queue<IncomingVote> QUEUE = new ConcurrentLinkedQueue<>();
    private static boolean moddedHooked, neoHooked;

    private VoteHooks() {}

    /** Safe from any thread. */
    public static void submit(String username, String service) {
        if (username == null || username.isBlank()) return;
        QUEUE.add(new IncomingVote(username.trim(), service == null ? "unknown" : service));
    }

    public static void drain(MinecraftServer server) {
        IncomingVote v;
        while ((v = QUEUE.poll()) != null) VoteCounter.count(server, v.username(), v.service());
    }

    public static void install(MinecraftServer server) {
        if (!Features.on(Features.Switch.VOTIFIER_HOOKS)) return;
        if (!moddedHooked && exists("com.uberswe.votifier.Votifier")) moddedHooked = hookModdedVotifier();
        if (!neoHooked && exists("com.kryeit.votifier.model.VotifierEvent")) neoHooked = hookVotifierForNeoForge();
    }

    private static boolean exists(String cls) {
        try {
            Class.forName(cls);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Modded Votifier has no vote event. Its Votifier object (registered on the NeoForge bus) holds a VoteStorage
     * with one vote callback; we wrap that callback so every vote reaches us first, online or offline, and then
     * Votifier carries on exactly as before.
     */
    @SuppressWarnings("unchecked")
    private static boolean hookModdedVotifier() {
        try {
            Field listeners = NeoForge.EVENT_BUS.getClass().getDeclaredField("listeners");
            listeners.setAccessible(true);
            Object votifier = null;
            for (Object key : ((Map<Object, ?>) listeners.get(NeoForge.EVENT_BUS)).keySet()) {
                if (key.getClass().getName().equals("com.uberswe.votifier.Votifier")) {
                    votifier = key;
                    break;
                }
            }
            if (votifier == null) throw new IllegalStateException("Votifier object not found");
            Field serverField = votifier.getClass().getDeclaredField("votifierServer");
            serverField.setAccessible(true);
            Object votifierServer = serverField.get(votifier);
            if (votifierServer == null) throw new IllegalStateException("Votifier didn't start");
            Object storage = votifierServer.getClass().getMethod("getVoteStorage").invoke(votifierServer);
            Field cbField = storage.getClass().getDeclaredField("voteCallback");
            cbField.setAccessible(true);
            Consumer<Object> original = (Consumer<Object>) cbField.get(storage);
            Consumer<Object> wrapped = vote -> {
                try {
                    submit((String) call(vote, "getUsername"), (String) call(vote, "getServiceName"));
                } catch (Throwable t) {
                    CodexVoteParty.LOGGER.warn("[VoteParty] Couldn't read a vote: {}", t.toString());
                }
                if (original != null) original.accept(vote);
            };
            cbField.set(storage, wrapped);
            CodexVoteParty.LOGGER.info("[VoteParty] Listening to Modded Votifier.");
            return true;
        } catch (Throwable t) {
            CodexVoteParty.LOGGER.warn("[VoteParty] Couldn't hook Modded Votifier ({}). Add \"voteparty fakevote {player}\" to its commands list instead.", t.toString());
            return false;
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static boolean hookVotifierForNeoForge() {
        try {
            Class<? extends Event> cls = (Class<? extends Event>) Class.forName("com.kryeit.votifier.model.VotifierEvent");
            Consumer<Event> listener = e -> {
                try {
                    Object vote = call(e, "getVote");
                    submit((String) call(vote, "getUsername"), (String) call(vote, "getServiceName"));
                } catch (Throwable t) {
                    CodexVoteParty.LOGGER.warn("[VoteParty] Couldn't read a vote: {}", t.toString());
                }
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, (Class) cls, (Consumer) listener);
            CodexVoteParty.LOGGER.info("[VoteParty] Listening to Votifier for NeoForge.");
            return true;
        } catch (Throwable t) {
            CodexVoteParty.LOGGER.warn("[VoteParty] Couldn't hook Votifier for NeoForge ({})", t.toString());
            return false;
        }
    }

    private static Object call(Object o, String method) throws Exception {
        Method m = o.getClass().getMethod(method);
        return m.invoke(o);
    }
}
