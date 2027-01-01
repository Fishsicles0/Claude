package net.evadeclient.module;

import net.evadeclient.util.Keys;
import net.evadeclient.EvadeClient;
import net.evadeclient.module.client.ArmorHud;
import net.evadeclient.module.client.ClientSettings;
import net.evadeclient.module.client.ModuleListHud;
import net.evadeclient.module.client.WatermarkHud;
import net.evadeclient.module.hud.*;
import net.evadeclient.module.mods.*;
import net.evadeclient.gui.EvadeMenu;
import net.evadeclient.setting.KeySetting;
import net.evadeclient.setting.Setting;
import net.evadeclient.util.Notifications;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.evadeclient.module.client.CooldownHud;
import net.evadeclient.module.visuals.*;
import net.evadeclient.module.misc.*;
import net.evadeclient.render.RenderContext;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

public class ModuleManager {
    /** Every module failure since launch, as "Name: exception" (tests assert this stays empty). */
    public static final Set<String> CRASHED = ConcurrentHashMap.newKeySet();

    private final List<Module> modules = new ArrayList<>();
    /** Key and mouse-button presses seen by the input mixins while no screen was open; drained every tick. */
    private final ConcurrentLinkedQueue<Long> bindPresses = new ConcurrentLinkedQueue<>();
    /** Hold-mode mods switched on by their key that turn off again when it is let go. */
    private final List<Module> heldOn = new ArrayList<>();
    /** The world the enable hooks were last applied for (null outside a world). */
    private ClientLevel lastWorld;

