package net.evadeclient.module.hud;

import net.evadeclient.api.ApiTeamStatus;
import net.evadeclient.api.ApiTeamStatus.Mate;
import net.evadeclient.gui.Motion;
import net.evadeclient.hud.HudDraw;
import net.evadeclient.map.MapDraw;
import net.evadeclient.module.HudElementModule;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ModeSetting;
import net.evadeclient.setting.NumberSetting;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Team HUD: your team mates with their health, class, how far away they are and an arrow towards them, on servers that
 * share it (see {@link ApiTeamStatus}). Only what the server sends about your own team; nothing on other servers.
 *
 * <p>A row is a face, the name and where they are over a slim bar cut into hearts. Colour is kept for what needs you:
 * the bar is green, amber from half health and red from a quarter, when the whole row lights up; lost health drains
 * away behind the bar, and a row only changes place when its health passes a quarter mark, gliding there.
 */
public class TeamHud extends HudElementModule {
    private static final int ROW = 19, SMALL_ROW = 11, FACE = 16, GAP = 6, SMALL_GAP = 2, PAD = 5, BAR = 4, WAY = 13;
    /** How long lost health stays visible before it drains, and how fast things ease (per second). */
    private static final long TRAIL_HOLD_MS = 350;
    private static final float EASE = 12f, TRAIL_EASE = 5f;
    private static final int GOLD = 0xFFFFD866;

    public final BooleanSetting showHealth = add(new BooleanSetting("Show Health", true).describe("Each team mate’s health, as a bar and a number."));
    public final ModeSetting healthAs = add(new ModeSetting("Health In", "Hearts", "Hearts", "Out Of 20").describe("The number beside the bar: hearts, or the same health out of 20."));
    public final ModeSetting showClass = add(new ModeSetting("Class", "Icon", "Icon", "Word", "Off")
            .describe("The class a server gives each team mate, such as Bard or Archer. A class without an icon shows as a word."));
    public final BooleanSetting showDistance = add(new BooleanSetting("Show Distance", true).describe("How far away they are, with an arrow pointing to them."));
    public final BooleanSetting showPing = add(new BooleanSetting("Show Ping", false).describe("Each team mate’s ping."));
    public final ModeSetting sort = add(new ModeSetting("Sort By", "Lowest Health", "Lowest Health", "Nearest", "Name")
            .describe("Who is at the top of the list."));
    public final NumberSetting most = add(new NumberSetting("Team Mates Shown", 8, 1, 16, 1).describe("The most team mates listed at once."));

    /** What a row shows while it eases to what the server last said. */
    private static final class Row {
        float health, trail, y;
        long hitAt;
    }

    private final Map<UUID, Row> rows = new HashMap<>();
    private long drawnAt;

    /** Class word to icon, made on first use: 26.x can't make items yet while the mods load. */
    private static final Map<String, Optional<ItemStack>> ICONS = new HashMap<>();

    private static final List<Mate> SAMPLE = List.of(
            new Mate(new UUID(0, 1), "Steve", 7, 20, 0, 38, "", new Vec3(40, 0, 25), null),
            new Mate(new UUID(0, 2), "Alex", 14, 20, 0, 24, "Bard", new Vec3(-12, 0, 6), null),
            new Mate(new UUID(0, 3), "Efe", 20, 20, 4, 61, "", new Vec3(3, 0, -160), null));

    public TeamHud() {
        super("Team HUD", "Your team mates’ health, ping, distance and direction, on servers that share them.", 4, 150);
        setEnabled(true);
    }

    @Override
    protected void onWorldLeft() { rows.clear(); }

    /** Team mates on the list now, in order. */
    public List<Mate> shown() { return ordered(ApiTeamStatus.mates()); }

