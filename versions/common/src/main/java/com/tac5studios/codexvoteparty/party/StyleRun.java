package com.tac5studios.codexvoteparty.party;

import net.minecraft.server.MinecraftServer;

/** One running party style. */
public interface StyleRun {

    /** Starts the style. Players online right now are the ones who get rewards. */
    void start(MinecraftServer server);

    /** Called every tick; true once the style is finished. */
    boolean tick(MinecraftServer server);

    /** Ends the style early (server stopping, or a forced end): removes anything it spawned. */
    void stop(MinecraftServer server);

    /** Staff ended the party early. With rewards on, players get what they earned so far; then it stops. */
    default void end(MinecraftServer server, boolean rewards) {
        stop(server);
    }
}