    public ModuleManager() {
        // Visuals & quality of life
        register(new NoFog());
        register(new NoRender());
        register(new BetterTooltips());
        register(new CameraClip());
        register(new MotionBlur());
        register(new ColorGrading());
        register(new Waypoints());
        register(new net.evadeclient.module.visuals.WorldMap());
        register(new Fullbright());
        register(new DynamicLights());
        register(new DamageTint());
        register(new ClearWater());
        register(new Particles());
        register(new PackTweaks());
        register(new InventoryBlur());
        register(new BossBar());
        register(new Scoreboard());
        register(new TntTimer());
        register(new ChunkBorders());
        register(new NickHider());
        register(new TabTweaks());
        register(new HitColor());
        register(new Nametags());
        register(new OldAnimations());
        register(new PlayerAnimations());
        register(new FirstPersonBody());
        register(new ItemPhysics());
        register(new ShinyPots());
        register(new EnchantGlint());
        register(new Hitboxes());
        register(new ItemView());
        register(new DamageNumbers());
        register(new LightOverlay());
        register(new TechOverlays());
        register(new ItemHighlight());
        register(new net.evadeclient.module.visuals.SkinLayers3D());
        // Controls & camera
        register(new ToggleSprint());
        if (AutoClicker.forThisAccount()) register(new AutoClicker()); // allowlisted accounts only (jxmp, 1qbra, notpacker)
        register(new Zoom());
        register(new Freelook());
        register(new PlacementLock());
        register(new net.evadeclient.module.mods.InventorySearch());
        register(new net.evadeclient.module.mods.FasterCraft());
        register(new BreakGuard());
        register(new Crosshair());
        register(new net.evadeclient.module.mods.HitSound());
        register(new net.evadeclient.module.mods.HitDirection());
        register(new NoHurtCam());
        register(new BlockOutline());
        register(new TimeChanger());
        register(new WeatherChanger());
        register(new FovChanger());
        register(new Performance());
        register(new net.evadeclient.module.client.HudToggle());
        register(new SoundTweaks());
        // Chat, interface & convenience
        register(new AutoReconnect());
        register(new BetterChat());
        register(new AutoGG());
        register(new AutoTip());
        register(new Notifier());
        register(new ChatRequests());
        register(new Protection());
        register(new Clips());
        register(new net.evadeclient.module.misc.Replay());
        register(new EvadeIcons());
        register(new net.evadeclient.module.misc.Friends());
        register(new net.evadeclient.module.misc.PartyPing());
        register(new VoiceChat());
        register(new ScreenshotTools());
        register(new StreamerMode());
        register(new ChatHeads());
        register(new ChatTabs());
        register(new SmoothChat());
        register(new ChatEmoji());
        register(new net.evadeclient.module.misc.QuickToggles());
        // HUD
        register(new WatermarkHud());
        register(new ModuleListHud());
        register(new ArmorHud());
        register(new CooldownHud());
        register(new KeystrokesHud());
        register(new CpsHud());
        register(new FpsHud());
        register(new PingHud());
        register(new CoordsHud());
        register(new PotionHud());
        register(new net.evadeclient.module.hud.TargetHud());
        register(new net.evadeclient.module.hud.TeamHud());
        register(new net.evadeclient.module.hud.EnergyBarHud());
        register(new CompassHud());
        register(new ClockHud());
        register(new ServerHud());
        register(new ReachHud());
        register(new ComboHud());
        register(new net.evadeclient.module.hud.JumpTimingHud());
        register(new SpeedHud());
        register(new MemoryHud());
        register(new InventoryHud());
        register(new StopwatchHud());
        register(new SaturationHud());
        register(new ItemCounterHud());
        register(new PackDisplayHud());
        register(new FrameTimeHud());
        register(new net.evadeclient.module.hud.MinimapHud());
        register(new TotemCounterHud());
        register(new net.evadeclient.module.hud.MountHud());
        register(new net.evadeclient.module.hud.PickupFeedHud());
        register(new net.evadeclient.module.hud.HotbarKeys());
        register(new net.evadeclient.module.hud.SmoothHotbar());
        register(new net.evadeclient.module.hud.HeightLimitHud());
        register(new net.evadeclient.module.hud.NowPlayingHud());
        register(new DayCounterHud());
        register(new net.evadeclient.module.hud.PlaytimeHud());
        register(new net.evadeclient.module.hud.AfkTimerHud());
        register(new net.evadeclient.module.hud.BedWarsHud());
        for (int i = 1; i <= net.evadeclient.module.hud.CustomTextHud.COUNT; i++) register(new net.evadeclient.module.hud.CustomTextHud(i));
        register(new net.evadeclient.module.hud.TitlesHud());
        register(new net.evadeclient.module.hud.ActionBarHud());
        register(new net.evadeclient.module.hud.SoundSubtitlesHud());
        register(new MenuBlur());
        register(new Snaplook());
        register(new TextHotkeys());
        register(new TitleScreenModule());
        register(new PackOrganizer());
        register(new DiscordStatus());
        register(new net.evadeclient.module.misc.QuickPlay());
        register(new net.evadeclient.module.misc.HypixelStats());
        register(new net.evadeclient.module.hud.ProfilerHud());
        register(new net.evadeclient.module.hud.TpsHud());
        register(new net.evadeclient.module.hud.ConnectionWatchHud());
        register(new net.evadeclient.module.hud.NetworkHud());
        register(new net.evadeclient.module.hud.PingGraphHud());
        register(new net.evadeclient.module.hud.PaperDollHud());
        register(new net.evadeclient.module.hud.LookInfoHud());
        register(new net.evadeclient.module.hud.TechInfoHud());
        register(new net.evadeclient.module.misc.Cosmetics());
        register(new net.evadeclient.module.misc.Schematics());
        register(new net.evadeclient.module.hud.SchematicMaterialsHud());
        register(new net.evadeclient.module.hud.PrinterHud());
        register(new net.evadeclient.module.hud.GhostBlockHud());
        register(new net.evadeclient.module.misc.WorldEditSelection());
        // Client
        register(new ClientSettings());
        register(new net.evadeclient.module.client.ProfileGameSettings());
        register(new net.evadeclient.module.client.MinimalMode());
        // Sections and parent switches for the menu, from one table (see SettingLayout).
        SettingLayout.apply(modules);
    }

    private void register(Module module) { modules.add(module); byType.clear(); }

    /** Adds a module from an Evade addon (net.evadeclient.addon.EvadeAddons checks it first). Startup only. */
    public void registerAddon(Module module) {
        modules.add(module);
        SettingLayout.applyOne(module); // addon HUD widgets get the same Look, Text and Visibility sections
        hudElements = null;
        byType.clear();
    }

    /** Tests only: takes a module back out (the allowlisted Auto Clicker test adds and removes its own copy). */
    public void unregisterForTest(Module module) {
        modules.remove(module);
        hudElements = null;
        byType.clear();
    }

    public List<Module> all() { return modules; }

    public List<Module> byCategory(Category category) {
        return modules.stream().filter(m -> m.getCategory() == category).toList();
    }

    private List<HudElementModule> hudElements;

    /** HUD elements, computed once (modules are registered at startup and never change). */
    public List<HudElementModule> hudElements() {
        if (hudElements == null)
            hudElements = modules.stream().filter(m -> m instanceof HudElementModule).map(m -> (HudElementModule) m).toList();
        return hudElements;
    }

    /**
     * A module by name, ignoring case, spaces and punctuation: "Nick Hider", "nickhider" and "NICK-HIDER" all
     * find Nick Hider.
     */
    public Module get(String name) {
        if (name == null) return null;
        for (Module m : modules) if (m.getName().equalsIgnoreCase(name)) return m;
        String n = normalize(name);
        if (n.isEmpty()) return null;
        for (Module m : modules) if (normalize(m.getName()).equals(n)) return m;
        return null;
    }

