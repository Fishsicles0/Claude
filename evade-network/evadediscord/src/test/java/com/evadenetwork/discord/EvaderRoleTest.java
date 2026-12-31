package com.evadenetwork.discord;

import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class EvaderRoleTest {
    private static final UUID A = new UUID(0, 1), B = new UUID(0, 2), C = new UUID(0, 3);
    private static final Map<String, UUID> LINKED = Map.of("10", A, "20", B);

    public static class NewHcf {
        public Map<UUID, Integer> storeRanks() {
            return Map.of(A, 3, B, 2);
        }
    }

    public static class BrokenHcf {
        public Map<UUID, Integer> storeRanks() {
            throw new IllegalStateException("not loaded yet");
        }
    }

    @Test
    void readsTheRanksFromEvadeHcf() {
        assertEquals(Map.of(A, 3, B, 2), EvaderRole.ranks(new NewHcf()));
    }

    @Test
    void anOlderOrMissingOrFailingEvadeHcfIsUnknownNotEmpty() {
        assertNull(EvaderRole.ranks(new Object()));
        assertNull(EvaderRole.ranks(null));
        assertNull(EvaderRole.ranks(new BrokenHcf()));
    }

    @Test
    void onlyLinkedEvadersAreWanted() {
        assertEquals(Set.of("10"), EvaderRole.wanted(Map.of(A, 3, B, 2, C, 3), LINKED));
    }

    @Test
    void givesToThoseInTheDiscordWhoLackIt() {
        assertEquals(Set.of("10"), EvaderRole.give(Set.of("10", "20", "30"), Set.of("10", "20"), Set.of("20")));
    }

    @Test
    void takesOnlyWhatItGave() {
        // 10 is still an Evader, 20 no longer is, 40 got the role by hand
        assertEquals(Set.of("20"), EvaderRole.take(Set.of("10", "20"), Set.of("10")));
    }

    @Test
    void someoneWhoUnlinksLosesIt() {
        assertEquals(Set.of("10"), EvaderRole.take(Set.of("10"), EvaderRole.wanted(Map.of(A, 3), Map.of("20", B))));
    }
}