    private List<Mate> ordered(List<Mate> in) {
        if (in.size() < 2) return in;
        List<Mate> l = new ArrayList<>(in);
        Comparator<Mate> name = Comparator.comparing(Mate::name, String.CASE_INSENSITIVE_ORDER);
        l.sort(switch (sort.get()) {
            // By quarters of health, so two team mates trading hits don't keep swapping places. The dead go last.
            case "Lowest Health" -> Comparator.<Mate>comparingInt(m -> m.health() <= 0 ? 9 : Mth.ceil(m.part() * 4)).thenComparing(name);
            case "Nearest" -> Comparator.<Mate>comparingDouble(this::distance).thenComparing(name);
            default -> name;
        });
        return l.size() > most.getInt() ? l.subList(0, most.getInt()) : l;
    }

    private double distance(Mate m) {
        Vec3 at = ApiTeamStatus.position(m, 1f);
        return at == null || mc.player == null ? Double.MAX_VALUE : at.distanceTo(mc.player.position());
    }

    /** Green, yellow from half, red from a quarter: the same colours as Evade's other bars. */
    public static int healthColor(float part) { return part > 0.5f ? Tokens.OK : part > 0.25f ? Tokens.WARN : Tokens.DANGER; }

    /** The item that stands for a class, or null for a word Evade doesn't know. */
    static ItemStack classIcon(String note) {
        if (ICONS.size() > 32) ICONS.clear(); // words come from the server
        return ICONS.computeIfAbsent(note, n -> Optional.ofNullable(switch (n.toLowerCase(Locale.ROOT)) {
            case "bard" -> Items.BLAZE_POWDER;
            case "archer" -> Items.BOW;
            case "rogue" -> Items.GOLDEN_SWORD;
            case "miner" -> Items.IRON_PICKAXE;
            case "mage" -> Items.AMETHYST_SHARD;
            case "diamond", "knight", "warrior" -> Items.DIAMOND_SWORD;
            default -> null;
        }).map(ItemStack::new)).orElse(null);
    }

    /** The chip behind a class icon: its own dark colour, so thin items stand out and classes differ at a glance. */
    private static int classColor(String note) {
        return switch (note.toLowerCase(Locale.ROOT)) {
            case "bard" -> 0xFF6B3410;
            case "archer" -> 0xFF86AD84;
            case "rogue" -> 0xFF5B2A7A;
            case "miner" -> 0xFF35507A;
            case "mage" -> 0xFF2B2350;
            default -> 0xFF1F5A60;
        };
    }

    private boolean word(Mate m, boolean small) {
        return !small && !m.note().isEmpty() && m.health() != 0
                && (showClass.is("Word") || showClass.is("Icon") && classIcon(m.note()) == null);
    }

