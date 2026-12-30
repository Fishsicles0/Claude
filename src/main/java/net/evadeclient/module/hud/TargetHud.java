package net.evadeclient.module.hud;

import net.evadeclient.hud.HudDraw;
import net.evadeclient.module.HudElementModule;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.NumberSetting;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.numbers.StyledFormat;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.ReadOnlyScoreInfo;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.Team;

import java.util.Locale;

/**
 * Target HUD: a card with the player you're fighting: face, name, how far away they are and the armour they wear.
 *
 * <p>It only repeats what is on your screen anyway, so it gives nobody an edge. The card goes away while the player is
 * behind a wall or invisible, a name the server hides is left out, armour shows without its durability, and health
 * shows only when the server itself puts it under player names (and only as close as the game shows it there). Evade
 * never works a player's health out by itself.
 */
public class TargetHud extends HudElementModule {
    private static final int FACE = 24, PAD = 5, SAMPLE_ARMOR = 4;
    /** Vanilla draws the score under a name up to this far away. */
    private static final double SCORE_RANGE_SQ = 100;
    /** How long a player may be out of sight before the card goes: short, so passing a fence post doesn't flicker. */
    private static final int HIDDEN_TICKS = 5;

    public final NumberSetting keepFor = add(new NumberSetting("Keep For", 5, 1, 15, 0.5)
            .describe("Seconds the card stays after the last hit between you and that player."));
    public final BooleanSetting showDistance = add(new BooleanSetting("Show Distance", true)
            .describe("How many blocks away the player is."));
    public final BooleanSetting showArmor = add(new BooleanSetting("Show Armor", true)
            .describe("The armor pieces the player is wearing, without their durability."));
    public final BooleanSetting showHealth = add(new BooleanSetting("Show Server Health", true)
            .describe("Repeats the health a server shows under player names. Nothing appears on servers that don't show it."));

    private AbstractClientPlayer target;
    private long lastHit;
    private int hiddenFor;

    public TargetHud() {
        super("Target HUD", "The player you're fighting: name, distance and armor, only while you can see them.", 4, 160);
    }

    /** The player on the card right now, or null. */
    public Player target() { return target; }

    @Override
    protected void onDisable() { target = null; }

    @Override
    public void onAttack(Entity e) {
        if (e instanceof AbstractClientPlayer p) fight(p);
    }

    /** A player who hits you takes the card when it's free, and keeps it when it's theirs. */
    @Override
    public void onServerPacket(Packet<?> packet) {
        if (!(packet instanceof ClientboundDamageEventPacket p) || !isEnabled() || mc.player == null || mc.level == null) return;
        if (p.entityId() != mc.player.getId()) return;
        if (mc.level.getEntity(p.sourceCauseId()) instanceof AbstractClientPlayer by && (target == null || target == by)) fight(by);
    }

    private void fight(AbstractClientPlayer p) {
        if (p == mc.player || !canSee(p)) return;
        target = p;
        lastHit = System.nanoTime();
        hiddenFor = 0;
    }

    @Override
    public void onTick() {
        AbstractClientPlayer t = target;
        if (t == null) return;
        if (mc.player == null || t.level() != mc.level || t.isRemoved() || !t.isAlive()
                || System.nanoTime() - lastHit > keepFor.get() * 1e9) {
            target = null;
            return;
        }
        hiddenFor = canSee(t) ? 0 : hiddenFor + 1;
        if (hiddenFor > HIDDEN_TICKS) target = null;
    }

    private static boolean canSee(LivingEntity e) {
        return mc.player != null && !e.isInvisibleTo(mc.player) && mc.player.hasLineOfSight(e);
    }

    /** The player's name as the server shows it, or a plain "Player" when their team hides it from you. */
    static Component name(Player p) {
        Team team = p.getTeam(), mine = mc.player == null ? null : mc.player.getTeam();
        boolean shown = team == null || switch (team.getNameTagVisibility()) {
            case ALWAYS -> true;
            case NEVER -> false;
            case HIDE_FOR_OTHER_TEAMS -> mine != null && team.isAlliedTo(mine);
            case HIDE_FOR_OWN_TEAM -> mine == null || !team.isAlliedTo(mine);
        };
        return shown ? p.getDisplayName() : Component.literal("Player");
    }

