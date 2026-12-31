/*
 * Evade Server API - Copyright (c) 2026 Evade Client contributors
 * SPDX-License-Identifier: MIT (see LICENSE)
 */
package net.evadeclient.server;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BuildProofsTest {
    private static final String JAR = "11".repeat(32), OTHER = "22".repeat(32), NONCE = "ab".repeat(32);
    private static final UUID STEVE = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");
    private ServerMock server;
    private EvadePlugin plugin;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        server.addSimpleWorld("world");
        plugin = MockBukkit.load(EvadePlugin.class);
    }

    @AfterEach
    void tearDown() { MockBukkit.unmock(); }

    @Test
    void sameAnswerAsTheClient() { // the client's test checks BuildProof.answer against this same value
        assertEquals("9b248726a5cbd1b4339c3b9576bece868bf0d830a69007416cfbc59e43a0c35a", BuildProofs.expected(JAR, NONCE, STEVE, "3.10.0", true));
    }

    @Test
    void onlyTheRightJarPlayerNonceAndGuardMatch() {
        String mac = BuildProofs.expected(JAR, NONCE, STEVE, "3.10.0", true);
        assertTrue(BuildProofs.matches(List.of(OTHER, JAR), NONCE, STEVE, "3.10.0", true, mac));
        assertFalse(BuildProofs.matches(List.of(OTHER), NONCE, STEVE, "3.10.0", true, mac));
        assertFalse(BuildProofs.matches(List.of(JAR), "cd".repeat(32), STEVE, "3.10.0", true, mac));
        assertFalse(BuildProofs.matches(List.of(JAR), NONCE, UUID.randomUUID(), "3.10.0", true, mac));
        assertFalse(BuildProofs.matches(List.of(JAR), NONCE, STEVE, "3.10.0", false, mac));
        assertFalse(BuildProofs.matches(List.of(JAR), NONCE, STEVE, "3.10.0", true, ""));
    }

    @Test
    void readsThePublishedList() {
        assertEquals(Set.of(JAR, OTHER), BuildProofs.published("{\"sha256\":\"" + JAR + "\",\"versions\":{\"1.21.8\":{\"sha256\":\"" + OTHER
                + "\"},\"x\":{\"sha256\":\"nope\"}},\"installer\":{\"sha256\":\"" + "33".repeat(32) + "\"}}"));
    }

    @Test
    void anAnswerCountsOnce() {
        BuildProofs p = new BuildProofs();
        p.known(List.of(JAR));
        assertEquals(BuildCheck.NOT_ASKED, p.result(STEVE));
        String nonce = p.challenge(STEVE, "3.10.0").get("nonce").getAsString();
        assertEquals(BuildCheck.WAITING, p.result(STEVE));
        JsonObject a = new JsonObject();
        a.addProperty("nonce", nonce);
        a.addProperty("guard", true);
        a.addProperty("mac", BuildProofs.expected(JAR, nonce, STEVE, "3.10.0", true));
        assertEquals(BuildCheck.OFFICIAL, p.answer(STEVE, a));
        assertNull(p.answer(STEVE, a), "a second answer to the same question is ignored");
        assertNotEquals(nonce, p.challenge(STEVE, "3.10.0").get("nonce").getAsString());
        assertNull(p.answer(STEVE, a), "an old answer doesn't fit a new question");
    }

    @Test
    void askedAfterTheHelloAndNeverKicked() {
        PlayerMock steve = server.addPlayer("Steve");
        plugin.proofs().known(List.of(JAR));
        plugin.onPluginMessageReceived(EvadePlugin.HELLO_CHANNEL, steve,
                "{\"client\":\"evade\",\"version\":\"3.10.0\",\"api\":1,\"features\":[\"proof\",\"teamstatus\"]}".getBytes(StandardCharsets.UTF_8));
        assertEquals(BuildCheck.NOT_ASKED, EvadeApi.buildCheck(steve), "he isn't listening yet: the question would be lost");
        server.getPluginManager().callEvent(new org.bukkit.event.player.PlayerRegisterChannelEvent(steve, EvadePlugin.API_CHANNEL));
        server.getScheduler().performTicks(2);
        assertEquals(BuildCheck.WAITING, EvadeApi.buildCheck(steve));
        assertTrue(EvadeApi.setTeamStatus(steve, List.of(EvadeApi.TeamMate.of(server.addPlayer("Alex"), "Bard")), 0x55FF55));
        assertTrue(EvadeApi.setTeamStatus(steve, List.of(), 0x55FF55, 20));
        assertFalse(EvadeApi.setMeter(steve, "energy", "Energy", 10, 100, 1, 0xFFD866), "a client without meters gets none");
        plugin.onPluginMessageReceived(EvadePlugin.REPLY_CHANNEL, steve, "{\"type\":\"proof\",\"nonce\":\"00\",\"mac\":\"\"}".getBytes(StandardCharsets.UTF_8));
        assertTrue(steve.isOnline());
    }

    @Test
    void greetedOnceEvenWhenTheChannelsNeverCome() {
        PlayerMock steve = server.addPlayer("Steve");
        int[] hellos = {0};
        server.getPluginManager().registerEvents(new org.bukkit.event.Listener() {
            @org.bukkit.event.EventHandler public void on(EvadeHelloEvent e) { hellos[0]++; }
        }, plugin);
        for (int i = 0; i < 2; i++) plugin.onPluginMessageReceived(EvadePlugin.HELLO_CHANNEL, steve,
                "{\"client\":\"evade\",\"version\":\"3.9.0\",\"api\":2,\"features\":[\"proof\"]}".getBytes(StandardCharsets.UTF_8));
        server.getScheduler().performTicks(100);
        assertEquals(BuildCheck.WAITING, EvadeApi.buildCheck(steve));
        assertEquals(1, hellos[0]);
    }
}
