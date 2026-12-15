package com.evaderaid.hcf;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.text.Normalizer;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Our own chat guard, for chat and private messages on every realm. Staff (evadehcf.admin) are never filtered.
 * - Spam: more than 4 messages in 4 seconds earns a 5 second wait.
 * - Repeats: the same message twice within 20 seconds is held back.
 * - Adverts: server addresses, IPs and Discord invites are held back (our own evade domains are allowed).
 * - Caps: a long message that is mostly capitals is lowered.
 * - Blocked words: slurs from chat-guard.blocked-words, matched through spacing, dots and look-alike letters.
 * Everything can be switched off under chat-guard in config.yml. Held messages are logged to the console for staff.
 */
final class ChatGuard implements Listener {
    private static final Set<String> PM = Set.of("msg", "tell", "w", "whisper", "m", "r", "reply", "mail", "me");
    private static final Pattern IP = Pattern.compile("\\b\\d{1,3}(?:\\s*\\.\\s*\\d{1,3}){3}\\b");
    private static final Pattern DOMAIN = Pattern.compile("(?i)\\b([a-z0-9-]{2,}(?:\\s*(?:\\.|\\(dot\\)|\\[dot\\])\\s*[a-z0-9-]{2,})*)\\s*(?:\\.|\\(dot\\)|\\[dot\\])\\s*(com|net|org|gg|io|me|us|uk|co|club|pro|fun|xyz|world|online|mc|land|cc|tk|ga|de|eu|ru)\\b");
    private static final Pattern INVITE = Pattern.compile("(?i)discord(?:app)?\\s*(?:\\.|dot)\\s*(?:gg|com\\s*/\\s*invite)\\s*/");
    private static final List<String> DEFAULT_WORDS = List.of("nigger", "nigga", "faggot", "fagot", "retard", "kike", "chink", "spic", "tranny", "coon");

    private final EvadeHCF hcf;
    private final Map<UUID, Deque<Long>> times = new ConcurrentHashMap<>();
    private final Map<UUID, String> last = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastAt = new ConcurrentHashMap<>();
    private final Map<UUID, Long> muteUntil = new ConcurrentHashMap<>();
    private volatile List<String> words = DEFAULT_WORDS;

    ChatGuard(EvadeHCF hcf) {
        this.hcf = hcf;
        FileConfiguration c = hcf.getConfig();
        defaults(c);
        List<String> w = c.getStringList("chat-guard.blocked-words");
        if (!w.isEmpty()) words = w.stream().map(ChatGuard::squash).filter(s -> s.length() >= 3).toList();
    }

    /** Also called after /hcf reload: reloadConfig() drops defaults added in code, which emptied allowed-domains (our own links got held). */
    static void defaults(FileConfiguration c) {
        c.addDefault("chat-guard.enabled", true);
        c.addDefault("chat-guard.spam", true);
        c.addDefault("chat-guard.repeats", true);
        c.addDefault("chat-guard.adverts", true);
        c.addDefault("chat-guard.caps", true);
        c.addDefault("chat-guard.words", true);
        c.addDefault("chat-guard.blocked-words", DEFAULT_WORDS);
        c.addDefault("chat-guard.allowed-domains", List.of("evade", "evadenetwork", "evadeclient", "youtube", "youtu", "twitch", "imgur", "minecraft", "namemc"));
    }

    private boolean on(String key) {
        FileConfiguration c = hcf.getConfig();
        return c.getBoolean("chat-guard.enabled", true) && c.getBoolean("chat-guard." + key, true);
    }

    /** Lower case, look-alike digits to letters, accents and everything but letters removed. */
    static String squash(String s) {
        String n = Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        StringBuilder b = new StringBuilder();
        for (char ch : n.toCharArray()) {
            switch (ch) {
                case '0' -> b.append('o');
                case '1', '!', '|' -> b.append('i');
                case '3' -> b.append('e');
                case '4', '@' -> b.append('a');
                case '5', '$' -> b.append('s');
                case '7' -> b.append('t');
                case '9' -> b.append('g');
                default -> {
                    if (ch >= 'a' && ch <= 'z') b.append(ch);
                }
            }
        }
        // collapse runs, so "niiigger" matches
        StringBuilder r = new StringBuilder();
        for (int i = 0; i < b.length(); i++) if (i == 0 || b.charAt(i) != b.charAt(i - 1)) r.append(b.charAt(i));
        return r.toString();
    }

    /** Why a message is held back, or null if it may go. Package-private for the self-test. */
    String check(UUID id, String msg, long now, boolean countIt) {
        if (on("spam")) {
            Long until = muteUntil.get(id);
            if (until != null && now < until) return "Slow down: wait " + ((until - now + 999) / 1000) + "s before chatting again.";
            Deque<Long> q = times.computeIfAbsent(id, k -> new ArrayDeque<>());
            synchronized (q) {
                while (!q.isEmpty() && now - q.peekFirst() > 4000) q.pollFirst();
                if (countIt) q.addLast(now);
                if (q.size() > 4) {
                    muteUntil.put(id, now + 5000);
                    q.clear();
                    return "Slow down: wait 5s before chatting again.";
                }
            }
        }
        String norm = msg.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        if (on("repeats") && norm.length() >= 3) {
            String prev = last.get(id);
            Long at = lastAt.get(id);
            if (prev != null && at != null && prev.equals(norm) && now - at < 20000) return "You just said that.";
        }
        if (on("adverts") && advert(msg)) return "Server addresses and invite links aren't allowed in chat.";
        if (on("words")) {
            String sq = squash(msg);
            for (String w : words) if (sq.contains(w)) return "That message has a word we don't allow.";
        }
        if (countIt) {
            last.put(id, norm);
            lastAt.put(id, now);
        }
        return null;
    }

