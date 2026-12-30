package com.evadenetwork.discord;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class LfgAndLinkingTest {
    private static final List<String> BLOCKED = List.of("badword");

    @Test
    void ordinaryNotesPass() {
        for (String n : List.of("", "NoDebuff, NA east, 9 PM", "sumo 3-5 rounds", "looking 4 a chill team, I play 2.5h a day", "ping 40ms @ EU"))
            assertNull(Lfg.problem(n, BLOCKED), n);
    }

    @Test
    void linksBlockedWordsAndLongNotesDoNot() {
        for (String n : List.of("join discord.gg/abc", "https://x.test", "play.other.net", "1.2.3.4", "b4dw0rd", "b a d w o r d", "BADDWORD", "x".repeat(101)))
            assertNotNull(Lfg.problem(n, BLOCKED), n);
    }

    @Test
    void aCallShowsWhoIsIn() {
        String d = Lfg.embed(Lfg.Kind.DUEL, "1", "Jxmp", "*sumo*", List.of("2", "3"), 1000, false).build().getDescription();
        assertTrue(d.contains("<@1>") && d.contains("<@2>, <@3>") && d.contains("Jxmp") && d.contains("\\*sumo\\*"), d);
    }

    @Test
    void codesCannotBeGuessed() {
        Map<String, long[]> t = new HashMap<>();
        for (int i = 0; i < 5; i++) assertTrue(Linking.mayTry(t, "a", 1000 + i));
        assertFalse(Linking.mayTry(t, "a", 2000));
        assertTrue(Linking.mayTry(t, "b", 2000));
        assertTrue(Linking.mayTry(t, "a", 2000 + 11 * 60_000));
    }
}
