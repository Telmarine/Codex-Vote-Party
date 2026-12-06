package com.tac5studios.codexvoteparty.data;

import com.tac5studios.codexvoteparty.CodexVoteParty;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * A plain-text record of parties and rewards: world/data/codex_vote_party/history.log (one line per event).
 * Staff read it with /voteparty history [player]. The file rolls over to history.log.1 at 5 MB.
 * Lines are written on a background thread so a big party never stalls the server.
 */
public final class History {

    private static final long MAX_BYTES = 5L * 1024 * 1024;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static Path file;
    private static ExecutorService writer;

    private History() {}

    public static synchronized void init(MinecraftServer server) {
        file = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(CodexVoteParty.MOD_ID).resolve("history.log");
        if (writer == null) {
            writer = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "VoteParty-History");
                t.setDaemon(true);
                return t;
            });
        }
    }

    /** Writes whatever is still waiting, then stops the writer (server stopping). */
    public static synchronized void close() {
        if (writer == null) return;
        writer.shutdown();
        try {
            writer.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        writer = null;
    }

    /** Queues a line; the time is taken now, the write happens in the background. */
    public static synchronized void log(String line) {
        if (file == null || writer == null) return;
        String stamped = "[" + LocalDateTime.now().format(TIME) + "] " + line.replace('\n', ' ') + "\n";
        Path target = file;
        writer.execute(() -> write(target, stamped));
    }

    /** Runs on the writer thread only (one at a time), so it needs no lock. */
    private static void write(Path file, String stamped) {
        try {
            Files.createDirectories(file.getParent());
            if (Files.exists(file) && Files.size(file) > MAX_BYTES) {
                Files.move(file, file.resolveSibling("history.log.1"), StandardCopyOption.REPLACE_EXISTING);
            }
            try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
                w.write(stamped);
            }
        } catch (Exception e) {
            CodexVoteParty.LOGGER.warn("[VoteParty] Couldn't write the party history: {}", e.toString());
        }
    }

    /** The last lines, newest last; only lines naming the player when one is given. */
    public static synchronized List<String> last(int count, String player) {
        List<String> out = new ArrayList<>();
        if (file == null || !Files.exists(file)) return out;
        try {
            String find = player == null ? null : player.toLowerCase(Locale.ROOT);
            for (String l : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                if (find == null || l.toLowerCase(Locale.ROOT).contains(find)) out.add(l);
            }
        } catch (Exception e) {
            CodexVoteParty.LOGGER.warn("[VoteParty] Couldn't read the party history: {}", e.toString());
        }
        return out.size() > count ? new ArrayList<>(out.subList(out.size() - count, out.size())) : out;
    }
}
