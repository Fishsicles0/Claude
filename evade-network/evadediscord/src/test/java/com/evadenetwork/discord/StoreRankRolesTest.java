package com.evadenetwork.discord;

import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class StoreRankRolesTest {
    private static final UUID A = new UUID(0, 1), B = new UUID(0, 2), C = new UUID(0, 3), D = new UUID(0, 4);
    private static final Map<String, UUID> LINKED = Map.of("10", A, "20", B, "30", C);
    private static final Map<UUID, Integer> RANKS = Map.of(A, 3, B, 2, C, 1, D, 3);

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
        assertEquals(Map.of(A, 3, B, 2), StoreRankRoles.ranks(new NewHcf()));
    }

    @Test
    void anOlderOrMissingOrFailingEvadeHcfIsUnknownNotEmpty() {
        assertNull(StoreRankRoles.ranks(new Object()));
        assertNull(StoreRankRoles.ranks(null));
        assertNull(StoreRankRoles.ranks(new BrokenHcf()));
    }

    @Test
    void everyRankHasItsOwnRoleAndOnlyLinkedPlayersCount() {
        assertEquals(Set.of("30"), StoreRankRoles.wanted(RANKS, LINKED, 1));
        assertEquals(Set.of("20"), StoreRankRoles.wanted(RANKS, LINKED, 2));
        assertEquals(Set.of("10"), StoreRankRoles.wanted(RANKS, LINKED, 3));
    }

    @Test
    void anUpgradeMovesToTheNextRole() {
        Set<String> raiders = StoreRankRoles.wanted(Map.of(A, 2), LINKED, 1);
        assertEquals(Set.of("10"), StoreRankRoles.take(Set.of("10"), raiders));
        assertEquals(Set.of("10"), StoreRankRoles.wanted(Map.of(A, 2), LINKED, 2));
    }

    @Test
    void givesToThoseInTheDiscordWhoLackIt() {
        assertEquals(Set.of("10"), StoreRankRoles.give(Set.of("10", "20", "30"), Set.of("10", "20"), Set.of("20")));
    }

    @Test
    void takesOnlyWhatItGave() {
        // 10 still owns it, 20 no longer does, 40 got the role by hand
        assertEquals(Set.of("20"), StoreRankRoles.take(Set.of("10", "20"), Set.of("10")));
    }

    @Test
    void someoneWhoUnlinksLosesIt() {
        assertEquals(Set.of("10"), StoreRankRoles.take(Set.of("10"), StoreRankRoles.wanted(Map.of(A, 3), Map.of("20", B), 3)));
    }
}
