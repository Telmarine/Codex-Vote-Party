package com.tac5studios.codexvoteparty.vote;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.tac5studios.codexvoteparty.CodexVoteParty;
import com.tac5studios.codexvoteparty.config.Configs;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.DataInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;

/**
 * A small vote listener for servers with no vote mod: Votifier V1 (RSA) and V2 (token), auto-detected per vote.
 * Keys and token live in config/codex_vote_party/listener/.
 */
public final class BuiltInListener {

    private static ServerSocket socket;
    private static Thread thread;
    private static PrivateKey privateKey;
    private static byte[] token;
    private static final SecureRandom RANDOM = new SecureRandom();

    private BuiltInListener() {}

    public static synchronized void start() {
        if (socket != null) return;
        try {
            Path dir = Configs.dir().resolve("listener");
            Files.createDirectories(dir);
            Path priv = dir.resolve("private.key"), pub = dir.resolve("public.key"), tok = dir.resolve("token.txt");
            if (!Files.exists(priv) || !Files.exists(pub)) {
                KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
                g.initialize(2048);
                KeyPair kp = g.generateKeyPair();
                Files.writeString(priv, Base64.getEncoder().encodeToString(kp.getPrivate().getEncoded()));
                Files.writeString(pub, Base64.getEncoder().encodeToString(kp.getPublic().getEncoded()));
            }
            privateKey = KeyFactory.getInstance("RSA").generatePrivate(
                    new PKCS8EncodedKeySpec(Base64.getDecoder().decode(Files.readString(priv).trim())));
            String t = Configs.settings().listenerToken;
            if (t == null || t.isBlank()) {
                if (!Files.exists(tok)) {
                    byte[] b = new byte[16];
                    RANDOM.nextBytes(b);
                    Files.writeString(tok, Base64.getUrlEncoder().withoutPadding().encodeToString(b));
                }
                t = Files.readString(tok).trim();
            }
            token = t.getBytes(StandardCharsets.UTF_8);

            socket = new ServerSocket();
            socket.bind(new InetSocketAddress(Configs.settings().listenerHost, Configs.settings().listenerPort));
            thread = new Thread(BuiltInListener::loop, "VoteParty-Listener");
            thread.setDaemon(true);
            thread.start();
            CodexVoteParty.LOGGER.info("[VoteParty] Vote listener on port {}. Public key and token are in {}",
                    Configs.settings().listenerPort, dir);
        } catch (Exception e) {
            CodexVoteParty.LOGGER.error("[VoteParty] Vote listener couldn't start: {}", e.toString());
            stop();
        }
    }

    public static synchronized void stop() {
        try {
            if (socket != null) socket.close();
        } catch (Exception ignored) {
        }
        socket = null;
        thread = null;
    }

    private static void loop() {
        ServerSocket s = socket;
        while (s != null && !s.isClosed()) {
            try (Socket c = s.accept()) {
                c.setSoTimeout(5000);
                handle(c);
            } catch (Exception e) {
                if (s.isClosed()) return;
                CodexVoteParty.LOGGER.debug("[VoteParty] Vote connection failed: {}", e.toString());
            }
        }
    }

    private static void handle(Socket c) throws Exception {
        byte[] ch = new byte[12];
        RANDOM.nextBytes(ch);
        String challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(ch);
        OutputStream out = c.getOutputStream();
        out.write(("VOTIFIER 2 " + challenge + "\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
        DataInputStream in = new DataInputStream(c.getInputStream());
        int first = in.readUnsignedShort();
        if (first == 0x733A) {
            int len = in.readUnsignedShort();
            byte[] body = in.readNBytes(len);
            JsonObject msg = JsonParser.parseString(new String(body, StandardCharsets.UTF_8)).getAsJsonObject();
            String payload = msg.get("payload").getAsString();
            byte[] sig = Base64.getDecoder().decode(msg.get("signature").getAsString());
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(token, "HmacSHA256"));
            if (!MessageDigest.isEqual(sig, mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)))) {
                reply(out, "{\"status\":\"error\",\"cause\":\"BadSignature\",\"error\":\"Signature is not valid\"}");
                return;
            }
            JsonObject vote = JsonParser.parseString(payload).getAsJsonObject();
            if (!challenge.equals(vote.has("challenge") ? vote.get("challenge").getAsString() : "")) {
                reply(out, "{\"status\":\"error\",\"cause\":\"BadChallenge\",\"error\":\"Challenge is not valid\"}");
                return;
            }
            VoteHooks.submit(vote.get("username").getAsString(), vote.has("serviceName") ? vote.get("serviceName").getAsString() : "unknown");
            reply(out, "{\"status\":\"ok\"}");
        } else {
            byte[] block = new byte[256];
            block[0] = (byte) (first >> 8);
            block[1] = (byte) first;
            readFully(in, block, 2);
            Cipher rsa = Cipher.getInstance("RSA/ECB/PKCS1Padding");
            rsa.init(Cipher.DECRYPT_MODE, privateKey);
            String[] lines = new String(rsa.doFinal(block), StandardCharsets.UTF_8).split("\n");
            if (lines.length >= 3 && lines[0].equals("VOTE")) VoteHooks.submit(lines[2], lines[1]);
        }
    }

    private static void readFully(InputStream in, byte[] b, int off) throws Exception {
        while (off < b.length) {
            int r = in.read(b, off, b.length - off);
            if (r < 0) throw new java.io.EOFException();
            off += r;
        }
    }

    private static void reply(OutputStream out, String json) throws Exception {
        out.write((json + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
    }
}
