package net.evadeclient.gui.title;

import net.evadeclient.gui.Motion;
import net.evadeclient.gui.kit.PingBars;
import net.evadeclient.render.ui.UiShape;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import java.util.function.Consumer;

/**
 * One recent server on the main menu: favicon, name, players, and its ping as milliseconds and live bars. Hovering (or
 * keyboard focus) turns the bars into Join; clicking or Enter joins it. Narration reads "Join {name}" and the status.
 */
public class ServerRow extends AbstractButton implements TitleTip {
    private final RecentServers.Entry entry;
    private final Consumer<RecentServers.Entry> join;
    private final Intro intro;
    private final double delayMs;
    private final Motion.Spring hover = new Motion.Spring(0f);
    private long lastFrame = System.nanoTime();
    private String tip;
    private float plane;

    /** The tooltip (drawn by the screen; narrated as a hint). */
    public ServerRow tip(String t) { this.tip = t; return this; }

    @Override public String tip() { return tip; }

    /** Moves with parallax plane {@code depth} (see {@link TitleScene#planeX}). */
    public ServerRow plane(float depth) { this.plane = depth; return this; }
    private String name;
    private int nameFor = -1;
    private final String initial;
    private long pingFor = -1;
    private String pingText = "";

    public ServerRow(int x, int y, int w, int h, RecentServers.Entry entry, Consumer<RecentServers.Entry> join,
                     Intro intro, double delayMs) {
        super(x, y, w, h, Component.literal("Join " + entry.name()));
        this.entry = entry;
        String n = entry.name();
        this.initial = n.isEmpty() ? "?" : new String(Character.toChars(Character.toUpperCase(n.codePointAt(0))));
        this.join = join;
        this.intro = intro;
        this.delayMs = delayMs;
    }

    @Override
    public void onPress(InputWithModifiers input) {
        join.accept(entry);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput builder) {
        defaultButtonNarrationText(builder);
        builder.add(NarratedElementType.HINT, Component.literal(entry.status()));
    }

    @Override
    protected void renderContents(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        long nowNs = System.nanoTime();
        float dt = Math.min(0.1f, (nowNs - lastFrame) / 1e9f);
        lastFrame = nowNs;
        float in = intro.p(delayMs, 380);
        if (in <= 0.001f) return;
        boolean keyboardFocus = isFocused() && Minecraft.getInstance().getLastInputType().isKeyboard();
        boolean hot = active && (isHovered() || keyboardFocus);
        float h = Math.max(0f, Math.min(1f, Motion.spring(hover, hot ? 1f : 0f, Motion.SNAPPY, dt)));

        float base = Theme.fade;
        var m = ctx.pose();
        m.pushMatrix();
        try {
            Theme.fade = base * in * this.alpha;
            m.translate(Theme.snap(ctx, TitleScene.planeX(plane)), Theme.snap(ctx, (intro.moves() ? 8f * (1f - in) : 0f) + TitleScene.planeY(plane)));
            int x1 = getX(), y1 = getY(), x2 = x1 + getWidth(), y2 = y1 + getHeight();
            if (TitleArt.classic()) {
                TitleArt.bevel(ctx, x1, y1, x2, y2, Theme.lerpColor(0xFF6F6F6F, 0xFF8B8BA0, h), 0xFFA8A8A8, TitleArt.C_DARK, true, false);
            } else if (UiShape.available()) {
                UiShape.shape(x1, y1, x2, y2).radius(Tokens.R_MD)
                        .fill(Theme.lerpColor(Theme.alpha(Tokens.N200, 0.86f), Theme.alpha(Tokens.N300, 0.94f), h))
                        .border(Theme.alpha(0xFFFFFFFF, 0.08f + 0.05f * h), 1)
                        .rim(0.09f + 0.07f * h).rimAt(h > 0.01f ? mouseX - x1 : (x2 - x1) * 0.4f).draw(ctx);
            } else {
                Theme.round(ctx, x1, y1, x2, y2, Theme.lerpColor(Theme.alpha(Tokens.N200, 0.86f), Theme.alpha(Tokens.N300, 0.94f), h), 6);
                Theme.hairline(ctx, x1, y1, x2, y2, 0x1FFFFFFF, 6);
            }
            int fs = Math.min(24, getHeight() - 12);
            int fx = x1 + (getHeight() - fs) / 2, fy = y1 + (getHeight() - fs) / 2;
            Identifier fav = entry.favicon();
            if (fav != null) {
                ctx.blit(RenderPipelines.GUI_TEXTURED, fav, fx, fy, 0, 0, fs, fs, 64, 64, 64, 64, Theme.fa(active ? 0xFFFFFFFF : 0x80FFFFFF));
                Theme.hairline(ctx, fx, fy, fx + fs, fy + fs, 0x1FFFFFFF, 2);
            } else {
                // No picture from the server yet: its first letter, not the game's grey placeholder.
                Theme.round(ctx, fx, fy, fx + fs, fy + fs, Theme.alpha(0xFFFFFFFF, 0.07f), 4);
                TitleArt.textMid(ctx, initial, fx + (fs - TitleArt.width(initial, Role.STRONG)) / 2, fy + fs / 2f, Tokens.N800, Role.STRONG);
            }

            // Right: the ping, as a number and bars; Join takes their place on hover.
            var state = entry.info.state();
            boolean answered = state == net.minecraft.client.multiplayer.ServerData.State.SUCCESSFUL && entry.info.ping > 0;
            int cy = (y1 + y2) / 2, right = x2 - 12;
            if (entry.info.ping != pingFor) { pingFor = entry.info.ping; pingText = pingFor + " ms"; }
            int pingW = PingBars.WIDTH + (answered ? 6 + TitleArt.monoWidth(pingText, Role.SMALL) : 0);
            int joinW = TitleArt.width("Join", Role.STRONG) + 12;
            float still = Theme.fade;
            if (h < 0.99f) {
                Theme.fade = still * (1f - h);
                PingBars.draw(ctx, right - PingBars.WIDTH, cy, state, entry.info.ping);
                if (answered) TitleArt.monoMid(ctx, pingText, right - pingW, cy, TitleArt.onDark(Tokens.N800), Role.SMALL);
            }
            if (h > 0.01f) {
                Theme.fade = still * h;
                int jx = right - joinW + Math.round((1f - h) * -4f);
                TitleArt.textMid(ctx, "Join", jx, cy, Tokens.N950, Role.STRONG);
                TitleArt.icon(ctx, "chevron_r", right - 8, cy - 4, 8, Tokens.N950);
            }
            Theme.fade = still;

            int tx = fx + fs + 10, room = right - Math.max(pingW, joinW) - 10 - tx;
            if (room != nameFor) {
                name = TitleArt.ellipsize(entry.name(), Math.max(10, room), Role.STRONG);
                nameFor = room;
            }
            TitleArt.textMid(ctx, name, tx, cy - 6, TitleArt.onDark(active ? Tokens.N950 : Tokens.N600), Role.STRONG);
            TitleArt.textMid(ctx, TitleArt.ellipsize(entry.players(), Math.max(10, room), Role.SMALL), tx, cy + 7, TitleArt.onDark(Tokens.N700), Role.SMALL);
            if (keyboardFocus) TitleButton.focusRing(ctx, x1, y1, x2, y2, Tokens.R_MD, false);
        } finally {
            Theme.fade = base;
            m.popMatrix();
        }
    }
}