    @Override
    public void render(GuiGraphics ctx, int left, int top, boolean preview) {
        List<Mate> list = shown();
        boolean sample = list.isEmpty();
        if (sample && preview) list = ordered(SAMPLE);
        if (list.isEmpty() || mc.player == null) {
            empty = true;
            rows.clear();
            return;
        }
        boolean small = compact.get(), bars = showHealth.get(), way = showDistance.get(), ping = showPing.get();
        int row = small ? SMALL_ROW : ROW, gap = small ? SMALL_GAP : GAP, pad = small ? 4 : PAD, face = small ? 8 : FACE;
        int nameW = 0;
        boolean icons = false;
        for (Mate m : list) {
            nameW = Math.max(nameW, mc.font.width(styled(m.name())) + (word(m, small) ? 4 + mc.font.width(styled(m.note())) : 0));
            icons |= showClass.is("Icon") && classIcon(m.note()) != null;
        }
        // Fixed columns: names decide the width, numbers never move it.
        boolean hearts = healthAs.is("Hearts");
        float iconW = iconSize(ctx);
        int chip = small ? 10 : (int) Math.ceil(iconW) + 2, iconCol = icons ? chip + 4 : 0;
        int hpW = mc.font.width(styledNum(hearts ? "10.5" : "20")) + 7, wayW = mc.font.width(styledNum("999m")) + WAY;
        int pingW = mc.font.width(styledNum("999ms")), deadW = mc.font.width(styled("Dead"));
        int top1 = nameW + iconCol + (ping ? pingW + 8 : 0) + (way ? wayW + 8 : 0);
        int body = small ? top1 + (bars ? Math.max(hpW, deadW) + 8 : 0) : Math.max(top1, bars ? 60 + 5 + hpW : deadW);
        width = pad * 2 + face + 5 + body;
        height = pad * 2 + list.size() * (row + gap) - gap;
        if (background.get()) Theme.hudBox(ctx, left, top, width, height);

        long now = System.currentTimeMillis();
        float dt = Mth.clamp((now - drawnAt) / 1000f, 0f, 0.1f);
        drawnAt = now;
        Motion.Level motion = Motion.level();
        float td = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        int x1 = left + pad + face + 5, x2 = left + width - pad;
        int soft = Theme.alpha(Theme.HUD_TEXT, 0.7f), faint = Tokens.OBSIDIAN[13];
        for (int i = 0; i < list.size(); i++) {
            Mate m = list.get(i);
            Row r = step(m, i * (row + gap), dt, now, motion);
            boolean dead = m.health() == 0, critical = m.health() > 0 && m.part() <= 0.25f;
            var pose = ctx.pose();
            pose.pushMatrix();
            pose.translate(0, Theme.snap(ctx, r.y));
            int y = top + pad;
            // Without the panel each row keeps a light backing: names and numbers have to hold up against the sky.
            if (!background.get()) Theme.round(ctx, left + 2, y - 1, left + width - 2, y + row + 1, 0x66000000, 3);
            if (bars && critical) {
                float pulse = motion == Motion.Level.FULL ? 0.5f + 0.5f * Mth.sin((now % 900) / 900f * Mth.TWO_PI) : 1f;
                Theme.round(ctx, left + 2, y - 1, left + width - 2, y + row + 1, Theme.alpha(Tokens.DANGER, 0.16f + 0.14f * pulse), 3);
            }
            face(ctx, m, left + pad, y + (row - face) / 2, face, dead);
            int ty = small ? y + 1 : y;
            Component n = styled(m.name());
            HudDraw.shadowed(ctx, mc.font, n, x1, ty, dead ? faint : Theme.HUD_TEXT);
            int nx = x1 + mc.font.width(n) + 4;
            ItemStack icon = icons && !dead ? classIcon(m.note()) : null;
            if (icon != null) {
                Theme.round(ctx, nx, ty + 4 - chip / 2, nx + chip, ty + 4 - chip / 2 + chip, classColor(m.note()), 2);
                icon(ctx, icon, nx + (chip - iconW) / 2f, ty + 4 - iconW / 2f, iconW);
            }
            else if (word(m, small)) HudDraw.shadowed(ctx, mc.font, styled(m.note()), nx, ty, soft);
            int x = x2;
            if (way) {
                if (!dead) way(ctx, m, sample, x, ty, td);
                x -= wayW + 8;
            }
            if (small && bars) {
                if (dead) right(ctx, styled("Dead"), x, ty, Tokens.DANGER);
                else if (m.health() > 0) hp(ctx, m, hearts, x, ty);
                x -= Math.max(hpW, deadW) + 8;
            }
            if (ping && m.ping() >= 0) right(ctx, styledNum(m.ping() + "ms"), x, ty, soft);
            if (!small && dead) HudDraw.shadowed(ctx, mc.font, styled("Dead"), x1, y + 11, Tokens.DANGER);
            else if (bars && m.health() > 0) {
                if (small) health(ctx, m, r, x1, y + row - 1, x2, 1);
                else {
                    hp(ctx, m, hearts, x2, y + 11);
                    health(ctx, m, r, x1, y + 13, x2 - hpW - 5, BAR);
                }
            }
            pose.popMatrix();
        }
        if (rows.size() > list.size()) {
            List<Mate> on = list;
            rows.keySet().removeIf(id -> on.stream().noneMatch(m -> m.id().equals(id)));
        }
    }

