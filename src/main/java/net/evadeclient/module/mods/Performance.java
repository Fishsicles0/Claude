package net.evadeclient.module.mods;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.evadeclient.EvadeClient;
import net.evadeclient.mixin.ParticleManagerAccessor;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.module.visuals.Particles;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ModeSetting;
import net.evadeclient.setting.StringSetting;
import net.evadeclient.util.Notifications;
import net.evadeclient.setting.NumberSetting;
import net.evadeclient.setting.StatusSetting;
import net.evadeclient.util.Benchmark;
import net.evadeclient.util.BenchmarkAll;
import net.evadeclient.util.BenchmarkScene;
import net.evadeclient.util.GpuInfo;
import net.evadeclient.util.HudCache;
import net.evadeclient.util.PowerState;
import net.evadeclient.util.SodiumBridge;
import net.evadeclient.util.TextureWarmup;
import net.evadeclient.util.Upscaler;
import net.evadeclient.util.Borderless;
import net.evadeclient.util.FrameStats;
import net.evadeclient.util.RenderScale;
import net.evadeclient.util.ShaderSwitch;
import net.evadeclient.replay.ReplayRender;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.TextureFilteringMethod;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleGroup;
import net.minecraft.client.particle.TerrainParticle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;

/**
 * Evade's built-in FPS boost. Everything here is client-side and only changes what your computer draws:
 * far entities and block entities are skipped, dropped item stacks render one item, particles are thinned and
 * capped, the game idles at a low frame rate when tabbed out or minimised, and a lighter-settings preset can be
 * applied in one click. Adaptive Quality can tighten the particle and distance limits for you while the frame rate
 * is under a target, and hand them back once it recovers.
 *
 * Nothing that tells you something is ever removed: map art, holograms, name tags, bosses and glowing entities
 * stay at any distance the game draws them, your own projectiles and fishing bobber are never culled, beacon beams
 * are never culled, and fishing bites, splashes, lava drips and fireworks are never thinned. Adaptive Quality only
 * ever changes the values in effect, never your settings, and never goes below its own floors.
 */