    /** What the server writes under this player's name ("18 health"), or null when it shows nothing there. */
    public static Component serverHealth(Player p) {
        if (mc.player == null || mc.player.distanceToSqr(p) >= SCORE_RANGE_SQ) return null;
        Scoreboard sb = p.level().getScoreboard();
        Objective o = sb.getDisplayObjective(DisplaySlot.BELOW_NAME);
        if (o == null) return null;
        ReadOnlyScoreInfo score = sb.getPlayerScoreInfo(p, o);
        if (score == null) return null; // the server keeps no number for them (an NPC, say)
        return Component.empty().append(score.formatValue(o.numberFormatOrDefault(StyledFormat.NO_STYLE)))
                .append(" ").append(o.getDisplayName());
    }

    @Override
    public void render(GuiGraphics ctx, int left, int top, boolean preview) {
        AbstractClientPlayer t = target;
        if (t == null && preview) t = mc.player;
        if (t == null || mc.player == null) {
            empty = true;
            return;
        }
        boolean sample = t == mc.player, smooth = smoothFont.get();
        Component name = trimmed(sample ? HudDraw.styled("Player", smooth) : withFont(name(t), smooth));
        String distance = !showDistance.get() ? null
                : String.format(Locale.ROOT, "%.1f blocks", sample ? 3.0 : mc.player.distanceTo(t));
        Component health = !showHealth.get() ? null : sample ? null : serverHealth(t);
        int lines = 1 + (distance == null ? 0 : 1) + (health == null ? 0 : 1);
        int textW = mc.font.width(name);
        if (distance != null) textW = Math.max(textW, HudDraw.width(distance, smooth));
        Component healthText = health == null ? null : trimmed(withFont(health, smooth));
        if (healthText != null) textW = Math.max(textW, mc.font.width(healthText));

        int head = Math.max(FACE, lines * 11 - 2);
        width = Math.max(PAD * 2 + FACE + 6 + textW, showArmor.get() ? PAD * 2 + SAMPLE_ARMOR * 18 - 2 : 0);
        width = Math.max(width, 96); // steady while names and distances change
        height = PAD * 2 + head + (showArmor.get() ? 20 : 0);
        if (background.get()) Theme.hudBox(ctx, left, top, width, height);

        PlayerFaceRenderer.draw(ctx, t.getSkin(), left + PAD, top + PAD + (head - FACE) / 2, FACE);
        int tx = left + PAD + FACE + 6, ty = top + PAD + (head - (lines * 11 - 2)) / 2;
        HudDraw.shadowed(ctx, mc.font, name, tx, ty, 0xFFFFFFFF);
        if (distance != null) HudDraw.shadowed(ctx, mc.font, HudDraw.styled(distance, smooth), tx, ty += 11, Tokens.N800);
        if (healthText != null) HudDraw.shadowed(ctx, mc.font, healthText, tx, ty + 11, 0xFFFFFFFF);

        if (showArmor.get()) {
            int x = left + PAD, y = top + PAD + head + 4;
            for (EquipmentSlot slot : HudDraw.ARMOR_TOP_DOWN) {
                ItemStack s = t.getItemBySlot(slot);
                if (s.isEmpty()) Theme.round(ctx, x + 3, y + 3, x + 13, y + 13, 0x30FFFFFF, Theme.R_XS);
                else ctx.renderItem(s, x, y);
                x += 18;
            }
        }
    }

    /** {@code c} (with its colours) in the HUD's font. */
    private static Component withFont(Component c, boolean smooth) {
        return smooth ? c.copy().withStyle(s -> s.withFont(smoothStyle().getFont())) : c;
    }

    private static Component trimmed(Component c) {
        if (mc.font.width(c) <= 140) return c;
        return Component.literal(mc.font.plainSubstrByWidth(c.getString(), 132) + "…").withStyle(c.getStyle());
    }
}
