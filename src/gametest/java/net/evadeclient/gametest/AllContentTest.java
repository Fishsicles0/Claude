package net.evadeclient.gametest;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.Module;
import net.evadeclient.module.ModuleManager;
import net.evadeclient.module.mods.Performance;
import net.evadeclient.util.Guard;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.render.state.GuiRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Every block, item and mob in the game, with Evade's item and world visuals switched on: nothing may throw, switch a
 * module off, or cost Evade much on top of the game. "[gametest] ALLCONTENT" lines in the log.
 * <ul>
 *   <li><b>Items</b> (all of them): the model prepared for the inventory, a hand, the ground and an item frame, the
 *       tooltip (with Better Tooltips), and the slot drawn with its count and bar (with Item Highlight). Timed with
 *       Evade's item visuals on and off, per item: the slowest items and Evade's extra cost are logged.</li>
 *   <li><b>Held</b>: every item in the main hand for a frame (first person, with Item View and item skins).</li>
 *   <li><b>Blocks</b>: every block placed in a field (block entities included), measured with Evade off and with its
 *       defaults (Performance on); then every block's break particles, counted with Performance's budget.</li>
 *   <li><b>Dropped items</b>: one of every item on the ground, Evade off vs defaults vs Item Physics.</li>
 *   <li><b>Mobs</b>: one of every mob, Evade off vs defaults (Entity Culling, hit colour, cosmetics).</li>
 * </ul>
 * {@code JAVA_TOOL_OPTIONS=-Devade.allcontent=true}: only this (about four minutes under software rendering).
 */
public final class AllContentTest {
    private AllContentTest() {}

    /** The visual modules that touch items, switched on for the item passes. */
    private static final List<Class<? extends Module>> ITEM_VISUALS = List.of(
            net.evadeclient.module.visuals.ItemPhysics.class, net.evadeclient.module.visuals.ShinyPots.class,
            net.evadeclient.module.visuals.ItemHighlight.class, net.evadeclient.module.visuals.BetterTooltips.class,
            net.evadeclient.module.visuals.EnchantGlint.class, net.evadeclient.module.visuals.ItemView.class);

    /** Evade may add at most this much to one item's model + tooltip + slot work, in microseconds (median item). */
    static final double ITEM_EXTRA_US_MEDIAN = 15;
    /** No single item may take longer than this for all of its CPU work with Evade on (ms), after warm-up. */
    static final double ITEM_WORST_MS = 4;

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    private static void log(String fmt, Object... args) {
        EvadeClient.LOG.info("[gametest] ALLCONTENT " + String.format(Locale.ROOT, fmt, args));
    }

    public static void run(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        Map<String, Boolean> before = ctx.computeOnClient(c -> {
            Map<String, Boolean> m = new LinkedHashMap<>();
            for (Module mod : EvadeClient.modules.all()) m.put(mod.getName(), mod.isEnabled());
            return m;
        });
        int caughtBefore = ctx.computeOnClient(c -> Guard.CAUGHT.size());
        try {
            items(ctx);
            held(ctx, sp);
            blocks(ctx, sp);
            droppedItems(ctx, sp);
            mobs(ctx, sp);
        } finally {
            clear(ctx, sp);
            ctx.runOnClient(c -> {
                for (Module m : EvadeClient.modules.all()) {
                    Boolean was = before.get(m.getName());
                    if (was != null) m.setEnabled(was);
                }
            });
        }
        List<String> caught = ctx.computeOnClient(c -> new ArrayList<>(Guard.CAUGHT));
        List<String> crashed = ctx.computeOnClient(c -> List.copyOf(ModuleManager.CRASHED));
        check(caught.size() == caughtBefore && crashed.isEmpty(),
                "Every block, item and mob: no Evade hook failed and no module switched itself off (" + caught + ", " + crashed + ")");
    }

    // ------------------------------------------------------------------ items: CPU work per item

    private static void setItemVisuals(boolean on) {
        for (Class<? extends Module> t : ITEM_VISUALS) EvadeClient.modules.get(t).setEnabled(on);
    }

