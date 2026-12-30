package net.evadeclient.module.misc;

import net.evadeclient.util.Keys;
import com.mojang.blaze3d.platform.InputConstants;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.evadeclient.EvadeClient;
import net.evadeclient.command.CommandManager;
import net.evadeclient.command.CommandManager.CommandError;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.render.EvadeRenderLayers;
import net.evadeclient.render.RenderContext;
import net.evadeclient.schematic.Materials;
import net.evadeclient.schematic.Placement;
import net.evadeclient.schematic.Printer;
import net.evadeclient.schematic.Schematic;
import net.evadeclient.schematic.SchematicIO;
import net.evadeclient.schematic.SchematicVerifier;
import net.evadeclient.schematic.SingleplayerPaste;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ColorSetting;
import net.evadeclient.setting.KeySetting;
import net.evadeclient.setting.ModeSetting;
import net.evadeclient.setting.NumberSetting;
import net.evadeclient.setting.StatusSetting;
import net.evadeclient.util.InvUtil;
import net.evadeclient.util.Notifications;
import net.evadeclient.util.ServerRules;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Util;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Schematics: Evade's own building helper. Load a {@code .litematic}, Sponge {@code .schem} or structure {@code .nbt}
 * from the game folder's {@code schematics} folder, place it (at your feet or the block you look at), nudge, turn
 * and mirror it, and see its blocks as see-through ghosts where they still need to go. The verifier marks wrong
 * blocks, wrong orientations and blocks in the way; the material list says what you need, what's placed and what
 * you carry. Mark two corners to save what you see as a schematic of your own.
 *
 * <p>Everything here only draws and reads what the client already has: it never places, breaks or clicks anything,
 * never picks blocks for you and changes no reach. A server can switch it off with Evade's server rules. The one
 * exception, "Paste in Singleplayer", only works in your own singleplayer/LAN world with cheats on, on the built-in
 * server (see {@link SingleplayerPaste}).
 */
public class Schematics extends Module {
    private static Schematics instance;

    // -- schematic
    private final StatusSetting schematicRow = add((StatusSetting) new StatusSetting("Schematic", this::schematicLabel, "click: choose")
            .onClick(() -> net.evadeclient.gui.SchematicBrowserScreen.open(mc.screen))
            .describe("The schematic you’re building. Click to pick one from your schematics folder (also .schem list)."));
    private final StatusSetting folderRow = add((StatusSetting) new StatusSetting("Schematics Folder", () -> "schematics", "click: open folder")
            .onClick(Schematics::openFolder)
            .describe("Opens the game folder’s schematics folder: put .litematic, .schem and .nbt files here."));
    private final StatusSetting materialsRow = add((StatusSetting) new StatusSetting("Material List", this::materialsLabel, "click: open")
            .onClick(() -> net.evadeclient.gui.MaterialListScreen.open(mc.screen))
            .describe("What the schematic needs, what’s already placed and what you carry; copy it as text (also .schem materials)."));
    private final ModeSetting placeAt = add(new ModeSetting("Place At", "Feet", "Feet", "Looked-at Block")
            .describe("Where a newly loaded schematic starts: its corner at your feet, or next to the block you look at."));
    private final ModeSetting turnAround = add(new ModeSetting("Turn Around", "Middle", "Middle", "Corner")
            .describe("Turning keeps the build's middle in place (Middle), or its lowest X/Y/Z corner (Corner)."));
    // -- ghost
    private final BooleanSetting ghost = add(new BooleanSetting("Ghost Blocks", true)
            .describe("Shows the blocks still to place as see-through coloured holograms."));
    private final ModeSetting ghostStyle = add(new ModeSetting("Ghost Style", "Real Blocks Near You", "Real Blocks Near You", "Flat Colours")
            .describe("Real Blocks Near You: ghosts within " + TEXTURED_RANGE + " blocks show the actual block, see-through (stairs, slabs, redstone...), further out flat colours. Flat Colours: one colour per block everywhere (lightest on FPS)."));
    /** Ghosts this close (blocks) are drawn as real block models with Ghost Style on Real Blocks Near You. */
    public static final int TEXTURED_RANGE = 20;
    private final NumberSetting opacity = add(new NumberSetting("Ghost Opacity", 40, 10, 90, 5)
            .describe("How solid the ghost blocks look, in percent."));
    private final ModeSetting ghostArea = add(new ModeSetting("Ghost Area", "Whole Build", "Whole Build", "Around You")
            .describe("Whole Build shows all of it (block colours within 48 blocks of you, a plain ghost further out, so even a 15 x 15 chunk base stays smooth); Around You only the part near you."));
    private final NumberSetting range = add(new NumberSetting("Ghost Range", 48, 16, 256, 8)
            .describe("With Ghost Area on Around You: ghosts and marks are drawn only this many blocks around you."));
    private final NumberSetting maxBlocks = add(new NumberSetting("Max Ghost Blocks", 15000, 1000, 200000, 1000)
            .describe("With Ghost Area on Around You: the most ghost blocks drawn at once (the nearest ones)."));
    private final BooleanSetting showBox = add(new BooleanSetting("Show Box", true)
            .describe("Outlines the schematic’s whole area, and the selection you’re marking."));
    // -- verifier
    private final BooleanSetting verifier = add(new BooleanSetting("Verifier", false)
            .describe("Checks the build against the blocks you can see: missing blue, wrong red, wrong way orange, in the way magenta."));
    private final ModeSetting correct = add(new ModeSetting("Correct Blocks", "Hidden", "Hidden", "Faint")
            .describe("With the Verifier on: hide blocks that are already right, or tint them faint green."));
    private final BooleanSetting showExtra = add(new BooleanSetting("Show Extra Blocks", true)
            .describe("With the Verifier on: mark blocks standing where the schematic wants air."));
    private final ColorSetting missingColor = add(new ColorSetting("Missing Color", 0xFF3D7BFF).opaque()
            .describe("Verifier colour for blocks that still need placing."));
    private final ColorSetting wrongColor = add(new ColorSetting("Wrong Block Color", 0xFFFF4D5E).opaque()
            .describe("Verifier colour for a different block than the schematic’s."));
    private final ColorSetting stateColor = add(new ColorSetting("Wrong State Color", 0xFFFF8A1F).opaque()
            .describe("Verifier colour for the right block facing or set up the wrong way."));
    private final ColorSetting extraColor = add(new ColorSetting("Extra Block Color", 0xFFFF3DF0).opaque()
            .describe("Verifier colour for blocks where the schematic wants air."));
    // -- layers
    private final ModeSetting layers = add(new ModeSetting("Layers", "All", "All", "Single", "Below", "Above")
            .describe("Show every layer, just one, everything up to it, or everything from it up."));
    private final NumberSetting layer = add(new NumberSetting("Layer", 0, 0, 1023, 1)
            .describe("The layer Single/Below/Above use, counted from the schematic’s bottom (0)."));
    // -- keys
    private final BooleanSetting lockPlacement = add(new BooleanSetting("Lock Placement", false)
            .describe("Stops the nudge, turn and mirror keys from moving the schematic by accident."));
    private final KeySetting nudgeForward = add(new KeySetting("Nudge Forward", InputConstants.KEY_UP)
            .describe("Moves the schematic one block the way you face."));
    private final KeySetting nudgeBack = add(new KeySetting("Nudge Back", InputConstants.KEY_DOWN)
            .describe("Moves the schematic one block towards you."));
    private final KeySetting nudgeLeft = add(new KeySetting("Nudge Left", InputConstants.KEY_LEFT)
            .describe("Moves the schematic one block to your left."));
    private final KeySetting nudgeRight = add(new KeySetting("Nudge Right", InputConstants.KEY_RIGHT)
            .describe("Moves the schematic one block to your right."));
    private final KeySetting nudgeUp = add(new KeySetting("Nudge Up", InputConstants.KEY_PAGEUP)
            .describe("Moves the schematic one block up."));
    private final KeySetting nudgeDown = add(new KeySetting("Nudge Down", InputConstants.KEY_PAGEDOWN)
            .describe("Moves the schematic one block down."));
    private final KeySetting rotateKey = add(new KeySetting("Rotate Key", Keys.NONE)
            .describe("Turns the schematic a quarter turn clockwise (also .schem rotate)."));
    private final KeySetting mirrorKey = add(new KeySetting("Mirror Key", Keys.NONE)
            .describe("Steps the mirror: none, front-back, left-right (also .schem mirror)."));
    private final KeySetting layerUpKey = add(new KeySetting("Layer Up Key", Keys.NONE)
            .describe("Shows the next layer up (switches Layers to Single if it’s on All)."));
    private final KeySetting layerDownKey = add(new KeySetting("Layer Down Key", Keys.NONE)
            .describe("Shows the next layer down (switches Layers to Single if it’s on All)."));
    private final KeySetting cornerKey = add(new KeySetting("Selection Corner Key", Keys.NONE)
            .describe("Marks the block you look at as a corner of the area to save: first corner, then second, in turn."));
    // -- singleplayer
    private final BooleanSetting pasteAir = add(new BooleanSetting("Paste Air", true)
            .describe("Paste in Singleplayer also clears blocks where the schematic has air."));
    private final StatusSetting pasteRow = add((StatusSetting) new StatusSetting("Paste in Singleplayer", Schematics::pasteLabel, "click: paste")
            .onClick(() -> pasteCommand())
            .describe("Builds the placed schematic for you: in your own singleplayer or LAN world with cheats on, or on a server whose Evade Server API plugin lets you paste (ops by default). Nothing is ever sent to other servers."));

