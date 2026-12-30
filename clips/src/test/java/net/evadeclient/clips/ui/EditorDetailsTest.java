package net.evadeclient.clips.ui;

import net.evadeclient.clips.core.Clip;
import net.evadeclient.clips.core.Settings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The editor's Title, Game and Tags boxes only change a clip when someone typed in them. */
class EditorDetailsTest {
    @TempDir Path dir;

    private App app;
    private Clip a, b;

    @org.junit.jupiter.api.AfterEach
    void close() {
        if (app != null) app.shutdown();
        Settings.overrideAppDir(null);
    }

    private EditorPanel editor() throws Exception {
        Settings.overrideAppDir(dir.resolve("app"));
        Settings s = new Settings();
        s.clipsFolder = Files.createDirectories(dir.resolve("clips")).toString();
        s.controlServer = false;
        s.playSound = false;
        app = new App(s);
        a = clip("a");
        b = clip("b");
        Theme.install();
        EditorPanel[] e = new EditorPanel[1];
        SwingUtilities.invokeAndWait(() -> e[0] = new EditorPanel(app));
        return e[0];
    }

    private static Clip clip(String id) {
        Clip c = new Clip();
        c.id = id;
        c.file = id + ".mp4";
        c.title = "Old " + id;
        c.game = "Minecraft";
        c.tags = new ArrayList<>(List.of("kill"));
        c.duration = 5;
        return c;
    }

    @Test
    void aRenameInTheLibraryIsNotUndoneByTheEditor() throws Exception {
        EditorPanel e = editor();
        SwingUtilities.invokeAndWait(() -> {
            e.open(a);
            e.close();
            // back in the library: renamed and tagged there
            a.title = "New name";
            a.tags = new ArrayList<>(List.of("kill", "clutch"));
            e.open(b);
        });
        assertEquals("New name", a.title);
        assertEquals(List.of("kill", "clutch"), a.tags);
    }

    @Test
    void whatIsTypedInTheEditorIsKept() throws Exception {
        EditorPanel e = editor();
        SwingUtilities.invokeAndWait(() -> {
            e.open(a);
            a.tags.add("highlights"); // the highlight finder finished meanwhile
            type(e, "titleField", "Typed");
            e.open(b);
        });
        assertEquals("Typed", a.title);
        assertEquals(List.of("kill", "highlights"), a.tags);
        assertEquals("Old b", b.title);
    }

    private static void type(EditorPanel e, String field, String text) {
        try {
            var f = EditorPanel.class.getDeclaredField(field);
            f.setAccessible(true);
            ((JTextField) f.get(e)).setText(text);
        } catch (ReflectiveOperationException x) { throw new AssertionError(x); }
    }
}
