package net.evadeclient.legacy.mods;

import net.evadeclient.legacy.module.Module;
import net.evadeclient.legacy.module.Setting;
import net.minecraft.client.gui.hud.ChatHudLine;
import net.minecraft.text.LiteralText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.lwjgl.input.Keyboard;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.regex.Pattern;

/** Chat, tab list and client options. */
public final class Misc {
    private Misc() {}

    /** Always on: options of the client itself. */
    public static final class Client extends Module {
        public final Setting.Key menu = key("Open Menu", Keyboard.KEY_RSHIFT);
        public final Setting.Bool animations = bool("Menu Animations", true);
        public Client() { super("Evade Settings", "The menu key and menu animations.", "nav/settings", Category.MISC, true); }
        @Override public void setOn(boolean on) { }
    }

    public static final class BetterChat extends Module {
        public final Setting.Bool history = bool("Longer History", true), stack = bool("Stack Repeated Messages", true), stamps = bool("Timestamps", false), clear = bool("Clear Background", false);
        private String lastText = "";
        private int times;
        public BetterChat() { super("Better Chat", "Longer history, stacked repeats, timestamps and a clear background.", "chat", Category.MISC, true); }

        /** The message to add instead of {@code m}; drops the line it repeats. */
        public Text incoming(Text m, List<ChatHudLine> all, Runnable rebuild) {
            String raw = m.asFormattedString();
            Text out = m;
            if (stack.on() && !raw.trim().isEmpty() && raw.equals(lastText) && !all.isEmpty()) {
                times++;
                all.remove(0);
                rebuild.run();
                out = m.copy().append(new LiteralText(" (x" + times + ")").setStyle(new net.minecraft.text.Style().setFormatting(Formatting.GRAY)));
            } else { lastText = raw; times = 1; }
            if (stamps.on()) {
                Text t = new LiteralText("[" + new SimpleDateFormat("HH:mm").format(new Date()) + "] ").setStyle(new net.minecraft.text.Style().setFormatting(Formatting.DARK_GRAY));
                Text whole = new LiteralText("");
                whole.append(t);
                whole.append(out);
                out = whole;
            }
            return out;
        }
    }

    public static final class TabTweaks extends Module {
        public final Setting.Bool numbers = bool("Ping Numbers", true);
        public TabTweaks() { super("Tab Tweaks", "Ping as a number in the player list.", "table", Category.MISC, true); }
    }

    public static final class NickHider extends Module {
        private final Setting.Str alias = text("Your Name Becomes", "You", 16);
        public NickHider() { super("Nick Hider", "Masks your name on your screen for streaming.", "broadcast", Category.MISC, false); }
        public String apply(String s) {
            if (s == null || mc.getSession() == null) return s;
            String n = mc.getSession().getUsername();
            return n == null || n.length() < 3 || !s.contains(n) ? s : s.replace(n, alias.get().isEmpty() ? "You" : alias.get());
        }
    }

    /** Says gg when a match ends. Only the server's own announcements count, never what a player types. */
    public static final class AutoGG extends Module {
        private static final Pattern END = Pattern.compile("^\\s*(?:1st Killer\\b|Winners?\\s*[:\\-\u00bb!]|VICTORY!?\\s*$|GAME OVER!?\\s*$"
                + "|You won(?:[!.]|\\s*$| the (?:game|match|round|duel|fight|battle)\\b)|.+ has won the (?:game|match)!?\\s*$)", Pattern.CASE_INSENSITIVE);
        private static final Pattern PLAYER = Pattern.compile("^(?:\\[[^\\]]{1,32}]\\s*){0,3}(?:<[A-Za-z0-9_]{1,16}>\\s|([A-Za-z0-9_]{1,16})\\s*(?::|\u00bb|>>|->|>)\\s)");
        private final Setting.Str message = text("Message", "gg", 60);
        private final Setting.Num delay = num("Delay", 1, 0, 5, 0.25, " s");
        private long sendAt, lastSent;
        public AutoGG() { super("Auto GG", "Says gg when a match ends.", "trophy", Category.MISC, false); }

        public static boolean ends(String line) {
            java.util.regex.Matcher m = PLAYER.matcher(line);
            if (m.find() && (m.group(1) == null || !m.group(1).toLowerCase(java.util.Locale.ROOT).matches("winners?"))) return false;
            return END.matcher(line).find();
        }

        public void incoming(String line) {
            long t = System.currentTimeMillis();
            if (mc.isIntegratedServerRunning() || sendAt != 0 || t - lastSent < 10000 || !ends(line)) return;
            sendAt = t + (long) (delay.get() * 1000);
        }

        @Override public void tick() {
            if (sendAt == 0 || System.currentTimeMillis() < sendAt) return;
            sendAt = 0;
            lastSent = System.currentTimeMillis();
            String m = message.get().trim();
            if (!m.isEmpty() && !m.startsWith("/")) mc.player.sendChatMessage(m);
        }
        @Override protected void onDisable() { sendAt = 0; }
    }

    public static Module[] all() { return new Module[] {new BetterChat(), new TabTweaks(), new NickHider(), new AutoGG(), new Client()}; }
}
