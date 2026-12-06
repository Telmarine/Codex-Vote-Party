package com.tac5studios.codexvoteparty.config;

import com.tac5studios.codexvoteparty.CodexVoteParty;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Adds settings and messages from a newer version to config files that already exist. Nothing already in the
 * file is changed or moved: each missing line is added (with the comment above it) at the end of its section.
 */
public final class ConfigMerge {

    private static final Pattern SECTION = Pattern.compile("^\\s*\\[([^\\[\\]]+)]\\s*(#.*)?$");
    private static final Pattern KEY = Pattern.compile("^\\s*([A-Za-z0-9_\\-]+)\\s*=");
    /** A setting that replaced an older name: when the old name is there, the new one isn't added. */
    private static final Map<String, List<String>> OLD_NAMES = Map.of("size", List.of("scale", "height"));

    private ConfigMerge() {}

    /** A setting from the default file: its section, name, and lines (the comment above it, then the value). */
    private record Block(String section, String key, List<String> lines) {}

    public static void addMissing(String resource, Path target) {
        if (!Files.exists(target)) return;
        try (InputStream in = ConfigMerge.class.getResourceAsStream("/defaults/" + resource)) {
            if (in == null) return;
            List<String> def = new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
            List<String> cur = Files.readAllLines(target, StandardCharsets.UTF_8);
            int[] added = {0};
            List<String> merged = merge(def, cur, added);
            if (added[0] == 0) return;
            Files.writeString(target, String.join("\n", merged) + "\n", StandardCharsets.UTF_8);
            CodexVoteParty.LOGGER.info("[VoteParty] Added {} new setting(s) to {}", added[0], target.getFileName());
        } catch (Exception e) {
            CodexVoteParty.LOGGER.warn("[VoteParty] Couldn't add new settings to {}: {}", target, e.toString());
        }
    }

    static List<String> merge(List<String> def, List<String> cur, int[] added) {
        // What the file has now, by section
        Map<String, Set<String>> have = new LinkedHashMap<>();
        String section = "";
        have.put("", new HashSet<>());
        for (String line : cur) {
            Matcher s = SECTION.matcher(line);
            if (s.matches() && !line.trim().startsWith("[[")) {
                section = s.group(1).trim();
                have.computeIfAbsent(section, k -> new HashSet<>());
                continue;
            }
            Matcher k = KEY.matcher(line);
            if (k.find()) have.get(section).add(k.group(1));
        }

        // The settings in the default file that this file is missing
        Map<String, List<Block>> missing = new LinkedHashMap<>();
        section = "";
        List<String> comment = new ArrayList<>();
        for (int i = 0; i < def.size(); i++) {
            String line = def.get(i);
            String t = line.trim();
            Matcher s = SECTION.matcher(line);
            if (s.matches() && !t.startsWith("[[")) {
                section = s.group(1).trim();
                comment.clear();
                continue;
            }
            if (t.startsWith("#")) {
                comment.add(line);
                continue;
            }
            if (t.isEmpty()) {
                comment.clear();
                continue;
            }
            Matcher k = KEY.matcher(line);
            if (!k.find()) {
                comment.clear();
                continue;
            }
            List<String> lines = new ArrayList<>(comment);
            lines.add(line);
            int depth = depth(line);
            while (depth > 0 && i + 1 < def.size()) {
                String next = def.get(++i);
                lines.add(next);
                depth += depth(next);
            }
            comment.clear();
            String key = k.group(1);
            Set<String> got = have.getOrDefault(section, Set.of());
            if (got.contains(key)) continue;
            boolean renamed = false;
            for (String old : OLD_NAMES.getOrDefault(key, List.of())) renamed |= got.contains(old);
            if (renamed) continue;
            missing.computeIfAbsent(section, x -> new ArrayList<>()).add(new Block(section, key, lines));
        }
        if (missing.isEmpty()) return cur;

        List<String> out = new ArrayList<>(cur);
        for (Map.Entry<String, List<Block>> e : missing.entrySet()) {
            List<String> add = new ArrayList<>();
            for (Block b : e.getValue()) {
                add.addAll(b.lines());
                added[0]++;
            }
            if (!have.containsKey(e.getKey())) {
                // A whole new section goes at the end
                if (!out.isEmpty() && !out.getLast().isBlank()) out.add("");
                out.add("[" + e.getKey() + "]");
                out.addAll(add);
                continue;
            }
            out.addAll(endOf(out, e.getKey()), add);
        }
        return out;
    }

    /** Where new lines for a section go: after its last non-blank line, before the next section. */
    private static int endOf(List<String> lines, String section) {
        String current = "";
        int last = -1;
        boolean found = section.isEmpty();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            Matcher s = SECTION.matcher(line);
            if (s.matches() && !line.trim().startsWith("[[")) {
                if (found && current.equals(section)) break;
                current = s.group(1).trim();
                if (current.equals(section)) {
                    found = true;
                    last = i;
                }
                continue;
            }
            if (current.equals(section) && !line.isBlank()) last = i;
        }
        return last + 1;
    }

    /** Open minus closed brackets on a line, ignoring anything inside strings and comments. */
    private static int depth(String line) {
        int d = 0;
        char quote = 0;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quote != 0) {
                if (c == '\\' && quote == '"') i++;
                else if (c == quote) quote = 0;
                continue;
            }
            if (c == '"' || c == '\'') quote = c;
            else if (c == '#') break;
            else if (c == '[' || c == '{') d++;
            else if (c == ']' || c == '}') d--;
        }
        return d;
    }
}
