package com.evaderaid.hcf;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Extras on top of the server's ChatGuard (1.57.0), which already holds back spam, repeats, adverts, caps and slurs.
 * Both were bot-tested; ChatGuard stays the filter, and this adds what it didn't have:
 * - strikes: 3 held messages in 10 minutes = an automatic LibertyBans mute (10 minutes by default);
 * - staff see every held message in staff chat (ChatGuard only logged it to the console);
 * - a second word list for threats ("kill yourself"...), kept in chat-guard-words.yml, edited in game with
 *   /chatguard add|remove; words of 3 letters or less only match as a whole word, so "kys" doesn't hit "keys";
 * - /chatguard test <message> and /chatguard strikes <player> [clear].
 * Settings: staff-plus.chat-guard.* (strikes-to-mute, mute-length, mute-command). Staff are never filtered.
 */
final class ChatGuardPlus implements Listener {
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();
    private static final Set<String> PRIVATE = Set.of("msg", "tell", "w", "whisper", "m", "r", "reply", "pm", "dm", "t", "emsg", "etell", "ereply", "er", "mail");

    private final StaffPlus sp;
    private final File wordsFile;
    private final List<String> words = new CopyOnWriteArrayList<>();
    private final Map<UUID, Deque<Long>> strikes = new ConcurrentHashMap<>();

    ChatGuardPlus(StaffPlus sp) {
        this.sp = sp;
        wordsFile = new File(sp.hcf.getDataFolder(), "chat-guard-words.yml");
        YamlConfiguration y = YamlConfiguration.loadConfiguration(wordsFile);
        if (!wordsFile.exists()) {
            // a starting list against telling people to harm themselves; staff add the rest with /chatguard add
            y.set("words", List.of("kys", "kill yourself", "killyourself", "neck yourself", "hang yourself"));
            try {
                y.save(wordsFile);
            } catch (IOException ignored) {
            }
        }
        for (String w : y.getStringList("words")) words.add(norm(w));
    }

    private ConfigurationSection c() {
        ConfigurationSection s = sp.hcf.getConfig().getConfigurationSection("staff-plus.chat-guard");
        return s != null ? s : new YamlConfiguration();
    }

