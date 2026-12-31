package net.evadeclient.module.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.KeySetting;

/** Client-wide options, shown on the menu's Settings page. */
public class ClientSettings extends Module {
    public final KeySetting menuKey = add(new KeySetting("Menu Key", InputConstants.KEY_RSHIFT)
            .describe("The key that opens the Evade menu."));
    public final net.evadeclient.setting.StatusSetting help = add(new net.evadeclient.setting.StatusSetting("Help",
            () -> "FAQ, Discord, setup", "click: open").onClick(() -> mc.setScreen(new net.evadeclient.gui.HelpScreen(mc.screen)))
            .describe("Something wrong, or new here? The setup guide again, your keys, FPS Doctor, common questions and our Discord. Also: .support"));
    public final net.evadeclient.setting.ModeSetting guiStyle =
            add(new net.evadeclient.setting.ModeSetting("GUI Style", "Cards", "Cards", "List", "Compact")
                    .describe("How mods are laid out in the Evade menu: cards in two columns, a list, or a compact list."));
    public final net.evadeclient.setting.ModeSetting theme =
            add(new net.evadeclient.setting.ModeSetting("Theme", "Modern", net.evadeclient.util.Theme.PRESETS)
                    .describe("The colour preset for the Evade menu and its screens."));
    public final net.evadeclient.setting.ModeSetting accent =
            add(new net.evadeclient.setting.ModeSetting("Accent Color", net.evadeclient.util.Theme.OWN, net.evadeclient.util.ThemeStudio.accentOptions())
                    .describe("The highlight colour for selection marks, sliders and the main buttons. Theme uses the colour that comes with your theme. Pick Custom to choose your own in Custom Accent below."));
    public final net.evadeclient.setting.ColorSetting customAccent = add(new net.evadeclient.setting.ColorSetting("Custom Accent", 0xFFE11D2E)
            .opaque().describe("Any accent colour you like, used when Accent Color is Custom."));
    public final net.evadeclient.setting.ColorSetting windowColor = add(new net.evadeclient.setting.ColorSetting("Window Color", 0x00000000)
            .opaque().describe("The Evade menu’s background. Theme (the default) follows the Theme preset."));
    public final net.evadeclient.setting.ColorSetting cardColor = add(new net.evadeclient.setting.ColorSetting("Card Color", 0x00000000)
            .opaque().describe("Cards, rows and buttons in the Evade menu. Theme (the default) follows the Theme preset."));
    public final net.evadeclient.setting.ColorSetting textColor = add(new net.evadeclient.setting.ColorSetting("Text Color", 0x00000000)
            .opaque().describe("The menu’s main text; dimmer text is mixed from it. Theme (the default) follows the Theme preset."));
    public final net.evadeclient.setting.StatusSetting copyTheme = add(new net.evadeclient.setting.StatusSetting("Copy Theme Code",
            () -> net.evadeclient.util.ThemeStudio.export(this), "click: copy").onClick(() -> net.evadeclient.util.ThemeStudio.copy(this))
            .describe("Copies your theme (preset, accent and custom colours) as a short EVTH1: code to share."));
    public final net.evadeclient.setting.StatusSetting pasteTheme = add(new net.evadeclient.setting.StatusSetting("Paste Theme Code",
            () -> "from clipboard", "click: paste").onClick(() -> net.evadeclient.util.ThemeStudio.paste(this))
            .describe("Applies an EVTH1: theme code from your clipboard."));
    public final BooleanSetting smoothFont = add(new BooleanSetting("Smooth Font", true)
            .describe("Draw the Evade menu in Evade’s smooth font instead of the pixel font."));
    public final BooleanSetting autoHudScale = add(new BooleanSetting("Auto HUD Scale", true)
            .describe("Keeps Evade’s HUD widgets a sensible size whatever your GUI Scale, so they don’t cover the scoreboard on small screens."));
    public final net.evadeclient.setting.NumberSetting hudSize = add(new net.evadeclient.setting.NumberSetting("HUD Size", 100, 50, 200, 5)
            .describe("Makes every Evade HUD widget bigger or smaller at once, in percent."));
    public final BooleanSetting awayRecap = add(new BooleanSetting("While You Were Away", true)
            .describe("Back after a minute or more in another window: one toast says how many mentions, friend messages and requests you missed."));
    public final BooleanSetting joinHud = add(new BooleanSetting("Join Stacked Widgets", false)
            .describe("Text widgets stacked in one column share one panel, with square corners where they meet, instead of separate boxes. Evade, Solid and Obsidian backgrounds; no FPS cost."));
    public final BooleanSetting hudGrid = add(new BooleanSetting("HUD Editor Grid", false)
            .describe("Shows a grid in the HUD editor to line widgets up. Press G there to switch it."));
    public final net.evadeclient.setting.ModeSetting menuLanguage = add(new net.evadeclient.setting.ModeSetting("Menu Language", "Game Language", "Game Language", "English")
            .describe("Evade’s menus follow Minecraft’s language (Spanish, Portuguese, German, French, Polish and Russian so far). English keeps them in English."));
    public final BooleanSetting blur = add(new BooleanSetting("Blur Background", true)
            .describe("Blurs the game behind the Evade menu."));
    public final BooleanSetting livePreview = add(new BooleanSetting("Live Preview While Dragging", true)
            .describe("In a world, dragging a slider of a visual mod (Zoom, No Fog, Damage Tint, Crosshair...) fades the menu so you see the change in the game as you drag."));
    public final AnimationsSetting animations = add(new AnimationsSetting("Animations")
            .describe("Motion in the menus and HUD. Reduced keeps only short fades (no parallax, tilt or sliding); Off makes everything change instantly."));
    public final net.evadeclient.setting.ModeSetting density = add(new net.evadeclient.setting.ModeSetting("Density", "Dense", "Dense", "Comfortable")
            .describe("How tall list rows are in Evade’s redesigned screens: Dense fits more, Comfortable gives bigger targets."));
    public final net.evadeclient.setting.NumberSetting uiScale = add(new net.evadeclient.setting.NumberSetting("UI Scale", 100, 90, 130, 5)
            .describe("Makes Evade’s redesigned screens a little smaller or bigger than your GUI Scale, in percent."));
    public final BooleanSetting reduceTransparency = add(new BooleanSetting("Reduce Transparency", false)
            .describe("Solid panels instead of see-through glass, and no glow effects."));
    public final BooleanSetting highContrast = add(new BooleanSetting("High Contrast", false)
            .describe("Stronger borders and no glow, so every control stands out clearly."));
    public final net.evadeclient.setting.ModeSetting colourVision = add(new net.evadeclient.setting.ModeSetting("Color Vision", "Default", "Default", "Red-green safe", "Blue-yellow safe")
            .describe("Status colours (OK, warning, error, info) that stay easy to tell apart with colour blindness."));
    public final net.evadeclient.setting.ModeSetting glass = add(new net.evadeclient.setting.ModeSetting("Evade Glass", "Auto", "Auto", "Full", "Lite", "Off")
            .describe("The glass look of Evade’s menus. Full bends and frosts what is behind the glass; Lite is a lighter tinted glass for slower computers; Off uses solid panels. Auto picks for your computer. Reduce Transparency and High Contrast always turn it off."));
    public final BooleanSetting evadeToasts = add(new BooleanSetting("Evade Toasts", true)
            .describe("Shows the game’s and other mods' pop-up messages (like \"World saved\") in Evade’s toast style."));
    // What a server can show in Evade's look starts off: not everyone likes the design, so each player picks it (3.10.1).
    public final BooleanSetting serverMenus = add(new BooleanSetting("Server Menus", false)
            .describe("On servers that support it, kits, shops, crates and other chest menus open in Evade’s design. Off shows the server’s normal chests."));
    public final BooleanSetting serverTimers = add(new BooleanSetting("Server Timers", false)
            .describe("On servers that send them, timers and balances show in an Evade box on the right."));
    /** Whether the one tip about all this is still to come (see {@link net.evadeclient.api.ServerLook}). */
    public final BooleanSetting serverLookTip = add(new BooleanSetting("Server Look Tip", true).hidden());
    public final BooleanSetting toggleMessages = add(new BooleanSetting("Keybind Messages", true)
            .describe("Shows a small pop-up when you turn a mod on or off with its key."));
    public final BooleanSetting toastSounds = add(new BooleanSetting("Notification Sounds", true)
            .describe("Plays a soft chime when a pop-up needs an answer, like a world invite, party invite or friend request."));

