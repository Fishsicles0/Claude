package net.evadeclient.installer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Signing in with a Microsoft account, so Play can start Minecraft without the Minecraft Launcher. The player signs in
 * on Microsoft's own page in their browser (authorization code flow with PKCE); the launcher never sees the password.
 * Microsoft's answer comes back to a one-use address on this PC. Then: Xbox Live, XSTS, Minecraft, the profile.
 *
 * <p>Only Microsoft's refresh token is kept ({@link SecretStore}); every other token lives in memory. Tokens are never
 * logged or put in an error message.
 *
 * <p>Off until Microsoft approves Evade's app for Minecraft: the site's version.json switches it on
 * ({@code "microsoftSignIn": true}), so no launcher release is needed that day.
 */
final class MsAuth {
    /** Evade's app at Microsoft (a public client: there is no secret). */
    static final String CLIENT_ID = "c024bd43-2943-4b64-9c2b-4fcdc9c8da64";
    private static final String SCOPE = "XboxLive.signin offline_access";

    /** Set from version.json; {@code -Devade.msauth=true} tries it before then. */
    static volatile boolean approved = Boolean.getBoolean("evade.msauth");

    /** A signed-in player with a Minecraft token good until {@code expires} (epoch ms). */
    record Session(String name, String uuid, String token, long expires) {
        boolean fresh() { return System.currentTimeMillis() < expires - 10 * 60_000L; }
        @Override public String toString() { return "Session[" + name + "]"; } // the token stays out of logs
    }

    /** What went wrong, in words for the player. {@code signInAgain}: the saved sign-in is no use any more. */
    static final class AuthException extends IOException {
        final boolean signInAgain;
        AuthException(String message, boolean signInAgain) { super(message); this.signInAgain = signInAgain; }
    }

    /** Where each step goes (the tests use a local server). */
    record Endpoints(String authorize, String token, String xbox, String xsts, String minecraft) {
        static final Endpoints LIVE = new Endpoints("https://login.microsoftonline.com/consumers/oauth2/v2.0/authorize",
                "https://login.microsoftonline.com/consumers/oauth2/v2.0/token", "https://user.auth.xboxlive.com/user/authenticate",
                "https://xsts.auth.xboxlive.com/xsts/authorize", "https://api.minecraftservices.com");
    }

    private HttpClient http;

    /** Made on first use, so the window doesn't wait for it. */
    private synchronized HttpClient http() {
        if (http == null) http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
        return http;
    }
    private final Endpoints at;
    private final SecretStore store;
    private volatile Session session;

    MsAuth(Endpoints at, SecretStore store) { this.at = at; this.store = store; }

    boolean signedIn() { return store.exists(); }

    /** The name and id saved with the sign-in (no tokens, no network), or null. */
    Profile.Account account() {
        JsonObject o = store.info();
        String n = InstallerCore.str(o, "name"), u = InstallerCore.str(o, "uuid");
        return n == null || u == null || !store.exists() ? null : new Profile.Account(n, u);
    }

    void signOut() { session = null; store.clear(); }

    // ------------------------------------------------------------------ signing in

    /** Opens Microsoft's page through {@code open} and waits up to five minutes for the player to finish there. */
    Session signIn(Consumer<String> open, BooleanSupplier cancelled) throws IOException, InterruptedException {
        String verifier = random(48), state = random(24);
        try (ServerSocket server = new ServerSocket(0, 4, InetAddress.getLoopbackAddress())) {
            // Microsoft accepts any port on http://localhost for a desktop app
            String redirect = "http://localhost:" + server.getLocalPort();
            Map<String, String> q = new java.util.LinkedHashMap<>();
            q.put("client_id", CLIENT_ID);
            q.put("response_type", "code");
            q.put("redirect_uri", redirect);
            q.put("response_mode", "query");
            q.put("scope", SCOPE);
            q.put("state", state);
            q.put("code_challenge", challenge(verifier));
            q.put("code_challenge_method", "S256");
            q.put("prompt", "select_account");
            open.accept(at.authorize() + "?" + form(q));
            String code = await(server, state, cancelled);
            Map<String, String> f = new java.util.LinkedHashMap<>();
            f.put("client_id", CLIENT_ID);
            f.put("grant_type", "authorization_code");
            f.put("code", code);
            f.put("redirect_uri", redirect);
            f.put("code_verifier", verifier);
            f.put("scope", SCOPE);
            return finish(token(f));
        }
    }

    /** A session ready to play: the one in memory while it's good, else a new one from the saved sign-in. */
    Session session() throws IOException, InterruptedException {
        Session s = session;
        if (s != null && s.fresh()) return s;
        String refresh = store.read();
        if (refresh == null) throw new AuthException("Sign in with Microsoft first.", true);
        Map<String, String> f = new java.util.LinkedHashMap<>();
        f.put("client_id", CLIENT_ID);
        f.put("grant_type", "refresh_token");
        f.put("refresh_token", refresh);
        f.put("scope", SCOPE);
        return finish(token(f));
    }

