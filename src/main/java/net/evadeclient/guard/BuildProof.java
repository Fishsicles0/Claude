package net.evadeclient.guard;

import com.google.gson.JsonObject;
import net.evadeclient.EvadeClient;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Answers a server that asks "is this an Evade build you published?" ({@code challenge}, see the Server API).
 *
 * <p>The server sends 32 random bytes; the answer is HMAC-SHA256 over them, this player's id, the version and whether
 * the injection guard runs, keyed with the SHA-256 of the Evade jar the game was started from. The server knows the
 * SHA-256 of every published jar (evadeclient.com/version.json), so it can check the answer offline. An answer can't
 * be replayed later or by another account, and an edited jar gives a wrong one. Nothing about the player's PC, files or
 * other mods is sent.
 *
 * <p>An honest limit: whoever rewrites Evade can also rewrite this class to use the published jar's hash. No check
 * that runs on the player's own PC can rule that out, which is why a server should treat a right answer as "not
 * obviously edited" and still run its own anti-cheat.
 */
public final class BuildProof {
    private BuildProof() {}

    static final int NONCE_BYTES = 32;
    private static volatile CompletableFuture<byte[]> jar;

    /** SHA-256 of the jar Evade runs from, worked out once in the background; null in a dev build (no jar). */
    private static CompletableFuture<byte[]> jarHash() {
        CompletableFuture<byte[]> f = jar;
        if (f == null) synchronized (BuildProof.class) {
            f = jar;
            if (f == null) jar = f = CompletableFuture.supplyAsync(BuildProof::hashJar);
        }
        return f;
    }

    private static byte[] hashJar() {
        try {
            var paths = FabricLoader.getInstance().getModContainer("evade").orElseThrow().getOrigin().getPaths();
            if (paths.size() != 1 || !Files.isRegularFile(paths.get(0))) return null;
            return sha256(paths.get(0));
        } catch (Exception e) {
            EvadeClient.LOG.warn("Build proof: couldn't read Evade's own jar", e);
            return null;
        }
    }

    static byte[] sha256(Path file) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] buf = new byte[1 << 16];
        try (InputStream in = Files.newInputStream(file)) {
            for (int n; (n = in.read(buf)) > 0; ) md.update(buf, 0, n);
        }
        return md.digest();
    }

    /** The answer to {@code nonce} (hex): the same on both sides, see {@code BuildProofs} in the server plugin. */
    public static String answer(byte[] jarSha, String nonce, UUID player, String version, boolean guard) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(jarSha, "HmacSHA256"));
        String text = "evade-proof-1\n" + nonce + "\n" + player + "\n" + version + "\n" + (guard ? "guard" : "no-guard");
        return HexFormat.of().formatHex(mac.doFinal(text.getBytes(StandardCharsets.UTF_8)));
    }

    /** {@code {"type":"challenge","nonce":"64 hex digits"}}: answered on evade:reply once the jar is hashed. */
    public static boolean handle(JsonObject o, java.util.function.Consumer<JsonObject> reply) {
        String nonce = o.has("nonce") && o.get("nonce").isJsonPrimitive() ? o.get("nonce").getAsString() : "";
        if (!nonce.matches("[0-9a-f]{" + NONCE_BYTES * 2 + "}")) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return false;
        UUID id = mc.player.getUUID();
        jarHash().thenAcceptAsync(sha -> {
            JsonObject r = new JsonObject();
            r.addProperty("type", "proof");
            r.addProperty("nonce", nonce);
            boolean guard = InjectionGuard.active();
            r.addProperty("guard", guard);
            try {
                r.addProperty("mac", sha == null ? "" : answer(sha, nonce, id, EvadeClient.VERSION, guard));
            } catch (Exception e) {
                r.addProperty("mac", "");
            }
            if (mc.player != null && mc.player.getUUID().equals(id)) reply.accept(r); // still on that server
        }, mc);
        return true;
    }
}
