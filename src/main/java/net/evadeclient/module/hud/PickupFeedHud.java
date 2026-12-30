package net.evadeclient.module.hud;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.HudElementModule;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ColorSetting;
import net.evadeclient.setting.NumberSetting;
import net.evadeclient.util.Theme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Pickup Feed: a short list of what you just picked up ("+12 Oak Log"), newest on top, each line fading out after a
 * few seconds. Picking up more of the same item adds to its line and keeps it up.
 *
 * <p>It reads the pickup message the server already sends for the pickup animation (which item entity, who took it,
 * how many), so it counts only real pickups: moving items around, crafting or creative never show. Experience orbs
 * can show too ("+7 XP").
 */
public class PickupFeedHud extends HudElementModule {
    private static final int ROW = 18;

    public final NumberSetting duration = add(new NumberSetting("Show For", 4, 1, 15, 0.5)
            .describe("Seconds each line stays before fading out."));
    public final NumberSetting maxLines = add(new NumberSetting("Max Lines", 6, 1, 12, 1)
            .describe("The most lines shown at once; the oldest goes first."));
    public final BooleanSetting showXp = add(new BooleanSetting("Show Experience", true)
            .describe("Also list experience orbs you collect."));
    public final BooleanSetting showTotal = add(new BooleanSetting("Show Total", true)
            .describe("Write how many of that item you now carry, in brackets."));
    public final ColorSetting color = add(new ColorSetting("Text Color", 0xFFFFFFFF).describe("Colour of the item names."));
    public final ColorSetting countColor = add(new ColorSetting("Count Color", 0xFF3BE37A).describe("Colour of the +count."));
    public final BooleanSetting shadow = add(new BooleanSetting("Text Shadow", true).describe("A drop shadow behind the text."));

    /** One line of the feed. Render thread only. */
    static final class Entry {
        final ItemStack icon;
        final boolean xp;
        int amount;
        long shownAt;

        Entry(ItemStack icon, boolean xp, int amount, long now) {
            this.icon = icon;
            this.xp = xp;
            this.amount = amount;
            this.shownAt = now;
        }
    }

    private final List<Entry> entries = new ArrayList<>();

    @Override
    protected int extraPad() { return 2; }

    public PickupFeedHud() {
        super("Pickup Feed", "Lists what you just picked up, like \"+12 Oak Log\", then fades it out.", -1, -200);
    }

    @Override
    protected boolean defaultBackground() { return false; }

    public static PickupFeedHud active() {
        if (EvadeClient.modules == null) return null;
        PickupFeedHud m = EvadeClient.modules.get(PickupFeedHud.class);
        return m != null && m.isEnabled() ? m : null;
    }

    /**
     * From the pickup packet, before vanilla shrinks the item entity: {@code taken} is the entity being collected,
     * {@code collector} who collects it, {@code amount} how many items.
     */
    public static void onPickup(Entity taken, Entity collector, int amount) {
        PickupFeedHud m = active();
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (m == null || mc.player == null || collector == null || collector.getId() != mc.player.getId()) return;
        if (taken instanceof ItemEntity ie) {
            ItemStack st = ie.getItem();
            if (st.isEmpty()) return;
            m.add(st, false, Math.max(1, amount));
        } else if (taken instanceof ExperienceOrb orb) {
            if (m.showXp.get()) m.add(new ItemStack(Items.EXPERIENCE_BOTTLE), true, orb.getValue());
        } else if (taken instanceof net.minecraft.world.entity.projectile.arrow.AbstractArrow) {
            m.add(new ItemStack(Items.ARROW), false, 1);
        }
    }

    /** Adds to the feed (tests call this directly). */
    public void add(ItemStack stack, boolean xp, int amount) {
        long now = System.currentTimeMillis();
        for (Iterator<Entry> it = entries.iterator(); it.hasNext(); ) {
            Entry e = it.next();
            if (e.xp == xp && (xp || ItemStack.isSameItemSameComponents(e.icon, stack))) {
                it.remove();
                e.amount += amount;
                e.shownAt = now;
                entries.add(0, e);
                return;
            }
        }
        entries.add(0, new Entry(stack.copyWithCount(1), xp, amount, now));
        while (entries.size() > 12) entries.remove(entries.size() - 1);
    }

    /** The feed's text lines, newest first (tests). */
    public List<String> linesForTest() {
        List<String> out = new ArrayList<>();
        for (Entry e : entries) out.add(text(e));
        return out;
    }

    public void clearForTest() { entries.clear(); }

    private String text(Entry e) {
        if (e.xp) return "+" + e.amount + " XP";
        String s = "+" + e.amount + " " + e.icon.getHoverName().getString();
        if (showTotal.get() && mc.player != null) {
            int have = 0;
            var inv = mc.player.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack st = inv.getItem(i);
                if (ItemStack.isSameItemSameComponents(st, e.icon)) have += st.getCount();
            }
            if (have > e.amount) s += " (" + have + ")";
        }
        return s;
    }

    @Override
    public void render(GuiGraphics ctx, int left, int top, boolean preview) {
        long now = System.currentTimeMillis();
        long life = Math.round(duration.get() * 1000);
        entries.removeIf(e -> now - e.shownAt > life);
        List<Entry> show = entries;
        if (show.isEmpty() && preview) {
            show = List.of(new Entry(new ItemStack(Items.OAK_LOG), false, 12, now), new Entry(new ItemStack(Items.DIAMOND), false, 2, now),
                    new Entry(new ItemStack(Items.EXPERIENCE_BOTTLE), true, 7, now));
        }
        int n = Math.min(show.size(), maxLines.getInt());
        if (n == 0) {
            width = 90;
            height = ROW;
            empty = true;
            return;
        }
        var font = mc.font;
        Component[] texts = new Component[n];
        int w = 0;
        for (int i = 0; i < n; i++) {
            texts[i] = styled(text(show.get(i)));
            w = Math.max(w, font.width(texts[i]));
        }
        width = 20 + w + 4;
        height = n * ROW + 2;
        if (background.get()) Theme.hudBox(ctx, left, top, width, height);
        boolean right = x != CENTER && x < 0;     // anchored right: icons on the right, text grows left
        for (int i = 0; i < n; i++) {
            Entry e = show.get(i);
            float age = (now - e.shownAt) / 1000f, left_s = (life / 1000f) - age;
            float a = preview ? 1f : Math.max(0f, Math.min(1f, left_s / 0.6f));
            if (a < 0.03f) continue;
            int y = top + 1 + i * ROW;
            int tw = font.width(texts[i]);
            int iconX = right ? left + width - 2 - 16 : left + 2;
            int tx = right ? iconX - 4 - tw : left + 20;
            ctx.renderItem(e.icon, iconX, y);
            String full = texts[i].getString();
            int cut = full.indexOf(' ');
            String count = cut > 0 ? full.substring(0, cut) : full;
            Component cc = styled(count), rest = styled(cut > 0 ? full.substring(cut) : "");
            net.evadeclient.hud.HudDraw.text(ctx, font, cc, tx, y + 4, Theme.alpha(countColor.get(), a), shadow.get());
            net.evadeclient.hud.HudDraw.text(ctx, font, rest, tx + font.width(cc), y + 4, Theme.alpha(color.get(), a), shadow.get());
        }
    }
}
