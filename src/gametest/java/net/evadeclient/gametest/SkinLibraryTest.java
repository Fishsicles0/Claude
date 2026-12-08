package net.evadeclient.gametest;

import com.mojang.blaze3d.platform.NativeImage;
import net.evadeclient.EvadeClient;
import net.evadeclient.skins.SkinLibrary;
import net.evadeclient.skins.SkinLibraryScreen;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;

/**
 * Skin Library: importing (PNG checks, duplicates, slim guess, old 64 x 32 skins), Mojang's answers parsed into plain
 * words, the screen, and wearing a skin showing on your own player at once. Nothing is sent to Mojang (test mode),
 * except one optional look-up of a real player's skin by name (soft: skipped when offline).
 * Quick run: JAVA_TOOL_OPTIONS=-Devade.skintest=true.
 */
final class SkinLibraryTest {
    private SkinLibraryTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    /** A test skin: every body part its own colour, outer layer on the head (a hat band) and a belt. */
    static byte[] skin(int seed, boolean slim, boolean legacy) throws Exception {
        int h = legacy ? 32 : 64;
        try (NativeImage img = new NativeImage(64, h, true)) {
            img.fillRect(0, 0, 64, h, 0);
            int[] pal = {0xFF3B6FD8, 0xFFE0475A, 0xFF4CC38A, 0xFFF2B33D, 0xFF8C5BE0, 0xFF2FB6C8};
            int skinC = 0xFFC99A7A, a = pal[seed % pal.length], b = pal[(seed + 2) % pal.length], c = pal[(seed + 4) % pal.length];
            java.util.function.IntUnaryOperator abgr = argb -> argb; // NativeImage.setPixel takes ARGB
            fill(img, 0, 0, 32, 16, abgr.applyAsInt(skinC));                 // head
            fill(img, 8, 8, 8, 2, abgr.applyAsInt(0xFF3A2A1E));              // hair fringe (front)
            fill(img, 9, 12, 2, 1, abgr.applyAsInt(0xFF1E1E1E));             // eyes
            fill(img, 13, 12, 2, 1, abgr.applyAsInt(0xFF1E1E1E));
            fill(img, 16, 16, 24, 16, abgr.applyAsInt(a));                    // body
            fill(img, 0, 16, 16, 16, abgr.applyAsInt(c));                     // right leg
            fill(img, 40, 16, 16, 16, abgr.applyAsInt(b));                    // right arm
            if (slim) fill(img, 54, 20, 2, 12, 0);                            // slim: the 4th column is empty
            fill(img, 40, 9, 8, 2, abgr.applyAsInt(0xFFFFFFFF));              // hat band (outer layer)
            if (!legacy) {
                fill(img, 16, 48, 16, 16, abgr.applyAsInt(c));                // left leg
                fill(img, 32, 48, 16, 16, abgr.applyAsInt(b));                // left arm
                if (slim) fill(img, 46, 52, 2, 12, 0);
                fill(img, 20, 42, 8, 2, abgr.applyAsInt(0xFF202020));         // belt (jacket layer)
            }
            Path tmp = Files.createTempFile("evade-skin", ".png");
            img.writeToFile(tmp);
            byte[] out = Files.readAllBytes(tmp);
            Files.deleteIfExists(tmp);
            return out;
        }
    }

    private static void fill(NativeImage img, int x, int y, int w, int h, int c) {
        for (int j = y; j < y + h && j < img.getHeight(); j++) for (int i = x; i < x + w; i++) img.setPixel(i, j, c);
    }

