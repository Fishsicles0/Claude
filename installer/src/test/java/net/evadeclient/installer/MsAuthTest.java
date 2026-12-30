package net.evadeclient.installer;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.*;

/** Microsoft sign-in against a local stand-in for Microsoft, Xbox Live and Minecraft, and the direct start's rules. */
class MsAuthTest {
    @TempDir Path dir;
    private HttpServer server;
    private final Map<String, String> got = new ConcurrentHashMap<>();
    private final Map<String, Object[]> answers = new ConcurrentHashMap<>();
    private MsAuth auth;
    private SecretStore store;

    @BeforeEach void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", x -> {
            String p = x.getRequestURI().getPath();
            got.put(p, new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            Object[] a = answers.getOrDefault(p, new Object[]{404, "{}"});
            byte[] b = ((String) a[1]).getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders((int) a[0], b.length);
            x.getResponseBody().write(b);
            x.close();
        });
        server.start();
        String at = "http://127.0.0.1:" + server.getAddress().getPort();
        answers.put("/token", new Object[]{200, "{\"access_token\":\"ms-token\",\"refresh_token\":\"refresh-2\"}"});
        answers.put("/xbox", new Object[]{200, "{\"Token\":\"xbl\"}"});
        answers.put("/xsts", new Object[]{200, "{\"Token\":\"xsts\",\"DisplayClaims\":{\"xui\":[{\"uhs\":\"77\"}]}}"});
        answers.put("/authentication/login_with_xbox", new Object[]{200, "{\"access_token\":\"mc-token\",\"expires_in\":86400}"});
        answers.put("/minecraft/profile", new Object[]{200, "{\"id\":\"0123456789abcdef0123456789abcdef\",\"name\":\"Tester\"}"});
        store = new SecretStore(dir.resolve("account.json"));
        auth = new MsAuth(new MsAuth.Endpoints(at + "/authorize", at + "/token", at + "/xbox", at + "/xsts", at), store);
    }

    @AfterEach void stop() { server.stop(0); }

    /** The browser: a stray request first, then Microsoft's redirect. */
    private void browser(String url, String answer) {
        Map<String, String> q = MsAuth.query("GET " + url.substring(url.indexOf('?') - 1) + " HTTP/1.1");
        got.put("challenge", q.get("code_challenge"));
        got.put("redirect", q.get("redirect_uri"));
        new Thread(() -> {
            try {
                HttpClient c = HttpClient.newHttpClient();
                String back = q.get("redirect_uri").replace("localhost", "127.0.0.1");
                assertEquals(404, c.send(HttpRequest.newBuilder(URI.create(back + "/?code=evil&state=wrong")).build(), HttpResponse.BodyHandlers.ofString()).statusCode());
                c.send(HttpRequest.newBuilder(URI.create(back + "/?" + answer + "&state=" + q.get("state"))).build(), HttpResponse.BodyHandlers.ofString());
            } catch (Exception e) { throw new IllegalStateException(e); }
        }).start();
    }

    @Test void signsInAndKeepsOnlyTheRefreshToken() throws Exception {
        MsAuth.Session s = auth.signIn(u -> browser(u, "code=good"), () -> false);
        assertEquals("Tester", s.name());
        assertEquals("mc-token", s.token());
        assertFalse(s.toString().contains("mc-token"));
        Map<String, String> sent = MsAuth.query("GET /?" + got.get("/token") + " x");
        assertEquals("good", sent.get("code"));
        assertEquals(got.get("challenge"), MsAuth.challenge(sent.get("code_verifier")));
        assertEquals(got.get("redirect"), sent.get("redirect_uri"));
        assertTrue(got.get("/xbox").contains("d=ms-token"));
        assertTrue(got.get("/authentication/login_with_xbox").contains("XBL3.0 x\\u003d77;xsts") || got.get("/authentication/login_with_xbox").contains("XBL3.0 x=77;xsts"));
        String saved = Files.readString(dir.resolve("account.json"));
        assertFalse(saved.contains("mc-token") || saved.contains("ms-token"));
        assertEquals("Tester", auth.account().name());
        if (!InstallerCore.WINDOWS) assertEquals(2, Files.getPosixFilePermissions(dir.resolve("account.json")).size());
        assertSame(s, auth.session());
        auth.signOut();
        assertFalse(auth.signedIn());
        assertFalse(Files.exists(dir.resolve("account.json")));
    }

    @Test void savedSignInRefreshesAndAnExpiredOneAsksAgain() throws Exception {
        auth.signIn(u -> browser(u, "code=good"), () -> false);
        MsAuth later = new MsAuth(new MsAuth.Endpoints("x", "http://127.0.0.1:" + server.getAddress().getPort() + "/token",
                "http://127.0.0.1:" + server.getAddress().getPort() + "/xbox", "http://127.0.0.1:" + server.getAddress().getPort() + "/xsts",
                "http://127.0.0.1:" + server.getAddress().getPort()), store);
        assertEquals("Tester", later.session().name());
        assertTrue(got.get("/token").contains("refresh_token=refresh-2"));
        answers.put("/token", new Object[]{400, "{\"error\":\"invalid_grant\",\"error_description\":\"secret detail\"}"});
        MsAuth again = new MsAuth(new MsAuth.Endpoints("x", "http://127.0.0.1:" + server.getAddress().getPort() + "/token", "x", "x", "x"), store);
        MsAuth.AuthException e = assertThrows(MsAuth.AuthException.class, again::session);
        assertTrue(e.signInAgain);
        assertFalse(e.getMessage().contains("secret"));
    }

    @Test void saysPlainlyWhyItFailed() {
        answers.put("/authentication/login_with_xbox", new Object[]{403, "{}"});
        assertTrue(assertThrows(MsAuth.AuthException.class, () -> auth.signIn(u -> browser(u, "code=good"), () -> false)).getMessage().contains("hasn't approved"));
        answers.put("/xsts", new Object[]{401, "{\"XErr\":2148916233}"});
        assertTrue(assertThrows(MsAuth.AuthException.class, () -> auth.signIn(u -> browser(u, "code=good"), () -> false)).getMessage().contains("no Xbox profile"));
        assertEquals("Sign-in cancelled.", assertThrows(MsAuth.AuthException.class, () -> auth.signIn(u -> browser(u, "error=access_denied"), () -> false)).getMessage());
        assertEquals("Sign-in cancelled.", assertThrows(MsAuth.AuthException.class, () -> auth.signIn(u -> { }, () -> true)).getMessage());
        assertFalse(auth.signedIn(), "a failed sign-in saves nothing");
    }

    @Test void directStartRules() throws Exception {
        JsonArray other = JsonParser.parseString("[{\"action\":\"allow\"},{\"action\":\"disallow\",\"os\":{\"name\":\"" + DirectLaunch.osName() + "\"}}]").getAsJsonArray();
        assertFalse(DirectLaunch.allowed(other, Map.of()));
        JsonArray size = JsonParser.parseString("[{\"action\":\"allow\",\"features\":{\"has_custom_resolution\":true}}]").getAsJsonArray();
        assertFalse(DirectLaunch.allowed(size, Map.of()));
        assertTrue(DirectLaunch.allowed(size, Map.of("has_custom_resolution", true)));
        assertEquals("a ${b} $1", DirectLaunch.fill("${x}", Map.of("x", "a ${b} $1")));
        for (String bad : List.of("../x", "a/../../x", "/etc/passwd")) assertThrows(IOException.class, () -> DirectLaunch.inside(dir, bad), bad);
        assertTrue(DirectLaunch.inside(dir, "a/b.jar").startsWith(dir.toAbsolutePath()));
    }
}
