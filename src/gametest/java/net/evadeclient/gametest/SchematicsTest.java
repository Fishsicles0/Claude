package net.evadeclient.gametest;

import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import net.evadeclient.EvadeClient;
import net.evadeclient.gui.MaterialListScreen;
import net.evadeclient.gui.SchematicBrowserScreen;
import net.evadeclient.module.ModuleManager;
import net.evadeclient.module.hud.SchematicMaterialsHud;
import net.evadeclient.module.misc.Schematics;
import net.evadeclient.schematic.Materials;
import net.evadeclient.schematic.Placement;
import net.evadeclient.schematic.Printer;
import net.evadeclient.schematic.Schematic;
import net.evadeclient.schematic.SchematicIO;
import net.evadeclient.schematic.SchematicVerifier;
import net.evadeclient.schematic.SingleplayerPaste;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ModeSetting;
import net.evadeclient.setting.NumberSetting;
import net.evadeclient.setting.Setting;
import net.evadeclient.util.Benchmark;
import net.evadeclient.util.ServerRules;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundPickItemFromBlockPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Schematics: the three file readers (and their limits on bad files), loading from the schematics folder, placing,
 * turning and mirroring, the ghost mesh and layer view, the verifier's counts, the material list and its HUD line,
 * saving a marked area, server rules switching it off, the singleplayer paste and its undo, and that nothing the mod
 * does ever sends a packet that places, breaks or clicks anything.
 */
public final class SchematicsTest {
    private SchematicsTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    private static final String TEST_PREFIX = "evade-test-";
    private static final BlockPos O = new BlockPos(20, -60, 20);

    /** Packets that would place, break, use or click something: none may ever be sent while Schematics works. */
    private static final Set<String> FORBIDDEN_SEEN = ConcurrentHashMap.newKeySet();
    private static final AtomicInteger PACKETS_SEEN = new AtomicInteger();
    private static final String SNIFFER = "evade_schematics_test_sniffer";

