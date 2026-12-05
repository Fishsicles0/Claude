package net.evadeclient.gui;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.client.ClientSettings;
import net.evadeclient.util.LauncherBridge;
import net.evadeclient.util.Notifications;
import net.evadeclient.gui.kit.Button;
import net.evadeclient.gui.kit.Paint;
import net.evadeclient.util.Icons;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.SafetyScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.client.multiplayer.resolver.ServerAddress;

/**
 * Shown on the title screen when the player clicked Join (a server) or Continue (a world) in the Evade Launcher a
 * moment ago: "Join X? (requested from the launcher)" with Cancel and Join. Nothing connects until the player clicks
 * Join here (never automatically); Cancel or Escape goes back to the title screen.
 */
public final class LauncherJoinScreen extends EvadeDialog {
    private final LauncherBridge.Request request;
    private boolean done;

    public LauncherJoinScreen(Screen parent, LauncherBridge.Request request) {
        super((request.world() ? "Open " : "Join ") + request.name(), parent);
        this.request = request;
    }

    @Override protected int prefWidth() { return 400; }
    @Override protected int prefHeight() { return 172; }
    @Override protected String titleIcon() { return request.world() ? "map" : "server"; }
    @Override protected String heading() { return (request.world() ? "Open " : "Join ") + request.name() + "?"; }

    public LauncherBridge.Request request() { return request; }

    @Override
    protected void init() {
        frame();
        action("Cancel", Button.Variant.SECONDARY, this::onClose);
        action(request.world() ? "Open world" : "Join server", Button.Variant.PRIMARY, this::go);
    }

    private void go() {
        if (done || minecraft == null) return;
        done = true;
        if (request.world()) {
            if (!minecraft.getLevelSource().levelExists(request.target())) {
                Notifications.push("Evade Launcher", "World \"" + request.name() + "\" isn’t in this instance", false);
                minecraft.setScreen(parent);
                return;
            }
            minecraft.createWorldOpenFlows().openWorld(request.target(), () -> minecraft.setScreen(parent));
            return;
        }
        if (!minecraft.allowsMultiplayer()) {
            Notifications.push("Evade Launcher", "Multiplayer is turned off for this account", false);
            minecraft.setScreen(parent);
            return;
        }
        if (!minecraft.options.skipMultiplayerWarning) {
            minecraft.setScreen(new SafetyScreen(parent));
            return;
        }
        ServerData info = null;
        try {
            ServerList list = new ServerList(minecraft);
            list.load();
            info = list.get(request.target());
        } catch (RuntimeException e) {
            EvadeClient.LOG.warn("Launcher join couldn’t read the server list", e);
        }
        if (info == null) info = new ServerData(request.name(), request.target(), ServerData.Type.OTHER);
        ConnectScreen.startConnecting(new JoinMultiplayerScreen(parent), minecraft, ServerAddress.parseString(request.target()), info, false, null);
    }

    @Override
    protected void renderBody(GuiGraphics ctx, int mx, int my) {
        int y = by;
        kit.text("Requested from the Evade Launcher", bx, y, Tokens.N800, Role.BODY);
        y += 16;
        if (!request.world()) {
            Paint.rect(ctx, bx, y, bx + bw, y + 22, Tokens.R_XS, Tokens.N150);
            Icons.draw(ctx, "server", bx + 6, y + 5, 12, Tokens.N700);
            kit.textCentredY(kit.ellipsize(request.target(), Role.BODY, bw - 30), bx + 24, y + 11, Tokens.N950, Role.BODY);
            y += 30;
        }
        note("info", Tokens.N600, "Nothing happens until you click " + (request.world() ? "Open world." : "Join server."), y);
    }

    @Override public void onClose() {
        done = true;
        if (minecraft != null) minecraft.setScreen(parent);
    }
}
