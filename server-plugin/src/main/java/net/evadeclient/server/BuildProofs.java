/*
 * Evade Server API - Copyright (c) 2026 Evade Client contributors
 * SPDX-License-Identifier: MIT (see LICENSE)
 */
package net.evadeclient.server;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Collection;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Asks each Evade client to show that it runs a published Evade build. The client answers 32 random bytes with an
 * HMAC-SHA256 keyed with the SHA-256 of its own jar; this side knows the SHA-256 of every published jar and compares.
 *
 * <p>What a right answer means: the client knows which jar it should be, for this player, now (it can't be replayed).
 * What it doesn't: proof that nothing was changed in memory. Anything that runs on a player's PC can be rewritten by
 * them, so this never kicks or bans; it's a log line and {@link EvadeApi#buildCheck} for your own rules.
 */
final class BuildProofs {
    /** A client that doesn't answer in this time counts as silent. */
    static final long ANSWER_MS = 20_000;

    private record Asked(String nonce, String version, long at) {}

    private final Map<UUID, Asked> asked = new ConcurrentHashMap<>();
    private final Map<UUID, BuildCheck> results = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    /** SHA-256 (hex) of every published jar seen so far, kept in builds.txt so older versions stay known. */
    private volatile Set<String> known = Set.of();

    /** A fresh challenge for {@code player}. */
    JsonObject challenge(UUID player, String version) {
        byte[] b = new byte[32];
        random.nextBytes(b);
        String nonce = HexFormat.of().formatHex(b);
        asked.put(player, new Asked(nonce, version, System.currentTimeMillis()));
        results.put(player, BuildCheck.WAITING);
        JsonObject m = Json.message("challenge");
        m.addProperty("nonce", nonce);
        return m;
    }

    /** The player's answer; null when it wasn't asked for (late, repeated or made up). */
    BuildCheck answer(UUID player, JsonObject o) {
        Asked a = asked.remove(player);
        if (a == null || System.currentTimeMillis() - a.at > ANSWER_MS || !a.nonce.equals(text(o, "nonce"))) return null;
        BuildCheck r;
        if (known.isEmpty()) r = BuildCheck.UNKNOWN; // the list couldn't be downloaded: nobody's fault
        else r = matches(known, a.nonce, player, a.version, "true".equals(text(o, "guard")), text(o, "mac")) ? BuildCheck.OFFICIAL : BuildCheck.OTHER;
        results.put(player, r);
        return r;
    }

    BuildCheck result(UUID player) {
        BuildCheck r = results.get(player);
        Asked a = asked.get(player);
        if (r == BuildCheck.WAITING && a != null && System.currentTimeMillis() - a.at > ANSWER_MS) return BuildCheck.SILENT;
        return r == null ? BuildCheck.NOT_ASKED : r;
    }

    void forget(UUID player) {
        asked.remove(player);
        results.remove(player);
    }

    static boolean matches(Collection<String> jars, String nonce, UUID player, String version, boolean guard, String mac) {
        if (mac == null || mac.length() != 64) return false;
        byte[] got = mac.getBytes(StandardCharsets.US_ASCII);
        boolean any = false;
        for (String sha : jars) any |= MessageDigest.isEqual(expected(sha, nonce, player, version, guard).getBytes(StandardCharsets.US_ASCII), got);
        return any;
    }

    /** What the jar with this SHA-256 answers (the client's BuildProof.answer). */
    static String expected(String jarSha, String nonce, UUID player, String version, boolean guard) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(HexFormat.of().parseHex(jarSha), "HmacSHA256"));
            String text = "evade-proof-1\n" + nonce + "\n" + player + "\n" + version + "\n" + (guard ? "guard" : "no-guard");
            return HexFormat.of().formatHex(mac.doFinal(text.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e); // every Java has HmacSHA256
        }
    }

    /** The jars listed in evadeclient.com's version.json: the main one and one per Minecraft version. */
    static Set<String> published(String versionJson) {
        Set<String> out = new LinkedHashSet<>();
        JsonObject o = JsonParser.parseString(versionJson).getAsJsonObject();
        add(out, o);
        if (o.has("versions") && o.get("versions").isJsonObject())
            for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("versions").entrySet())
                if (e.getValue().isJsonObject()) add(out, e.getValue().getAsJsonObject());
        return out;
    }

    private static void add(Set<String> out, JsonObject o) {
        String s = text(o, "sha256");
        if (s != null && s.matches("[0-9a-f]{64}")) out.add(s);
    }

    private static String text(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : null;
    }

    void known(Collection<String> jars) { known = Set.copyOf(jars); }

    /** Reads builds.txt, adds what evadeclient.com lists now and writes it back. Blocking: call off the main thread. */
    void refresh(Path file, String site) throws Exception {
        Set<String> all = new TreeSet<>();
        if (Files.isRegularFile(file)) for (String l : Files.readAllLines(file)) if (l.matches("[0-9a-f]{64}")) all.add(l);
        known(all);
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(site + "/version.json")).timeout(Duration.ofSeconds(15))
                .header("User-Agent", "EvadeServerAPI").build(), HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() != 200) throw new java.io.IOException("HTTP " + r.statusCode());
        if (all.addAll(published(r.body()))) {
            Files.createDirectories(file.getParent());
            Files.write(file, all);
        }
        known(all);
    }
}
