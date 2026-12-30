package net.evadeclient.legacy.mods;

import com.mojang.blaze3d.platform.GlStateManager;
import net.evadeclient.legacy.module.HudModule;
import net.evadeclient.legacy.module.Module;
import net.evadeclient.legacy.module.Setting;
import net.evadeclient.legacy.ui.Gfx;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawableHelper;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.UseAction;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.scoreboard.ScoreboardPlayerScore;
import net.minecraft.scoreboard.Team;
import net.minecraft.util.Formatting;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import java.util.ArrayList;
import java.util.List;

/** Looks-only mods. */
public final class Visuals {
    private Visuals() {}

    static void fillBox(Box b, int c) {
        GlStateManager.disableCull();
        GlStateManager.color((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f, (c >>> 24) / 255f);
        Tessellator t = Tessellator.getInstance();
        BufferBuilder q = t.getBuffer();
        q.begin(7, VertexFormats.POSITION);
        double[] x = {b.minX, b.maxX}, y = {b.minY, b.maxY}, z = {b.minZ, b.maxZ};
        for (int s = 0; s < 2; s++) {
            q.vertex(x[0], y[s], z[0]).next(); q.vertex(x[1], y[s], z[0]).next(); q.vertex(x[1], y[s], z[1]).next(); q.vertex(x[0], y[s], z[1]).next();
            q.vertex(x[0], y[0], z[s]).next(); q.vertex(x[1], y[0], z[s]).next(); q.vertex(x[1], y[1], z[s]).next(); q.vertex(x[0], y[1], z[s]).next();
            q.vertex(x[s], y[0], z[0]).next(); q.vertex(x[s], y[0], z[1]).next(); q.vertex(x[s], y[1], z[1]).next(); q.vertex(x[s], y[1], z[0]).next();
        }
        t.draw();
        GlStateManager.enableCull();
    }

    public static final class Fullbright extends Module {
        public Fullbright() { super("Fullbright", "Lights up caves and night. Leaves your Brightness setting alone.", "sun", Category.VISUALS, false); }
    }

    /** The 1.7 looks people miss in 1.8. Nothing here changes what is sent to the server. */
    public static final class OldAnimations extends Module {
        public final Setting.Bool blockHit = bool("Block Hitting", true), punch = bool("Swing While Using Items", true), redArmor = bool("Red Armour On Hit", true);
        public final Setting.Bool sneak = bool("Smooth Sneak", true);
        public OldAnimations() { super("1.7 Animations", "Visual 1.7 animations: block hitting, swinging while using items, red armour.", "rewind", Category.VISUALS, true); }

        @Override public void tick() {
            if (!punch.on() || !mc.player.isUsingItem() || mc.currentScreen != null || !mc.options.attackKey.isPressed()) return;
            if (mc.result == null || mc.result.type != BlockHitResult.Type.BLOCK) return;
            // On your own screen only: the arm moves, no swing is sent.
            if (!mc.player.handSwinging || mc.player.handSwingTicks >= 3 || mc.player.handSwingTicks < 0) { mc.player.handSwingTicks = -1; mc.player.handSwinging = true; }
        }

        public boolean swings(UseAction a) { return on() && (a == UseAction.BLOCK ? blockHit.on() : punch.on()); }
    }

    public static final class HitColour extends Module {
        public final Setting.Colour colour = colour("Colour", 0xFFE11D2E);
        public final Setting.Num strength = num("Strength", 45, 10, 100, 5, "%");
        public HitColour() { super("Hit Colour", "Customise the flash colour when you hit players or mobs.", "palette", Category.VISUALS, false); }
    }

    public static final class Hitboxes extends Module {
        private final Setting.Colour colour = colour("Colour", 0xFFFFFFFF);
        private final Setting.Num width = num("Line Width", 1.5, 1, 5, 0.5, "");
        private final Setting.Bool look = bool("Look Direction", false), eyes = bool("Eye Line", false), players = bool("Players Only", false), items = bool("Items", false);
        public Hitboxes() { super("Hitboxes", "Shows hitboxes (like F3+B) with your colour, line width and filters.", "brackets", Category.VISUALS, false); }

        public void draw(Entity e, double x, double y, double z, float delta) {
            if (players.on() && !(e instanceof PlayerEntity) || !items.on() && e instanceof ItemEntity) return;
            int c = colour.get(), r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255, a = c >>> 24;
            GlStateManager.depthMask(false);
            GlStateManager.disableTexture();
            GlStateManager.disableLighting();
            GlStateManager.disableCull();
            GlStateManager.enableBlend();
            GlStateManager.blendFuncSeparate(770, 771, 1, 0);
            GL11.glLineWidth(width.f());
            Box o = e.getBoundingBox();
            WorldRenderer.drawBox(o.offset(x - e.x, y - e.y, z - e.z), r, g, b, a);
            double h = e.width / 2, eye = y + e.getEyeHeight();
            if (eyes.on() && e instanceof LivingEntity) WorldRenderer.drawBox(new Box(x - h, eye - 0.01, z - h, x + h, eye + 0.01, z + h), 255, 0, 0, a);
            if (look.on()) {
                Vec3d v = e.getRotationVector(delta);
                Tessellator t = Tessellator.getInstance();
                BufferBuilder q = t.getBuffer();
                q.begin(3, VertexFormats.POSITION_COLOR);
                q.vertex(x, eye, z).color(80, 120, 255, a).next();
                q.vertex(x + v.x * 2, eye + v.y * 2, z + v.z * 2).color(80, 120, 255, a).next();
                t.draw();
            }
            GL11.glLineWidth(1);
            GlStateManager.disableBlend();
            GlStateManager.enableTexture();
            GlStateManager.enableLighting();
            GlStateManager.enableCull();
            GlStateManager.depthMask(true);
        }
    }

    public static final class NoRender extends Module {
        public final Setting.Mode fire = mode("Fire", "Low", "Hidden", "Normal");
        public final Setting.Bool pumpkin = bool("Hide Pumpkin Blur", true), nausea = bool("Hide Portal And Nausea", false), water = bool("Hide Water Overlay", false), boss = bool("Hide Boss Bar", false);
        public NoRender() { super("No Render", "Lowers or hides fire, pumpkin blur and other overlays.", "eye_off", Category.VISUALS, false); }
    }

    public static final class NoFog extends Module {
        public NoFog() { super("No Fog", "Clears distance fog. Water, lava and Blindness fog stay.", "fog_off", Category.VISUALS, false); }
    }

    public static final class Nametags extends Module {
        public final Setting.Bool own = bool("Show Your Own", true);
        public Nametags() { super("Nametags", "Shows your own name tag in third person.", "nav/profiles", Category.VISUALS, false); }
    }

    public static final class Particles extends Module {
        public final Setting.Num hits = num("Hit Particles", 2, 0, 10, 1, "x");
        public final Setting.Bool blocks = bool("Hide Block Breaking", false);
        public Particles() { super("Particles", "More (or fewer) critical and enchantment particles on your hits.", "dots", Category.VISUALS, false); }
    }

    public static final class ItemView extends Module {
        public final Setting.Num x = num("Side", 0, -0.5, 0.5, 0.02, ""), y = num("Height", 0, -0.5, 0.5, 0.02, ""), z = num("Distance", 0, -0.5, 0.5, 0.02, ""), scale = num("Item Size", 1, 0.4, 1.6, 0.05, "x");
        public ItemView() { super("Item View", "Position and size of the item in your hand.", "sword", Category.VISUALS, false); }
    }

    /** Blends the last frames into the new one, on the graphics card. */
    public static final class MotionBlur extends Module {
        private final Setting.Num strength = num("Strength", 45, 10, 85, 5, "%");
        private int texture, w, h;
        private boolean ready;
        public MotionBlur() { super("Motion Blur", "Blends frames together for smoother-looking motion. Can cause motion sickness.", "motion", Category.VISUALS, false); }
        @Override protected void onEnable() { ready = false; }

        /** After the world, before the HUD, so text never smears. */
        public void afterWorld() {
            if (mc.currentScreen != null) { ready = false; return; }
            if (texture == 0) texture = GL11.glGenTextures();
            GlStateManager.bindTexture(texture);
            if (w != mc.width || h != mc.height) {
                w = mc.width; h = mc.height;
                ready = false;
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGB8, w, h, 0, GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE, (java.nio.ByteBuffer) null);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            }
            if (ready) {
                GlStateManager.matrixMode(5889); GlStateManager.pushMatrix(); GlStateManager.loadIdentity(); GlStateManager.ortho(0, 1, 0, 1, -1, 1);
                GlStateManager.matrixMode(5888); GlStateManager.pushMatrix(); GlStateManager.loadIdentity();
                GlStateManager.disableDepthTest(); GlStateManager.depthMask(false); GlStateManager.disableLighting(); GlStateManager.disableAlphaTest(); GlStateManager.disableFog();
                GlStateManager.enableTexture(); GlStateManager.enableBlend(); GlStateManager.blendFuncSeparate(770, 771, 0, 1);
                GlStateManager.color(1, 1, 1, strength.f() / 100);
                Tessellator t = Tessellator.getInstance();
                BufferBuilder q = t.getBuffer();
                q.begin(7, VertexFormats.POSITION_TEXTURE);
                q.vertex(0, 0, 0).texture(0, 0).next(); q.vertex(1, 0, 0).texture(1, 0).next(); q.vertex(1, 1, 0).texture(1, 1).next(); q.vertex(0, 1, 0).texture(0, 1).next();
                t.draw();
                GlStateManager.color(1, 1, 1, 1); GlStateManager.disableBlend(); GlStateManager.enableAlphaTest(); GlStateManager.depthMask(true); GlStateManager.enableDepthTest();
                GlStateManager.popMatrix(); GlStateManager.matrixMode(5889); GlStateManager.popMatrix(); GlStateManager.matrixMode(5888);
                GlStateManager.bindTexture(texture);
            }
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, w, h);
            ready = true;
        }
    }

    public static final class DamageTint extends Module {
        private final Setting.Colour colour = colour("Colour", 0xFFE11D2E);
        private final Setting.Num below = num("Below Hearts", 4, 1, 10, 0.5, "");
        private float shown;
        public DamageTint() { super("Damage Tint", "A red screen edge when your health gets low.", "heart", Category.VISUALS, false); }

        public void draw(float w, float h) {
            float max = below.f() * 2, hp = mc.player.getHealth(), t = hp <= 0 || hp >= max ? 0 : (1 - hp / max) * 0.6f + 0.15f;
            shown += (t - shown) * 0.08f;
            if (shown < 0.01f) return;
            int c = Gfx.alpha(colour.get(), shown);
            float d = Math.min(w, h) * 0.28f;
            Gfx.gradient(0, 0, w, d, 0, c, c & 0xFFFFFF);
            Gfx.gradient(0, h - d, w, d, 0, c & 0xFFFFFF, c);
            Gfx.sideGradient(0, 0, d, h, c, c & 0xFFFFFF);
            Gfx.sideGradient(w - d, 0, d, h, c & 0xFFFFFF, c);
        }
    }

    public static final class Scoreboard extends HudModule {
        private final Setting.Bool numbers = bool("Red Numbers", false), hide = bool("Hide Completely", false);
        private ScoreboardObjective objective;
        public Scoreboard() { super("Scoreboard", "Move, resize, restyle or hide the sidebar and its red numbers.", "list_ordered", Category.VISUALS, true, 2, 1, 2, 0); }
        public void show(ScoreboardObjective o) { objective = o; }
        @Override public boolean visible() { return objective != null && !hide.on(); }

        @Override protected void draw(boolean sample) {
            TextRenderer tr = mc.textRenderer;
            List<String[]> rows = new ArrayList<String[]>();
            String title = "\u00a7lEVADE";
            if (objective != null) {
                title = objective.getDisplayName();
                net.minecraft.scoreboard.Scoreboard sb = objective.getScoreboard();
                List<ScoreboardPlayerScore> l = new ArrayList<ScoreboardPlayerScore>();
                for (ScoreboardPlayerScore s : sb.getAllPlayerScores(objective)) if (s.getPlayerName() != null && !s.getPlayerName().startsWith("#")) l.add(s);
                for (int i = l.size() - 1; i >= Math.max(0, l.size() - 15); i--) {
                    ScoreboardPlayerScore s = l.get(i);
                    Team team = sb.getPlayerTeam(s.getPlayerName());
                    rows.add(new String[] {Team.decorateName(team, s.getPlayerName()), Formatting.RED + "" + s.getScore()});
                }
            } else {
                rows.add(new String[] {"Kills: \u00a7a7", "\u00a7c3"}); rows.add(new String[] {"Deaths: \u00a7a2", "\u00a7c2"}); rows.add(new String[] {"\u00a7eplay.example.net", "\u00a7c1"});
            }
            int w = tr.getStringWidth(title);
            for (String[] r : rows) w = Math.max(w, tr.getStringWidth(r[0]) + (numbers.on() ? tr.getStringWidth(r[1]) + 8 : 0));
            width = w + 8; height = rows.size() * 9 + 15;
            objective = null;
            if (background.on()) Gfx.rect(0, 0, width, height, 3, 0xB00E1015);
            float d = Gfx.scale();
            Gfx.end();
            GlStateManager.pushMatrix();
            GlStateManager.translate(Gfx.gx(0), Gfx.gy(0), 0);
            GlStateManager.scale(d, d, 1);
            tr.draw(title, (width - tr.getStringWidth(title)) / 2, 3, 0xFFFFFFFF, true);
            for (int i = 0; i < rows.size(); i++) {
                String[] r = rows.get(i);
                tr.draw(r[0], 4, 13 + i * 9, 0xFFFFFFFF, true);
                if (numbers.on()) tr.draw(r[1], width - 4 - tr.getStringWidth(r[1]), 13 + i * 9, 0xFFFFFFFF, true);
            }
            GlStateManager.popMatrix();
            Gfx.resume();
        }
    }

    public static Module[] all() {
        return new Module[] {new OldAnimations(), new Fullbright(), new HitColour(), new Hitboxes(), new Scoreboard(), new NoRender(), new MotionBlur(), new Particles(), new ItemView(), new Nametags(), new DamageTint(), new NoFog()};
    }
}
