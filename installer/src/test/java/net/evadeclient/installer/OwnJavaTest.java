package net.evadeclient.installer;

import net.evadeclient.clips.core.OwnJava;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Evade moves off the Minecraft Launcher's Java so it never blocks that Java's updates (2 Dec 2026). */
class OwnJavaTest {
    @Test
    void knowsTheMinecraftLaunchersJava() {
        assertTrue(OwnJava.borrowed(Path.of("C:\\Users\\me\\AppData\\Local\\Packages\\Microsoft.4297127D64EC6_8wekyb3d8bbwe\\LocalCache\\Local\\runtime\\java-runtime-delta\\windows-x64\\java-runtime-delta")));
        assertTrue(OwnJava.borrowed(Path.of("C:\\Users\\me\\AppData\\Roaming\\.minecraft\\runtime\\java-runtime-delta\\windows-x64\\java-runtime-delta")));
        assertTrue(OwnJava.borrowed(Path.of("C:\\Users\\me\\AppData\\Roaming\\.minecraft\\runtime\\java-runtime-epsilon\\windows-x64\\java-runtime-epsilon"))); // Minecraft 26
        assertTrue(OwnJava.borrowed(Path.of("C:\\XboxGames\\Minecraft Launcher\\runtime\\java-runtime-gamma\\windows-x64\\java-runtime-gamma")));
        assertFalse(OwnJava.borrowed(Path.of("C:\\Users\\me\\AppData\\Local\\EvadeJava")));
        assertFalse(OwnJava.borrowed(Path.of("C:\\Program Files\\Eclipse Adoptium\\jdk-21.0.5")));
    }

    @Test
    void restartKeepsOptionsAndArguments() {
        List<String> cmd = OwnJava.command("C:\\J\\bin\\javaw.exe",
                List.of("-Dlaunch4j.exefile=C:\\Evade\\Evade-Installer.exe", "-Xmx512m", "-Devade.ownJava=child", "-javaagent:x.jar"),
                "C:\\Evade\\Evade-Installer.exe", "net.evadeclient.installer.EvadeInstaller", new String[]{"--minimized"});
        assertEquals(List.of("C:\\J\\bin\\javaw.exe", "-Dlaunch4j.exefile=C:\\Evade\\Evade-Installer.exe", "-Xmx512m",
                "-Devade.ownJava=child", "-cp", "C:\\Evade\\Evade-Installer.exe", "net.evadeclient.installer.EvadeInstaller", "--minimized"), cmd);
    }

    @Test
    void copiesOnceAndReplacesACutShortCopy(@TempDir Path dir) throws Exception {
        Path src = dir.resolve("runtime");
        Files.createDirectories(src.resolve("bin"));
        Files.writeString(src.resolve("bin").resolve("awt.dll"), "a");
        Files.writeString(src.resolve("release"), "JAVA_VERSION=\"21\"");
        Path target = dir.resolve("EvadeJava");
        Files.createDirectories(target.resolve("bin")); // cut short: no marker
        assertEquals(target, OwnJava.ensureCopy(src, target));
        assertTrue(OwnJava.finished(target));
        assertEquals("a", Files.readString(target.resolve("bin").resolve("awt.dll")));
        assertFalse(Files.exists(dir.resolve("EvadeJava.part")));
        Files.writeString(src.resolve("bin").resolve("awt.dll"), "b");
        assertEquals(target, OwnJava.ensureCopy(src, target)); // already there: not copied again
        assertEquals("a", Files.readString(target.resolve("bin").resolve("awt.dll")));
    }
}
