package com.tac5studios.codexvoteparty.party;

import com.tac5studios.codexvoteparty.CodexVoteParty;
import com.tac5studios.codexvoteparty.compat.V;
import com.tac5studios.codexvoteparty.config.Configs;
import com.tac5studios.codexvoteparty.config.Features;
import com.tac5studios.codexvoteparty.config.Settings;
import com.tac5studios.codexvoteparty.data.PartyData;
import com.tac5studios.codexvoteparty.hooks.Hooks;
import com.tac5studios.codexvoteparty.party.styles.BossRun;
import com.tac5studios.codexvoteparty.party.styles.BuffRun;
import com.tac5studios.codexvoteparty.party.styles.DropRun;
import com.tac5studios.codexvoteparty.party.styles.GiftRun;
import com.tac5studios.codexvoteparty.party.styles.PinataRun;
import com.tac5studios.codexvoteparty.party.styles.RaffleRun;
import com.tac5studios.codexvoteparty.party.styles.VaultRun;
import com.tac5studios.codexvoteparty.util.Msg;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** The meter, the countdown, picking a style, running it and teleporting players to and from it. */
public final class PartyManager {

    /**
     * A party waiting to run. A null style means "pick one when it starts": by the pick mode ("auto"),
     * at random ("random") or by a player vote ("vote").
     */
    private record Queued(Style style, boolean milestone, String how, boolean staff) {}

    /** How a staff-started party picks its style when none is given. */
    public static final List<String> START_MODES = List.of("auto", "random", "vote");

    private enum State { IDLE, WAITING, COUNTDOWN, RUNNING }

    private record Warmup(Vec3 from, int ticksLeft) {}

    private static final Deque<Queued> QUEUE = new ArrayDeque<>();
    private static final RandomSource RANDOM = RandomSource.create();

    private static State state = State.IDLE;
    private static Queued current;
    private static Style style;
    private static Style combo;
    private static int countdownTicks;
    private static List<Style> choices = new ArrayList<>();
    private static final Map<UUID, Style> pickVotes = new HashMap<>();
    private static final List<StyleRun> runs = new ArrayList<>();
    private static final Map<UUID, Warmup> warmups = new HashMap<>();
    private static ServerBossEvent bar;
    /** The countdown timer bar shown to everyone while a party counts down. */
    private static ServerBossEvent countdownBar;
    /** Shown to everyone while parties are paused (/voteparty pause <reason>). */
    private static ServerBossEvent holdBar;
    private static int countdownTotal;
    private static int runningTicks;
    /** Ticks left in the break after a party, before the next one can start. */
    private static int breakTicks;
    private static int waitingNotice;

    private PartyManager() {}

    // ---------- meter ----------

    /** Checks milestones and the goal after a vote or a staff change. */
    public static void onMeterChanged(MinecraftServer server) {
        PartyData d = PartyData.get();
        Settings s = Configs.settings();
        int max = s.maxQueued;
        if (Features.on(Features.Switch.MILESTONES)) {
            for (Map.Entry<Integer, Style> m : s.milestones.entrySet()) {
                if (d.meter < m.getKey() || d.milestonesDone.contains(m.getKey()) || !m.getValue().enabled()) continue;
                if (max > 0 && QUEUE.size() >= max) break;
                d.milestonesDone.add(m.getKey());
                QUEUE.add(new Queued(m.getValue(), true, "auto", false));
            }
        }
        // A full queue leaves the votes on the meter; they're turned into a party once there's room
        while (d.meter >= s.goal && (max <= 0 || QUEUE.size() < max)) {
            QUEUE.add(new Queued(null, false, "auto", false));
            Msg.broadcast(server, "party_queued");
            d.meter = s.carryOver ? d.meter - s.goal : 0;
            d.milestonesDone.clear();
        }
        PartyData.dirty();
        updateBar(server);
    }

    /** Staff start: a party of the given style, or picked by "auto", "random" or "vote". The meter isn't touched. */
    public static boolean forceStart(Style s, String how) {
        if (state != State.IDLE) return false;
        QUEUE.addFirst(new Queued(s, false, how == null ? "auto" : how, true));
        return true;
    }

    /**
     * True when the style can run on its own pick: it's on, has a party spot if it needs one, and enough players are
     * online for it (min_players in its style file, e.g. the Boss needs a few players).
     */
    @SuppressWarnings("resource")
    public static boolean ready(Style s) {
        if (!readyForStaff(s)) return false;
        MinecraftServer server = CodexVoteParty.server();
        return server == null || server.getPlayerList().getPlayerCount() >= minPlayers(s);
    }