    /** Reads browser requests until the one that carries this sign-in's {@code state}; anything else gets a 404. */
    private static String await(ServerSocket server, String state, BooleanSupplier cancelled) throws IOException {
        server.setSoTimeout(400);
        long end = System.currentTimeMillis() + 5 * 60_000L;
        while (System.currentTimeMillis() < end) {
            if (cancelled.getAsBoolean()) throw new AuthException("Sign-in cancelled.", false);
            try (Socket s = server.accept()) {
                s.setSoTimeout(3000);
                String line = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.US_ASCII)).readLine();
                Map<String, String> q = query(line);
                if (!state.equals(q.get("state"))) { reply(s, "404 Not Found", "Nothing here."); continue; }
                String code = q.get("code");
                if (code != null && !code.isBlank()) {
                    reply(s, "200 OK", "Almost done. Close this tab and go back to Evade to finish.");
                    return code;
                }
                reply(s, "200 OK", "Sign-in wasn't finished. Go back to Evade to try again.");
                throw new AuthException("access_denied".equals(q.get("error")) ? "Sign-in cancelled." : "Microsoft didn't finish the sign-in. Try again.", false);
            } catch (AuthException e) {
                throw e;
            } catch (SocketTimeoutException | java.net.SocketException e) { /* nobody yet, or a browser's spare connection: wait on */ }
        }
        throw new AuthException("Sign-in took longer than five minutes. Try again.", false);
    }

    private static void reply(Socket s, String status, String text) {
        try {
            byte[] b = ("<!doctype html><meta charset=utf-8><title>Evade</title><body style=\"margin:0;height:100vh;display:grid;place-items:center;"
                    + "background:#06070a;color:#f4f5f7;font:500 18px system-ui,sans-serif\"><p>" + text + "</p>").getBytes(StandardCharsets.UTF_8);
            s.getOutputStream().write(("HTTP/1.1 " + status + "\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: " + b.length
                    + "\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            s.getOutputStream().write(b);
            s.getOutputStream().flush();
        } catch (IOException ignored) { /* the browser went away: the code is already read */ }
    }

    /** The query of "GET /?a=b HTTP/1.1". */
    static Map<String, String> query(String requestLine) {
        Map<String, String> out = new HashMap<>();
        if (requestLine == null || !requestLine.startsWith("GET ")) return out;
        String[] parts = requestLine.split(" ");
        int i = parts.length > 1 ? parts[1].indexOf('?') : -1;
        if (i < 0) return out;
        for (String kv : parts[1].substring(i + 1).split("&")) {
            int e = kv.indexOf('=');
            try {
                if (e > 0) out.put(kv.substring(0, e), URLDecoder.decode(kv.substring(e + 1), StandardCharsets.UTF_8));
            } catch (IllegalArgumentException ignored) { /* a broken escape: not ours */ }
        }
        return out;
    }

    // ------------------------------------------------------------------ the chain of tokens

    private JsonObject token(Map<String, String> f) throws IOException, InterruptedException {
        HttpResponse<String> r = http().send(HttpRequest.newBuilder(URI.create(at.token())).timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString(form(f))).build(), HttpResponse.BodyHandlers.ofString());
        JsonObject o = object(r.body());
        if (r.statusCode() == 200 && InstallerCore.str(o, "access_token") != null) return o;
        String err = InstallerCore.str(o, "error");
        if ("invalid_grant".equals(err) || "interaction_required".equals(err) || "consent_required".equals(err))
            throw new AuthException("Your Microsoft sign-in ran out. Sign in again.", true);
        throw new AuthException("Microsoft's sign-in didn't answer properly (" + (err != null && err.matches("[a-z_]{1,40}") ? err : "HTTP " + r.statusCode()) + "). Try again in a minute.", false);
    }

    private Session finish(JsonObject ms) throws IOException, InterruptedException {
        JsonObject xp = new JsonObject();
        xp.addProperty("AuthMethod", "RPS");
        xp.addProperty("SiteName", "user.auth.xboxlive.com");
        xp.addProperty("RpsTicket", "d=" + InstallerCore.str(ms, "access_token"));
        JsonObject xbl = xbox(at.xbox(), xp, "http://auth.xboxlive.com");
        JsonObject sp = new JsonObject();
        sp.addProperty("SandboxId", "RETAIL");
        JsonArray users = new JsonArray();
        users.add(InstallerCore.str(xbl, "Token"));
        sp.add("UserTokens", users);
        JsonObject xsts = xbox(at.xsts(), sp, "rp://api.minecraftservices.com/");
        String uhs;
        try {
            uhs = xsts.getAsJsonObject("DisplayClaims").getAsJsonArray("xui").get(0).getAsJsonObject().get("uhs").getAsString();
        } catch (RuntimeException e) {
            throw new AuthException("Xbox Live didn't answer properly. Try again in a minute.", false);
        }
        JsonObject body = new JsonObject();
        body.addProperty("identityToken", "XBL3.0 x=" + uhs + ";" + InstallerCore.str(xsts, "Token"));
        HttpResponse<String> r = post(at.minecraft() + "/authentication/login_with_xbox", body);
        JsonObject mc = object(r.body());
        String token = InstallerCore.str(mc, "access_token");
        if (r.statusCode() == 403) throw new AuthException("Microsoft hasn't approved Evade's sign-in yet. Play opens the Minecraft Launcher until then.", false);
        if (r.statusCode() != 200 || token == null) throw new AuthException("Minecraft's sign-in isn't answering (HTTP " + r.statusCode() + "). Try again in a minute.", false);
        long life = mc.has("expires_in") ? mc.get("expires_in").getAsLong() : 86_400;
        HttpResponse<String> pr = http().send(HttpRequest.newBuilder(URI.create(at.minecraft() + "/minecraft/profile")).timeout(Duration.ofSeconds(30))
                .header("Authorization", "Bearer " + token).GET().build(), HttpResponse.BodyHandlers.ofString());
        if (pr.statusCode() == 404) throw new AuthException("This Microsoft account doesn't have Minecraft Java Edition. With Game Pass, open the Minecraft Launcher once to pick a name first.", false);
        JsonObject prof = object(pr.body());
        String name = InstallerCore.str(prof, "name"), id = InstallerCore.str(prof, "id");
        if (pr.statusCode() != 200 || name == null || id == null || !name.matches("\\w{1,16}") || !id.matches("[0-9a-fA-F]{32}"))
            throw new AuthException("Couldn't load your Minecraft profile (HTTP " + pr.statusCode() + "). Try again in a minute.", false);
        // saved only once the account is known to own the game; Microsoft hands out a new refresh token each time
        String refresh = InstallerCore.str(ms, "refresh_token");
        if (refresh != null) {
            JsonObject info = new JsonObject();
            info.addProperty("name", name);
            info.addProperty("uuid", id);
            store.write(refresh, info);
        }
        return session = new Session(name, id, token, System.currentTimeMillis() + life * 1000);
    }

    private JsonObject xbox(String url, JsonObject props, String party) throws IOException, InterruptedException {
        JsonObject b = new JsonObject();
        b.add("Properties", props);
        b.addProperty("RelyingParty", party);
        b.addProperty("TokenType", "JWT");
        HttpResponse<String> r = post(url, b);
        JsonObject o = object(r.body());
        if (r.statusCode() == 200 && InstallerCore.str(o, "Token") != null) return o;
        throw new AuthException(xerr(o.has("XErr") ? o.get("XErr").getAsLong() : 0, r.statusCode()), false);
    }

    /** Xbox Live's error numbers in words. */
    static String xerr(long code, int http) {
        return switch ((int) (code - 2148916000L)) {
            case 227 -> "This account is banned from Xbox Live, so it can't sign in to Minecraft.";
            case 233 -> "This Microsoft account has no Xbox profile yet. Make one at xbox.com, then sign in again.";
            case 235 -> "Xbox Live isn't available in this account's country.";
            case 236, 237 -> "This account needs adult verification on xbox.com before it can sign in.";
            case 238 -> "This is a child account. A parent has to add it to a Microsoft family before it can sign in here.";
            default -> "Xbox Live isn't answering (HTTP " + http + "). Try again in a minute.";
        };
    }

    private HttpResponse<String> post(String url, JsonObject b) throws IOException, InterruptedException {
        return http().send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30)).header("Content-Type", "application/json")
                .header("Accept", "application/json").POST(HttpRequest.BodyPublishers.ofString(b.toString())).build(), HttpResponse.BodyHandlers.ofString());
    }

    private static JsonObject object(String s) {
        try {
            JsonElement e = JsonParser.parseString(s);
            return e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
        } catch (RuntimeException e) {
            return new JsonObject();
        }
    }

    private static String form(Map<String, String> m) {
        StringBuilder b = new StringBuilder();
        m.forEach((k, v) -> b.append(b.isEmpty() ? "" : "&").append(k).append('=').append(URLEncoder.encode(v, StandardCharsets.UTF_8)));
        return b.toString();
    }

    private static String random(int bytes) {
        byte[] b = new byte[bytes];
        new SecureRandom().nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    /** PKCE's S256: base64url(SHA-256(verifier)). */
    static String challenge(String verifier) {
        try {
            return Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
