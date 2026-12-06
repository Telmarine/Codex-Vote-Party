package com.tac5studios.codexvoteparty.party;

import com.tac5studios.codexvoteparty.config.Features;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The party styles. Each has its own switch, style file and reward pool. */
public enum Style {
    GIFT(Features.Switch.GIFT, false),
    DROP(Features.Switch.DROP, false),
    PINATA(Features.Switch.PINATA, true),
    VAULT(Features.Switch.VAULT, true),
    BUFF(Features.Switch.BUFF, false),
    BOSS(Features.Switch.BOSS, true),
    RAFFLE(Features.Switch.RAFFLE, false);

    public final Features.Switch feature;
    /** Runs at a party spot that players teleport to. */
    public final boolean needsSpot;

    Style(Features.Switch feature, boolean needsSpot) {
        this.feature = feature;
        this.needsSpot = needsSpot;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public boolean enabled() {
        return Features.on(feature);
    }

    public static Style byId(String id) {
        if (id == null) return null;
        for (Style s : values()) if (s.id().equalsIgnoreCase(id.trim())) return s;
        return null;
    }

    public static List<Style> enabledStyles() {
        List<Style> out = new ArrayList<>();
        for (Style s : values()) if (s.enabled()) out.add(s);
        return out;
    }

    public static List<String> ids() {
        List<String> out = new ArrayList<>();
        for (Style s : values()) out.add(s.id());
        return out;
    }
}