    /** All the per-item CPU work the game does while an item is on screen, once. */
    private static void itemWork(net.minecraft.client.Minecraft c, ItemStack stack, ItemStackRenderState state, GuiGraphics dc) {
        var resolver = c.getItemModelResolver();
        for (ItemDisplayContext where : new ItemDisplayContext[]{ItemDisplayContext.GUI, ItemDisplayContext.FIRST_PERSON_RIGHT_HAND,
                ItemDisplayContext.GROUND, ItemDisplayContext.FIXED})
            resolver.updateForTopItem(state, stack, where, c.level, c.player, 0);
        stack.getTooltipLines(Item.TooltipContext.of(c.level), c.player, TooltipFlag.Default.NORMAL);
        stack.getTooltipImage();
        dc.renderItem(stack, 8, 8);
        dc.renderItemDecorations(c.font, stack, 8, 8);
    }

    private static void items(ClientGameTestContext ctx) {
        Object[] r = ctx.computeOnClient(c -> {
            List<Item> all = new ArrayList<>();
            for (Item item : BuiltInRegistries.ITEM) if (item != net.minecraft.world.item.Items.AIR) all.add(item);
            int n = all.size();
            long[] on = new long[n], off = new long[n];
            List<String> errors = new ArrayList<>();
            var state = new ItemStackRenderState();
            var bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
            long tid = Thread.currentThread().threadId();
            long bytesOn = 0, bytesOff = 0;
            // pass 0/1 warm up (JIT, model caches); 2 and 3 measure off then on; best of the two rounds each
            for (int pass = 0; pass < 6; pass++) {
                boolean visuals = pass % 2 == 1;
                setItemVisuals(visuals);
                boolean measure = pass >= 2;
                for (int i = 0; i < n; i++) {
                    ItemStack stack = new ItemStack(all.get(i), Math.min(all.get(i).getDefaultMaxStackSize(), 16));
                    var dc = new GuiGraphics(c, new GuiRenderState(), 0, 0);
                    long b0 = bean.getThreadAllocatedBytes(tid), t0 = System.nanoTime();
                    try {
                        itemWork(c, stack, state, dc);
                    } catch (RuntimeException e) {
                        if (errors.size() < 10) errors.add(BuiltInRegistries.ITEM.getKey(all.get(i)) + ": " + e);
                    }
                    long t = System.nanoTime() - t0, b = bean.getThreadAllocatedBytes(tid) - b0;
                    if (!measure) continue;
                    long[] into = visuals ? on : off;
                    into[i] = into[i] == 0 ? t : Math.min(into[i], t);
                    if (pass >= 4) { if (visuals) bytesOn += b; else bytesOff += b; }
                }
            }
            setItemVisuals(false);
            long[] extra = new long[n];
            for (int i = 0; i < n; i++) extra[i] = on[i] - off[i];
            long[] sortedOn = on.clone(), sortedExtra = extra.clone();
            Arrays.sort(sortedOn);
            Arrays.sort(sortedExtra);
            Integer[] idx = new Integer[n];
            for (int i = 0; i < n; i++) idx[i] = i;
            Arrays.sort(idx, (a, b) -> Long.compare(on[b], on[a]));
            StringBuilder slow = new StringBuilder();
            for (int k = 0; k < Math.min(8, n); k++)
                slow.append(String.format(Locale.ROOT, "%s %.0fus (+%.0f), ", BuiltInRegistries.ITEM.getKey(all.get(idx[k])).getPath(),
                        on[idx[k]] / 1000.0, extra[idx[k]] / 1000.0));
            Arrays.sort(idx, (a, b) -> Long.compare(extra[b], extra[a]));
            StringBuilder costly = new StringBuilder();
            for (int k = 0; k < Math.min(8, n); k++)
                costly.append(String.format(Locale.ROOT, "%s +%.0fus, ", BuiltInRegistries.ITEM.getKey(all.get(idx[k])).getPath(), extra[idx[k]] / 1000.0));
            return new Object[]{n, sortedOn[n / 2] / 1000.0, sortedOn[n - 1] / 1000.0, sortedExtra[n / 2] / 1000.0,
                    sortedExtra[(int) (n * 0.99)] / 1000.0, slow.toString(), costly.toString(), errors,
                    bytesOn / 2.0 / n, bytesOff / 2.0 / n};
        });
        int n = (int) r[0];
        double median = (double) r[1], worst = (double) r[2], extraMedian = (double) r[3], extra99 = (double) r[4];
        @SuppressWarnings("unchecked") List<String> errors = (List<String>) r[7];
        log("items: %d; model x4 + tooltip + slot per item, Evade item visuals on: median %.0f us, slowest %.0f us", n, median, worst);
        log("items: Evade's extra per item: median %+.1f us, 99th percentile %+.1f us; allocations %.1f KB on vs %.1f KB off",
                extraMedian, extra99, (double) r[8] / 1024, (double) r[9] / 1024);
        log("items: slowest with Evade on: %s", r[5]);
        log("items: most Evade cost: %s", r[6]);
        check(errors.isEmpty(), "Every item: model, tooltip and slot drawn with Evade's item visuals, no errors (" + n + " items) " + errors);
        check(extraMedian < ITEM_EXTRA_US_MEDIAN, String.format(Locale.ROOT,
                "Every item: Evade's item visuals add under %.0f us per item (median %+.1f us)", ITEM_EXTRA_US_MEDIAN, extraMedian));
        check(worst < ITEM_WORST_MS * 1000, String.format(Locale.ROOT,
                "Every item: no item takes over %.0f ms of CPU work with Evade on (slowest %.0f us)", ITEM_WORST_MS, worst));
    }

