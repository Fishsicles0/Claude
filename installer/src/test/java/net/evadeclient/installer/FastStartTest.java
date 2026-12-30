package net.evadeclient.installer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class FastStartTest {
    private static final Path VM = Path.of("bin", "server");

    /** A stand-in for Java that writes the file it's told to (or fails). */
    private static Path fakeJava(Path home, String body) throws Exception {
        Files.createDirectories(home.resolve(VM));
        Path exe = home.resolve("bin").resolve("java");
        Files.writeString(exe, "#!/bin/sh\n" + body + "\n");
        assertTrue(exe.toFile().setExecutable(true));
        return exe;
    }

    @Test
    void makesTheArchiveOnceInEvadesOwnJava(@TempDir Path dir) throws Exception {
        org.junit.jupiter.api.Assumptions.assumeFalse(InstallerCore.WINDOWS);
        fakeJava(dir, "for a in \"$@\"; do case \"$a\" in -XX:SharedArchiveFile=*) echo ok > \"${a#*=}\";; esac; done");
        assertTrue(FastStart.prepare(dir, dir, "java", VM));
        assertTrue(Files.isRegularFile(dir.resolve(VM).resolve("classes.jsa")));
        assertFalse(FastStart.prepare(dir, dir, "java", VM), "made once, then left alone");
    }

    @Test
    void neverTouchesAnotherJava(@TempDir Path dir) throws Exception {
        Path minecraft = dir.resolve("java-runtime-delta"), own = dir.resolve("EvadeJava");
        Files.createDirectories(minecraft.resolve(VM));
        Files.createDirectories(own);
        assertFalse(FastStart.prepare(minecraft, own, "java", VM));
        try (var l = Files.list(minecraft.resolve(VM))) { assertEquals(0, l.count()); }
    }

    @Test
    void aFailedRunLeavesNothingBehind(@TempDir Path dir) throws Exception {
        org.junit.jupiter.api.Assumptions.assumeFalse(InstallerCore.WINDOWS);
        fakeJava(dir, "for a in \"$@\"; do case \"$a\" in -XX:SharedArchiveFile=*) echo half > \"${a#*=}\";; esac; done; exit 1");
        assertFalse(FastStart.prepare(dir, dir, "java", VM));
        try (var l = Files.list(dir.resolve(VM))) { assertEquals(0, l.count()); }
    }

    @Test
    void anArchiveFromAnotherCopyIsMadeAgain(@TempDir Path dir) throws Exception {
        Path jsa = dir.resolve("EvadeLauncher.jsa"), exe = Files.writeString(dir.resolve("Evade.exe"), "one");
        assertFalse(FastStart.renew(jsa, exe)); // first run: Java makes it at the end
        Files.writeString(jsa, "classes");
        assertFalse(FastStart.renew(jsa, exe));
        assertTrue(Files.exists(jsa), "from this copy: kept");
        Files.writeString(exe, "a newer launcher");
        assertTrue(FastStart.renew(jsa, exe));
        assertFalse(Files.exists(jsa), "from before the update: goes");
        assertFalse(FastStart.renew(jsa, exe));
        Files.writeString(jsa, "new classes");
        assertFalse(FastStart.renew(jsa, exe));
        assertTrue(Files.exists(jsa));
    }
}
