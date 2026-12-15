package com.evaderaid.hcf;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.*;

/**
 * Practice parties: /party invite, join, leave, kick, disband, and two kinds of fight, both with no wager:
 * party vs party (/party fight <leader> [kit]) and a split of your own party into two teams (/party split [kit]).
 * Last team standing wins. Fallen players watch the rest of the fight as spectators.
 */
final class PartyFights implements Listener {

    /** Kits that work for teams. Build kits and OP (fire, blocks) and Boxing (hit count) stay 1v1 for now. */
    static final List<String> KITS = List.of("nodebuff", "debuff", "gapple", "soup", "combo", "diamond", "classic", "hcf", "archer", "sumo", "linesumo");
    static final int MAX = 8;

    final class Party {
        UUID leader;
        final LinkedHashSet<UUID> members = new LinkedHashSet<>();

        Party(UUID l) {
            leader = l;
            members.add(l);
        }

        List<Player> online() {
            List<Player> o = new ArrayList<>();
            for (UUID u : members) {
                Player p = Bukkit.getPlayer(u);
                if (p != null) o.add(p);
            }
            return o;
        }

        String leaderName() {
            Player p = Bukkit.getPlayer(leader);
            return p == null ? "?" : p.getName();
        }

        void tell(String s) {
            for (Player p : online()) p.sendMessage(EvadeHCF.c("&d&lPARTY &8» &7" + s));
        }
    }

    final class Fight {
        String custom;
        final KpDuels.DKit kit;
        final KpDuels.Arena arena;
        final List<UUID> red, blue;
        final Set<UUID> alive = new HashSet<>();
        final Map<UUID, Integer> kills = new HashMap<>();
        int countdown = 4, seconds;
        boolean over;

        Fight(KpDuels.DKit kit, KpDuels.Arena arena, List<UUID> red, List<UUID> blue) {
            this.kit = kit;
            this.arena = arena;
            this.red = red;
            this.blue = blue;
            alive.addAll(red);
            alive.addAll(blue);
        }

        boolean live() {
            return !over && countdown <= 0;
        }

        boolean redSide(UUID u) {
            return red.contains(u);
        }

        List<Player> everyone() {
            List<Player> o = new ArrayList<>();
            for (UUID u : red) if (Bukkit.getPlayer(u) != null) o.add(Bukkit.getPlayer(u));
            for (UUID u : blue) if (Bukkit.getPlayer(u) != null) o.add(Bukkit.getPlayer(u));
            return o;
        }

        void tell(String s) {
            for (Player p : everyone()) p.sendMessage(EvadeHCF.c(s));
        }

        long left(boolean redTeam) {
            return (redTeam ? red : blue).stream().filter(alive::contains).count();
        }
    }

    private final EvadeHCF hcf;
    private final KpDuels duels;
    private final Map<UUID, Party> partyOf = new HashMap<>();
    /** invitee -> (party, when) */
    private final Map<UUID, Map.Entry<Party, Long>> invites = new HashMap<>();
    /** challenged leader -> (challenger leader, kit, when) */
    private final Map<UUID, Object[]> challenges = new HashMap<>();
    private final Map<UUID, Fight> fightOf = new HashMap<>();
    private final Set<Fight> fights = new HashSet<>();

