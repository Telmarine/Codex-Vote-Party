package com.tac5studios.codexvoteparty.hooks;

import com.tac5studios.codexvoteparty.CodexVoteParty;
import com.tac5studios.codexvoteparty.config.Configs;
import com.tac5studios.codexvoteparty.config.Features;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.math.BigInteger;
import java.util.Optional;
import java.util.UUID;

/**
 * Optional hooks into other mods. Every one is looked up by reflection, so none of these mods is needed to
 * build or run Vote Party, and a hook that fails just switches itself off.
 */
public final class Hooks {

    private Hooks() {}

    // ---------- coins (Elements: Vault) ----------

    private static boolean vaultBroken;

    public static void deposit(UUID player, long amount) {
        if (player == null || amount <= 0 || vaultBroken || !ModList.get().isLoaded("elements_vault")) return;
        try {
            Class<?> api = Class.forName("com.tac5studios.elementsvault.EconomyAPI");
            Optional<?> service = (Optional<?>) api.getMethod("get").invoke(null);
            if (service.isEmpty()) return;
            Object svc = service.get();
            Class<?> svcClass = Class.forName("com.tac5studios.elementsvault.EconomyService");
            Object currency = svcClass.getMethod("primaryCurrency").invoke(svc);
            Class<?> currencyClass = Class.forName("com.tac5studios.elementsvault.Currency");
            Class<?> moneyClass = Class.forName("com.tac5studios.elementsvault.Money");
            Constructor<?> money = moneyClass.getConstructor(currencyClass, BigInteger.class);
            Object m = money.newInstance(currency, BigInteger.valueOf(amount));
            Class<?> causeClass = Class.forName("com.tac5studios.elementsvault.Cause");
            Object cause = causeClass.getMethod("plugin", String.class).invoke(null, CodexVoteParty.MOD_ID);
            svcClass.getMethod("deposit", UUID.class, moneyClass, causeClass).invoke(svc, player, m, cause);
        } catch (Throwable t) {
            vaultBroken = true;
            CodexVoteParty.LOGGER.warn("[VoteParty] Coin rewards are off: couldn't reach Elements: Vault ({})", t.toString());
        }
    }

    // ---------- claims ----------

    private static boolean claimsBroken, opacBroken, ftbBroken;

    /** True when this block is inside a claim from any supported claim mod. */
    public static boolean isClaimed(ServerLevel level, BlockPos pos) {
        if (!Features.on(Features.Switch.CLAIMS_CHECK)) return false;
        ModList mods = ModList.get();
        if (!claimsBroken && mods.isLoaded("elements_claims")) {
            try {
                Class<?> api = Class.forName("com.tac5studios.elementsclaims.api.ClaimsAPI");
                if ((boolean) api.getMethod("isClaimed", Level.class, BlockPos.class).invoke(null, level, pos)) return true;
            } catch (Throwable t) {
                claimsBroken = true;
                CodexVoteParty.LOGGER.warn("[VoteParty] Elements: Claims hook off ({})", t.toString());
            }
        }
        if (!opacBroken && mods.isLoaded("openpartiesandclaims")) {
            try {
                Class<?> api = Class.forName("xaero.pac.common.server.api.OpenPACServerAPI");
                Object o = api.getMethod("get", MinecraftServer.class).invoke(null, level.getServer());
                Object mgr = api.getMethod("getServerClaimsManager").invoke(o);
                Class<?> mgrApi = Class.forName("xaero.pac.common.server.claims.api.IServerClaimsManagerAPI");
                Method get = mgrApi.getMethod("get", net.minecraft.resources.ResourceLocation.class, ChunkPos.class);
                if (get.invoke(mgr, level.dimension().location(), new ChunkPos(pos)) != null) return true;
            } catch (Throwable t) {
                opacBroken = true;
                CodexVoteParty.LOGGER.warn("[VoteParty] Open Parties and Claims hook off ({})", t.toString());
            }
        }
        if (!ftbBroken && mods.isLoaded("ftbchunks")) {
            try {
                Class<?> api = Class.forName("dev.ftb.mods.ftbchunks.api.FTBChunksAPI");
                Object inst = api.getMethod("api").invoke(null);
                Object mgr = Class.forName("dev.ftb.mods.ftbchunks.api.FTBChunksAPI$API").getMethod("getManager").invoke(inst);
                Class<?> cdp = Class.forName("dev.ftb.mods.ftblibrary.math.ChunkDimPos");
                Object key = cdp.getConstructor(Level.class, BlockPos.class).newInstance(level, pos);
                Method getChunk = Class.forName("dev.ftb.mods.ftbchunks.api.ClaimedChunkManager").getMethod("getChunk", cdp);
                if (getChunk.invoke(mgr, key) != null) return true;
            } catch (Throwable t) {
                ftbBroken = true;
                CodexVoteParty.LOGGER.warn("[VoteParty] FTB Chunks hook off ({})", t.toString());
            }
        }
        return false;
    }

    /** A spot is fine to spawn things at when it isn't claimed, or when the party spot itself sits in a claim (an admin spawn claim). */
    public static boolean canSpawnAt(ServerLevel level, BlockPos pos, boolean spotClaimed) {
        return spotClaimed || !isClaimed(level, pos);
    }

    // ---------- fireworks ----------

    public static void fireworks(MinecraftServer server) {
        String show = Configs.settings().fireworksShow;
        if (show == null || show.isBlank() || !Features.on(Features.Switch.FIREWORKS) || !ModList.get().isLoaded("codex_fireworks")) return;
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), "fireworks show start " + show.trim());
    }
}
