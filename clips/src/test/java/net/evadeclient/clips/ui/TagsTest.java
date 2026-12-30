package net.evadeclient.clips.ui;

import net.evadeclient.clips.core.Clip;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Editing the tags of several clips at once keeps the tags each one has on its own. */
class TagsTest {
    private static Clip clip(String... tags) {
        Clip c = new Clip();
        c.tags = new ArrayList<>(List.of(tags));
        return c;
    }

    @Test
    void onlyWhatWasAddedOrRemovedChanges() {
        List<Clip> clips = List.of(clip("kill", "arena"), clip("win", "arena"), clip("arena"));
        assertEquals("arena", LibraryPanel.sharedTags(clips), "the box starts with the tags they all have");
        LibraryPanel.retag(clips, "clutch, montage, clutch , ");
        assertEquals(List.of("kill", "clutch", "montage"), clips.get(0).tags);
        assertEquals(List.of("win", "clutch", "montage"), clips.get(1).tags);
        assertEquals(List.of("clutch", "montage"), clips.get(2).tags);
    }

    @Test
    void oneClipGetsExactlyWhatWasTyped() {
        List<Clip> one = List.of(clip("kill", "arena"));
        assertEquals("kill, arena", LibraryPanel.sharedTags(one));
        LibraryPanel.retag(one, "arena, best");
        assertEquals(List.of("arena", "best"), one.get(0).tags);
    }
}