    /** The players a style needs before it's picked on its own (staff can still start it by hand). */
    public static int minPlayers(Style s) {
        return Math.max(1, Configs.style(s).getInt("min_players", s == Style.BOSS ? 3 : 1));
    }

    /** Staff picking a style by hand: it only has to be on and have its party spot. */
    public static boolean readyForStaff(Style s) {
        if (s == null || !s.enabled()) return false;
        if (!s.needsSpot) return true;
        PartyData.Spot spot = spot(s);
        MinecraftServer server = CodexVoteParty.server();
        return spot != null && server != null && V.C.level(server, spot.dim) != null;
    }

    private static List<Style> readyStyles() {
        List<Style> out = new ArrayList<>();
        for (Style s : Style.enabledStyles()) if (ready(s)) out.add(s);
        return out;
    }

    /** Tells the console and online staff that a style was skipped because it has no party spot. */
    private static void warnNoSpot(MinecraftServer server, Style s) {
        CodexVoteParty.LOGGER.warn("[VoteParty] The {} party has no party spot, so it was skipped. Set one with /voteparty setspot {}", s.id(), s.id());
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (com.tac5studios.codexvoteparty.util.Perm.has(p, com.tac5studios.codexvoteparty.util.Perm.SETSPOT)) {
                Msg.send(p, "staff_no_spot", "style", Msg.styleName(s), "id", s.id());
            }
        }
    }

    public static boolean busy() {
        return state != State.IDLE;
    }

    // ---------- tick ----------

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % 20 == 0) {
            syncBar(server);
            saveQueue();
            if (PartyData.get().meter >= Configs.settings().goal) onMeterChanged(server);
        }
        if (breakTicks > 0) breakTicks--;
        tickWarmups(server);
        switch (state) {
            case IDLE -> {
                // Paused, or the break after a party: parties wait, except one staff started by hand
                Queued next = QUEUE.peek();
                if (next != null && (next.staff() || (!PartyData.get().paused && breakTicks <= 0))) begin(server);
            }
            case WAITING -> {
                if (PartyData.get().paused && current != null && !current.staff()) {
                    state = State.IDLE;
                    return;
                }
                int online = server.getPlayerList().getPlayerCount();
                int need = Configs.settings().minOnline;
                if (online >= need) {
                    state = State.IDLE;
                    begin(server);
                } else if (++waitingNotice % (20 * 300) == 0) {
                    Msg.broadcast(server, "party_waiting", "needed", need - online);
                }
            }
            case COUNTDOWN -> {
                if (countdownTicks % 20 == 0) announce(server, countdownTicks / 20);
                tickCountdownBar(server);
                if (--countdownTicks <= 0) run(server);
            }
            case RUNNING -> {
                var it = runs.iterator();
                while (it.hasNext()) {
                    StyleRun r = it.next();
                    try {
                        if (r.tick(server)) it.remove();
                    } catch (Throwable e) {
                        // A broken style is cleaned up and ended on its own; the rest of the party carries on
                        CodexVoteParty.LOGGER.error("[VoteParty] Party style failed, ending it", e);
                        Msg.broadcast(server, "party_style_error", "style", Msg.styleName(style));
                        com.tac5studios.codexvoteparty.data.History.log("party " + style.id() + ": a part of it errored and was ended");
                        try {
                            r.stop(server);
                        } catch (Throwable ignored) {
                        }
                        it.remove();
                    }
                }
                int max = Configs.settings().maxPartyMinutes;
                if (runs.isEmpty()) {
                    finish(server);
                } else if (max > 0 && ++runningTicks > max * 1200) {
                    CodexVoteParty.LOGGER.warn("[VoteParty] The {} party ran past max_minutes ({}), so it was ended.", style.id(), max);
                    stop(server, true, false, null, "time_limit");
                }
            }
        }
    }

    private static void begin(MinecraftServer server) {
        current = QUEUE.peek();
        if (current == null) return;
        int online = server.getPlayerList().getPlayerCount();
        if (online < Configs.settings().minOnline) {
            if (state != State.WAITING) {
                Msg.broadcast(server, "party_waiting", "needed", Configs.settings().minOnline - online);
                waitingNotice = 0;
            }
            state = State.WAITING;
            return;
        }
        QUEUE.poll();
        pickVotes.clear();
        choices = new ArrayList<>();
        style = current.style();
        if (style != null && !(current.staff() ? readyForStaff(style) : ready(style))) {
            // A missing spot is reported; too few players just means another style is picked
            if (style.enabled() && !readyForStaff(style)) warnNoSpot(server, style);
            style = null;
        }
        if (style == null) style = pick();
        if (style == null) {
            CodexVoteParty.LOGGER.warn("[VoteParty] No party style can run (all switched off, or missing party spots); the party was skipped.");
            current = null;
            return;
        }
        combo = null;
        if (!current.milestone() && Features.on(Features.Switch.COMBO) && ready(Configs.settings().comboStyle)) {
            combo = Configs.settings().comboStyle;
        }
        countdownTicks = Math.max(1, Configs.countdown(style) * 20);
        countdownTotal = countdownTicks;
        if (!PartyData.get().paused) clearHoldBar();
        if (current.milestone()) Msg.broadcast(server, "milestone_start", "style", Msg.styleName(style));
        state = State.COUNTDOWN;
        com.tac5studios.codexvoteparty.data.History.log("party " + style.id() + " starting (" + (current.milestone() ? "milestone"
                : current.staff() ? "staff, " + current.how() : current.how()) + "), " + online + " online");
    }

    private static boolean playerVoteMode() {
        return current != null && current.style() == null && "player_vote".equals(pickMode()) && choices.size() > 1;
    }

    /** The pick mode for the current party: a staff "random" or "vote" start wins over settings.toml. */
    private static String pickMode() {
        if (current != null && "random".equals(current.how())) return "random";
        if (current != null && "vote".equals(current.how())) return "player_vote";
        return mode();
    }

    private static String mode() {
        String m = Configs.settings().pickMode;
        Features.Switch sw = switch (m) {
            case "fixed" -> Features.Switch.PICK_FIXED;
            case "random" -> Features.Switch.PICK_RANDOM;
            case "player_vote", "vote" -> Features.Switch.PICK_VOTE;
            default -> Features.Switch.PICK_ROTATION;
        };
        if (!Features.on(sw)) return "random";
        return m.equals("vote") ? "player_vote" : (sw == Features.Switch.PICK_ROTATION ? "rotation" : m);
    }

    /** Picks the style for a normal party by the pick mode in settings.toml. */
    private static Style pick() {
        List<Style> enabled = readyStyles();
        if (enabled.isEmpty()) return null;
        Settings s = Configs.settings();
        switch (pickMode()) {
            case "fixed" -> {
                return ready(s.fixedStyle) ? s.fixedStyle : weighted(enabled);
            }
            case "rotation" -> {
                List<Style> rot = new ArrayList<>();
                for (Style st : s.rotation) if (ready(st)) rot.add(st);
                if (rot.isEmpty()) return weighted(enabled);
                PartyData d = PartyData.get();
                Style st = rot.get(Math.floorMod(d.rotationIndex, rot.size()));
                d.rotationIndex = Math.floorMod(d.rotationIndex + 1, rot.size());
                PartyData.dirty();
                return st;
            }
            case "player_vote" -> {
                List<Style> pool = new ArrayList<>(enabled);
                Collections.shuffle(pool, new java.util.Random(RANDOM.nextLong()));
                choices = new ArrayList<>(pool.subList(0, Math.min(s.voteChoices, pool.size())));
                return choices.getFirst();
            }
            default -> {
                return weighted(enabled);
            }
        }
    }

    private static Style weighted(List<Style> list) {
        double total = 0;
        for (Style st : list) total += Math.max(0, Configs.settings().weights.getOrDefault(st, 10.0));
        if (total <= 0) return list.get(RANDOM.nextInt(list.size()));
        double x = RANDOM.nextDouble() * total;
        for (Style st : list) {
            x -= Math.max(0, Configs.settings().weights.getOrDefault(st, 10.0));
            if (x <= 0) return st;
        }
        return list.getLast();
    }

    /** /voteparty pick <style> during a player-vote countdown. */
    public static boolean castPick(ServerPlayer p, Style s) {
        if (state != State.COUNTDOWN || !playerVoteMode() || !choices.contains(s)) return false;
        pickVotes.put(p.getUUID(), s);
        Msg.send(p, "pick_voted", "style", Msg.styleName(s));
        return true;
    }

    /** The countdown bar drains as the countdown runs; everyone online sees it. */
    private static void tickCountdownBar(MinecraftServer server) {
        if (!Features.on(Features.Switch.COUNTDOWN_BAR)) return;
        String shown = playerVoteMode() ? "?" : Msg.styleName(style);
        if (countdownBar == null) {
            countdownBar = new ServerBossEvent(Component.empty(), countdownColor(), BossEvent.BossBarOverlay.PROGRESS);
        }
        if (countdownTicks % 20 == 0 || server.getTickCount() % 20 == 0) {
            countdownBar.setName(Msg.text("countdown_bar", "style", shown, "seconds", (countdownTicks + 19) / 20));
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (!countdownBar.getPlayers().contains(p)) countdownBar.addPlayer(p);
            }
        }
        countdownBar.setProgress(Math.max(0f, Math.min(1f, countdownTicks / (float) Math.max(1, countdownTotal))));
    }

    private static void showHoldBar(MinecraftServer server, String reason) {
        clearHoldBar();
        if (Configs.message("hold_bar").isBlank()) return;
        int goal = Configs.settings().goal;
        int count = QUEUE.isEmpty() ? Math.min(PartyData.get().meter, goal) : goal;
        holdBar = new ServerBossEvent(Msg.text("hold_bar", "reason", reason == null ? "" : reason.trim(), "count", count, "goal", goal),
                holdColor(), BossEvent.BossBarOverlay.PROGRESS);
        holdBar.setProgress(1f);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) holdBar.addPlayer(p);
    }

    /** Redraws the hold bar while paused (its count changes when the queue does), or removes it. */
    private static void refreshHoldBar() {
        MinecraftServer server = CodexVoteParty.server();
        if (PartyData.get().paused && server != null) showHoldBar(server, PartyData.get().pauseReason);
        else clearHoldBar();
    }

    private static void clearHoldBar() {
        if (holdBar != null) holdBar.removeAllPlayers();
        holdBar = null;
    }

    private static BossEvent.BossBarColor holdColor() {
        try {
            return BossEvent.BossBarColor.valueOf(Configs.settings().holdBarColor.toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            return BossEvent.BossBarColor.YELLOW;
        }
    }

    private static void clearCountdownBar() {
        if (countdownBar != null) countdownBar.removeAllPlayers();
        countdownBar = null;
    }

    private static BossEvent.BossBarColor countdownColor() {
        try {
            return BossEvent.BossBarColor.valueOf(Configs.settings().countdownBarColor.toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            return BossEvent.BossBarColor.PURPLE;
        }
    }

    private static void announce(MinecraftServer server, int seconds) {
        boolean first = countdownTicks == countdownTotal;
        if (first) Msg.title(server, "party_title", "party_subtitle", "style", playerVoteMode() ? "?" : Msg.styleName(style), "seconds", seconds);
        if (!first && !Configs.settings().announceAt.contains(seconds)) return;
        Style shown = style;
        MutableComponent line = Msg.prefixed("party_countdown", "style",
                playerVoteMode() ? "?" : Msg.styleName(shown), "seconds", seconds);
        if (canJoin()) {
            line.append(Component.literal(" ")).append(V.C.runCommand(Msg.text("party_join_button"), "/voteparty join",
                    Msg.text("party_join_hover")));
        }
        Msg.broadcast(server, line);
        if (first && playerVoteMode()) {
            MutableComponent vote = Msg.prefixed("pick_vote");
            for (Style c : choices) {
                vote.append(Component.literal(" ")).append(V.C.runCommand(Msg.text("pick_choice", "style", Msg.styleName(c)),
                        "/voteparty pick " + c.id(), Msg.text("pick_choice_hover", "style", Msg.styleName(c))));
            }
            Msg.broadcast(server, vote);
        }
    }

    private static void run(MinecraftServer server) {
        if (playerVoteMode()) {
            Map<Style, Integer> tally = new LinkedHashMap<>();
            for (Style c : choices) tally.put(c, 0);
            for (Style v : pickVotes.values()) tally.merge(v, 1, Integer::sum);
            int best = Collections.max(tally.values());
            List<Style> top = new ArrayList<>();
            for (Map.Entry<Style, Integer> e : tally.entrySet()) if (e.getValue() == best) top.add(e.getKey());
            style = top.get(RANDOM.nextInt(top.size()));
            Msg.broadcast(server, "pick_result", "style", Msg.styleName(style));
        }
        clearCountdownBar();
        runs.clear();
        runningTicks = 0;
        runs.add(create(style));
        if (combo != null && combo != style) runs.add(create(combo));
        state = State.RUNNING;
        Msg.broadcast(server, "party_start", "style", Msg.styleName(style));
        Hooks.fireworks(server);
        for (StyleRun r : runs) {
            try {
                r.start(server);
            } catch (Throwable e) {
                CodexVoteParty.LOGGER.error("[VoteParty] Party style failed to start", e);
            }
        }
    }

    private static StyleRun create(Style s) {
        return switch (s) {
            case GIFT -> new GiftRun();
            case DROP -> new DropRun();
            case PINATA -> new PinataRun();
            case VAULT -> new VaultRun();
            case BUFF -> new BuffRun();
            case BOSS -> new BossRun();
            case RAFFLE -> new RaffleRun();
        };
    }

    private static void finish(MinecraftServer server) {
        com.tac5studios.codexvoteparty.data.History.log("party " + style.id() + " ended");
        breakTicks = Configs.settings().breakSeconds * 20;
        Msg.broadcast(server, "party_end", "style", Msg.styleName(style));
        sendHome(server);
        runs.clear();
        state = State.IDLE;
        current = null;
        style = null;
        combo = null;
        PartyData.dirty();
    }

    /** Keeps the waiting parties (and one counting down) in the data file, so a restart doesn't lose them. */
    private static void saveQueue() {
        List<String> list = new ArrayList<>();
        if (state == State.COUNTDOWN && current != null) list.add(encode(current));
        for (Queued q : QUEUE) list.add(encode(q));
        PartyData d = PartyData.get();
        if (!list.equals(d.queued)) {
            d.queued = list;
            PartyData.dirty();
        }
    }

    private static String encode(Queued q) {
        return (q.milestone() ? "!" : "") + (q.style() != null ? q.style().id() : "auto".equals(q.how()) ? "" : "@" + q.how());
    }

    /** Puts back the parties that were waiting when the server last stopped. */
    public static void restore() {
        QUEUE.clear();
        runs.clear();
        warmups.clear();
        state = State.IDLE;
        current = null;
        style = null;
        combo = null;
        for (String s : new ArrayList<>(PartyData.get().queued)) {
            boolean milestone = s.startsWith("!");
            String id = milestone ? s.substring(1) : s;
            if (id.startsWith("@")) {
                String how = id.substring(1);
                QUEUE.add(new Queued(null, milestone, START_MODES.contains(how) ? how : "auto", false));
                continue;
            }
            Style st = id.isEmpty() ? null : Style.byId(id);
            if (!id.isEmpty() && st == null) continue;
            QUEUE.add(new Queued(st, milestone, "auto", false));
        }
        if (!QUEUE.isEmpty()) CodexVoteParty.LOGGER.info("[VoteParty] {} party(s) waiting from before the restart.", QUEUE.size());
        MinecraftServer server = CodexVoteParty.server();
        if (PartyData.get().paused && server != null) showHoldBar(server, PartyData.get().pauseReason);
    }

    // ---------- staff controls ----------

    /**
     * Stops the countdown or the running party right now. rewards: players keep and get what they earned so far
     * (boss damage shares, the rest of a drop). later: the party goes back to the front of the queue to run again.
     */
    public static boolean stop(MinecraftServer server, boolean rewards, boolean later) {
        return stop(server, rewards, later, null, "staff");
    }

    /**
     * reason: what staff typed after the command (shown to everyone), or null.
     * by: "staff", "cleanup" or "time_limit" (the time limit has its own message).
     */
    public static boolean stop(MinecraftServer server, boolean rewards, boolean later, String reason, String by) {
        if (state == State.IDLE) return false;
        Style was = style;
        if (state == State.RUNNING) breakTicks = Configs.settings().breakSeconds * 20;
        if (state == State.WAITING) {
            if (!later) QUEUE.poll();
        } else if (state == State.COUNTDOWN) {
            // Back in the normal queue: it waits for a pause or the break like any other party
            if (later && current != null) QUEUE.addFirst(new Queued(current.style(), current.milestone(), current.how(), false));
            // Players who already joined during the countdown go back too
            sendHome(server);
        } else {
            for (StyleRun r : new ArrayList<>(runs)) {
                try {
                    r.end(server, rewards);
                } catch (Throwable e) {
                    CodexVoteParty.LOGGER.error("[VoteParty] Couldn't end a party style cleanly", e);
                    try {
                        r.stop(server);
                    } catch (Throwable ignored) {
                    }
                }
            }
            runs.clear();
            if (later && current != null) QUEUE.addFirst(new Queued(style, current.milestone(), "auto", false));
            sendHome(server);
        }
        clearCountdownBar();
        if (was != null) {
            boolean hasReason = reason != null && !reason.isBlank();
            // Cleanup is silent: it's only logged
            // Cleanup is silent; a pause sends its own notice
            boolean quiet = "cleanup".equals(by) || "pause".equals(by);
            if (!quiet && !"time_limit".equals(by)) {
                Msg.title(server, later ? "party_stopped_later_title" : "party_stopped_title",
                        hasReason ? "party_stopped_subtitle_reason" : "party_stopped_subtitle",
                        "style", Msg.styleName(was), "reason", hasReason ? reason.trim() : "");
            }
            if ("time_limit".equals(by)) {
                Msg.broadcast(server, "party_time_limit", "style", Msg.styleName(was));
            } else if (!quiet) {
                String key = (later ? "party_stopped_later" : "party_stopped") + (hasReason ? "_reason" : "");
                Msg.broadcast(server, key, "style", Msg.styleName(was), "reason", hasReason ? reason.trim() : "");
            }
            com.tac5studios.codexvoteparty.data.History.log("party " + was.id() + " stopped by " + by.replace('_', ' ') + " ("
                    + (later ? "put back in the queue" : rewards ? "with rewards" : "no further rewards") + ")"
                    + (hasReason ? ", reason: " + reason.trim() : ""));
        }
        state = State.IDLE;
        current = null;
        style = null;
        combo = null;
        choices = new ArrayList<>();
        pickVotes.clear();
        warmups.clear();
        saveQueue();
        PartyData.dirty();
        return true;
    }

    /** Changes the style during the countdown. */
    public static boolean switchStyle(MinecraftServer server, Style s) {
        if (state != State.COUNTDOWN || !readyForStaff(s)) return false;
        current = new Queued(s, current != null && current.milestone(), "auto", current != null && current.staff());
        style = s;
        choices = new ArrayList<>();
        pickVotes.clear();
        if (combo == s) combo = null;
        Msg.broadcast(server, "party_switched", "style", Msg.styleName(s));
        return true;
    }

    /** Sets the seconds left on the countdown (0 starts the party now). */
    public static boolean setCountdown(int seconds) {
        if (state != State.COUNTDOWN) return false;
        countdownTicks = Math.max(1, seconds * 20);
        countdownTotal = Math.max(countdownTotal, countdownTicks);
        return true;
    }

    public static void setPaused(boolean paused) {
        PartyData.get().paused = paused;
        PartyData.dirty();
    }

    /**
     * /voteparty pause <reason>: puts everything on hold. A party waiting, counting down or running is stopped with no
     * further rewards and goes back to the front of the queue; nothing in the queue starts until /voteparty resume.
     * Everyone sees the title, a chat line and the hold bar with the reason.
     */
    public static void pause(MinecraftServer server, String reason) {
        PartyData d = PartyData.get();
        d.paused = true;
        d.pauseReason = reason == null ? "" : reason.trim();
        PartyData.dirty();
        if (state != State.IDLE) stop(server, false, true, reason, "pause");
        Msg.title(server, "party_stopped_later_title", "party_stopped_subtitle_reason", "reason", d.pauseReason);
        Msg.broadcast(server, "parties_paused_reason", "reason", d.pauseReason);
        showHoldBar(server, d.pauseReason);
    }

    /** /voteparty resume: parties run again; a held party starts after the usual break. */
    public static void resume() {
        PartyData d = PartyData.get();
        d.paused = false;
        d.pauseReason = null;
        PartyData.dirty();
        clearHoldBar();
    }

    public static boolean paused() {
        return PartyData.get().paused;
    }

    /** The waiting parties, in order, as names for /voteparty queue. */
    public static List<String> queueNames() {
        List<String> out = new ArrayList<>();
        for (Queued q : QUEUE) {
            String name = q.style() != null ? Msg.styleName(q.style()) : q.how();
            out.add(name + (q.milestone() ? " (milestone)" : "") + (q.staff() ? " (staff)" : ""));
        }
        return out;
    }

    public static int clearQueue() {
        int n = QUEUE.size();
        if (state == State.WAITING) {
            state = State.IDLE;
            current = null;
        }
        QUEUE.clear();
        saveQueue();
        refreshHoldBar();
        return n;
    }

    /**
     * Emergency cleanup: ends anything running without rewards, removes every party mob in loaded worlds and the
     * boss glow teams, and sends everyone back. Returns the number of party mobs removed.
     */
    public static int cleanup(MinecraftServer server, String reason) {
        stop(server, false, false, reason, "cleanup");
        int removed = 0;
        for (ServerLevel level : server.getAllLevels()) {
            List<net.minecraft.world.entity.Entity> found = new ArrayList<>();
            for (net.minecraft.world.entity.Entity e : level.getAllEntities()) {
                if (e.getTags().contains(PinataRun.TAG) || e.getTags().contains(BossRun.TAG)) found.add(e);
            }
            for (net.minecraft.world.entity.Entity e : found) {
                e.discard();
                removed++;
            }
        }
        BossRun.clearTeams(server);
        refreshHoldBar();
        sendHome(server);
        return removed;
    }

    public static void shutdown() {
        saveQueue();
        clearCountdownBar();
        clearHoldBar();
        MinecraftServer server = CodexVoteParty.server();
        if (server != null) {
            for (StyleRun r : runs) {
                try {
                    r.stop(server);
                } catch (Exception ignored) {
                }
            }
            sendHome(server);
        }
        runs.clear();
        QUEUE.clear();
        state = State.IDLE;
        current = null;
        if (bar != null) bar.removeAllPlayers();
        bar = null;
    }

    // ---------- spots and teleport ----------

    /** The central hub spot name (/voteparty setspot hub). */
    public static final String HUB_SPOT = "hub";

    /** The central hub, when one is set and use_hub is on. */
    public static PartyData.Spot hub() {
        return Configs.settings().useHub ? PartyData.get().spots.get(HUB_SPOT) : null;
    }

    /**
     * Where a style runs: its own spot, or the hub when it has none. The Vault always needs its own spot, since
     * that's where its block is.
     */
    public static PartyData.Spot spot(Style s) {
        PartyData.Spot own = PartyData.get().spots.get(s.id());
        if (own != null || s == Style.VAULT) return own;
        return hub();
    }

    /** Where Join sends players: the hub when one is set, otherwise the style's own spot. */
    public static PartyData.Spot arrival(Style s) {
        PartyData.Spot h = hub();
        return h != null ? h : spot(s);
    }

    /** The style players can teleport to right now (countdown or running), or null. */
    public static Style joinable() {
        if (state != State.COUNTDOWN && state != State.RUNNING) return null;
        if (style != null && style.needsSpot && spot(style) != null && !playerVoteMode()) return style;
        if (combo != null && combo.needsSpot && spot(combo) != null) return combo;
        return null;
    }

    private static boolean canJoin() {
        return Features.on(Features.Switch.TELEPORT) && joinable() != null;
    }

    public static void join(ServerPlayer p) {
        if (!Features.on(Features.Switch.TELEPORT) || state == State.IDLE || state == State.WAITING) {
            Msg.send(p, "teleport_no_party");
            return;
        }
        Style s = joinable();
        if (s == null) {
            Msg.send(p, "teleport_no_spot");
            return;
        }
        int warm = Configs.settings().warmupSeconds;
        if (warm <= 0) {
            teleportToSpot(p, s);
        } else {
            warmups.put(p.getUUID(), new Warmup(p.position(), warm * 20));
            Msg.send(p, "teleport_warmup", "seconds", warm);
        }
    }

    private static void tickWarmups(MinecraftServer server) {
        if (warmups.isEmpty()) return;
        var it = warmups.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p == null) {
                it.remove();
                continue;
            }
            Warmup w = e.getValue();
            if (Configs.settings().cancelOnMove && p.position().distanceToSqr(w.from()) > 0.25) {
                it.remove();
                Msg.send(p, "teleport_cancelled");
                continue;
            }
            if (w.ticksLeft() <= 1) {
                it.remove();
                Style s = joinable();
                if (s != null) teleportToSpot(p, s);
                else Msg.send(p, "teleport_no_party");
            } else {
                e.setValue(new Warmup(w.from(), w.ticksLeft() - 1));
            }
        }
    }

    /** Damage cancels a warmup when the setting says so. */
    public static void onPlayerHurt(ServerPlayer p) {
        if (Configs.settings().cancelOnDamage && warmups.remove(p.getUUID()) != null) Msg.send(p, "teleport_cancelled");
    }

    private static void teleportToSpot(ServerPlayer p, Style s) {
        PartyData.Spot spot = arrival(s);
        ServerLevel level = spot == null ? null : V.C.level(com.tac5studios.codexvoteparty.CodexVoteParty.server(), spot.dim);
        if (level == null) {
            Msg.send(p, "teleport_no_spot");
            return;
        }
        Map<String, PartyData.Spot> returns = PartyData.get().returns;
        // Always noted (a knocked out Boss fighter may need it); only used at the end when the style's return_after is on
        if (!returns.containsKey(p.getUUID().toString())) {
            returns.put(p.getUUID().toString(), new PartyData.Spot(V.C.dimensionId(V.C.level(p)), p.getX(), p.getY(), p.getZ(), p.getYRot(), p.getXRot()));
            PartyData.dirty();
        }
        double ox = (RANDOM.nextDouble() - 0.5) * 3, oz = (RANDOM.nextDouble() - 0.5) * 3;
        dismount(p);
        V.C.teleport(p, level, spot.x + ox, spot.y, spot.z + oz, spot.yaw, spot.pitch);
    }

    /** Sends online players back. Players who logged out at the party go back when they next log in. */
    private static void sendHome(MinecraftServer server) {
        // With no party running, any spots left are from players who logged out of a party that sends them back
        boolean back = style == null && combo == null || returnsAfter(style) || returnsAfter(combo);
        if (!back) {
            // return_after is off: players stay where they are
            PartyData.get().returns.clear();
            PartyData.dirty();
            warmups.clear();
            return;
        }
        var it = PartyData.get().returns.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            ServerPlayer p;
            try {
                p = server.getPlayerList().getPlayer(UUID.fromString(e.getKey()));
            } catch (IllegalArgumentException bad) {
                it.remove();
                continue;
            }
            if (p == null) continue;
            it.remove();
            if (p.isAlive()) goHome(server, p, e.getValue());
        }
        PartyData.dirty();
        warmups.clear();
    }

    /** The style's own return_after setting (only styles with a party spot have one). */
    private static boolean returnsAfter(Style s) {
        return s != null && s.needsSpot && Configs.style(s).getBool("return_after", false);
    }

    /** Sends one player back where they came from now (a knocked out player with no knockout spot set). */
    public static void sendHome(ServerPlayer p) {
        PartyData.Spot s = PartyData.get().returns.remove(p.getUUID().toString());
        if (s == null) return;
        PartyData.dirty();
        goHome(CodexVoteParty.server(), p, s);
    }

    private static void goHome(MinecraftServer server, ServerPlayer p, PartyData.Spot s) {
        ServerLevel level = V.C.level(server, s.dim);
        if (level == null) return;
        dismount(p);
        V.C.teleport(p, level, s.x, s.y, s.z, s.yaw, s.pitch);
    }

    /** Off any horse, boat or minecart (and anything riding them) before a teleport, so nothing desyncs. */
    private static void dismount(ServerPlayer p) {
        if (p.isPassenger()) p.stopRiding();
        if (p.isVehicle()) p.ejectPassengers();
    }

    /** A player logging in who left during a party (or before a restart) goes back to where they came from. */
    public static void onLogin(ServerPlayer p) {
        if (state == State.COUNTDOWN || state == State.RUNNING) return;
        PartyData.Spot s = PartyData.get().returns.remove(p.getUUID().toString());
        if (s == null) return;
        PartyData.dirty();
        MinecraftServer server = CodexVoteParty.server();
        if (server != null && p.isAlive()) goHome(server, p, s);
    }

    /** True while a player is at a running party (used to keep them alive at the boss). */
    public static boolean atParty(UUID player) {
        return state == State.RUNNING && PartyData.get().returns.containsKey(player.toString());
    }

    // ---------- boss bar ----------

    private static void updateBar(MinecraftServer server) {
        if (!Features.on(Features.Switch.BOSS_BAR)) return;
        if (bar == null) {
            bar = new ServerBossEvent(Component.empty(), color(), overlay());
        }
        int goal = Configs.settings().goal;
        int count = Math.min(PartyData.get().meter, goal);
        bar.setName(Msg.text("boss_bar", "count", count, "goal", goal));
        bar.setProgress(Math.max(0f, Math.min(1f, count / (float) goal)));
        bar.setColor(color());
        bar.setOverlay(overlay());
    }

    private static void syncBar(MinecraftServer server) {
        if (holdBar != null) {
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (!holdBar.getPlayers().contains(p)) holdBar.addPlayer(p);
            }
        }
        if (!Features.on(Features.Switch.BOSS_BAR)) return;
        updateBar(server);
        // The bar only shows once the party is close (show_within votes away)
        if (!closeToGoal()) {
            if (!bar.getPlayers().isEmpty()) bar.removeAllPlayers();
            return;
        }
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!bar.getPlayers().contains(p)) bar.addPlayer(p);
        }
    }

    /** True when the meter is within show_within votes of the goal (or show_within is 0). */
    public static boolean closeToGoal() {
        int within = Configs.settings().showWithin;
        int goal = Configs.settings().goal;
        return within <= 0 || goal - Math.min(PartyData.get().meter, goal) <= within;
    }

    public static void removeFromBar(ServerPlayer p) {
        if (bar != null) bar.removePlayer(p);
    }

    /** Settings changed (reload): redraw the bar. */
    public static void refresh(MinecraftServer server) {
        if (bar != null && !Features.on(Features.Switch.BOSS_BAR)) {
            bar.removeAllPlayers();
            bar = null;
        }
        updateBar(server);
    }

    private static BossEvent.BossBarColor color() {
        try {
            return BossEvent.BossBarColor.valueOf(Configs.settings().bossBarColor.toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            return BossEvent.BossBarColor.PINK;
        }
    }

    private static BossEvent.BossBarOverlay overlay() {
        try {
            return BossEvent.BossBarOverlay.valueOf(Configs.settings().bossBarStyle.toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            return BossEvent.BossBarOverlay.NOTCHED_10;
        }
    }

    /** Status line for /voteparty. */
    public static String stateName() {
        return state.name().toLowerCase(Locale.ROOT) + (style != null ? " (" + style.id() + ")" : "") + ", queued " + QUEUE.size()
                + (PartyData.get().paused ? ", paused" : "");
    }
}
