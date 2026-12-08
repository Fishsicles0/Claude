package net.evadeclient.installer;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The release list's "testedMods" pins other people's mods to the builds Evade's tests passed with. */
class TestedModsTest {
    private static JsonObject site(String json) { return JsonParser.parseString(json).getAsJsonObject(); }

    @Test
    void readsThePinsForThisMinecraftVersionOnly() {
        JsonObject s = site("{\"testedMods\":{\"1.21.11\":{\"sodium\":\"mc1.21.11-0.8.14-fabric\",\"iris\":\"1.10.8+1.21.11-fabric\"},"
                + "\"26.3\":{\"sodium\":\"other\"}}}");
        Map<String, String> m = InstallerCore.testedMods(s, "1.21.11");
        assertEquals("mc1.21.11-0.8.14-fabric", m.get("sodium"));
        assertEquals("1.10.8+1.21.11-fabric", m.get("iris"));
        assertEquals("other", InstallerCore.testedMods(s, "26.3").get("sodium"));
    }

    @Test
    void oldOrBrokenListsPinNothing() {
        assertTrue(InstallerCore.testedMods(site("{}"), "1.21.11").isEmpty());
        assertTrue(InstallerCore.testedMods(site("{\"testedMods\":5}"), "1.21.11").isEmpty());
        assertTrue(InstallerCore.testedMods(site("{\"testedMods\":{\"1.21.11\":{\"../x\":\"1\",\"ok\":{}}}}"), "1.21.11").isEmpty());
        assertTrue(InstallerCore.testedMods(null, "1.21.11").isEmpty());
    }

    @Test
    void findsTheSlugInAModrinthUrl() {
        assertEquals("sodium", InstallerCore.slugOf("https://api.modrinth.com/v2/project/sodium/version?game_versions=x"));
        assertNull(InstallerCore.slugOf("https://example.com/"));
        assertNull(InstallerCore.slugOf(null));
    }

    @Test
    void showsSodiumVersionsTheWayPlayersKnowThem() {
        assertEquals("0.8.14", InstallerCore.sodiumShort("mc1.21.11-0.8.14-fabric"));
        assertEquals("0.6.13", InstallerCore.sodiumShort("0.6.13+mc1.21.11"));
        assertEquals("—", InstallerCore.sodiumShort(null));
    }
}