    /** Set once this config has been moved to the two-column cards (see {@link #onConfigLoaded}). */
    private final net.evadeclient.setting.StringSetting layoutVersion =
            add((net.evadeclient.setting.StringSetting) new net.evadeclient.setting.StringSetting("Menu Layout", "3", "").hidden());

    /** Older configs move once: List to the two-column Cards, and the red every theme had to the theme's own accent (the
     *  same red on the themes they could have). */
    @Override
    public void onConfigLoaded(com.google.gson.JsonObject settings) {
        if (!settings.has("Menu Layout") && settings.has("GUI Style") && guiStyle.is("List")) guiStyle.set("Cards");
        // Before themes had an accent of their own, every one of them came with red.
        if (!(settings.has("Menu Layout") && layoutVersion.get().equals("3")) && accent.is("Red")) accent.reset();
        layoutVersion.set("3");
    }

    public ClientSettings() {
        super("Client Settings", "Menu key, theme, accent colour, blur, animations.", Category.CLIENT);
        setVisible(false);
        setEnabled(true);
    }

    /** Called every tick and by the menu each frame so a new theme shows up immediately. */
    public void applyTheme() {
        net.evadeclient.util.ThemeStudio.apply(this);
    }

    @Override
    public void onTick() { applyTheme(); }

    /** {@code .kitgallery}: every GUI kit component in every state on one screen (for designers and screenshots). */
    @Override
    public java.util.List<String> commandAliases() { return java.util.List.of("kitgallery"); }

    @Override
    public void command(String[] args) {
        // After the chat screen has closed, or it would close the gallery straight away.
        var mc = net.minecraft.client.Minecraft.getInstance();
        mc.schedule(() -> mc.setScreen(new net.evadeclient.gui.kit.KitGalleryScreen(null)));
    }
}