public class Performance extends Module {
    public final BooleanSetting entityCulling = add(new BooleanSetting("Entity Culling", true)
            .describe("Skips drawing mobs and other entities farther away than Entity Distance. Bosses, holograms, map art, glowing and name-tagged entities always show."));
    public final NumberSetting entityDistance = add(new NumberSetting("Entity Distance", 64, 16, 160, 8)
            .describe("How far away entities are still drawn while Entity Culling is on, in blocks."));
    public final NumberSetting itemDistance = add(new NumberSetting("Item Distance", 32, 8, 128, 8)
            .describe("Dropped items farther away than this aren’t drawn."));
    public final NumberSetting decorationDistance = add(new NumberSetting("Decoration Distance", 48, 8, 128, 8)
            .describe("Item frames, paintings, armor stands and display blocks farther away than this aren’t drawn. Map art, holograms and named stands always are."));
    public final BooleanSetting cullProjectiles = add(new BooleanSetting("Cull Projectiles & XP", false)
            .describe("Also skip far arrows, tridents, thrown items and experience orbs. Your own are always drawn. Off: the game decides, as usual."));
    public final NumberSetting projectileDistance = add(new NumberSetting("Projectile & XP Distance", 48, 16, 160, 8)
            .describe("How far projectiles and experience orbs are drawn while Cull Projectiles & XP is on."));
    public final BooleanSetting alwaysPlayers = add(new BooleanSetting("Always Show Players", true)
            .describe("Other players are drawn as far as the game normally draws them, whatever Entity Distance says."));
    public final NumberSetting farMobDetail = add(new NumberSetting("Far Mob Details", 40, 0, 96, 8)
            .describe("Beyond this many blocks, mobs and armor stands are drawn without their small extras: armor, held items, worn heads, elytra and stuck arrows. At that distance they are a few pixels wide; in crowds and lobbies it saves a lot of drawing. Players always keep theirs. 0 = off."));
    public final NumberSetting signTextDistance = add(new NumberSetting("Sign Text Distance", 24, 0, 64, 4)
            .describe("Signs farther than this many blocks are drawn without their text, which is too small to read there anyway. Lobbies and shops full of signs draw much faster. 0 = always draw it."));
    public final BooleanSetting blockEntityCulling = add(new BooleanSetting("Block Entity Culling", true)
            .describe("Skips drawing chests, signs, banners, beds and similar blocks farther away than Block Entity Distance."));
    public final NumberSetting blockEntityDistance = add(new NumberSetting("Block Entity Distance", 40, 16, 64, 4)
            .describe("How far away chests, signs and other block entities are still drawn, in blocks. Never past the game’s own 64."));
    public final StatusSetting culledNow = add(new StatusSetting("Culled Right Now", this::culledNowText, "last frame")
            .describe("How many entities and block entities were skipped in the last frame."));
    public final BooleanSetting singleItems = add(new BooleanSetting("Render One Item Per Stack", true)
            .describe("A dropped stack of items is drawn as a single item instead of a small pile."));
    public final NumberSetting particlePercent = add(new NumberSetting("Particles Kept %", 60, 10, 100, 10)
            .describe("Share of particles still drawn; the rest are skipped. Lower helps FPS where there are lots of them."));
    // Effects: the particles and extras that cost frames without telling you anything.
    public final NumberSetting particleDistance = add(new NumberSetting("Particle Distance", 32, 8, 96, 4)
            .describe("Particles farther away than this are skipped. Fishing bites, splashes, explosions and fireworks always show."));
    public final NumberSetting maxParticles = add(new NumberSetting("Max Particles", 4000, 500, 16000, 500)
            .describe("A hard limit on live particles: past it new ones are skipped until some fade. Fishing bites, splashes and fireworks always show."));
    public final BooleanSetting ambientParticles = add(new BooleanSetting("Hide Ambient Particles", true)
            .describe("Hides decorative particles that tell you nothing: campfire smoke, ash, spores, falling leaves, water drips and fireflies."));
    /** Off by default: dripping lava is how you spot lava above you. */
    public final BooleanSetting lavaDrips = add(new BooleanSetting("Hide Lava Drips", false)
            .describe("Also hides lava dripping through ceilings. Off by default, because drips warn you there is lava above."));
    public final BooleanSetting lessDust = add(new BooleanSetting("Less Block Break Dust", true)
            .describe("Draws only a quarter of the dust that flies off a block while you break it."));
    public final BooleanSetting rainSplashes = add(new BooleanSetting("Hide Rain Splashes", true)
            .describe("Hides the small splashes raindrops make on the ground."));
    public final BooleanSetting mobFire = add(new BooleanSetting("Hide Fire On Mobs", true)
            .describe("Burning mobs skip their fire layer. Players on fire still show it."));
    public final BooleanSetting weather = add(new BooleanSetting("Hide Rain & Snow", false)
            .describe("Stops drawing falling rain and snow. The weather itself and its sounds are unchanged."));
    /** On top of the game's "Reduce FPS when": applies only with "AFK" there (with "Minimized" the game keeps full speed). */
    public final BooleanSetting unfocusedCap = add(new BooleanSetting("Low FPS When Tabbed Out", true)
            .describe("Lowers the frame rate while another window has focus, so your PC runs cooler. Only while the game’s \"Reduce FPS when\" is AFK (its default)."));
    public final NumberSetting unfocusedFps = add(new NumberSetting("Tabbed Out FPS", 30, 5, 60, 5)
            .describe("Frame rate used while Low FPS When Tabbed Out is on and the game isn’t the focused window."));
    /** Only ever lowers the game's own 10 FPS while minimised; in a world it stays at {@link #MIN_WORLD_FPS} or more. */
    public final NumberSetting minimisedFps = add(new NumberSetting("Minimised FPS", 1, 1, 10, 1)
            .describe("Frame rate while the game is minimised (the game’s own is 10). Used as set outside a world (title screen, server list); in a world it never goes below 4, so the game keeps all 20 ticks a second."));
    public final NumberSetting backgroundVolume = add(new NumberSetting("Volume When Tabbed Out %", 100, 0, 100, 10)
            .describe("Turns every sound down while the game isn’t the focused window. Your volume settings are never changed."));
    /** On top of the game's "Reduce FPS when": applies only with "AFK" there, and only ever lowers the game's own cap. */
    public final BooleanSetting afkCap = add(new BooleanSetting("Low FPS When AFK", true)
            .describe("Lowers the frame rate after a while with no mouse or keyboard input; any input brings full speed back. Only while the game’s \"Reduce FPS when\" is AFK."));
    public final NumberSetting afkSeconds = add(new NumberSetting("AFK After (s)", 60, 15, 600, 15)
            .describe("Seconds without any input before Low FPS When AFK kicks in."));
    public final NumberSetting afkFps = add(new NumberSetting("AFK FPS", 15, 5, 60, 5)
            .describe("Frame rate used while you are AFK. Only ever lowers the game’s own cap."));
    public final BooleanSetting adaptive = add(new BooleanSetting("Adaptive Quality", false)
            .describe("While the frame rate is under Target FPS, thin particles first, then draw entities and block entities less far. Everything comes back once it recovers."));
    public final NumberSetting targetFps = add(new NumberSetting("Target FPS", 90, 30, 240, 10)
            .describe("The frame rate Adaptive Quality aims for. Never above your Max Framerate or, with VSync, your monitor’s refresh rate."));
    public final ModeSetting adaptSpeed = add(new ModeSetting("Adapt Speed", "Normal", "Slow", "Normal", "Fast")
            .describe("How quickly Adaptive Quality reacts to the frame rate."));
    public final StatusSetting adaptiveNow = add(new StatusSetting("Adaptive Now", this::adaptiveNowText, "live")
            .describe("How much lighter Adaptive Quality is running right now to hold Target FPS."));
    /** One-click presets that set the options below. Changing any of them afterwards is fine: the preset only applies when picked. */
    public final ModeSetting fpsMode = add(new ModeSetting("FPS Mode", "Balanced", "Max FPS", "Balanced", "Quality", "Custom")
            .describe("Max FPS: the highest frame rate, render distance up to 8. Balanced: big gains while it still looks good, render distance up to 12. Quality: unlocks the frame rate, keeps your visuals and sharpens distant textures. Custom: set everything yourself."));
    public final StatusSetting benchmarkAll = add((StatusSetting) new StatusSetting("Benchmark Every FPS Mode", BenchmarkAll::status,
            "click: run").onClick(() -> {
                if (BenchmarkAll.running()) BenchmarkAll.cancel();
                else BenchmarkAll.start(BenchmarkAll.DEFAULT_SECONDS);
            })
            .describe("Measures Max FPS, Balanced and Quality on this PC (about 45 seconds, in a world) and recommends the best-looking one that keeps up with your monitor. Your FPS Mode is put back afterwards. Also: .bench all"));
    public final StatusSetting fpsDoctor = add((StatusSetting) new StatusSetting("FPS Doctor", net.evadeclient.util.FpsDoctor::status,
            "click: open").onClick(() -> mc.setScreen(new net.evadeclient.gui.FpsDoctorScreen(mc.screen)))
            .describe("Lists what costs you frames, each with a Fix button: shaders, render distance, clouds, and (Check my mods) your visual mods timed one by one on this PC. Every fix can be undone in Profiles > History."));
    public final BooleanSetting warnOnDrop = add(new BooleanSetting("Warn On FPS Drop", true)
            .describe("Once in a while at most: says when your FPS stays well under what it was earlier in the same world, and names a setting you changed just before, if any. FPS Doctor can undo it."));
    /** The preset last applied (so a saved config isn't re-applied over your own changes on every start). */
    private final StringSetting appliedMode = add(new StringSetting("Applied FPS Mode", "", "").hidden());
    public final BooleanSetting unlockFps = add(new BooleanSetting("Unlock FPS", true)
            .describe("Turns VSync off and removes the frame rate cap, so the game runs as fast as your PC allows. Turn off to put your own VSync and Max Framerate back."));
    public final NumberSetting renderCap = add(new NumberSetting("Render Distance Cap", 12, 0, 32, 1)
            .describe("Lowers your render distance to this while Performance is on (0 = leave it alone). Far chunks cost the most frames, especially on laptop graphics."));
    /** Render Scale: the 3D world is drawn at this share of the window's resolution and scaled up (see {@link RenderScale}). */
    public final NumberSetting renderScale = add(new NumberSetting("Render Scale %", 100, 40, 100, 5)
            .describe("Draws the 3D world at this share of your screen’s resolution and scales it up, while the HUD, chat, menus and text stay sharp at full resolution. The biggest FPS win on laptop graphics: 70% draws half the pixels. 100 = off. Paused automatically while a shader pack is on, since shaders draw at their own resolution."));
    public final ModeSetting upscale = add(new ModeSetting("Upscale", Upscaler.Mode.EVADE.label, Upscaler.LABELS)
            .describe("How the smaller world image is scaled up. Evade (best): Evade’s own edge-aware upscaler, which keeps edges clean and detail crisp, so 50 to 80% looks close to full resolution. Smooth: filtered, soft edges. Sharp: blocky, pixel-exact."));
    public final BooleanSetting sharpen = add(new BooleanSetting("Sharpen", true)
            .describe("A light sharpening pass on the scaled-up world that wins back detail without halos. Costs next to nothing. Only used below 100%."));
    /**
     * Dynamic Resolution: Render Scale % becomes the lowest the world is drawn at, not a fixed size. The world is drawn
     * at full resolution while the game keeps up with the monitor, and only steps down (5% at a time, to the Render
     * Scale floor) while it falls under the refresh rate; it steps back up once there is room. See {@link #nextDynamicScale}.
     */
    public final BooleanSetting dynamicResolution = add(new BooleanSetting("Dynamic Resolution", true)
            .describe("Full resolution whenever your PC keeps up with your monitor; only when the frame rate drops under its refresh rate does the world step down, never below Render Scale %. Sharp when it can be, smooth when it has to be. Off: always Render Scale %."));
    /** Set once a config from before Dynamic Resolution has been given its value (Max FPS players keep a fixed scale). */
    private final BooleanSetting dynamicMigrated = add(new BooleanSetting("Dynamic Resolution Migrated", false).hidden());
    public final StatusSetting renderScaleNow = add(new StatusSetting("Render Scale Now", this::renderScaleText, "live")
            .describe("The resolution the world is being drawn at right now, or why Render Scale is paused."));
    /** Why Render Scale is paused right now (null = it isn't). */
    private String renderScalePaused;
    /** Iris shader packs the launcher adds. "Leave Alone" never touches Iris; any other choice applies once when picked. */
    public final ModeSetting shaders = add(new ModeSetting("Shaders", "Leave Alone", "Leave Alone", "Off", "Evade Shaders", "Photon", "Complementary")
            .describe("Switch shaders without opening Iris. Evade Shaders is Evade’s own pack, free and fast on laptops (pick Potato to Ultra in its settings); Photon looks the best; Complementary is lighter. Shaders cost a lot of FPS, so they’re best left Off for the highest frame rates."));
    public final StatusSetting shadersNow = add((StatusSetting) new StatusSetting("Shaders Now", net.evadeclient.util.ShaderSwitch::status, "click: pick a pack")
            .onClick(() -> mc.setScreen(new net.evadeclient.gui.ShaderPackScreen(mc.screen)))
            .describe("Click to pick any shader pack in your shaderpacks folder, turn shaders off, or get more packs from Modrinth."));
    /** Evade PvP Essentials, the optional resource pack in the jar. Clicking switches it (and reloads resources). */
    public final StatusSetting pvpPack = add((StatusSetting) new StatusSetting("PvP Essentials Pack", net.evadeclient.util.PvpPack::status, "click: switch")
            .onClick(() -> net.evadeclient.util.Notifications.push("PvP Essentials", net.evadeclient.util.PvpPack.set(!net.evadeclient.util.PvpPack.isOn()), true))
            .describe("Evade’s free PvP texture pack, off until you want it: smaller swords, tools, blocks, pearls, potions and shields in your hand, no fire on your screen, no crit, sharpness, sweep, explosion or totem particles, and no clouds or vignette for more FPS. Keeps your own 16x textures. Also in Resource Packs."));
    private String shadersApplied = "Leave Alone";
    public final BooleanSetting lighterOptions = add(new BooleanSetting("Lighter Video Settings", true)
            .describe("Clouds and entity shadows off, fewer particles, a smaller rain and snow area, shorter cloud distance and Improved Transparency off. Your own values come back when you turn this off."));
    public final BooleanSetting lowEnd = add(new BooleanSetting("Low-End PC Mode", false)
            .describe("Also solid leaves, no smooth lighting, no chunk fade-in, no biome blending, no vignette, plain texture filtering and the smallest rain and snow area. Your own values come back when you turn this off."));
    public final BooleanSetting sharperTextures = add(new BooleanSetting("Sharper Distant Textures", false)
            .describe("Turns on anisotropic texture filtering when yours is off, so floors and walls stay crisp at a distance. Costs very little on most graphics cards. Ignored while Low-End PC Mode is on."));
    public final BooleanSetting borderless = add(new BooleanSetting("Borderless Fullscreen", false)
            .describe("Fills the screen with a frameless window instead of the game’s own fullscreen: instant Alt-Tab and no flicker on a second monitor. While F11 fullscreen is on, that one is used."));
    public final StatusSetting addons = add((StatusSetting) new StatusSetting("FPS Mods Installed", Performance::installedAddons,
            "click: get more").onClick(net.evadeclient.gui.ModBrowserScreen::openOptimization)
            .describe("How many of the performance mods the Evade installer adds are loaded right now. Click to find them in the Mod Browser."));
    public final BooleanSetting tuneSodium = add(new BooleanSetting("Tune Sodium Too", true)
            .describe("FPS Mode also sets Sodium and Sodium Extra when they’re installed: Max FPS turns off water, lava, fire and portal animations and the stars, and defers chunk updates; Max FPS and Balanced size Sodium’s chunk build threads to your processor. Your own Sodium settings come back when you turn this off."));
    public final StatusSetting sodiumNow = add(new StatusSetting("Also Changed In Sodium", SodiumBridge::status, "live")
            .describe("What Tune Sodium Too changed in Sodium right now, or why it couldn’t."));
    // HUD cache: Evade's widgets are drawn once and repeated until something changes (see HudCache).
    public final ModeSetting hudRefresh = add(new ModeSetting("HUD Refresh", "Auto", "Auto", "Every Frame", "60 Hz", "30 Hz")
            .describe("How often Evade’s HUD widgets are redrawn. Between redraws the last drawing is reused, and a widget whose text changes is redrawn at once. Auto: 60 times a second above 90 FPS, 30 times a second from 60 to 90 FPS, every frame below that. Moving widgets (minimap, graphs, keystrokes while a key lights up) are drawn every frame."));
    public final StatusSetting hudCacheNow = add(new StatusSetting("HUD Cache Now", HudCache::status, "live")
            .describe("How often Evade’s HUD is actually being redrawn right now."));
    // Battery and frame pacing.
    public final ModeSetting batteryCap = add(new ModeSetting("Battery FPS Cap", "60", "Off", "60", "90")
            .describe("While your laptop runs on battery, the frame rate is held at this, for a longer battery life and a cooler laptop. Plugged in, nothing changes."));
    public final StatusSetting powerNow = add(new StatusSetting("Power Now", this::powerText, "live")
            .describe("Whether your laptop is on battery or plugged in, and any Battery FPS Cap in effect."));
    public final BooleanSetting smoothPacing = add(new BooleanSetting("Smooth Pacing", false)
            .describe("Caps the frame rate 3 below your monitor’s refresh rate and spaces frames evenly, for steadier motion without VSync’s input delay. Only used while VSync is off."));
    public final BooleanSetting instantSwing = add(new BooleanSetting("Instant Swing", true)
            .describe("Your arm moves the moment you click or throw, instead of up to a tenth of a second later. Only what you see: hits and pearls still go out exactly when the game sends them."));
    //#if MC26
    //#else
    public final BooleanSetting lowLatency = add(new BooleanSetting("Low Latency", false)
            .describe("Stops finished frames from queueing up at the graphics card, so what you see is closer to what your mouse is doing now. Helps when your graphics card is the slow part, and can cost a few FPS there."));
    //#endif
    /** The graphics the laptop profile last looked at (so it's applied once per GPU, not on every start). */
    public final StringSetting tunedGpu = add(new StringSetting("Tuned For Graphics", "", "").hidden());
    public final StatusSetting graphicsNow = add(new StatusSetting("Graphics", Performance::graphicsText, "detected")
            .describe("The graphics chip the game is running on, as Evade detected it."));
    public final StatusSetting benchScene = add((StatusSetting) new StatusSetting("Benchmark Scene", BenchmarkScene::status, "click: run")
            .onClick(BenchmarkScene::clickFromMenu)
            .describe("A repeatable test: a new world with a fixed seed and a 60 second camera flight, then a result card with your average FPS, 1% and 0.1% lows and a code to share. The world is deleted afterwards. Also: .bench scene"));

