package com.tac5studios.codexvoteparty.party;

import com.tac5studios.codexvoteparty.data.PartyData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;

/** The party Vault: a vanilla Vault block placed where staff set the vault spot. */
public final class VaultBlock {

    private VaultBlock() {}

    public static BlockPos pos(PartyData.Spot spot) {
        return PartyUtil.spotBlock(spot);
    }

    /** Puts the Vault block at the spot (replacing what's there) and returns where it went. */
    public static BlockPos place(ServerLevel level, PartyData.Spot spot) {
        BlockPos pos = pos(spot);
        level.setBlockAndUpdate(pos, Blocks.VAULT.defaultBlockState());
        return pos;
    }

    /** Removes the old Vault block when the spot moves. */
    public static void remove(ServerLevel level, PartyData.Spot spot) {
        BlockPos pos = pos(spot);
        if (level.getBlockState(pos).is(Blocks.VAULT)) level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
    }
}