    PartyFights(EvadeHCF hcf, KpDuels duels) {
        this.hcf = hcf;
        this.duels = duels;
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 20L, 20L);
    }

    boolean fighting(Player p) {
        return fightOf.containsKey(p.getUniqueId());
    }

    // ---------------------------------------------------------------- commands

    void command(Player p, String[] a) {
        String sub = a.length == 0 ? "info" : a[0].toLowerCase(Locale.ROOT);
        Party pt = partyOf.get(p.getUniqueId());
        switch (sub) {
            case "create" -> {
                if (pt != null) EvadeHCF.bad(p, "You're already in a party. &f/party leave");
                else {
                    partyOf.put(p.getUniqueId(), new Party(p.getUniqueId()));
                    EvadeHCF.msg(p, "Party created. Invite friends with &f/party invite <name>&7.");
                }
            }
            case "invite", "inv", "add" -> {
                if (a.length < 2) {
                    EvadeHCF.bad(p, "Use &f/party invite <name>&c.");
                    return;
                }
                Player t = Bukkit.getPlayerExact(a[1]);
                if (t == null || t == p) {
                    EvadeHCF.bad(p, "Nobody called " + a[1] + " is online.");
                    return;
                }
                if (pt == null) {
                    pt = new Party(p.getUniqueId());
                    partyOf.put(p.getUniqueId(), pt);
                }
                if (!pt.leader.equals(p.getUniqueId())) {
                    EvadeHCF.bad(p, "Only the party leader can invite.");
                    return;
                }
                if (pt.members.size() >= MAX) {
                    EvadeHCF.bad(p, "Parties hold up to " + MAX + " players.");
                    return;
                }
                if (partyOf.containsKey(t.getUniqueId())) {
                    EvadeHCF.bad(p, t.getName() + " is already in a party.");
                    return;
                }
                if (Ignores.blocks(t, p) && !EvadeHCF.staff(p)) {
                    EvadeHCF.bad(p, t.getName() + " isn't taking party invites from you.");
                    return;
                }
                invites.put(t.getUniqueId(), Map.entry(pt, System.currentTimeMillis()));
                pt.tell("&f" + p.getName() + " &7invited &f" + t.getName() + "&7.");
                t.sendMessage(EvadeHCF.c("&d&lPARTY &8» &f" + p.getName() + " &7invited you to their party. ")
                        .append(EvadeHCF.c("&a&l[JOIN]").clickEvent(ClickEvent.runCommand("/party join " + p.getName()))
                                .hoverEvent(HoverEvent.showText(EvadeHCF.c("&7Join &f" + p.getName() + "&7's party")))));
            }
            case "join", "accept" -> {
                if (sub.equals("accept") && a.length > 1 && pt != null && pt.leader.equals(p.getUniqueId()) && challenges.containsKey(p.getUniqueId())) {
                    acceptFight(p, pt);
                    return;
                }
                Map.Entry<Party, Long> inv = invites.remove(p.getUniqueId());
                if (inv == null || System.currentTimeMillis() - inv.getValue() > 120_000 || !partyOf.containsValue(inv.getKey())) {
                    EvadeHCF.bad(p, "You don't have a party invite (they last 2 minutes).");
                    return;
                }
                if (pt != null) {
                    EvadeHCF.bad(p, "Leave your party first: &f/party leave");
                    return;
                }
                Party np = inv.getKey();
                if (np.members.size() >= MAX) {
                    EvadeHCF.bad(p, "That party is full.");
                    return;
                }
                np.members.add(p.getUniqueId());
                partyOf.put(p.getUniqueId(), np);
                np.tell("&f" + p.getName() + " &7joined the party (&f" + np.members.size() + "&7).");
            }
            case "team", "hcf" -> {
                Team tm = hcf.team(p);
                if (tm == null) {
                    EvadeHCF.bad(p, "You're not in an HCF team. Invite people with &f/party invite <name>&c.");
                    return;
                }
                int n = 0;
                for (UUID mu : new ArrayList<>(tm.members.keySet())) {
                    Player t = Bukkit.getPlayer(mu);
                    if (t == null || t == p || partyOf.containsKey(mu)) continue;
                    Party cur = partyOf.get(p.getUniqueId());
                    if (cur != null && cur.members.size() >= MAX) break;
                    command(p, new String[]{"invite", t.getName()});
                    n++;
                }
                if (n == 0) EvadeHCF.bad(p, "No teammates online to invite (or they're already in parties).");
                else EvadeHCF.msg(p, "Invited &f" + n + " &7teammate" + (n == 1 ? "" : "s") + " from &f" + tm.name + "&7. They get a &a[JOIN] &7link in any realm.");
            }
            case "leave" -> leave(p, true);
            case "kick" -> {
                if (pt == null || !pt.leader.equals(p.getUniqueId()) || a.length < 2) {
                    EvadeHCF.bad(p, "Leaders only: &f/party kick <name>");
                    return;
                }
                Player t = Bukkit.getPlayerExact(a[1]);
                if (t == null || !pt.members.contains(t.getUniqueId()) || t == p) {
                    EvadeHCF.bad(p, a[1] + " isn't in your party.");
                    return;
                }
                pt.tell("&f" + t.getName() + " &7was removed from the party.");
                leave(t, false);
            }
            case "disband" -> {
                if (pt == null || !pt.leader.equals(p.getUniqueId())) {
                    EvadeHCF.bad(p, "Only the party leader can disband it.");
                    return;
                }
                pt.tell("The party was disbanded.");
                for (UUID u : new ArrayList<>(pt.members)) partyOf.remove(u);
            }
            case "fight", "duel", "challenge" -> challenge(p, pt, a);
            case "split" -> split(p, pt, a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "nodebuff");
            default -> info(p, pt);
        }
    }

    private void info(Player p, Party pt) {
        if (pt == null) {
            p.sendMessage(EvadeHCF.c("&d&lPARTY &8» &7You're not in a party.\n &f/party invite <name> &8- &7start one\n &f/party fight <leader> [kit] &8- &7party vs party\n &f/party split [kit] &8- &7split your party into two teams\n &7Kits: &f" + String.join(", ", KITS)));
            return;
        }
        StringBuilder sb = new StringBuilder("&d&lPARTY &8» &7Leader &f" + pt.leaderName() + " &8(" + pt.members.size() + "/" + MAX + ")&7: ");
        List<String> names = new ArrayList<>();
        for (UUID u : pt.members) {
            Player m = Bukkit.getPlayer(u);
            names.add(m == null ? "&8offline" : "&f" + m.getName());
        }
        sb.append(String.join("&7, ", names));
        sb.append("\n &f/party fight <leader> [kit]&7, &f/party split [kit]&7, &f/party leave");
        p.sendMessage(EvadeHCF.c(sb.toString()));
    }

    private void leave(Player p, boolean tell) {
        Party pt = partyOf.remove(p.getUniqueId());
        if (pt == null) {
            if (tell) EvadeHCF.bad(p, "You're not in a party.");
            return;
        }
        pt.members.remove(p.getUniqueId());
        leaveFight(p);
        if (tell) EvadeHCF.msg(p, "You left the party.");
        if (pt.members.isEmpty()) return;
        if (pt.leader.equals(p.getUniqueId())) {
            pt.leader = pt.members.iterator().next();
            pt.tell("&f" + pt.leaderName() + " &7is the new party leader.");
        }
        pt.tell("&f" + p.getName() + " &7left the party.");
    }

    private KpDuels.DKit kit(Player p, String id) {
        if (!KITS.contains(id) || !KpDuels.KITS.containsKey(id)) {
            EvadeHCF.bad(p, "Party kits: &f" + String.join(", ", KITS));
            return null;
        }
        return KpDuels.KITS.get(id);
    }

    private boolean allReady(Party pt, Player tellTo) {
        for (Player m : pt.online())
            if (duels.busy(m) || !duels.kp.in(m) || !duels.kp.safe(m.getLocation())) {
                EvadeHCF.bad(tellTo, m.getName() + " isn't free on the KitPvP spawn island.");
                return false;
            }
        return true;
    }

    private void challenge(Player p, Party pt, String[] a) {
        if (pt == null || !pt.leader.equals(p.getUniqueId())) {
            EvadeHCF.bad(p, "Only a party leader can challenge another party.");
            return;
        }
        if (a.length < 2) {
            EvadeHCF.bad(p, "Use &f/party fight <their leader> [kit]&c.");
            return;
        }
        Player t = Bukkit.getPlayerExact(a[1]);
        Party tp = t == null ? null : partyOf.get(t.getUniqueId());
        if (tp == null || tp == pt || !tp.leader.equals(t.getUniqueId())) {
            EvadeHCF.bad(p, a[1] + " doesn't lead a party.");
            return;
        }
        if (Ignores.blocks(t, p) && !EvadeHCF.staff(p)) {
            EvadeHCF.bad(p, t.getName() + " isn't taking party fights from you.");
            return;
        }
        String code = null;
        if (a.length > 2 && duels.custom != null && CustomKits.looksLikeCode(a[2]) && duels.custom.get(a[2]) != null) {
            code = a[2].toUpperCase(Locale.ROOT);
            a = new String[]{a[0], a[1], duels.custom.get(code).base()};
        }
        KpDuels.DKit k = kit(p, a.length > 2 ? a[2].toLowerCase(Locale.ROOT) : "nodebuff");
        if (k == null || !allReady(pt, p)) return;
        challenges.put(t.getUniqueId(), new Object[]{p.getUniqueId(), k.id(), System.currentTimeMillis(), code});
        pt.tell("Challenged &f" + t.getName() + "&7's party (" + tp.members.size() + ") to " + k.name() + (code == null ? "" : " &d(custom " + code + ")") + "&7.");
        t.sendMessage(EvadeHCF.c("&d&lPARTY &8» &f" + p.getName() + "&7's party (" + pt.members.size() + ") challenges yours to " + k.name() + "&7. No wager. ")
                .append(EvadeHCF.c("&a&l[ACCEPT]").clickEvent(ClickEvent.runCommand("/party accept " + p.getName()))
                        .hoverEvent(HoverEvent.showText(EvadeHCF.c("&7Fight &f" + p.getName() + "&7's party")))));
    }

    private void acceptFight(Player p, Party mine) {
        Object[] c = challenges.remove(p.getUniqueId());
        if (c == null || System.currentTimeMillis() - (long) c[2] > 120_000) {
            EvadeHCF.bad(p, "That challenge ran out.");
            return;
        }
        Party theirs = partyOf.get((UUID) c[0]);
        if (theirs == null || !theirs.leader.equals(c[0])) {
            EvadeHCF.bad(p, "That party is gone.");
            return;
        }
        if (!allReady(mine, p) || !allReady(theirs, p)) return;
        List<UUID> r = new ArrayList<>(), b = new ArrayList<>();
        for (Player m : theirs.online()) r.add(m.getUniqueId());
        for (Player m : mine.online()) b.add(m.getUniqueId());
        start(KpDuels.KITS.get((String) c[1]), r, b, p, c.length > 3 ? (String) c[3] : null);
    }

    private void split(Player p, Party pt, String kitId) {
        if (pt == null || !pt.leader.equals(p.getUniqueId())) {
            EvadeHCF.bad(p, "Only a party leader can split the party.");
            return;
        }
        List<Player> on = pt.online();
        if (on.size() < 2) {
            EvadeHCF.bad(p, "You need at least 2 players to split.");
            return;
        }
        KpDuels.DKit k = kit(p, kitId);
        if (k == null || !allReady(pt, p)) return;
        Collections.shuffle(on);
        List<UUID> r = new ArrayList<>(), b = new ArrayList<>();
        for (int i = 0; i < on.size(); i++) (i % 2 == 0 ? r : b).add(on.get(i).getUniqueId());
        start(k, r, b, p);
    }

    // ---------------------------------------------------------------- the fight

    private void start(KpDuels.DKit k, List<UUID> red, List<UUID> blue, Player starter) {
        start(k, red, blue, starter, null);
    }

    /** P58: the custom kit code of the party fight this player is in, or null. */
    String customFor(Player p) {
        Fight f = fightOf.get(p.getUniqueId());
        return f == null ? null : f.custom;
    }

    private void start(KpDuels.DKit k, List<UUID> red, List<UUID> blue, Player starter, String customCode) {
        KpDuels.Arena ar = duels.freeArena(k.id());
        if (ar == null) {
            EvadeHCF.bad(starter, "All the arenas are busy. Try again in a moment.");
            return;
        }
        duels.busy.add(ar.id());
        duels.clean(ar);
        Fight f = new Fight(k, ar, red, blue);
        f.custom = customCode;
        fights.add(f);
        for (UUID u : red) fightOf.put(u, f);
        for (UUID u : blue) fightOf.put(u, f);
        place(f);
        f.tell("&d&lPARTY FIGHT &8» " + k.name() + " &c" + names(red) + " &7vs &9" + names(blue) + " &8• &7map &f" + ar.pretty() + " &8• &7no wager");
    }

    private String names(List<UUID> us) {
        List<String> n = new ArrayList<>();
        for (UUID u : us) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) n.add(p.getName());
        }
        return String.join(", ", n);
    }

    private void place(Fight f) {
        int i = 0;
        for (Player p : f.everyone()) {
            boolean red = f.redSide(p.getUniqueId());
            duels.prep(p, f.kit, red);
            Location base = red ? f.arena.spawnA(duels.world) : f.arena.spawnB(duels.world);
            // spread teammates sideways so they don't stack
            int n = i++ % 4;
            org.bukkit.util.Vector side = base.getDirection().setY(0).normalize().crossProduct(new org.bukkit.util.Vector(0, 1, 0));
            Location at = base.clone().add(side.multiply((n % 2 == 0 ? 1 : -1) * (n / 2 + (n == 0 ? 0 : 1))));
            if (!at.getBlock().isPassable() || at.clone().add(0, -1, 0).getBlock().isPassable()) at = base;
            p.teleport(at);
            p.setWorldBorder(null);
        }
    }

    private void tick() {
        for (Fight f : new ArrayList<>(fights)) {
            if (f.over) continue;
            if (f.countdown > 0) {
                f.countdown--;
                for (Player p : f.everyone())
                    if (f.countdown > 0) p.showTitle(net.kyori.adventure.title.Title.title(EvadeHCF.c("&e" + f.countdown), EvadeHCF.c("&7" + f.kit.name())));
                    else p.showTitle(net.kyori.adventure.title.Title.title(EvadeHCF.c("&a&lFIGHT!"), Component.empty()));
                continue;
            }
            f.seconds++;
            if (f.seconds >= f.kit.limit()) {
                long r = f.left(true), b = f.left(false);
                finish(f, r == b ? null : r > b, "time ran out");
                continue;
            }
            for (Player p : f.everyone())
                p.sendActionBar(EvadeHCF.c("&c" + f.left(true) + " &7alive &8• &9" + f.left(false) + " &7alive &8• &7" + EvadeHCF.time(f.seconds)));
        }
    }

    private void out(Fight f, Player p, String why) {
        if (f.over || !f.alive.remove(p.getUniqueId())) return;
        f.tell("&d&lPARTY FIGHT &8» " + (f.redSide(p.getUniqueId()) ? "&c" : "&9") + p.getName() + " &7" + why);
        p.getInventory().clear();
        for (PotionEffect fx : p.getActivePotionEffects()) p.removePotionEffect(fx.getType());
        p.setGameMode(GameMode.SPECTATOR);
        p.teleport(new Location(duels.world, f.arena.cx() + 0.5, f.arena.cy() + 6, f.arena.cz() + 0.5));
        if (f.left(true) == 0) finish(f, false, "red team wiped out");
        else if (f.left(false) == 0) finish(f, true, "blue team wiped out");
    }

    /** redWon null = draw. */
    private void finish(Fight f, Boolean redWon, String why) {
        if (f.over) return;
        f.over = true;
        String head = redWon == null ? "&e&lDRAW" : redWon ? "&c&lRED TEAM WINS" : "&9&lBLUE TEAM WINS";
        f.tell("&8&m                                        ");
        f.tell(head + " &8(" + why + ") &7" + f.kit.name() + " &8• &7" + EvadeHCF.time(f.seconds));
        f.tell("&c" + names(f.red) + " &8vs &9" + names(f.blue));
        if (!f.kills.isEmpty()) {
            List<String> k = new ArrayList<>();
            f.kills.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(3).forEach(e -> {
                Player p = Bukkit.getPlayer(e.getKey());
                if (p != null) k.add("&f" + p.getName() + " &7" + e.getValue());
            });
            f.tell("&7Most kills: " + String.join("&8, ", k));
        }
        f.tell("&8&m                                        ");
        for (Player p : f.everyone()) {
            boolean won = redWon != null && redWon == f.redSide(p.getUniqueId());
            p.showTitle(net.kyori.adventure.title.Title.title(EvadeHCF.c(redWon == null ? "&e&lDRAW" : won ? "&a&lVICTORY" : "&c&lDEFEAT"), EvadeHCF.c("&7" + why)));
            if (p.getGameMode() != GameMode.SPECTATOR) p.setGameMode(GameMode.ADVENTURE);
            p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 80, 10, false, false));
        }
        Bukkit.getScheduler().runTaskLater(hcf, () -> {
            for (UUID u : new ArrayList<>(f.red.size() + f.blue.size() > 0 ? concat(f) : List.of())) {
                fightOf.remove(u);
                Player p = Bukkit.getPlayer(u);
                if (p != null && p.isOnline() && duels.kp.in(p)) duels.home(p);
            }
            duels.clean(f.arena);
            duels.busy.remove(f.arena.id());
            fights.remove(f);
        }, 60L);
    }

    private static List<UUID> concat(Fight f) {
        List<UUID> l = new ArrayList<>(f.red);
        l.addAll(f.blue);
        return l;
    }

    /** /leave during a fight: counts as falling, then home. */
    boolean leaveFight(Player p) {
        Fight f = fightOf.get(p.getUniqueId());
        if (f == null) return false;
        if (!f.over) out(f, p, "left the fight");
        if (!f.over) {
            fightOf.remove(p.getUniqueId());
            f.red.remove(p.getUniqueId());
            f.blue.remove(p.getUniqueId());
            if (p.isOnline()) duels.home(p);
        }
        return true;
    }

    // ---------------------------------------------------------------- events

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        Fight f = fightOf.get(p.getUniqueId());
        if (f == null) return;
        if (!f.live() || !f.alive.contains(p.getUniqueId())) {
            e.setCancelled(true);
            return;
        }
        if (e instanceof EntityDamageByEntityEvent be) {
            Player a = EvadeHCF.attacker(be.getDamager());
            if (a != null) {
                Fight fa = fightOf.get(a.getUniqueId());
                if (fa != f || !f.alive.contains(a.getUniqueId()) || f.redSide(a.getUniqueId()) == f.redSide(p.getUniqueId())) {
                    e.setCancelled(true); // no friendly fire, no outsiders
                    return;
                }
                if (f.kit.id().equals("archer") && be.getDamager() instanceof Player) {
                    e.setCancelled(true);
                    return;
                }
            }
        }
        e.setCancelled(false);
        if (f.kit.id().endsWith("sumo")) {
            if (e.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK) e.setDamage(0);
            else e.setCancelled(true);
            return;
        }
        if (e.getFinalDamage() >= p.getHealth()) {
            e.setCancelled(true);
            Player k = e instanceof EntityDamageByEntityEvent be ? EvadeHCF.attacker(be.getDamager()) : null;
            if (k != null) f.kills.merge(k.getUniqueId(), 1, Integer::sum);
            out(f, p, k == null ? "died" : "was killed by " + k.getName());
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onMove(PlayerMoveEvent e) {
        Fight f = fightOf.get(e.getPlayer().getUniqueId());
        if (f == null || f.over || !f.alive.contains(e.getPlayer().getUniqueId())) return;
        Location to = e.getTo(), from = e.getFrom();
        if (f.countdown > 0 && (to.getX() != from.getX() || to.getZ() != from.getZ())) {
            Location back = from.clone();
            back.setYaw(to.getYaw());
            back.setPitch(to.getPitch());
            e.setTo(back);
            return;
        }
        if (to.getY() < f.arena.cy() + f.arena.lose()) out(f, e.getPlayer(), f.kit.id().endsWith("sumo") ? "fell off" : "fell");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        leaveFight(p);
        if (partyOf.containsKey(p.getUniqueId())) leave(p, false);
        invites.remove(p.getUniqueId());
        challenges.remove(p.getUniqueId());
    }
}