    private final BooleanSetting ignoreWater = add(new BooleanSetting("Ignore Water", true)
            .describe("For flooded builds: water, bubble columns, kelp, seagrass and waterlogging never count as wrong or extra blocks."));
    // -- printer
    private final BooleanSetting printer = add(new BooleanSetting("Printer", false)
            .describe("Places the schematic’s missing blocks around you as you walk, like right-clicking by hand: normal reach, real faces you can see, your own look direction. Singleplayer, LAN, and servers you allow it on only."));
    private final StatusSetting printerServer = add((StatusSetting) new StatusSetting("Printer On This Server", this::printerServerLabel, "click: allow / stop")
            .onClick(this::togglePrinterServer)
            .describe("Only use the printer on servers whose rules allow printers. Allowing is remembered per server address. Never works on networks that ban printers (Hypixel and others)."));
    private final KeySetting printerToggle = add(new KeySetting("Printer Toggle Key", InputConstants.KEY_CAPSLOCK)
            .describe("Starts or stops printing (the Printer setting must be on)."));
    private final KeySetting printerHold = add(new KeySetting("Print While Held", Keys.NONE)
            .describe("Prints only while you hold this key, whatever the toggle says. Unbound by default (V is voice chat and a Minecraft debug key)."));
    private final NumberSetting printSpeed = add(new NumberSetting("Blocks Per Second", 10, 1, Printer.MAX_PER_SECOND, 1)
            .describe("How fast the printer places. 5 is the speed of holding right click; 20 (a block every game tick) is the most. Lower it if your server kicks you for placing fast."));
    private final ModeSetting printOrder = add(new ModeSetting("Print Order", "Bottom Up", "Bottom Up", "Nearest")
            .describe("Bottom Up finishes the lowest layer in reach first so you never block yourself in; Nearest places the closest block first."));
    private final BooleanSetting skipRedstone = add(new BooleanSetting("Skip Redstone", false)
            .describe("Leaves redstone parts (dust, repeaters, pistons, observers, hoppers...) for you to place by hand."));
    private final BooleanSetting waitSupport = add(new BooleanSetting("Wait For Support", true)
            .describe("Sand, gravel and concrete powder wait until the block under them is there, so they don’t fall."));
    private final BooleanSetting turnToPlace = add(new BooleanSetting("Turn To Place", false)
            .describe("When the only blocks left in reach need you to face another way (stairs, logs, pistons...), the printer turns your view there for you, like moving the mouse. Off: it waits and tells you which way to turn."));

    private final BooleanSetting fromInventory = add(new BooleanSetting("From Whole Inventory", true)
            .describe("Uses blocks from anywhere in your inventory: a block that isn't in your hotbar is swapped into a free hotbar slot first (the same swap as pressing a number key in your inventory). Tools, weapons and food stay where they are. Off: only your hotbar."));

    /** Servers that ban printers: the printer never runs there, whatever you allow. Matched on the address's end. */
    public static final List<String> PRINTER_BLOCKED = List.of("hypixel.net", "cubecraft.net", "playhive.com", "hivemc.com",
            "mineplex.com", "wynncraft.com", "gommehd.net", "minemen.club", "pvp.land", "mccentral.org", "pika-network.net",
            "jartexnetwork.com", "blocksmc.com", "manacube.com", "minehut.com", "hoplite.gg", "mineberry.org", "lunar.gg");

    private static final int RESCAN_TICKS = 10, KEY_REPEAT_DELAY = 8, KEY_REPEAT_EVERY = 2;

    private Placement placement;
    private int[] paletteCounts = new int[0];
    private final SchematicVerifier verifierPass = new SchematicVerifier();
    private SchematicVerifier.Options lastOptions;
    private int idleTicks;
    private int scanRevision = -1;
    private String loading;
    private String worldKey;
    private BlockPos corner1, corner2;
    private boolean nextCornerIsSecond;
    private final java.util.Map<KeySetting, Integer> held = new java.util.HashMap<>();
    private JsonObject store;
    private boolean storeDirty;
    private long storeSavedAt;
    private List<Materials.Entry> materialsCache;
    private final Printer printerCore = new Printer();
    private boolean printing;
    private boolean toggleWasDown;
    private boolean wasPrinting;
    private long materialsAt = -1;
    /** Placement history for Undo / Redo: {x, y, z, rotation, mirror}. */
    private final java.util.ArrayDeque<int[]> undo = new java.util.ArrayDeque<>(), redo = new java.util.ArrayDeque<>();
    private String lastEditKind;
    private long lastEditAt;
    private static final int HISTORY = 100;

    public Schematics() {
        super("Schematics", "Load a schematic, see it as ghost blocks, check your build and list its materials.", Category.MISC);
        instance = this;
    }

    public static Schematics get() { return instance; }

    // ------------------------------------------------------------------ folder and files

    /** The game folder's {@code schematics} folder (created when needed). */
    public static Path folder() { return FabricLoader.getInstance().getGameDir().resolve("schematics"); }

    public static void openFolder() {
        Path dir = folder();
        try {
            Files.createDirectories(dir);
            Util.getPlatform().openPath(dir);
        } catch (IOException | RuntimeException e) {
            EvadeClient.LOG.warn("Couldn't open {}", dir, e);
        }
    }

    /** The schematic files in the folder (and one level of subfolders), newest first, as paths relative to it. */
    public static List<String> files() {
        Path dir = folder();
        List<String> out = new ArrayList<>();
        try {
            Files.createDirectories(dir);
            try (Stream<Path> s = Files.walk(dir, 2)) {
                s.filter(Files::isRegularFile).filter(p -> SchematicIO.supported(p.getFileName().toString()))
                        .sorted(Comparator.comparingLong((Path p) -> p.toFile().lastModified()).reversed())
                        .limit(500)
                        .forEach(p -> out.add(dir.relativize(p).toString().replace('\\', '/')));
            }
        } catch (IOException | RuntimeException e) {
            EvadeClient.LOG.warn("Couldn't list {}", dir, e);
        }
        return out;
    }

