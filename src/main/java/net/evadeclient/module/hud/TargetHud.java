package net.evadeclient.module.hud;

import net.evadeclient.EvadeClient;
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
    private static final int FACE = 22, PAD = 4;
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
        super("Target HUD", "The player you're fighting: name, distance and armor, only while you can see them.", CENTER, -96);
    }

    @Override
    protected int extraPad() { return 1; }

    /** At its default spot it makes room for the Energy Bar when that one is up. */
    @Override
    public int resolveY(int screenH) {
        int own = super.resolveY(screenH);
        var energy = atDefaultSpot() && EvadeClient.modules != null ? EvadeClient.modules.get(EnergyBarHud.class) : null;
        if (energy == null || energy.drewNothing()) return own;
        int above = stackedAbove(energy, screenH);
        return above == Integer.MIN_VALUE ? own : Math.min(own, above);
    }

    /** The player on the card right now, or null. */
    public Player target() { return target; }

    @Override
    protected void onDisable() { target = null; }

    @Override
    protected void onWorldLeft() { target = null; }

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
        boolean sample = t == mc.player, smooth = smoothFont.get(), small = compact.get();
        Component name = trimmed(sample ? styled("Player") : withFont(name(t), smooth));
        String distance = !showDistance.get() ? null : String.format(Locale.ROOT, "%.1f m", sample ? 3.0 : mc.player.distanceTo(t));
        Component health = !showHealth.get() || sample ? null : serverHealth(t);
        if (health != null) health = trimmed(withFont(health, smooth));
        boolean gear = showArmor.get() && !small;
        int face = small ? 12 : FACE;
        int distW = distance == null ? 0 : mc.font.width(styledNum(distance)) + 8;
        // One line (name, distance) or two (health under them); compact puts the health where the distance was.
        int textW = Math.max(small ? 60 : 84, mc.font.width(name) + distW); // steady while names and distances change
        if (health != null) textW = Math.max(textW, mc.font.width(health));
        if (gear) textW = Math.max(textW, 4 * 17);
        int lines = health == null ? 1 : 2, head = Math.max(face, lines * 11 - 2);
        width = PAD + face + 6 + textW + PAD;
        height = PAD + head + (gear ? 20 : 0) + PAD;
        if (background.get()) Theme.hudBox(ctx, left, top, width, height);

        PlayerFaceRenderer.draw(ctx, t.getSkin(), left + PAD, top + PAD + (head - face) / 2, face);
        int tx = left + PAD + face + 6, right = left + width - PAD, ty = top + PAD + (head - (lines * 11 - 2)) / 2;
        HudDraw.shadowed(ctx, mc.font, name, tx, ty, Theme.HUD_TEXT);
        if (distance != null) {
            Component d = styledNum(distance);
            HudDraw.shadowed(ctx, mc.font, d, right - mc.font.width(d), ty, Tokens.OBSIDIAN[13]);
        }
        if (health != null) HudDraw.shadowed(ctx, mc.font, health, tx, ty + 11, Theme.HUD_TEXT);
        if (gear) {
            int x = tx, y = top + PAD + head + 3;
            for (EquipmentSlot slot : HudDraw.ARMOR_TOP_DOWN) {
                ItemStack s = t.getItemBySlot(slot);
                if (s.isEmpty()) Theme.round(ctx, x + 3, y + 3, x + 13, y + 13, Theme.alpha(0xFFFFFFFF, 0.10f), 2);
                else ctx.renderItem(s, x, y);
                x += 17;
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
