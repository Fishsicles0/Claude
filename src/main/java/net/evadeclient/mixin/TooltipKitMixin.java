package net.evadeclient.mixin;

import net.evadeclient.gui.kit.Button;
import net.evadeclient.gui.kit.Tooltip;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTextTooltip;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * Text tooltips on Evade's own screens are drawn as kit tooltips (smooth font, e5 surface, placed above the cursor
 * so they never cover the control they describe) instead of vanilla's pixel-font box under the cursor. Tooltips
 * with images (items, bundles) and every tooltip on vanilla screens or in the Classic theme stay vanilla.
 */
@Mixin(GuiGraphics.class)
public abstract class TooltipKitMixin {
    //#if MC26
    //$$ @Inject(method = "tooltip", at = @At("HEAD"), cancellable = true)
    //$$ private void evade$kitTooltip(Font textRenderer, List<ClientTooltipComponent> components, int x, int y,
    //$$                               ClientTooltipPositioner positioner, Identifier texture, boolean extraSpace, CallbackInfo ci) {
    //#else
    @Inject(method = "renderTooltip", at = @At("HEAD"), cancellable = true)
    private void evade$kitTooltip(Font textRenderer, List<ClientTooltipComponent> components, int x, int y,
                                  ClientTooltipPositioner positioner, Identifier texture, CallbackInfo ci) {
    //#endif
        if (components.isEmpty() || !Button.evadeScreen()) return;
        List<String> lines = new ArrayList<>(components.size());
        for (ClientTooltipComponent c : components) {
            if (!(c instanceof ClientTextTooltip t)) return;
            StringBuilder b = new StringBuilder();
            ((OrderedTextTooltipComponentAccessor) t).evade$text().accept((index, style, codePoint) -> {
                b.appendCodePoint(codePoint);
                return true;
            });
            lines.add(b.toString());
        }
        // Widget and keyboard-focus tooltips know their widget: the kit tooltip goes above it, never over it.
        net.minecraft.client.gui.navigation.ScreenRectangle r = positioner instanceof net.minecraft.client.gui.screens.inventory.tooltip.MenuTooltipPositioner w
                ? ((WidgetTooltipPositionerAccessor) w).evade$focus()
                : positioner instanceof net.minecraft.client.gui.screens.inventory.tooltip.BelowOrAboveWidgetTooltipPositioner f
                ? ((FocusedTooltipPositionerAccessor) f).evade$focus() : null;
        if (r != null) Tooltip.drawFor((GuiGraphics) (Object) this, lines, r.left(), r.top(), r.right(), r.bottom());
        else Tooltip.drawAtMouse((GuiGraphics) (Object) this, lines, x, y);
        ci.cancel();
    }
}
