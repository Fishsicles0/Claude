package net.evadeclient.module.hud;

import net.evadeclient.hud.HudDraw;
import net.evadeclient.module.HudElementModule;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.NumberSetting;
import net.evadeclient.util.ColorUtil;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.scores.DisplaySlot;

import java.util.Locale;

/**
 * Target HUD: who is under your crosshair, on one card: face, name, distance, the armour you can see them wear and, for
 * mobs, their health.
 *
 * <p>It only repeats what is already on your screen. The target is the entity the game itself has you pointing at within
 * reach, never one behind a wall; invisible players are left out; and another player's health appears only when the
 * server shows it to everyone (a health number under name tags) or in your own singleplayer world.
 */
public class TargetHud extends HudElementModule {
    private static final int FACE = 22, BAR = 3;

    private final BooleanSetting players = add(new BooleanSetting("Players", true).describe("Show players you point at."));
    private final BooleanSetting mobs = add(new BooleanSetting("Mobs", true).describe("Show animals and monsters you point at."));
    private final BooleanSetting health = add(new BooleanSetting("Show Health", true)
            .describe("Mobs’ health, and a player’s when the server shows it under name tags."));
    private final BooleanSetting armor = add(new BooleanSetting("Show Armor", true).describe("The armour the target visibly wears."));
    private final BooleanSetting distance = add(new BooleanSetting("Show Distance", true).describe("How far away the target is, in blocks."));
    private final NumberSetting linger = add(new NumberSetting("Linger", 1.5, 0, 5, 0.5)
            .describe("Seconds the card stays after you look away."));

    private LivingEntity target;
    private long seenAt;
    /** The health bar follows changes instead of jumping. */
    private float shownFrac = 1f;
    private long lastFrame;

    // Texts are rebuilt once a tick, not once a frame.
    private String name = "", dist = "", hp = "";
    private float frac = -1f;

    public TargetHud() { super("Target HUD", "The player or mob you’re pointing at: name, distance, armour and health.", CENTER, -96); }

    @Override
    protected int extraPad() { return 1; }

    @Override
    public void onTick() {
        if (mc.player == null || mc.level == null) { target = null; return; }
        long now = System.nanoTime();
        if (mc.crosshairPickEntity instanceof LivingEntity e && wanted(e)) {
            if (e != target) shownFrac = -1f;
            target = e;
            seenAt = now;
        } else if (target != null && (target.isRemoved() || !wanted(target) || now - seenAt > linger.get() * 1e9)) {
            target = null;
        }
        if (target != null) read(target);
    }

    @Override
    protected void onDisable() { target = null; }

    private boolean wanted(LivingEntity e) {
        if (e == mc.player || e instanceof ArmorStand || e.isInvisible()) return false;
        return e instanceof Player ? players.get() : mobs.get();
    }

    private void read(LivingEntity e) {
        name = e.getDisplayName() == null ? "" : e.getDisplayName().getString();
        if (e instanceof Player p && net.evadeclient.module.misc.StreamerMode.active()) name = p.getName().getString();
        dist = String.format(Locale.ROOT, "%.1f m", mc.player.distanceTo(e));
        frac = -1f;
        hp = "";
        if (!health.get()) return;
        if (!(e instanceof Player) || mc.isLocalServer()) {
            float max = Math.max(1f, e.getMaxHealth());
            frac = Math.max(0f, Math.min(1f, e.getHealth() / max));
            hp = String.format(Locale.ROOT, "%.0f / %.0f", (float) Math.ceil(e.getHealth()), max);
            return;
        }
        // Another player's health: only the number the server itself puts under every name tag.
        var objective = mc.level.getScoreboard().getDisplayObjective(DisplaySlot.BELOW_NAME);
        if (objective == null) return;
        String title = objective.getDisplayName().getString().toLowerCase(Locale.ROOT);
        if (!title.contains("❤") && !title.contains("♥") && !title.contains("health") && !title.equals("hp")) return;
        var score = mc.level.getScoreboard().getPlayerScoreInfo(e, objective);
        if (score == null) return;
        hp = String.valueOf(score.value());
        frac = Math.max(0f, Math.min(1f, score.value() / Math.max(20f, e.getMaxHealth())));
    }

