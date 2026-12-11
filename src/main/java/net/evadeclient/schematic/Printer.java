package net.evadeclient.schematic;

import net.evadeclient.mixin.BlockItemPlacementInvoker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.piston.MovingPistonBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The schematic printer: places the loaded schematic's missing blocks around you, the way you would by hand.
 *
 * <p>Every placement is an ordinary right click through the game's own {@code useItemOn}, with a real hand swing:
 * <ul>
 *   <li>only within your normal block reach, measured from your eyes to the exact point clicked;</li>
 *   <li>only against a real block face you can see (a ray from your eyes must hit that face first) - never in the
 *       air, never through walls;</li>
 *   <li>with your real look direction. Nothing sends a fake rotation. A block that would come out facing the wrong
 *       way from where you look is left for later, and the printer tells you which way to face; with Turn To Place
 *       on, it turns your real view there instead (camera and all, like moving the mouse);</li>
 *   <li>at most one block per tick and never more than {@link #MAX_PER_SECOND} a second;</li>
 *   <li>with blocks from your hotbar (creative: the game's own creative pick). With From Whole Inventory on, a block
 *       that's only in the rest of your inventory is first swapped into a free hotbar slot with the same number-key
 *       swap the inventory screen sends (a real, ordinary inventory click the server sees and checks). The swap takes
 *       that tick's action, so the block goes in on a later tick; tools, weapons and food are never swapped out.</li>
 * </ul>
 * Whether it may run at all (singleplayer, allowed servers, never on networks that ban printers) is decided by the
 * Schematics mod before {@link #tick} is called.
 */
public final class Printer {
    /** Hard cap, whatever the setting says: one right click every game tick, the most the game itself handles. */
    public static final int MAX_PER_SECOND = 20;

    /** Properties the world changes on its own or that neighbours set after placing: not compared. */
    private static final Set<String> LOOSE_PROPERTIES = Set.of("distance", "persistent", "power", "moisture", "age", "stage",
            "north", "south", "east", "west", "up", "down", "waterlogged", "shape", "powered", "triggered", "lit",
            "occupied", "attached", "note", "instrument", "has_book", "open", "in_wall", "snowy", "enabled", "locked",
            "has_record", "bottom", "unstable", "signal_fire", "charges",
            "honey_level", "level", "berries", "bloom", "can_summon", "shrieking", "sculk_sensor_phase", "cracked",
            "tip", "thickness", "hatch", "dusted", "leaf_litter", "hydration",
            "natural", "creaking_heart_state", "copper_golem_pose", "tilt", "vertical_direction");

    /**
     * Counts you build up by clicking the same block again with the same item (snow layers, sea pickles, candles,
     * turtle eggs, petals, leaf litter): compared exactly, and a block with fewer than the schematic wants gets
     * another click on itself.
     */
    private static final Set<String> COUNT_PROPERTIES = Set.of("layers", "pickles", "candles", "eggs", "flower_amount", "segment_amount");

    /** The block's stack count property (snow layers, pickles...), or null. */
    static net.minecraft.world.level.block.state.properties.IntegerProperty countProperty(BlockState s) {
        for (Property<?> p : s.getProperties())
            if (p instanceof net.minecraft.world.level.block.state.properties.IntegerProperty ip && COUNT_PROPERTIES.contains(p.getName())) return ip;
        return null;
    }

    /** {@code have} is the block {@code want} is made of, with fewer in the stack: one more click on it adds one. */
    static boolean isStackFinish(BlockState want, BlockState have) {
        if (want.getBlock() != have.getBlock()) return false;
        var p = countProperty(want);
        return p != null && have.hasProperty(p) && have.getValue(p) < want.getValue(p);
    }

    /** Most blocks whose clicks are worked out per scan (keeps a scan well under a millisecond). */
    private static final int MAX_EVALUATED = 120;
    private static final Direction[] HORIZONTAL = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    /** Where on a side face to click: middle, upper half, lower half (slabs, stairs and trapdoors care). */
    /**
     * Points on a face to try, as offsets along the face's two in-plane axes: the middle first, then towards the
     * edges and corners. A face half hidden behind a block you just placed can still be clicked on its visible part,
     * exactly as you would aim at it yourself.
     */
    private static final double[][] FACE_POINTS = {{0, 0}, {0, 0.3}, {0, -0.3}, {0.3, 0}, {-0.3, 0},
            {0.3, 0.3}, {-0.3, 0.3}, {0.3, -0.3}, {-0.3, -0.3}};
    /** Most visibility ray casts per scan, so a crowded spot never costs a frame. */
    private static final int MAX_RAYS = 700;
    private int rays;
    /** Blocks in reach waiting for you to face another way (drawn as yellow outlines), from the last scan. */
    private final List<BlockPos> waitingFacing = new ArrayList<>();
    private final java.util.Set<Item> warnedOut = new java.util.HashSet<>();
    private final int[] tmp = new int[2];
    /** Inventory counts per item, for one scan. */
    private final Map<Item, Integer> countCache = new java.util.HashMap<>();

    /** Why the last tick didn't place (shown in the HUD), or null while placing. */
    private String waiting;
    private int placedTotal;
    /** The item placed last (the HUD's icon). */
    private Item lastItem;
    /** When the last placements happened (ms), for the HUD's blocks-a-second figure. */
    private final long[] placedAt = new long[64];
    private int placedAtCount;
    private double budget;
    private long lastPlacedTick = -1000;
    /** When Turn To Place last turned your view (a click waits a tick after, so the server has your new rotation). */
    private long turnedAtTick = -1000;
    private int prevSlot = -1;
    /** Blocks within reach that need you to face a given way, from the last scan. */
    private final Map<Direction, Integer> faceHints = new EnumMap<>(Direction.class);
    /** Items wanted within reach that aren't in your hotbar, most wanted first (from the last scan). */
    private final Map<Item, Integer> hotbarNeeds = new LinkedHashMap<>();

    public String waiting() { return waiting; }
    public int placedTotal() { return placedTotal; }
    /** Longest scan (finding the next block) so far, in ns: for the FPS tests. The click itself is the game's own. */
    public long scanNanosMax;
    public Item lastItem() { return lastItem; }
    /** The block waiting for you to turn, from the last scan (or null). */
    public Item waitingItem() { return waitingItem; }
    private Item waitingItem;

    /** Blocks a second over the last 10 seconds (0 when nothing was placed lately). */
    public double rate() {
        long now = System.currentTimeMillis();
        int n = 0;
        long oldest = now;
        for (int i = 0; i < Math.min(placedAtCount, placedAt.length); i++) {
            long t = placedAt[i];
            if (now - t <= 10_000) { n++; oldest = Math.min(oldest, t); }
        }
        if (n < 2) return 0;
        return (n - 1) / Math.max(1.0, (now - oldest) / 1000.0);
    }
    public Map<Direction, Integer> faceHints() { return faceHints; }
    public Map<Item, Integer> hotbarNeeds() { return hotbarNeeds; }

    /** The direction most blocks are waiting on, or null. */
    public Direction bestFace() {
        Direction best = null;
        int n = 0;
        for (var e : faceHints.entrySet()) if (e.getValue() > n) { n = e.getValue(); best = e.getKey(); }
        return best;
    }

    /** Printing stopped: forget per-session hints and give back the slot the player held. */
    /** Blocks within reach that wait for you to face another way (for the yellow outlines). */
    public List<BlockPos> waitingFacing() { return waitingFacing; }

    public void stop() {
        warnedOut.clear();
        waitingFacing.clear();
        faceHints.clear();
        hotbarNeeds.clear();
        waiting = null;
        budget = 0;
        Minecraft mc = Minecraft.getInstance();
        if (prevSlot >= 0 && mc.player != null) mc.player.getInventory().setSelectedSlot(prevSlot);
        prevSlot = -1;
    }

    /** What the printer may and may not place, fixed per tick. */
    public record Options(int perSecond, boolean bottomUp, SchematicVerifier.Options layers, boolean skipRedstone, boolean skipGravity,
                          boolean turnToPlace, boolean fromInventory) {
        public Options(int perSecond, boolean bottomUp, SchematicVerifier.Options layers, boolean skipRedstone, boolean skipGravity, boolean turnToPlace) {
            this(perSecond, bottomUp, layers, skipRedstone, skipGravity, turnToPlace, false);
        }
    }

    /**
     * One client tick of printing. Places at most one block. {@code tick} is the client tick counter.
     */
    public void tick(Placement p, Options o, long tick) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (p == null || player == null || level == null || mc.gameMode == null) return;
        if (mc.screen != null) { waiting = "Close the menu to print"; return; }
        if (player.isSpectator()) { waiting = "Not in spectator"; return; }
        if (mc.options.keyAttack.isDown() || mc.options.keyUse.isDown()) { waiting = "Paused while you click"; budget = 0; return; }
        if (!player.mayBuild()) { waiting = "You can't build here"; return; }

        int perSecond = Math.max(1, Math.min(MAX_PER_SECOND, o.perSecond()));
        budget = Math.min(1.0, budget + perSecond / 20.0);
        if (budget < 1.0) return;
        // Never two clicks closer together than the cap allows, whatever the budget says.
        if (tick - lastPlacedTick < 20 / MAX_PER_SECOND) return;

        // Right after a turn, wait one tick: the turn goes to the server with your next movement packet, before the click.
        if (tick - turnedAtTick < 1) return;
        long t0 = System.nanoTime();
        Target t = find(p, o, player, level);
        scanNanosMax = Math.max(scanNanosMax, System.nanoTime() - t0);
        if (t == null) {
            if (o.turnToPlace()) turnToward(player, tick);
            return;
        }
        if (o.fromInventory() && !player.hasInfiniteMaterials() && hotbarSlot(player.getInventory(), t.item) < 0) {
            // The block is only in the rest of your inventory: swap it into the hotbar this tick, place it on a later one.
            int from = inventorySlot(player.getInventory(), t.item);
            int to = freeHotbarSlot(player.getInventory(), t.item);
            if (from < 0) return;
            if (to < 0) { waiting = "No free hotbar slot for " + Materials.name(t.item) + " (only tools, weapons and food)"; return; }
            swapIntoHotbar(mc, player, from, to);
            swaps++;
            waiting = null;
            budget = 0;
            lastPlacedTick = tick;
            return;
        }
        int slot = select(player, mc, t.item);
        if (slot < 0) return;
        //#if MC26
        //$$ net.minecraft.world.item.component.SwingAnimation anim = player.getMainHandItem().getInteractAnimation();
        //#endif
        InteractionResult r = mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, t.hit);
        if (r instanceof InteractionResult.Success s) {
            // The hand swing, exactly as a right click swings it.
            //#if MC26
            //$$ if (s.swingSource() == InteractionResult.SwingSource.PREDICTED) player.swing(InteractionHand.MAIN_HAND, anim, false);
            //#else
            if (s.swingSource() == InteractionResult.SwingSource.CLIENT) player.swing(InteractionHand.MAIN_HAND);
            //#endif
            placedTotal++;
            lastItem = t.item;
            placedAt[placedAtCount++ % placedAt.length] = System.currentTimeMillis();
            waiting = null;
        } else {
            waiting = "The server refused a block";
        }
        budget = 0;
        lastPlacedTick = tick;
    }

    /**
     * Turn To Place: when everything left within reach only waits for you to face another way, turn your real view
     * (camera and body, exactly like moving the mouse) to that side. The server gets the new rotation in the normal
     * movement packet, and the next click comes a tick later from that real rotation: nothing is faked or hidden.
     * A steep look up or down is levelled to 40 degrees so the block reads the side you face, not up or down.
     */
    private void turnToward(LocalPlayer player, long tick) {
        Direction d = bestFace();
        if (d == null || tick - turnedAtTick < 4) return;
        float yaw = d.toYRot();
        float pitch = Mth.clamp(player.getXRot(), -40f, 40f);
        if (Math.abs(Mth.wrapDegrees(player.getYRot() - yaw)) < 1f && pitch == player.getXRot()) return;
        // Keep the yaw's winding (no 360 spin in smooth camera mods).
        float now = player.getYRot();
        float target = now + Mth.wrapDegrees(yaw - now);
        player.setYRot(target);
        player.setXRot(pitch);
        player.setYHeadRot(target);
        player.setYBodyRot(target);
        turnedAtTick = tick;
        turns++;
        waiting = "Turned to face " + name(d);
    }

    /** How many blocks From Whole Inventory swapped into your hotbar (for tests). */
    private int swaps;
    public int swaps() { return swaps; }

    /** How many times Turn To Place turned your view (for the HUD and tests). */
    private int turns;
    public int turns() { return turns; }

    private record Target(BlockPos pos, Item item, BlockHitResult hit, double dist) {}

    /** Scans the blocks within reach and picks the next one to place (filling the hint maps on the way). */
    private record Candidate(BlockPos pos, int y, double dist, Item item, BlockState want, BlockState have, boolean slabFinish) {}

    private Target find(Placement p, Options o, LocalPlayer player, ClientLevel level) {
        faceHints.clear();
        hotbarNeeds.clear();
        waitingFacing.clear();
        waitingItem = null;
        rays = 0;
        countCache.clear();
        Vec3 eye = player.getEyePosition();
        double reach = player.blockInteractionRange();
        double reachSq = reach * reach;
        int r = (int) Math.ceil(reach) + 1;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        BlockPos origin = p.origin();
        int ex = (int) Math.floor(eye.x), ey = (int) Math.floor(eye.y), ez = (int) Math.floor(eye.z);
        boolean creative = player.hasInfiniteMaterials();
        Inventory inv = player.getInventory();

        // 1. Cheap pass: what's missing within reach that we could place (no ray casts yet).
        List<Candidate> list = new ArrayList<>();
        int noMaterial = 0, total = 0;
        for (int y = ey - r; y <= ey + r; y++) {
            if (y < origin.getY() || y >= origin.getY() + p.sizeY()) continue;
            if (!o.layers().layerShown(y - origin.getY())) continue;
            for (int x = ex - r; x <= ex + r; x++) {
                for (int z = ez - r; z <= ez + r; z++) {
                    BlockState want = p.stateAtWorld(x, y, z, tmp);
                    if (want == null || want.isAir()) continue;
                    // The block's nearest point must be in reach.
                    double dx = Math.max(Math.max(x - eye.x, eye.x - (x + 1)), 0), dy = Math.max(Math.max(y - eye.y, eye.y - (y + 1)), 0),
                            dz = Math.max(Math.max(z - eye.z, eye.z - (z + 1)), 0);
                    if (dx * dx + dy * dy + dz * dz > reachSq) continue;
                    m.set(x, y, z);
                    if (!level.isLoaded(m)) continue;
                    BlockState have = level.getBlockState(m);
                    if (matches(want, have)) continue;
                    boolean slabFinish = isSlabFinish(want, have) || isStackFinish(want, have);
                    if (!slabFinish && !have.canBeReplaced()) continue; // a wrong block stays: the verifier shows it
                    if (!placeable(want, o)) continue;
                    Item item = want.getBlock().asItem();
                    if (!(item instanceof BlockItem)) continue;
                    if (o.skipGravity() && want.getBlock() instanceof FallingBlock && FallingBlock.isFree(level.getBlockState(m.below()))) continue;
                    total++;
                    if (!creative && !warnedOut.isEmpty() && warnedOut.contains(item) && countCache.computeIfAbsent(item, k -> InventoryCounts.count(inv, k)) > 0) warnedOut.remove(item);
                    if (!creative && hotbarSlot(inv, item) < 0) {
                        int count = countCache.computeIfAbsent(item, k -> InventoryCounts.count(inv, k));
                        if (count <= 0) {
                            noMaterial++;
                            if (warnedOut.add(item)) net.evadeclient.util.Notifications.push("Printer", "Out of " + Materials.name(item), false);
                            continue;
                        }
                        // In the rest of your inventory: wait for you to move it, or (From Whole Inventory) swap it in right before the click.
                        if (!o.fromInventory()) { hotbarNeeds.merge(item, 1, Integer::sum); continue; }
                    }
                    double cx = x + 0.5 - eye.x, cy = y + 0.5 - eye.y, cz = z + 0.5 - eye.z;
                    list.add(new Candidate(m.immutable(), y, cx * cx + cy * cy + cz * cz, item, want, have, slabFinish));
                }
            }
        }
        // 2. Best first. Bottom Up: lowest layer first, and in a layer the farthest block first, so the blocks placed
        //    nearer you never hide the faces the farther ones need. Nearest: the closest first.
        if (o.bottomUp()) list.sort((a, b) -> a.y != b.y ? Integer.compare(a.y, b.y) : Double.compare(b.dist, a.dist));
        else list.sort((a, b) -> Double.compare(a.dist, b.dist));
        // 3. Work out real clicks (ray casts) in that order and take the first that works.
        int evaluated = 0;
        for (Candidate c : list) {
            if (++evaluated > MAX_EVALUATED) break; // a huge open area: the rest waits for the next click
            BlockHitResult hit = c.slabFinish ? (isStackFinish(c.want, c.have) ? stackHit(player, level, c.pos, c.have, c.item, eye, reachSq)
                    : slabHit(player, level, c.pos, c.have, c.want, eye, reachSq))
                    : click(player, level, c.pos, c.want, c.item, eye, reachSq, true);
            if (hit != null) return new Target(c.pos, c.item, hit, hit.getLocation().distanceToSqr(eye));
        }
        if (total == 0) waiting = "Nothing to place within reach";
        else if (!faceHints.isEmpty()) waiting = "Face " + name(bestFace()) + " to place the next blocks";
        else if (!hotbarNeeds.isEmpty()) waiting = "Put " + Materials.name(hotbarNeeds.keySet().iterator().next()) + " in your hotbar (open your inventory: Hotbar button)";
        else if (noMaterial > 0) waiting = "Out of blocks for what's in reach";
        else waiting = "No face to click within reach: move closer";
        return null;
    }

    /** Whether the printer handles this block at all. */
    private static boolean placeable(BlockState want, Options o) {
        Block b = want.getBlock();
        if (b instanceof LiquidBlock || b instanceof BaseFireBlock || b instanceof NetherPortalBlock || b instanceof EndPortalBlock
                || b instanceof PistonHeadBlock || b instanceof MovingPistonBlock) return false;
        if (want.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) && want.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) return false;
        if (want.hasProperty(BlockStateProperties.BED_PART) && want.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD) return false;
        if (o.skipRedstone() && isRedstone(b)) return false;
        return true;
    }

    static boolean isRedstone(Block b) {
        return b == Blocks.REDSTONE_WIRE || b instanceof DiodeBlock || b instanceof ObserverBlock || b instanceof PistonBaseBlock
                || b instanceof DispenserBlock || b instanceof HopperBlock || b instanceof LeverBlock || b instanceof ButtonBlock
                || b instanceof BasePressurePlateBlock || b instanceof RedstoneTorchBlock || b instanceof DaylightDetectorBlock
                || b instanceof TripWireHookBlock || b instanceof TripWireBlock || b instanceof NoteBlock || b instanceof TargetBlock
                || b instanceof RedstoneLampBlock || b instanceof SculkSensorBlock;
    }

    /** The world already has the block the schematic wants (connection-type properties aside). */
    public static boolean matches(BlockState want, BlockState have) {
        if (want.getBlock() != have.getBlock()) return false;
        for (Property<?> prop : want.getProperties()) {
            if (LOOSE_PROPERTIES.contains(prop.getName())) continue;
            if (!have.hasProperty(prop)) return false;
            if (!want.getValue(prop).equals(have.getValue(prop))) return false;
        }
        return true;
    }

    /** A single slab in the world where the schematic wants the double: clicking the slab again finishes it. */
    private static boolean isSlabFinish(BlockState want, BlockState have) {
        return want.getBlock() == have.getBlock() && want.getBlock() instanceof SlabBlock
                && want.getValue(SlabBlock.TYPE) == SlabType.DOUBLE && have.getValue(SlabBlock.TYPE) != SlabType.DOUBLE;
    }

    /** The first half of a double slab: any single slab of the same kind (the second click finishes it). */
    private static boolean halfOfDouble(BlockState want, BlockState got) {
        return want.getBlock() instanceof SlabBlock && got.getBlock() == want.getBlock() && want.getValue(SlabBlock.TYPE) == SlabType.DOUBLE;
    }

    private BlockHitResult slabHit(LocalPlayer player, ClientLevel level, BlockPos pos, BlockState have, BlockState want, Vec3 eye, double reachSq) {
        boolean bottom = have.getValue(SlabBlock.TYPE) == SlabType.BOTTOM;
        Direction face = bottom ? Direction.UP : Direction.DOWN;
        Vec3 at = new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        BlockHitResult hit = new BlockHitResult(at, face, pos, false);
        if (at.distanceToSqr(eye) > reachSq || !visible(player, level, eye, at, pos, face)) return null;
        // From above for a bottom slab, from below for a top one: the eye must be on that side.
        if (bottom ? eye.y <= at.y : eye.y >= at.y) return null;
        return hit;
    }

    /**
     * One more in a stack (a snow layer, a pickle, a candle): a click on the top of the block itself with the same
     * item, from above, exactly as you'd add one by hand. Null if you can't see that top or it wouldn't add one.
     */
    private BlockHitResult stackHit(LocalPlayer player, ClientLevel level, BlockPos pos, BlockState have, Item item, Vec3 eye, double reachSq) {
        var shape = have.getShape(level, pos);
        double top = shape.isEmpty() ? 0.5 : shape.max(Direction.Axis.Y);
        Vec3 at = new Vec3(pos.getX() + 0.5, pos.getY() + top, pos.getZ() + 0.5);
        if (eye.y <= at.y || at.distanceToSqr(eye) > reachSq) return null;
        if (rays >= MAX_RAYS) return null;
        rays++;
        if (!visible(player, level, eye, at, pos, Direction.UP)) return null;
        BlockHitResult hit = new BlockHitResult(at, Direction.UP, pos, false);
        var p = countProperty(have);
        BlockState got = predict((BlockItem) item, new BlockPlaceContext(player, InteractionHand.MAIN_HAND, new ItemStack(item), hit), level, pos);
        return got != null && got.getBlock() == have.getBlock() && got.hasProperty(p) && got.getValue(p) == have.getValue(p) + 1 ? hit : null;
    }

    /** The first of a stack (one snow layer, one pickle...): the rest go on with clicks on it. */
    static boolean startOfStack(BlockState want, BlockState got) {
        var p = countProperty(want);
        if (p == null || got.getBlock() != want.getBlock() || got.getValue(p) > want.getValue(p)) return false;
        return matches(want, got.setValue(p, want.getValue(p)));
    }

    /** Snow you can click on top of like a full block (8 layers): the next block goes above it. */
    private static boolean fullSnow(BlockState n) {
        return n.getBlock() instanceof net.minecraft.world.level.block.SnowLayerBlock && n.getValue(net.minecraft.world.level.block.SnowLayerBlock.LAYERS) == 8;
    }

    /**
     * The click that would place {@code want} at {@code pos} from where you stand and look, or null. With
     * {@code hints}, a block that only fails because you face the wrong way adds to {@link #faceHints}.
     */
    private BlockHitResult click(LocalPlayer player, ClientLevel level, BlockPos pos, BlockState want, Item item, Vec3 eye, double reachSq, boolean hints) {
        if (!level.isUnobstructed(want, pos, CollisionContext.empty())) return null;
        ItemStack stack = new ItemStack(item);
        BlockItem bi = (BlockItem) item;
        Direction hintDir = null;
        for (Direction d : Direction.values()) {
            BlockPos against = pos.relative(d);
            BlockState n = level.getBlockState(against);
            if (n.canBeReplaced() && !fullSnow(n) || !n.getFluidState().isEmpty() && n.isAir()) continue;
            if (interactive(n) && !player.isShiftKeyDown()) continue; // clicking it would open or flip it
            Direction face = d.getOpposite();
            // The face's two in-plane axes (for a side face the second one is up, so its offsets pick the half).
            Direction.Axis ax = d.getAxis();
            Direction.Axis u = ax == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
            Direction.Axis v = ax == Direction.Axis.Y ? Direction.Axis.Z : Direction.Axis.Y;
            for (double[] off : FACE_POINTS) {
                double px = pos.getX() + 0.5 + d.getStepX() * 0.5, py = pos.getY() + 0.5 + d.getStepY() * 0.5, pz = pos.getZ() + 0.5 + d.getStepZ() * 0.5;
                if (u == Direction.Axis.X) px += off[0]; else pz += off[0];
                if (v == Direction.Axis.Y) py += off[1]; else pz += off[1];
                Vec3 at = new Vec3(px, py, pz);
                if (at.distanceToSqr(eye) > reachSq) continue;
                if (rays >= MAX_RAYS) return null;
                rays++;
                if (!visible(player, level, eye, at, against, face)) continue;
                BlockHitResult hit = new BlockHitResult(at, face, against, false);
                BlockState got = predict(bi, new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack, hit), level, pos);
                if (got != null && (matches(want, got) || halfOfDouble(want, got) || startOfStack(want, got))) return hit;
                if (hints && hintDir == null) {
                    for (Direction look : HORIZONTAL) {
                        BlockState g = predict(bi, new FacingContext(player, stack, hit, look), level, pos);
                        if (g != null && matches(want, g)) { hintDir = look; break; }
                    }
                }
            }
        }
        if (hintDir != null) {
            faceHints.merge(hintDir, 1, Integer::sum);
            if (waitingFacing.size() < 64) waitingFacing.add(pos);
            if (waitingItem == null) waitingItem = item;
        }
        return null;
    }

    /** What the item would place for this click, or null if it couldn't. */
    private static BlockState predict(BlockItem bi, BlockPlaceContext ctx, ClientLevel level, BlockPos pos) {
        try {
            BlockPlaceContext c = bi.updatePlacementContext(ctx);
            if (c == null || !c.canPlace() || !c.getClickedPos().equals(pos)) return null;
            BlockState s = ((BlockItemPlacementInvoker) bi).evade$placementState(c);
            if (s == null || !s.canSurvive(level, pos)) return null;
            return s;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** A ray from the eye to the point hits exactly that face of that block first. */
    private static boolean visible(LocalPlayer player, ClientLevel level, Vec3 eye, Vec3 at, BlockPos block, Direction face) {
        // Aim a hair inside the face so the ray ends on it.
        Vec3 end = at.add(-face.getStepX() * 0.01, -face.getStepY() * 0.01, -face.getStepZ() * 0.01);
        BlockHitResult r = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        return r.getType() == HitResult.Type.BLOCK && r.getBlockPos().equals(block) && r.getDirection() == face;
    }

    /** Blocks that do something when clicked (a printer must not open chests or flip doors). */
    static boolean interactive(BlockState s) {
        Block b = s.getBlock();
        return b instanceof BaseEntityBlock || b instanceof DoorBlock || b instanceof TrapDoorBlock || b instanceof FenceGateBlock
                || b instanceof ButtonBlock || b instanceof LeverBlock || b instanceof BedBlock || b instanceof CraftingTableBlock
                || b instanceof AnvilBlock || b instanceof NoteBlock || b instanceof DiodeBlock || b instanceof CakeBlock
                || b instanceof GrindstoneBlock || b instanceof LoomBlock || b instanceof StonecutterBlock
                || b instanceof CartographyTableBlock || b instanceof SmithingTableBlock || b instanceof RespawnAnchorBlock
                || b == Blocks.REDSTONE_WIRE || b instanceof ComposterBlock || b instanceof AbstractCauldronBlock
                || b instanceof FlowerPotBlock || b instanceof CandleBlock || b instanceof DragonEggBlock;
    }

    /** Puts {@code item} in your hand: from the hotbar, or (creative) the game's creative pick. -1 if it can't. */
    private int select(LocalPlayer player, Minecraft mc, Item item) {
        Inventory inv = player.getInventory();
        int slot = hotbarSlot(inv, item);
        if (prevSlot < 0) prevSlot = inv.getSelectedSlot();
        if (slot >= 0) {
            inv.setSelectedSlot(slot);
            return slot;
        }
        if (player.hasInfiniteMaterials()) {
            // What vanilla middle click does in creative: the item goes in a free (or the held) hotbar slot.
            int s = inv.getSuitableHotbarSlot();
            inv.setSelectedSlot(s);
            ItemStack stack = new ItemStack(item);
            inv.setItem(s, stack);
            mc.gameMode.handleCreativeModeItemAdd(stack, 36 + s);
            return s;
        }
        return -1;
    }

    /** A main-inventory slot (9-35) holding {@code item}, the fullest first; -1 if none. */
    static int inventorySlot(Inventory inv, Item item) {
        int best = -1;
        for (int i = Inventory.getSelectionSize(); i < 36; i++) {
            ItemStack st = inv.getItem(i);
            if (st.is(item) && (best < 0 || st.getCount() > inv.getItem(best).getCount())) best = i;
        }
        return best;
    }

    /**
     * The hotbar slot a block is swapped into: an empty one, else one holding a block, never a tool, weapon, food or
     * anything else that isn't a block. Prefers not the slot in your hand, so what you hold stays put. -1 if none.
     */
    static int freeHotbarSlot(Inventory inv, Item incoming) {
        int held = inv.getSelectedSlot();
        for (int i = 0; i < Inventory.getSelectionSize(); i++) if (i != held && inv.getItem(i).isEmpty()) return i;
        if (inv.getItem(held).isEmpty()) return held;
        for (int i = Inventory.getSelectionSize() - 1; i >= 0; i--) {
            ItemStack st = inv.getItem(i);
            if (i != held && st.getItem() instanceof BlockItem && !st.is(incoming)) return i;
        }
        if (inv.getItem(held).getItem() instanceof BlockItem) return held;
        return -1;
    }

    /** The number-key swap the inventory screen sends (slot {@code from} <-> hotbar slot {@code to}), on your own inventory. */
    private static void swapIntoHotbar(Minecraft mc, LocalPlayer player, int from, int to) {
        var menu = player.inventoryMenu;
        int menuSlot = -1;
        for (var sl : menu.slots) if (sl.container == player.getInventory() && sl.getContainerSlot() == from) { menuSlot = sl.index; break; }
        if (menuSlot < 0) return;
        //#if MC26
        //$$ mc.gameMode.handleContainerInput(menu.containerId, menuSlot, to, net.minecraft.world.inventory.ContainerInput.SWAP, player);
        //#else
        mc.gameMode.handleInventoryMouseClick(menu.containerId, menuSlot, to, net.minecraft.world.inventory.ClickType.SWAP, player);
        //#endif
    }

    static int hotbarSlot(Inventory inv, Item item) {
        int held = inv.getSelectedSlot();
        if (inv.getItem(held).is(item)) return held;
        for (int i = 0; i < Inventory.getSelectionSize(); i++) if (inv.getItem(i).is(item)) return i;
        return -1;
    }

    /** Counts in the main inventory (hotbar included). */
    static final class InventoryCounts {
        static int count(Inventory inv, Item item) {
            int n = 0;
            for (int i = 0; i < 36; i++) { ItemStack s = inv.getItem(i); if (s.is(item)) n += s.getCount(); }
            return n;
        }
    }

    public static String name(Direction d) {
        if (d == null) return "";
        String s = d.getName();
        return s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
    }

    /**
     * A placement context that pretends you face {@code look}: used only to tell you which way to turn. It is never
     * used to place anything and nothing about it is sent.
     */
    private static final class FacingContext extends BlockPlaceContext {
        private final Direction look;

        FacingContext(LocalPlayer player, ItemStack stack, BlockHitResult hit, Direction look) {
            super(player, InteractionHand.MAIN_HAND, stack, hit);
            this.look = look;
        }

        @Override public Direction getHorizontalDirection() { return look; }
        @Override public float getRotation() { return look.toYRot(); }
        @Override public Direction getNearestLookingDirection() { return look; }
        @Override public Direction[] getNearestLookingDirections() {
            return new Direction[]{look, Direction.DOWN, look.getClockWise(), look.getCounterClockWise(), Direction.UP, look.getOpposite()};
        }
    }

    /** For the HUD: "Face North: 4 blocks" lines. */
    public List<String> hintLines() {
        List<String> out = new ArrayList<>();
        Direction d = bestFace();
        if (d != null) out.add("Face " + name(d) + ": " + faceHints.get(d) + (faceHints.get(d) == 1 ? " block" : " blocks"));
        return out;
    }
}