    void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("words", new ArrayList<>(words));
        try {
            y.save(wordsFile);
        } catch (IOException e) {
            sp.hcf.getLogger().warning("chat-guard-words.yml: " + e.getMessage());
        }
    }

    /** Lowercase, leetspeak undone, only letters kept, doubled letters squashed. "K-Y-$" -> "kys". */
    static String norm(String s) {
        StringBuilder b = new StringBuilder();
        char last = 0;
        for (char ch : s.toLowerCase(Locale.ROOT).toCharArray()) {
            char m = switch (ch) {
                case '0' -> 'o';
                case '1', '!', '|' -> 'i';
                case '3' -> 'e';
                case '4', '@' -> 'a';
                case '5', '$' -> 's';
                case '7' -> 't';
                case '8' -> 'b';
                default -> ch;
            };
            if (m < 'a' || m > 'z') continue;
            if (m == last) continue;
            b.append(m);
            last = m;
        }
        return b.toString();
    }

    /** null = fine, otherwise why. Only the extra word list; ChatGuard does the rest. */
    String words(String msg) {
        String n = norm(msg);
        for (String w : words) {
            if (w.isEmpty()) continue;
            if (w.length() <= 3) {
                for (String part : msg.toLowerCase(Locale.ROOT).split("[^a-z0-9@$!|]+")) if (norm(part).equals(w)) return "That message has a word we don't allow.";
                if (n.equals(w)) return "That message has a word we don't allow.";
            } else if (n.contains(w)) return "That message has a word we don't allow.";
        }
        return null;
    }

    /** Called by ChatGuard (any thread) whenever it holds a message back, and by our own word check. */
    void held(Player p, String why, String msg) {
        long now = System.currentTimeMillis();
        Deque<Long> d = strikes.computeIfAbsent(p.getUniqueId(), k -> new ArrayDeque<>());
        int n;
        synchronized (d) {
            while (!d.isEmpty() && now - d.peekFirst() > 10 * 60_000L) d.pollFirst();
            d.addLast(now);
            n = d.size();
        }
        int limit = c().getInt("strikes-to-mute", 3);
        String length = c().getString("mute-length", "10m");
        Bukkit.getScheduler().runTask(sp.hcf, () -> {
            Extras.staffMsg("&eChat guard &7held &f" + p.getName() + "&7's message &8(" + why.replaceAll("[.:].*$", "") + ", strike " + n + "/" + limit + ")&7: &f" + msg);
            if (n < limit) {
                if (n == limit - 1) EvadeHCF.bad(p, "One more held message and you're muted for " + length + ".");
                return;
            }
            synchronized (d) {
                d.clear();
            }
            String cmd = c().getString("mute-command", "mute {player} {length} Chat guard: {why} (automatic)")
                    .replace("{player}", p.getName()).replace("{length}", length).replace("{why}", why.replaceAll("[.:].*$", ""));
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
            sp.hcf.getLogger().info("CHATGUARD muted " + p.getName() + ": " + cmd);
        });
    }

    // runs after ChatGuard (LOWEST), so anything it already held is skipped
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        Player p = e.getPlayer();
        if (EvadeHCF.staff(p)) return;
        String msg = PLAIN.serialize(e.message());
        String why = words(msg);
        if (why == null) return;
        e.setCancelled(true);
        p.sendMessage(EvadeHCF.c("&c&lCHAT &8» &7" + why));
        held(p, why, msg);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPrivate(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        if (EvadeHCF.staff(p)) return;
        String[] parts = e.getMessage().substring(1).split(" ", 3);
        String label = parts[0].toLowerCase(Locale.ROOT);
        if (label.contains(":")) label = label.substring(label.indexOf(':') + 1);
        if (!PRIVATE.contains(label)) return;
        boolean reply = label.equals("r") || label.equals("reply") || label.equals("er") || label.equals("ereply");
        String body = reply ? (parts.length > 1 ? e.getMessage().substring(e.getMessage().indexOf(' ') + 1) : "") : parts.length > 2 ? parts[2] : "";
        if (body.isBlank()) return;
        String why = words(body);
        if (why == null) return;
        e.setCancelled(true);
        p.sendMessage(EvadeHCF.c("&c&lCHAT &8» &7" + why));
        held(p, why, "(private) " + body);
    }

    void command(CommandSender s, String[] a) {
        String sub = a.length == 0 ? "list" : a[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "add" -> {
                if (a.length < 2) {
                    EvadeHCF.bad(s, "Use &f/chatguard add <word or phrase>");
                    return;
                }
                String w = norm(String.join(" ", Arrays.copyOfRange(a, 1, a.length)));
                if (w.length() < 2) {
                    EvadeHCF.bad(s, "Too short.");
                    return;
                }
                if (!words.contains(w)) words.add(w);
                save();
                EvadeHCF.msg(s, "Blocked &f" + w + " &7(also catches it with numbers, symbols or spaces in it).");
            }
            case "remove" -> {
                if (a.length < 2) return;
                String w = norm(String.join(" ", Arrays.copyOfRange(a, 1, a.length)));
                words.remove(w);
                save();
                EvadeHCF.msg(s, "Unblocked &f" + w + "&7.");
            }
            case "test" -> {
                String t = String.join(" ", Arrays.copyOfRange(a, 1, a.length));
                String why = null;
                if (sp.hcf.chatGuard != null) why = sp.hcf.chatGuard.check(new UUID(0L, 7L), t, System.currentTimeMillis(), false);
                if (why == null) why = words(t);
                String shown = sp.hcf.chatGuard != null && sp.hcf.getConfig().getBoolean("chat-guard.caps", true) ? ChatGuard.lowerCaps(t) : t;
                EvadeHCF.msg(s, why == null ? "&aWould be sent as: &f" + shown : "&cWould be held: " + why);
            }
            case "strikes" -> {
                if (a.length < 2) return;
                Player t = Bukkit.getPlayerExact(a[1]);
                if (t == null) return;
                if (a.length > 2 && a[2].equalsIgnoreCase("clear")) strikes.remove(t.getUniqueId());
                Deque<Long> d = strikes.get(t.getUniqueId());
                EvadeHCF.msg(s, t.getName() + " has &f" + (d == null ? 0 : d.size()) + " &7chat strikes in the last 10 minutes.");
            }
            default -> EvadeHCF.msg(s, "Extra blocked words (" + words.size() + "): &f" + String.join("&7, &f", words)
                    + " &8| slurs are in chat-guard.blocked-words in config.yml | /chatguard add|remove|test|strikes");
        }
    }
}
