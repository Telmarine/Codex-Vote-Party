package com.tac5studios.codexvoteparty.party;

import com.tac5studios.codexvoteparty.compat.V;
import com.tac5studios.codexvoteparty.config.Configs;
import com.tac5studios.codexvoteparty.data.PartyData;
import com.tac5studios.codexvoteparty.util.Perm;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Small helpers shared by the styles. */
public final class PartyUtil {

    private PartyUtil() {}

    /** Everyone online when the party runs (spectators included; they're still online). */
    public static List<ServerPlayer> eligible(MinecraftServer server) {
        return new ArrayList<>(server.getPlayerList().getPlayers());
    }

    /** Extra rolls from the bonus_rolls permission, capped by max_bonus_rolls. */
    public static int bonus(ServerPlayer p) {
        return Math.min(Perm.bonusRolls(p), Configs.settings().maxBonusRolls);
    }

    public static ServerLevel spotLevel(MinecraftServer server, PartyData.Spot spot) {
        return spot == null ? null : V.C.level(server, spot.dim);
    }

    public static Vec3 spotPos(PartyData.Spot spot) {
        return new Vec3(spot.x, spot.y, spot.z);
    }

    public static BlockPos spotBlock(PartyData.Spot spot) {
        return BlockPos.containing(spot.x, spot.y, spot.z);
    }

    /** Players within range of a spot in its world. */
    public static List<ServerPlayer> near(ServerLevel level, Vec3 center, double range) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : level.players()) {
            if (p.position().distanceToSqr(center) <= range * range) out.add(p);
        }
        return out;
    }
}