    @Override
    public void render(GuiGraphics ctx, int left, int top, boolean preview) {
        LivingEntity e = target;
        boolean sample = e == null;
        if (sample && !preview) { width = 120; height = 34; empty = true; return; }
        String n = sample ? "Zombie" : name, d = sample ? "2.8 m" : dist, h = sample ? "14 / 20" : hp;
        float f = sample ? 0.7f : frac;
        boolean smooth = smoothFont.get(), small = compact.get();
        var tr = mc.font;
        boolean showDist = distance.get(), bar = f >= 0f;
        boolean gear = armor.get() && !small && !sample && wearsArmor(e);
        int face = small ? 12 : FACE;
        int nameW = Math.min(tr.width(styled(n)), 110);
        int distW = showDist ? tr.width(styledNum(d)) + 8 : 0;
        int textW = Math.max(small ? 60 : 84, nameW + distW);
        if (gear) textW = Math.max(textW, 4 * 17);
        width = 4 + face + 6 + textW + 4;
        height = 4 + Math.max(face, 10 + (bar ? (small ? 5 : 14) : 0)) + 4 + (gear ? 18 : 0);
        if (background.get()) Theme.hudBox(ctx, left, top, width, height);
        int fx = left + 4, fy = top + 4;
        if (!sample && e instanceof AbstractClientPlayer p) PlayerFaceRenderer.draw(ctx, p.getSkin(), fx, fy, face);
        else {
            Theme.round(ctx, fx, fy, fx + face, fy + face, Theme.alpha(0xFFFFFFFF, 0.08f), 3);
            HudDraw.shadowed(ctx, tr, styled(n.isEmpty() ? "?" : n.substring(0, 1)), fx + (face - tr.width(styled(n.isEmpty() ? "?" : n.substring(0, 1)))) / 2,
                    fy + (face - 8) / 2, Tokens.OBSIDIAN[14]);
        }
        int tx = fx + face + 6, right = left + width - 4;
        HudDraw.shadowed(ctx, tr, styled(HudDraw.trim(n, textW - distW, smooth)), tx, fy + 1, Theme.HUD_TEXT);
        if (showDist) HudDraw.shadowed(ctx, tr, styledNum(d), right - tr.width(styledNum(d)), fy + 1, Tokens.OBSIDIAN[13]);
        if (bar) {
            long now = System.nanoTime();
            float dt = Math.min(0.1f, (now - lastFrame) / 1e9f);
            lastFrame = now;
            if (sample || shownFrac < 0f) shownFrac = f;
            else shownFrac += (f - shownFrac) * (1f - (float) Math.exp(-dt * 16f));
            int by = fy + (small ? 11 : 13);
            Theme.round(ctx, tx, by, right, by + BAR, Theme.alpha(0xFFFFFFFF, 0.14f), 1);
            int fill = Math.round((right - tx) * shownFrac);
            if (fill > 0) Theme.round(ctx, tx, by, tx + fill, by + BAR, ColorUtil.healthColor(f) | 0xFF000000, 1);
            if (!small) HudDraw.smallNum(ctx, styledNum(h), tx, by + 5, Tokens.OBSIDIAN[13]);
        }
        if (gear) {
            int ax = tx;
            for (var slot : HudDraw.ARMOR_TOP_DOWN) {
                ItemStack s = e.getItemBySlot(slot);
                if (s.isEmpty()) continue;
                ctx.renderItem(s, ax, top + height - 20);
                ax += 17;
            }
        }
    }

    private static boolean wearsArmor(LivingEntity e) {
        for (var slot : HudDraw.ARMOR_TOP_DOWN) if (!e.getItemBySlot(slot).isEmpty()) return true;
        return false;
    }

    /** Test hook: the target's name, or null when the card is hidden. */
    public String shownForTest() { return target == null ? null : name; }
}
