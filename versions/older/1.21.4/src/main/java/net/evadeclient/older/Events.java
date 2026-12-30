package net.evadeclient.older;

import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;

/** What clicking and pointing at chat text does. */
public final class Events {
    private Events() {}

    public static HoverEvent text(Component text) { return new HoverEvent(HoverEvent.Action.SHOW_TEXT, text); }
    public static ClickEvent run(String command) { return new ClickEvent(ClickEvent.Action.RUN_COMMAND, command); }
    public static ClickEvent suggest(String text) { return new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, text); }
    public static ClickEvent copy(String text) { return new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, text); }

    /** The value of {@code e} when it is of this kind, or null. */
    public static String value(ClickEvent e, ClickEvent.Action kind) { return e != null && e.getAction() == kind ? e.getValue() : null; }
}
