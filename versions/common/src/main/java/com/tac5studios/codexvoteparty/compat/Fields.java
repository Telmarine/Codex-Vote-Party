package com.tac5studios.codexvoteparty.compat;

import com.tac5studios.codexvoteparty.CodexVoteParty;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.monster.Creeper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Private setters reached by name. These names stay the same from 1.21.3 through 26.x, while the save-data
 * route around them changed several times.
 */
public final class Fields {

    private static Field powered;
    private static Method setText, setBillboard, setLineWidth;

    private Fields() {}

    @SuppressWarnings("unchecked")
    public static void powerCreeper(Creeper creeper) {
        try {
            if (powered == null) {
                powered = Creeper.class.getDeclaredField("DATA_IS_POWERED");
                powered.setAccessible(true);
            }
            creeper.getEntityData().set((EntityDataAccessor<Boolean>) powered.get(null), true);
        } catch (ReflectiveOperationException e) {
            CodexVoteParty.LOGGER.warn("[VoteParty] Couldn't charge the boss creeper: {}", e.toString());
        }
    }

    public static void setDisplayText(Display.TextDisplay display, Component text) {
        try {
            if (setText == null) {
                setText = Display.TextDisplay.class.getDeclaredMethod("setText", Component.class);
                setText.setAccessible(true);
                setLineWidth = Display.TextDisplay.class.getDeclaredMethod("setLineWidth", int.class);
                setLineWidth.setAccessible(true);
                setBillboard = Display.class.getDeclaredMethod("setBillboardConstraints", Display.BillboardConstraints.class);
                setBillboard.setAccessible(true);
            }
            setText.invoke(display, text);
            setLineWidth.invoke(display, 400);
            setBillboard.invoke(display, Display.BillboardConstraints.CENTER);
        } catch (ReflectiveOperationException e) {
            CodexVoteParty.LOGGER.warn("[VoteParty] Couldn't set hologram text: {}", e.toString());
        }
    }
}
