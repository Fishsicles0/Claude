package net.evadeclient.module.misc;

import net.evadeclient.EvadeClient;
import net.evadeclient.gui.HypixelKeyScreen;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ModeSetting;
import net.evadeclient.setting.StatusSetting;
import net.evadeclient.setting.StringSetting;
import net.evadeclient.util.Hypixel;
import net.evadeclient.util.HypixelApi;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Hypixel Stats: a player's BedWars star, SkyWars level, Duels wins or network level after their name in the tab
 * list, looked up with your own Hypixel API key. Nothing about names above heads changes.
 *
 * <p>The key lives only in your Evade config (a hidden setting, so it never goes into shared profile codes) and is
 * sent only to api.hypixel.net. Lookups run on Hypixel only, off the render thread, cached for 10 minutes per player
 * and rate-limited well under Hypixel's limit (see {@link HypixelApi}).
 */
public class HypixelStats extends Module {
    private final ModeSetting stat = add(new ModeSetting("Stat", "Auto", "Auto", "Network Level", "BedWars Star", "SkyWars Level", "Duels Wins")
            .describe("What to show after each name. Auto picks the stat of the game you’re in (from the scoreboard), else network level."));
    private final BooleanSetting showSelf = add(new BooleanSetting("Show Yourself", true)
            .describe("Also show your own stat in the tab list."));
    private final BooleanSetting showInChat = add(new BooleanSetting("Show In Chat", false)
            .describe("Also puts the stat in front of chat messages from players in the tab list (only ones already looked up)."));
    /** The key itself: saved in the config but hidden, so it is never shown, searched or put in a profile code. */
    private final StringSetting apiKey = add(new StringSetting("API Key Value", "", "").maxLength(64).hidden());
    @SuppressWarnings("unused")
    private final StringSetting keyRow = add(new StatusSetting("Hypixel API Key", this::keyDisplay, "click to set")
            .onClick(this::openKeyScreen)
            .describe("Needs your own Hypixel API key. At developer.hypixel.net create an app and pick Personal API Key "
                    + "(development keys stop working after 3 days), then click here to paste it. "
                    + "It stays in your Evade config and is only ever sent to api.hypixel.net."));
    @SuppressWarnings("unused")
    private final StringSetting status = add(new StatusSetting("Status", this::statusDisplay, "")
            .describe("What the lookups are doing right now."));

    /** The stat Auto resolved to this tick (from the sidebar title). */
    private String autoStat = "Network Level";

    public HypixelStats() {
        super("Hypixel Stats", "Shows Hypixel stats (BedWars star, SkyWars level, network level) next to names in the tab list "
                + "(and optionally in chat). Needs your own Hypixel API key from developer.hypixel.net.", Category.MISC);
    }

    public static HypixelStats instance() {
        return EvadeClient.modules == null ? null : EvadeClient.modules.get(HypixelStats.class);
    }

    private String key() { return apiKey.get() == null ? "" : apiKey.get().strip(); }

    private String keyDisplay() {
        String k = key();
        if (k.isEmpty()) return "Not set (click)";
        return HypixelApi.validKey(k) ? "Set (click to change)" : "Invalid (click)";
    }

    private String statusDisplay() { return HypixelApi.status(key()); }

    private void openKeyScreen() {
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(new HypixelKeyScreen(mc.screen, key(), this::setKey));
    }

    /** Stores a new key (blank clears it) and saves the config. Cached results are dropped when it changes. */
    public void setKey(String key) {
        String k = key == null ? "" : key.strip();
        if (k.equals(key())) return;
        apiKey.set(k);
        HypixelApi.clearQueue();
        HypixelApi.clearCache();
        if (EvadeClient.config != null) EvadeClient.config.save();
    }

    public boolean hasKey() { return HypixelApi.validKey(key()); }

    @Override
    public void onTick() {
        if (!Hypixel.connected()) {
            HypixelApi.clearQueue();
            return;
        }
        if (stat.is("Auto")) {
            String title = Hypixel.sidebarTitle().toUpperCase(Locale.ROOT);
            autoStat = title.contains("BED WARS") || title.contains("BEDWARS") ? "BedWars Star"
                    : title.contains("SKYWARS") ? "SkyWars Level"
                    : title.contains("DUELS") ? "Duels Wins"
                    : "Network Level";
        }
        HypixelApi.tick(key());
    }

    @Override
    protected void onDisable() { HypixelApi.clearQueue(); }

    @Override
    public String getSuffix() { return stat.get(); }

