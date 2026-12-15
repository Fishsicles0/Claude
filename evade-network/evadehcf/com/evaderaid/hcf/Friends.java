package com.evaderaid.hcf;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.io.File;
import java.util.*;

/**
 * C11: friends across the whole network. /friend add <name> sends a request (it lasts 2 minutes), /friend accept|deny,
 * /friend remove, and /friends lists everyone with the realm they're in and a [JOIN] button that takes you to that realm.
 * Friends get a toast when you log on. Friends are only a social list: no shared protection, no teleports to the player.
 */
final class Friends implements Listener {
    private static final int MAX = 50;
    private static final long REQUEST_MS = 120_000;
    private final EvadeHCF hcf;
    private final File file;
    private final Map<UUID, Set<UUID>> friends = new HashMap<>();
    private final Map<UUID, Map<UUID, Long>> requests = new HashMap<>(); // to -> (from -> sent at)
    private final Map<UUID, Long> lastSent = new HashMap<>();
    private final Set<UUID> closed = new HashSet<>(); // turned requests off

    Friends(EvadeHCF hcf) {
        this.hcf = hcf;
        file = new File(hcf.getDataFolder(), "friends.yml");
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        for (String k : y.getStringList("_closed"))
            try {
                closed.add(UUID.fromString(k));
            } catch (IllegalArgumentException ignored) {
            }
        for (String k : y.getKeys(false)) {
            if (k.equals("_closed")) continue;
            try {
                Set<UUID> s = new HashSet<>();
                for (String v : y.getStringList(k)) s.add(UUID.fromString(v));
                friends.put(UUID.fromString(k), s);
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        friends.forEach((u, s) -> {
            if (!s.isEmpty()) y.set(u.toString(), s.stream().map(UUID::toString).sorted().toList());
        });
        y.set("_closed", closed.stream().map(UUID::toString).toList());
        try {
            y.save(file);
        } catch (Exception e) {
            hcf.getLogger().warning("friends.yml: " + e);
        }
    }

    Set<UUID> of(UUID u) {
        return friends.getOrDefault(u, Set.of());
    }

    /** hub, hcf, kitpvp or practice: where a player is right now. */
    String realm(Player p) {
        String w = p.getWorld().getName();
        if (w.equals(Hub.WORLD)) return "hub";
        if (w.equals("kitpvp")) return hcf.kitpvp != null && hcf.kitpvp.busy(p) ? "practice" : "kitpvp";
        return "hcf";
    }

    private static String pretty(String realm) {
        return switch (realm) {
            case "hub" -> "&7Hub";
            case "kitpvp" -> "&cKitPvP";
            case "practice" -> "&cKitPvP &7(dueling)";
            default -> "&6HCF";
        };
    }

    private static String name(UUID u) {
        Player p = Bukkit.getPlayer(u);
        if (p != null) return p.getName();
        String n = Bukkit.getOfflinePlayer(u).getName();
        return n == null ? "?" : n;
    }

    void command(CommandSender s, String[] a) {
        if (!(s instanceof Player p)) {
            EvadeHCF.bad(s, "Players only.");
            return;
        }
        String sub = a.length == 0 ? "list" : a[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "add", "invite" -> {
                if (a.length < 2) {
                    EvadeHCF.bad(p, "Use &f/friend add <player>");
                    return;
                }
                long wait = lastSent.getOrDefault(p.getUniqueId(), 0L) + 5000 - System.currentTimeMillis();
                if (wait > 0) {
                    EvadeHCF.bad(p, "Wait " + (wait / 1000 + 1) + "s before sending another request.");
                    return;
                }
                Player t = Bukkit.getPlayerExact(a[1]);
                if (t == null || !p.canSee(t)) {
                    EvadeHCF.bad(p, a[1] + " isn't online. Friend requests need them on.");
                    return;
                }
                if (t == p) {
                    EvadeHCF.bad(p, "You're already your own best friend.");
                    return;
                }
                if (of(p.getUniqueId()).contains(t.getUniqueId())) {
                    EvadeHCF.bad(p, t.getName() + " is already your friend.");
                    return;
                }
                if (of(p.getUniqueId()).size() >= MAX || of(t.getUniqueId()).size() >= MAX) {
                    EvadeHCF.bad(p, "Friend lists hold " + MAX + " people.");
                    return;
                }
                // they already asked you: this accepts
                Long theirs = requests.getOrDefault(p.getUniqueId(), Map.of()).get(t.getUniqueId());
                if (theirs != null && System.currentTimeMillis() - theirs < REQUEST_MS) {
                    accept(p, t.getUniqueId());
                    return;
                }
                if ((closed.contains(t.getUniqueId()) || Ignores.blocks(t, p)) && !EvadeHCF.staff(p)) {
                    EvadeHCF.bad(p, t.getName() + " isn't taking friend requests right now.");
                    return;
                }
                lastSent.put(p.getUniqueId(), System.currentTimeMillis());
                Map<UUID, Long> inbox = requests.computeIfAbsent(t.getUniqueId(), x -> new HashMap<>());
                Long sent = inbox.get(p.getUniqueId());
                if (sent != null && System.currentTimeMillis() - sent < REQUEST_MS) {
                    EvadeHCF.bad(p, "You already asked " + t.getName() + ". It lasts 2 minutes.");
                    return;
                }
                inbox.put(p.getUniqueId(), System.currentTimeMillis());
                EvadeHCF.msg(p, "Friend request sent to &f" + t.getName() + "&7. It lasts 2 minutes.");
                t.sendMessage(EvadeHCF.c("&8[&dFriends&8] &f" + p.getName() + " &7wants to be friends. ")
                        .append(button("&a[ACCEPT]", "/friend accept " + p.getName(), "Become friends"))
                        .append(Component.text(" "))
                        .append(button("&c[DENY]", "/friend deny " + p.getName(), "Say no")));
                t.playSound(t.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 1.4f);
            }
            case "accept", "deny" -> {
                if (a.length < 2) {
                    EvadeHCF.bad(p, "Use &f/friend " + sub + " <player>");
                    return;
                }
                Map<UUID, Long> inbox = requests.getOrDefault(p.getUniqueId(), new HashMap<>());
                UUID from = null;
                for (UUID u : inbox.keySet()) if (name(u).equalsIgnoreCase(a[1])) from = u;
                if (from == null || System.currentTimeMillis() - inbox.get(from) >= REQUEST_MS) {
                    if (from != null) inbox.remove(from);
                    EvadeHCF.bad(p, "No friend request from " + a[1] + " (they last 2 minutes).");
                    return;
                }
                if (sub.equals("accept")) accept(p, from);
                else {
                    inbox.remove(from);
                    EvadeHCF.msg(p, "Request from &f" + name(from) + "&7 declined.");
                }
            }
            case "remove", "unfriend", "delete" -> {
                if (a.length < 2) {
                    EvadeHCF.bad(p, "Use &f/friend remove <player>");
                    return;
                }
                UUID gone = null;
                for (UUID u : of(p.getUniqueId())) if (name(u).equalsIgnoreCase(a[1])) gone = u;
                if (gone == null) {
                    EvadeHCF.bad(p, a[1] + " isn't on your friend list.");
                    return;
                }
                friends.getOrDefault(p.getUniqueId(), new HashSet<>()).remove(gone);
                friends.getOrDefault(gone, new HashSet<>()).remove(p.getUniqueId());
                save();
                EvadeHCF.msg(p, "Removed &f" + name(gone) + "&7 from your friends.");
            }
            case "join", "goto" -> {
                if (a.length < 2) {
                    EvadeHCF.bad(p, "Use &f/friend join <friend>");
                    return;
                }
                Player t = Bukkit.getPlayerExact(a[1]);
                if (t == null || !p.canSee(t) || !of(p.getUniqueId()).contains(t.getUniqueId())) {
                    EvadeHCF.bad(p, a[1] + " isn't an online friend.");
                    return;
                }
                join(p, realm(t), t.getName());
            }
            case "toggle", "requests" -> {
                boolean off = !closed.remove(p.getUniqueId());
                if (off) closed.add(p.getUniqueId());
                save();
                EvadeHCF.msg(p, "Friend requests are now " + (off ? "&cOFF&7. Turn them back on with &f/friend toggle" : "&aON") + "&7.");
            }
            default -> list(p);
        }
    }

    private void accept(Player p, UUID from) {
        requests.getOrDefault(p.getUniqueId(), new HashMap<>()).remove(from);
        requests.getOrDefault(from, new HashMap<>()).remove(p.getUniqueId());
        if (of(p.getUniqueId()).size() >= MAX || of(from).size() >= MAX) {
            EvadeHCF.bad(p, "One of you already has " + MAX + " friends, the most a list holds.");
            return;
        }
        friends.computeIfAbsent(p.getUniqueId(), x -> new HashSet<>()).add(from);
        friends.computeIfAbsent(from, x -> new HashSet<>()).add(p.getUniqueId());
        save();
        EvadeHCF.msg(p, "You and &f" + name(from) + "&7 are now friends.");
        Player o = Bukkit.getPlayer(from);
        if (o != null) EvadeHCF.msg(o, "You and &f" + p.getName() + "&7 are now friends.");
    }

    /** Takes a player to a realm, never to the friend themselves. */
    private void join(Player p, String realm, String who) {
        if (realm.equals(realm(p)) && !realm.equals("practice")) {
            EvadeHCF.msg(p, "You're already in the same realm as &f" + who + "&7.");
            return;
        }
        // typed as if the player ran the realm command, so combat tags, warmups, duels and the HCF state save all apply
        String cmd = switch (realm) {
            case "hub" -> "/hub";
            case "kitpvp" -> "/kitpvp";
            case "practice" -> "/practice";
            default -> "/hcf";
        };
        p.chat(cmd);
    }

    private void list(Player p) {
        Set<UUID> fs = of(p.getUniqueId());
        if (fs.isEmpty()) {
            EvadeHCF.msg(p, "No friends yet. Add one with &f/friend add <player>&7.");
            return;
        }
        List<UUID> sorted = new ArrayList<>(fs);
        sorted.sort(Comparator.comparing((UUID u) -> Bukkit.getPlayer(u) == null).thenComparing(Friends::name, String.CASE_INSENSITIVE_ORDER));
        long on = sorted.stream().filter(u -> Bukkit.getPlayer(u) != null && p.canSee(Bukkit.getPlayer(u))).count();
        p.sendMessage(EvadeHCF.c("&8&m          &r &d&lFRIENDS &7" + on + "/" + fs.size() + " online &8&m          "));
        for (UUID u : sorted) {
            Player o = Bukkit.getPlayer(u);
            if (o != null && !p.canSee(o)) o = null; // vanished friends show as offline
            if (o == null) {
                OfflinePlayer off = Bukkit.getOfflinePlayer(u);
                long ago = off.getLastSeen() > 0 ? (System.currentTimeMillis() - off.getLastSeen()) / 60000 : -1;
                p.sendMessage(EvadeHCF.c(" &8● &7" + name(u) + " &8" + (ago < 0 ? "offline" : "seen " + (ago < 60 ? ago + "m" : ago < 2880 ? ago / 60 + "h" : ago / 1440 + "d") + " ago")));
                continue;
            }
            String r = realm(o);
            p.sendMessage(EvadeHCF.c(" &a● &f" + o.getName() + " &8in " + pretty(r) + " ")
                    .append(button("&e[JOIN]", "/friend join " + o.getName(), "Go to " + r.toUpperCase(Locale.ROOT))));
        }
        int pending = (int) requests.getOrDefault(p.getUniqueId(), Map.of()).values().stream().filter(t -> System.currentTimeMillis() - t < REQUEST_MS).count();
        if (pending > 0) EvadeHCF.msg(p, "&d" + pending + "&7 friend request" + (pending == 1 ? "" : "s") + " waiting for you.");
    }

    private static Component button(String label, String cmd, String hover) {
        return EvadeHCF.c(label).clickEvent(ClickEvent.runCommand(cmd)).hoverEvent(HoverEvent.showText(EvadeHCF.c("&7" + hover)));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(hcf, () -> {
            if (p.isOnline()) joined(p);
        }, 4L); // after vanish plugins have hidden staff
    }

    private void joined(Player p) {
        Set<UUID> fs = of(p.getUniqueId());
        if (fs.isEmpty()) return;
        int on = 0;
        for (UUID u : fs) {
            Player o = Bukkit.getPlayer(u);
            if (o == null || o == p) continue;
            if (p.canSee(o)) on++; // the count is only friends you can see
            if (!o.canSee(p)) continue; // vanished staff stay quiet
            o.sendActionBar(EvadeHCF.c("&d" + p.getName() + " &7is online"));
            o.sendMessage(EvadeHCF.c("&8[&dFriends&8] &f" + p.getName() + " &7logged on."));
            o.playSound(o.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.5f, 1.6f);
        }
        if (on > 0) {
            int n = on;
            Bukkit.getScheduler().runTaskLater(hcf, () -> {
                if (p.isOnline()) p.sendMessage(EvadeHCF.c("&8[&dFriends&8] &f" + n + " &7friend" + (n == 1 ? " is" : "s are") + " online. ")
                        .append(button("&e[SEE]", "/friends", "Where they are")));
            }, 80L);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        requests.remove(e.getPlayer().getUniqueId());
        lastSent.remove(e.getPlayer().getUniqueId());
    }
}