    private static final String[][] ADDONS = {
            {"sodium", "Sodium"}, {"lithium", "Lithium"}, {"ferritecore", "FerriteCore"},
            {"immediatelyfast", "ImmediatelyFast"}, {"entityculling", "EntityCulling"}, {"moreculling", "MoreCulling"},
            {"krypton", "Krypton"}, {"badoptimizations", "BadOptimizations"},
            {"sodium-extra", "Sodium Extra"}, {"fastipping", "Fast IP Ping"}, {"fastquit", "FastQuit"}};

    private static boolean loggedAddons;

    /** Which of the installer's performance mods are loaded (they stack with this module). */
    public static String installedAddons() {
        var loader = FabricLoader.getInstance();
        List<String> on = new ArrayList<>();
        for (String[] a : ADDONS) if (loader.isModLoaded(a[0])) on.add(a[1]);
        if (!loggedAddons) {
            loggedAddons = true;
            EvadeClient.LOG.info("Performance mods loaded: {} of {} ({})", on.size(), ADDONS.length, String.join(", ", on));
        }
        if (on.isEmpty()) return "None (click: Mod Browser, or use the installer)";
        return on.size() == ADDONS.length ? "All " + ADDONS.length : on.size() + " of " + ADDONS.length;
    }

    /** Entities skipped since the last read (for the HUD/tests). */
    private int culled;

