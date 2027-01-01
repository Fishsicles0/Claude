package com.evadenetwork.discord;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GameChatTest {
    @Test
    void staffAlwaysMayWrite() {
        assertNull(GameChat.refusal(true, false, null));
        assertNull(GameChat.refusal(true, true, true));
    }

    @Test
    void linkedPlayersWithoutAPunishmentMayWrite() {
        assertNull(GameChat.refusal(false, true, false));
    }

    @Test
    void mutedOrBannedPlayersMayNot() {
        assertTrue(GameChat.refusal(false, true, true).contains("muted or banned"));
    }

    @Test
    void notLinkedMeansNoGameChat() {
        assertTrue(GameChat.refusal(false, false, false).contains("link"));
    }

    @Test
    void holdsTheMessageWhenThePunishmentsCannotBeRead() {
        assertNotNull(GameChat.refusal(false, true, null));
    }
}
