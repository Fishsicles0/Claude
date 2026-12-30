package net.evadeclient.module.visuals;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ColorSetting;
import net.evadeclient.setting.NumberSetting;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;

/**
 * Restyles the game's own hitbox view (F3+B): box colour and line width, the eye-height line, the look arrow, and
 * which kinds of entity get a box. It only changes how vanilla draws what F3+B already shows: it turns the view on
 * only as F3+B would (Show With Mod), never adds boxes vanilla doesn't draw (no fill, no enlarging, nothing through walls that vanilla hides).
 */
public class Hitboxes extends Module {
    /** Vanilla's colours in EntityHitboxDebugRenderer, which tell its boxes apart. */
    public static final int VANILLA_BOX = 0xFFFFFFFF, VANILLA_EYE = 0xFFFF0000, VANILLA_LOOK = 0xFF0000FF;

    public final ColorSetting boxColor = add(new ColorSetting("Box Color", 0xFFFFFFFF)
            .describe("Colour of the hitbox outline."));
    public final NumberSetting lineWidth = add(new NumberSetting("Line Width", 2.5, 1, 5, 0.5)
            .describe("Thickness of the hitbox lines. The game’s own is 2.5."));
    public final BooleanSetting eyeLine = add(new BooleanSetting("Eye Line", true)
            .describe("The line at eye height on players and mobs."));
    public final ColorSetting eyeColor = add(new ColorSetting("Eye Line Color", 0xFFE11D2E)
            .describe("Colour of the eye-height line."));
    public final BooleanSetting lookVector = add(new BooleanSetting("Look Vector", true)
            .describe("The arrow showing where each entity is looking."));
    public final BooleanSetting players = add(new BooleanSetting("Players", true).describe("Show hitboxes of players."));
    public final BooleanSetting items = add(new BooleanSetting("Items", true).describe("Show hitboxes of dropped items."));
    public final BooleanSetting projectiles = add(new BooleanSetting("Projectiles", true)
            .describe("Show hitboxes of arrows, tridents, snowballs, pearls and other projectiles."));
    public final BooleanSetting others = add(new BooleanSetting("Other Entities", true)
            .describe("Show hitboxes of mobs, animals, vehicles, item frames and everything else."));
    public final BooleanSetting showWithMod = add(new BooleanSetting("Show With Mod", true)
            .describe("Turning Hitboxes on shows the hitbox view (the same as pressing F3+B), and turning it off hides it again."));

    /** Whether this module switched the game's hitbox view on (so it switches it off again). */
    private boolean turnedViewOn;

    public Hitboxes() {
        super("Hitboxes", "Shows hitboxes (like F3+B) with your colour, line width and filters.", Category.VISUALS);
    }

    @Override
    protected void onEnable() {
        turnedViewOn = false;
        //#if MC1218
        //$$ if (!showWithMod.get() || viewOn()) return;
        //$$ mc.getEntityRenderDispatcher().setRenderHitBoxes(true);
        //$$ turnedViewOn = true;
        //#else
        if (!showWithMod.get() || mc.debugEntries == null) return;
        var id = net.minecraft.client.gui.components.debug.DebugScreenEntries.ENTITY_HITBOXES;
        if (!mc.debugEntries.isCurrentlyEnabled(id)) {
            mc.debugEntries.setStatus(id, net.minecraft.client.gui.components.debug.DebugScreenEntryStatus.ALWAYS_ON);
            turnedViewOn = true;
        }
        //#endif
    }

    @Override
    protected void onDisable() {
        // Only undo our own switch: F3+B pressed in between leaves the player's choice alone.
        //#if MC1218
        //$$ if (turnedViewOn) mc.getEntityRenderDispatcher().setRenderHitBoxes(false);
        //#else
        if (turnedViewOn && mc.debugEntries != null) {
            var id = net.minecraft.client.gui.components.debug.DebugScreenEntries.ENTITY_HITBOXES;
            if (mc.debugEntries.isCurrentlyEnabled(id))
                mc.debugEntries.setStatus(id, net.minecraft.client.gui.components.debug.DebugScreenEntryStatus.NEVER);
        }
        //#endif
        turnedViewOn = false;
    }

    /** Whether the game is drawing hitboxes right now (F3+B or this module). */
    public static boolean viewOn() {
        var mc = net.minecraft.client.Minecraft.getInstance();
        //#if MC1218
        //$$ return mc.getEntityRenderDispatcher() != null && mc.getEntityRenderDispatcher().shouldRenderHitBoxes();
        //#else
        return mc.debugEntries != null && mc.debugEntries.isCurrentlyEnabled(net.minecraft.client.gui.components.debug.DebugScreenEntries.ENTITY_HITBOXES);
        //#endif
    }

    public static Hitboxes active() {
        if (EvadeClient.modules == null) return null;
        Hitboxes h = EvadeClient.modules.get(Hitboxes.class);
        return h != null && h.isEnabled() ? h : null;
    }

    /** Whether F3+B should draw {@code e}'s hitbox under the type filters. */
    public boolean shows(Entity e) {
        if (e instanceof Player) return players.get();
        if (e instanceof ItemEntity) return items.get();
        if (e instanceof Projectile) return projectiles.get();
        return others.get();
    }

    //#if MC12110
    //$$ /** One of vanilla's boxes in this module's colours, told apart by the colour vanilla chose; null: don't draw it. */
    //$$ public net.minecraft.client.renderer.entity.state.HitboxRenderState restyle(net.minecraft.client.renderer.entity.state.HitboxRenderState b) {
    //$$     boolean box = b.red() == 1f && b.green() == 1f && b.blue() == 1f, eye = b.red() == 1f && b.green() == 0f && b.blue() == 0f;
    //$$     if (eye && !eyeLine.get()) return null;
    //$$     if (!box && !eye) return b;
    //$$     int c = box ? boxColor.get() : eyeColor.get();
    //$$     return new net.minecraft.client.renderer.entity.state.HitboxRenderState(b.x0(), b.y0(), b.z0(), b.x1(), b.y1(), b.z1(),
    //$$             b.offsetX(), b.offsetY(), b.offsetZ(), (c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f);
    //$$ }
    //#else
    /**
     * The style for one of vanilla's outlines, given the colour vanilla chose: the main box and the eye line get
     * their colours (a hidden eye line gets a style that draws nothing), every outline gets the line width.
     */
    public GizmoStyle restyle(int vanillaStroke) {
        float width = lineWidth.getFloat();
        if (vanillaStroke == VANILLA_BOX) return GizmoStyle.stroke(boxColor.get(), width);
        if (vanillaStroke == VANILLA_EYE) return eyeLine.get() ? GizmoStyle.stroke(eyeColor.get(), width) : new GizmoStyle(0, 0f, 0);
        return GizmoStyle.stroke(vanillaStroke, width);
    }
    //#endif

    /** The colour for vanilla's centre point (white like the box, so it follows Box Color). */
    public int pointColor(int vanilla) {
        return vanilla == VANILLA_BOX ? boxColor.get() : vanilla;
    }
}