    static void run(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        Path dir;
        try {
            dir = Files.createTempDirectory("evade-skins");
        } catch (Exception e) {
            throw new AssertionError(e);
        }
        ctx.runOnClient(c -> {
            SkinLibrary.offlineForTests = true;
            SkinLibrary.dirForTests = dir;
            SkinLibrary.resetForTests();
            SkinLibrary.profileForTests = new SkinLibrary.Profile(null, false, List.of(
                    new SkinLibrary.Cape("2340c0e0-3dd2-4a11-b15a-8b33c2a7e9e3", "Migrator",
                            "http://textures.minecraft.net/texture/2340c0e03dd24a11b15a8b33c2a7e9e32abb2051b2481d0ba7defd635ca7a933", true)));
            try {
                Path drop = Files.createTempDirectory("evade-skin-drop");
                String[] names = {"Knight", "Ranger", "Builder", "Scout", "Pilot"};
                for (int i = 0; i < names.length; i++) Files.write(drop.resolve(names[i] + ".png"), skin(i, i % 2 == 1, false));
                Files.write(drop.resolve("Old school.png"), skin(5, false, true));
                for (String n : names) SkinLibrary.importFile(drop.resolve(n + ".png"));
                SkinLibrary.importFile(drop.resolve("Old school.png"));
                check(SkinLibrary.all().size() == 6, "Skin Library: 6 PNG skins import");
                SkinLibrary.importFile(drop.resolve("Knight.png"));
                check(SkinLibrary.all().size() == 6, "Skin Library: the same image imported twice is kept once");
                check(SkinLibrary.all().get(0).name().equals("Knight"), "Skin Library: re-importing moves a skin to the top");
                boolean slimOk = true;
                for (SkinLibrary.Skin s : SkinLibrary.all()) {
                    boolean want = s.name().equals("Ranger") || s.name().equals("Scout");
                    if (s.slim() != want) slimOk = false;
                }
                check(slimOk, "Skin Library: slim arms are guessed from the image");
                // A 128 x 128 picture and a text file are refused with plain words.
                try (NativeImage big = new NativeImage(128, 128, true)) {
                    big.writeToFile(drop.resolve("big.png"));
                }
                String why = "";
                try { SkinLibrary.importFile(drop.resolve("big.png")); } catch (SkinLibrary.SkinException e) { why = e.getMessage(); }
                check(why.contains("64 x 64") && why.contains("128 x 128"), "Skin Library: a wrong-size image is refused, saying why (" + why + ")");
                Files.writeString(drop.resolve("notes.png"), "not an image at all, just some words to fill the file up");
                why = "";
                try { SkinLibrary.importFile(drop.resolve("notes.png")); } catch (SkinLibrary.SkinException e) { why = e.getMessage(); }
                check(why.contains("isn't a PNG"), "Skin Library: a file that isn't a PNG is refused (" + why + ")");
                // Old 64 x 32 skins become 64 x 64, left arm mirrored from the right.
                try (NativeImage old = NativeImage.read(skin(5, false, true)); NativeImage up = SkinLibrary.legacyToModern(NativeImage.read(skin(5, false, true)))) {
                    check(up.getHeight() == 64 && up.getPixel(32 + 4, 52) == old.getPixel(40 + 4 + 3, 20),
                            "Skin Library: an old 64 x 32 skin gets the 64 x 64 layout");
                }
                // Restart: the library is read back from disk.
                SkinLibrary.resetForTests();
                check(SkinLibrary.all().size() == 6, "Skin Library: skins survive a restart");
            } catch (Exception e) {
                throw new AssertionError("FAILED: Skin Library import: " + e, e);
            }
            // Mojang's answers.
            String services = "{\"id\":\"x\",\"name\":\"Steve\",\"skins\":[{\"id\":\"a\",\"state\":\"INACTIVE\",\"url\":\"http://textures.minecraft.net/texture/old\",\"variant\":\"CLASSIC\"},"
                    + "{\"id\":\"b\",\"state\":\"ACTIVE\",\"url\":\"http://textures.minecraft.net/texture/new\",\"variant\":\"SLIM\"}],"
                    + "\"capes\":[{\"id\":\"c1\",\"state\":\"INACTIVE\",\"url\":\"u1\",\"alias\":\"Migrator\"},{\"id\":\"c2\",\"state\":\"ACTIVE\",\"url\":\"u2\",\"alias\":\"Vanilla\"}]}";
            SkinLibrary.Profile p = SkinLibrary.parseProfile(services);
            check(p.skinUrl().endsWith("/new") && p.slim() && p.capes().size() == 2 && p.activeCape().alias().equals("Vanilla"),
                    "Skin Library: Mojang's profile gives the active skin, arms and capes");
            String tex = Base64.getEncoder().encodeToString(("{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/abc\",\"metadata\":{\"model\":\"slim\"}}}}").getBytes(StandardCharsets.UTF_8));
            String[] t = SkinLibrary.texturesOf("{\"id\":\"x\",\"name\":\"Alex\",\"properties\":[{\"name\":\"textures\",\"value\":\"" + tex + "\"}]}");
            check(t != null && t[0].endsWith("/abc") && "slim".equals(t[1]), "Skin Library: a player's skin is read from their public profile");
            check(SkinLibrary.mojangError(429, "").getMessage().contains("Wait a moment")
                    && SkinLibrary.mojangError(401, "").getMessage().contains("sign-in"), "Skin Library: Mojang's errors are put in plain words");
            String refused = "";
            try { SkinLibrary.download("https://evil.example.com/skin.png").join(); } catch (Exception e) { refused = SkinLibrary.message(e); }
            check(refused.contains("only downloaded from Mojang"), "Skin Library: skins are only ever downloaded from Mojang's texture server");
        });

        // A real player's skin by name, from Mojang (soft: the container may be offline).
        boolean online;
        try {
            SkinLibrary.Skin jeb = SkinLibrary.importPlayer("jeb_").get(20, java.util.concurrent.TimeUnit.SECONDS);
            online = jeb != null;
            check(jeb != null && jeb.name().equals("jeb_"), "Skin Library: a player's skin is added by name");
        } catch (Exception e) {
            online = false;
            EvadeClient.LOG.info("[gametest] Skin Library: skipped the by-name look-up (offline?): {}", SkinLibrary.message(e));
        }
        EvadeClient.LOG.info("[gametest] Skin Library: online look-up {}", online ? "ran" : "skipped");

        ctx.getInput().resizeWindow(1920, 1080);
        ctx.runOnClient(c -> { c.options.guiScale().set(2); c.resizeDisplay(); c.setScreen(new SkinLibraryScreen(null)); });
        ctx.getInput().setCursorPos(10, 10);
        ctx.waitTicks(40);
        ctx.takeScreenshot("skins-library");
        // Hover the second card: it turns round to show the back.
        ctx.runOnClient(c -> {});
        ctx.getInput().setCursorPos(1920 / 2 - 200, 1080 / 2 + 40);
        ctx.waitTicks(30);
        ctx.takeScreenshot("skins-library-hover");
        // Typing a player's name offers to add their skin.
        ctx.runOnClient(c -> ((SkinLibraryScreen) c.screen).searchForTests("Notch"));
        ctx.getInput().setCursorPos(10, 10);
        ctx.waitTicks(10);
        ctx.takeScreenshot("skins-library-by-name");
        ctx.runOnClient(c -> ((SkinLibraryScreen) c.screen).searchForTests(""));

        // Wear one: your own player shows it at once.
        ctx.runOnClient(c -> {
            SkinLibrary.Skin knight = null;
            for (SkinLibrary.Skin s : SkinLibrary.all()) if (s.name().equals("Ranger")) knight = s;
            ((SkinLibraryScreen) c.screen).wearForTests(knight);
        });
        ctx.waitTicks(10);
        ctx.takeScreenshot("skins-library-wearing");
        ctx.runOnClient(c -> {
            var skin = c.player.getSkin();
            check(skin.body().texturePath().getPath().startsWith("skins/worn_"), "Skin Library: your own player wears the new skin at once");
            check(skin.model() == net.minecraft.world.entity.player.PlayerModelType.SLIM, "Skin Library: with the arms you chose");
            c.setScreen(null);
            c.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
        });
        ctx.waitTicks(20);
        ctx.takeScreenshot("skins-worn-in-game");
        ctx.runOnClient(c -> {
            c.options.setCameraType(CameraType.FIRST_PERSON);
            SkinLibrary.resetForTests();
            SkinLibrary.offlineForTests = false;
            SkinLibrary.dirForTests = null;
            SkinLibrary.profileForTests = null;
            check(c.player.getSkin().body().texturePath().getPath().startsWith("skins/worn_") == false, "Skin Library: other skins are untouched once reset");
        });
    }

    /** Quick mode: a world, then the checks above. */
    static void quick(ClientGameTestContext ctx) {
        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            sp.getClientWorld().waitForChunksRender();
            sp.getServer().runCommand("time set day");
            ctx.waitTicks(20);
            run(ctx, sp);
            CloudSyncTest.run(ctx);
            CloudSyncTest.profileGameSettings(ctx);
            CloudSyncTest.minimalMode(ctx);
            CloudSyncTest.otherCapes(ctx);
        }
        ctx.runOnClient(c -> c.setScreen(new net.minecraft.client.gui.screens.TitleScreen()));
        ctx.waitTicks(3);
    }
}