    /** A file inside the folder by relative name, or null if the name points outside it. */
    static Path resolve(String name) {
        if (name == null || name.isBlank()) return null;
        Path dir = folder().toAbsolutePath().normalize();
        try {
            Path p = dir.resolve(name.strip()).normalize();
            return p.startsWith(dir) ? p : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ state

    public Placement placement() { return placement; }
    public SchematicVerifier verifier() { return verifierPass; }
    public boolean loading() { return loading != null; }
    public BlockPos corner1() { return corner1; }
    public BlockPos corner2() { return corner2; }

    /** Whether the server you're on has switched Schematics off. */
    public boolean blockedByServer() { return ServerRules.isDisabled(this); }

    private String schematicLabel() {
        if (loading != null) return "Loading " + loading + "…";
        if (placement == null) return "None loaded";
        Schematic s = placement.schematic;
        return s.name + " (" + placement.sizeX() + "x" + placement.sizeY() + "x" + placement.sizeZ() + ")";
    }

    private String materialsLabel() {
        if (placement == null) return "No schematic";
        List<Materials.Entry> m = materials();
        return Materials.totalLeft(m) + " blocks left, " + m.size() + " kinds";
    }

    private static String pasteLabel() {
        double at = SingleplayerPaste.progress();
        if (at >= 0) return "Pasting " + (int) Math.floor(at * 100) + "%";
        double sv = net.evadeclient.api.ApiPaste.progress();
        if (sv >= 0) return "Server paste " + (int) Math.floor(sv * 100) + "%";
        String why = SingleplayerPaste.unavailableReason();
        if (why != null && net.evadeclient.api.ApiPaste.allowed()) return "This server allows it";
        return why == null ? "Your own world" : "Singleplayer only";
    }

    /** The current material list (recomputed at most once a second). */
    public List<Materials.Entry> materials() {
        if (placement == null) return List.of();
        if (materialsCache != null && EvadeClient.ticks - materialsAt < 20 && materialsAt >= 0) return materialsCache;
        var r = verifierPass.last();
        int[] placed = r != null && verifierPass.placement() == placement ? r.placedByPalette() : null;
        materialsCache = Materials.list(placement.schematic, paletteCounts, placed, item -> InvUtil.count(st -> st.is(item)));
        materialsAt = EvadeClient.ticks;
        return materialsCache;
    }

    /** The material list counted again right now (inventory changes between clicks). */
    public List<Materials.Entry> freshMaterials() { materialsCache = null; return materials(); }

    /** Forget the cached material list (after a pass or a load). */
    private void materialsChanged() { materialsCache = null; }

    // ------------------------------------------------------------------ loading and placing

    /** Loads {@code file} (relative to the folder) in the background and places it. Feedback goes to chat/toasts. */
    public void load(String file) {
        if (blockedByServer()) { Notifications.push("Schematics", "Disabled by this server", false); return; }
        Path p = resolve(file);
        if (p == null || !Files.isRegularFile(p)) { CommandManager.print("§cNo schematic called §f" + file + "§c in the schematics folder."); return; }
        String rel = folder().toAbsolutePath().normalize().relativize(p).toString().replace('\\', '/');
        loading = rel;
        Thread t = new Thread(() -> {
            Schematic s = null;
            String error = null;
            try {
                s = SchematicIO.read(p);
            } catch (SchematicIO.BadFile e) {
                error = e.getMessage();
            } catch (IOException e) {
                error = "the file couldn't be read";
            } catch (RuntimeException | OutOfMemoryError e) {
                error = "it failed to load (" + e.getClass().getSimpleName() + ")";
            }
            Schematic done = s;
            String err = error;
            mc.execute(() -> {
                if (!rel.equals(loading)) return; // another load replaced this one
                loading = null;
                if (err != null) {
                    Notifications.push("Schematics", "Couldn't load " + rel + ": " + err, false);
                    CommandManager.print("§cCouldn't load §f" + rel + "§c: " + err);
                    return;
                }
                use(done, rel, null);
            });
        }, "Evade schematic loader");
        t.setDaemon(true);
        t.start();
    }

    /**
     * Makes {@code s} the active schematic. Its saved placement in this world is used when there is one, else
     * {@code at} (null: where Place At says).
     */
    public void use(Schematic s, String file, BlockPos at) {
        BlockPos origin = at;
        Placement saved = savedPlacement(s, file);
        if (origin == null && saved != null) {
            placement = saved;
        } else {
            placement = new Placement(s, file, origin != null ? origin : defaultOrigin());
        }
        paletteCounts = Materials.paletteCounts(s);
        verifierPass.clear();
        scanRevision = -1;
        materialsChanged();
        clearHistory();
        rememberPlacement();
        String extra = s.unknownStates > 0 ? " (" + s.unknownStates + " unknown block types left out)" : "";
        Notifications.push("Schematics", "Loaded " + s.name + " (" + s.sizeX + "x" + s.sizeY + "x" + s.sizeZ + ")" + extra, true);
    }

    public void unload() {
        placement = null;
        clearHistory();
        loading = null;
        verifierPass.clear();
        materialsChanged();
        if (worldKey != null) { store().getAsJsonObject("last").remove(worldKey); storeDirty = true; }
    }

    private BlockPos defaultOrigin() {
        if (mc.player == null) return BlockPos.ZERO;
        if (placeAt.is("Looked-at Block")) {
            BlockPos look = lookedAt();
            if (look != null) return look;
        }
        return mc.player.blockPosition();
    }

    /** The air block next to the face you look at (where you'd put a block), or null. */
    private BlockPos lookedAt() {
        HitResult hit = mc.hitResult;
        if (hit instanceof BlockHitResult b && hit.getType() == HitResult.Type.BLOCK) return b.getBlockPos().relative(b.getDirection());
        return null;
    }

    private BlockPos lookedAtBlock() {
        HitResult hit = mc.hitResult;
        if (hit instanceof BlockHitResult b && hit.getType() == HitResult.Type.BLOCK) return b.getBlockPos();
        return null;
    }

    /** Puts the lowest X/Y/Z corner of the schematic exactly at {@code p}. */
    public void moveTo(BlockPos p) {
        if (placement == null || p.equals(placement.origin())) return;
        history("move");
        placement.setOrigin(p);
        rememberPlacement();
    }

    public void nudge(int dx, int dy, int dz) {
        if (placement == null || (dx == 0 && dy == 0 && dz == 0)) return;
        history("nudge"); // held nudge keys make one undo step
        placement.move(dx, dy, dz);
        rememberPlacement();
    }

    public void rotate(boolean clockwise) {
        if (placement == null) return;
        setRotation(placement.rotation() + (clockwise ? 1 : -1));
    }

    /** Turns to {@code quarterTurns} clockwise from the file's own facing (0..3), around the middle or the corner. */
    public void setRotation(int quarterTurns) {
        if (placement == null || Math.floorMod(quarterTurns, 4) == placement.rotation()) return;
        history("turn");
        if (turnAround.is("Corner")) placement.setRotation(quarterTurns); else placement.setRotationInPlace(quarterTurns);
        verifierPass.clear();
        materialsChanged();
        rememberPlacement();
    }

    public void setMirror(int m) {
        if (placement == null || m == placement.mirror()) return;
        history("mirror");
        placement.setMirror(m);
        verifierPass.clear();
        materialsChanged();
        rememberPlacement();
    }

    /** Where the loaded schematic was saved from, when its file says (Evade's own saves, WorldEdit .schem), or null. */
    public BlockPos savedSpot() { return placement == null ? null : placement.schematic.savedAt; }

    /** Puts the schematic back exactly where it was saved from: that corner, unturned and unmirrored. */
    public boolean putBack() {
        BlockPos at = savedSpot();
        if (at == null) return false;
        if (at.equals(placement.origin()) && placement.rotation() == 0 && placement.mirror() == Placement.MIRROR_NONE) return true;
        history("putback");
        applyTransform(new int[]{at.getX(), at.getY(), at.getZ(), 0, Placement.MIRROR_NONE});
        return true;
    }

    /** The block in front of the face you look at (where you'd put a block), or null. */
    public BlockPos lookSpot() { return lookedAt(); }

    // ------------------------------------------------------------------ undo / redo

    public boolean canUndo() { return placement != null && !undo.isEmpty(); }
    public boolean canRedo() { return placement != null && !redo.isEmpty(); }

    private int[] snapshot() {
        BlockPos o = placement.origin();
        return new int[]{o.getX(), o.getY(), o.getZ(), placement.rotation(), placement.mirror()};
    }

    /** Remembers the placement before a change; the same kind of change within a second is one step. */
    private void history(String kind) {
        long now = System.currentTimeMillis();
        boolean same = kind.equals(lastEditKind) && now - lastEditAt < 1000 && !undo.isEmpty() && kind.equals("nudge");
        lastEditKind = kind;
        lastEditAt = now;
        if (same) return;
        undo.push(snapshot());
        while (undo.size() > HISTORY) undo.removeLast();
        redo.clear();
    }

    private void clearHistory() { undo.clear(); redo.clear(); lastEditKind = null; }

    public boolean undoPlacement() {
        if (!canUndo()) return false;
        redo.push(snapshot());
        applyTransform(undo.pop());
        lastEditKind = null;
        return true;
    }

    public boolean redoPlacement() {
        if (!canRedo()) return false;
        undo.push(snapshot());
        applyTransform(redo.pop());
        lastEditKind = null;
        return true;
    }

    private void applyTransform(int[] t) {
        boolean shape = t[3] != placement.rotation() || t[4] != placement.mirror();
        placement.setRotation(t[3]);
        placement.setMirror(t[4]);
        placement.setOrigin(new BlockPos(t[0], t[1], t[2]));
        if (shape) { verifierPass.clear(); materialsChanged(); }
        rememberPlacement();
    }

    // ------------------------------------------------------------------ typed coordinates

    /** Furthest a typed coordinate may go: the world border sideways, well past the build limits up and down. */
    public static final int MAX_XZ = 30_000_000, MAX_Y = 20_000;

    /**
     * A typed coordinate: a whole number ({@code -2489}), {@code ~} for yours, or {@code ~5} / {@code ~-3} from yours.
     * Null when it isn't one. {@code yours}: your own coordinate on that axis.
     */
    public static Integer parseCoord(String text, int yours, int limit) {
        if (text == null) return null;
        String t = text.strip().replace(" ", "");
        if (t.isEmpty()) return null;
        long v;
        try {
            if (t.startsWith("~")) v = yours + (t.length() == 1 ? 0L : Long.parseLong(t.substring(1).replace("+", "")));
            else v = Long.parseLong(t.startsWith("+") ? t.substring(1) : t);
        } catch (NumberFormatException e) {
            return null;
        }
        return Math.abs(v) > limit ? null : (int) v;
    }

    /** "x y z" or "x, y, z" (pasted coordinates, F3+C style too), each like {@link #parseCoord}; else null. */
    public static BlockPos parseTriple(String text, BlockPos yours) {
        if (text == null) return null;
        String t = text.strip();
        if (t.startsWith("/")) { // "/tp @s 10 64 -5" or "/execute ... run tp @s 1 2 3": take the last three
            String[] w = t.split("\\s+");
            if (w.length < 3) return null;
            t = w[w.length - 3] + " " + w[w.length - 2] + " " + w[w.length - 1];
        }
        String[] p = t.split("[\\s,]+");
        if (p.length != 3) return null;
        BlockPos y = yours == null ? BlockPos.ZERO : yours;
        Integer x = parseCoord(stripDecimal(p[0]), y.getX(), MAX_XZ), yy = parseCoord(stripDecimal(p[1]), y.getY(), MAX_Y),
                z = parseCoord(stripDecimal(p[2]), y.getZ(), MAX_XZ);
        return x == null || yy == null || z == null ? null : new BlockPos(x, yy, z);
    }

    /** "12.50" from F3+C: the block it's in ("12", "-3.2" to "-4"). */
    private static String stripDecimal(String s) {
        if (s.indexOf('.') < 0) return s;
        boolean rel = s.startsWith("~");
        try {
            return (rel ? "~" : "") + (long) Math.floor(Double.parseDouble(rel ? s.substring(1) : s));
        } catch (NumberFormatException e) {
            return s;
        }
    }

    public void setLayerMode(String mode) { layers.set(mode); }
    public void setLayer(int l) { layer.set((double) Math.max(0, l)); }

    // ------------------------------------------------------------------ per tick

    @Override
    protected void onEnable() {
        try { Files.createDirectories(folder()); } catch (IOException ignored) {}
        // Bring back the schematic placed in this world last time (before anything loaded after this replaces it).
        if (mc.level != null && mc.player != null) {
            worldKey = currentWorldKey();
            restoreForWorld();
        } else {
            worldKey = null;
        }
    }

    @Override
    protected void onDisable() {
        printing = false;
        stopPrinting();
        flushStore();
        verifierPass.clear();
        scanRevision = -1;
    }

    /** Time spent in this mod's tick (verifier slices + printer), for the FPS tests. */
    public long tickNanos, tickNanosMax, printerNanosMax;
    public int tickCount;

    public void resetTickStats() { tickNanos = 0; tickNanosMax = 0; printerNanosMax = 0; tickCount = 0; }

    @Override
    public void onTick() {
        long t0 = System.nanoTime();
        try { tickBody(); } finally {
            long dt = System.nanoTime() - t0;
            tickNanos += dt;
            tickNanosMax = Math.max(tickNanosMax, dt);
            tickCount++;
        }
    }

    private void tickBody() {
        ClientLevel world = mc.level;
        if (world == null || mc.player == null) { flushStore(); return; }
        String key = currentWorldKey();
        if (!key.equals(worldKey)) {
            worldKey = key;
            restoreForWorld();
        }
        handleKeys();
        net.evadeclient.schematic.BuildLoader.tick();
        if (storeDirty && System.currentTimeMillis() - storeSavedAt > 2000) flushStore();
        SchematicVerifier.ignoreWater = ignoreWater.get();
        if (placement == null) { stopPrinting(); return; }

        SchematicVerifier.Options o = options();
        boolean changed = placement.revision() != scanRevision || !o.equals(lastOptions) || verifierPass.placement() != placement;
        if (verifierPass.running() && changed) {
            startPass(o);
        } else if (verifierPass.running()) {
            if (verifierPass.step(world, budget())) { idleTicks = 0; materialsChanged(); }
        } else if (changed || ++idleTicks >= RESCAN_TICKS) {
            startPass(o);
        }
        printerTick(o);
    }

    // ------------------------------------------------------------------ printer

    public Printer printer() { return printerCore; }

    /** Printing right now (setting on, toggled or key held, and allowed here). */
    public boolean printingActive() { return wasPrinting; }

    /** The Printer setting (the master switch). */
    public boolean printerSettingOn() { return printer.get(); }

    /** The toggle key's name, for the HUD ("Caps Lock"). */
    public String printerToggleName() { return printerToggle.display(); }

    /** Whether the toggle is on (it may still be blocked here). */
    public boolean printingToggled() { return printing; }

    public void setPrinting(boolean on) {
        if (on && !printer.get()) printer.set(true);
        printing = on;
    }

    private void printerTick(SchematicVerifier.Options o) {
        boolean toggleDown = mc.screen == null && printerToggle.get() != Keys.NONE && printerToggle.isDown();
        if (toggleDown && !toggleWasDown && printer.get()) {
            String why = printerBlockReason();
            if (why != null) Notifications.push("Printer", why, false);
            else {
                printing = !printing;
                Notifications.push("Printer", printing ? "Printing " + placement.schematic.name : "Printer stopped", printing);
            }
        }
        toggleWasDown = toggleDown;
        boolean held = mc.screen == null && printerHold.get() != Keys.NONE && printerHold.isDown();
        boolean want = printer.get() && (printing || held);
        if (want && printerBlockReason() != null) { want = false; printing = false; }
        if (!want) { stopPrinting(); return; }
        wasPrinting = true;
        long pt = System.nanoTime();
        printerCore.tick(placement, new Printer.Options(printSpeed.getInt(), printOrder.is("Bottom Up"), o, skipRedstone.get(), waitSupport.get(), turnToPlace.get(), fromInventory.get()), EvadeClient.ticks);
        printerNanosMax = Math.max(printerNanosMax, System.nanoTime() - pt);
    }

    private void stopPrinting() {
        if (wasPrinting) printerCore.stop();
        wasPrinting = false;
    }

    /** Why the printer can't run here, or null when it can. */
    public String printerBlockReason() {
        if (mc.player == null || mc.level == null) return "Join a world first";
        if (placement == null) return "Load a schematic first";
        if (blockedByServer() || ServerRules.isDisabledName("Printer")) return "This server has switched the printer off";
        if (mc.hasSingleplayerServer()) return null; // your own world (or the LAN world you host)
        String host = serverHost();
        if (host == null) return "Printer works in singleplayer, LAN and servers you allow";
        if (printerBannedHost(host)) return "Printers are banned on this server";
        if (!printerAllowedHosts().contains(host)) return "Allow the printer for this server first (Schematics settings: Printer On This Server), only if its rules allow printers";
        return null;
    }

    /** The address of the server you're on, lower case and without the port, or null. */
    private String serverHost() {
        var e = mc.getCurrentServer();
        if (e == null || e.ip == null) return null;
        String h = e.ip.strip().toLowerCase(Locale.ROOT);
        if (h.startsWith("[")) { int close = h.indexOf(']'); return close > 0 ? h.substring(1, close) : h; }
        int colon = h.indexOf(':');
        if (colon >= 0 && h.indexOf(':', colon + 1) < 0) h = h.substring(0, colon);
        while (h.endsWith(".")) h = h.substring(0, h.length() - 1);
        return h;
    }

    public static boolean printerBannedHost(String host) {
        if (host == null) return false;
        for (String b : PRINTER_BLOCKED) if (host.equals(b) || host.endsWith("." + b)) return true;
        return false;
    }

    private java.util.Set<String> printerAllowedHosts() {
        java.util.Set<String> out = new java.util.HashSet<>();
        var el = store().get("printerServers");
        if (el != null && el.isJsonArray()) for (var e : el.getAsJsonArray()) if (e.isJsonPrimitive()) out.add(e.getAsString());
        return out;
    }

    public void setPrinterAllowedHere(boolean allow) {
        String host = serverHost();
        if (host == null) return;
        java.util.Set<String> hosts = printerAllowedHosts();
        if (allow) hosts.add(host); else hosts.remove(host);
        com.google.gson.JsonArray a = new com.google.gson.JsonArray();
        hosts.stream().sorted().forEach(a::add);
        store().add("printerServers", a);
        storeDirty = true;
        flushStore();
    }

    private String printerServerLabel() {
        if (mc.level == null) return "Join a world";
        if (mc.hasSingleplayerServer()) return "Your own world: always";
        String host = serverHost();
        if (host == null) return "Not on a server";
        if (printerBannedHost(host)) return "Banned here";
        return printerAllowedHosts().contains(host) ? "Allowed" : "Not allowed";
    }

    private void togglePrinterServer() {
        if (mc.level == null || mc.hasSingleplayerServer()) return;
        String host = serverHost();
        if (host == null) return;
        if (printerBannedHost(host)) { Notifications.push("Printer", "Printers are banned on this server", false); return; }
        boolean now = !printerAllowedHosts().contains(host);
        setPrinterAllowedHere(now);
        if (!now) printing = false;
        Notifications.push("Printer", now ? "Allowed on " + (StreamerMode.hidesCoordinates() ? "this server" : host) + ". Only use it where the rules allow printers" : "Printer off for this server", now);
    }

    /** A line for the HUD: what the printer is doing. Null while it's off. */
    public String printerStatus() {
        if (!printer.get() || placement == null) return null;
        if (!wasPrinting) {
            String why = printerBlockReason();
            return why != null ? "Printer: " + why : "Printer: off (" + printerToggle.display() + ")";
        }
        String w = printerCore.waiting();
        return "Printer: " + (w == null ? String.format(Locale.ROOT, "printing (%,d placed)", printerCore.placedTotal()) : w);
    }

    private void startPass(SchematicVerifier.Options o) {
        Vec3 p = mc.player.position();
        verifierPass.start(placement, o, p.x, p.y, p.z);
        lastOptions = o;
        scanRevision = placement.revision();
        idleTicks = 0;
        if (verifierPass.step(mc.level, budget())) materialsChanged();
    }

    /** Positions per tick: more until the first picture of this placement is up, so a big build shows quickly. */
    private int budget() {
        var r = verifierPass.last();
        return r == null || verifierPass.placement() != placement ? SchematicVerifier.FIRST_BUDGET : SchematicVerifier.BUDGET;
    }

    /** Runs a whole verifier pass right now (tests, and after a command so the answer is current). */
    public SchematicVerifier.Result verifyNow() {
        if (placement == null || mc.level == null || mc.player == null) return null;
        Vec3 p = mc.player.position();
        SchematicVerifier.Options o = options();
        var r = verifierPass.runNow(placement, o, mc.level, p.x, p.y, p.z);
        lastOptions = o;
        scanRevision = placement.revision();
        idleTicks = 0;
        materialsChanged();
        return r;
    }

    public SchematicVerifier.Options options() {
        int mode = switch (layers.get()) {
            case "Single" -> SchematicVerifier.Options.LAYERS_SINGLE;
            case "Below" -> SchematicVerifier.Options.LAYERS_BELOW;
            case "Above" -> SchematicVerifier.Options.LAYERS_ABOVE;
            default -> SchematicVerifier.Options.LAYERS_ALL;
        };
        int alpha = (int) Math.round(opacity.get() * 2.55);
        return new SchematicVerifier.Options(ghost.get(), verifier.get(), correct.is("Faint"), showExtra.get(), mode,
                layer.getInt(), ghostArea.is("Around You") ? range.getInt() : SchematicVerifier.WHOLE, maxBlocks.getInt(), alpha, missingColor.get(), wrongColor.get(),
                stateColor.get(), extraColor.get(), 0xFF3BE37A, ghostStyle.is("Flat Colours") ? 0 : TEXTURED_RANGE);
    }

    private void handleKeys() {
        if (mc.screen != null) { held.clear(); return; }
        if (pressed(cornerKey)) markCorner();
        if (placement == null) return;
        if (pressed(layerUpKey)) stepLayer(1);
        if (pressed(layerDownKey)) stepLayer(-1);
        if (lockPlacement.get()) return;
        Direction f = mc.player.getDirection();
        Direction left = f.getCounterClockWise();
        if (pressed(nudgeForward)) nudge(f.getStepX(), 0, f.getStepZ());
        if (pressed(nudgeBack)) nudge(-f.getStepX(), 0, -f.getStepZ());
        if (pressed(nudgeLeft)) nudge(left.getStepX(), 0, left.getStepZ());
        if (pressed(nudgeRight)) nudge(-left.getStepX(), 0, -left.getStepZ());
        if (pressed(nudgeUp)) nudge(0, 1, 0);
        if (pressed(nudgeDown)) nudge(0, -1, 0);
        if (pressed(rotateKey)) rotate(true);
        if (pressed(mirrorKey)) setMirror((placement.mirror() + 1) % 3);
    }

    /** A key press, with key repeat while held. */
    private boolean pressed(KeySetting k) {
        if (k.get() == Keys.NONE) return false;
        if (!k.isDown()) { held.remove(k); return false; }
        int t = held.merge(k, 1, Integer::sum);
        return t == 1 || (t > KEY_REPEAT_DELAY && (t - KEY_REPEAT_DELAY) % KEY_REPEAT_EVERY == 0);
    }

    private void stepLayer(int d) {
        if (layers.is("All")) layers.set("Single");
        int max = placement == null ? 1023 : placement.sizeY() - 1;
        setLayer(Math.max(0, Math.min(max, layer.getInt() + d)));
        // Say which layer is showing: only it (Single) gets ghosts and printing, so the rest looks gone.
        Notifications.push("Schematics", "Layer " + layer.getInt() + " of 0-" + max + " (" + layers.get() + "). Set Layers to All to see the whole build.", true);
    }

    private void markCorner() {
        BlockPos b = lookedAtBlock();
        if (b == null) { Notifications.push("Schematics", "Look at a block to mark a corner", false); return; }
        if (!nextCornerIsSecond) corner1 = b; else corner2 = b;
        Notifications.push("Schematics", (nextCornerIsSecond ? "Corner 2" : "Corner 1")
                + (StreamerMode.hidesCoordinates() ? " set" : " at " + b.getX() + ", " + b.getY() + ", " + b.getZ()), true);
        nextCornerIsSecond = !nextCornerIsSecond;
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void onRender(RenderContext ctx) {
        Vec3 cam = ctx.cameraPos();
        if (placement != null) {
            BlockPos o = placement.origin();
            var r = verifierPass.last();
            if (r != null && verifierPass.placement() == placement && r.mesh().quads() > 0) {
                // A big mesh skips the per-frame back-to-front sort (one see-through colour per face reads the same).
                VertexConsumer vc = ctx.consumers().getBuffer(r.mesh().quads() > 30_000 ? EvadeRenderLayers.QUADS_DEPTH_UNSORTED : EvadeRenderLayers.QUADS_DEPTH);
                r.mesh().emit(vc, ctx.matrices().last(), (float) (o.getX() - cam.x), (float) (o.getY() - cam.y), (float) (o.getZ() - cam.z));
                ctx.flush();
            }
            if (r != null && verifierPass.placement() == placement && r.mesh().texturedCount() > 0) {
                // Missing blocks near you: their real model, see-through (a touch more solid than the flat ghosts so textures read).
                float a = (float) Math.min(0.85, Math.max(0.45, opacity.get() / 100.0 + 0.15));
                var type = net.evadeclient.schematic.GhostModels.type();
                net.evadeclient.schematic.GhostModels.draw(r.mesh(), placement.placedPalette(), ctx.consumers().getBuffer(type), ctx.matrices(),
                        (float) (o.getX() - cam.x), (float) (o.getY() - cam.y), (float) (o.getZ() - cam.z), a);
                ctx.endBatch(type);
            }
            if (showBox.get()) {
                int x1 = o.getX(), y1 = o.getY(), z1 = o.getZ();
                ctx.boxOutline(x1, y1, z1, x1 + placement.sizeX(), y1 + placement.sizeY(), z1 + placement.sizeZ(), 0xB029D3F0, 1.5f);
                if (!layers.is("All")) {
                    int ly = y1 + Math.min(layer.getInt(), placement.sizeY() - 1);
                    ctx.boxOutline(x1, ly, z1, x1 + placement.sizeX(), ly + 1, z1 + placement.sizeZ(), 0xC0FFD21F, 1.5f);
                }
            }
        }
        // Printer: blocks waiting for you to face another way get a yellow outline (the HUD says which way).
        if (wasPrinting) for (BlockPos w : printerCore.waitingFacing())
            ctx.boxOutline(w.getX(), w.getY(), w.getZ(), w.getX() + 1, w.getY() + 1, w.getZ() + 1, 0xE0FFD21F, 2f);
                if (showBox.get() && corner1 != null) {
            BlockPos a = corner1, b = corner2 != null ? corner2 : corner1;
            ctx.boxOutline(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()),
                    Math.max(a.getX(), b.getX()) + 1, Math.max(a.getY(), b.getY()) + 1, Math.max(a.getZ(), b.getZ()) + 1, 0xE0FFD21F, 2f);
        }
    }

    @Override
    public String getSuffix() { return placement == null ? null : placement.schematic.name; }

    // ------------------------------------------------------------------ saving a selection

    /**
     * Saves the marked area as {@code name}.litematic (or .nbt), from the blocks the client has. Returns the file
     * name written. Throws {@link CommandError} with the reason it can't.
     */
    public String saveSelection(String name, boolean nbt) {
        if (corner1 == null || corner2 == null) throw new CommandError("Mark two corners first (.schem pos1 / .schem pos2, or the Selection Corner Key).");
        ClientLevel w = mc.level;
        if (w == null) throw new CommandError("Join a world first.");
        int minX = Math.min(corner1.getX(), corner2.getX()), maxX = Math.max(corner1.getX(), corner2.getX());
        int minZ = Math.min(corner1.getZ(), corner2.getZ()), maxZ = Math.max(corner1.getZ(), corner2.getZ());
        for (int cx = minX >> 4; cx <= maxX >> 4; cx++)
            for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++)
                if (!SchematicVerifier.chunkLoaded(w, cx, cz)) throw new CommandError("Part of the area isn't loaded. Move closer so you can see all of it.");
        String clean = cleanName(name);
        if (clean == null) throw new CommandError("Use a plain name: letters, numbers, spaces, - and _.");
        String ext = nbt ? ".nbt" : ".litematic";
        Path dir = folder();
        Path file = dir.resolve(clean + ext);
        for (int i = 2; Files.exists(file) && i < 1000; i++) file = dir.resolve(clean + " (" + i + ")" + ext);
        Schematic s;
        try {
            s = SchematicIO.capture(w, clean, mc.getUser().getName(), corner1.getX(), corner1.getY(), corner1.getZ(),
                    corner2.getX(), corner2.getY(), corner2.getZ());
        } catch (SchematicIO.BadFile e) {
            throw new CommandError("Can't save that: " + e.getMessage() + ".");
        }
        try {
            if (nbt) SchematicIO.writeStructure(s, file); else SchematicIO.writeLitematic(s, file);
        } catch (IOException e) {
            throw new CommandError("Couldn't write the file: " + e.getMessage());
        }
        return file.getFileName().toString();
    }

    /** A safe file name (without extension), or null. */
    public static String cleanName(String raw) {
        if (raw == null) return null;
        String s = raw.strip();
        if (s.toLowerCase(Locale.ROOT).endsWith(".litematic")) s = s.substring(0, s.length() - 10);
        else if (s.toLowerCase(Locale.ROOT).endsWith(".nbt")) s = s.substring(0, s.length() - 4);
        if (s.isEmpty() || s.length() > 64 || s.startsWith(".")) return null;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!(Character.isLetterOrDigit(c) || c == ' ' || c == '-' || c == '_' || c == '(' || c == ')' || c == '.')) return null;
        }
        return s;
    }

    public void setCorner(int which, BlockPos p) {
        if (which == 1) corner1 = p; else corner2 = p;
    }

    // ------------------------------------------------------------------ paste (singleplayer only)

    private void pasteCommand() {
        if (placement == null) { Notifications.push("Schematics", "Load a schematic first", false); return; }
        if (blockedByServer()) { Notifications.push("Schematics", "Disabled by this server", false); return; }
        if (SingleplayerPaste.unavailableReason() != null && net.evadeclient.api.ApiPaste.allowed()) {
            net.evadeclient.api.ApiPaste.paste(placement, pasteAir.get(), msg -> {
                Notifications.push("Schematics", msg, msg.startsWith("Sending"));
                CommandManager.print("§7" + msg);
            });
            return;
        }
        if (SingleplayerPaste.unavailableReason() != null && net.minecraft.client.Minecraft.getInstance().getConnection() != null && !net.minecraft.client.Minecraft.getInstance().hasSingleplayerServer()
                && net.evadeclient.api.ApiPaste.askAgain()) {
            // On a server: ask it again whether you may paste (its Evade plugin answers); press Paste again after.
            Notifications.push("Schematics", "Asking the server if you can paste here... press Paste again in a moment.", true);
            return;
        }
        SingleplayerPaste.paste(placement, pasteAir.get(), msg -> {
            Notifications.push("Schematics", msg, !msg.startsWith("Paste needs") && !msg.contains("never on a server"));
            CommandManager.print("§7" + msg);
        });
    }

    // ------------------------------------------------------------------ per-world memory

    private String currentWorldKey() {
        String base;
        var server = mc.getSingleplayerServer();
        if (mc.isLocalServer() && server != null) base = "sp:" + server.getWorldData().getLevelName();
        else {
            var e = mc.getCurrentServer();
            base = "mp:" + (e == null ? "unknown" : e.ip.toLowerCase(Locale.ROOT));
        }
        return base + "|" + mc.level.dimension().identifier();
    }

    private static Path storeFile() { return FabricLoader.getInstance().getConfigDir().resolve("evade").resolve("schematics.json"); }

    private JsonObject store() {
        if (store == null) {
            try {
                Path f = storeFile();
                store = Files.isRegularFile(f) ? JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject() : new JsonObject();
            } catch (IOException | RuntimeException e) {
                store = new JsonObject();
                keepDamagedStore(e);
            }
            if (!store.has("last") || !store.get("last").isJsonObject()) store.add("last", new JsonObject());
            if (!store.has("placements") || !store.get("placements").isJsonObject()) store.add("placements", new JsonObject());
        }
        return store;
    }

    /** A placements file that can't be read is about to be replaced: keep a copy beside it. */
    private static void keepDamagedStore(Exception why) {
        Path f = storeFile();
        EvadeClient.LOG.warn("Couldn't read the schematic placements; keeping a copy as {}.corrupt", f.getFileName(), why);
        try {
            Files.copy(f, f.resolveSibling(f.getFileName() + ".corrupt"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            EvadeClient.LOG.warn("Couldn't keep a copy of it", e);
        }
    }

    private void rememberPlacement() {
        if (placement == null || mc.level == null) return;
        if (worldKey == null) worldKey = currentWorldKey();
        JsonObject p = new JsonObject();
        BlockPos o = placement.origin();
        p.addProperty("x", o.getX());
        p.addProperty("y", o.getY());
        p.addProperty("z", o.getZ());
        p.addProperty("rotation", placement.rotation());
        p.addProperty("mirror", placement.mirror());
        JsonObject placements = store().getAsJsonObject("placements");
        placements.remove(worldKey + "|" + placement.file); // back in as the newest, so the one in use is never dropped
        placements.add(worldKey + "|" + placement.file, p);
        // Keep the file small: drop the oldest entries past 200.
        while (placements.size() > 200) placements.remove(placements.keySet().iterator().next());
        store().getAsJsonObject("last").addProperty(worldKey, placement.file);
        storeDirty = true;
    }

    private Placement savedPlacement(Schematic s, String file) {
        if (mc.level == null) return null;
        if (worldKey == null) worldKey = currentWorldKey();
        try {
            var el = store().getAsJsonObject("placements").get(worldKey + "|" + file);
            if (el == null || !el.isJsonObject()) return null;
            JsonObject p = el.getAsJsonObject();
            Placement out = new Placement(s, file, new BlockPos(p.get("x").getAsInt(), p.get("y").getAsInt(), p.get("z").getAsInt()));
            out.setRotation(p.has("rotation") ? p.get("rotation").getAsInt() : 0);
            out.setMirror(p.has("mirror") ? p.get("mirror").getAsInt() : 0);
            return out;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** On joining a world (or turning on): bring back the schematic you had placed here. */
    private void restoreForWorld() {
        placement = null;
        loading = null; // a file still loading for the last world must not land in this one
        clearHistory();
        verifierPass.clear();
        materialsChanged();
        corner1 = corner2 = null;
        try {
            var el = store().getAsJsonObject("last").get(worldKey);
            if (el != null && el.isJsonPrimitive()) {
                String file = el.getAsString();
                if (resolve(file) != null && Files.isRegularFile(resolve(file))) load(file);
            }
        } catch (RuntimeException ignored) {}
    }

    private void flushStore() {
        if (!storeDirty || store == null) return;
        storeDirty = false;
        storeSavedAt = System.currentTimeMillis();
        try {
            Path f = storeFile();
            Files.createDirectories(f.getParent());
            Path tmp = f.resolveSibling("schematics.json.tmp");
            Files.writeString(tmp, store.toString(), StandardCharsets.UTF_8);
            Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException e) {
            EvadeClient.LOG.warn("Couldn't save schematic placements", e);
        }
    }

    // ------------------------------------------------------------------ commands

    @Override
    public List<String> commandAliases() { return List.of("schem", "schematic", "schematics"); }

    @Override
    public List<String> commandHelp() {
        return List.of("§d.schem§7 - schematics: list, load <file>, place [feet|look], at <x y z> (~ for yours), move <x y z>, rotate [0|90|180|270|left], mirror, back (where it was saved), layer <n|all|up|down>, verify, materials, pos1, pos2, save <name> [nbt], unload, folder, paste, undo, print [on|off|allow|disallow]");
    }

    @Override
    public void command(String[] a) {
        if (blockedByServer()) throw new CommandError("Schematics is disabled by this server.");
        String sub = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "info";
        if (!isEnabled() && !sub.equals("folder") && !sub.equals("list")) {
            setEnabled(true);
            if (!isEnabled()) throw new CommandError("Schematics couldn't be turned on.");
        }
        switch (sub) {
            case "info" -> {
                if (placement == null) { CommandManager.print("No schematic loaded. §d.schem list§7 shows your files."); return; }
                BlockPos o = placement.origin();
                CommandManager.print("§f" + placement.schematic.name + "§7 (" + placement.schematic.format + ") at " + spot(o)
                        + ", turned " + placement.rotation() * 90 + "°, mirror " + Placement.mirrorName(placement.mirror()));
            }
            case "list", "ls" -> {
                List<String> f = files();
                if (f.isEmpty()) CommandManager.print("No schematics yet. Put .litematic, .schem or .nbt files in §fschematics§7 (§d.schem folder§7).");
                else CommandManager.print("Schematics: §f" + String.join("§7, §f", f.subList(0, Math.min(20, f.size()))) + (f.size() > 20 ? "§7 and " + (f.size() - 20) + " more" : ""));
            }
            case "load", "open" -> {
                if (a.length < 3) throw new CommandError("Usage: .schem load <file>");
                String name = String.join(" ", java.util.Arrays.copyOfRange(a, 2, a.length));
                String match = files().stream().filter(f -> f.equalsIgnoreCase(name) || SchematicIO.baseName(f).equalsIgnoreCase(name)).findFirst().orElse(name);
                load(match);
            }
            case "unload", "clear" -> { unload(); CommandManager.print("Schematic unloaded."); }
            case "place", "here" -> {
                need();
                boolean look = a.length > 2 && a[2].toLowerCase(Locale.ROOT).startsWith("look");
                BlockPos p = look ? lookedAt() : mc.player.blockPosition();
                if (p == null) throw new CommandError("Look at a block first.");
                moveTo(p);
                CommandManager.print("Placed at " + spot(p) + ".");
            }
            case "at", "moveto", "goto", "setpos" -> {
                need();
                if (a.length < 5) throw new CommandError("Usage: .schem at <x> <y> <z> (where its lowest corner goes; ~ means yours, ~5 five past yours)");
                BlockPos p = parseTriple(a[2] + " " + a[3] + " " + a[4], mc.player.blockPosition());
                if (p == null) throw new CommandError("Usage: .schem at <x> <y> <z> (whole numbers, or ~ / ~5 from where you stand)");
                moveTo(p);
                CommandManager.print("Lowest corner at " + spot(p) + ".");
            }
            case "back", "putback", "saved" -> {
                need();
                if (!putBack()) throw new CommandError("This file doesn't say where it was saved (Evade's own saves and WorldEdit .schem files do).");
                BlockPos o = placement.origin();
                CommandManager.print("Back where it was saved: " + spot(o) + ".");
            }
            case "move", "nudge" -> {
                need();
                if (a.length < 5) throw new CommandError("Usage: .schem move <x> <y> <z> (blocks to move by)");
                try { nudge(Integer.parseInt(a[2]), Integer.parseInt(a[3]), Integer.parseInt(a[4])); }
                catch (NumberFormatException e) { throw new CommandError("Usage: .schem move <x> <y> <z> (whole numbers)"); }
                BlockPos o = placement.origin();
                CommandManager.print("Moved to " + spot(o) + ".");
            }
            case "rotate", "turn" -> {
                need();
                String dir = a.length > 2 ? a[2].toLowerCase(Locale.ROOT).replace("°", "") : "";
                switch (dir) {
                    case "0", "360" -> setRotation(0);
                    case "90" -> setRotation(1);
                    case "180" -> setRotation(2);
                    case "270", "-90" -> setRotation(3);
                    default -> {
                        boolean ccw = dir.equals("ccw") || dir.equals("left") || dir.startsWith("counter") || dir.startsWith("anti");
                        rotate(!ccw);
                    }
                }
                CommandManager.print("Turned to " + placement.rotation() * 90 + "°.");
            }
            case "mirror", "flip" -> {
                need();
                String m = a.length > 2 ? a[2].toLowerCase(Locale.ROOT) : "";
                int v = switch (m) {
                    case "none", "off" -> Placement.MIRROR_NONE;
                    case "x", "front-back", "frontback" -> Placement.MIRROR_X;
                    case "z", "left-right", "leftright" -> Placement.MIRROR_Z;
                    default -> (placement.mirror() + 1) % 3;
                };
                setMirror(v);
                CommandManager.print("Mirror: " + Placement.mirrorName(placement.mirror()) + ".");
            }
            case "layer", "layers" -> {
                need();
                String m = a.length > 2 ? a[2].toLowerCase(Locale.ROOT) : "";
                switch (m) {
                    case "all", "off" -> layers.set("All");
                    case "up", "+" -> stepLayer(1);
                    case "down", "-" -> stepLayer(-1);
                    case "single", "below", "above" -> layers.set(Character.toUpperCase(m.charAt(0)) + m.substring(1));
                    default -> {
                        try { setLayer(Integer.parseInt(m)); if (layers.is("All")) layers.set("Single"); }
                        catch (NumberFormatException e) { throw new CommandError("Usage: .schem layer <number|all|up|down|single|below|above>"); }
                    }
                }
                CommandManager.print("Layers: " + layers.get() + (layers.is("All") ? "" : " " + layer.getInt()) + ".");
            }
            case "verify", "check" -> {
                need();
                if (!verifier.get()) verifier.set(true);
                var r = verifyNow();
                if (r == null) return;
                CommandManager.print(String.format(Locale.ROOT, "§aCorrect %d§7, §9missing %d§7, §cwrong %d§7, §6wrong state %d§7, §dextra %d§7%s",
                        r.count(SchematicVerifier.CORRECT), r.count(SchematicVerifier.MISSING), r.count(SchematicVerifier.WRONG),
                        r.count(SchematicVerifier.WRONG_STATE), r.count(SchematicVerifier.EXTRA),
                        r.count(SchematicVerifier.UNLOADED) > 0 ? ", not loaded " + r.count(SchematicVerifier.UNLOADED) : ""));
            }
            case "materials", "mats", "list-materials" -> {
                need();
                mc.schedule(() -> net.evadeclient.gui.MaterialListScreen.open(null));
            }
            case "pos1", "pos2", "corner1", "corner2" -> {
                int which = sub.endsWith("1") ? 1 : 2;
                boolean look = a.length > 2 && a[2].toLowerCase(Locale.ROOT).startsWith("look");
                BlockPos p = look ? lookedAtBlock() : mc.player.blockPosition();
                if (p == null) throw new CommandError("Look at a block first.");
                setCorner(which, p);
                CommandManager.print("Corner " + which + " at " + spot(p) + ".");
            }
            case "save" -> {
                if (a.length < 3) throw new CommandError("Usage: .schem save <name> [nbt]");
                boolean nbt = a[a.length - 1].equalsIgnoreCase("nbt");
                int end = nbt ? a.length - 1 : a.length;
                if (end <= 2) throw new CommandError("Usage: .schem save <name> [nbt]");
                String name = String.join(" ", java.util.Arrays.copyOfRange(a, 2, end));
                String file = saveSelection(name, nbt);
                CommandManager.print("Saved §f" + file + "§7 in the schematics folder.");
            }
            case "folder" -> openFolder();
            case "paste" -> pasteCommand();
            case "undo" -> {
                if (SingleplayerPaste.unavailableReason() != null && net.evadeclient.api.ApiPaste.allowed())
                    net.evadeclient.api.ApiPaste.undo(msg -> CommandManager.print("§7" + msg));
                else SingleplayerPaste.undo(msg -> CommandManager.print("§7" + msg));
            }
            case "print", "printer" -> {
                String m = a.length > 2 ? a[2].toLowerCase(Locale.ROOT) : "";
                switch (m) {
                    case "allow" -> {
                        if (mc.hasSingleplayerServer()) { CommandManager.print("Your own world: the printer is always allowed."); return; }
                        String host = serverHost();
                        if (host == null) throw new CommandError("Join a server first.");
                        if (printerBannedHost(host)) throw new CommandError("Printers are banned on this server.");
                        setPrinterAllowedHere(true);
                        CommandManager.print("Printer allowed on this server. Only use it where the rules allow printers.");
                    }
                    case "disallow", "deny" -> { setPrinterAllowedHere(false); printing = false; CommandManager.print("Printer off for this server."); }
                    case "on", "start" -> {
                        need();
                        String why = printerBlockReason();
                        if (why != null) throw new CommandError(why + ".");
                        setPrinting(true);
                        CommandManager.print("Printing " + placement.schematic.name + ".");
                    }
                    case "off", "stop" -> { printing = false; CommandManager.print("Printer stopped."); }
                    default -> {
                        String st = printerStatus();
                        CommandManager.print(st == null ? "Printer is off (turn on the Printer setting, or .schem print on)." : st + " §7(" + printerCore.placedTotal() + " placed this session)");
                    }
                }
            }
            default -> throw new CommandError("Unknown: .schem " + sub + ". Try .help for the list.");
        }
    }

    /** Coordinates for a chat line; Streamer Mode hides them. */
    private static String spot(BlockPos p) {
        return StreamerMode.hidesCoordinates() ? "(hidden by Streamer Mode)" : p.getX() + ", " + p.getY() + ", " + p.getZ();
    }

    private void need() {
        if (mc.player == null || mc.level == null) throw new CommandError("Join a world first.");
        if (placement == null) throw new CommandError(loading != null ? "Still loading the schematic…" : "Load a schematic first (.schem list, .schem load <file>).");
    }
}
