package net.evadeclient.clips.ui;

import net.evadeclient.clips.core.EditSpec;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Which part a drag on the timeline trims. */
class TimelineEdgeTest {
    @Test
    void bothPartsCanBeTrimmedAtACut() {
        Timeline t = new Timeline();
        t.setSize(1024, 140);
        EditSpec e = EditSpec.whole(10);
        assertTrue(e.splitAt(5));
        t.setClip(10, e, List.of(), null, 0);
        int cut = (int) Math.round(t.xAt(5));
        assertArrayEquals(new int[]{0, 1}, t.edgeAt(cut - 3), "left of the cut: the left part's end");
        assertArrayEquals(new int[]{1, 0}, t.edgeAt(cut + 3), "right of the cut: the right part's start");
        assertArrayEquals(new int[]{0, 0}, t.edgeAt((int) t.xAt(0) + 2));
        assertArrayEquals(new int[]{1, 1}, t.edgeAt((int) t.xAt(10) - 2));
        assertNull(t.edgeAt(cut + 40));
    }
}