    /**
     * The tab-list name for {@code entry} with the stat appended, or {@code name} unchanged (module off, not on
     * Hypixel, no key, nothing cached yet). Render thread; never waits for the network.
     */
    public static Component decorate(PlayerInfo entry, Component name) {
        HypixelStats m = instance();
        if (m == null || !m.isEnabled() || name == null || entry == null || !m.hasKey() || !Hypixel.connected()) return name;
        UUID id = entry.getProfile().id();
        Minecraft mc = Minecraft.getInstance();
        if (!m.showSelf.get() && mc.player != null && mc.player.getUUID().equals(id)) return name;
        HypixelApi.Stats s = HypixelApi.lookup(id);
        if (s == null || !s.found()) return name;
        Component suffix = m.format(s);
        if (suffix == null) return name;
        return Component.empty().append(name).append(Component.literal(" ")).append(suffix);
    }

    /** "[MVP+] Steve: hi" -> Steve: the last word before the first ": " that is a player in the tab list. */
    private static final java.util.regex.Pattern WORD = java.util.regex.Pattern.compile("[A-Za-z0-9_]{1,16}");

    /**
     * Show In Chat: {@code message} with the sender's stat in front ("[312✫] [MVP+] Steve: gg"), or unchanged. The
     * sender must be in the tab list (its UUID comes from there, never from the chat text) and already looked up:
     * a lookup is queued for next time, so this never waits for the network. Render thread.
     */
    public static Component chatDecorate(Component message) {
        HypixelStats m = instance();
        if (m == null || message == null || !m.isEnabled() || !m.showInChat.get() || !m.hasKey() || !Hypixel.connected()) return message;
        Minecraft mc = Minecraft.getInstance();
        var handler = mc.getConnection();
        if (handler == null) return message;
        String plain = ChatFormatting.stripFormatting(message.getString());
        int colon = plain == null ? -1 : plain.indexOf(": ");
        if (colon <= 0 || colon > 80) return message;
        String[] words = plain.substring(0, colon).split("[\\s\\[\\]<>()]+");
        for (int i = words.length - 1; i >= 0; i--) {
            if (!WORD.matcher(words[i]).matches()) continue;
            PlayerInfo e = handler.getPlayerInfo(words[i]);
            if (e == null) continue;
            UUID id = e.getProfile().id();
            if (!m.showSelf.get() && mc.player != null && mc.player.getUUID().equals(id)) return message;
            HypixelApi.Stats s = HypixelApi.lookup(id);
            Component stat = s == null || !s.found() ? null : m.format(s);
            return stat == null ? message : Component.empty().append(stat).append(Component.literal(" ")).append(message);
        }
        return message;
    }

    private Component format(HypixelApi.Stats s) {
        String which = stat.is("Auto") ? autoStat : stat.get();
        return switch (which) {
            case "BedWars Star" -> Component.literal("[" + s.bedwarsStar() + "✫]").withStyle(prestige(s.bedwarsStar()));
            case "SkyWars Level" -> s.skywarsLevel().isEmpty() ? null
                    : Component.literal("[" + s.skywarsLevel() + "]").withStyle(ChatFormatting.AQUA);
            case "Duels Wins" -> Component.literal(s.duelsWins() + "W").withStyle(ChatFormatting.GREEN);
            default -> {
                MutableComponent t = Component.literal("Lv" + Math.max(1, s.networkLevel()));
                yield t.withStyle(ChatFormatting.GOLD);
            }
        };
    }

    /** BedWars prestige colour of a star count (one per hundred stars, gold from 1000 up). */
    private static ChatFormatting prestige(int star) {
        return switch (Math.max(0, star) / 100) {
            case 0 -> ChatFormatting.GRAY;
            case 1 -> ChatFormatting.WHITE;
            case 2 -> ChatFormatting.GOLD;
            case 3 -> ChatFormatting.AQUA;
            case 4 -> ChatFormatting.DARK_GREEN;
            case 5 -> ChatFormatting.DARK_AQUA;
            case 6 -> ChatFormatting.DARK_RED;
            case 7 -> ChatFormatting.LIGHT_PURPLE;
            case 8 -> ChatFormatting.BLUE;
            case 9 -> ChatFormatting.DARK_PURPLE;
            default -> ChatFormatting.YELLOW;
        };
    }

    @Override
    public List<String> commandAliases() { return List.of("hypixelkey"); }

    @Override
    public void command(String[] args) {
        // Opens the key screen (after chat closes); the key is never typed into chat, where it would stay in history.
        Minecraft.getInstance().schedule(this::openKeyScreen);
    }

    @Override
    public List<String> commandHelp() { return List.of("§d.hypixelkey§7 - set your Hypixel API key for Hypixel Stats"); }
}