    // ------------------------------------------------------------------ held: every item in the hand

    private static void held(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        sp.getServer().runCommand("gamemode creative @a");
        sp.getServer().runCommand("tp @a 0 -60 0 0 0");
        ctx.runOnClient(c -> { setItemVisuals(true); c.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON); });
        List<Item> all = ctx.computeOnClient(c -> {
            List<Item> l = new ArrayList<>();
            for (Item item : BuiltInRegistries.ITEM) if (item != net.minecraft.world.item.Items.AIR) l.add(item);
            return l;
        });
        long frames0 = ctx.computeOnClient(c -> net.evadeclient.util.FrameStats.totalFrames());
        long t0 = System.nanoTime();
        for (Item item : all) {
            ctx.runOnClient(c -> c.player.getInventory().setItem(c.player.getInventory().getSelectedSlot(), new ItemStack(item)));
            ctx.waitTick(); // drawn in the hand at least once (a tick is a frame or more)
        }
        double seconds = (System.nanoTime() - t0) / 1e9;
        long frames = ctx.computeOnClient(c -> net.evadeclient.util.FrameStats.totalFrames()) - frames0;
        ctx.runOnClient(c -> { c.player.getInventory().setItem(c.player.getInventory().getSelectedSlot(), ItemStack.EMPTY); setItemVisuals(false); });
        log("held: %d items drawn in the main hand over %d frames (%.1f s, %.1f FPS)", all.size(), frames, seconds, frames / seconds);
        check(frames >= all.size() / 2, "Every item drawn in the hand in first person (" + all.size() + " items, " + frames + " frames)");
    }

    // ------------------------------------------------------------------ blocks: a field of every block

    private static final int FIELD_Y = -60, FIELD_X0 = 40, FIELD_Z0 = 0;

    private static void blocks(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var s = sp.getServer();
        s.runCommand("gamemode spectator @a");
        s.runCommand("time set noon");
        s.runCommand("weather clear");
        s.runCommand("gamerule advance_time false");
        s.runCommand("kill @e[type=!player]");
        // Every block's default state, one every second block on a 2-block grid, on a stone floor. Blocks that need
        // support (plants, torches, rails...) may pop off; that's fine - their item stays on the floor and is drawn too.
        int[] placed = new int[2];
        List<String> withEntity = new ArrayList<>();
        sp.getServer().runOnServer(server -> {
            var level = server.overworld();
            List<Block> all = new ArrayList<>();
            for (Block b : BuiltInRegistries.BLOCK) all.add(b);
            int side = (int) Math.ceil(Math.sqrt(all.size()));
            for (int x = 0; x < side * 2 + 2; x++) for (int z = 0; z < side * 2 + 2; z++) {
                level.setBlock(new BlockPos(FIELD_X0 + x, FIELD_Y - 1, FIELD_Z0 + z), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 2);
                for (int y = 0; y < 4; y++) level.setBlock(new BlockPos(FIELD_X0 + x, FIELD_Y + y, FIELD_Z0 + z), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
            }
            for (int i = 0; i < all.size(); i++) {
                Block b = all.get(i);
                BlockState st = b.defaultBlockState();
                if (st.isAir()) continue;
                BlockPos pos = new BlockPos(FIELD_X0 + 1 + (i % side) * 2, FIELD_Y, FIELD_Z0 + 1 + (i / side) * 2);
                try {
                    level.setBlock(pos, st, 2 | 16); // no neighbour updates: the field stays as placed
                    placed[0]++;
                    if (b instanceof EntityBlock) { placed[1]++; withEntity.add(BuiltInRegistries.BLOCK.getKey(b).getPath()); }
                } catch (RuntimeException e) {
                    EvadeClient.LOG.warn("[gametest] ALLCONTENT could not place {}: {}", BuiltInRegistries.BLOCK.getKey(b), e.toString());
                }
            }
        });
        int side = (int) Math.ceil(Math.sqrt(BuiltInRegistries.BLOCK.size()));
        double mid = FIELD_X0 + side, midZ = FIELD_Z0 + side;
        s.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 60", mid, FIELD_Y + 26, midZ - side * 0.9));
        ctx.waitTicks(60);
        sp.getClientWorld().waitForChunksRender();
        log("blocks: %d placed (%d with block entities) on a %dx%d grid", placed[0], placed[1], side, side);

        var off = compare(ctx, "blocks");
        check(off, "Every block: the field of every block renders with Evade off and with its defaults");

        // Break particles of every block, Evade off and then with Performance (Less Block Break Dust keeps a share):
        // spawned 32 blocks at a time, counted a tick later (new particles join the engine on its next tick).
        List<BlockState> states = ctx.computeOnClient(c -> {
            List<BlockState> l = new ArrayList<>();
            for (Block b : BuiltInRegistries.BLOCK) if (!b.defaultBlockState().isAir()) l.add(b.defaultBlockState());
            return l;
        });
        long[][] dustBy = new long[2][2];
        // A few blocks in front of the camera: well inside any Particle Distance, as when you break a block yourself.
        BlockPos dustAt = new BlockPos((int) mid, FIELD_Y + 22, (int) (midZ - side * 0.9) + 6);
        // Adaptive Quality off: at the software renderer's few FPS it would pull Particle Distance in past the field
        // (as it should for a real PC that slow), and this counts Performance's own filter.
        boolean adaptive = ctx.computeOnClient(c -> { var p = EvadeClient.modules.get(Performance.class); boolean a = p.adaptive.get(); p.adaptive.set(false); return a; });
        for (int pass = 0; pass < 2; pass++) {
            final boolean perf = pass == 1;
            ctx.runOnClient(c -> { EvadeClient.modules.get(Performance.class).setEnabled(perf); c.particleEngine.clearParticles(); });
            for (int i = 0; i < states.size(); i += 32) {
                final int from = i;
                long us = ctx.computeOnClient(c -> {
                    long t0 = System.nanoTime();
                    for (int k = from; k < Math.min(states.size(), from + 32); k++)
                        c.level.addDestroyBlockEffect(dustAt, states.get(k));
                    return (System.nanoTime() - t0) / 1000;
                });
                ctx.waitTick();
                dustBy[pass][0] += ctx.computeOnClient(c -> { int n = particleCount(c); c.particleEngine.clearParticles(); return n; });
                dustBy[pass][1] += us;
            }
        }
        ctx.runOnClient(c -> EvadeClient.modules.get(Performance.class).adaptive.set(adaptive));
        log("blocks: break particles of %d blocks: %d live with Evade off, %d with Performance (%.0f%% kept); %.1f / %.1f us a block",
                states.size(), dustBy[0][0], dustBy[1][0], 100.0 * dustBy[1][0] / Math.max(1, dustBy[0][0]),
                dustBy[0][1] / (double) states.size(), dustBy[1][1] / (double) states.size());
        check(dustBy[0][0] > states.size() && dustBy[1][0] > 0 && dustBy[1][0] <= dustBy[0][0],
                "Every block: break particles show for every block, and Performance only ever thins them (" + dustBy[0][0] + " -> " + dustBy[1][0] + ")");
        long reused = ctx.computeOnClient(c -> Performance.particleRotationsReused);
        check(reused > 0, "Particles: with Performance on, camera-facing particles share one rotation instead of a new one each frame (" + reused + ")");
        long skipped = ctx.computeOnClient(c -> Performance.itemLayersSkipped);
        check(skipped > 0, "Item states: empty hands and slots start with the shared placeholder layer, not a new one each frame (" + skipped + ")");
        long loops = ctx.computeOnClient(c -> Performance.modelLoopsReused);
        check(loops > 0, "Entity models: model parts walk their cubes and children with a reused iterator (" + loops + ")");
        long glyphs = ctx.computeOnClient(c -> Performance.glyphMatricesReused);
        check(glyphs > 0, "Text: menu and HUD letters are placed with one reused matrix, not a new one each (" + glyphs + ")");
        long ambient = ctx.computeOnClient(c -> Performance.ambientLookupsReused);
        String sameAnswer = ctx.computeOnClient(c -> {
            // The per-tick cache assumes the ambient particle list depends only on the noise biome: check that.
            var level = c.level;
            var center = c.player.blockPosition();
            java.util.Map<Object, Object> byBiome = new java.util.IdentityHashMap<>();
            java.util.Random r = new java.util.Random(7);
            int checked = 0;
            for (int i = 0; i < 4000; i++) {
                var pos = center.offset(r.nextInt(129) - 64, r.nextInt(65) - 32, r.nextInt(129) - 64);
                Object biome = level.getBiomeManager().getNoiseBiomeAtQuart(pos.getX() >> 2, pos.getY() >> 2, pos.getZ() >> 2);
                Object v = level.environmentAttributes().getValue(net.minecraft.world.attribute.EnvironmentAttributes.AMBIENT_PARTICLES, pos);
                Object prev = byBiome.putIfAbsent(biome, v);
                if (prev != null && !prev.equals(v)) return "differs at " + pos.toShortString();
                checked++;
            }
            return "ok " + checked + " spots, " + byBiome.size() + " biomes";
        });
        check(ambient > 0 && sameAnswer.startsWith("ok"),
                "Ambient effects: block effects reuse this tick's per-biome particle list, same answer as vanilla (" + ambient + ", " + sameAnswer + ")");
    }

    private static int particleCount(net.minecraft.client.Minecraft c) {
        // ParticleEngine's debug count ("P: 123" on the F3 screen): live particles.
        // 26.x prints "<type> <n> ... T <total>": read the total after "T ".
        String s = c.particleEngine.countParticles();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?:^|\\s)T (\\d+)").matcher(s);
        if (m.find()) return Integer.parseInt(m.group(1));
        try { return Integer.parseInt(s.replaceAll("[^0-9].*$", "").trim()); } catch (NumberFormatException e) { return 0; }
    }

    /**
     * The current scene measured three ways: Evade off, Evade's defaults with Performance, and with the item visuals
     * on as well. True when every window drew frames.
     */
    private static boolean compare(ClientGameTestContext ctx, String what) {
        Map<String, Boolean> before = ctx.computeOnClient(c -> {
            Map<String, Boolean> m = new LinkedHashMap<>();
            for (Module mod : EvadeClient.modules.all()) m.put(mod.getName(), mod.isEnabled());
            return m;
        });
        ctx.runOnClient(c -> {
            for (Module m : EvadeClient.modules.all())
                if (!(m instanceof net.evadeclient.module.client.ClientSettings)) m.setEnabled(false);
        });
        var off = FpsPassTest.measure(ctx, what + "-evade-off", 6);
        ctx.runOnClient(c -> EvadeClient.modules.get(Performance.class).setEnabled(true));
        var perf = FpsPassTest.measure(ctx, what + "-performance", 6);
        ctx.runOnClient(c -> setItemVisuals(true));
        var vis = FpsPassTest.measure(ctx, what + "-item-visuals", 6);
        ctx.runOnClient(c -> {
            setItemVisuals(false);
            for (Module m : EvadeClient.modules.all()) {
                Boolean was = before.get(m.getName());
                if (was != null) m.setEnabled(was);
            }
        });
        log("%s", off);
        log("%s", perf);
        log("%s", vis);
        log("%s: Performance vs Evade off %+.1f%% frame time; item visuals on top %+.1f%%; allocations %+.1f / %+.1f KB per frame",
                what, (perf.msPerFrame() / off.msPerFrame() - 1) * 100, (vis.msPerFrame() / perf.msPerFrame() - 1) * 100,
                (perf.bytesPerFrame() - off.bytesPerFrame()) / 1024, (vis.bytesPerFrame() - off.bytesPerFrame()) / 1024);
        return off.frames() > 10 && perf.frames() > 10 && vis.frames() > 10;
    }

    // ------------------------------------------------------------------ dropped items and mobs

    private static void droppedItems(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var s = sp.getServer();
        s.runCommand("kill @e[type=!player]");
        int[] n = new int[1];
        int side = (int) Math.ceil(Math.sqrt(BuiltInRegistries.ITEM.size()));
        sp.getServer().runOnServer(server -> {
            var level = server.overworld();
            int i = 0;
            for (Item item : BuiltInRegistries.ITEM) {
                if (item == net.minecraft.world.item.Items.AIR) continue;
                double x = FIELD_X0 + 1 + (i % side) * 1.6, z = FIELD_Z0 + 1 + (i / side) * 1.6;
                var e = new net.minecraft.world.entity.item.ItemEntity(level, x, FIELD_Y + 5.2, z, new ItemStack(item, 8));
                e.setNoGravity(true);
                e.setNeverPickUp();
                e.setUnlimitedLifetime();
                e.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
                level.addFreshEntity(e);
                i++;
            }
            n[0] = i;
        });
        ctx.waitTicks(40);
        log("dropped items: %d on the ground", n[0]);
        check(compare(ctx, "dropped"), "Every item dropped on the ground renders with Evade off, its defaults and Item Physics (" + n[0] + " items)");
        s.runCommand("kill @e[type=item]");
    }

    private static void mobs(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var s = sp.getServer();
        s.runCommand("kill @e[type=!player]");
        List<String> types = new ArrayList<>();
        for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE)
            if (t.getCategory() != MobCategory.MISC && t.canSummon()) types.add(BuiltInRegistries.ENTITY_TYPE.getKey(t).getPath());
        int side = (int) Math.ceil(Math.sqrt(types.size()));
        for (int i = 0; i < types.size(); i++)
            s.runCommand(String.format(Locale.ROOT, "summon %s %d %d %d {NoAI:1b,Silent:1b,PersistenceRequired:1b,Invulnerable:1b,NoGravity:1b}",
                    types.get(i), FIELD_X0 + 4 + (i % side) * 5, FIELD_Y + 4, FIELD_Z0 + 4 + (i / side) * 5));
        ctx.waitTicks(40);
        int alive = ctx.computeOnClient(c -> {
            int k = 0;
            for (var e : c.level.entitiesForRendering()) if (e instanceof net.minecraft.world.entity.Mob) k++;
            return k;
        });
        log("mobs: %d kinds summoned, %d mobs in view range", types.size(), alive);
        check(compare(ctx, "mobs"), "Every mob renders with Evade off, its defaults and the item visuals (" + types.size() + " kinds)");
    }

    private static void clear(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var s = sp.getServer();
        s.runCommand("kill @e[type=!player]");
        int side = (int) Math.ceil(Math.sqrt(BuiltInRegistries.BLOCK.size()));
        sp.getServer().runOnServer(server -> {
            var level = server.overworld();
            for (int x = 0; x < side * 2 + 2; x++) for (int z = 0; z < side * 2 + 2; z++) {
                level.setBlock(new BlockPos(FIELD_X0 + x, FIELD_Y - 1, FIELD_Z0 + z), net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState(), 2 | 16);
                for (int y = 0; y < 4; y++) level.setBlock(new BlockPos(FIELD_X0 + x, FIELD_Y + y, FIELD_Z0 + z), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
            }
        });
        s.runCommand("kill @e[type=item]");
        s.runCommand("gamerule advance_time true");
        s.runCommand("time set day");
        s.runCommand("gamemode survival @a");
        s.runCommand("tp @a 0 -60 0 0 0");
        ctx.waitTicks(10);
    }
}
