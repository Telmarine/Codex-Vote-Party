package com.tac5studios.codexvoteparty.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.tac5studios.codexvoteparty.CodexVoteParty;
import com.tac5studios.codexvoteparty.compat.V;
import com.tac5studios.codexvoteparty.config.Configs;
import com.tac5studios.codexvoteparty.config.Features;
import com.tac5studios.codexvoteparty.data.PartyData;
import com.tac5studios.codexvoteparty.detect.RewardDetector;
import com.tac5studios.codexvoteparty.menu.SetupMenu;
import com.tac5studios.codexvoteparty.party.PartyManager;
import com.tac5studios.codexvoteparty.party.styles.BossRun;
import com.tac5studios.codexvoteparty.party.PartyUtil;
import com.tac5studios.codexvoteparty.party.Style;
import com.tac5studios.codexvoteparty.party.VaultBlock;
import com.tac5studios.codexvoteparty.reward.Rewards;
import com.tac5studios.codexvoteparty.top.TopVoters;
import com.tac5studios.codexvoteparty.util.Msg;
import com.tac5studios.codexvoteparty.util.Perm;
import com.tac5studios.codexvoteparty.vote.VoteHooks;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.Iterator;
import java.util.List;

/** /vote and /voteparty. */
@EventBusSubscriber(modid = CodexVoteParty.MOD_ID)
public final class VoteCommands {

