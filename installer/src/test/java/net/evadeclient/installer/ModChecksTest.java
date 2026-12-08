package net.evadeclient.installer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

/** Mod checks read fabric.mod.json from real jars and find missing, switched-off, clashing and doubled mods. */
class ModChecksTest {
    private static Path jar(Path dir, String file, String json) throws Exception {
        Path p = dir.resolve(file);
        try (OutputStream o = Files.newOutputStream(p); ZipOutputStream z = new ZipOutputStream(o)) {
            z.putNextEntry(new ZipEntry("fabric.mod.json"));
            z.write(json.getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
        }
        return p;
    }

    @Test
    void readsJars(@TempDir Path dir) throws Exception {
        Path p = jar(dir, "a.jar", "{\"id\":\"alpha\",\"name\":\"Alpha\",\"provides\":[\"alpha-api\"],\"depends\":{\"fabricloader\":\"*\",\"beta\":\"*\"},"
                + "\"breaks\":{\"gamma\":\"*\"},\"license\":[\"MIT\"]}");
        ModChecks.Meta m = ModChecks.read(p);
        assertEquals("alpha", m.id());
        assertEquals("Alpha", m.name());
        assertEquals(Set.of("alpha-api"), m.provides());
        assertEquals(Set.of("fabricloader", "beta"), m.depends());
        assertEquals(Set.of("gamma"), m.breaks());
        assertEquals("MIT", m.license());
        Path notMod = dir.resolve("x.jar");
        Files.writeString(notMod, "not a zip");
        assertNull(ModChecks.read(notMod));
    }

    @Test
    void findsProblems(@TempDir Path dir) throws Exception {
        Map<Path, ModChecks.Meta> metas = new LinkedHashMap<>();
        Path a = jar(dir, "a.jar", "{\"id\":\"alpha\",\"depends\":{\"minecraft\":\"*\",\"beta\":\"*\",\"delta\":\"*\"},\"breaks\":{\"gamma\":\"*\"}}");
        Path b = jar(dir, "b.jar", "{\"id\":\"beta\"}");
        Path g = jar(dir, "g.jar", "{\"id\":\"gamma\"}");
        Path g2 = jar(dir, "g2.jar", "{\"id\":\"gamma\"}");
        for (Path p : List.of(a, b, g, g2)) metas.put(p, ModChecks.read(p));
        // beta is switched off; delta isn't installed; gamma is there twice and alpha breaks with it
        List<ModChecks.Problem> ps = ModChecks.check(metas, Set.of(a, g, g2), Map.of("delta", "DDDDDDDD"));
        assertTrue(ps.stream().anyMatch(p -> p.kind() == ModChecks.Kind.MISSING && "delta".equals(p.needId()) && "DDDDDDDD".equals(p.projectId())), ps.toString());
        assertTrue(ps.stream().anyMatch(p -> p.kind() == ModChecks.Kind.SWITCHED_OFF && "beta".equals(p.needId())), ps.toString());
        assertTrue(ps.stream().anyMatch(p -> p.kind() == ModChecks.Kind.BREAKS), ps.toString());
        assertTrue(ps.stream().anyMatch(p -> p.kind() == ModChecks.Kind.DUPLICATE), ps.toString());
        assertTrue(ps.stream().noneMatch(p -> "minecraft".equals(p.needId())), "built-in ids are never missing");
        // all fine once beta is on, delta is gone and one gamma remains (alpha no longer breaks with it: no gamma)
        Map<Path, ModChecks.Meta> ok = new LinkedHashMap<>();
        Path a2 = jar(dir, "a2.jar", "{\"id\":\"alpha\",\"depends\":{\"beta\":\"*\"}}");
        ok.put(a2, ModChecks.read(a2));
        ok.put(b, metas.get(b));
        assertEquals(List.of(), ModChecks.check(ok, Set.of(a2, b), Map.of()));
    }

    @Test
    void knownConflictsAndOverlaps(@TempDir Path dir) throws Exception {
        Map<Path, ModChecks.Meta> metas = new LinkedHashMap<>();
        Path s = jar(dir, "s.jar", "{\"id\":\"sodium\"}");
        Path o = jar(dir, "o.jar", "{\"id\":\"optifabric\"}");
        Path z1 = jar(dir, "z1.jar", "{\"id\":\"zoomify\"}");
        Path z2 = jar(dir, "z2.jar", "{\"id\":\"ok_zoomer\"}");
        for (Path p : List.of(s, o, z1, z2)) metas.put(p, ModChecks.read(p));
        List<ModChecks.Problem> ps = ModChecks.check(metas, Set.of(s, o, z1, z2), Map.of());
        assertTrue(ps.stream().anyMatch(p -> p.kind() == ModChecks.Kind.BREAKS && p.mods().containsAll(List.of(s, o))), ps.toString());
        assertTrue(ps.stream().anyMatch(p -> p.kind() == ModChecks.Kind.OVERLAP && p.warning()), ps.toString());
    }

    @Test
    void breaksOnlyCountsInsideTheVersionRange(@TempDir Path dir) throws Exception {
        // Like Sodium: breaks fabric-api only below 0.140.0. With 0.141.6 installed there is no problem.
        Path s = jar(dir, "sodium.jar", "{\"id\":\"sodium\",\"name\":\"Sodium\",\"breaks\":{\"fabric-api\":\"<0.140.0\",\"oldmod\":[\"<1.0\",\">=3.0\"]}}");
        Path fapi = jar(dir, "fapi.jar", "{\"id\":\"fabric-api\",\"name\":\"Fabric API\",\"version\":\"0.141.6+1.21.11\"}");
        Path old = jar(dir, "old.jar", "{\"id\":\"oldmod\",\"version\":\"2.5\"}");
        Map<Path, ModChecks.Meta> metas = new LinkedHashMap<>();
        for (Path p : List.of(s, fapi, old)) metas.put(p, ModChecks.read(p));
        assertTrue(ModChecks.check(metas, Set.of(s, fapi, old), Map.of()).stream().noneMatch(p -> p.kind() == ModChecks.Kind.BREAKS));
        // An old Fabric API inside the range is still reported.
        Path fapiOld = jar(dir, "fapi-old.jar", "{\"id\":\"fabric-api\",\"name\":\"Fabric API\",\"version\":\"0.139.2+1.21.11\"}");
        Map<Path, ModChecks.Meta> metas2 = new LinkedHashMap<>();
        for (Path p : List.of(s, fapiOld)) metas2.put(p, ModChecks.read(p));
        assertTrue(ModChecks.check(metas2, Set.of(s, fapiOld), Map.of()).stream().anyMatch(p -> p.kind() == ModChecks.Kind.BREAKS));
        assertTrue(ModChecks.breaksVersion(List.of(">=3.0", "<1.0"), "0.9.1"));
        assertFalse(ModChecks.breaksVersion(List.of("<1.0.0"), "1.0.0"));
        assertTrue(ModChecks.breaksVersion(List.of("<1.0.0"), "1.0.0-beta.2"));
        assertTrue(ModChecks.breaksVersion(List.of("1.2.x"), "1.2.7"));
        assertFalse(ModChecks.breaksVersion(List.of(">=2.0 <3.0"), "3.1"));
    }

    @Test
    void versionClashFindsSodiumExtraOnANewerSodium(@TempDir Path dir) throws Exception {
        // Dec 8 2026: Sodium Extra 0.9.5 accepts only Sodium 0.8.14; Modrinth's newest Sodium was 0.8.15.
        Path extra = jar(dir, "extra.jar", "{\"id\":\"sodium-extra\",\"name\":\"Sodium Extra\",\"version\":\"0.9.5+mc1.21.11\","
                + "\"depends\":{\"sodium\":\"0.8.14+mc1.21.11\",\"minecraft\":\"1.21.11\"}}");
        Path s15 = jar(dir, "s15.jar", "{\"id\":\"sodium\",\"name\":\"Sodium\",\"version\":\"0.8.15+mc1.21.11\"}");
        Path s14 = jar(dir, "s14.jar", "{\"id\":\"sodium\",\"name\":\"Sodium\",\"version\":\"0.8.14+mc1.21.11\"}");
        List<ModChecks.Meta[]> bad = ModChecks.versionClashes(List.of(ModChecks.read(extra), ModChecks.read(s15)));
        assertEquals(1, bad.size());
        assertEquals("sodium-extra", bad.get(0)[0].id());
        assertEquals("sodium", bad.get(0)[1].id());
        assertTrue(ModChecks.versionClashes(List.of(ModChecks.read(extra), ModChecks.read(s14))).isEmpty());
        // Only mods that are there count: Sodium Extra alone is not a clash.
        assertTrue(ModChecks.versionClashes(List.of(ModChecks.read(extra))).isEmpty());
    }
}