    boolean advert(String msg) {
        if (INVITE.matcher(msg).find() || IP.matcher(msg).find()) return true;
        var m = DOMAIN.matcher(msg);
        List<String> ok = hcf.getConfig().getStringList("chat-guard.allowed-domains");
        while (m.find()) {
            String host = m.group(1).toLowerCase(Locale.ROOT).replaceAll("\\s|\\(dot\\)|\\[dot\\]", ".");
            boolean allowed = false;
            for (String a : ok) if (host.equals(a) || host.endsWith("." + a) || host.startsWith(a + ".")) allowed = true;
            if (!allowed) return true;
        }
        return false;
    }

    static String lowerCaps(String msg) {
        int letters = 0, caps = 0;
        for (char ch : msg.toCharArray()) {
            if (Character.isLetter(ch)) {
                letters++;
                if (Character.isUpperCase(ch)) caps++;
            }
        }
        if (letters < 10 || caps * 10 < letters * 7) return msg;
        String low = msg.toLowerCase(Locale.ROOT);
        return low.isEmpty() ? low : Character.toUpperCase(low.charAt(0)) + low.substring(1);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        Player p = e.getPlayer();
        if (!hcf.getConfig().getBoolean("chat-guard.enabled", true) || EvadeHCF.staff(p)) return;
        String msg = PlainTextComponentSerializer.plainText().serialize(e.message());
        String why = check(p.getUniqueId(), msg, System.currentTimeMillis(), true);
        if (why != null) {
            e.setCancelled(true);
            p.sendMessage(EvadeHCF.c("&c&lCHAT &8» &7" + why));
            hcf.getLogger().info("ChatGuard held " + p.getName() + ": " + why);
            if (hcf.staffPlus != null && hcf.staffPlus.chat != null) hcf.staffPlus.chat.held(p, why, msg); // strikes + staff chat
            return;
        }
        if (on("caps")) {
            String low = lowerCaps(msg);
            if (!low.equals(msg)) e.message(Component.text(low));
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        if (!hcf.getConfig().getBoolean("chat-guard.enabled", true) || EvadeHCF.staff(p)) return;
        String raw = e.getMessage();
        int sp = raw.indexOf(' ');
        if (sp < 0) return;
        String label = raw.substring(1, sp).toLowerCase(Locale.ROOT);
        if (label.contains(":")) label = label.substring(label.indexOf(':') + 1);
        if (!PM.contains(label)) return;
        String body = raw.substring(sp + 1);
        // /msg <name> text: the name is not part of the message
        if (!label.equals("r") && !label.equals("reply") && !label.equals("me") && !label.equals("mail")) {
            int sp2 = body.indexOf(' ');
            if (sp2 < 0) return;
            body = body.substring(sp2 + 1);
        }
        String why = check(p.getUniqueId(), body, System.currentTimeMillis(), true);
        if (why != null) {
            e.setCancelled(true);
            p.sendMessage(EvadeHCF.c("&c&lCHAT &8» &7" + why));
            hcf.getLogger().info("ChatGuard held a message from " + p.getName() + ": " + why);
            if (hcf.staffPlus != null && hcf.staffPlus.chat != null) hcf.staffPlus.chat.held(p, why, "(private) " + body);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        times.remove(id);
        muteUntil.remove(id);
    }

    /** Self-test: runs the rules on made-up messages with a throwaway id. */
    String selfTest() {
        UUID t = new UUID(0L, 42L);
        long now = 1_000_000L;
        if (check(t, "hello there", now, true) != null) return "plain message held";
        if (check(t, "hello there", now + 100, true) == null) return "repeat not held";
        if (check(t, "join play.someserver.net now", now + 30_000, false) == null) return "advert not held";
        if (check(t, "join 123.45.67.89", now + 30_000, false) == null) return "ip not held";
        if (check(t, "come to evade.gg spawn", now + 30_000, false) != null) return "own domain held";
        if (check(t, "gg ez. nice fight", now + 30_000, false) != null) return "gg held";
        if (check(t, "you n1gg3r", now + 30_000, false) == null) return "slur not held";
        if (!lowerCaps("WHY IS EVERYONE CAMPING").equals("Why is everyone camping")) return "caps not lowered";
        UUID s = new UUID(0L, 43L);
        String r = null;
        for (int i = 0; i < 6 && r == null; i++) r = check(s, "msg " + i, now + i * 100, true);
        if (r == null) return "spam not held";
        times.remove(t);
        times.remove(s);
        last.remove(t);
        last.remove(s);
        muteUntil.remove(s);
        return null;
    }
}
