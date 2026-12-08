package net.evadeclient.module.hud;

import net.evadeclient.module.TextHudModule;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ModeSetting;
import net.evadeclient.setting.NumberSetting;

import java.util.ArrayList;
import java.util.List;

/**
 * Your latency as the server lists it in the tab list (the same number vanilla shows there). Purely a readout:
 * it never sends anything to measure it.
 */
public class PingHud extends TextHudModule {
    private final BooleanSetting colorByLatency = add(new BooleanSetting("Color By Latency", false)
            .describe("Green under Good Below, yellow under Bad Above, red above it."));
    private final NumberSetting goodBelow = add(new NumberSetting("Good Below", 80, 20, 300, 10)
            .describe("With Color By Latency: pings under this many ms are green."));
    private final NumberSetting badAbove = add(new NumberSetting("Bad Above", 150, 50, 1000, 10)
            .describe("With Color By Latency: pings over this many ms are red."));
    private final ModeSetting label = add(new ModeSetting("Label", "None", "None", "Ping:", "Latency:")
            .describe("A label before the number (works with Label/Value Colors)."));
    private final BooleanSetting unit = add(new BooleanSetting("Show ms", true)
            .describe("Write \"ms\" after the number."));
    private final BooleanSetting hideLocal = add(new BooleanSetting("Hide In Singleplayer", false)
            .describe("Hide the widget in singleplayer, where there is no ping to show."));

    /** The latency shown this tick, or -1 when there is none to show (singleplayer, not listed yet). */
    private int shown = -1;

    public PingHud() { super("Ping", "Your latency to the server.", 4, 72); }

    @Override
    protected List<String> lines(boolean preview) {
        shown = -1;
        String pre = label.is("None") ? "" : label.get() + " ", ms = unit.get() ? " ms" : "";
        if (preview && mc.player == null) return new ArrayList<>(List.of(pre + 42 + ms));
        if (mc.isLocalServer()) return hideLocal.get() ? new ArrayList<>() : new ArrayList<>(List.of(pre + "Local"));
        var nh = mc.getConnection();
        var entry = nh == null || mc.player == null ? null : nh.getPlayerInfo(mc.player.getUUID());
        if (entry == null) return new ArrayList<>(List.of(pre + "?" + ms));
        shown = entry.getLatency();
        return new ArrayList<>(List.of(pre + shown + ms));
    }

    @Override
    protected int lineColor(int index, int base) {
        if (!colorByLatency.get() || shown < 0) return base;
        double good = goodBelow.get(), bad = Math.max(good, badAbove.get());
        return shown < good ? net.evadeclient.util.Tokens.status(0xFF3DDC84, 0xFF3DDC84, net.evadeclient.util.Tokens.Status.GOOD) : shown <= bad ? net.evadeclient.util.Tokens.status(0xFFFFB020, 0xFFFFB020, net.evadeclient.util.Tokens.Status.FAIR)
                : net.evadeclient.util.Tokens.status(0xFFFF4D5E, 0xFFFF4D5E, net.evadeclient.util.Tokens.Status.BAD);
    }
}
