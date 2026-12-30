package net.evadeclient.clips.ui;

import net.evadeclient.clips.core.EditPresets;
import net.evadeclient.clips.core.Settings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JComboBox;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Settings' "Auto-edit automatic clips" follows the presets saved and deleted in the editor. */
class AutoEditListTest {
    @TempDir Path dir;

    @AfterEach void reset() { Settings.overrideAppDir(null); }

    @Test
    void showsPresetsSavedSinceItWasMade() throws Exception {
        Settings.overrideAppDir(dir);
        JComboBox<String> box = new JComboBox<>();
        int[] chosen = {0};
        SettingsPanel.fillAutoEdit(box, "");
        box.addActionListener(e -> chosen[0]++);
        int before = box.getItemCount();
        assertEquals("Off", box.getSelectedItem());

        EditPresets.Preset p = EditPresets.builtIns().get(0);
        p.name = "My own style";
        EditPresets.save(p);
        SettingsPanel.fillAutoEdit(box, "My own style");
        assertEquals(before + 1, box.getItemCount());
        assertEquals("My own style", box.getSelectedItem());
        assertEquals(0, chosen[0], "filling the list isn't a choice");

        SettingsPanel.fillAutoEdit(box, "Deleted one");
        assertEquals("Off", box.getSelectedItem());
    }
}