    public Performance() {
        super("Performance", "Built-in FPS boost: culling, lighter rendering and an idle frame cap.", Category.MODS);
        setEnabled(true);
        // Video settings Evade changed are always handed back: on start (after a crash or a killed game) and on quit.
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
            recoverVideoOptions();
            TextureWarmup.start(client);
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> { restoreVideoOptions(); SodiumBridge.restore(); });
        // Volume When Tabbed Out also applies on the title screen and in menus, where onTick doesn't run.
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            tickBackgroundAudio();
            tickRenderScale();
            followSodium();
            TextureWarmup.tick(client);
            BenchmarkScene.tick(client);
            HudCache.configure(isEnabled() ? hudRefresh.get() : "Every Frame");
            Borderless.follow(isEnabled() && borderless.get());
        });
    }

    /** Particles drawn with one shared camera-facing rotation instead of a new one each (ParticleQuatMixin; tests). */
    public static long particleRotationsReused;
    /** Item states that started with the shared empty first layer instead of a new one (ItemLayerLazyMixin; tests). */
    public static long itemLayersSkipped;
    /** Model part loops that reused their iterator (ModelPartLoopMixin; tests). */
    public static long modelLoopsReused;
    /** Ambient block-effect lookups answered from this tick's per-biome answers (AmbientParticleCacheMixin; tests). */
    public static long ambientLookupsReused;
    /** Frames that left out the empty full-screen pass for glowing entities (EntityOutlineSkipMixin; tests). */
    public static long outlinePassesSkipped;
    /** Off: the game's own outline pass runs every frame (tests compare the two). */
    public static boolean skipEmptyOutlines = true;
    /** Menu/HUD letters placed with one reused matrix instead of a new one each (GlyphMatrixMixin; tests). */
    public static long glyphMatricesReused;

    public static Performance active() {
        // Asked per entity, block entity, particle and layer every frame: a plain field read, not a map lookup
        // (the lookup was ~3% of the render thread in a 300-mob crowd).
        Performance p = instance;
        if (p == null) {
            if (EvadeClient.modules == null) return null;
            p = instance = EvadeClient.modules.get(Performance.class);
        }
        return p != null && p.isEnabled() ? p : null;
    }

    /** The one Performance module (set on first use; modules are created once per game). */
    private static Performance instance;

    public int takeCulled() { int c = culled; culled = 0; return c; }

    // ---- Adaptive Quality
    //
    // "pressure" runs from 0 (your settings exactly) to 1 (every limit at its floor). The first half thins particles
    // (Particles Kept %, Particle Distance), the second half pulls in entity and block entity distances. Only the
    // eff*() values below change; the settings themselves are never written.

    private static final double FLOOR_PARTICLE_PERCENT = 25, FLOOR_PARTICLE_DISTANCE = 16;
    private static final double FLOOR_ENTITY = 32, FLOOR_BLOCK_ENTITY = 24, FLOOR_ITEM = 16, FLOOR_DECORATION = 24, FLOOR_PROJECTILE = 24;
    /** Fresh in-game frames needed after a pause (screen, focus, minimised, idle cap) before measuring again. */
    private static final int ADAPT_WARMUP_TICKS = 30;

    private double pressure;
    private int adaptWarmup = ADAPT_WARMUP_TICKS, adaptCooldown;
    /** Set every frame by the inactivity limiter: the frame rate is being held down on purpose (AFK, tabbed out). */
    private boolean idleCapped;

    /** Called by the inactivity limiter each frame: whether an idle cap is holding the frame rate down. */
    public void noteIdleCap(boolean capped) { idleCapped = capped; }

    /** Adaptive pressure, 0 (your settings) to 1 (every limit at its floor). For tests and the status line. */
    public double adaptivePressure() { return pressure; }

    /** Test hook: set the pressure directly (the next tick moves it again, or resets it with Adaptive Quality off). */
    public void setAdaptivePressureForTest(double p) { pressure = Math.max(0, Math.min(1, p)); }

    /** Test hook: live particles counted at the last tick (what Max Particles starts each tick from). */
    public int liveParticlesForTest() { return liveParticles; }

    private double particleTighten() { return Math.min(1, pressure * 2); }

    private double distanceTighten() { return Math.max(0, pressure * 2 - 1); }

    /** {@code user} moved toward {@code floor} by {@code t}; never below the floor, never above your own value. */
    private static double tighten(double user, double floor, double t) {
        if (t <= 0 || user <= floor) return user;
        return user + (floor - user) * Math.min(1, t);
    }

    public double effParticlePercent() { return tighten(particlePercent.get(), FLOOR_PARTICLE_PERCENT, particleTighten()); }
    public double effParticleDistance() { return tighten(particleDistance.get(), FLOOR_PARTICLE_DISTANCE, particleTighten()); }
    public double effEntityDist() { return tighten(entityDistance.get(), FLOOR_ENTITY, distanceTighten()); }
    public double effBlockEntityDist() { return tighten(blockEntityDistance.get(), FLOOR_BLOCK_ENTITY, distanceTighten()); }
    public double effItemDist() { return tighten(itemDistance.get(), FLOOR_ITEM, distanceTighten()); }
    public double effDecorationDist() { return tighten(decorationDistance.get(), FLOOR_DECORATION, distanceTighten()); }
    public double effProjectileDist() { return tighten(projectileDistance.get(), FLOOR_PROJECTILE, distanceTighten()); }

    /**
     * Once per tick in a world: compare the last second's frame rate with the target and move the pressure. Paused
     * (and the measurement restarted) while a screen is open, the window is unfocused or minimised, or an idle cap
     * holds the frame rate down: those frames say nothing about how the game runs while you play.
     */
    private void adapt() {
        if (!adaptive.get()) {
            pressure = 0;
            adaptWarmup = ADAPT_WARMUP_TICKS;
            return;
        }
        boolean paused = mc.level == null || mc.screen != null || mc.getOverlay() != null
                || !mc.isWindowActive() || mc.getWindow().isIconified() || idleCapped;
        if (paused) {
            adaptWarmup = ADAPT_WARMUP_TICKS;
            return;
        }
        if (adaptWarmup > 0) {
            adaptWarmup--;
            return;
        }
        if (--adaptCooldown > 0) return;
        double step;
        switch (adaptSpeed.get()) {
            case "Slow" -> { adaptCooldown = 40; step = 0.04; }
            case "Fast" -> { adaptCooldown = 10; step = 0.06; }
            default -> { adaptCooldown = 20; step = 0.05; }
        }
        float[] window = FrameStats.framesWithin(1000);
        if (window[0] < 2 || window[1] < 500) return; // not enough frames yet (2 over half a second: 3 FPS needs help most)
        double fps = 1000.0 * window[0] / window[1];

        // The frame rate can't go past your Max Framerate (or the monitor with VSync): aim a little under that.
        double limit = Double.MAX_VALUE;
        int maxFps = mc.options.framerateLimit().get();
        if (maxFps < 260) limit = maxFps;
        if (mc.options.enableVsync().get()) limit = Math.min(limit, FrameStats.refreshRate());
        limit = Math.min(limit, frameCap(UNLIMITED_FPS));
        double target = targetFps.get();
        double tightenBelow = Math.min(target, limit * 0.9);
        double relaxAbove = Math.max(tightenBelow * 1.02, Math.min(target * 1.15, limit * 0.95));

        if (fps < tightenBelow) {
            double shortfall = (tightenBelow - fps) / tightenBelow;
            pressure = Math.min(1, pressure + step * (1 + Math.min(3, shortfall * 10)));
        } else if (fps > relaxAbove) {
            pressure = Math.max(0, pressure - step);
        }
    }

    private String adaptiveNowText() {
        if (!isEnabled() || !adaptive.get()) return "Off";
        if (pressure <= 0.001) return "Full quality";
        int pct = (int) Math.round(pressure * 100);
        return pct + "% lighter (" + (pressure > 0.5 ? "particles, distances" : "particles") + ")";
    }

    // ---- Entity culling

    /** Entity and block entity draws skipped this tick, and the per-frame figures shown in "Culled Right Now". */
    private int tickEntities, tickBlockEntities, statTicks;
    private int shownEntities, shownBlockEntities;

    /**
     * Should this entity be skipped this frame? Each kind has its own distance (dropped items, decorations,
     * projectiles, everything else), big entities get a proportionally longer one (as in vanilla, which draws a
     * ghast four times as far as a cow), entities that carry information are never culled, and an entity only counts
     * as culled if the game would have drawn it at that distance.
     */
    public boolean cullEntity(Entity e, double cameraX, double cameraY, double cameraZ) {
        if (!entityCulling.get() || alwaysShown(e)) return false;
        double base = cullDistance(e);
        if (base <= 0) return false;
        double size = e.getBoundingBox().getSize();
        if (Double.isNaN(size)) size = 1.0;
        double max = base * Math.max(1.0, size);
        double distSq = e.distanceToSqr(cameraX, cameraY, cameraZ);
        if (distSq <= max * max) return false;
        if (!e.shouldRenderAtSqrDistance(distSq)) return false; // beyond the game's own limit too: nothing to save
        culled++;
        tickEntities++;
        return true;
    }

    /** The culling distance for this kind of entity, or -1 when it isn't culled at all. */
    private double cullDistance(Entity e) {
        if (e instanceof ItemEntity) return effItemDist();
        if (e instanceof ArmorStand || e instanceof BlockAttachedEntity || e instanceof Display) return effDecorationDist();
        if (e instanceof Projectile || e instanceof ExperienceOrb) {
            if (!cullProjectiles.get()) return -1;
            // Your own arrows, pearls and fishing bobber: you always see where they went.
            if (e instanceof Projectile p && mc.player != null && p.getOwner() == mc.player) return -1;
            return effProjectileDist();
        }
        return effEntityDist();
    }

    /** Entities that stay visible as far as the game draws them, whatever the culling distance. */
    private boolean alwaysShown(Entity e) {
        if (e == mc.player || e == mc.getCameraEntity()) return true;
        if (alwaysPlayers.get() && e instanceof Player) return true;
        if (e.isVehicle() || e.isPassenger()) return true;
        return e instanceof Display.TextDisplay                    // holograms
                || (e instanceof ItemFrame frame && frame.hasFramedMap()) // map art
                || e instanceof Mannequin                                // NPCs
                || e instanceof EnderDragon || e instanceof WitherBoss
                || e.isCustomNameVisible()                                     // a name tag you're meant to see
                || mc.shouldEntityAppearGlowing(e);                                           // glowing
    }

    /**
     * Far Mob Details: should this living entity's small extras (armor, held items, heads, wings, stuck arrows) be
     * left out this frame? Players and anything {@link #alwaysShown}-like on the render state keep theirs.
     */
    public boolean dropFarDetail(net.minecraft.client.renderer.entity.state.LivingEntityRenderState state) {
        double d = farMobDetail.get();
        if (d <= 0 || state instanceof net.minecraft.client.renderer.entity.state.AvatarRenderState) return false;
        if (state.appearsGlowing() || state.nameTag != null) return false;
        return state.distanceToCameraSq > d * d;
    }

    /** Sign text left off this frame (for the test). */
    public static int signTextSkipped;

    /** Sign Text Distance: should the text on the sign at {@code pos} be left off this frame? */
    public boolean skipSignText(BlockPos pos) {
        double d = signTextDistance.get();
        if (d <= 0 || pos == null || mc.gameRenderer == null) return false;
        if (pos.distToCenterSqr(mc.gameRenderer.getMainCamera().position()) <= d * d) return false;
        signTextSkipped++;
        return true;
    }

    /** Should the block entity at {@code pos} be skipped? (Assumes the game's default 64-block limit.) */
    public boolean cullBlockEntity(BlockPos pos) {
        return cullBlockEntity(pos, 64);
    }

    /**
     * Should the block entity at {@code pos}, whose renderer draws it up to {@code vanillaDistance} blocks away, be
     * skipped? Renderers that ask to be seen farther than the default 64 blocks (end-gateway beams, moving pistons)
     * are never culled, and the cut-off never goes past the game's own.
     */
    public boolean cullBlockEntity(BlockPos pos, int vanillaDistance) {
        if (!blockEntityCulling.get() || mc.gameRenderer == null || vanillaDistance > 64) return false;
        double max = effBlockEntityDist();
        if (max >= vanillaDistance) return false;
        var cam = mc.gameRenderer.getMainCamera().position();
        double distSq = pos.distToCenterSqr(cam);
        if (distSq <= max * max) return false;
        if (distSq <= (double) vanillaDistance * vanillaDistance) tickBlockEntities++; // a real saving
        return true;
    }

    /**
     * Turns the per-tick totals into "per frame" figures for Culled Right Now, twice a second (the counters live in
     * the culling checks themselves, so no frame hook is needed).
     */
    private void updateCullStats() {
        if (++statTicks < 10) return;
        float framesPerWindow = Math.max(1f, mc.getFps() * statTicks / 20f);
        shownEntities = Math.round(tickEntities / framesPerWindow);
        shownBlockEntities = Math.round(tickBlockEntities / framesPerWindow);
        tickEntities = 0;
        tickBlockEntities = 0;
        statTicks = 0;
    }

    private String culledNowText() {
        if (!isEnabled()) return "Off";
        if (!entityCulling.get() && !blockEntityCulling.get()) return "Culling off";
        if (mc.level == null) return "Not in a world";
        return count(shownEntities, "entity", "entities") + ", " + count(shownBlockEntities, "block entity", "block entities");
    }

    private static String count(int n, String one, String many) {
        return n + " " + (n == 1 ? one : many);
    }

    // ---- Particles

    public boolean dropParticle() {
        double keep = effParticlePercent();
        return keep < 100 && ThreadLocalRandom.current().nextDouble(100) >= keep;
    }

    /** Particles alive at the end of the last tick, and particles let through since then (Max Particles). */
    private int liveParticles, addedSinceTick;
    /** The accessor mixin isn't applied (not registered): count through the F3 debug figure instead. */
    private static boolean accessorMissing;

    /** Past Max Particles: skip it. Otherwise count it in. */
    private boolean overParticleCap() {
        if (liveParticles + addedSinceTick >= maxParticles.getInt()) return true;
        addedSinceTick++;
        return false;
    }

    /** Live particles right now: the sum of every texture sheet's queue (the same figure F3 shows). Render thread. */
    private static int countLiveParticles(ParticleEngine pm) {
        if (pm == null) return 0;
        if (!accessorMissing) {
            try {
                int n = 0;
                for (ParticleGroup<?> r : ((ParticleManagerAccessor) pm).evade$particles().values()) n += r.size();
                return n;
            } catch (VirtualMachineError e) {
                throw e;
            } catch (Throwable e) {
                accessorMissing = true;
                EvadeClient.LOG.warn("Performance: particle accessor unavailable, counting via the debug figure", e);
            }
        }
        try {
            return Integer.parseInt(pm.countParticles().trim());
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /** Ambient particles: campfire and other smoke, ash, spores, falling leaves and water drips. Pure decoration, and plentiful. */
    private static final Set<ParticleType<?>> AMBIENT = Set.of(
            ParticleTypes.CAMPFIRE_COSY_SMOKE, ParticleTypes.CAMPFIRE_SIGNAL_SMOKE,
            ParticleTypes.LARGE_SMOKE, ParticleTypes.ASH, ParticleTypes.WHITE_ASH,
            ParticleTypes.SPORE_BLOSSOM_AIR, ParticleTypes.FALLING_SPORE_BLOSSOM,
            ParticleTypes.MYCELIUM, ParticleTypes.CRIMSON_SPORE, ParticleTypes.WARPED_SPORE,
            ParticleTypes.CHERRY_LEAVES, ParticleTypes.PALE_OAK_LEAVES, ParticleTypes.TINTED_LEAVES,
            ParticleTypes.DRIPPING_WATER, ParticleTypes.FALLING_WATER,
            ParticleTypes.DRIPPING_DRIPSTONE_WATER, ParticleTypes.FALLING_DRIPSTONE_WATER,
            ParticleTypes.UNDERWATER, ParticleTypes.FIREFLY);

    /** Lava dripping through a ceiling (or off dripstone): the warning that there's lava above you. */
    private static final Set<ParticleType<?>> LAVA_DRIPS = Set.of(
            ParticleTypes.DRIPPING_LAVA, ParticleTypes.FALLING_LAVA, ParticleTypes.LANDING_LAVA,
            ParticleTypes.DRIPPING_DRIPSTONE_LAVA, ParticleTypes.FALLING_DRIPSTONE_LAVA);

    /**
     * Particles that tell you something and cost next to nothing: never thinned, distance-culled or capped. The
     * fishing wake and the bobber's splash and bubbles are the bite, splashes show things entering water, and
     * explosions, the elder guardian's curse and the warden's sonic boom are single events the game always shows.
     */
    private static final Set<ParticleType<?>> CUES = Set.of(
            ParticleTypes.FISHING, ParticleTypes.SPLASH, ParticleTypes.BUBBLE,
            ParticleTypes.EXPLOSION, ParticleTypes.EXPLOSION_EMITTER,
            ParticleTypes.ELDER_GUARDIAN, ParticleTypes.SONIC_BOOM);

    /** Should a particle of this type at this spot be skipped? Type filters, distance, the budget, then the cap. */
    public boolean skipParticle(ParticleOptions effect, double x, double y, double z) {
        var type = effect.getType();
        if (CUES.contains(type)) return false;
        if (ambientParticles.get() && AMBIENT.contains(type)) return true;
        if (LAVA_DRIPS.contains(type)) return lavaDrips.get(); // a warning: shown whole unless you hide it
        if (rainSplashes.get() && type == ParticleTypes.RAIN) return true;
        if (tooFar(x, y, z) || dropParticle()) return true;
        return overParticleCap();
    }

    /**
     * For particles created directly (block-break dust and the like). Dust is cut to a quarter. Fireworks are shown
     * whole at any distance the game draws them, and never count against the cap: the starter, its sparks and their
     * trails, and the flash.
     */
    public boolean skipParticle(Particle p) {
        if (Particles.isFireworkVisual(p)) return false;
        var box = p.getBoundingBox();
        double x = (box.minX + box.maxX) / 2, y = (box.minY + box.maxY) / 2, z = (box.minZ + box.maxZ) / 2;
        if (tooFar(x, y, z)) return true;
        if (lessDust.get() && p instanceof TerrainParticle && ThreadLocalRandom.current().nextInt(4) != 0) return true;
        return overParticleCap();
    }

    private boolean tooFar(double x, double y, double z) {
        if (mc.gameRenderer == null) return false;
        var cam = mc.gameRenderer.getMainCamera().position();
        double d = effParticleDistance(), dx = x - cam.x, dy = y - cam.y, dz = z - cam.z;
        return dx * dx + dy * dy + dz * dz > d * d;
    }

    public boolean hideMobFire() { return mobFire.get(); }
    public boolean hideWeather() { return weather.get(); }

    // ---- Idle frame rate and background audio

    /** Lowest minimised frame rate in a world: the game runs at most 10 ticks a frame, so 4 FPS keeps all 20 a second. */
    public static final int MIN_WORLD_FPS = 4;

    /** The frame-rate cap while minimised (only ever applied below the game's own 10). */
    public int minimisedCap(boolean inWorld) {
        int fps = minimisedFps.getInt();
        return inWorld ? Math.max(fps, MIN_WORLD_FPS) : Math.max(1, fps);
    }

    /** Below this every sound would be skipped outright; a sound started tabbed out must still come back. */
    private static final float SILENT_BUT_PLAYING = 1.0E-4f;
    /** The factor every sound's volume is multiplied by right now (1 = untouched). Read by the sound mixin. */
    private static float backgroundFactor = 1f;

    /** Volume When Tabbed Out: what every sound's volume is multiplied by right now (1 when focused or off). */
    public static float backgroundVolumeFactor() { return backgroundFactor; }

    /**
     * Every client tick, in a world or not: when the factor changes (focus gained or lost, the setting moved, the
     * module switched), sounds already playing are brought to the new volume. Nothing is written to options.txt.
     */
    private void tickBackgroundAudio() {
        float f = 1f;
        if (isEnabled() && mc.getWindow() != null && !mc.isWindowActive()) {
            f = (float) (backgroundVolume.get() / 100.0);
            if (f < 1f) f = Math.max(f, SILENT_BUT_PLAYING);
        }
        if (f == backgroundFactor) return;
        backgroundFactor = f;
        var sounds = mc.getSoundManager();
        // MASTER refreshes every playing sound, whatever its category.
        if (sounds != null) sounds.refreshCategoryVolume(SoundSource.MASTER);
    }

    // ---- Sodium, frame caps, graphics (v2.5)

    /** FPS Mode into Sodium and Sodium Extra (nothing while Performance or Tune Sodium Too is off). Every client tick. */
    private void followSodium() {
        String mode = isEnabled() && tuneSodium.get() ? fpsMode.get() : "";
        try {
            SodiumBridge.follow(mode);
        } catch (RuntimeException e) {
            EvadeClient.LOG.warn("Performance: Sodium bridge failed", e);
        }
    }

    /** Battery FPS Cap's frame rate, or 0 when it doesn't apply right now (off, plugged in, or no battery). */
    public int batteryCapNow() {
        if (!isEnabled() || batteryCap.is("Off") || !PowerState.onBattery()) return 0;
        try {
            return Integer.parseInt(batteryCap.get());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Smooth Pacing is on and VSync is off: Evade's even-spaced limiter replaces the game's. */
    public boolean smoothPacingActive() {
        return isEnabled() && smoothPacing.get() && mc.options != null && !mc.options.enableVsync().get();
    }

    /**
     * The lowest of Evade's own frame-rate caps right now (Battery FPS Cap, Smooth Pacing), or {@code none} when
     * neither applies. Only ever lowers: the frame limiter takes the smaller of this and the game's own cap.
     */
    public int frameCap(int none) {
        int cap = none;
        int battery = batteryCapNow();
        if (battery > 0) cap = Math.min(cap, battery);
        if (smoothPacingActive()) cap = Math.min(cap, Math.max(30, FrameStats.refreshRate() - 3));
        return cap;
    }

    private boolean announcedBattery;

    /** Called by the frame limiter when the battery cap holds the frame rate: one toast per session. */
    public void noteBatteryCap() {
        if (announcedBattery) return;
        announcedBattery = true;
        Notifications.push("On battery", "FPS held at " + batteryCap.get() + " to save power. Change it in Performance > Battery FPS Cap.", false);
    }

    private String powerText() {
        String p = PowerState.describe();
        int cap = batteryCapNow();
        return cap > 0 ? p + ", FPS capped at " + cap : p;
    }

    private static String graphicsText() {
        String r = GpuInfo.renderer();
        if (r.isEmpty()) return "Not read yet";
        String kind = switch (GpuInfo.classify(r)) {
            case INTEGRATED -> "built-in";
            case DISCRETE -> "graphics card";
            case SOFTWARE -> "software, no GPU driver";
            default -> "unknown kind";
        };
        return GpuInfo.shortName(r) + " (" + kind + ")";
    }

    /** Render Scale with the laptop profile (the setting moves in steps of 5). */
    public static final int LAPTOP_RENDER_SCALE = 65;

    /**
     * The laptop profile for integrated graphics: Max FPS, then the world drawn at 65% with Evade's upscaler (the
     * biggest lever there: these GPUs are limited by how many pixels they fill), Unlock FPS, entities drawn to 48
     * blocks, and smooth lighting and fancy leaves kept (they cost the processor once per chunk, not the GPU every
     * frame). Turns Performance on. Settings only; the next tick applies them.
     */
    public void applyLaptopProfile() {
        if (!isEnabled()) setEnabled(true);
        fpsMode.set("Max FPS");
        followPreset();
        lowEnd.set(false);
        renderScale.set((double) LAPTOP_RENDER_SCALE);
        upscale.set(Upscaler.Mode.EVADE.label);
        sharpen.set(true);
        unlockFps.set(true);
        entityDistance.set(48.0);
        tuneSodium.set(true);
    }

    // ---- Render Scale

    /**
     * Every client tick (in menus too, and with Performance off, so turning it off frees the framebuffer at once):
     * hands the scale to {@link RenderScale}, or 100% while a shader pack is on (shaders manage their own buffers) or
     * a replay renders (videos always come out at full quality).
     */
    private void tickRenderScale() {
        if (!dynamicMigrated.get()) {
            // Configs from before Dynamic Resolution: Max FPS keeps its fixed scale, as it was picked for.
            if (fpsMode.is("Max FPS")) dynamicResolution.set(false);
            dynamicMigrated.set(true);
        }
        double scale = 1;
        String paused = null;
        if (isEnabled() && renderScale.get() < 100) {
            if (ShaderSwitch.inUse()) paused = "Paused: a shader pack is on";
            else if (ReplayRender.rendering()) paused = "Paused while a replay renders";
            else if (dynamicResolution.get()) scale = tickDynamicScale(renderScale.get() / 100.0);
            else scale = renderScale.get() / 100.0;
        }
        // Not in charge (off, 100%, fixed scale, paused): wait the full warm-up again once it is. Full resolution
        // itself must not reset it, or Dynamic Resolution could never take its first step down.
        if (!isEnabled() || renderScale.get() >= 100 || paused != null || !dynamicResolution.get()) dynScaleWarmup = DYN_WARMUP_TICKS;
        renderScalePaused = paused;
        RenderScale.configure(scale, Upscaler.Mode.of(upscale.get()), sharpen.get());
    }

    // ---- Dynamic Resolution

    /** The scale Dynamic Resolution draws the world at now (1 = full resolution). */
    private double dynScale = 1;
    private int dynScaleCooldown, dynScaleWarmup = DYN_WARMUP_TICKS;
    /** Ticks after joining, a screen or a pause before the frame rate is trusted (chunks load, the JIT warms up). */
    private static final int DYN_WARMUP_TICKS = 60;
    /** One step, and the ticks between steps (a step changes the world's size, so it never flickers). */
    static final double DYN_STEP = 0.05;
    static final int DYN_COOLDOWN_TICKS = 20;

    /**
     * Dynamic Resolution's next scale. Under 92% of the target it steps down (two steps when far under), above 120%
     * it steps up: the gap is wider than the extra pixels a step costs (about 13% at 80%), so it settles instead of
     * bouncing. Never below {@code floor}, never above full resolution.
     */
    public static double nextDynamicScale(double now, double floor, double fps, double target) {
        double s = now;
        if (fps < target * 0.92) s = now - DYN_STEP * (fps < target * 0.75 ? 2 : 1);
        else if (fps > target * 1.2) s = now + DYN_STEP;
        s = Math.round(s / DYN_STEP) * DYN_STEP;
        return Math.max(floor, Math.min(1.0, s));
    }

    /**
     * What Dynamic Resolution aims for: the monitor's refresh rate (60 if unknown), or the frame cap when that is
     * lower. Never above 240: past that, sharpness beats frames nobody sees.
     */
    private double dynamicTarget() {
        if (dynTargetForTest > 0) return dynTargetForTest;
        int hz = FrameStats.refreshRate();
        double target = hz > 0 ? hz : 60;
        int maxFps = mc.options.framerateLimit().get();
        if (maxFps < UNLIMITED_FPS) target = Math.min(target, maxFps);
        return Math.min(240, Math.max(30, target));
    }

    /** Once per tick: move the dynamic scale toward the frame rate (paused like Adaptive Quality while it can't tell). */
    private double tickDynamicScale(double floor) {
        boolean unfocused = !dynIgnoreFocusForTest && (!mc.isWindowActive() || mc.getWindow().isIconified());
        boolean paused = mc.level == null || mc.screen != null || mc.getOverlay() != null
                || unfocused || idleCapped || Benchmark.running();
        dynPauseForTest = mc.level == null ? "no world" : mc.screen != null ? "screen" : mc.getOverlay() != null ? "overlay"
                : unfocused ? "unfocused" : idleCapped ? "idle cap" : Benchmark.running() ? "benchmark" : "running";
        if (dynScale < floor) dynScale = floor;
        if (paused) { dynScaleWarmup = DYN_WARMUP_TICKS; return dynScale; }
        if (dynScaleWarmup > 0) { dynScaleWarmup--; return dynScale; }
        if (--dynScaleCooldown > 0) return dynScale;
        dynScaleCooldown = DYN_COOLDOWN_TICKS;
        // Two frames over half a second is enough: a game at 3 FPS is the one that needs it most.
        float[] window = FrameStats.framesWithin(1000);
        if (window[0] < 2 || window[1] < 500) return dynScale;
        double fps = 1000.0 * window[0] / window[1];
        dynFpsForTest = fps;
        dynScale = nextDynamicScale(dynScale, floor, fps, dynamicTarget());
        return dynScale;
    }

    /** Test hook: the scale Dynamic Resolution is at. */
    public double dynamicScaleForTest() { return dynScale; }

    /** Test hooks: a headless test window never has focus, so the test lets Dynamic Resolution run anyway. */
    private boolean dynIgnoreFocusForTest;
    private String dynPauseForTest = "";
    private double dynTargetForTest, dynFpsForTest;
    /** Test hook: ignore window focus and aim for {@code target} FPS (0 = the normal target). */
    public void dynamicForTest(boolean ignoreFocus, double target) { dynIgnoreFocusForTest = ignoreFocus; dynTargetForTest = target; }
    public String dynamicStateForTest() {
        return dynPauseForTest + ", " + Math.round(dynFpsForTest) + " of " + Math.round(dynamicTarget()) + " FPS";
    }

    private String renderScaleText() {
        if (!isEnabled()) return "Off";
        if (renderScale.get() >= 100) return "Full resolution";
        if (renderScalePaused != null) return renderScalePaused;
        if (dynamicResolution.get() && dynScale >= 1) return "Full resolution (Dynamic: down to " + renderScale.getInt() + "% if needed)";
        if (RenderScale.broken()) return "Unavailable (drawing at full resolution)";
        int[] s = RenderScale.lastSize();
        if (s[0] == 0 || mc.level == null) return renderScale.getInt() + "% (in a world)";
        return s[0] + "x" + s[1] + " shown at " + s[2] + "x" + s[3];
    }

    // ---- Video settings: Lighter Video Settings and Low-End PC Mode.
    //
    // Each changed option is remembered with your own value and the value Evade set. Putting it back only touches
    // options that still hold Evade's value, so anything you changed yourself in the meantime is kept. The list is
    // also written to config/evade/video-restore.json, so a crash or a killed game can't leave Evade's values in
    // options.txt as if they were yours: the next start puts them back.

    /** The options Evade may change, by the id they are saved under. */
    private static final Map<String, Function<Options, OptionInstance<?>>> OPTIONS = Map.ofEntries(
            Map.entry("clouds", Options::cloudStatus),
            Map.entry("entityShadows", Options::entityShadows),
            Map.entry("particles", Options::particles),
            Map.entry("weatherRadius", Options::weatherRadius),
            Map.entry("cutoutLeaves", Options::cutoutLeaves),
            Map.entry("ao", Options::ambientOcclusion),
            Map.entry("improvedTransparency", Options::improvedTransparency),
            Map.entry("chunkFade", Options::chunkSectionFadeInTime),
            Map.entry("biomeBlendRadius", Options::biomeBlendRadius),
            Map.entry("entityDistanceScaling", Options::entityDistanceScaling),
            Map.entry("enableVsync", Options::enableVsync),
            Map.entry("maxFps", Options::framerateLimit),
            Map.entry("renderDistance", Options::renderDistance),
            Map.entry("simulationDistance", Options::simulationDistance),
            Map.entry("textureFiltering", Options::textureFiltering),
            Map.entry("vignette", Options::vignette),
            Map.entry("cloudRenderDistance", Options::cloudRange));

    /** One option Evade changed: your value, and the value Evade put in its place. */
    private record Changed(String id, OptionInstance<Object> option, Object original, Object applied) {}

    private final List<Changed> lighterChanged = new ArrayList<>();
    private final List<Changed> lowEndChanged = new ArrayList<>();
    private final List<Changed> sharperChanged = new ArrayList<>();
    private final List<Changed> unlockChanged = new ArrayList<>();
    private final List<Changed> distanceChanged = new ArrayList<>();
    private boolean lighterApplied, lowEndApplied, unlockApplied, sharperApplied;
    private int distanceApplied;
    /** The game's "Unlimited" Max Framerate. */
    private static final int UNLIMITED_FPS = 260;

    /** Applies an FPS Mode preset to the settings (Custom changes nothing). */
    private void applyPreset(String mode) {
        switch (mode) {
            case "Max FPS" -> { preset(true, true, true, 8, 40, 48, 24, 60, false); dynamicResolution.set(false); farMobDetail.set(24.0); signTextDistance.set(16.0); }
            case "Balanced" -> { preset(true, true, false, 12, 60, 64, 32, 80, false); dynamicResolution.set(true); farMobDetail.set(40.0); signTextDistance.set(24.0); }
            case "Quality" -> { preset(true, false, false, 0, 100, 96, 48, 100, true); dynamicResolution.set(true); farMobDetail.set(0.0); signTextDistance.set(0.0); }
            default -> { }
        }
    }

    private void preset(boolean unlock, boolean lighter, boolean low, int cap, int particles, int entities, int particleDist, int scale,
                        boolean sharper) {
        unlockFps.set(unlock);
        sharperTextures.set(sharper);
        lighterOptions.set(lighter);
        lowEnd.set(low);
        renderCap.set((double) cap);
        particlePercent.set((double) particles);
        entityDistance.set((double) entities);
        particleDistance.set((double) particleDist);
        renderScale.set((double) scale);
    }

    /** Follows Shaders: a new choice is applied once (in a world, so Iris can reload). */
    private void followShaders() {
        String want = shaders.get();
        if (want.equals(shadersApplied) || mc.level == null) return;
        shadersApplied = want;
        // Iris remembers the pack itself, so the first world after a launch usually has nothing to change.
        if (want.equals("Leave Alone") || net.evadeclient.util.ShaderSwitch.alreadyOn(want)) return;
        Notifications.push("Shaders", net.evadeclient.util.ShaderSwitch.apply(want), !want.equals("Off"));
    }

    /** Follows FPS Mode: a newly picked preset is applied once. */
    private void followPreset() {
        // The version suffix re-applies a preset once when presets gain new options (v2: Render Scale).
        String mode = fpsMode.get(), key = mode + PRESET_VERSION;
        if (key.equals(appliedMode.get())) return;
        applyPreset(mode);
        appliedMode.set(key);
    }

    private static final String PRESET_VERSION = "#3";

    /** Unlock FPS: VSync off and the cap at Unlimited. Your own values come back when it's turned off. */
    private void applyUnlock(boolean on) {
        if (on == unlockApplied || mc.options == null) return;
        boolean restored = false;
        if (on) {
            boolean vsync = mc.options.enableVsync().get();
            int cap = mc.options.framerateLimit().get();
            change(unlockChanged, "enableVsync", false);
            change(unlockChanged, "maxFps", UNLIMITED_FPS);
            if (!unlockChanged.isEmpty() && (vsync || cap < UNLIMITED_FPS) && !announcedUnlock) {
                announcedUnlock = true;
                Notifications.push("FPS unlocked", "VSync off, no frame cap. Turn off Unlock FPS in Performance to undo.", false);
            }
        } else {
            restored = putBack(unlockChanged);
        }
        unlockApplied = on;
        videoChanged(restored);
    }

    private boolean announcedUnlock;

    /** Render Distance Cap: lowers render (and simulation) distance to the cap; never raises them. */
    private void applyDistance(int cap) {
        if (cap == distanceApplied || mc.options == null) return;
        boolean restored = putBack(distanceChanged);
        if (cap > 0) {
            if (mc.options.renderDistance().get() > cap) change(distanceChanged, "renderDistance", cap);
            if (mc.options.simulationDistance().get() > cap) change(distanceChanged, "simulationDistance", Math.max(5, cap));
        }
        distanceApplied = cap;
        videoChanged(restored);
    }

    @SuppressWarnings("unchecked")
    private static OptionInstance<Object> option(Options o, String id) {
        return (OptionInstance<Object>) OPTIONS.get(id).apply(o);
    }

    private void change(List<Changed> list, String id, Object value) {
        OptionInstance<Object> option = option(mc.options, id);
        Object old = option.get();
        if (Objects.equals(old, value)) return;
        option.set(value);
        list.add(new Changed(id, option, old, option.get())); // what the game actually took
    }

    /** Puts back the options in {@code list} that still hold Evade's value. True if any changed. */
    private static boolean putBack(List<Changed> list) {
        boolean any = false;
        for (int i = list.size() - 1; i >= 0; i--) {
            Changed c = list.get(i);
            if (!Objects.equals(c.option().get(), c.applied())) continue; // you changed it yourself: keep yours
            c.option().set(c.original());
            any = true;
        }
        list.clear();
        return any;
    }

    /** Lighter Video Settings: the same trade-offs as the game's own Fast preset, without touching the rest. */
    private void applyLighter(boolean on) {
        if (on == lighterApplied || mc.options == null) return;
        boolean restored = false;
        if (on) {
            var o = mc.options;
            change(lighterChanged, "clouds", CloudStatus.OFF);
            change(lighterChanged, "entityShadows", false);
            if (o.particles().get() == ParticleStatus.ALL) change(lighterChanged, "particles", ParticleStatus.DECREASED);
            if (o.weatherRadius().get() > 5) change(lighterChanged, "weatherRadius", 5);
            if (o.cloudRange().get() > 8) change(lighterChanged, "cloudRenderDistance", 8);
            change(lighterChanged, "improvedTransparency", false); // the game's Fast preset leaves it off too
        } else {
            restored = putBack(lighterChanged);
        }
        lighterApplied = on;
        videoChanged(restored);
    }

    /** Low-End PC Mode: the video settings that cost the most on weak hardware. */
    private void applyLowEnd(boolean on) {
        if (on == lowEndApplied || mc.options == null) return;
        boolean restored = false;
        if (on) {
            var o = mc.options;
            change(lowEndChanged, "cutoutLeaves", false);          // solid leaves
            change(lowEndChanged, "ao", false);                    // smooth lighting off
            change(lowEndChanged, "improvedTransparency", false);
            change(lowEndChanged, "chunkFade", 0.0);               // no chunk fade-in
            change(lowEndChanged, "biomeBlendRadius", 0);
            if (o.entityDistanceScaling().get() > 0.75) change(lowEndChanged, "entityDistanceScaling", 0.75);
            change(lowEndChanged, "textureFiltering", TextureFilteringMethod.NONE); // RGSS and anisotropic cost GPU time
            change(lowEndChanged, "vignette", false);
            if (o.weatherRadius().get() > 3) change(lowEndChanged, "weatherRadius", 3);
        } else {
            restored = putBack(lowEndChanged);
        }
        lowEndApplied = on;
        videoChanged(restored);
    }

    /** Sharper Distant Textures: anisotropic filtering when texture filtering is off. Never overrides RGSS. */
    private void applySharper(boolean on) {
        if (on == sharperApplied || mc.options == null) return;
        boolean restored = false;
        if (on) {
            if (mc.options.textureFiltering().get() == TextureFilteringMethod.NONE)
                change(sharperChanged, "textureFiltering", TextureFilteringMethod.ANISOTROPIC);
        } else {
            restored = putBack(sharperChanged);
        }
        sharperApplied = on;
        videoChanged(restored);
    }

    /**
     * Lighter Video Settings, Sharper Distant Textures and Low-End PC Mode share some options, so they're handed back
     * newest first before any is applied, and applied in one fixed order: your own values always come back right.
     */
    private void applyVideo() {
        boolean lo = lowEnd.get(), li = lighterOptions.get(), sh = sharperTextures.get() && !lo;
        if (!lo) applyLowEnd(false);
        if (!sh) applySharper(false);
        if (!li) applyLighter(false);
        applyLighter(li);
        applySharper(sh);
        applyLowEnd(lo);
    }

    /** Plain names for the option ids above, for {@link #videoChangesSummary}. */
    private static final Map<String, String> OPTION_LABELS = Map.ofEntries(
            Map.entry("clouds", "Clouds"), Map.entry("entityShadows", "Entity Shadows"), Map.entry("particles", "Particles"),
            Map.entry("weatherRadius", "Weather Radius"), Map.entry("cutoutLeaves", "Leaves"), Map.entry("ao", "Smooth Lighting"),
            Map.entry("improvedTransparency", "Improved Transparency"), Map.entry("chunkFade", "Chunk Fade"),
            Map.entry("biomeBlendRadius", "Biome Blend"), Map.entry("entityDistanceScaling", "Entity Distance"),
            Map.entry("enableVsync", "VSync"), Map.entry("maxFps", "Max Framerate"), Map.entry("renderDistance", "Render Distance"),
            Map.entry("simulationDistance", "Simulation Distance"), Map.entry("textureFiltering", "Texture Filtering"),
            Map.entry("vignette", "Vignette"), Map.entry("cloudRenderDistance", "Cloud Distance"));

    private static String optionValue(String id, Object v) {
        if (v instanceof Boolean b) return b ? "On" : "Off";
        if (id.equals("maxFps") && v instanceof Integer i && i >= UNLIMITED_FPS) return "Unlimited";
        if (v instanceof Enum<?> e) {
            String n = e.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
            return Character.toUpperCase(n.charAt(0)) + n.substring(1);
        }
        if (v instanceof Double d) return d == Math.rint(d) ? String.valueOf(d.longValue()) : String.format(java.util.Locale.ROOT, "%.2f", d);
        return String.valueOf(v);
    }

    /**
     * What Performance has changed in your own settings right now, one line each ("Render Distance: 16 → 12"), plus
     * Render Scale when it's below 100%. Shown by the first-run setup so nothing changes silently. Empty when nothing is.
     */
    public List<String> videoChangesSummary() {
        Map<String, String[]> seen = new java.util.LinkedHashMap<>(); // id -> {yours, Evade's}: the first holds your value
        for (List<Changed> list : List.of(unlockChanged, distanceChanged, lighterChanged, lowEndChanged, sharperChanged)) {
            for (Changed c : list) {
                String[] row = seen.computeIfAbsent(c.id(), k -> new String[]{optionValue(k, c.original()), null});
                row[1] = optionValue(c.id(), c.applied());
            }
        }
        List<String> out = new ArrayList<>();
        seen.forEach((id, v) -> {
            if (!v[0].equals(v[1])) out.add(OPTION_LABELS.getOrDefault(id, id) + ": " + v[0] + " → " + v[1]);
        });
        if (isEnabled() && renderScale.get() < 100) out.add("World drawn at " + renderScale.getInt() + "% resolution (Render Scale)");
        return out;
    }

    /**
     * The first-run "Keep my settings": FPS Mode to Custom, then everything that changes your own video settings off
     * (Unlock FPS, Render Distance Cap, Lighter Video Settings, Low-End PC Mode, Sharper Distant Textures) and Render
     * Scale back to 100%, so your values come back. Culling, particle thinning and the idle frame caps stay: they only
     * skip drawing and change none of your settings.
     */
    public void keepMyVideoSettings() {
        fpsMode.set("Custom");
        appliedMode.set("Custom" + PRESET_VERSION);
        unlockFps.set(false);
        renderCap.set(0.0);
        lighterOptions.set(false);
        lowEnd.set(false);
        sharperTextures.set(false);
        renderScale.set(100.0);
        applyUnlock(false);
        applyDistance(0);
        applyVideo();
        if (EvadeClient.config != null) EvadeClient.config.save();
    }

    /** Keep the restore file in step, and rewrite options.txt after putting your values back. */
    private void videoChanged(boolean restored) {
        saveRestoreFile();
        // The game may have saved options.txt while Evade's values were in place (closing a settings screen does).
        if (restored && mc.options != null) mc.options.save();
    }

    @Override
    public void onTick() {
        // follow the settings while Performance is on
        BenchmarkAll.tick();
        followPreset();
        followShaders();
        applyUnlock(unlockFps.get());
        applyDistance((int) Math.round(renderCap.get()));
        applyVideo();
        // Max Particles: start the tick from what's actually alive (render thread, after the particles ticked).
        liveParticles = countLiveParticles(mc.particleEngine);
        addedSinceTick = 0;
        updateCullStats();
        adapt();
    }

    @Override
    protected void onEnable() {
        followPreset();
        applyUnlock(unlockFps.get());
        applyDistance((int) Math.round(renderCap.get()));
        applyVideo();
        followSodium();
        resetRuntime();
    }

    @Override
    protected void onDisable() {
        BenchmarkAll.cancel();
        applyLowEnd(false);
        applySharper(false);
        applyLighter(false);
        applyDistance(0);
        applyUnlock(false);
        SodiumBridge.restore();
        resetRuntime();
    }

    /** Adaptive Quality back to your settings, and the counters cleared (on enable, disable and leaving a world). */
    private void resetRuntime() {
        pressure = 0;
        adaptWarmup = ADAPT_WARMUP_TICKS;
        adaptCooldown = 0;
        idleCapped = false;
        liveParticles = 0;
        addedSinceTick = 0;
        tickEntities = tickBlockEntities = statTicks = 0;
        shownEntities = shownBlockEntities = 0;
    }

    /** On quit: hand every option back before the game shuts down, and save them as yours. */
    private void restoreVideoOptions() {
        try {
            boolean restored = putBack(lowEndChanged) | putBack(sharperChanged) | putBack(lighterChanged) | putBack(distanceChanged) | putBack(unlockChanged);
            lowEndApplied = false;
            sharperApplied = false;
            lighterApplied = false;
            unlockApplied = false;
            distanceApplied = 0;
            saveRestoreFile();
            if (restored && mc.options != null) mc.options.save();
        } catch (Exception e) {
            EvadeClient.LOG.warn("Performance: couldn't restore video settings on quit", e);
        }
    }

    private static Path restoreFile() {
        return FabricLoader.getInstance().getConfigDir().resolve("evade").resolve("video-restore.json");
    }

    /** Write what's currently changed (or delete the file when nothing is). */
    private void saveRestoreFile() {
        Path file = restoreFile();
        try {
            if (lighterChanged.isEmpty() && lowEndChanged.isEmpty() && sharperChanged.isEmpty() && unlockChanged.isEmpty() && distanceChanged.isEmpty()) {
                Files.deleteIfExists(file);
                return;
            }
            JsonObject root = new JsonObject();
            for (List<Changed> list : List.of(lighterChanged, sharperChanged, lowEndChanged, unlockChanged, distanceChanged)) {
                for (Changed c : list) {
                    Optional<JsonElement> original = encode(c.option(), c.original()), applied = encode(c.option(), c.applied());
                    if (original.isEmpty() || applied.isEmpty()) continue;
                    JsonObject entry = new JsonObject();
                    // Two lists can change one option (in the order listed): your value is the first one's original.
                    JsonObject earlier = root.has(c.id()) ? root.getAsJsonObject(c.id()) : null;
                    entry.add("original", earlier != null ? earlier.get("original") : original.get());
                    entry.add("applied", applied.get());
                    root.add(c.id(), entry);
                }
            }
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, new GsonBuilder().setPrettyPrinting().create().toJson(root));
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (Exception atomicUnsupported) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception e) {
            EvadeClient.LOG.warn("Performance: couldn't save {}", file, e);
        }
    }

    /**
     * On start: a restore file means the game last stopped while Evade's values were in place (a crash or a killed
     * process). Put your values back wherever Evade's are still set, save options.txt, and forget the file. If
     * Performance is on, it applies its settings again on the next world join, on top of your own values.
     */
    private void recoverVideoOptions() {
        Path file = restoreFile();
        if (!Files.exists(file) || mc.options == null) return;
        boolean restored = false;
        try {
            JsonObject root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            for (var e : root.entrySet()) {
                if (!OPTIONS.containsKey(e.getKey()) || !e.getValue().isJsonObject()) continue;
                OptionInstance<Object> option = option(mc.options, e.getKey());
                JsonObject entry = e.getValue().getAsJsonObject();
                Optional<Object> original = decode(option, entry.get("original")), applied = decode(option, entry.get("applied"));
                if (original.isEmpty() || applied.isEmpty() || !Objects.equals(option.get(), applied.get())) continue;
                option.set(original.get());
                restored = true;
            }
            if (restored) {
                mc.options.save();
                EvadeClient.LOG.info("Performance: restored your video settings after an unclean shutdown");
            }
        } catch (Exception e) {
            EvadeClient.LOG.warn("Performance: couldn't read {}", file, e);
        }
        try {
            Files.deleteIfExists(file);
        } catch (Exception ignored) {
        }
    }

    private static Optional<JsonElement> encode(OptionInstance<Object> option, Object value) {
        return option.codec().encodeStart(JsonOps.INSTANCE, value).result();
    }

    private static Optional<Object> decode(OptionInstance<Object> option, JsonElement json) {
        if (json == null) return Optional.empty();
        return option.codec().parse(JsonOps.INSTANCE, json).result();
    }
}
