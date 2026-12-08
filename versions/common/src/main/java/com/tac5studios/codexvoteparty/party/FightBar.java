package com.tac5studios.codexvoteparty.party;

import com.tac5studios.codexvoteparty.compat.V;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/** A health bar at the top of the screen for a Piñata or Boss fight, shown to players near the fight. */
public final class FightBar {

    private final ServerBossEvent bar;
    private final double rangeSq;

    public FightBar(String color, BossEvent.BossBarColor fallback, int range) {
        bar = new ServerBossEvent(Component.empty(), parse(color, fallback), BossEvent.BossBarOverlay.PROGRESS);
        double r = Math.max(8, range);
        rangeSq = r * r;
    }

    private static BossEvent.BossBarColor parse(String color, BossEvent.BossBarColor fallback) {
        try {
            return BossEvent.BossBarColor.valueOf(color.trim().toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            return fallback;
        }
    }

    /** New name and fill (0 to 1), and adds or drops players as they come into range or leave it. */
    @SuppressWarnings("resource")
    public void update(MinecraftServer server, ServerLevel level, Vec3 center, Component name, float progress) {
        bar.setName(name);
        bar.setProgress(Math.max(0f, Math.min(1f, progress)));
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            boolean in = V.C.level(p) == level && p.position().distanceToSqr(center) <= rangeSq;
            boolean shown = bar.getPlayers().contains(p);
            if (in && !shown) bar.addPlayer(p);
            else if (!in && shown) bar.removePlayer(p);
        }
    }

    public boolean shows(ServerPlayer p) {
        return bar.getPlayers().contains(p);
    }

    public void remove() {
        bar.removeAllPlayers();
    }
}
