package net.evadeclient.module.hud;

import net.evadeclient.api.ApiTeamStatus;
import net.evadeclient.api.ApiTeamStatus.Mate;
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
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Team HUD: your team mates with their health, ping, how far away they are and an arrow towards them, on servers that
 * share it (see {@link ApiTeamStatus}). Only what the server sends about your own team; nothing on other servers.
 */
public class TeamHud extends HudElementModule {
    private static final int ROW = 22, FACE = 16, PAD = 5;

    public final BooleanSetting showHealth = add(new BooleanSetting("Show Health", true).describe("Each team mate's health, as a bar and a number."));
    public final BooleanSetting showDistance = add(new BooleanSetting("Show Distance", true).describe("How far away they are, with an arrow pointing to them."));
    public final BooleanSetting showPing = add(new BooleanSetting("Show Ping", false).describe("Each team mate's ping."));
    public final ModeSetting sort = add(new ModeSetting("Sort By", "Lowest Health", "Lowest Health", "Nearest", "Name")
            .describe("Who is at the top of the list."));
    public final NumberSetting most = add(new NumberSetting("Team Mates Shown", 8, 1, 16, 1).describe("The most team mates listed at once."));

    private static final List<Mate> SAMPLE = List.of(
            new Mate(new UUID(0, 1), "Steve", 7, 20, 0, 38, "", new Vec3(40, 0, 25), null),
            new Mate(new UUID(0, 2), "Alex", 14, 20, 0, 24, "Bard", new Vec3(-12, 0, 6), null),
            new Mate(new UUID(0, 3), "Efe", 20, 20, 4, 61, "", new Vec3(3, 0, -160), null));

    public TeamHud() {
        super("Team HUD", "Your team mates' health, ping, distance and direction, on servers that share them.", 4, 150);
        setEnabled(true);
    }

    /** Team mates on the list now, in order. */
    public List<Mate> shown() { return ordered(ApiTeamStatus.mates()); }

