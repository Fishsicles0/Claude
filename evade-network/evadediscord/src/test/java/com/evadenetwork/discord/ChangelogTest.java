package com.evadenetwork.discord;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** #changelog after an update that skipped versions: one complete post per version, oldest first. */
class ChangelogTest {
    private static final List<String> FILE = """
            # Notes

            ## 2.0.7 | Newest

            - c1
            ### Fixes
            - c2

            ## 2.0.6

            ## 2.0.5 | Middle
            - b1

            ## 2.0.4 | Running now
            - a1

            ## 2.0.3 | Old
            - z1
            """.lines().toList();

    private static List<String> titles(String version, String was) {
        return Changelog.read(FILE, version, was).stream().map(Changelog.Notes::title).toList();
    }

    @Test
    void eachSkippedVersionIsItsOwnPostOldestFirst() {
        var l = Changelog.read(FILE, "2.0.7", "2.0.4");
        assertEquals(List.of("Middle", "Newest"), l.stream().map(Changelog.Notes::title).toList());
        assertEquals(List.of("• b1"), l.get(0).lines());
        assertEquals(List.of("• c1", "\n**Fixes**", "• c2"), l.get(1).lines());
    }

    @Test
    void unknownOrNewerVersionBeforeMeansOnlyItsOwnNotes() {
        assertEquals(List.of("Newest"), titles("2.0.7", null));
        assertEquals(List.of("Newest"), titles("2.0.7", "1.0.0"));
        assertEquals(List.of("Running now"), titles("2.0.4", "2.0.7"));
    }

    @Test
    void nothingToPostWithoutNotes() {
        assertEquals(List.of(), titles("2.0.6", "2.0.5"));
        assertEquals(List.of(), titles("9.9", "2.0.4"));
    }
}
