package com.tac5studios.codexvoteparty.config;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.Config;
import com.electronwill.nightconfig.toml.TomlParser;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** The built-in text, read from the bundled messages.toml, used for any key missing from the server's file. */
final class DefaultMessages {

    private static Map<String, String> defaults;

    private DefaultMessages() {}

    static synchronized String get(String key) {
        if (defaults == null) {
            defaults = new HashMap<>();
            try (InputStream in = DefaultMessages.class.getResourceAsStream("/defaults/messages.toml")) {
                if (in != null) {
                    try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                        CommentedConfig c = new TomlParser().parse(r);
                        for (Config.Entry e : c.entrySet()) {
                            if (e.getValue() instanceof String s) defaults.put(e.getKey(), s);
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return defaults.getOrDefault(key, key);
    }
}