    /** Moves a row's shown health, its trail and its place one frame on. */
    private Row step(Mate m, float y, float dt, long now, Motion.Level motion) {
        float part = m.part();
        Row r = rows.get(m.id());
        if (r == null) {
            rows.put(m.id(), r = new Row());
            r.health = r.trail = part;
            r.y = y;
            return r;
        }
        if (motion == Motion.Level.OFF) {
            r.health = r.trail = part;
            r.y = y;
            return r;
        }
        if (part < r.health - 0.001f) { // a hit shows at once; what it took stays a moment behind the bar
            r.trail = Math.max(r.trail, r.health);
            r.health = part;
            r.hitAt = now;
        } else r.health = ease(r.health, part, EASE, dt);
        if (now - r.hitAt > TRAIL_HOLD_MS || r.trail < r.health) r.trail = Math.max(r.health, ease(r.trail, r.health, TRAIL_EASE, dt));
        r.y = motion == Motion.Level.FULL ? ease(r.y, y, EASE, dt) : y;
        return r;
    }

    private static float ease(float from, float to, float speed, float dt) {
        float v = to + (from - to) * (float) Math.exp(-speed * dt);
        return Math.abs(v - to) < 0.002f ? to : v;
    }

    /** The health bar: a dark track cut at every heart, what was just lost, what is left, golden hearts on top. */
    private static void health(GuiGraphics ctx, Mate m, Row r, int x1, int y, int x2, int h) {
        int w = x2 - x1, color = healthColor(m.part());
        float end = Math.max(1f, w * r.health), trail = w * r.trail;
        Theme.round(ctx, x1, y, x2, y + h, 0x8C000000, 1);
        if (trail > end) strip(ctx, x1, y, end, trail, h, Theme.alpha(0xFFFFFFFF, 0.9f));
        strip(ctx, x1, y, 0, end, h, color);
        if (h < 3) return;
        strip(ctx, x1, y, 0, end, 1, Theme.lerpColor(color, 0xFFFFFFFF, 0.35f));
        if (m.absorption() > 0) strip(ctx, x1, y, 0, w * Math.min(1f, m.absorption() / m.max()), 2, GOLD);
        float px = 1f / Math.max(1f, Theme.deviceScale(ctx));
        int cuts = Math.round(m.max() / 2f);
        if (cuts > 1 && cuts <= 20) for (int k = 1; k < cuts; k++) {
            float at = Theme.snap(ctx, w * k / (float) cuts);
            strip(ctx, x1, y, at, at + px, h, 0xA6000000);
        }
    }

    /** A strip from {@code from} to {@code to} pixels right of x, to the device pixel (whole units would jump on a slim bar). */
    private static void strip(GuiGraphics ctx, int x, int y, float from, float to, int h, int color) {
        float k = Math.max(1f, Theme.deviceScale(ctx));
        int a = Math.round(from * k), b = Math.round(to * k);
        if (b <= a) return;
        var pose = ctx.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.scale(1f / k, 1f);
        Theme.fill(ctx, a, 0, b, h, color);
        pose.popMatrix();
    }

    /** Health as the hearts bar counts it (points rounded up), golden hearts added. */
    public static String hp(Mate m, boolean hearts) {
        int points = Mth.ceil(m.health() + m.absorption());
        return !hearts ? String.valueOf(points) : points % 2 == 0 ? String.valueOf(points / 2) : points / 2 + ".5";
    }

    /** The number and a small heart, both ending at {@code x}. */
    private void hp(GuiGraphics ctx, Mate m, boolean hearts, int x, int y) {
        int c = m.absorption() > 0 ? GOLD : healthColor(m.part());
        heart(ctx, x - 5, y + 2, c);
        right(ctx, styledNum(hp(m, hearts)), x - 7, y, m.part() <= 0.25f ? Theme.lerpColor(c, 0xFFFFFFFF, 0.45f) : Theme.HUD_TEXT);
    }

    private static void heart(GuiGraphics ctx, int x, int y, int c) {
        Theme.fill(ctx, x, y, x + 2, y + 1, c);
        Theme.fill(ctx, x + 3, y, x + 5, y + 1, c);
        Theme.fill(ctx, x, y + 1, x + 5, y + 3, c);
        Theme.fill(ctx, x + 1, y + 3, x + 4, y + 4, c);
        Theme.fill(ctx, x + 2, y + 4, x + 3, y + 5, c);
    }