    private List<Mate> ordered(List<Mate> in) {
        if (in.size() < 2) return in;
        List<Mate> l = new ArrayList<>(in);
        Comparator<Mate> name = Comparator.comparing(Mate::name, String.CASE_INSENSITIVE_ORDER);
        l.sort(switch (sort.get()) {
            // Someone without health to show (dead, or the server keeps it back) goes last.
            case "Lowest Health" -> Comparator.<Mate>comparingDouble(m -> m.health() <= 0 ? 2 : m.part()).thenComparing(name);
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

    @Override
    public void render(GuiGraphics ctx, int left, int top, boolean preview) {
        List<Mate> list = shown();
        boolean sample = list.isEmpty();
        if (sample && preview) list = ordered(SAMPLE);
        if (list.isEmpty() || mc.player == null) {
            empty = true;
            return;
        }
        boolean small = compact.get();
        int row = small ? 12 : ROW, face = small ? 9 : FACE, pad = small ? 3 : PAD;
        int nameW = 0;
        for (Mate m : list) nameW = Math.max(nameW, nameWidth(m));
        boolean bars = showHealth.get(), way = showDistance.get(), ping = showPing.get();
        int hpW = mc.font.width(styledNum("20")), wayW = mc.font.width(styledNum("999m")) + 11, pingW = mc.font.width(styledNum("999ms"));
        // Fixed columns: names decide the width, numbers never move it.
        int textW = nameW + (way ? wayW + 8 : 0) + (small && bars ? hpW + 6 : 0) + (small && ping ? pingW + 6 : 0);
        if (!small) textW = Math.max(textW, (bars ? hpW + 60 : 0) + (ping ? pingW + 8 : 0));
        width = pad * 2 + face + 6 + textW;
        height = pad * 2 + list.size() * row - (small ? 3 : ROW - FACE);
        if (background.get()) Theme.hudBox(ctx, left, top, width, height);

        float td = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        int right = left + width - pad, tx = left + pad + face + 6, y = top + pad;
        for (Mate m : list) {
            boolean dead = m.health() == 0;
            face(ctx, m, left + pad, y, face, dead);
            name(ctx, m, tx, y + (small || !bars && !ping ? (face - 8) / 2 : 0), dead);
            int numY = y + (small ? (face - 8) / 2 : 0), x = right;
            if (way) {
                way(ctx, m, sample, x, numY, td);
                x -= wayW + 6;
            }
            if (small && ping) {
                if (m.ping() >= 0) right(ctx, m.ping() + "ms", x, numY, Tokens.OBSIDIAN[13]);
                x -= pingW + 6;
            }
            if (small) {
                if (bars && m.health() >= 0) right(ctx, hp(m), x, numY, healthColor(m.part()));
            } else {
                int by = y + 10, end = right;
                if (ping) {
                    if (m.ping() >= 0) right(ctx, m.ping() + "ms", end, by - 1, Tokens.OBSIDIAN[13]);
                    end -= pingW + 8;
                }
                if (bars && m.health() >= 0) {
                    right(ctx, hp(m), end, by - 1, healthColor(m.part()));
                    HudDraw.bar(ctx, tx, by + 2, end - hpW - 5 - tx, 3, m.part(), healthColor(m.part()));
                }
            }
            y += row;
        }
    }

    /** Health as the hearts bar counts it (rounded up), golden hearts added. */
    static String hp(Mate m) { return String.valueOf(Mth.ceil(m.health() + m.absorption())); }

    private int nameWidth(Mate m) {
        return mc.font.width(styled(m.name())) + (m.note().isEmpty() ? 0 : 4 + mc.font.width(styled(m.note())));
    }

    /** The name and, dimmer, the server's word for them. */
    private void name(GuiGraphics ctx, Mate m, int x, int y, boolean dead) {
        Component n = styled(m.name());
        HudDraw.shadowed(ctx, mc.font, n, x, y, dead ? Tokens.OBSIDIAN[13] : Theme.HUD_TEXT);
        if (!m.note().isEmpty()) HudDraw.shadowed(ctx, mc.font, styled(m.note()), x + mc.font.width(n) + 4, y, Tokens.OBSIDIAN[13]);
    }

    private void right(GuiGraphics ctx, String s, int x, int y, int color) {
        Component c = styledNum(s);
        HudDraw.shadowed(ctx, mc.font, c, x - mc.font.width(c), y, color);
    }

    /** The face from the tab list; a team mate the client hasn't got a skin for gets the game's default one. */
    private static void face(GuiGraphics ctx, Mate m, int x, int y, int size, boolean dead) {
        PlayerInfo info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(m.id());
        PlayerFaceRenderer.draw(ctx, info != null ? info.getSkin() : DefaultPlayerSkin.get(m.id()), x, y, size);
        if (dead) ctx.fill(x, y, x + size, y + size, 0xA0000000);
    }

    /** Distance and an arrow, up being straight ahead; the dimension's name for someone who isn't in yours. */
    private void way(GuiGraphics ctx, Mate m, boolean sample, int x, int y, float td) {
        Vec3 me = mc.player.getPosition(td), at = sample ? me.add(m.at()) : ApiTeamStatus.position(m, td);
        if (at == null) {
            if (m.at() != null) right(ctx, dimension(m.dimension()), x, y, Tokens.OBSIDIAN[13]);
            return;
        }
        double dx = at.x - me.x, dz = at.z - me.z;
        int d = (int) Math.round(Math.sqrt(dx * dx + dz * dz));
        right(ctx, d > 999 ? String.format(java.util.Locale.ROOT, "%.1fk", d / 1000.0) : d + "m", x - 11, y, Theme.HUD_TEXT);
        if (d < 2) return;
        // The angle from where you look, clockwise.
        float yaw = mc.gameRenderer.getMainCamera().yRot() * Mth.DEG_TO_RAD;
        double ahead = -Math.sin(yaw) * dx + Math.cos(yaw) * dz, side = -Math.cos(yaw) * dx - Math.sin(yaw) * dz;
        double len = Math.max(1e-6, Math.hypot(ahead, side));
        dart(ctx, x - 4f, y + 3.5f, (float) (side / len), (float) (-ahead / len), ApiTeamStatus.color());
    }

    private static void dart(GuiGraphics ctx, float cx, float cy, float dx, float dy, int color) {
        float qx = -dy, qy = dx;
        MapDraw.quad(ctx, cx + dx * 4f, cy + dy * 4f, cx - dx * 3f + qx * 3f, cy - dy * 3f + qy * 3f,
                cx - dx * 1.2f, cy - dy * 1.2f, cx - dx * 3f - qx * 3f, cy - dy * 3f - qy * 3f, color);
    }

    private static String dimension(String id) {
        return id == null ? "" : id.endsWith("the_nether") ? "Nether" : id.endsWith("the_end") ? "End" : id.endsWith("overworld") ? "World" : "Away";
    }
}
