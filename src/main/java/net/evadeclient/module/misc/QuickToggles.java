package net.evadeclient.module.misc;

import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.gui.QuickToggleScreen;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.setting.KeySetting;

/**
 * Quick Toggles: hold a key for a wheel of your pinned mods and switch one without opening the menu (see
 * {@link QuickToggleScreen}). The wheel shows the first eight mods you pinned with the star in the Evade menu.
 */
public class QuickToggles extends Module {
    public final KeySetting wheelKey = add(new KeySetting("Wheel Key", InputConstants.KEY_U)
            .describe("Hold it for a wheel of your pinned mods, point at one and let go to switch it. Pin mods with the star in the menu."));

    private boolean wasDown;

    public QuickToggles() {
        super("Quick Toggles", "Hold a key for a wheel of your pinned mods and switch them without opening the menu.", Category.MISC);
        setEnabled(true);
    }

    @Override
    public void onTick() {
        boolean down = wheelKey.isDown();
        if (down && !wasDown && mc.screen == null && mc.player != null) QuickToggleScreen.open();
        wasDown = down;
    }
}
