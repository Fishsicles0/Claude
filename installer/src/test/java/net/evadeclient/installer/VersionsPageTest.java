package net.evadeclient.installer;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.*;

/** The Versions page needs a picture for every version: a new version without one would show an empty card. */
class VersionsPageTest {
    @Test void everyVersionHasASharpPicture() throws Exception {
        for (GameVersions.Version v : GameVersions.ALL) {
            try (InputStream in = VersionsPage.class.getResourceAsStream("/evade/versions/" + v.id() + ".jpg")) {
                assertNotNull(in, "no picture for " + v.id());
                var img = ImageIO.read(in);
                assertEquals(960, img.getWidth(), v.id());
                assertEquals(540, img.getHeight(), v.id());
            }
        }
    }

    @Test void largeCardsAreVersionsEvadeHas() {
        assertEquals(3, GameVersions.LEADS.size());
        assertTrue(GameVersions.ALL.containsAll(GameVersions.LEADS));
    }
}
