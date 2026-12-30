/*
 * Evade Server API - Copyright (c) 2026 Evade Client contributors
 * SPDX-License-Identifier: MIT (see LICENSE)
 */
package net.evadeclient.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.bukkit.Material;
import org.bukkit.World;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/** What a player may paste is decided by the server, whatever the client says about it. */
class ServerPasteTest {
    private ServerMock server;
    private EvadePlugin plugin;
    private PlayerMock builder;
    private World world;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        world = server.addSimpleWorld("world");
        plugin = MockBukkit.load(EvadePlugin.class);
        builder = server.addPlayer("Builder");
        builder.setOp(true);
        plugin.onPluginMessageReceived(EvadePlugin.HELLO_CHANNEL, builder,
                "{\"client\":\"evade\",\"version\":\"3.9.0\",\"api\":2,\"features\":[\"paste\"]}".getBytes(StandardCharsets.UTF_8));
    }

    @AfterEach
    void tearDown() { MockBukkit.unmock(); }

    private void send(byte[] msg) { plugin.onPluginMessageReceived(ServerPaste.CHANNEL, builder, msg); }

    private void begin(int size, long claimed, byte[] data) {
        JsonObject o = new JsonObject();
        o.addProperty("id", 7);
        o.addProperty("x", 0); o.addProperty("y", 10); o.addProperty("z", 0);
        o.addProperty("sx", size); o.addProperty("sy", 1); o.addProperty("sz", 1);
        o.addProperty("blocks", claimed);
        o.addProperty("bytes", data.length);
        JsonArray pal = new JsonArray();
        pal.add(""); pal.add("minecraft:gold_block");
        o.add("palette", pal);
        byte[] json = o.toString().getBytes(StandardCharsets.UTF_8);
        send(ByteBuffer.allocate(1 + json.length).put((byte) 0).put(json).array());
    }

    private void rest(byte[] data) {
        send(ByteBuffer.allocate(9 + data.length).put((byte) 1).putInt(7).putInt(0).put(data).array());
        send(ByteBuffer.allocate(5).put((byte) 2).putInt(7).array());
        server.getScheduler().performTicks(20);
    }

    private static byte[] row(int n) {
        short[] idx = new short[n];
        Arrays.fill(idx, (short) 1);
        return PasteCodec.encode(idx);
    }

    @Test
    void pastesWhatWasSent() {
        begin(5, 5, row(5));
        rest(row(5));
        assertEquals(Material.GOLD_BLOCK, world.getBlockAt(4, 10, 0).getType());
    }

    @Test
    void theLimitCountsTheRealBlocks() {
        plugin.getConfig().set("paste.max-blocks", 10);
        plugin.saveConfig();
        plugin.reload();
        begin(20, 1, row(20)); // says 1, sends 20
        rest(row(20));
        assertNotEquals(Material.GOLD_BLOCK, world.getBlockAt(0, 10, 0).getType());
    }

    @Test
    void changingWorldsMidUploadPastesNowhere() {
        World other = server.addSimpleWorld("other");
        begin(5, 5, row(5));
        builder.setLocation(other.getSpawnLocation());
        rest(row(5));
        assertNotEquals(Material.GOLD_BLOCK, other.getBlockAt(0, 10, 0).getType());
        assertNotEquals(Material.GOLD_BLOCK, world.getBlockAt(0, 10, 0).getType());
    }

    @Test
    void aBuildWhereEveryBlockDiffersIsReadBack() {
        short[] noisy = new short[4096];
        for (int i = 0; i < noisy.length; i++) noisy[i] = (short) (20_000 + i);
        assertArrayEquals(noisy, PasteCodec.decode(PasteCodec.encode(noisy), noisy.length, 32_000));
    }
}
