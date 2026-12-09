package net.evadeclient.module.misc;

import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.EvadeClient;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.setting.KeySetting;
import net.evadeclient.setting.NumberSetting;
import net.evadeclient.util.Notifications;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Request popups: when a server sends a friend, party, guild, duel or teleport request with clickable [Accept] /
 * [Deny] text, a toast shows it with Accept and Deny you can press without opening chat.
 *
 * <p>Server-safe by design: Evade only ever sends the exact command the server put on its own clickable text, and only
 * when you press a key or click a chip, the same as clicking the message in chat. Nothing is answered for you, and
 * commands that don't look like an accept or deny are never offered.
 */
public class ChatRequests extends Module {
    /** Only the server's own social and teleport commands, never anything else that happens to say "accept". */
    static final Pattern KINDS = Pattern.compile("(?i)^/?(?:[\\w.-]+:)?(friends?|f|party|p|guild|g|duels?|tpa\\w*|tpdeny|tpyes|tpno|trade|clan|team)(\\s.*)?$");
    static final java.util.Set<String> ACCEPT_WORDS = java.util.Set.of("accept", "yes", "tpaccept", "tpyes");
    static final java.util.Set<String> DENY_WORDS = java.util.Set.of("deny", "decline", "reject", "no", "tpdeny", "tpno");

    static boolean has(String cmd, java.util.Set<String> words) {
        for (String w : cmd.toLowerCase(Locale.ROOT).replaceFirst("^/", "").replaceFirst("^[\\w.-]+:", "").split("\\s+"))
            if (words.contains(w)) return true;
        return false;
    }

    private final KeySetting acceptKey = add(new KeySetting("Accept Key", InputConstants.KEY_F9)
            .describe("Answers the newest request with the server's own Accept, exactly like clicking it in chat."));
    private final KeySetting denyKey = add(new KeySetting("Deny Key", InputConstants.KEY_F10)
            .describe("Answers the newest request with the server's own Deny, when it offers one."));
    private final NumberSetting seconds = add(new NumberSetting("Show For", 12, 4, 15, 1)
            .describe("Seconds a request stays on screen. After that, answer it from chat as usual."));

    /** One request: what the toast says and the two commands the server offered. */
    public record Request(String title, String body, String accept, String deny, long until) {}

    private Request latest;
    private boolean acceptWas, denyWas;

    public ChatRequests() {
        super("Request Popups", "Friend, party, duel and teleport requests pop up with Accept and Deny keys.", Category.MISC);
        setEnabled(true);
    }

    public static ChatRequests get() {
        return EvadeClient.modules == null ? null : EvadeClient.modules.get(ChatRequests.class);
    }

    /** A chat message arrived (render thread): shows a popup when it carries clickable accept / deny commands. */
    public static void received(Component message) {
        ChatRequests m = get();
        if (m == null || !m.isEnabled() || message == null) return;
        if (net.evadeclient.util.ServerRules.isDisabled(m)) return;
        Request r = parse(message, System.currentTimeMillis() + (long) (m.seconds.get() * 1000));
        if (r == null) return;
        m.latest = r;
        net.evadeclient.util.AwayRecap.note(net.evadeclient.util.AwayRecap.Kind.REQUEST);
        List<Notifications.Action> actions = new ArrayList<>();
        if (r.deny() != null) actions.add(new Notifications.Action(m.chip("Deny", m.denyKey), () -> m.answer(r, false)));
        actions.add(new Notifications.Action(m.chip("Accept", m.acceptKey), () -> m.answer(r, true)));
        Notifications.push(r.title(), r.body(), Notifications.Level.INFO, (long) (m.seconds.get() * 1000), actions);
    }

    /** A chip's label with its key in front ("F9 Accept"), or just the word when the key is unbound. */
    private String chip(String word, KeySetting key) {
        return key.get() == net.evadeclient.util.Keys.NONE ? word : key.display() + " " + word;
    }

    /** Pulls the request out of a message: its accept (required) and deny commands and a short text. Null if none. */
    public static Request parse(Component message, long until) {
        String[] cmds = new String[2];
        message.visit((Style style, String text) -> {
            String c = command(style);
            if (c == null || !KINDS.matcher(c).matches()) return Optional.empty();
            if (cmds[0] == null && has(c, ACCEPT_WORDS) && !has(c, DENY_WORDS)) cmds[0] = c;
            else if (cmds[1] == null && has(c, DENY_WORDS)) cmds[1] = c;
            return Optional.empty();
        }, Style.EMPTY);
        if (cmds[0] == null) return null;
        String plain = message.getString().replaceAll("\\s+", " ").trim();
        plain = plain.replaceAll("(?i)\\[?\\s*(accept|deny|decline|reject|ignore|click here)[^\\]]*\\]?", "").replaceAll("[-=_*~]{3,}", "").trim();
        if (plain.length() > 90) plain = plain.substring(0, 89) + "…";
        return new Request(title(cmds[0]), plain, cmds[0], cmds[1], until);
    }

    static String title(String cmd) {
        String c = cmd.toLowerCase(Locale.ROOT).replaceFirst("^/", "").replaceFirst("^[\\w.-]+:", "");
        if (c.startsWith("tp")) return "Teleport request";
        if (c.startsWith("f ") || c.startsWith("friend")) return "Friend request";
        if (c.startsWith("p ") || c.startsWith("party")) return "Party invite";
        if (c.startsWith("g ") || c.startsWith("guild") || c.startsWith("clan") || c.startsWith("team")) return "Guild invite";
        if (c.startsWith("duel")) return "Duel request";
        if (c.startsWith("trade")) return "Trade request";
        return "Request";
    }

    private static String command(Style style) {
        ClickEvent e = style.getClickEvent();
        if (e instanceof ClickEvent.RunCommand rc) return rc.command().trim();
        return null;
    }

    /** Sends the server's own command (as if its chat text were clicked) and closes the popup. */
    void answer(Request r, boolean accept) {
        String cmd = accept ? r.accept() : r.deny();
        if (cmd == null || mc.getConnection() == null) return;
        String c = cmd.startsWith("/") ? cmd.substring(1) : cmd;
        mc.getConnection().sendCommand(c);
        if (latest == r) latest = null;
        Notifications.dismiss(r.title(), r.body());
    }

    @Override
    public void onTick() {
        boolean a = acceptKey.isDown(), d = denyKey.isDown();
        boolean pa = a && !acceptWas, pd = d && !denyWas;
        acceptWas = a; denyWas = d;
        Request r = latest;
        if (r == null) return;
        if (System.currentTimeMillis() > r.until()) { latest = null; return; }
        if (mc.screen != null) return; // typing in chat or a menu: keys are text, not answers
        if (pa) answer(r, true);
        else if (pd && r.deny() != null) answer(r, false);
    }

    /** Tests: the request a key would answer now. */
    public Request latestForTest() { return latest; }
}
