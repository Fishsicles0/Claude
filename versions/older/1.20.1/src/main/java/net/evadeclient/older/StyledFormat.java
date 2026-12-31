package net.evadeclient.older;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

public record StyledFormat(Style style) implements NumberFormat {
    public static final StyledFormat NO_STYLE = new StyledFormat(Style.EMPTY), SIDEBAR_DEFAULT = new StyledFormat(Style.EMPTY.withColor(ChatFormatting.RED));

    @Override public MutableComponent format(int number) { return Component.literal(Integer.toString(number)).withStyle(style); }
}
