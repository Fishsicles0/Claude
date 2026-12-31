package net.evadeclient.module.hud;

import net.evadeclient.EvadeClient;
import net.evadeclient.gui.Motion;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.NumberSetting;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import java.util.ArrayList;
import java.util.List;

/**
 * The hotbar's selection box glides to the slot you pick, and the name that pops up over the hotbar can say more about
 * the item: its enchantments and how worn it is. The slot itself changes at once; only the box takes its time.
 */
public class SmoothHotbar extends Module {
    /** Most enchantments named after an item; the rest are counted. */
    private static final int MAX_NAMED = 3;

    public final BooleanSetting glide = add(new BooleanSetting("Glide", true)
            .describe("The selection box slides to the new slot instead of jumping."));
    public final NumberSetting glideTime = add(new NumberSetting("Glide Time (ms)", 90, 30, 250, 10)
            .describe("How long the slide takes. Switching itself is always instant."));
    public final BooleanSetting wrap = add(new BooleanSetting("Jump At The Ends", true)
            .describe("Scrolling from slot 9 to 1 jumps instead of sliding back across the whole bar."));
    public final BooleanSetting details = add(new BooleanSetting("Item Details", true)
            .describe("The name over the hotbar also says the item’s enchantments and how much durability is left."));

    private float from, to = -1;
    private long startedAt;

    public SmoothHotbar() {
        super("Smooth Hotbar", "The hotbar selection glides, and the item name says more about what you hold.", Category.HUD);
    }

    public static SmoothHotbar active() {
        if (EvadeClient.modules == null) return null;
        SmoothHotbar m = EvadeClient.modules.get(SmoothHotbar.class);
        return m != null && m.isEnabled() ? m : null;
    }

    /** How far the selection box is from slot {@code selected}, in slots. */
    public static float offset(int selected) {
        SmoothHotbar m = active();
        return m == null || !m.glide.get() || Motion.level() == Motion.Level.OFF ? 0 : m.step(selected, Util.getMillis());
    }

    private float step(int selected, long now) {
        if (to < 0) from = to = selected;
        if (selected != to) {
            boolean ends = wrap.get() && Math.abs(selected - to) == 8;
            from = ends ? selected : at(now); // from wherever the box is, so fast scrolling stays one movement
            to = selected;
            startedAt = now;
        }
        return at(now) - selected;
    }

    private float at(long now) {
        float t = Math.min(1, (now - startedAt) / glideTime.getFloat());
        float left = 1 - t;
        return to + (from - to) * left * left * left;
    }

    /** The name over the hotbar with the item's details after it. */
    public static MutableComponent describe(MutableComponent name, ItemStack stack) {
        SmoothHotbar m = active();
        if (m == null || !m.details.get()) return name;
        for (String s : m.detailsOf(stack))
            name.append(Component.literal("  " + s).withStyle(st -> st.withColor(ChatFormatting.GRAY).withItalic(false)));
        return name;
    }

    /** "Sharpness V, Looting III", then "87%". */
    public List<String> detailsOf(ItemStack stack) {
        List<String> out = new ArrayList<>(2);
        ItemEnchantments all = stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY);
        if (all.isEmpty()) all = stack.getEnchantments();
        boolean shown = stack.getOrDefault(DataComponents.TOOLTIP_DISPLAY, net.minecraft.world.item.component.TooltipDisplay.DEFAULT).shows(DataComponents.ENCHANTMENTS);
        if (shown && !all.isEmpty()) {
            List<String> names = new ArrayList<>();
            for (var e : all.entrySet()) if (names.size() < MAX_NAMED) names.add(Enchantment.getFullname(e.getKey(), e.getIntValue()).getString());
            out.add(String.join(", ", names) + (all.size() > MAX_NAMED ? " +" + (all.size() - MAX_NAMED) : ""));
        }
        if (stack.isDamaged()) out.add(Math.max(1, Math.round(100f * (stack.getMaxDamage() - stack.getDamageValue()) / stack.getMaxDamage())) + "%");
        return out;
    }

    @Override
    protected void onWorldLeft() { to = -1; }
}
