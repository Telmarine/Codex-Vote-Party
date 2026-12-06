package com.tac5studios.codexvoteparty.config;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.Config;
import com.electronwill.nightconfig.toml.TomlParser;
import com.tac5studios.codexvoteparty.CodexVoteParty;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A hand-written TOML file read with plain defaults, so a missing or broken line never stops the server. */
public final class Toml {

    private final Config config;

    private Toml(Config config) {
        this.config = config;
    }

    public static Toml read(Path file) {
        if (!Files.exists(file)) return new Toml(Config.inMemory());
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            CommentedConfig c = new TomlParser().parse(r);
            return new Toml(c);
        } catch (Exception e) {
            CodexVoteParty.LOGGER.error("[VoteParty] Couldn't read {}, using defaults: {}", file, e.getMessage());
            return new Toml(Config.inMemory());
        }
    }

    private Object raw(String path) {
        try {
            return config.get(path);
        } catch (Exception e) {
            return null;
        }
    }

    public int getInt(String path, int def) {
        return raw(path) instanceof Number n ? n.intValue() : def;
    }

    public double getDouble(String path, double def) {
        return raw(path) instanceof Number n ? n.doubleValue() : def;
    }

    public boolean getBool(String path, boolean def) {
        return raw(path) instanceof Boolean b ? b : def;
    }

    public String getString(String path, String def) {
        Object o = raw(path);
        return o == null ? def : o.toString();
    }

    public List<String> getList(String path, List<String> def) {
        if (!(raw(path) instanceof List<?> l)) return def;
        List<String> out = new ArrayList<>();
        for (Object o : l) out.add(String.valueOf(o));
        return out;
    }

    /** A table of numbers, e.g. {common = 60, rare = 10}. Keeps the file's order. */
    public Map<String, Double> getNumberTable(String path, Map<String, Double> def) {
        if (!(raw(path) instanceof Config c)) return def;
        Map<String, Double> out = new LinkedHashMap<>();
        for (Config.Entry e : c.entrySet()) {
            if (e.getValue() instanceof Number n) out.put(e.getKey(), n.doubleValue());
        }
        return out.isEmpty() ? def : out;
    }

    /** All plain key = "text" pairs at the top level (messages.toml). */
    public Map<String, String> strings() {
        Map<String, String> out = new LinkedHashMap<>();
        for (Config.Entry e : config.entrySet()) {
            if (e.getValue() instanceof String s) out.put(e.getKey(), s);
        }
        return out;
    }

    /** Arrays of tables, e.g. [[site]]. */
    public List<Toml> getTables(String path) {
        List<Toml> out = new ArrayList<>();
        if (raw(path) instanceof List<?> l) {
            for (Object o : l) if (o instanceof Config c) out.add(new Toml(c));
        }
        return out;
    }
}