    private VoteCommands() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent e) {
        CommandDispatcher<CommandSourceStack> d = e.getDispatcher();
        if (Features.on(Features.Switch.VOTE_COMMAND)) {
            d.register(Commands.literal("vote").requires(s -> Perm.has(s, Perm.VOTE)).executes(c -> vote(c.getSource())));
        }
        d.register(Commands.literal("voteparty")
                .requires(s -> Perm.has(s, Perm.STATUS))
                .executes(c -> status(c.getSource()))
                .then(Commands.literal("claim").requires(s -> Perm.has(s, Perm.CLAIM)).executes(c -> claim(c.getSource().getPlayerOrException())))
                .then(Commands.literal("join").requires(s -> Perm.has(s, Perm.JOIN)).executes(c -> {
                    PartyManager.join(c.getSource().getPlayerOrException());
                    return 1;
                }))
                .then(Commands.literal("pick").then(Commands.argument("style", StringArgumentType.word())
                        .executes(c -> {
                            Style s = Style.byId(StringArgumentType.getString(c, "style"));
                            return s != null && PartyManager.castPick(c.getSource().getPlayerOrException(), s) ? 1 : 0;
                        })))
                .then(Commands.literal("start").requires(s -> Perm.has(s, Perm.START))
                        .executes(c -> startMenu(c.getSource()))
                        .then(Commands.argument("style", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(startOptions(), b))
                                .executes(c -> start(c.getSource(), StringArgumentType.getString(c, "style")))))
                .then(Commands.literal("add").requires(s -> Perm.has(s, Perm.ADD))
                        .then(Commands.argument("amount", IntegerArgumentType.integer(1, 10000))
                                .executes(c -> setMeter(c.getSource(), PartyData.get().meter + IntegerArgumentType.getInteger(c, "amount")))))
                .then(Commands.literal("set").requires(s -> Perm.has(s, Perm.SET))
                        .then(Commands.argument("amount", IntegerArgumentType.integer(0, 10000))
                                .executes(c -> setMeter(c.getSource(), IntegerArgumentType.getInteger(c, "amount")))))
                .then(Commands.literal("setspot").requires(s -> Perm.has(s, Perm.SETSPOT))
                        .then(Commands.argument("style", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(
                                        java.util.stream.Stream.concat(Style.enabledStyles().stream().filter(st -> st.needsSpot).map(Style::id),
                                                java.util.stream.Stream.of(BossRun.KNOCKOUT_SPOT, PartyManager.HUB_SPOT)), b))
                                .executes(c -> setSpot(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "style")))))
                .then(Commands.literal("sethologram").requires(s -> Perm.has(s, Perm.SETHOLOGRAM))
                        .then(Commands.literal(TopVoters.TOP).executes(c -> setHologram(c.getSource().getPlayerOrException(), TopVoters.TOP)))
                        .then(Commands.literal(TopVoters.METER).executes(c -> setHologram(c.getSource().getPlayerOrException(), TopVoters.METER))))
                .then(Commands.literal("fakevote").requires(s -> Perm.has(s, Perm.FAKEVOTE))
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(c.getSource().getOnlinePlayerNames(), b))
                                .executes(c -> fakeVote(c, "fakevote"))
                                .then(Commands.argument("site", StringArgumentType.greedyString()).executes(c -> fakeVote(c, StringArgumentType.getString(c, "site"))))))
                .then(Commands.literal("setup").requires(s -> Perm.has(s, Perm.SETUP))
                        .executes(c -> setupPick(c.getSource().getPlayerOrException()))
                        .then(Commands.argument("pool", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(Rewards.poolIds(), b))
                                .executes(c -> setupOpen(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "pool")))))
                // Hold any item (your own custom ones included) and copy it exactly into a reward pool
                .then(Commands.literal("additem").requires(s -> Perm.has(s, Perm.SETUP))
                        .then(Commands.argument("pool", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(Rewards.poolIds(), b))
                                .executes(c -> addItem(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "pool"), "common"))
                                .then(Commands.argument("rarity", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(Configs.settings().rarities.keySet(), b))
                                        .executes(c -> addItem(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "pool"),
                                                StringArgumentType.getString(c, "rarity"))))))
                .then(Commands.literal("top").requires(s -> Perm.has(s, Perm.TOP)).executes(c -> top(c.getSource())))
                // A reason is required for every stop; it's shown to everyone and kept in the history
                .then(Commands.literal("stop").requires(s -> Perm.has(s, Perm.STOP))
                        .executes(c -> needReason(c.getSource()))
                        .then(Commands.literal("rewards").executes(c -> needReason(c.getSource()))
                                .then(reason().executes(c -> stop(c.getSource(), true, reason(c)))))
                        .then(Commands.literal("norewards").executes(c -> needReason(c.getSource()))
                                .then(reason().executes(c -> stop(c.getSource(), false, reason(c)))))
                        .then(reason().executes(c -> stop(c.getSource(), true, reason(c)))))
                .then(Commands.literal("switch").requires(s -> Perm.has(s, Perm.START))
                        .then(Commands.argument("style", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(readyIds(), b))
                                .executes(c -> switchStyle(c.getSource(), StringArgumentType.getString(c, "style")))))
                .then(Commands.literal("countdown").requires(s -> Perm.has(s, Perm.START))
                        .then(Commands.argument("seconds", IntegerArgumentType.integer(0, 3600))
                                .executes(c -> countdown(c.getSource(), IntegerArgumentType.getInteger(c, "seconds")))))
                // Pause needs a reason too: it puts any running party on hold
                .then(Commands.literal("pause").requires(s -> Perm.has(s, Perm.PAUSE)).executes(c -> needReason(c.getSource()))
                        .then(reason().executes(c -> pause(c.getSource(), true, reason(c)))))
                .then(Commands.literal("resume").requires(s -> Perm.has(s, Perm.PAUSE)).executes(c -> pause(c.getSource(), false, null)))
                .then(Commands.literal("queue").requires(s -> Perm.has(s, Perm.QUEUE))
                        .executes(c -> queue(c.getSource()))
                        .then(Commands.literal("clear").executes(c -> clearQueue(c.getSource(), null))
                                .then(reason().executes(c -> clearQueue(c.getSource(), reason(c))))))
                .then(Commands.literal("history").requires(s -> Perm.has(s, Perm.HISTORY))
                        .executes(c -> history(c.getSource(), null))
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(c.getSource().getOnlinePlayerNames(), b))
                                .executes(c -> history(c.getSource(), StringArgumentType.getString(c, "player")))))
                .then(Commands.literal("cleanup").requires(s -> Perm.has(s, Perm.CLEANUP)).executes(c -> needReason(c.getSource()))
                        .then(reason().executes(c -> cleanup(c.getSource(), reason(c)))))
                .then(Commands.literal("removespot").requires(s -> Perm.has(s, Perm.SETSPOT))
                        .then(Commands.argument("style", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(PartyData.get().spots.keySet(), b))
                                .executes(c -> removeSpot(c.getSource(), StringArgumentType.getString(c, "style")))))
                .then(Commands.literal("removehologram").requires(s -> Perm.has(s, Perm.SETHOLOGRAM))
                        .then(Commands.literal(TopVoters.TOP).executes(c -> removeHologram(c.getSource(), TopVoters.TOP)))
                        .then(Commands.literal(TopVoters.METER).executes(c -> removeHologram(c.getSource(), TopVoters.METER))))
                .then(Commands.literal("reload").requires(s -> Perm.has(s, Perm.RELOAD)).executes(c -> reload(c.getSource()))));
    }

    private static List<String> readyIds() {
        List<String> out = new java.util.ArrayList<>();
        for (Style s : Style.values()) if (PartyManager.readyForStaff(s)) out.add(s.id());
        return out;
    }

    /** This month's top voters in chat. */
    private static int top(CommandSourceStack src) {
        List<java.util.Map.Entry<String, Integer>> top = TopVoters.ranked();
        src.sendSystemMessage(Msg.prefixed("top_chat_header"));
        if (top.isEmpty()) {
            src.sendSystemMessage(Msg.plain(Configs.message("top_empty")));
            return 0;
        }
        for (int i = 0; i < Math.min(Configs.settings().topSize, top.size()); i++) {
            String key = top.get(i).getKey();
            src.sendSystemMessage(Msg.plain(Msg.raw("top_line", "place", i + 1, "player",
                    PartyData.get().names.getOrDefault(key, key), "votes", top.get(i).getValue())));
        }
        return 1;
    }

    /** An optional reason typed after a staff command; it's shown to everyone and kept in the history. */
    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String> reason() {
        return Commands.argument("reason", StringArgumentType.greedyString());
    }

    private static String reason(CommandContext<CommandSourceStack> c) {
        return StringArgumentType.getString(c, "reason");
    }

    /** Stop and cleanup without a reason: tell staff how to give one. */
    private static int needReason(CommandSourceStack src) {
        Msg.send(src, "admin_need_reason");
        return 0;
    }

    private static int stop(CommandSourceStack src, boolean rewards, String reason) {
        if (!PartyManager.stop(src.getServer(), rewards, false, reason, "staff")) {
            Msg.send(src, "admin_nothing_running");
            return 0;
        }
        Msg.send(src, rewards ? "admin_stopped" : "admin_stopped_norewards");
        return 1;
    }

    private static int switchStyle(CommandSourceStack src, String styleId) {
        Style s = Style.byId(styleId);
        if (s == null || !s.enabled()) {
            Msg.send(src, "admin_no_style");
            return 0;
        }
        if (!PartyManager.readyForStaff(s)) {
            Msg.send(src, "admin_no_spot", "style", Msg.styleName(s), "id", s.id());
            return 0;
        }
        if (!PartyManager.switchStyle(src.getServer(), s)) {
            Msg.send(src, "admin_not_countdown");
            return 0;
        }
        return 1;
    }

    private static int countdown(CommandSourceStack src, int seconds) {
        if (!PartyManager.setCountdown(seconds)) {
            Msg.send(src, "admin_not_countdown");
            return 0;
        }
        Msg.send(src, "admin_countdown_set", "seconds", seconds);
        return 1;
    }

    private static int pause(CommandSourceStack src, boolean paused, String reason) {
        boolean hasReason = reason != null && !reason.isBlank();
        if (paused) {
            PartyManager.pause(src.getServer(), reason);
        } else {
            PartyManager.resume();
            Msg.broadcast(src.getServer(), "parties_resumed");
        }
        com.tac5studios.codexvoteparty.data.History.log("parties " + (paused ? "paused" : "resumed") + " by " + src.getTextName()
                + (hasReason ? ", reason: " + reason.trim() : ""));
        Msg.send(src, paused ? "admin_paused" : "admin_resumed");
        return 1;
    }

    private static int queue(CommandSourceStack src) {
        List<String> names = PartyManager.queueNames();
        Msg.send(src, "admin_queue_header", "count", names.size());
        for (int i = 0; i < names.size(); i++) src.sendSystemMessage(Msg.text("admin_queue_line", "n", i + 1, "party", names.get(i)));
        return names.size();
    }

    private static int clearQueue(CommandSourceStack src, String reason) {
        int n = PartyManager.clearQueue();
        boolean hasReason = reason != null && !reason.isBlank();
        if (n > 0) {
            Msg.broadcast(src.getServer(), hasReason ? "parties_queue_cleared_reason" : "parties_queue_cleared", "reason", hasReason ? reason.trim() : "");
            com.tac5studios.codexvoteparty.data.History.log(n + " waiting party(s) cleared by " + src.getTextName() + (hasReason ? ", reason: " + reason.trim() : ""));
        }
        Msg.send(src, "admin_queue_cleared", "count", n);
        return 1;
    }

    /** The last 10 history lines, or the last 10 that name a player. */
    private static int history(CommandSourceStack src, String player) {
        List<String> lines = com.tac5studios.codexvoteparty.data.History.last(10, player);
        if (lines.isEmpty()) {
            Msg.send(src, "admin_history_none");
            return 0;
        }
        Msg.send(src, "admin_history_header", "count", lines.size());
        for (String l : lines) src.sendSystemMessage(Component.literal(l).withStyle(net.minecraft.ChatFormatting.GRAY));
        return lines.size();
    }

    private static int cleanup(CommandSourceStack src, String reason) {
        Msg.send(src, "admin_cleanup", "count", PartyManager.cleanup(src.getServer(), reason));
        return 1;
    }

    private static int removeSpot(CommandSourceStack src, String styleId) {
        if (styleId.equalsIgnoreCase(BossRun.KNOCKOUT_SPOT)) {
            boolean had = PartyData.get().spots.remove(BossRun.KNOCKOUT_SPOT) != null;
            PartyData.dirty();
            Msg.send(src, had ? "admin_spot_removed" : "admin_no_spot_set", "style", "Knockout");
            return had ? 1 : 0;
        }
        if (styleId.equalsIgnoreCase(PartyManager.HUB_SPOT)) {
            boolean had = PartyData.get().spots.remove(PartyManager.HUB_SPOT) != null;
            PartyData.dirty();
            Msg.send(src, had ? "admin_spot_removed" : "admin_no_spot_set", "style", "Hub");
            return had ? 1 : 0;
        }
        Style s = Style.byId(styleId);
        PartyData d = PartyData.get();
        PartyData.Spot old = s == null ? null : d.spots.get(s.id());
        if (old == null) {
            Msg.send(src, "admin_no_spot_set", "style", s == null ? styleId : Msg.styleName(s));
            return 0;
        }
        if (s == Style.VAULT) {
            ServerLevel ol = PartyUtil.spotLevel(src.getServer(), old);
            if (ol != null) {
                    com.tac5studios.codexvoteparty.party.VaultFx.removeHologram(ol, old);
                    VaultBlock.remove(ol, old);
                }
        }
        d.spots.remove(s.id());
        PartyData.dirty();
        Msg.send(src, "admin_spot_removed", "style", Msg.styleName(s));
        return 1;
    }

    private static int removeHologram(CommandSourceStack src, String which) {
        if (!PartyData.get().holograms.containsKey(which)) {
            Msg.send(src, "admin_no_hologram", "which", which);
            return 0;
        }
        TopVoters.remove(src.getServer(), which);
        PartyData.get().holograms.remove(which);
        PartyData.dirty();
        Msg.send(src, "admin_hologram_removed", "which", which);
        return 1;
    }

    private static int vote(CommandSourceStack src) {
        List<Configs.Site> sites = Configs.sites();
        if (sites.isEmpty()) {
            Msg.send(src, "vote_no_sites");
            return 0;
        }
        src.sendSystemMessage(Msg.prefixed("vote_header"));
        for (Configs.Site s : sites) {
            MutableComponent line = Msg.text("vote_site", "name", s.name(), "url", s.url());
            if (!s.url().isBlank()) line = V.C.openUrl(line, s.url(), Msg.text("vote_site_hover", "name", s.name(), "url", s.url()));
            src.sendSystemMessage(line);
        }
        return sites.size();
    }

    private static int status(CommandSourceStack src) {
        int goal = Configs.settings().goal;
        Msg.send(src, "meter_status", "count", Math.min(PartyData.get().meter, goal), "goal", goal);
        if (Perm.has(src, Perm.START)) src.sendSystemMessage(Msg.plain("&8State: " + PartyManager.stateName()));
        return 1;
    }

    /** Hands out waiting rewards until the inventory is full. */
    public static int claim(ServerPlayer p) {
        List<PartyData.Pending> list = PartyData.get().claims.get(p.getUUID().toString());
        if (list == null || list.isEmpty()) {
            Msg.send(p, "claim_none");
            return 0;
        }
        MinecraftServer server = com.tac5studios.codexvoteparty.CodexVoteParty.server();
        int given = 0;
        Iterator<PartyData.Pending> it = list.iterator();
        while (it.hasNext()) {
            PartyData.Pending pending = it.next();
            if (pending.command != null) {
                Rewards.runCommand(server, pending.command, p.getName().getString(), p.getUUID());
                it.remove();
                given++;
                continue;
            }
            ItemStack stack = V.C.loadItem(server, pending.item);
            if (stack.isEmpty()) {
                it.remove();
                continue;
            }
            ItemStack copy = stack.copy();
            p.getInventory().add(copy);
            if (copy.isEmpty()) {
                it.remove();
                given++;
            } else {
                if (copy.getCount() != stack.getCount()) {
                    pending.item = V.C.saveItem(server, copy);
                    given++;
                }
                break;
            }
        }
        if (list.isEmpty()) PartyData.get().claims.remove(p.getUUID().toString());
        PartyData.dirty();
        if (given > 0) com.tac5studios.codexvoteparty.data.History.log("claim " + p.getName().getString() + " took " + given + " reward(s)");
        Msg.send(p, "claim_got", "count", given);
        if (!list.isEmpty()) Msg.send(p, "claim_still", "count", list.size());
        return given;
    }

    /** Everything /voteparty start can take: each style that can run right now, plus auto, random and vote. */
    private static List<String> startOptions() {
        List<String> out = new java.util.ArrayList<>();
        for (Style s : Style.values()) if (PartyManager.readyForStaff(s)) out.add(s.id());
        out.addAll(PartyManager.START_MODES);
        return out;
    }

    /** /voteparty start with nothing after it: players get a clickable list, the console starts one by the pick mode. */
    private static int startMenu(CommandSourceStack src) {
        ServerPlayer p = src.getPlayer();
        if (p == null) return start(src, "auto");
        if (PartyManager.busy()) {
            Msg.send(src, "admin_busy");
            return 0;
        }
        MutableComponent line = Msg.prefixed("admin_start_pick");
        for (Style s : Style.values()) {
            if (!PartyManager.readyForStaff(s)) continue;
            line.append(Component.literal(" ")).append(V.C.runCommand(Msg.text("admin_start_choice", "style", Msg.styleName(s)),
                    "/voteparty start " + s.id(), Msg.text("admin_start_choice_hover", "style", Msg.styleName(s))));
        }
        for (String how : PartyManager.START_MODES) {
            line.append(Component.literal(" ")).append(V.C.runCommand(Msg.text("admin_start_" + how),
                    "/voteparty start " + how, Msg.text("admin_start_" + how + "_hover")));
        }
        p.sendSystemMessage(line);
        return 1;
    }

    private static int start(CommandSourceStack src, String styleId) {
        String how = styleId == null ? "auto" : styleId.toLowerCase(java.util.Locale.ROOT);
        if (PartyManager.START_MODES.contains(how)) {
            if (!PartyManager.forceStart(null, how)) {
                Msg.send(src, "admin_busy");
                return 0;
            }
            Msg.send(src, "admin_started_pick", "how", Msg.text("admin_start_" + how).getString());
            return 1;
        }
        Style s = null;
        if (styleId != null) {
            s = Style.byId(styleId);
            if (s == null || !s.enabled()) {
                Msg.send(src, "admin_no_style");
                return 0;
            }
            if (!PartyManager.readyForStaff(s)) {
                Msg.send(src, "admin_no_spot", "style", Msg.styleName(s), "id", s.id());
                return 0;
            }
        }
        if (!PartyManager.forceStart(s, "auto")) {
            Msg.send(src, "admin_busy");
            return 0;
        }
        Msg.send(src, "admin_started", "style", s == null ? "?" : Msg.styleName(s));
        return 1;
    }

    private static int setMeter(CommandSourceStack src, int value) {
        PartyData.get().meter = Math.max(0, value);
        PartyData.dirty();
        PartyManager.onMeterChanged(src.getServer());
        int goal = Configs.settings().goal;
        Msg.send(src, "admin_meter_set", "count", PartyData.get().meter, "goal", goal);
        return 1;
    }

    private static int setSpot(ServerPlayer p, String styleId) {
        if (styleId.equalsIgnoreCase(BossRun.KNOCKOUT_SPOT)) {
            // Where knocked out Boss fighters go to get their hearts back
            PartyData.get().spots.put(BossRun.KNOCKOUT_SPOT, new PartyData.Spot(V.C.dimensionId(V.C.level(p)), p.getX(), p.getY(), p.getZ(), p.getYRot(), p.getXRot()));
            PartyData.dirty();
            Msg.send(p, "admin_spot_set", "style", "Knockout");
            return 1;
        }
        if (styleId.equalsIgnoreCase(PartyManager.HUB_SPOT)) {
            // Central hub: where Join sends players for every style, and the spot for styles with none of their own
            PartyData.get().spots.put(PartyManager.HUB_SPOT, new PartyData.Spot(V.C.dimensionId(V.C.level(p)), p.getX(), p.getY(), p.getZ(), p.getYRot(), p.getXRot()));
            PartyData.dirty();
            Msg.send(p, "admin_hub_set");
            return 1;
        }
        Style s = Style.byId(styleId);
        if (s == null || !s.needsSpot) {
            Msg.send(p, "admin_no_style");
            return 0;
        }
        PartyData d = PartyData.get();
        PartyData.Spot old = d.spots.get(s.id());
        PartyData.Spot spot = new PartyData.Spot(V.C.dimensionId(V.C.level(p)), p.getX(), p.getY(), p.getZ(), p.getYRot(), p.getXRot());
        if (s == Style.VAULT) {
            if (old != null) {
                ServerLevel ol = PartyUtil.spotLevel(com.tac5studios.codexvoteparty.CodexVoteParty.server(), old);
                if (ol != null) {
                    com.tac5studios.codexvoteparty.party.VaultFx.removeHologram(ol, old);
                    VaultBlock.remove(ol, old);
                }
            }
            VaultBlock.place(V.C.level(p), spot);
            com.tac5studios.codexvoteparty.party.VaultFx.hologram(V.C.level(p), spot);
            // Stand next to the Vault, not inside it
            p.teleportTo(p.getX() + 1, p.getY(), p.getZ());
        }
        d.spots.put(s.id(), spot);
        PartyData.dirty();
        Msg.send(p, "admin_spot_set", "style", Msg.styleName(s));
        return 1;
    }

    private static int setHologram(ServerPlayer p, String which) {
        TopVoters.remove(com.tac5studios.codexvoteparty.CodexVoteParty.server(), which);
        PartyData.get().holograms.put(which, new PartyData.Spot(V.C.dimensionId(V.C.level(p)), p.getX(), p.getY() + 1.5, p.getZ(), 0, 0));
        PartyData.dirty();
        Msg.send(p, "admin_hologram_set", "which", which);
        return 1;
    }

    private static int fakeVote(CommandContext<CommandSourceStack> c, String site) {
        String player = StringArgumentType.getString(c, "player");
        if (com.tac5studios.codexvoteparty.vote.KnownPlayers.find(c.getSource().getServer(), player) == null) {
            Msg.send(c.getSource(), "admin_fake_vote_unknown", "player", player);
            return 0;
        }
        VoteHooks.submit(player, site);
        Msg.send(c.getSource(), "admin_fake_vote", "player", player);
        return 1;
    }

    private static int setupPick(ServerPlayer p) {
        if (RewardDetector.found().isEmpty()) {
            Msg.send(p, "setup_none");
            return 0;
        }
        PartyData.get().setupSeen = true;
        PartyData.dirty();
        MutableComponent line = Msg.prefixed("setup_pick_pool");
        for (String pool : Configs.DEFAULT_POOLS) {
            line.append(Component.literal(" ")).append(V.C.runCommand(Msg.text("setup_pool", "pool", pool),
                    "/voteparty setup " + pool, Msg.plain(pool)));
        }
        p.sendSystemMessage(line);
        return 1;
    }

    private static int addItem(ServerPlayer p, String pool, String rarity) {
        pool = pool.toLowerCase(java.util.Locale.ROOT);
        rarity = rarity.toLowerCase(java.util.Locale.ROOT);
        if (!pool.matches("[a-z0-9_]+")) return 0;
        ItemStack held = p.getMainHandItem();
        if (held.isEmpty()) {
            Msg.send(p, "admin_additem_empty");
            return 0;
        }
        if (!Configs.settings().rarities.containsKey(rarity)) {
            Msg.send(p, "admin_additem_rarity", "rarity", rarity);
            return 0;
        }
        if (!Rewards.addStack(com.tac5studios.codexvoteparty.CodexVoteParty.server(), pool, held, rarity)) {
            Msg.send(p, "admin_additem_failed", "pool", pool);
            return 0;
        }
        Msg.send(p, "admin_additem_done", "item", held.getHoverName().getString(), "count", held.getCount(), "pool", pool, "rarity", rarity);
        return 1;
    }

    private static int setupOpen(ServerPlayer p, String pool) {
        if (!pool.matches("[a-z0-9_]+")) return 0;
        PartyData.get().setupSeen = true;
        PartyData.dirty();
        SetupMenu.open(p, pool);
        return 1;
    }

    private static int reload(CommandSourceStack src) {
        Configs.loadAll();
        com.tac5studios.codexvoteparty.reward.PresentDispense.register();
        RewardDetector.scan();
        PartyData.Spot vault = PartyData.get().spots.get(Style.VAULT.id());
        if (vault != null) {
            ServerLevel vl = PartyUtil.spotLevel(src.getServer(), vault);
            if (vl != null) com.tac5studios.codexvoteparty.party.VaultFx.hologram(vl, vault);
        }
        PartyManager.refresh(src.getServer());
        Msg.send(src, "admin_reloaded");
        return 1;
    }
}
