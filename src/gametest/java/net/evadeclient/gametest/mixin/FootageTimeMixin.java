package net.evadeclient.gametest.mixin;

import net.evadeclient.gametest.FootageClock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Test-only: menu, HUD and cosmetics animations follow {@link FootageClock} while filming, so slow frames play smoothly. */
@Mixin(targets = {
        "net.evadeclient.cosmetics.CosmeticFx",
        "net.evadeclient.cosmetics.CosmeticsEngine",
        "net.evadeclient.cosmetics.EmoteWheelScreen",
        "net.evadeclient.cosmetics.Emotes",
        "net.evadeclient.cosmetics.OtherCapes",
        "net.evadeclient.cosmetics.PlayerCosmetics",
        "net.evadeclient.cosmetics.Wardrobe",
        "net.evadeclient.cosmetics.WardrobePreview",
        "net.evadeclient.cosmetics.WardrobeScreen",
        "net.evadeclient.gui.ColorPicker",
        "net.evadeclient.gui.CrosshairEditorScreen",
        "net.evadeclient.gui.EvadeDialog",
        "net.evadeclient.gui.EvadeMenu",
        "net.evadeclient.gui.EvadePanelScreen",
        "net.evadeclient.gui.EvadeSplash",
        "net.evadeclient.gui.EvadeTitleScreen",
        "net.evadeclient.gui.HudEditorScreen",
        "net.evadeclient.gui.KeybindsScreen",
        "net.evadeclient.gui.QuickPlayScreen",
        "net.evadeclient.gui.QuickToggleScreen",
        "net.evadeclient.gui.SchematicBrowserScreen",
        "net.evadeclient.gui.ScreenshotGalleryScreen",
        "net.evadeclient.gui.ServerBrowserScreen",
        "net.evadeclient.gui.SetupWizardScreen",
        "net.evadeclient.gui.ShaderPackScreen",
        "net.evadeclient.gui.TextHotkeysScreen",
        "net.evadeclient.gui.WaypointManagerScreen",
        "net.evadeclient.gui.kit.Kit",
        "net.evadeclient.gui.kit.KitGalleryScreen",
        "net.evadeclient.gui.kit.Paint",
        "net.evadeclient.gui.menu.FriendsPage",
        "net.evadeclient.gui.menu.MenuHistory",
        "net.evadeclient.gui.menu.ProfilesPage",
        "net.evadeclient.gui.title.FriendsStrip",
        "net.evadeclient.gui.title.RecentServers",
        "net.evadeclient.gui.title.ServerRow",
        "net.evadeclient.gui.title.TitleBackground",
        "net.evadeclient.gui.title.TitleButton",
        "net.evadeclient.gui.title.TitleScene",
        "net.evadeclient.hud.Hud",
        "net.evadeclient.hud.HudFlow",
        "net.evadeclient.hud.HudStacks",
        "net.evadeclient.module.hud.BedWarsHud",
        "net.evadeclient.module.hud.ComboHud",
        "net.evadeclient.module.hud.ConnectionWatchHud",
        "net.evadeclient.module.hud.FpsHud",
        "net.evadeclient.module.hud.InventoryHud",
        "net.evadeclient.module.hud.ItemCounterHud",
        "net.evadeclient.module.hud.KeystrokesHud",
        "net.evadeclient.module.hud.MemoryHud",
        "net.evadeclient.module.hud.NowPlayingHud",
        "net.evadeclient.module.hud.PaperDollHud",
        "net.evadeclient.module.hud.PickupFeedHud",
        "net.evadeclient.module.hud.PingGraphHud",
        "net.evadeclient.module.hud.PlaytimeHud",
        "net.evadeclient.module.hud.PotionHud",
        "net.evadeclient.module.hud.ProfilerHud",
        "net.evadeclient.module.hud.ReachHud",
        "net.evadeclient.module.hud.SaturationHud",
        "net.evadeclient.module.hud.ServerHud",
        "net.evadeclient.module.hud.StopwatchHud",
        "net.evadeclient.module.misc.EvadeIcons",
        "net.evadeclient.module.visuals.BetterTooltips",
        "net.evadeclient.module.visuals.DamageNumbers",
        "net.evadeclient.module.visuals.DamageTint",
        "net.evadeclient.module.visuals.EnchantGlint",
        "net.evadeclient.module.visuals.Fullbright",
        "net.evadeclient.module.visuals.HitColor",
        "net.evadeclient.module.visuals.InventoryBlur",
        "net.evadeclient.module.visuals.ItemView",
        "net.evadeclient.module.visuals.MenuBlur",
        "net.evadeclient.module.visuals.MotionBlur",
        "net.evadeclient.module.visuals.NickHider",
        "net.evadeclient.module.visuals.Scoreboard",
        "net.evadeclient.module.visuals.TntTimer",
        "net.evadeclient.module.visuals.Waypoints",
        "net.evadeclient.render.WorldHooks",
        "net.evadeclient.render.ui.Glass",
        "net.evadeclient.render.ui.UiShape",
        "net.evadeclient.util.ClickTracker",
        "net.evadeclient.util.HitConfirm",
}, remap = false)
public abstract class FootageTimeMixin {
    @Redirect(method = "*", at = @At(value = "INVOKE", target = "Ljava/lang/System;nanoTime()J", remap = false), remap = false, require = 0)
    private static long evade$nano() { return FootageClock.nanoTime(); }

    @Redirect(method = "*", at = @At(value = "INVOKE", target = "Ljava/lang/System;currentTimeMillis()J", remap = false), remap = false, require = 0)
    private static long evade$millis() { return FootageClock.millis(); }

    @Redirect(method = "*", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Util;getMillis()J"), remap = false, require = 0)
    private static long evade$utilMillis() { return FootageClock.on ? FootageClock.nanos / 1_000_000L : net.minecraft.util.Util.getMillis(); }
}
