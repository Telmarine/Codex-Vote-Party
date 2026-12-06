package com.tac5studios.codexvoteparty.util;

import com.tac5studios.codexvoteparty.config.Configs;
import com.tac5studios.codexvoteparty.party.Style;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.commands.CommandSourceStack;

/** Message text from messages.toml, with & color codes and {placeholders}. */
public final class Msg {

    private Msg() {}

    /** & codes to section signs (only real codes, so a lone & stays). */
    public static String color(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '&' && i + 1 < s.length() && "0123456789abcdefklmnorABCDEFKLMNOR".indexOf(s.charAt(i + 1)) >= 0) {
                b.append('§');
            } else {
                b.append(c);
            }
        }
        return b.toString();
    }

    /** The message with placeholders filled, as pairs: "player", name, "count", 3 ... */
    public static String raw(String key, Object... pairs) {
        String s = Configs.message(key);
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            s = s.replace("{" + pairs[i] + "}", String.valueOf(pairs[i + 1]));
        }
        return s;
    }

    public static MutableComponent text(String key, Object... pairs) {
        return Component.literal(color(raw(key, pairs)));
    }

    public static MutableComponent plain(String s) {
        return Component.literal(color(s));
    }

    public static MutableComponent prefixed(String key, Object... pairs) {
        return Component.literal(color(Configs.message("prefix") + raw(key, pairs)));
    }

    public static String styleName(Style s) {
        return Configs.message("style_" + s.id());
    }

    public static void send(ServerPlayer p, String key, Object... pairs) {
        p.sendSystemMessage(prefixed(key, pairs));
    }

    public static void send(CommandSourceStack src, String key, Object... pairs) {
        src.sendSystemMessage(prefixed(key, pairs));
    }

    public static void broadcast(MinecraftServer server, Component c) {
        server.getPlayerList().broadcastSystemMessage(c, false);
    }

    /** Shows a title and subtitle on everyone's screen. Either line left empty in messages.toml is skipped. */
    public static void title(MinecraftServer server, String titleKey, String subtitleKey, Object... pairs) {
        boolean hasTitle = !Configs.message(titleKey).isBlank(), hasSub = !Configs.message(subtitleKey).isBlank();
        if (!hasTitle && !hasSub) return;
        net.minecraft.network.chat.Component title = hasTitle ? text(titleKey, pairs) : net.minecraft.network.chat.Component.empty();
        for (net.minecraft.server.level.ServerPlayer p : server.getPlayerList().getPlayers()) {
            p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket(10, 70, 20));
            if (hasSub) p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket(text(subtitleKey, pairs)));
            p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket(title));
        }
    }

    /** Sends a message from messages.toml to everyone online. A message left empty there isn't sent. */
    public static void broadcast(MinecraftServer server, String key, Object... pairs) {
        if (Configs.message(key).isBlank()) return;
        broadcast(server, prefixed(key, pairs));
    }
}
