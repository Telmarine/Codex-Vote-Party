package com.tac5studios.codexvoteparty.party;

import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Dropped party loot that only its owner can see and pick up. The item is a normal entity on the server; every
 * other player is told to forget it the moment it would be shown to them, so nothing is needed on the client.
 */
public final class OwnedItems {

    public static final String TAG = "codex_vote_party_loot";
    private static final String OWNER_TAG = "codex_vote_party_owner:";
    private static final Map<Integer, UUID> OWNERS = new ConcurrentHashMap<>();
    /** Forget packets waiting for the next tick: some versions send the spawn packet after the tracking event. */
    private static final java.util.List<Object[]> PENDING = new java.util.ArrayList<>();

    private OwnedItems() {}

    public static ItemEntity spawn(ServerLevel level, Vec3 pos, ItemStack stack, UUID owner, Vec3 motion) {
        ItemEntity e = new ItemEntity(level, pos.x, pos.y, pos.z, stack.copy());
        e.setTarget(owner);
        e.setDeltaMovement(motion);
        e.setPickUpDelay(10);
        e.addTag(TAG);
        e.addTag(OWNER_TAG + owner);
        OWNERS.put(e.getId(), owner);
        level.addFreshEntity(e);
        return e;
    }

    /** Called when a player starts seeing an entity. */
    public static void onStartTracking(ServerPlayer viewer, int entityId) {
        UUID owner = OWNERS.get(entityId);
        if (owner != null && !owner.equals(viewer.getUUID())) {
            viewer.connection.send(new ClientboundRemoveEntitiesPacket(entityId));
            PENDING.add(new Object[] {viewer, entityId});
        }
    }

    /** Sends the forget packet once more a tick later, after the spawn packet has surely gone out. */
    public static void tick() {
        if (PENDING.isEmpty()) return;
        for (Object[] p : PENDING) {
            ServerPlayer viewer = (ServerPlayer) p[0];
            if (!viewer.hasDisconnected()) viewer.connection.send(new ClientboundRemoveEntitiesPacket((int) p[1]));
        }
        PENDING.clear();
    }

    /** Loot loaded back from disk (chunk reload or restart) gets a new entity id; register it again. */
    public static void onJoin(ItemEntity e) {
        for (String t : e.getTags()) {
            if (!t.startsWith(OWNER_TAG)) continue;
            try {
                OWNERS.put(e.getId(), UUID.fromString(t.substring(OWNER_TAG.length())));
            } catch (IllegalArgumentException ignored) {
            }
            return;
        }
    }

    public static void forget(int entityId) {
        OWNERS.remove(entityId);
    }

    public static boolean isOwned(int entityId) {
        return OWNERS.containsKey(entityId);
    }
}