    /** Lower case with everything but letters and digits removed, for forgiving name matching. */
    public static String normalize(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = Character.toLowerCase(s.charAt(i));
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) b.append(c);
        }
        return b.toString();
    }

    /**
     * Modules by the class asked for. Mixins look modules up this way per entity, particle and frame
     * ({@code Performance.active()} and friends), so the scan over ~100 modules is done once per class.
     */
    private final java.util.Map<Class<?>, Module> byType = new java.util.concurrent.ConcurrentHashMap<>();

    @SuppressWarnings("unchecked")
    public <T extends Module> T get(Class<T> type) {
        Module hit = byType.get(type);
        if (hit != null) return (T) hit;
        for (Module m : modules) {
            if (type.isInstance(m)) {
                byType.put(type, m);
                return (T) m;
            }
        }
        return null;
    }

    public void onTick() {
        Minecraft mc = Minecraft.getInstance();
        pollKeybinds(mc);
        trackWorld(mc);
        if (mc.player == null || mc.level == null) return;
        net.evadeclient.util.Combat.tick(mc);
        for (Module m : modules) {
            if (!m.isEnabled()) continue;
            try {
                m.onTick();
            } catch (Exception | LinkageError e) {
                crashed(m, e, null);
            }
        }
    }

    /**
     * Modules switched on before a world existed (config load at startup, a profile applied on the title screen)
     * get their onEnable once a world has loaded. Modules that change game options undo them when you leave,
     * so the game never saves Evade's values as your own, and apply them again on the next join.
     */
    private void trackWorld(Minecraft mc) {
        ClientLevel world = mc.player == null ? null : mc.level;
        if (world == lastWorld) return;
        if (world == null) {
            for (Module m : modules) {
                try {
                    if (undoesOnLeave(m)) m.suspendHooks();
                    m.onWorldLeft();
                } catch (Exception | LinkageError e) { crashed(m, e, null); }
            }
            net.evadeclient.util.WorldMemory.left();
        } else {
            for (Module m : modules) {
                try { m.applyPendingEnable(); } catch (Exception | LinkageError e) { crashed(m, e, null); }
            }
        }
        lastWorld = world;
    }

    /** Modules whose onEnable changes the game's own options (video settings). */
    private static boolean undoesOnLeave(Module m) {
        return m instanceof Performance;
    }

    public void onRender(RenderContext ctx) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        // The HUD editor shows a clean world: no schematic boxes, chunk or region lines, light levels while it's open.
        boolean editing = mc.screen instanceof net.evadeclient.gui.HudEditorScreen;
        for (Module m : modules) {
            if (!m.isEnabled()) continue;
            if (editing && (m instanceof net.evadeclient.module.misc.Schematics || m instanceof net.evadeclient.module.visuals.ChunkBorders
                    || m instanceof net.evadeclient.module.visuals.TechOverlays || m instanceof net.evadeclient.module.visuals.LightOverlay)) continue;
            try {
                m.onRender(ctx);
            } catch (Exception | LinkageError e) {
                crashed(m, e, null);
            }
        }
    }

    public void onAttack(Entity target) {
        net.evadeclient.util.Combat.hit();
        try {
            net.evadeclient.module.visuals.DamageNumbers.swing(target); // for every mod that shows confirmed hits
        } catch (Exception | LinkageError e) {
            net.evadeclient.EvadeClient.LOG.debug("Couldn't work out a swing", e);
        }
        for (Module m : modules) {
            if (!m.isEnabled()) continue;
            try {
                m.onAttack(target);
            } catch (Exception | LinkageError e) {
                crashed(m, e, null);
            }
        }
    }

    /**
     * Log a module failure, record it in {@link #CRASHED} and switch the module off, so a broken module neither
     * takes the game down nor logs the same error every frame.
     *
     * @param where what was running ("HUD", ...), or null for the module's tick/render hooks
     */
    public static void crashed(Module m, Throwable e, String where) {
        String tag = where == null ? m.getName() : m.getName() + " (" + where + ")";
        CRASHED.add(tag + ": " + e);
        EvadeClient.LOG.error("Module {} crashed, disabling", tag, e);
        try {
            m.setEnabled(false);
        } catch (Throwable t) {
            EvadeClient.LOG.error("Module {} also failed while turning off", m.getName(), t);
        }
        Notifications.push(m.getName(), "Turned off after an error", false);
    }

    /** Called by the input mixins for a key (GLFW code) or mouse button ({@link KeySetting#mouseCode}) press. */
    public void queueBindPress(int code) {
        if (code == Keys.NONE || bindPresses.size() >= 64) return;
        // The modifiers held at the moment of the press travel with it (packed under the code).
        bindPresses.add(((long) code << 8) | net.evadeclient.util.Keybinds.heldMods());
    }

    /**
     * Toggles modules and opens the menu for every bound key pressed since the last tick. Presses are queued by
     * the input mixins (only while no screen is open and F3 isn't held), so a tap shorter than a tick still counts.
     */
    private void pollKeybinds(Minecraft mc) {
        ClientSettings cs = get(ClientSettings.class);
        // Backstop: the menu must always be reachable, whatever a config or share code says.
        int menuKey = cs.menuKey.get();
        if (menuKey == Keys.NONE || !cs.menuKey.accepts(menuKey)) {
            cs.menuKey.reset();
            menuKey = cs.menuKey.get();
        }
        Long packed;
        while ((packed = bindPresses.poll()) != null) {
            int code = (int) (packed >> 8), held = (int) (packed & 0xFF);
            if (code == menuKey) {
                if (mc.screen == null) mc.setScreen(new EvadeMenu());
                continue;
            }
            // Binds whose modifiers are all held; only the most specific of them fire, so Ctrl + K doesn't also
            // toggle a mod bound to plain K.
            int best = -1;
            for (Module m : modules)
                if (m.getKey() == code && (m.getBindMods() & ~held) == 0) best = Math.max(best, Integer.bitCount(m.getBindMods()));
            if (best < 0) continue;
            for (Module m : modules) {
                if (m.getKey() != code || (m.getBindMods() & ~held) != 0 || Integer.bitCount(m.getBindMods()) != best) continue;
                if (m.isHoldBind()) {
                    if (m.isEnabled() || heldOn.contains(m)) continue;
                    m.setEnabled(true);
                    if (m.isEnabled()) heldOn.add(m);
                    continue;
                }
                m.toggle();
                if (cs.toggleMessages.get()) Notifications.toggle(m.getName(), m.isEnabled());
            }
        }
        releaseHeld(mc);
    }

    /** Hold-mode mods turn off once their key is let go, the bind changes, or a screen opens. */
    private void releaseHeld(Minecraft mc) {
        if (heldOn.isEmpty()) return;
        for (java.util.Iterator<Module> it = heldOn.iterator(); it.hasNext(); ) {
            Module m = it.next();
            boolean down = m.isHoldBind() && mc.screen == null && physicallyDown(mc, m.getKey());
            if (down && m.isEnabled()) continue;
            it.remove();
            if (m.isEnabled() && m.isHoldBind()) m.setEnabled(false);
        }
    }

    private static boolean physicallyDown(Minecraft mc, int code) {
        if (code == Keys.NONE || mc.getWindow() == null) return false;
        if (KeySetting.isMouse(code)) return Keys.mouseDown(KeySetting.mouseButton(code));
        return Keys.keyDown(code);
    }

    /** Whether {@code m} is on only because its hold key is down right now (configs save it as off). */
    public boolean isHeldOn(Module m) { return m.isHoldBind() && heldOn.contains(m); }

    /** Hold-mode mods currently held on (for tests). */
    public List<Module> heldOn() { return List.copyOf(heldOn); }

    /**
     * Everything else bound to {@code code}: module toggle keys, key settings (the menu key included) and the
     * game's own controls. {@code self} (the Module, KeySetting or KeyBinding being edited) is left out.
     * Used by the menu to warn about conflicts.
     */
    public List<String> usersOf(int code, Object self) {
        List<String> out = new ArrayList<>();
        if (code == Keys.NONE) return out;
        for (Module m : modules) {
            if (m != self && m.getKey() == code) out.add(m.getName());
            for (Setting<?> s : m.getSettings()) {
                if (s == self || s.isHidden() || !(s instanceof KeySetting k) || k.get() != code) continue;
                boolean named = m instanceof ClientSettings
                        || normalize(k.getName()).startsWith(normalize(m.getName()));
                out.add(named ? k.getName() : m.getName() + " " + k.getName());
            }
        }
        var mc = Minecraft.getInstance();
        if (mc.options != null) {
            for (KeyMapping kb : mc.options.keyMappings) {
                if (kb == self || kb.isUnbound()) continue;
                InputConstants.Key bound = net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper.getBoundKeyOf(kb);
                int c = switch (bound.getType()) {
                    case KEYSYM -> bound.getValue();
                    case MOUSE -> KeySetting.mouseCode(bound.getValue());
                    default -> Keys.NONE;
                };
                if (c == code) out.add(net.evadeclient.util.Keybinds.gameName(kb)); // the name Keybinds shows
            }
        }
        return out;
    }
}
