package net.evadeclient.module.hud;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ColorSetting;
import net.evadeclient.setting.ModeSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

import java.util.Locale;

/**
 * Hotbar Keys: the key bound to each hotbar slot, written small in the slot's corner, so rebinding slots (or a new
 * keyboard layout) is easy to follow. Drawn after vanilla's items (end of {@code Gui.renderItemHotbar}).
 */
public class HotbarKeys extends Module {
    public final ModeSetting corner = add(new ModeSetting("Corner", "Top Left", "Top Left", "Top Right", "Bottom Left")
            .describe("Which corner of each slot the key goes in. Bottom Right is left for the stack count."));
    public final BooleanSetting onlyRebound = add(new BooleanSetting("Only Changed Keys", false)
            .describe("Show only slots whose key isn't the default 1 to 9."));
    public final ColorSetting color = add(new ColorSetting("Text Color", 0xFFE8E8EE).describe("Colour of the key names."));
    public final ColorSetting selectedColor = add(new ColorSetting("Selected Color", 0xFFFFD21F)
            .describe("Colour of the selected slot's key."));

    public HotbarKeys() {
        super("Hotbar Keys", "Shows the key for each hotbar slot in the slot's corner.", Category.HUD);
    }

    public static HotbarKeys active() {
        if (EvadeClient.modules == null) return null;
        HotbarKeys m = EvadeClient.modules.get(HotbarKeys.class);
        return m != null && m.isEnabled() ? m : null;
    }

    /** A short label for a key: "1", "Q", "MB4", "LSh" (at most 3 characters). */
    public static String shortName(String name) {
        String n = name.trim();
        if (n.isEmpty()) return "";
        String l = n.toLowerCase(Locale.ROOT);
        if (l.startsWith("mouse button ")) return "M" + n.substring(13);
        if (l.startsWith("button ")) return "M" + n.substring(7);
        if (l.startsWith("keypad ")) return "N" + n.substring(7, Math.min(n.length(), 9));
        if (l.startsWith("left ")) return "L" + shortName(n.substring(5)).substring(0, Math.min(2, n.length() - 5));
        if (l.startsWith("right ")) return "R" + shortName(n.substring(6)).substring(0, Math.min(2, n.length() - 6));
        if (n.length() <= 3) return n.toUpperCase(Locale.ROOT);
        return n.substring(0, 1).toUpperCase(Locale.ROOT) + n.substring(1, 3).toLowerCase(Locale.ROOT);
    }

    /** The label shown on slot {@code i} (0-8), or "" for none. */
    public String label(int i) {
        var keys = Minecraft.getInstance().options.keyHotbarSlots;
        if (i < 0 || i >= keys.length) return "";
        var k = keys[i];
        if (k.isUnbound()) return "";
        if (onlyRebound.get() && k.isDefault()) return "";
        return shortName(k.getTranslatedKeyMessage().getString());
    }

    /** End of the hotbar: labels over the nine slots. */
    public static void draw(GuiGraphics g) {
        HotbarKeys m = active();
        Minecraft mc = Minecraft.getInstance();
        if (m == null || mc.player == null || net.evadeclient.util.GameUi.hudHidden()) return;
        int left = g.guiWidth() / 2 - 91, top = g.guiHeight() - 22;
        int sel = mc.player.getInventory().getSelectedSlot();
        var font = mc.font;
        for (int i = 0; i < 9; i++) {
            String s = m.label(i);
            if (s.isEmpty()) continue;
            int sx = left + 1 + i * 20, sy = top + 1;          // slot interior: 20 x 20 at (sx, sy) (border included)
            float scale = 0.5f;
            int w = Math.round(font.width(s) * scale);
            float tx = switch (m.corner.get()) {
                case "Top Right" -> sx + 19 - w - 1;
                default -> sx + 2;
            };
            float ty = m.corner.is("Bottom Left") ? sy + 15 : sy + 2;
            g.pose().pushMatrix();
            g.pose().translate(tx, ty);
            g.pose().scale(scale, scale);
            g.drawString(font, s, 0, 0, i == sel ? m.selectedColor.get() : m.color.get(), true);
            g.pose().popMatrix();
        }
    }
}