    /** The 4 x 3 x 3 test house (x, y, z). 16 blocks: 12 on the floor (one of them stairs), 3 on layer 1, 1 on layer 2. */
    static Schematic house() {
        BlockState stone = Blocks.STONE.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
        BlockState stairs = Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST);
        BlockState planks = Blocks.OAK_PLANKS.defaultBlockState(), glass = Blocks.GLASS.defaultBlockState();
        BlockState slab = Blocks.OAK_SLAB.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, SlabType.DOUBLE);
        BlockState[] palette = {null, air, stone, stairs, planks, glass, slab};
        int sx = 4, sy = 3, sz = 3;
        short[] blocks = new short[sx * sy * sz];
        java.util.Arrays.fill(blocks, (short) 1);
        for (int x = 0; x < sx; x++) for (int z = 0; z < sz; z++) blocks[(0 * sz + z) * sx + x] = 2;
        blocks[(0 * sz + 2) * sx + 3] = 3;
        blocks[(1 * sz) * sx + 0] = 4;
        blocks[(1 * sz) * sx + 2] = 5;
        blocks[(1 * sz) * sx + 3] = 6;
        blocks[(2 * sz) * sx + 0] = 4;
        return new Schematic("house", "Litematic", "test", sx, sy, sz, palette, blocks, 1, 0);
    }

    static void run(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var server = sp.getServer();
        parseTests(ctx);

        // The test files, in the real schematics folder (removed at the end).
        Path dir = ctx.computeOnClient(c -> Schematics.folder());
        try {
            Files.createDirectories(dir);
            Schematic h = house();
            Files.write(dir.resolve(TEST_PREFIX + "house.litematic"), SchematicIO.gzip(SchematicIO.litematicTag(h)));
            Files.write(dir.resolve(TEST_PREFIX + "house.schem"), SchematicIO.gzip(SchematicIO.spongeTag(h, 3)));
            Files.write(dir.resolve(TEST_PREFIX + "house.nbt"), SchematicIO.gzip(SchematicIO.structureTag(h)));
            Files.write(dir.resolve(TEST_PREFIX + "broken.litematic"), "not a schematic".getBytes(StandardCharsets.UTF_8));
            Files.write(dir.resolve(TEST_PREFIX + "big.litematic"), SchematicIO.gzip(SchematicIO.litematicTag(checkerboard(64, 12, 64))));
        } catch (Exception e) {
            throw new AssertionError("FAILED: couldn't write the test schematics: " + e);
        }

        server.runCommand("fill 4 -60 4 60 -45 60 air");
        server.runCommand("fill 4 -61 4 60 -61 60 grass_block");
        server.runCommand("tp @a 17 -60 16 -40 35");
        ctx.waitTicks(10);

        installSniffer(ctx);
        try {
            folderAndLoading(ctx);
            ghostAndLayers(ctx);
            verifierAndMaterials(ctx, server);
            rotationAndMirror(ctx);
            exactPlacement(ctx);
            saveSelection(ctx, dir);
            screens(ctx);
            serverRules(ctx);
            paste(ctx, sp);
            bigPaste(ctx, sp);
            serverPasteStream(ctx);
            fpsCost(ctx);
            int seen = PACKETS_SEEN.get();
            check(seen > 0, "Schematics: the packet watcher saw the client's own packets (" + seen + ")");
            check(FORBIDDEN_SEEN.isEmpty(), "Schematics: no packet that places, breaks, uses or clicks anything was ever sent " + FORBIDDEN_SEEN);
            // The printer places blocks on purpose: everything above ran with it off, so the watcher stops here.
            removeSniffer(ctx);
            printerRules(ctx);
            printer(ctx, sp);
            snow(ctx, sp);
            printerFps(ctx, sp);
        } finally {
            removeSniffer(ctx);
            ctx.runOnClient(c -> {
                c.setScreen(null);
                Schematics m = EvadeClient.modules.get(Schematics.class);
                m.unload();
                for (Setting<?> s : m.getSettings()) s.reset();
                m.setEnabled(false);
                EvadeClient.modules.get(SchematicMaterialsHud.class).setEnabled(false);
            });
            try (var s = Files.list(dir)) {
                for (Path p : s.toList()) if (p.getFileName().toString().startsWith(TEST_PREFIX)) Files.deleteIfExists(p);
            } catch (Exception ignored) {}
            server.runCommand("fill 4 -60 4 60 -45 60 air");
            server.runCommand("clear @a stone 5");
            server.runCommand("tp @a 0 -60 0 0 0");
            ctx.waitTicks(5);
        }
        List<String> crashed = ctx.computeOnClient(c -> ModuleManager.CRASHED.stream().filter(e -> e.startsWith("Schematic")).toList());
        check(crashed.isEmpty(), "Schematics: never crashed " + crashed);
    }

    /**
     * Paste on a real server connection (network, configuration phase): a stand-in for the Evade Server API plugin on
     * a dedicated server answers each hello with "paste.allowed". The client must still offer the server paste well
     * after joining (John's network server saw it drop a few seconds in).
     */
    static void serverPasteMultiplayer(ClientGameTestContext ctx) {
        java.util.concurrent.atomic.AtomicInteger hellos = new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.atomic.AtomicInteger pastes = new java.util.concurrent.atomic.AtomicInteger();
        net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.registerGlobalReceiver(net.evadeclient.api.ServerApi.HelloPayload.ID, (payload, c) -> {
            hellos.incrementAndGet();
            com.google.gson.JsonObject m = new com.google.gson.JsonObject();
            m.addProperty("type", "paste.allowed");
            m.addProperty("allowed", true);
            m.addProperty("max", 10_000_000);
            c.responseSender().sendPacket(new net.evadeclient.api.ServerApi.ApiPayload(m.toString().getBytes(StandardCharsets.UTF_8)));
        });
        net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.registerGlobalReceiver(net.evadeclient.api.ApiPaste.PastePayload.ID, (payload, c) -> pastes.incrementAndGet());
        StringBuilder seen = new StringBuilder();
        try (var server = ctx.worldBuilder().createServer(); var conn = server.connect()) {
            conn.getClientWorld().waitForChunksRender();
            int[] at = {5, 20, 60, 120, 200, 300};
            int t = 0;
            for (int when : at) {
                ctx.waitTicks(when - t);
                t = when;
                seen.append(when).append(':').append((String) ctx.computeOnClient(c -> net.evadeclient.api.ApiPaste.allowed() ? "Y" : "n")).append(' ');
            }
            String label = ctx.computeOnClient(c -> {
                for (Setting<?> st : EvadeClient.modules.get(Schematics.class).getSettings())
                    if (st.getName().equals("Paste in Singleplayer")) return String.valueOf(((net.evadeclient.setting.StatusSetting) st).get());
                return "?";
            });
            EvadeClient.LOG.info("[gametest] SERVERPASTE hellos {} allowed over time {} label {}", hellos.get(), seen, label);
            check(seen.toString().endsWith("200:Y 300:Y ") && seen.indexOf("n", seen.indexOf("20:")) < 0,
                    "Schematics: on a server that allows it, the server paste stays offered after joining (" + seen.toString().trim() + ", hellos " + hellos.get() + ", label " + label + ")");
        } finally {
            net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.unregisterGlobalReceiver(net.evadeclient.api.ServerApi.HelloPayload.ID.id());
            net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.unregisterGlobalReceiver(net.evadeclient.api.ApiPaste.PastePayload.ID.id());
        }
        boolean gone = ctx.computeOnClient(c -> !net.evadeclient.api.ApiPaste.allowed());
        check(gone, "Schematics: leaving the server forgets its paste permission");
        ctx.waitFor(c -> c.level == null && c.getConnection() == null, 20 * 30);
        ctx.waitTicks(10);
    }

    // ------------------------------------------------------------------ files

    static Schematic checkerboard(int sx, int sy, int sz) {
        BlockState[] palette = {null, Blocks.AIR.defaultBlockState(), Blocks.STONE.defaultBlockState(), Blocks.OAK_PLANKS.defaultBlockState()};
        short[] b = new short[sx * sy * sz];
        int i = 0;
        for (int y = 0; y < sy; y++) for (int z = 0; z < sz; z++) for (int x = 0; x < sx; x++)
            b[i++] = (short) ((x + y + z) % 2 == 0 ? (y % 3 == 0 ? 3 : 2) : 1);
        return new Schematic("big", "Litematic", "test", sx, sy, sz, palette, b, 1, 0);
    }

    /**
     * A 241 x 129 x 241 base (John's ECDec26 is that size): a 15 x 15 chunk footprint with a stone floor, 60-high
     * stone-brick walls with glass windows, a spruce roof and stone pillars every 16 blocks. About 400,000 blocks.
     */
    static Schematic base() { return base(false); }

    /** {@code messy}: every wall, floor and roof block one of 12 kinds at random, so almost nothing merges (worst case). */
    static Schematic base(boolean messy) {
        int sx = 241, sy = 129, sz = 241;
        Random rnd = new Random(7);
        BlockState[] mix = {Blocks.STONE.defaultBlockState(), Blocks.COBBLESTONE.defaultBlockState(), Blocks.ANDESITE.defaultBlockState(),
                Blocks.DIORITE.defaultBlockState(), Blocks.GRANITE.defaultBlockState(), Blocks.OAK_PLANKS.defaultBlockState(),
                Blocks.SPRUCE_PLANKS.defaultBlockState(), Blocks.BIRCH_PLANKS.defaultBlockState(), Blocks.BRICKS.defaultBlockState(),
                Blocks.DEEPSLATE_BRICKS.defaultBlockState(), Blocks.MOSSY_COBBLESTONE.defaultBlockState(), Blocks.TUFF.defaultBlockState()};
        BlockState[] palette = new BlockState[7 + mix.length];
        BlockState[] fixed = {null, Blocks.AIR.defaultBlockState(), Blocks.STONE.defaultBlockState(), Blocks.STONE_BRICKS.defaultBlockState(),
                Blocks.GLASS.defaultBlockState(), Blocks.SPRUCE_PLANKS.defaultBlockState(), Blocks.OAK_SLAB.defaultBlockState()};
        System.arraycopy(fixed, 0, palette, 0, 7);
        System.arraycopy(mix, 0, palette, 7, mix.length);
        short[] b = new short[sx * sy * sz];
        int i = 0;
        for (int y = 0; y < sy; y++) for (int z = 0; z < sz; z++) for (int x = 0; x < sx; x++, i++) {
            boolean edge = x == 0 || z == 0 || x == sx - 1 || z == sz - 1;
            short v = 1;
            if (y == 0) v = 2;
            else if (y <= 60 && edge) v = (short) (y % 8 >= 3 && y % 8 <= 5 && (x + z) % 12 > 3 ? 4 : 3);
            else if (y == 61) v = 5;
            else if (y <= 60 && x % 16 == 8 && z % 16 == 8) v = 2;
            else if (y == 62 && x % 40 == 20 && z % 40 == 20) v = 6;
            if (messy && (v == 2 || v == 3 || v == 5)) v = (short) (7 + rnd.nextInt(mix.length));
            b[i] = v;
        }
        return new Schematic(messy ? "messy base" : "base", "Litematic", "test", sx, sy, sz, palette, b, 1, 0);
    }

    /** 10 x 10 x 10 of 37 different states at random: every packed value width up to 6 bits crosses long boundaries. */
    static Schematic random() {
        List<BlockState> states = new ArrayList<>();
        states.add(Blocks.AIR.defaultBlockState());
        for (var id : BuiltInRegistries.BLOCK.keySet()) {
            String p = id.getPath();
            if (p.endsWith("_wool") || p.endsWith("_concrete")) states.add(BuiltInRegistries.BLOCK.getValue(id).defaultBlockState());
        }
        states.add(Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST));
        states.add(Blocks.OAK_LOG.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X));
        states.add(Blocks.REDSTONE_WIRE.defaultBlockState());
        states.add(Blocks.GLASS.defaultBlockState());
        states.add(Blocks.CHEST.defaultBlockState());
        BlockState[] palette = new BlockState[states.size() + 1];
        for (int i = 0; i < states.size(); i++) palette[i + 1] = states.get(i);
        Random r = new Random(42);
        short[] b = new short[1000];
        for (int i = 0; i < b.length; i++) b[i] = (short) (1 + r.nextInt(states.size()));
        return new Schematic("random", "Litematic", "test", 10, 10, 10, palette, b, 1, 0);
    }

    private static boolean same(Schematic a, Schematic b) {
        if (a.sizeX != b.sizeX || a.sizeY != b.sizeY || a.sizeZ != b.sizeZ) return false;
        for (int y = 0; y < a.sizeY; y++) for (int z = 0; z < a.sizeZ; z++) for (int x = 0; x < a.sizeX; x++) {
            BlockState sa = a.stateAt(x, y, z), sb = b.stateAt(x, y, z);
            if (sa == null ? sb != null : sa != sb) return false;
        }
        return true;
    }

    /** Throws BadFile (and nothing else) for {@code bytes}. */
    private static boolean refused(byte[] bytes, String name) {
        try {
            SchematicIO.read(bytes, name);
            return false;
        } catch (SchematicIO.BadFile e) {
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static void parseTests(ClientGameTestContext ctx) {
        Map<String, Boolean> r = ctx.computeOnClient(c -> {
            Map<String, Boolean> out = new java.util.LinkedHashMap<>();
            try {
                // Bit packing: values running across long boundaries, every width from 1 to 13 bits.
                boolean packOk = true;
                Random rnd = new Random(7);
                for (int bits = 1; bits <= 13 && packOk; bits++) {
                    int[] v = new int[517];
                    for (int i = 0; i < v.length; i++) v[i] = rnd.nextInt(1 << bits);
                    long[] packed = SchematicIO.pack(v, bits);
                    packOk = packed.length == (v.length * bits + 63) / 64;
                    for (int i = 0; i < v.length && packOk; i++) packOk = SchematicIO.unpack(packed, i, bits, (1L << bits) - 1) == v[i];
                }
                out.put("tightly packed values round-trip for 1-13 bits, across long boundaries", packOk);

                Schematic h = house(), rand = random();
                out.put(".litematic round-trips (house)", same(h, SchematicIO.read(SchematicIO.gzip(SchematicIO.litematicTag(h)), "h.litematic")));
                out.put(".litematic round-trips (37 states, 6-bit values)", same(rand, SchematicIO.read(SchematicIO.gzip(SchematicIO.litematicTag(rand)), "r.litematic")));
                out.put("structure .nbt round-trips", same(rand, SchematicIO.read(SchematicIO.gzip(SchematicIO.structureTag(rand)), "r.nbt")));
                Schematic v2 = SchematicIO.read(SchematicIO.gzip(SchematicIO.spongeTag(rand, 2)), "r.schem");
                Schematic v3 = SchematicIO.read(SchematicIO.gzip(SchematicIO.spongeTag(rand, 3)), "r.schem");
                out.put("Sponge v2 .schem reads", same(rand, v2) && v2.format.equals("Sponge v2"));
                out.put("Sponge v3 .schem reads", same(rand, v3) && v3.format.equals("Sponge v3"));
                // Uncompressed NBT is accepted too.
                java.io.ByteArrayOutputStream raw = new java.io.ByteArrayOutputStream();
                net.minecraft.nbt.NbtIo.write(SchematicIO.structureTag(h), new java.io.DataOutputStream(raw));
                out.put("uncompressed .nbt reads", same(h, SchematicIO.read(raw.toByteArray(), "h.nbt")));

                // A hand-made two-region litematic, one region with a negative size.
                CompoundTag root = new CompoundTag();
                CompoundTag regions = new CompoundTag();
                regions.put("A", region(0, 0, 0, 2, 1, 1, new String[]{"minecraft:air", "minecraft:stone"}, new int[]{1, 1}));
                regions.put("B", region(3, 0, 0, -2, 1, 1, new String[]{"minecraft:air", "minecraft:glass"}, new int[]{1, 0}));
                root.put("Regions", regions);
                root.putInt("Version", 6);
                Schematic multi = SchematicIO.read(SchematicIO.gzip(root), "multi.litematic");
                out.put("multi-region litematic (negative size) lands where it should", multi.sizeX == 4 && multi.regions == 2
                        && multi.stateAt(0, 0, 0) == Blocks.STONE.defaultBlockState() && multi.stateAt(1, 0, 0) == Blocks.STONE.defaultBlockState()
                        && multi.stateAt(2, 0, 0) == Blocks.GLASS.defaultBlockState() && multi.stateAt(3, 0, 0).isAir());

                // Bad files are refused with a reason, never an exception that could reach the game.
                byte[] good = SchematicIO.gzip(SchematicIO.litematicTag(h));
                out.put("bad: text instead of NBT", refused("hello, world".getBytes(StandardCharsets.UTF_8), "x.litematic"));
                out.put("bad: empty file", refused(new byte[0], "x.schem"));
                out.put("bad: cut-off gzip", refused(java.util.Arrays.copyOf(good, good.length / 2), "x.litematic"));
                CompoundTag huge = new CompoundTag(), hr = new CompoundTag();
                hr.put("A", region(0, 0, 0, 5000, 1, 1, new String[]{"minecraft:air"}, new int[0]));
                huge.put("Regions", hr);
                out.put("bad: region too big", refused(SchematicIO.gzip(huge), "x.litematic"));
                CompoundTag shortData = new CompoundTag(), sr = new CompoundTag();
                CompoundTag reg = region(0, 0, 0, 40, 40, 40, new String[]{"minecraft:air", "minecraft:stone"}, new int[]{1});
                sr.put("A", reg);
                shortData.put("Regions", sr);
                out.put("bad: block data cut short", refused(SchematicIO.gzip(shortData), "x.litematic"));
                CompoundTag sponge = new CompoundTag();
                sponge.putShort("Width", (short) 3); sponge.putShort("Height", (short) 1); sponge.putShort("Length", (short) 1);
                CompoundTag pal = new CompoundTag(); pal.putInt("minecraft:stone", 0);
                sponge.put("Palette", pal);
                sponge.putByteArray("BlockData", new byte[]{(byte) 0x80, (byte) 0x80});
                out.put("bad: damaged varints", refused(SchematicIO.gzip(sponge), "x.schem"));
                CompoundTag sponge3 = SchematicIO.spongeTag(h, 3);
                sponge3.getCompoundOrEmpty("Schematic").putShort("Width", (short) 9000);
                out.put("bad: Sponge size over the cap", refused(SchematicIO.gzip(sponge3), "x.schem"));
                // Recoverable oddities load: an unknown block name and an out-of-range structure state.
                CompoundTag unk = new CompoundTag();
                unk.putShort("Width", (short) 1); unk.putShort("Height", (short) 1); unk.putShort("Length", (short) 2);
                CompoundTag upal = new CompoundTag(); upal.putInt("minecraft:not_a_real_block", 0); upal.putInt("minecraft:stone", 1);
                unk.put("Palette", upal);
                unk.putByteArray("BlockData", new byte[]{0, 1});
                Schematic u = SchematicIO.read(SchematicIO.gzip(unk), "u.schem");
                out.put("unknown block names load as air and are counted", u.unknownStates == 1 && u.stateAt(0, 0, 1) == Blocks.STONE.defaultBlockState());
                CompoundTag st = SchematicIO.structureTag(h);
                st.getListOrEmpty("blocks").getCompoundOrEmpty(0).putInt("state", 999);
                Schematic sOdd = SchematicIO.read(SchematicIO.gzip(st), "o.nbt");
                out.put("a structure block with a bad palette index is skipped", sOdd.stateAt(0, 0, 0) == null && sOdd.solidBlocks() == h.solidBlocks() - 1);
            } catch (Throwable t) {
                out.put("parse tests ran without an exception (" + t + ")", false);
            }
            return out;
        });
        for (var e : r.entrySet()) check(e.getValue(), "Schematics files: " + e.getKey());
    }

    private static CompoundTag region(int px, int py, int pz, int sx, int sy, int sz, String[] palette, int[] values) {
        CompoundTag r = new CompoundTag();
        CompoundTag pos = new CompoundTag(); pos.putInt("x", px); pos.putInt("y", py); pos.putInt("z", pz);
        CompoundTag size = new CompoundTag(); size.putInt("x", sx); size.putInt("y", sy); size.putInt("z", sz);
        r.put("Position", pos);
        r.put("Size", size);
        ListTag pal = new ListTag();
        for (String n : palette) { CompoundTag e = new CompoundTag(); e.putString("Name", n); pal.add(e); }
        r.put("BlockStatePalette", pal);
        int bits = Math.max(2, 32 - Integer.numberOfLeadingZeros(palette.length - 1));
        r.putLongArray("BlockStates", SchematicIO.pack(values, bits));
        return r;
    }

    // ------------------------------------------------------------------ in the world

    private static Schematics mod() { return EvadeClient.modules.get(Schematics.class); }

    @SuppressWarnings("unchecked")
    private static <S extends Setting<?>> S setting(String name) {
        for (Setting<?> s : mod().getSettings()) if (s.getName().equals(name)) return (S) s;
        throw new AssertionError("no setting " + name);
    }

    private static String fps(Benchmark.Result r) {
        if (r == null) return "n/a";
        return String.format(Locale.ROOT, "%.0f FPS, 1%% low %.0f, %.1f ms a frame", r.avgFps(), r.low1(), 1000.0 / Math.max(1e-6, r.avgFps()));
    }

    /** A 5 s benchmark looking south at the base (no spin), with a screenshot first. */
    private static Benchmark.Result benchFacing(ClientGameTestContext ctx, boolean expectGhost, String shot) {
        ctx.runOnClient(c -> { c.player.setYRot(0); c.player.setXRot(12); Benchmark.setQuiet(true); });
        ctx.waitTicks(20);
        ctx.takeScreenshot(shot);
        ctx.runOnClient(c -> Benchmark.start(5, false));
        ctx.waitTicks(20 * 6 + 10);
        Benchmark.Result r = ctx.computeOnClient(c -> Benchmark.last());
        ctx.runOnClient(c -> Benchmark.setQuiet(false));
        return r;
    }

    private static void waitMesh(ClientGameTestContext ctx, long blocks) {
        for (int i = 0; i < 120; i++) {
            ctx.waitTicks(10);
            boolean ok = ctx.computeOnClient(c -> {
                var v = mod().verifier();
                var r = v.last();
                return r != null && !v.meshPending() && meshMatches(r.mesh().blocks(), blocks,
                        r.count(net.evadeclient.schematic.SchematicVerifier.EXTRA), r.count(net.evadeclient.schematic.SchematicVerifier.CORRECT));
            });
            if (ok) return;
        }
    }

    /** The mesh shows every schematic block plus anything in the way (minus blocks already right, if those are hidden). */
    private static boolean meshMatches(long mesh, long solid, long extra, long correct) {
        return mesh == solid + extra || mesh == solid + extra - correct;
    }

    private static boolean waitLoaded(ClientGameTestContext ctx, String file) {
        for (int i = 0; i < 100; i++) {
            ctx.waitTick();
            boolean done = ctx.computeOnClient(c -> !mod().loading() && mod().placement() != null && mod().placement().file.equals(file));
            if (done) return true;
        }
        return false;
    }

    private static void folderAndLoading(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> mod().setEnabled(true));
        ctx.waitTicks(2);
        List<String> files = ctx.computeOnClient(c -> Schematics.files());
        check(files.contains(TEST_PREFIX + "house.litematic") && files.contains(TEST_PREFIX + "house.schem") && files.contains(TEST_PREFIX + "house.nbt"),
                "Schematics: the schematics folder lists .litematic, .schem and .nbt files");

        for (String f : List.of(TEST_PREFIX + "house.schem", TEST_PREFIX + "house.nbt", TEST_PREFIX + "house.litematic")) {
            ctx.runOnClient(c -> mod().load(f));
            boolean ok = waitLoaded(ctx, f);
            String info = ctx.computeOnClient(c -> {
                Placement p = mod().placement();
                if (p == null) return "none";
                // A placement saved by an earlier run may be turned: start square.
                mod().setMirror(Placement.MIRROR_NONE);
                p.setRotation(0);
                return p.schematic.format + " " + p.schematic.sizeX + "x" + p.schematic.sizeY + "x" + p.schematic.sizeZ + " " + p.schematic.solidBlocks();
            });
            check(ok && info.endsWith("4x3x3 16"), "Schematics: loads " + f + " from the folder (" + info + ")");
        }
        // A broken file: a message, the loaded schematic stays, nothing crashes.
        ctx.runOnClient(c -> mod().load(TEST_PREFIX + "broken.litematic"));
        ctx.waitTicks(20);
        boolean kept = ctx.computeOnClient(c -> !mod().loading() && mod().placement() != null && mod().placement().file.equals(TEST_PREFIX + "house.litematic"));
        check(kept, "Schematics: a broken file is refused and the loaded schematic stays");
        boolean outside = ctx.computeOnClient(c -> { mod().load("../options.txt"); return !mod().loading(); });
        check(outside, "Schematics: names that point outside the folder are refused");
        ctx.runOnClient(c -> mod().moveTo(O));
    }

    private static void ghostAndLayers(ClientGameTestContext ctx) {
        int[] g = ctx.computeOnClient(c -> {
            var r = mod().verifyNow();
            return new int[]{r.mesh().blocks(), r.mesh().quads(), r.count(SchematicVerifier.MISSING)};
        });
        // Ghost Style "Real Blocks Near You" (the default): the house is right next to you, so every ghost is its real model.
        int[] tex = ctx.computeOnClient(c -> {
            var r = mod().verifyNow();
            return new int[]{r.mesh().texturedCount(), r.mesh().quads()};
        });
        ctx.waitTicks(5);
        ctx.takeScreenshot("schematics-ghost-real-blocks");
        check(tex[0] == 16, "Schematics: ghosts near you are drawn as the real blocks (" + tex[0] + " of 16 textured, " + tex[1] + " flat faces)");
        // The rest of the checks look at the flat ghosts' colours: Flat Colours.
        ctx.runOnClient(c -> ((ModeSetting) setting("Ghost Style")).set("Flat Colours"));
        int[] g2 = ctx.computeOnClient(c -> {
            var r = mod().verifyNow();
            return new int[]{r.mesh().blocks(), r.mesh().quads(), r.count(SchematicVerifier.MISSING), r.mesh().texturedCount()};
        });
        check(g2[0] == 16 && g2[1] > 0 && g2[2] == 16 && g2[3] == 0, "Schematics: all 16 blocks are ghosts on empty ground (" + g2[0] + " blocks, " + g2[1] + " faces, Flat Colours)");
        ctx.waitTicks(5);
        ctx.takeScreenshot("schematics-ghost");
        boolean noCrash = ctx.computeOnClient(c -> mod().isEnabled() && ModuleManager.CRASHED.stream().noneMatch(e -> e.startsWith("Schematics")));
        check(noCrash, "Schematics: ghost blocks draw without errors");

        int[][] spans = ctx.computeOnClient(c -> {
            ModeSetting layers = setting("Layers");
            NumberSetting layer = setting("Layer");
            int[][] out = new int[3][];
            layers.set("Single"); layer.set(1.0);
            out[0] = mod().verifyNow().mesh().layerSpan();
            layers.set("Below"); layer.set(0.0);
            out[1] = mod().verifyNow().mesh().layerSpan();
            layers.set("Above"); layer.set(2.0);
            out[2] = mod().verifyNow().mesh().layerSpan();
            layers.set("All");
            return out;
        });
        check(spans[0] != null && spans[0][0] == 1 && spans[0][1] == 1, "Schematics: layer view Single shows just that layer");
        check(spans[1] != null && spans[1][0] == 0 && spans[1][1] == 0, "Schematics: layer view Below shows the layers up to it");
        check(spans[2] != null && spans[2][0] == 2 && spans[2][1] == 2, "Schematics: layer view Above shows the layers from it up");
        int quads = ctx.computeOnClient(c -> {
            ((BooleanSetting) setting("Ghost Blocks")).set(false);
            int q = mod().verifyNow().mesh().quads();
            ((BooleanSetting) setting("Ghost Blocks")).set(true);
            return q;
        });
        check(quads == 0, "Schematics: Ghost Blocks off (verifier off) draws nothing");
    }

    private static void verifierAndMaterials(ClientGameTestContext ctx, net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext server) {
        server.runCommand("setblock 20 -60 20 stone");                           // correct
        server.runCommand("setblock 21 -60 20 dirt");                            // wrong block
        server.runCommand("setblock 23 -60 22 oak_stairs[facing=west]");         // right block, wrong way
        server.runCommand("setblock 21 -59 20 cobblestone");                     // extra: the schematic wants air
        int stoneBefore = ctx.computeOnClient(c -> net.evadeclient.util.InvUtil.count(st -> st.is(Items.STONE)));
        server.runCommand("give @a stone 5");
        ctx.waitTicks(10);
        int carried = stoneBefore + 5, toGet = Math.max(0, 10 - carried);
        int[] v = ctx.computeOnClient(c -> {
            ((BooleanSetting) setting("Verifier")).set(true);
            var r = mod().verifyNow();
            return new int[]{r.count(SchematicVerifier.CORRECT), r.count(SchematicVerifier.MISSING), r.count(SchematicVerifier.WRONG),
                    r.count(SchematicVerifier.WRONG_STATE), r.count(SchematicVerifier.EXTRA), r.count(SchematicVerifier.UNLOADED)};
        });
        check(v[0] == 1 && v[1] == 13 && v[2] == 1 && v[3] == 1 && v[4] == 1 && v[5] == 0,
                "Schematics: verifier counts correct 1, missing 13, wrong 1, wrong state 1, extra 1 (" + java.util.Arrays.toString(v) + ")");
        ctx.waitTicks(3);
        ctx.takeScreenshot("schematics-verifier");

        Map<Item, int[]> m = ctx.computeOnClient(c -> {
            Map<Item, int[]> out = new java.util.HashMap<>();
            for (Materials.Entry e : mod().materials()) out.put(e.item(), new int[]{e.needed(), e.placed(), e.left(), e.inventory(), e.missing()});
            return out;
        });
        check(m.size() == 5, "Schematics: material list has 5 items (" + m.size() + ")");
        int[] stone = m.get(Items.STONE), stairs = m.get(Items.OAK_STAIRS), slab = m.get(Items.OAK_SLAB), planks = m.get(Items.OAK_PLANKS);
        check(stone != null && stone[0] == 11 && stone[1] == 1 && stone[2] == 10 && stone[3] == carried && stone[4] == toGet,
                "Schematics: stone needed 11, placed 1, left 10, carried " + carried + ", still to get " + toGet);
        check(stairs != null && stairs[0] == 1 && stairs[1] == 1 && stairs[2] == 0, "Schematics: placed stairs count as placed even facing the wrong way");
        check(slab != null && slab[0] == 2, "Schematics: a double slab needs two slabs");
        check(planks != null && planks[0] == 2 && planks[1] == 0, "Schematics: planks needed 2");
        String text = ctx.computeOnClient(c -> Materials.text("house", mod().materials()));
        check(text.contains("Stone | 11 | 1 | 10 | " + carried + " | " + toGet), "Schematics: the copied list has one plain line per item");

        List<String> hud = ctx.computeOnClient(c -> {
            var h = EvadeClient.modules.get(SchematicMaterialsHud.class);
            h.setEnabled(true);
            return h.textForTest();
        });
        check(hud.size() >= 3 && hud.get(0).startsWith("house") && hud.get(0).endsWith("%") && hud.contains("Materials left: 15")
                        && hud.stream().anyMatch(l -> l.startsWith("Stone: ")),
                "Schematics: the HUD shows the name and built %, materials left and the top items " + hud);
    }

    private static void rotationAndMirror(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            Schematics s = mod();
            Placement p = s.placement();
            StringBuilder out = new StringBuilder();
            s.rotate(true);
            BlockState st = p.stateAtWorld(O.getX(), O.getY(), O.getZ() + 3);
            out.append(p.sizeX() == 3 && p.sizeZ() == 4).append(',')
                    .append(st != null && st.is(Blocks.OAK_STAIRS) && st.getValue(StairBlock.FACING) == Direction.SOUTH).append(',');
            s.rotate(true); s.rotate(true); s.rotate(true);
            out.append(p.rotation() == 0 && p.stateAtWorld(O.getX() + 3, O.getY(), O.getZ() + 2).getValue(StairBlock.FACING) == Direction.EAST).append(',');
            s.setMirror(Placement.MIRROR_X);
            BlockState m = p.stateAtWorld(O.getX(), O.getY(), O.getZ() + 2);
            out.append(m != null && m.is(Blocks.OAK_STAIRS) && m.getValue(StairBlock.FACING) == Direction.WEST).append(',');
            s.setMirror(Placement.MIRROR_Z);
            BlockState mz = p.stateAtWorld(O.getX() + 3, O.getY(), O.getZ());
            out.append(mz != null && mz.is(Blocks.OAK_STAIRS) && mz.getValue(StairBlock.FACING) == Direction.EAST).append(',');
            // Every position maps back: placed -> local -> placed for each turn and mirror.
            boolean inverse = true;
            int[] a = new int[2], b = new int[2];
            for (int mir = 0; mir < 3; mir++) for (int rot = 0; rot < 4; rot++) {
                s.setMirror(mir);
                p.setRotation(rot);
                for (int x = 0; x < 4; x++) for (int z = 0; z < 3; z++) {
                    p.placedXZ(x, z, a);
                    p.localXZ(a[0], a[1], b);
                    inverse &= b[0] == x && b[1] == z && a[0] >= 0 && a[1] >= 0 && a[0] < p.sizeX() && a[1] < p.sizeZ();
                }
            }
            out.append(inverse).append(',');
            s.setMirror(Placement.MIRROR_NONE);
            s.rotate(true); s.rotate(false);
            p.setRotation(0);
            // Nudge moves the origin and the ghosts follow.
            s.nudge(1, 0, 0);
            out.append(p.origin().equals(O.offset(1, 0, 0)));
            s.nudge(-1, 0, 0);
            s.verifyNow();
            return out.toString();
        });
        String[] parts = r.split(",");
        check(parts[0].equals("true") && parts[1].equals("true"), "Schematics: a quarter turn swaps the size and turns the stairs (east to south)");
        check(parts[2].equals("true"), "Schematics: four quarter turns come back to the start");
        check(parts[3].equals("true"), "Schematics: mirror front-back flips X and the stairs (east to west)");
        check(parts[4].equals("true"), "Schematics: mirror left-right flips Z");
        check(parts[5].equals("true"), "Schematics: every turn and mirror maps each position inside the box, and back");
        check(parts[6].equals("true"), "Schematics: nudging moves the placement");
    }

    /** Dec 9 2026 (John): move a schematic to exact X / Y / Z and turn it exactly, like Litematica but better. */
    private static void exactPlacement(ClientGameTestContext ctx) {
        // Typed coordinates.
        BlockPos you = new BlockPos(100, 64, -200);
        check(Integer.valueOf(-2489).equals(Schematics.parseCoord("-2489", 0, Schematics.MAX_XZ))
                        && Integer.valueOf(100).equals(Schematics.parseCoord("~", 100, Schematics.MAX_XZ))
                        && Integer.valueOf(105).equals(Schematics.parseCoord("~5", 100, Schematics.MAX_XZ))
                        && Integer.valueOf(97).equals(Schematics.parseCoord("~-3", 100, Schematics.MAX_XZ))
                        && Integer.valueOf(7).equals(Schematics.parseCoord("+7", 0, Schematics.MAX_XZ))
                        && Schematics.parseCoord("abc", 0, Schematics.MAX_XZ) == null
                        && Schematics.parseCoord("", 0, Schematics.MAX_XZ) == null
                        && Schematics.parseCoord("40000000", 0, Schematics.MAX_XZ) == null
                        && Schematics.parseCoord("30000", 0, Schematics.MAX_Y) == null,
                "Schematics placement: a typed coordinate takes whole numbers, ~ and ~5 / ~-3 from you, and refuses the rest");
        check(new BlockPos(10, 64, -5).equals(Schematics.parseTriple("10 64 -5", you))
                        && new BlockPos(10, 64, -5).equals(Schematics.parseTriple("10, 64, -5", you))
                        && new BlockPos(1, 2, 3).equals(Schematics.parseTriple("/tp @s 1 2 3", you))
                        && new BlockPos(12, 64, -4).equals(Schematics.parseTriple("12.70 64.00 -3.20", you))
                        && new BlockPos(100, 66, -200).equals(Schematics.parseTriple("~ ~2 ~", you))
                        && Schematics.parseTriple("1 2", you) == null && Schematics.parseTriple("a b c", you) == null,
                "Schematics placement: pasted x y z (with commas, a /tp command or F3+C decimals) fills all three");

        // Turning in place: the middle stays, and four turns (or there and back) land on the same blocks.
        String turn = ctx.computeOnClient(c -> {
            Placement p = new Placement(checkerboard(6, 1, 2), "t", O);
            p.setRotationInPlace(1);
            boolean shifted = p.origin().equals(O.offset(2, 0, -2)) && p.sizeX() == 2 && p.sizeZ() == 6;
            boolean middle = 2 * p.origin().getX() + p.sizeX() == 2 * O.getX() + 6 && 2 * p.origin().getZ() + p.sizeZ() == 2 * O.getZ() + 2;
            p.setRotationInPlace(2); p.setRotationInPlace(3); p.setRotationInPlace(0);
            boolean four = p.origin().equals(O);
            Placement q = new Placement(checkerboard(5, 1, 2), "t", O);
            boolean back = true;
            for (int i = 0; i < 20; i++) { q.setRotationInPlace(1); q.setRotationInPlace(0); q.setRotationInPlace(3); q.setRotationInPlace(2); q.setRotationInPlace(0); }
            back = q.origin().equals(O);
            return shifted + "," + middle + "," + four + "," + back;
        });
        check(turn.equals("true,true,true,true"), "Schematics placement: turning keeps the middle in place and never creeps (" + turn + ")");

        // The module: exact move, exact turn, undo / redo (held nudges are one step).
        String um = ctx.computeOnClient(c -> {
            Schematics s = mod();
            Placement p = s.placement();
            BlockPos start = p.origin();
            int r0 = p.rotation(), m0 = p.mirror();
            s.moveTo(new BlockPos(-2489, 9, -2478));
            boolean moved = p.origin().equals(new BlockPos(-2489, 9, -2478));
            s.setRotation(2);
            boolean turned = p.rotation() == 2;
            s.setMirror(Placement.MIRROR_Z);
            for (int i = 0; i < 5; i++) s.nudge(1, 0, 0);
            boolean nudged = p.origin().equals(new BlockPos(-2484, 9, -2478));
            s.undoPlacement(); // the five nudges
            boolean u1 = p.origin().equals(new BlockPos(-2489, 9, -2478)) && p.mirror() == Placement.MIRROR_Z;
            s.undoPlacement(); s.undoPlacement(); // mirror, turn
            boolean u2 = p.rotation() == r0 && p.mirror() == m0 && p.origin().equals(new BlockPos(-2489, 9, -2478));
            s.undoPlacement();
            boolean u3 = p.origin().equals(start);
            s.redoPlacement();
            boolean r1 = p.origin().equals(new BlockPos(-2489, 9, -2478));
            s.moveTo(start);
            boolean cleared = !s.canRedo();
            s.setRotation(r0); s.setMirror(m0);
            s.moveTo(start);
            s.verifyNow();
            return moved + "," + turned + "," + nudged + "," + u1 + "," + u2 + "," + u3 + "," + r1 + "," + cleared + "," + p.origin().equals(start);
        });
        check(um.equals("true,true,true,true,true,true,true,true,true"), "Schematics placement: exact move and turn, Undo / Redo, held nudges undo as one (" + um + ")");

        // The screen: type a coordinate and press Enter; paste x y z; the arrow keys.
        ctx.runOnClient(c -> SchematicBrowserScreen.open(null));
        ctx.waitTicks(5);
        String typed = ctx.computeOnClient(c -> {
            var sc = (SchematicBrowserScreen) c.screen;
            Schematics s = mod();
            BlockPos start = s.placement().origin();
            sc.typeInto(0, "-2489");
            return start.getX() + "|" + start.getY() + "|" + start.getZ();
        });
        ctx.waitTicks(3);
        ctx.takeScreenshot("schematics-placement-typing");
        String after = ctx.computeOnClient(c -> {
            var sc = (SchematicBrowserScreen) c.screen;
            Schematics s = mod();
            sc.keyPressed(new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_RETURN, 0, 0));
            boolean x = s.placement().origin().getX() == -2489;
            sc.keyPressed(new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_UP, 0, 0));
            boolean up = s.placement().origin().getX() == -2488 && sc.axisText(0).equals("-2488");
            sc.typeInto(1, "-2489, 9, -2478");
            sc.keyPressed(new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_RETURN, 0, 0));
            boolean all = s.placement().origin().equals(new BlockPos(-2489, 9, -2478));
            sc.typeInto(2, "nope");
            sc.keyPressed(new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_RETURN, 0, 0));
            boolean kept = s.placement().origin().getZ() == -2478;
            sc.keyPressed(new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE, 0, 0));
            sc.keyPressed(new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_Z, 0, com.mojang.blaze3d.platform.InputConstants.MOD_CONTROL));
            boolean undone = s.placement().origin().equals(new BlockPos(-2488, s.placement().origin().getY(), s.placement().origin().getZ()));
            return x + "," + up + "," + all + "," + kept + "," + undone;
        });
        ctx.waitTicks(3);
        ctx.takeScreenshot("schematics-placement");
        check(after.equals("true,true,true,true,true"), "Schematics placement screen: typed X + Enter, arrow keys, pasted x y z, a bad entry refused, Ctrl+Z (" + after + ")");
        themeShots(ctx);
        ctx.runOnClient(c -> {
            String[] st = typed.split("\\|");
            mod().moveTo(new BlockPos(Integer.parseInt(st[0]), Integer.parseInt(st[1]), Integer.parseInt(st[2])));
            c.setScreen(null);
        });
        ctx.waitTicks(2);
        ctx.runOnClient(c -> mod().verifyNow());
    }

    /** The Schematics screen and HUD in several colour themes (John: "it looks basic with my colors"). */
    private static void themeShots(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> net.evadeclient.util.Notifications.clear());
        String before = ctx.computeOnClient(c -> net.evadeclient.util.ThemeStudio.export(EvadeClient.modules.get(net.evadeclient.module.client.ClientSettings.class)));
        String[][] themes = {
                {"default", null},
                {"blue-midnight", "EVTH1:Midnight,Blue,E11D2E,0,0,0"},
                {"purple-oled", "EVTH1:OLED,Purple,E11D2E,0,0,0"},
                {"green-custom", "EVTH1:Modern,Green,E11D2E,0B1A14,12261E,D8F5E6"},
                {"gold-classic", "EVTH1:Classic,Gold,E11D2E,0,0,0"},
        };
        ctx.runOnClient(c -> {
            EvadeClient.modules.get(SchematicMaterialsHud.class).setEnabled(true);
            ((BooleanSetting) setting("Verifier")).set(true);
        });
        for (String[] t : themes) {
            String err = ctx.computeOnClient(c -> t[1] == null ? null
                    : net.evadeclient.util.ThemeStudio.importCode(EvadeClient.modules.get(net.evadeclient.module.client.ClientSettings.class), t[1]));
            check(err == null, "Schematics theme shots: " + t[0] + " applies (" + err + ")");
            ctx.runOnClient(c -> SchematicBrowserScreen.open(null));
            ctx.waitTicks(8);
            ctx.takeScreenshot("schematics-theme-" + t[0]);
            ctx.runOnClient(c -> c.setScreen(null));
            ctx.waitTicks(4);
            ctx.takeScreenshot("schematics-hud-" + t[0]);
        }
        ctx.runOnClient(c -> net.evadeclient.util.ThemeStudio.importCode(EvadeClient.modules.get(net.evadeclient.module.client.ClientSettings.class), before));
        ctx.runOnClient(c -> SchematicBrowserScreen.open(null));
        ctx.waitTicks(3);
    }

    private static void saveSelection(ClientGameTestContext ctx, Path dir) {
        String saved = ctx.computeOnClient(c -> {
            Schematics s = mod();
            s.setCorner(1, new BlockPos(20, -61, 20));
            s.setCorner(2, new BlockPos(23, -59, 22));
            String a = s.saveSelection(TEST_PREFIX + "saved", false);
            String b = s.saveSelection(TEST_PREFIX + "saved", true);
            try {
                s.setCorner(2, new BlockPos(20, -61, 20 + 16 * 40));
                s.saveSelection(TEST_PREFIX + "far", false);
                return a + "|" + b + "|saved-unloaded";
            } catch (net.evadeclient.command.CommandManager.CommandError e) {
                s.setCorner(2, new BlockPos(23, -59, 22));
                return a + "|" + b + "|refused";
            }
        });
        String[] f = saved.split("\\|");
        check(f[2].equals("refused"), "Schematics: saving an area that isn't loaded is refused");
        try {
            Schematic lit = SchematicIO.read(dir.resolve(f[0]));
            Schematic nbt = SchematicIO.read(dir.resolve(f[1]));
            String world = ctx.computeOnClient(c -> {
                StringBuilder ok = new StringBuilder();
                boolean match = true;
                for (int y = 0; y < 3; y++) for (int z = 0; z < 3; z++) for (int x = 0; x < 4; x++)
                    match &= c.level.getBlockState(new BlockPos(20 + x, -61 + y, 20 + z)) == lit.stateAt(x, y, z)
                            && lit.stateAt(x, y, z) == nbt.stateAt(x, y, z);
                return ok.append(match).toString();
            });
            check(lit.sizeX == 4 && lit.sizeY == 3 && lit.sizeZ == 3 && world.equals("true"),
                    "Schematics: a marked area saves as .litematic and .nbt with the blocks you see (" + f[0] + ", " + f[1] + ")");
            BlockPos spot = new BlockPos(20, -61, 20);
            Path sponge = dir.resolve(TEST_PREFIX + "saved-we.schem");
            Files.write(sponge, SchematicIO.gzip(SchematicIO.spongeTag(lit, 3)));
            Schematic we = SchematicIO.read(sponge);
            check(spot.equals(lit.savedAt) && spot.equals(nbt.savedAt) && spot.equals(we.savedAt) && house().savedAt == null,
                    "Schematics: saves remember where they came from (.litematic, .nbt, .schem Offset) for Saved spot (" + lit.savedAt + ", " + nbt.savedAt + ", " + we.savedAt + ")");
            String back = ctx.computeOnClient(c -> {
                Schematics s = mod();
                Placement before = s.placement();
                BlockPos o = before.origin();
                int rot = before.rotation();
                s.use(lit, f[0], new BlockPos(0, -50, 0));
                s.setRotation(1);
                boolean ok = s.putBack() && s.placement().origin().equals(spot) && s.placement().rotation() == 0;
                s.use(before.schematic, before.file, o);
                s.placement().setRotation(rot);
                boolean none = !s.putBack();
                return ok + "," + none;
            });
            check(back.equals("true,true"), "Schematics: Saved spot puts it back exactly, unturned; a file without one says so (" + back + ")");
        } catch (Exception e) {
            throw new AssertionError("FAILED: Schematics: saved files read back: " + e);
        }
    }

    private static void screens(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> {
            c.player.setYRot(-40);
            c.player.setXRot(35);
            MaterialListScreen.open(null);
        });
        ctx.waitTicks(10);
        ctx.takeScreenshot("schematics-material-list");
        int rows = ctx.computeOnClient(c -> c.screen instanceof MaterialListScreen s ? s.rows().size() : -1);
        check(rows == 5, "Schematics: the material list screen shows the 5 items (" + rows + ")");
        String clip = ctx.computeOnClient(c -> {
            ((MaterialListScreen) c.screen).copy();
            return c.keyboardHandler.getClipboard();
        });
        check(clip.startsWith("Materials for house"), "Schematics: Copy puts the list on the clipboard");
        ctx.runOnClient(c -> SchematicBrowserScreen.open(null));
        ctx.waitTicks(10);
        ctx.takeScreenshot("schematics-browser");
        boolean browser = ctx.computeOnClient(c -> c.screen instanceof SchematicBrowserScreen);
        check(browser, "Schematics: the schematic browser opens");
        ctx.runOnClient(c -> c.setScreen(null));
        ctx.waitTicks(2);
    }

    private static void serverRules(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            Schematics s = mod();
            StringBuilder out = new StringBuilder();
            ServerRules.set(Set.of("schematics"));
            out.append(!s.isEnabled()).append(',');
            s.setEnabled(true);
            out.append(!s.isEnabled()).append(',');
            boolean refused;
            try { s.command(new String[]{"schem", "verify"}); refused = false; }
            catch (net.evadeclient.command.CommandManager.CommandError e) { refused = true; }
            out.append(refused).append(',');
            out.append(EvadeClient.modules.get(SchematicMaterialsHud.class).textForTest().isEmpty()).append(',');
            ServerRules.set(Set.of());
            out.append(s.isEnabled());
            return out.toString();
        });
        String[] p = r.split(",");
        check(p[0].equals("true"), "Schematics: a server rule switches Schematics off");
        check(p[1].equals("true"), "Schematics: it can't be switched back on while the rule stands");
        check(p[2].equals("true"), "Schematics: .schem commands are refused while the server forbids it");
        check(p[3].equals("true"), "Schematics: the materials HUD line hides while the server forbids it");
        check(p[4].equals("true"), "Schematics: it comes back on when the rule lifts");
        // Coming back on re-reads this world's saved placement.
        boolean back = false;
        for (int i = 0; i < 60 && !back; i++) {
            ctx.waitTick();
            back = ctx.computeOnClient(c -> mod().placement() != null && !mod().loading());
        }
        check(back, "Schematics: the placement saved for this world comes back");
        ctx.runOnClient(c -> mod().moveTo(O));
    }

    private static void paste(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        BlockPos at = new BlockPos(40, -60, 40);
        boolean cheats = sp.getServer().computeOnServer(s -> s.getPlayerList().isAllowCommandsForAllPlayers());
        if (!cheats) {
            String[] msg = new String[1];
            ctx.runOnClient(c -> { mod().moveTo(at); SingleplayerPaste.paste(mod().placement(), true, m -> msg[0] = m); });
            ctx.waitTicks(5);
            String m = ctx.computeOnClient(c -> msg[0]);
            boolean untouched = ctx.computeOnClient(c -> c.level.getBlockState(at).isAir());
            check(m != null && m.startsWith("Paste needs cheats") && untouched, "Schematics: paste is refused without cheats (" + m + ")");
            sp.getServer().runOnServer(s -> s.getPlayerList().setAllowCommandsForAllPlayers(true));
        }
        try {
            String[] msg = new String[1];
            ctx.runOnClient(c -> { mod().moveTo(at); SingleplayerPaste.paste(mod().placement(), true, m -> msg[0] = m); });
            for (int i = 0; i < 40 && ctx.computeOnClient(c -> msg[0] == null); i++) ctx.waitTick();
            ctx.waitTicks(5);
            int[] v = ctx.computeOnClient(c -> {
                var r = mod().verifyNow();
                return new int[]{r.count(SchematicVerifier.CORRECT), r.count(SchematicVerifier.MISSING) + r.count(SchematicVerifier.WRONG) + r.count(SchematicVerifier.WRONG_STATE)};
            });
            check(v[0] == 16 && v[1] == 0, "Schematics: paste in singleplayer builds it (" + ctx.computeOnClient(c -> msg[0]) + "; correct " + v[0] + ")");
            ctx.takeScreenshot("schematics-pasted");
            msg[0] = null;
            ctx.runOnClient(c -> SingleplayerPaste.undo(m -> msg[0] = m));
            for (int i = 0; i < 40 && ctx.computeOnClient(c -> msg[0] == null); i++) ctx.waitTick();
            ctx.waitTicks(5);
            int correct = ctx.computeOnClient(c -> mod().verifyNow().count(SchematicVerifier.CORRECT));
            check(correct == 0, "Schematics: undo puts back what the paste replaced (" + ctx.computeOnClient(c -> msg[0]) + ")");
        } finally {
            if (!cheats) sp.getServer().runOnServer(s -> s.getPlayerList().setAllowCommandsForAllPlayers(false));
        }
        String mp = ctx.computeOnClient(c -> SingleplayerPaste.unavailableReason());
        check(mp == null, "Schematics: paste is offered in singleplayer (and checks for the built-in server)");
        ctx.runOnClient(c -> mod().moveTo(O));
    }

    /**
     * Paste on a server: what Evade sends to the Evade Server API plugin, decoded the way the plugin decodes it, puts
     * every block of a turned and mirrored placement in the right spot with the right state. In singleplayer the
     * server paste is never offered (no plugin), even if a "paste.allowed" message turned up.
     */
    private static void serverPasteStream(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            Placement p = mod().placement();
            int rot = p.rotation(), mir = p.mirror();
            int bad = 0, checked = 0, set = 0;
            try {
                for (int[] rm : new int[][]{{1, 0}, {2, Placement.MIRROR_X}, {3, Placement.MIRROR_Z}}) {
                    p.setRotation(rm[0]);
                    p.setMirror(rm[1]);
                    String[] out = net.evadeclient.api.ApiPaste.roundTripForTest(p, false);
                    BlockPos o = p.origin();
                    int i = 0;
                    for (int y = 0; y < p.sizeY(); y++) for (int z = 0; z < p.sizeZ(); z++) for (int x = 0; x < p.sizeX(); x++, i++) {
                        BlockState want = p.stateAtWorld(o.getX() + x, o.getY() + y, o.getZ() + z);
                        String w = want == null || want.isAir() ? null : net.minecraft.commands.arguments.blocks.BlockStateParser.serialize(want);
                        checked++;
                        if (w != null) set++;
                        if (!java.util.Objects.equals(w, out[i])) bad++;
                    }
                }
            } finally {
                p.setMirror(mir);
                p.setRotation(rot);
            }
            com.google.gson.JsonObject m = new com.google.gson.JsonObject();
            m.addProperty("type", "paste.allowed");
            m.addProperty("allowed", true);
            net.evadeclient.api.ServerApi.handle(m);
            boolean offered = net.evadeclient.api.ApiPaste.allowed();
            net.evadeclient.api.ServerApi.clear();
            return bad + "," + checked + "," + set + "," + offered;
        });
        String[] v = r.split(",");
        check(v[0].equals("0") && Integer.parseInt(v[2]) > 0, "Schematics: a server paste sends every block to the right spot, turned and mirrored (" + v[1] + " spots, " + v[2] + " blocks, " + v[0] + " wrong)");
        check(v[3].equals("false"), "Schematics: server paste is never offered in singleplayer, even if told it's allowed");
    }

    /** A big block: stone with a glass checker every 8th layer, all solid (no air to skip). */
    private static Schematic solidBlock(int sx, int sy, int sz) {
        BlockState[] palette = {null, Blocks.STONE.defaultBlockState(), Blocks.GLASS.defaultBlockState()};
        short[] b = new short[sx * sy * sz];
        int i = 0;
        for (int y = 0; y < sy; y++) for (int z = 0; z < sz; z++) for (int x = 0; x < sx; x++)
            b[i++] = (short) (y % 8 == 7 && ((x + z) & 1) == 0 ? 2 : 1);
        return new Schematic("ten-million", "Litematic", "test", sx, sy, sz, palette, b, 1, 0);
    }

    /** Paste in Singleplayer takes up to 10 million blocks (it was 2 million), and undo still puts them all back. */
    private static void bigPaste(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        Placement prev = ctx.computeOnClient(c -> mod().placement());
        boolean cheats = sp.getServer().computeOnServer(s -> s.getPlayerList().isAllowCommandsForAllPlayers());
        if (!cheats) sp.getServer().runOnServer(s -> s.getPlayerList().setAllowCommandsForAllPlayers(true));
        BlockPos at = new BlockPos(3000, -60, 3000);
        int sx = 390, sy = 64, sz = 390; // 9,734,400 blocks
        try {
            // Over the limit is refused before anything happens.
            String[] msg = new String[1];
            ctx.runOnClient(c -> {
                mod().use(solidBlock(400, 64, 400), TEST_PREFIX + "too-big.litematic", at);
                SingleplayerPaste.paste(mod().placement(), true, m -> msg[0] = m);
            });
            String over = ctx.computeOnClient(c -> msg[0]);
            check(over != null && over.contains("too many") && over.contains("10,000,000"),
                    "Schematics: a paste over 10 million blocks is refused (" + over + ")");

            msg[0] = null;
            long[] mem = new long[2];
            ctx.runOnClient(c -> {
                Runtime rt = Runtime.getRuntime();
                System.gc();
                mem[0] = rt.totalMemory() - rt.freeMemory();
                mod().use(solidBlock(sx, sy, sz), TEST_PREFIX + "ten-million.litematic", at);
                SingleplayerPaste.paste(mod().placement(), true, m -> { if (!m.startsWith("Pasting")) msg[0] = m; });
            });
            long t0 = System.nanoTime();
            for (int i = 0; i < 12000 && ctx.computeOnClient(c -> msg[0] == null); i++) {
                ctx.waitTick();
                if (i % 40 == 0) {
                    long used = ctx.computeOnClient(c -> { Runtime rt = Runtime.getRuntime(); return rt.totalMemory() - rt.freeMemory(); });
                    mem[1] = Math.max(mem[1], used);
                }
            }
            double secs = (System.nanoTime() - t0) / 1e9;
            String done = ctx.computeOnClient(c -> msg[0]);
            BlockState[] probe = sp.getServer().computeOnServer(s -> {
                var w = s.overworld();
                return new BlockState[]{w.getBlockState(at), w.getBlockState(at.offset(sx - 1, sy - 1, sz - 1)),
                        w.getBlockState(at.offset(sx / 2, 7, sz / 2)), w.getBlockState(at.offset(sx / 2 + 1, 7, sz / 2)),
                        w.getBlockState(at.offset(sx, 0, 0))};
            });
            boolean right = probe[0].is(Blocks.STONE) && probe[1].is(Blocks.GLASS) && probe[2].is(Blocks.GLASS)
                    && probe[3].is(Blocks.STONE) && !probe[4].is(Blocks.STONE);
            EvadeClient.LOG.info("[gametest] BIGPASTE {} blocks in {} s; heap before {} MB, peak {} MB; {}",
                    (long) sx * sy * sz, String.format(java.util.Locale.ROOT, "%.1f", secs), mem[0] >> 20, mem[1] >> 20, done);
            check(done != null && done.startsWith("Pasted: 9,734,400") && right,
                    "Schematics: Paste in Singleplayer builds a 9.7 million block schematic (" + done + ", "
                            + String.format(java.util.Locale.ROOT, "%.0f", secs) + " s)");

            msg[0] = null;
            ctx.runOnClient(c -> SingleplayerPaste.undo(m -> msg[0] = m));
            for (int i = 0; i < 12000 && ctx.computeOnClient(c -> msg[0] == null); i++) ctx.waitTick();
            String undone = ctx.computeOnClient(c -> msg[0]);
            boolean back = sp.getServer().computeOnServer(s -> {
                var w = s.overworld();
                return !w.getBlockState(at.offset(sx / 2, 7, sz / 2)).is(Blocks.GLASS) && !w.getBlockState(at.offset(sx - 1, sy - 1, sz - 1)).is(Blocks.GLASS);
            });
            check(undone != null && undone.startsWith("Undone: 9,734,400") && back,
                    "Schematics: undo puts back all 9.7 million blocks (" + undone + ")");
        } finally {
            if (!cheats) sp.getServer().runOnServer(s -> s.getPlayerList().setAllowCommandsForAllPlayers(false));
            ctx.runOnClient(c -> {
                mod().use(prev.schematic, prev.file, prev.origin());
                mod().placement().setMirror(prev.mirror());
                mod().placement().setRotation(prev.rotation());
            });
        }
    }

    private static void fpsCost(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> { mod().unload(); Benchmark.setQuiet(true); });
        ctx.waitTicks(10);
        ctx.runOnClient(c -> Benchmark.start(4));
        ctx.waitTicks(20 * 5 + 10);
        Benchmark.Result off = ctx.computeOnClient(c -> Benchmark.last());
        ctx.runOnClient(c -> mod().load(TEST_PREFIX + "big.litematic"));
        boolean loaded = waitLoaded(ctx, TEST_PREFIX + "big.litematic");
        ctx.runOnClient(c -> ((ModeSetting) setting("Ghost Area")).set("Around You"));
        int[] mesh = ctx.computeOnClient(c -> {
            mod().moveTo(new BlockPos(c.player.getBlockX() - 32, -60, c.player.getBlockZ() - 32));
            var r = mod().verifyNow();
            return new int[]{r.mesh().blocks(), r.mesh().quads()};
        });
        ctx.waitTicks(20);
        ctx.takeScreenshot("schematics-big-ghost");
        ctx.runOnClient(c -> Benchmark.start(4));
        ctx.waitTicks(20 * 5 + 10);
        Benchmark.Result on = ctx.computeOnClient(c -> Benchmark.last());
        ctx.runOnClient(c -> Benchmark.setQuiet(false));
        if (off != null && on != null) EvadeClient.LOG.info("[gametest] SCHEMFPS off {} FPS (1% low {}), on {} FPS (1% low {}) with {} ghost blocks / {} faces",
                String.format(Locale.ROOT, "%.0f", off.avgFps()), String.format(Locale.ROOT, "%.0f", off.low1()),
                String.format(Locale.ROOT, "%.0f", on.avgFps()), String.format(Locale.ROOT, "%.0f", on.low1()), mesh[0], mesh[1]);
        check(loaded && mesh[0] == 15000, "Schematics: a 24,576-block checkerboard is capped at Max Ghost Blocks (" + mesh[0] + " blocks, " + mesh[1] + " faces)");
        check(on != null && on.avgFps() > 0, "Schematics: the benchmark runs with a big ghost on screen");
        ctx.runOnClient(c -> ((ModeSetting) setting("Ghost Area")).set("Whole Build"));
        wholeBase(ctx, off);
    }

    /**
     * Dec 9 2026 (John): a 15 x 15 chunk schematic only showed a ball of ghosts around him (Ghost Range 48, nearest
     * 15,000). With Ghost Area on Whole Build every block shows, flat sides merged, and the game stays smooth.
     */
    private static void wholeBase(ClientGameTestContext ctx, Benchmark.Result off) {
        Schematic base = base();
        long solidBlocks = base.solidBlocks();
        // Sync build (verifyNow): the whole box, far beyond the old range.
        long t0 = System.nanoTime();
        int[] sync = ctx.computeOnClient(c -> {
            mod().use(base, TEST_PREFIX + "base.litematic", new BlockPos(c.player.getBlockX() - 120, -60, c.player.getBlockZ() + 20));
            var r = mod().verifyNow();
            int[] span = r.mesh().layerSpan();
            return new int[]{r.mesh().blocks(), r.mesh().quads(), span == null ? -1 : span[0], span == null ? -1 : span[1],
                    r.count(net.evadeclient.schematic.SchematicVerifier.EXTRA), r.count(net.evadeclient.schematic.SchematicVerifier.CORRECT)};
        });
        long ms = (System.nanoTime() - t0) / 1_000_000;
        EvadeClient.LOG.info("[gametest] SCHEMBASE {} solid blocks, mesh {} blocks / {} quads, layers {}..{}, verify + mesh {} ms",
                solidBlocks, sync[0], sync[1], sync[2], sync[3], ms);
        // Earlier tests in a full run can leave blocks inside the base's box: those show too (red, "in the way"),
        // and blocks that already match may be left out, so the mesh is the base plus what's in the way.
        check(meshMatches(sync[0], solidBlocks, sync[4], sync[5]) && sync[2] == 0 && sync[3] == 62,
                "Schematics whole build: every block of a 241 x 129 x 241 base shows, bottom to top (" + sync[0] + " of " + solidBlocks
                        + " blocks, " + sync[4] + " in the way, " + sync[5] + " already right, layers " + sync[2] + ".." + sync[3] + ")");
        // Without merging the walls alone would be ~4 x 240 x 60 x 2 faces; merged it's a small fraction.
        check(sync[1] > 0 && sync[1] < 40_000, "Schematics whole build: flat sides merge into big faces (" + sync[1] + " quads for " + sync[0] + " blocks)");

        // The live path: passes on ticks, the mesh built on the worker and swapped in.
        ctx.runOnClient(c -> { mod().verifier().clear(); mod().moveTo(mod().placement().origin().offset(1, 0, 0)); });
        int waited = 0;
        boolean ready = false;
        while (waited < 20 * 60 && !ready) {
            ctx.waitTicks(10);
            waited += 10;
            ready = ctx.computeOnClient(c -> {
                var v = mod().verifier();
                var r = v.last();
                return r != null && !v.running() && !v.meshPending() && meshMatches(r.mesh().blocks(), solidBlocks,
                        r.count(net.evadeclient.schematic.SchematicVerifier.EXTRA), r.count(net.evadeclient.schematic.SchematicVerifier.CORRECT));
            });
        }
        check(ready, "Schematics whole build: the live pass and the worker-built mesh show all of it (" + waited / 20 + " s)");
        // Frame cost, looking straight at it (no spin), against the same view with nothing loaded.
        // Ghost colours by block (Verifier off), as John uses it: the case where the fewest faces merge.
        ctx.runOnClient(c -> { mod().unload(); ((BooleanSetting) setting("Verifier")).set(false); });
        Benchmark.Result clean = benchFacing(ctx, false, "schematics-whole-base-none");
        ctx.runOnClient(c -> mod().use(base, TEST_PREFIX + "base.litematic", new BlockPos(c.player.getBlockX() - 120, -60, c.player.getBlockZ() + 20)));
        waitMesh(ctx, solidBlocks);
        Benchmark.Result tidy = benchFacing(ctx, true, "schematics-whole-base");
        Schematic messy = base(true);
        long messyBlocks = messy.solidBlocks();
        int messyQuads = ctx.computeOnClient(c -> {
            mod().use(messy, TEST_PREFIX + "messy.litematic", new BlockPos(c.player.getBlockX() - 120, -60, c.player.getBlockZ() + 20));
            return mod().verifyNow().mesh().quads();
        });
        Benchmark.Result worst = benchFacing(ctx, true, "schematics-whole-base-messy");
        EvadeClient.LOG.info("[gametest] SCHEMBASEFPS none {} | tidy base ({} quads) {} | messy base ({} blocks, {} quads) {}",
                fps(clean), sync[1], fps(tidy), messyBlocks, messyQuads, fps(worst));
        check(clean != null && tidy != null && worst != null, "Schematics whole build: the benchmark runs looking at the whole base");
        // Software GL (this test machine) draws every see-through layer on the CPU, so these are worst-case numbers.
        if (clean != null && tidy != null && worst != null)
            check(tidy.avgFps() >= clean.avgFps() * 0.75 && worst.avgFps() >= clean.avgFps() * 0.6,
                    "Schematics whole build: a 241 x 129 x 241 base stays smooth even on software GL (none " + fps(clean) + "; tidy " + fps(tidy) + "; 12 mixed kinds " + fps(worst) + ")");
        check(messyQuads < 80_000, "Schematics whole build: far ghosts merge even with 12 mixed block kinds (" + messyQuads + " quads)");
        ctx.runOnClient(c -> mod().unload());
    }

    // ------------------------------------------------------------------ printer

    private static void printerRules(ClientGameTestContext ctx) {
        check(Schematics.printerBannedHost("mc.hypixel.net") && Schematics.printerBannedHost("hypixel.net")
                && Schematics.printerBannedHost("play.cubecraft.net"), "Printer: never on networks that ban printers (Hypixel, CubeCraft...)");
        check(!Schematics.printerBannedHost("play.myfactions.net") && !Schematics.printerBannedHost("nothypixel.net"),
                "Printer: other servers aren't on the banned list (only whole address parts match)");
        boolean off = ctx.computeOnClient(c -> {
            Schematics m = mod();
            for (Setting<?> st : m.getSettings()) if (st.getName().equals("Printer")) return !((BooleanSetting) st).get();
            return false;
        });
        check(off, "Printer: off by default");
        // Flooded bases: water, bubble columns and kelp where the schematic wants air aren't "extra" (pink).
        BlockState air = Blocks.AIR.defaultBlockState();
        boolean was = SchematicVerifier.ignoreWater;
        try {
            SchematicVerifier.ignoreWater = true;
            check(SchematicVerifier.compare(air, Blocks.WATER.defaultBlockState()) == SchematicVerifier.NONE
                    && SchematicVerifier.compare(air, Blocks.BUBBLE_COLUMN.defaultBlockState()) == SchematicVerifier.NONE
                    && SchematicVerifier.compare(air, Blocks.KELP.defaultBlockState()) == SchematicVerifier.NONE
                    && SchematicVerifier.compare(air, Blocks.KELP_PLANT.defaultBlockState()) == SchematicVerifier.NONE,
                    "Schematics: Ignore Water counts water, bubble columns and kelp as air");
            BlockState st = Blocks.OAK_STAIRS.defaultBlockState();
            check(SchematicVerifier.compare(st, st.setValue(BlockStateProperties.WATERLOGGED, true)) == SchematicVerifier.CORRECT,
                    "Schematics: Ignore Water accepts a waterlogged block as right");
            SchematicVerifier.ignoreWater = false;
            check(SchematicVerifier.compare(air, Blocks.KELP.defaultBlockState()) == SchematicVerifier.EXTRA,
                    "Schematics: with Ignore Water off, kelp where air should be is extra again");
        } finally {
            SchematicVerifier.ignoreWater = was;
        }
        // Old MCEdit .schematic: red wool (35:14) and oak stairs facing south (53:2).
        CompoundTag t = new CompoundTag();
        t.putShort("Width", (short) 2);
        t.putShort("Height", (short) 1);
        t.putShort("Length", (short) 1);
        t.putString("Materials", "Alpha");
        t.putByteArray("Blocks", new byte[]{35, 53});
        t.putByteArray("Data", new byte[]{14, 2});
        try {
            Schematic old = SchematicIO.read(SchematicIO.gzip(t), "old.schematic");
            check(old.stateAt(0, 0, 0) == SchematicIO.parseState("minecraft:red_wool", Map.of())
                    && old.stateAt(1, 0, 0).getBlock() == Blocks.OAK_STAIRS
                    && old.stateAt(1, 0, 0).getValue(StairBlock.FACING) == Direction.SOUTH,
                    "Schematics: old MCEdit .schematic files load (numeric ids and data mapped to today's blocks)");
        } catch (Exception e) {
            check(false, "Schematics: old MCEdit .schematic files load (" + e + ")");
        }
    }

    private static void setPrinter(ClientGameTestContext ctx, boolean on) {
        ctx.runOnClient(c -> {
            Schematics m = mod();
            for (Setting<?> st : m.getSettings()) if (st.getName().equals("Printer")) ((BooleanSetting) st).set(on);
            m.setPrinting(on);
        });
    }

    private static void printer(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var server = sp.getServer();
        // (fill handles at most 32,768 blocks at once: keep the cleared area small)
        server.runCommand("fill 12 -60 12 30 -50 30 air");
        server.runCommand("fill 12 -61 12 30 -61 30 grass_block");
        server.runCommand("gamemode survival @a");
        server.runCommand("clear @a");
        server.runCommand("give @a stone 64");
        server.runCommand("give @a oak_planks 16");
        server.runCommand("give @a oak_stairs 4");
        server.runCommand("give @a glass 4");
        server.runCommand("give @a oak_slab 8");
        // Stand just west of the house, looking north: the stairs (facing east) have to wait for you to turn.
        server.runCommand("tp @a 19.5 -60 21.5 180 30");
        ctx.waitTicks(10);
        ctx.runOnClient(c -> {
            mod().setEnabled(true);
            mod().use(house(), TEST_PREFIX + "house.litematic", O);
            for (Setting<?> st : mod().getSettings()) if (st.getName().equals("Layers")) ((ModeSetting) st).set("All");
        });
        String why = ctx.computeOnClient(c -> mod().printerBlockReason());
        check(why == null, "Printer: allowed in your own singleplayer world (" + why + ")");
        setPrinter(ctx, true);
        long startTick = ctx.computeOnClient(c -> net.evadeclient.EvadeClient.ticks);
        ctx.waitTicks(100);
        int[] r = ctx.computeOnClient(c -> {
            var v = mod().verifyNow();
            return new int[]{v.count(SchematicVerifier.CORRECT), mod().printer().placedTotal(), (int) net.evadeclient.EvadeClient.ticks};
        });
        String hint = ctx.computeOnClient(c -> String.join("; ", mod().printer().hintLines()) + " / " + mod().printerStatus());
        EvadeClient.LOG.info("[gametest] PRINTER after 100 ticks: {} correct, {} placed, hint {}", r[0], r[1], hint);
        int ticks = (int) (r[2] - startTick);
        check(r[1] >= 8, "Printer: places the missing blocks around you in survival (" + r[1] + " placed, " + r[0] + " of 16 right)");
        check(r[1] <= ticks * 5 / 20 + 2, "Printer: no faster than Blocks Per Second (5): " + r[1] + " in " + ticks + " ticks");
        ctx.takeScreenshot("printer-house");
        check(r[0] >= 14, "Printer: builds the house's floor, walls and the double slab (" + r[0] + " of 16 right; the stairs wait for you)");
        // One stairs block facing east, two blocks in front of you while you face north: it waits and says which way.
        server.runCommand("fill 12 -60 12 30 -50 30 air");
        server.runCommand("tp @a 19.5 -60 21.5 180 30");
        ctx.waitTicks(5);
        ctx.runOnClient(c -> {
            BlockState[] pal = {null, Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST)};
            mod().use(new Schematic("stairs", "Litematic", "test", 1, 1, 1, pal, new short[]{1}, 1, 0), TEST_PREFIX + "stairs.litematic", new BlockPos(19, -60, 19));
        });
        ctx.waitTicks(20);
        String hint2 = ctx.computeOnClient(c -> String.join("; ", mod().printer().hintLines()) + " / " + mod().printerStatus());
        boolean stairsWaiting = ctx.computeOnClient(c -> c.level.getBlockState(new BlockPos(19, -60, 19)).isAir());
        String card = ctx.computeOnClient(c -> String.join(" | ", EvadeClient.modules.get(net.evadeclient.module.hud.PrinterHud.class).textForTest()));
        ctx.takeScreenshot("printer-hud-turn");
        check(card.contains("Printer · Waiting") && card.contains("Turn right to face East") && !card.contains("left |"), "Printer HUD: says it's waiting and to turn right to face east (" + card + ")");
        check(stairsWaiting && hint2.contains("Face East"), "Printer: a block that would face the wrong way waits and says which way to face (" + hint2 + ")");
        // Turn east by hand: the stairs go in, facing east.
        ctx.runOnClient(c -> { c.player.setYRot(-90f); c.player.setXRot(35f); });
        ctx.waitTicks(20);
        BlockState stairs = ctx.computeOnClient(c -> c.level.getBlockState(new BlockPos(19, -60, 19)));
        check(stairs.getBlock() == Blocks.OAK_STAIRS && stairs.getValue(StairBlock.FACING) == Direction.EAST,
                "Printer: once you face east the stairs are placed facing east (" + stairs + ")");
        // Turn To Place: a stairs block facing west while you face north, looking steeply down. The printer turns your
        // real view west (levelled to 40 degrees), the server sees that same rotation, and the stairs go in facing west.
        server.runCommand("fill 12 -60 12 30 -50 30 air");
        server.runCommand("give @a oak_stairs 4");
        server.runCommand("tp @a 19.5 -60 21.5 180 70");
        ctx.waitTicks(5);
        ctx.runOnClient(c -> {
            for (Setting<?> st : mod().getSettings()) if (st.getName().equals("Turn To Place")) ((BooleanSetting) st).set(true);
            BlockState[] pal = {null, Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST)};
            mod().use(new Schematic("stairs-west", "Litematic", "test", 1, 1, 1, pal, new short[]{1}, 1, 0), TEST_PREFIX + "stairs-west.litematic", new BlockPos(19, -60, 19));
        });
        ctx.waitTicks(30);
        BlockState west = ctx.computeOnClient(c -> c.level.getBlockState(new BlockPos(19, -60, 19)));
        float[] rot = ctx.computeOnClient(c -> new float[]{Mth.wrapDegrees(c.player.getYRot()), c.player.getXRot(), mod().printer().turns()});
        float serverYaw = sp.getServer().computeOnServer(s -> Mth.wrapDegrees(s.getPlayerList().getPlayers().get(0).getYRot()));
        check(west.getBlock() == Blocks.OAK_STAIRS && west.getValue(StairBlock.FACING) == Direction.WEST
                        && Math.abs(rot[0] - 90f) < 1f && rot[1] <= 40f && Math.abs(serverYaw - 90f) < 1f && rot[2] >= 1,
                "Printer: Turn To Place turns your real view west and places the stairs facing west (" + west + ", yaw " + rot[0]
                        + ", pitch " + rot[1] + ", server sees yaw " + serverYaw + ", turns " + (int) rot[2] + ")");
        ctx.runOnClient(c -> { for (Setting<?> st : mod().getSettings()) if (st.getName().equals("Turn To Place")) ((BooleanSetting) st).set(false); });
        inventoryPrinting(ctx, sp);
        int slot = ctx.computeOnClient(c -> c.player.getInventory().getSelectedSlot());
        setPrinter(ctx, false);
        ctx.waitTicks(2);
        boolean stopped = ctx.computeOnClient(c -> !mod().printingActive());
        check(stopped, "Printer: stops when switched off (held slot was " + slot + ")");
        server.runCommand("gamemode creative @a");
        server.runCommand("clear @a");
        server.runCommand("fill 12 -60 12 30 -50 30 air");
    }

    /** Snow layers (and other thin, stackable blocks): placed, and stacked to the schematic's height. */
    static void snow(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var server = sp.getServer();
        server.runCommand("fill 12 -60 12 30 -50 30 air");
        server.runCommand("fill 12 -61 12 30 -61 30 grass_block");
        server.runCommand("gamemode survival @a");
        server.runCommand("clear @a");
        server.runCommand("give @a snow 64");
        server.runCommand("give @a sea_pickle 8");
        server.runCommand("give @a candle 8");
        server.runCommand("tp @a 19.5 -60 22.5 180 35");
        ctx.waitTicks(10);
        BlockState l1 = Blocks.SNOW.defaultBlockState();
        BlockState l4 = l1.setValue(net.minecraft.world.level.block.SnowLayerBlock.LAYERS, 4);
        BlockState l8 = l1.setValue(net.minecraft.world.level.block.SnowLayerBlock.LAYERS, 8);
        BlockState l2 = l1.setValue(net.minecraft.world.level.block.SnowLayerBlock.LAYERS, 2);
        BlockState p3 = Blocks.SEA_PICKLE.defaultBlockState().setValue(net.minecraft.world.level.block.SeaPickleBlock.PICKLES, 3).setValue(BlockStateProperties.WATERLOGGED, false);
        BlockState c2 = Blocks.CANDLE.defaultBlockState().setValue(net.minecraft.world.level.block.CandleBlock.CANDLES, 2);
        // x 18..22 on z 19, y -60 and -59: l1 | l4 | l8 under l2 | 3 pickles | 2 candles
        BlockState[] pal = {null, Blocks.AIR.defaultBlockState(), l1, l4, l8, l2, p3, c2};
        short[] b = new short[5 * 2 * 1];
        // index = (y * sz + z) * sx + x
        b[0] = 2; b[1] = 3; b[2] = 4; b[3] = 6; b[4] = 7;
        b[5] = 1; b[6] = 1; b[7] = 5; b[8] = 1; b[9] = 1;
        Schematic sch = new Schematic("snow", "Litematic", "test", 5, 2, 1, pal, b, 1, 0);
        ctx.runOnClient(c -> {
            mod().setEnabled(true);
            mod().use(sch, TEST_PREFIX + "snow.litematic", new BlockPos(18, -60, 19));
            for (Setting<?> st : mod().getSettings()) if (st.getName().equals("Layers")) ((ModeSetting) st).set("All");
            for (Setting<?> st : mod().getSettings()) if (st.getName().equals("Blocks Per Second") && st instanceof net.evadeclient.setting.NumberSetting n) n.set(20.0);
        });
        setPrinter(ctx, true);
        ctx.waitTicks(30);
        String early = ctx.computeOnClient(c -> mod().printerStatus() + " / " + String.join("; ", mod().printer().hintLines()) + " / placed " + mod().printer().placedTotal());
        ctx.waitTicks(90);
        String got = ctx.computeOnClient(c -> {
            StringBuilder sb = new StringBuilder();
            for (int x = 18; x <= 22; x++) sb.append(c.level.getBlockState(new BlockPos(x, -60, 19))).append(' ');
            sb.append("| top ").append(c.level.getBlockState(new BlockPos(20, -59, 19)));
            return sb.toString();
        });
        String late = ctx.computeOnClient(c -> mod().printerStatus() + " / " + String.join("; ", mod().printer().hintLines()) + " / placed " + mod().printer().placedTotal());
        EvadeClient.LOG.info("[gametest] SNOW early {} | late {} | world {}", early, late, got);
        BlockState[] w = ctx.computeOnClient(c -> new BlockState[]{c.level.getBlockState(new BlockPos(18, -60, 19)), c.level.getBlockState(new BlockPos(19, -60, 19)),
                c.level.getBlockState(new BlockPos(20, -60, 19)), c.level.getBlockState(new BlockPos(20, -59, 19)), c.level.getBlockState(new BlockPos(21, -60, 19)), c.level.getBlockState(new BlockPos(22, -60, 19))});
        check(w[0].equals(l1) && w[1].equals(l4) && w[2].equals(l8) && w[3].equals(l2),
                "Printer: places snow layers at the schematic's height (1, 4, 8 with 2 on top): " + got + " / " + late);
        check(w[4].is(Blocks.SEA_PICKLE) && w[4].getValue(net.minecraft.world.level.block.SeaPickleBlock.PICKLES) == 3
                        && w[5].is(Blocks.CANDLE) && w[5].getValue(net.minecraft.world.level.block.CandleBlock.CANDLES) == 2,
                "Printer: stacks sea pickles and candles to the schematic's count: " + got);
        boolean done = ctx.computeOnClient(c -> mod().verifyNow().count(SchematicVerifier.CORRECT) == 6);
        check(done, "Schematics: the verifier counts the stacked snow, pickles and candles as right only at the full count");
        setPrinter(ctx, false);
        server.runCommand("fill 12 -60 12 30 -50 30 air");
        server.runCommand("gamemode creative @a");
        server.runCommand("clear @a");
    }

    private static void setFromInventory(ClientGameTestContext ctx, boolean on) {
        ctx.runOnClient(c -> { for (Setting<?> st : mod().getSettings()) if (st.getName().equals("From Whole Inventory")) ((BooleanSetting) st).set(on); });
    }

    /**
     * From Whole Inventory: the hotbar is full of swords plus one stack of dirt, the stone is only in the main
     * inventory. With it off the printer waits and asks for stone in the hotbar; with it on it swaps the stone in over
     * the dirt (never a sword) and builds, and the server's inventory agrees.
     */
    private static void inventoryPrinting(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var server = sp.getServer();
        server.runCommand("fill 12 -60 12 30 -50 30 air");
        server.runCommand("clear @a");
        for (int i = 0; i < 8; i++) server.runCommand("give @a iron_sword 1");
        server.runCommand("give @a dirt 32");
        server.runCommand("give @a stone 16");
        server.runCommand("tp @a 19.5 -60 21.5 180 30");
        ctx.waitTicks(5);
        ctx.runOnClient(c -> c.player.getInventory().setSelectedSlot(0));
        BlockState[] pal = {null, Blocks.STONE.defaultBlockState()};
        Schematic row = new Schematic("row", "Litematic", "test", 3, 1, 1, pal, new short[]{1, 1, 1}, 1, 0);
        setFromInventory(ctx, false);
        ctx.runOnClient(c -> mod().use(row, TEST_PREFIX + "row.litematic", new BlockPos(18, -60, 19)));
        ctx.waitTicks(20);
        String hintOff = ctx.computeOnClient(c -> mod().printerStatus() + " / " + String.join("; ", mod().printer().hintLines()));
        int placedOff = ctx.computeOnClient(c -> { int n = 0; for (int x = 18; x <= 20; x++) if (c.level.getBlockState(new BlockPos(x, -60, 19)).is(Blocks.STONE)) n++; return n; });
        check(placedOff == 0 && hintOff.contains("hotbar"), "Printer: From Whole Inventory off, stone only in the inventory waits and asks for it in the hotbar (" + placedOff + " placed, " + hintOff + ")");
        // Schematic Block Info: looking at the missing stone names it.
        ctx.runOnClient(c -> { c.player.setYRot(180f); c.player.setXRot(30f); });
        ctx.waitTicks(2);
        String info = ctx.computeOnClient(c -> String.join(" | ", EvadeClient.modules.get(net.evadeclient.module.hud.GhostBlockHud.class).textForTest()));
        ctx.takeScreenshot("schematic-block-info");
        check(info.startsWith("Stone | Missing") && info.contains("You carry 16"), "Schematic Block Info: looking at a ghost block shows its name, that it's missing and how many you carry (" + info + ")");
        // A block in a layer the Layers setting hides: the card says so.
        ctx.runOnClient(c -> { mod().setLayerMode("Above"); mod().setLayer(1); });
        String infoHidden = ctx.computeOnClient(c -> String.join(" | ", EvadeClient.modules.get(net.evadeclient.module.hud.GhostBlockHud.class).textForTest()));
        ctx.runOnClient(c -> { mod().setLayerMode("All"); mod().setLayer(0); });
        String infoShown = ctx.computeOnClient(c -> String.join(" | ", EvadeClient.modules.get(net.evadeclient.module.hud.GhostBlockHud.class).textForTest()));
        check(infoHidden.contains("Hidden layer: set Layers to All") && !infoShown.contains("Hidden"),
                "Schematic Block Info: a block in a hidden layer says to set Layers to All (" + infoHidden + " / " + infoShown + ")");
        setFromInventory(ctx, true);
        ctx.waitTicks(40);
        String infoBuilt = ctx.computeOnClient(c -> String.join(" | ", EvadeClient.modules.get(net.evadeclient.module.hud.GhostBlockHud.class).textForTest()));
        check(infoBuilt.isEmpty(), "Schematic Block Info: nothing once the block is built (" + infoBuilt + ")");
        int placed = ctx.computeOnClient(c -> { int n = 0; for (int x = 18; x <= 20; x++) if (c.level.getBlockState(new BlockPos(x, -60, 19)).is(Blocks.STONE)) n++; return n; });
        int swaps = ctx.computeOnClient(c -> mod().printer().swaps());
        String serverInv = sp.getServer().computeOnServer(s -> {
            var inv = s.getPlayerList().getPlayers().get(0).getInventory();
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 9; i++) b.append(i).append('=').append(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(inv.getItem(i).getItem()).getPath()).append(' ');
            int dirt = 0, swords = 0;
            for (int i = 0; i < 36; i++) { if (inv.getItem(i).is(net.minecraft.world.item.Items.DIRT)) dirt += inv.getItem(i).getCount(); if (inv.getItem(i).is(net.minecraft.world.item.Items.IRON_SWORD) && i < 9) swords++; }
            return b + "dirt " + dirt + " hotbarSwords " + swords;
        });
        check(placed == 3 && swaps == 1 && serverInv.contains("8=stone") && serverInv.contains("dirt 32") && serverInv.contains("hotbarSwords 8"),
                "Printer: From Whole Inventory swaps stone from the inventory into the hotbar over the dirt (not a sword) and builds the row ("
                        + placed + " of 3, swaps " + swaps + ", server hotbar " + serverInv + ")");
        server.runCommand("fill 12 -60 12 30 -50 30 air");
    }

    /** A factions base the size of John's: 241 x 129 x 241, shell walls, a floor every 8 blocks, pillars and windows. */
    static Schematic factionsBase() {
        int sx = 241, sy = 129, sz = 241;
        BlockState[] palette = {null, Blocks.AIR.defaultBlockState(), Blocks.OBSIDIAN.defaultBlockState(), Blocks.STONE_BRICKS.defaultBlockState(),
                Blocks.GLASS.defaultBlockState(), Blocks.SMOOTH_STONE.defaultBlockState(), Blocks.OAK_STAIRS.defaultBlockState()};
        short[] b = new short[sx * sy * sz];
        int i = 0;
        for (int y = 0; y < sy; y++) for (int z = 0; z < sz; z++) for (int x = 0; x < sx; x++) {
            boolean edge = x < 2 || z < 2 || x >= sx - 2 || z >= sz - 2;
            short v = 1;
            if (edge) v = (short) ((y % 8 == 4 && (x + z) % 5 == 0) ? 4 : 2);
            else if (y % 8 == 0) v = 5;
            else if (x % 16 == 0 && z % 16 == 0) v = 3;
            else if (y % 8 == 1 && x % 16 == 1 && z % 16 == 0) v = 6;
            b[i++] = v;
        }
        return new Schematic("factions-base", "Litematic", "test", sx, sy, sz, palette, b, 1, 0);
    }

    private static Benchmark.Result bench(ClientGameTestContext ctx, double[] tickMs) {
        ctx.runOnClient(c -> { mod().resetTickStats(); Benchmark.start(6); });
        ctx.waitTicks(20 * 6 + 10);
        double[] t = ctx.computeOnClient(c -> new double[]{mod().tickCount == 0 ? 0 : mod().tickNanos / 1e6 / mod().tickCount, mod().tickNanosMax / 1e6, mod().printerNanosMax / 1e6});
        tickMs[0] = t[0];
        tickMs[1] = t[1];
        tickMs[2] = t[2];
        return ctx.computeOnClient(c -> Benchmark.last());
    }

    private static String fmt(String what, Benchmark.Result r, double[] t) {
        return r == null ? what + ": no result" : String.format(Locale.ROOT, "%s: %.0f FPS, 1%% low %.0f, 0.1%% low %.0f, frame %.2f ms, mod tick avg %.3f ms max %.2f ms (printer max %.2f ms)",
                what, r.avgFps(), r.low1(), r.low01(), 1000.0 / Math.max(1, r.avgFps()), t[0], t[1], t[2]);
    }

    private static void printerFps(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var server = sp.getServer();
        server.runCommand("gamemode creative @a");
        server.runCommand("fill -20 -60 -20 20 -45 20 air");
        server.runCommand("tp @a 0.5 -60 0.5 0 20");
        ctx.waitTicks(40);
        ctx.runOnClient(c -> { mod().unload(); Benchmark.setQuiet(true); });
        double[] t0 = new double[3], t1 = new double[3], t2 = new double[3], t3 = new double[3];
        Benchmark.Result none = bench(ctx, t0);
        long loadMs = ctx.computeOnClient(c -> {
            long s0 = System.nanoTime();
            // The player stands inside the base, 10 blocks from its west wall, on the ground floor.
            mod().use(factionsBase(), "factions-base.litematic", new BlockPos(c.player.getBlockX() - 10, -60, c.player.getBlockZ() - 120));
            return (System.nanoTime() - s0) / 1_000_000;
        });
        ctx.waitTicks(20 * 15); // let a full verifier pass finish (7.5 million positions)
        Benchmark.Result ghost = bench(ctx, t1);
        ctx.runOnClient(c -> { for (Setting<?> st : mod().getSettings()) if (st.getName().equals("Verifier")) ((BooleanSetting) st).set(true); });
        ctx.waitTicks(20 * 15);
        Benchmark.Result verify = bench(ctx, t2);
        ctx.runOnClient(c -> { for (Setting<?> st : mod().getSettings()) if (st.getName().equals("Blocks Per Second")) ((NumberSetting) st).set(20.0); });
        setPrinter(ctx, true);
        Benchmark.Result printing = bench(ctx, t3);
        int placed = ctx.computeOnClient(c -> mod().printer().placedTotal());
        String card2 = ctx.computeOnClient(c -> String.join(" | ", EvadeClient.modules.get(net.evadeclient.module.hud.PrinterHud.class).textForTest()));
        EvadeClient.LOG.info("[gametest] PRINTER HUD while printing: {} / longest scan {} ms", card2, ctx.computeOnClient(c -> mod().printer().scanNanosMax / 1e6));
        check(card2.startsWith("Printer · ") && card2.contains("%"), "Printer HUD: shows status and progress while printing (" + card2 + ")");
        ctx.takeScreenshot("printer-factions-base");
        setPrinter(ctx, false);
        ctx.runOnClient(c -> { Benchmark.setQuiet(false); mod().unload(); });
        EvadeClient.LOG.info("[gametest] PRINTERFPS load {} ms | {} | {} | {} | {} ({} placed)", loadMs,
                fmt("no schematic", none, t0), fmt("241x129x241 base, ghost", ghost, t1), fmt("+ verifier", verify, t2), fmt("+ printing 20/s", printing, t3), placed);
        check(printing != null && placed > 0, "Printer: prints inside a 241 x 129 x 241 base (" + placed + " placed)");
        check(t3[0] < 2.0, String.format(Locale.ROOT, "Printer: a 241 x 129 x 241 base costs under 2 ms a tick on average while printing (%.3f ms)", t3[0]));
        server.runCommand("fill -20 -60 -20 20 -45 20 air");
    }

    // ------------------------------------------------------------------ packet watcher

    private static Channel channel(Connection conn) throws IllegalAccessException {
        for (Class<?> k = conn.getClass(); k != null; k = k.getSuperclass())
            for (Field f : k.getDeclaredFields())
                if (Channel.class.isAssignableFrom(f.getType())) { f.setAccessible(true); return (Channel) f.get(conn); }
        return null;
    }

    private static boolean forbidden(Object msg) {
        return msg instanceof ServerboundUseItemOnPacket || msg instanceof ServerboundUseItemPacket
                || msg instanceof ServerboundPlayerActionPacket || msg instanceof ServerboundSetCreativeModeSlotPacket
                || msg instanceof ServerboundContainerClickPacket || msg instanceof ServerboundPickItemFromBlockPacket
                || msg instanceof ServerboundSetCarriedItemPacket || msg instanceof ServerboundSwingPacket;
    }

    private static void installSniffer(ClientGameTestContext ctx) {
        FORBIDDEN_SEEN.clear();
        PACKETS_SEEN.set(0);
        boolean ok = ctx.computeOnClient(c -> {
            try {
                Channel ch = channel(c.getConnection().getConnection());
                if (ch == null) return false;
                if (ch.pipeline().get(SNIFFER) != null) ch.pipeline().remove(SNIFFER);
                ch.pipeline().addLast(SNIFFER, new ChannelOutboundHandlerAdapter() {
                    @Override
                    public void write(ChannelHandlerContext hc, Object msg, ChannelPromise promise) throws Exception {
                        PACKETS_SEEN.incrementAndGet();
                        if (forbidden(msg)) FORBIDDEN_SEEN.add(msg.getClass().getSimpleName());
                        super.write(hc, msg, promise);
                    }
                });
                return true;
            } catch (Exception e) {
                return false;
            }
        });
        check(ok, "Schematics: packet watcher installed on the client connection");
    }

    private static void removeSniffer(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> {
            try {
                Channel ch = channel(c.getConnection().getConnection());
                if (ch != null && ch.pipeline().get(SNIFFER) != null) ch.pipeline().remove(SNIFFER);
            } catch (Exception ignored) {}
        });
    }
}
