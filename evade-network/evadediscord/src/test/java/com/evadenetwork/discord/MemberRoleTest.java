package com.evadenetwork.discord;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MemberRoleTest {
    private static final String MEMBER = "10";
    private static final List<String> NOT_FOR = List.of("1", "2"); // Admin, Owner

    @Test
    void someoneNewGetsIt() {
        assertTrue(MemberRole.needs(false, List.of(), MEMBER, NOT_FOR));
    }

    @Test
    void boostersAndPeopleWithPingRolesGetItToo() {
        assertTrue(MemberRole.needs(false, List.of("20", "30"), MEMBER, NOT_FOR));
    }

    @Test
    void notTwice() {
        assertFalse(MemberRole.needs(false, List.of("20", MEMBER), MEMBER, NOT_FOR));
    }

    @Test
    void adminsOwnersAndBotsDoNot() {
        assertFalse(MemberRole.needs(false, List.of("20", "1"), MEMBER, NOT_FOR));
        assertFalse(MemberRole.needs(false, List.of("2"), MEMBER, NOT_FOR));
        assertFalse(MemberRole.needs(true, List.of(), MEMBER, NOT_FOR));
    }
}
