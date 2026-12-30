package net.evadeclient.installer;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

/** Files a power cut or a failing drive left cut short are noticed, and the player's own mods are left alone. */
class DamagedFilesTest {
    @TempDir Path game;

    private Path jar(String name) throws Exception {
        Path f = Files.createDirectories(game.resolve("mods")).resolve(name);
        try (var z = new ZipOutputStream(Files.newOutputStream(f))) {
            z.setComment("made for a test");
            z.putNextEntry(new ZipEntry("fabric.mod.json"));
            z.write(new byte[5000]);
            z.closeEntry();
        }
        return f;
    }

    private static void cut(Path f) throws Exception { Files.write(f, java.util.Arrays.copyOf(Files.readAllBytes(f), (int) Files.size(f) / 2)); }

    @Test
    void damagedAndMissingFiles() throws Exception {
        JsonObject m = JsonParser.parseString("{\"addedFiles\":[\"Sodium.jar\"]}").getAsJsonObject();
        Path evade = jar("evade-client-1.jar"), sodium = jar("Sodium.jar"), theirs = jar("my-mod.jar");
        assertNull(InstallerCore.brokenFile(game, m));
        cut(theirs);
        assertNull(InstallerCore.brokenFile(game, m));
        cut(sodium);
        assertEquals("Sodium.jar is damaged", InstallerCore.brokenFile(game, m));
        Files.move(sodium, sodium.resolveSibling("Sodium.jar.disabled"));
        assertNull(InstallerCore.brokenFile(game, m));
        Files.write(evade, new byte[(int) Files.size(evade)]);
        assertEquals("evade-client-1.jar is damaged", InstallerCore.brokenFile(game, m));
        Files.delete(evade);
        assertTrue(InstallerCore.brokenFile(game, m).contains("missing"));
    }

    @Test
    void aFailedUpdatePlaysTheInstalledVersionOnlyWhenItsWhole() throws Exception {
        Path mc = game.resolve("mc");
        String id = InstallerCore.versionId("1.21.11");
        Path version = Files.createDirectories(mc.resolve("versions").resolve(id)).resolve(id + ".json");
        Path evade = jar("evade-client-1.jar");
        Files.writeString(game.resolve("evade-install.json"), "{\"evade\":\"1\",\"minecraft\":\"1.21.11\"}");
        assertFalse(InstallerCore.playable(mc, game, "1.21.11"));
        Files.writeString(version, "{\"mainClass\":\"x\"}");
        assertTrue(InstallerCore.playable(mc, game, "1.21.11"));
        assertFalse(InstallerCore.playable(mc, game, "26.3"));
        cut(evade);
        assertFalse(InstallerCore.playable(mc, game, "1.21.11"));

        assertTrue(InstallerCore.connectionTrouble(new java.io.IOException("Couldn't reach Fabric (meta.fabricmc.net)")));
        assertTrue(InstallerCore.connectionTrouble(new java.io.IOException("x", new java.net.ConnectException())));
        assertFalse(InstallerCore.connectionTrouble(new java.nio.file.AccessDeniedException("mods/evade.jar")));
        assertFalse(InstallerCore.connectionTrouble(new java.io.IOException("There isn't enough space on the drive for x")));
    }
}
