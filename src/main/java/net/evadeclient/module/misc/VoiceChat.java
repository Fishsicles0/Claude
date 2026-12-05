package net.evadeclient.module.misc;

import net.evadeclient.EvadeClient;
import net.evadeclient.command.CommandManager;
import net.evadeclient.mixin.KeyBindingAccessor;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.setting.StatusSetting;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

/**
 * Shortcut to Simple Voice Chat (by henkelmax), which the Evade Installer downloads from Modrinth.
 * Evade has no voice code of its own; this only shows status and opens Simple Voice Chat's menu.
 */
public class VoiceChat extends Module {
    private static final Identifier SVC_CHANNEL = Identifier.fromNamespaceAndPath("voicechat", "request_secret");

    public final StatusSetting status = add((StatusSetting) new StatusSetting("Voice Chat", VoiceChat::statusLabel,
            "click: voice menu").onClick(VoiceChat::openMenu)
            .describe("Whether this server supports Simple Voice Chat. Click to open its menu."));

    public VoiceChat() {
        super("Voice Chat", "Opens Simple Voice Chat and shows if this server supports it.", Category.MISC);
        setVisible(false);
    }

    public static boolean installed() { return FabricLoader.getInstance().isModLoaded("voicechat"); }

    /** Does the server we're on run Simple Voice Chat? */
    public static boolean serverHasVoice() {
        try { return installed() && ClientPlayNetworking.canSend(SVC_CHANNEL); } catch (Exception e) { return false; }
    }

    private static String statusLabel() {
        if (!installed()) return "Not installed";
        if (EvadeClient.mc().getConnection() == null) return "Ready";
        return serverHasVoice() ? "On this server" : "Not on this server";
    }

    /**
     * Open Simple Voice Chat's menu by pressing its own "Voice Chat Menu" key binding, and only that binding (its
     * public API has no way to open the menu). Simple Voice Chat opens it on its next tick, after its own checks.
     */
    public static void openMenu() {
        var mc = EvadeClient.mc();
        KeyMapping menu = null;
        if (mc.options != null) for (KeyMapping k : mc.options.keyMappings) if ("key.voice_chat".equals(k.getName())) menu = k;
        if (menu == null) {
            CommandManager.print("§7Voice chat isn't installed. Run the Evade Installer with §cVoice chat§7 on to add Simple Voice Chat.");
            return;
        }
        if (menu.isUnbound()) {
            CommandManager.print("§7Bind Simple Voice Chat's §cVoice Chat Menu§7 key in Options > Controls first.");
            return;
        }
        if (!(menu instanceof KeyBindingAccessor press)) {
            // Never press the key itself: that would also press every other binding on it (cinematic camera, ...).
            CommandManager.print("§7Press §c" + menu.getTranslatedKeyMessage().getString() + "§7 to open the voice chat menu.");
            return;
        }
        if (mc.screen != null) mc.setScreen(null);
        press.evade$setTimesPressed(press.evade$getTimesPressed() + 1);
    }

    @Override
    public void toggle() { openMenu(); } // clicking the card opens the voice menu rather than toggling anything
}