    /** About a line of text high, in whole steps of the item's own 16 pixels so it stays sharp. */
    static float iconSize(GuiGraphics ctx) {
        float k = Math.max(1f, Theme.deviceScale(ctx));
        return k < 1.5f ? 10f : 16f * Math.max(1, Math.round(10f * k / 16f)) / k;
    }

    static void icon(GuiGraphics ctx, ItemStack item, float x, float y, float size) {
        var pose = ctx.pose();
        pose.pushMatrix();
        pose.translate(Theme.snap(ctx, x), Theme.snap(ctx, y));
        pose.scale(size / 16f, size / 16f);
        ctx.renderItem(item, 0, 0);
        pose.popMatrix();
    }

    private void right(GuiGraphics ctx, Component c, int x, int y, int color) {
        HudDraw.shadowed(ctx, mc.font, c, x - mc.font.width(c), y, color);
    }

    /** The face from the tab list; a team mate the client hasn't got a skin for gets the game's default one. */
    static void face(GuiGraphics ctx, Mate m, int x, int y, int size, boolean dead) {
        PlayerInfo info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(m.id());
        PlayerFaceRenderer.draw(ctx, info != null ? info.getSkin() : DefaultPlayerSkin.get(m.id()), x, y, size);
        if (dead) ctx.fill(x, y, x + size, y + size, 0xA0000000);
    }

    /** Distance and an arrow, up being straight ahead; the dimension's name for someone who isn't in yours. */
    private void way(GuiGraphics ctx, Mate m, boolean sample, int x, int y, float td) {
        Vec3 me = mc.player.getPosition(td), at = sample ? me.add(m.at()) : ApiTeamStatus.position(m, td);
        if (at == null) {
            if (m.at() != null) right(ctx, styled(dimension(m.dimension())), x, y, Theme.alpha(Theme.HUD_TEXT, 0.7f));
            return;
        }
        double dx = at.x - me.x, dz = at.z - me.z;
        int d = (int) Math.round(Math.sqrt(dx * dx + dz * dz));
        // A support class sees who its effects reach: those in range in the team's colour, the others dimmer.
        double range = sample ? 0 : ApiTeamStatus.range();
        boolean near = range <= 0 || at.distanceToSqr(me) <= range * range;
        int color = near ? ApiTeamStatus.color() : Theme.alpha(Theme.HUD_TEXT, 0.6f);
        right(ctx, styledNum(d > 999 ? String.format(Locale.ROOT, "%.1fk", d / 1000.0) : d + "m"), x - 13, y, range > 0 ? color : Theme.alpha(Theme.HUD_TEXT, 0.85f));
        if (d < 2) return;
        // The angle from where you look, clockwise.
        float yaw = mc.gameRenderer.getMainCamera().yRot() * Mth.DEG_TO_RAD;
        double ahead = -Math.sin(yaw) * dx + Math.cos(yaw) * dz, side = -Math.cos(yaw) * dx - Math.sin(yaw) * dz;
        double len = Math.max(1e-6, Math.hypot(ahead, side));
        dart(ctx, x - 5f, y + 4f, (float) (side / len), (float) (-ahead / len), color);
    }

    private static void dart(GuiGraphics ctx, float cx, float cy, float dx, float dy, int color) {
        float qx = -dy, qy = dx;
        MapDraw.quad(ctx, cx + dx * 5f, cy + dy * 5f, cx - dx * 3.5f + qx * 3.75f, cy - dy * 3.5f + qy * 3.75f,
                cx - dx * 1.5f, cy - dy * 1.5f, cx - dx * 3.5f - qx * 3.75f, cy - dy * 3.5f - qy * 3.75f, color);
    }

    private static String dimension(String id) {
        return id == null ? "" : id.endsWith("the_nether") ? "Nether" : id.endsWith("the_end") ? "End" : id.endsWith("overworld") ? "World" : "Away";
    }
}
