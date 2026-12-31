package net.evadeclient.gui.menu;

import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.module.client.*;
import net.evadeclient.module.hud.*;
import net.evadeclient.module.mods.*;
import net.evadeclient.module.visuals.*;

import java.util.List;

/** The pages of the Evade menu: the module lists (all, one category, favourites) and the other hub pages. */
public enum MenuPage {
    ALL("All", null), PVP("PvP", null), MODS("Controls", Category.MODS), SERVER("Server-facing", Category.SERVER),
    MISC("Misc", Category.MISC), HUD("HUD", Category.HUD), VISUALS("Visuals", Category.VISUALS),
    PROFILES("Loadout Profiles", null), FRIENDS("Friends", null), SETTINGS("Performance & Settings", Category.CLIENT), PINNED("Favourites", null);

    /** The PvP tab: the mods people fight with, whatever category they live in (they keep their own tab too),
     *  in the order they are shown. */
    private static final List<Class<? extends Module>> FIGHTING = List.of(ToggleSprint.class, KeystrokesHud.class, CpsHud.class,
            ReachHud.class, ComboHud.class, JumpTimingHud.class, TargetHud.class, net.evadeclient.module.hud.TeamHud.class, net.evadeclient.module.hud.EnergyBarHud.class, ArmorHud.class, PotionHud.class, CooldownHud.class, TotemCounterHud.class,
            ItemCounterHud.class, PingHud.class, FpsHud.class, Crosshair.class, HitSound.class, HitDirection.class, Hitboxes.class, HitColor.class, DamageNumbers.class,
            OldAnimations.class, NoHurtCam.class, DamageTint.class, TntTimer.class, ShinyPots.class, Particles.class,
            FovChanger.class, InventoryBlur.class, BreakGuard.class);

    /** Whether {@code m} is listed on this page (the favourites and the other pages decide for themselves). */
    public boolean lists(Module m) {
        return this == PVP ? FIGHTING.contains(m.getClass()) : category == null || m.getCategory() == category;
    }

    /** Where {@code m} stands on the PvP tab. */
    public static int fightingOrder(Module m) { return FIGHTING.indexOf(m.getClass()); }

    public final String label;
    public final Category category;

    MenuPage(String label, Category category) { this.label = label; this.category = category; }

    /** Whether this page is a module list (searchable, filterable). */
    public boolean isList() { return this != PROFILES && this != FRIENDS && this != SETTINGS; }
}
