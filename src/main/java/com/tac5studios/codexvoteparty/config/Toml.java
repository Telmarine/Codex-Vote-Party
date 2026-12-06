package com.tac5studios.codexvoteparty.config;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.Config;
import com.electronwill.nightconfig.toml.TomlParser;
import com.tac5studios.codexvoteparty.CodexVoteParty;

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
        String text;
        try {
            text = Files.readString(file, StandardCharsets.UTF_8);
        } catch (Exception e) {
            CodexVoteParty.LOGGER.error("[VoteParty] Couldn't read {}, using defaults: {}", file, e.getMessage());
            return new Toml(Config.inMemory());
        }
        CommentedConfig c = parse(text);
        if (c != null) return new Toml(c);
        return new Toml(salvage(file, text));
    }

    private static CommentedConfig parse(String text) {
        try {
            return new TomlParser().parse(text);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * A file with a mistake in it: every line that reads fine is kept, and only the broken lines are skipped (each
     * one logged with its line number), so one typo doesn't reset the whole file to the built-in values.
     */
    private static Config salvage(Path file, String text) {
        String[] lines = text.split("\\r?\\n", -1);
        StringBuilder good = new StringBuilder();
        List<Integer> skipped = new ArrayList<>();
        int i = 0;
        while (i < lines.length) {
            boolean taken = false;
            // A value can run over several lines (an array), so try a few lines together before giving up on one
            StringBuilder chunk = new StringBuilder();
            for (int j = i; j < Math.min(lines.length, i + 40); j++) {
                chunk.append(lines[j]).append('\n');
                if (parse(good + chunk.toString()) != null) {
                    good.append(chunk);
                    i = j + 1;
                    taken = true;
                    break;
                }
            }
            if (!taken) {
                skipped.add(i + 1);
                CodexVoteParty.LOGGER.warn("[VoteParty] {} line {} has a mistake and was skipped (its built-in value is used): {}",
                        file.getFileName(), i + 1, lines[i].trim());
                i++;
            }
        }
        CommentedConfig c = parse(good.toString());
        if (!skipped.isEmpty()) {
            CodexVoteParty.LOGGER.warn("[VoteParty] {}: {} line(s) skipped, the rest of the file is in use.", file.getFileName(), skipped.size());
        }
        return c != null ? c : Config.inMemory();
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
