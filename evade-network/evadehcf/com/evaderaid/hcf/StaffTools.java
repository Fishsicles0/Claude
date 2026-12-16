package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.metadata.FixedMetadataValue;

import java.security.MessageDigest;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Staff tools from John's master guide (section 2.2 "Staff tools" and the EvadeStaff/EvadeReplay plugins), built into
 * EvadeHCF instead of as separate jars so nothing doubles up:
 * /vanish, /invsee, /ecsee, /alts (accounts seen from the same network, stored only as a hash),
 * /replay (the last fights, as stand-ins you can watch), plus /ct and /energy for everyone.
 */
final class StaffTools implements Listener, CommandExecutor, TabCompleter {
    private final EvadeHCF hcf;
    private final Set<UUID> vanished = new HashSet<>();

    // ---------- replay ----------
    private static final int HZ = 10, SECONDS = 20, CAP = 50;
    /** a position sample, and whether the player swung a hit that landed at that moment */
    record Frame(String world, double x, double y, double z, float yaw, float pitch, boolean hit, boolean hurt) {}

    record Fight(long at, String a, String b, List<Frame> fa, List<Frame> fb, String why) {}

    private final Map<UUID, ArrayDeque<Frame>> buf = new HashMap<>();
    private final Map<UUID, Boolean> hitNow = new HashMap<>(), hurtNow = new HashMap<>();
    private final Map<UUID, Long> lastFight = new HashMap<>();
    private final Deque<Fight> fights = new ArrayDeque<>();

    // ---------- alts ----------
    private final Map<String, Set<String>> byNet = new HashMap<>(); // ip hash -> names

    StaffTools(EvadeHCF hcf) {
        this.hcf = hcf;
        for (String c : List.of("vanish", "invsee", "ecsee", "alts", "replay", "combattag", "energy", "lookup")) {
            var pc = hcf.getCommand(c);
            if (pc != null) {
                pc.setExecutor(this);
                pc.setTabCompleter(this);
            }
        }
        Bukkit.getScheduler().runTaskTimer(hcf, this::sample, 40L, 20L / HZ);
        for (Player p : Bukkit.getOnlinePlayers()) seen(p);
    }

    // ================================================================ vanish

    boolean vanished(Player p) {
        return vanished.contains(p.getUniqueId());
    }

    void setVanish(Player p, boolean on) {
        if (on) vanished.add(p.getUniqueId());
        else vanished.remove(p.getUniqueId());
        p.setMetadata("vanished", new FixedMetadataValue(hcf, on));
        for (Player o : Bukkit.getOnlinePlayers()) {
            if (o == p) continue;
            if (on && !EvadeHCF.staff(o)) o.hidePlayer(hcf, p);
            else o.showPlayer(hcf, p);
        }
        p.sendActionBar(EvadeHCF.c(on ? "&d&lVANISHED &7(only staff can see you)" : "&7You're visible again."));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        seen(p);
        if (!EvadeHCF.staff(p)) for (UUID u : vanished) {
            Player v = Bukkit.getPlayer(u);
            if (v != null) p.hidePlayer(hcf, v);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID u = e.getPlayer().getUniqueId();
        if (vanished.remove(u)) for (Player o : Bukkit.getOnlinePlayers()) o.showPlayer(hcf, e.getPlayer());
        buf.remove(u);
    }

    // ================================================================ alts

    private static String hash(String s) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(("evade-alts:" + s).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(h, 0, 12);
        } catch (Exception e) {
            return Integer.toHexString(s.hashCode());
        }
    }

    private void seen(Player p) {
        if (p.getAddress() == null) return;
        String h = hash(p.getAddress().getAddress().getHostAddress());
        byNet.computeIfAbsent(h, k -> new TreeSet<>(String.CASE_INSENSITIVE_ORDER)).add(p.getName());
    }

    // ================================================================ replay

    private boolean recording(Player p) {
        if (p.getGameMode() == GameMode.SPECTATOR || p.isDead()) return false;
        return hcf.inMap(p.getLocation()) || KitPvp.arena(p.getWorld());
    }

    private void sample() {
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID u = p.getUniqueId();
            boolean fighting = now - lastFight.getOrDefault(u, 0L) < SECONDS * 1000L;
            if (!fighting || !recording(p)) {
                buf.remove(u);
                continue;
            }
            Location l = p.getLocation();
            ArrayDeque<Frame> d = buf.computeIfAbsent(u, k -> new ArrayDeque<>());
            d.addLast(new Frame(l.getWorld().getName(), l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch(),
                    hitNow.remove(u) != null, hurtNow.remove(u) != null));
            while (d.size() > SECONDS * HZ) d.pollFirst();
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player v)) return;
        Player a = EvadeHCF.attacker(e.getDamager());
        if (a == null || a == v) return;
        long now = System.currentTimeMillis();
        lastFight.put(a.getUniqueId(), now);
        lastFight.put(v.getUniqueId(), now);
        hitNow.put(a.getUniqueId(), true);
        hurtNow.put(v.getUniqueId(), true);
        lastFoe.put(v.getUniqueId(), a.getUniqueId());
        lastFoe.put(a.getUniqueId(), v.getUniqueId());
    }

    private final Map<UUID, UUID> lastFoe = new HashMap<>();

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        Player v = e.getEntity();
        Player k = v.getKiller();
        if (k == null) {
            UUID f = lastFoe.get(v.getUniqueId());
            k = f == null ? null : Bukkit.getPlayer(f);
        }
        save(v, k, "death");
    }

    /** Also called by KitPvP and duels, where the lethal hit is cancelled and no death event fires. */
    void save(Player v, Player k, String why) {
        List<Frame> fv = new ArrayList<>(buf.getOrDefault(v.getUniqueId(), new ArrayDeque<>()));
        if (fv.size() < HZ * 2) return; // under 2 seconds: nothing worth watching
        List<Frame> fk = k == null ? List.of() : new ArrayList<>(buf.getOrDefault(k.getUniqueId(), new ArrayDeque<>()));
        fights.addFirst(new Fight(System.currentTimeMillis(), v.getName(), k == null ? "?" : k.getName(), fv, fk, why));
        while (fights.size() > CAP) fights.pollLast();
    }

    private ArmorStand stand(Frame f, World w, String name, Color c) {
        ArmorStand s = w.spawn(new Location(w, f.x(), f.y(), f.z(), f.yaw(), 0), ArmorStand.class, a -> {
            a.setPersistent(false);
            a.setGravity(false);
            a.setInvulnerable(true);
            a.setArms(true);
            a.setBasePlate(false);
            a.customName(EvadeHCF.c("&f" + name + " &8(replay)"));
            a.setCustomNameVisible(true);
            a.addScoreboardTag("evade_replay");
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            if (head.getItemMeta() instanceof SkullMeta sm) {
                sm.setOwningPlayer(Bukkit.getOfflinePlayer(name));
                head.setItemMeta(sm);
            }
            a.getEquipment().setHelmet(head);
            a.getEquipment().setChestplate(dyed(Material.LEATHER_CHESTPLATE, c));
            a.getEquipment().setLeggings(dyed(Material.LEATHER_LEGGINGS, c));
            a.getEquipment().setBoots(dyed(Material.LEATHER_BOOTS, c));
            a.getEquipment().setItemInMainHand(new ItemStack(Material.DIAMOND_SWORD));
        });
        return s;
    }

    private static ItemStack dyed(Material m, Color c) {
        ItemStack i = new ItemStack(m);
        if (i.getItemMeta() instanceof LeatherArmorMeta lm) {
            lm.setColor(c);
            i.setItemMeta(lm);
        }
        return i;
    }

    private void play(Player viewer, Fight f) {
        World w = Bukkit.getWorld(f.fa().get(0).world());
        if (w == null) {
            EvadeHCF.bad(viewer, "That fight's world isn't loaded.");
            return;
        }
        ArmorStand sa = stand(f.fa().get(0), w, f.a(), Color.RED);
        ArmorStand sb = f.fb().isEmpty() ? null : stand(f.fb().get(0), w, f.b(), Color.WHITE);
        Frame first = f.fa().get(0);
        viewer.teleport(new Location(w, first.x() + 4, first.y() + 3, first.z() + 4).setDirection(new org.bukkit.util.Vector(-4, -3, -4)));
        EvadeHCF.msg(viewer, "&dReplaying &f" + f.a() + " &7vs &f" + f.b() + " &8(" + f.fa().size() / HZ + " s, red = " + f.a() + ")&7. Crits mark landed hits.");
        int len = Math.max(f.fa().size(), f.fb().size());
        int offA = len - f.fa().size(), offB = len - f.fb().size(); // both buffers end at the death: line them up at the end
        new org.bukkit.scheduler.BukkitRunnable() {
            int i = 0;

            @Override
            public void run() {
                if (i >= len || !viewer.isOnline() || !sa.isValid()) {
                    sa.remove();
                    if (sb != null) sb.remove();
                    if (viewer.isOnline()) EvadeHCF.msg(viewer, "&7Replay over.");
                    cancel();
                    return;
                }
                move(sa, f.fa(), i - offA, w);
                if (sb != null) move(sb, f.fb(), i - offB, w);
                i++;
            }
        }.runTaskTimer(hcf, 10L, 20L / HZ);
    }

    private static void move(ArmorStand s, List<Frame> fr, int i, World w) {
        if (i < 0 || i >= fr.size()) return;
        Frame f = fr.get(i);
        if (!f.world().equals(w.getName())) return;
        s.teleport(new Location(w, f.x(), f.y(), f.z(), f.yaw(), 0));
        s.setHeadPose(new org.bukkit.util.EulerAngle(Math.toRadians(f.pitch()), 0, 0));
        if (f.hit()) {
            s.setRightArmPose(new org.bukkit.util.EulerAngle(Math.toRadians(-100), 0, 0));
            w.spawnParticle(Particle.SWEEP_ATTACK, s.getLocation().add(s.getLocation().getDirection().multiply(1.2)).add(0, 1.2, 0), 1);
        } else s.setRightArmPose(new org.bukkit.util.EulerAngle(Math.toRadians(-15), 0, 0));
        if (f.hurt()) w.spawnParticle(Particle.CRIT, s.getLocation().add(0, 1.2, 0), 8, 0.2, 0.3, 0.2, 0.1);
    }

    // ================================================================ commands

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        String c = cmd.getName();
        if (c.equals("combattag")) {
            if (!(s instanceof Player p)) return true;
            Long t = hcf.combat.get(p.getUniqueId());
            long left = t == null ? 0 : t - System.currentTimeMillis();
            boolean kp = hcf.kitpvp != null && hcf.kitpvp.tagged(p);
            if (left > 0) EvadeHCF.msg(p, "&cCombat tagged &7for &f" + (left + 999) / 1000 + "s&7. Don't log out.");
            else if (kp) EvadeHCF.msg(p, "&cIn combat &7in KitPvP.");
            else EvadeHCF.msg(p, "&aYou're not combat tagged.");
            return true;
        }
        if (c.equals("energy")) {
            if (!(s instanceof Player p)) return true;
            String h = hcf.classes == null ? null : hcf.classes.hud(p);
            EvadeHCF.msg(p, h == null ? "&7No class on. Wear a full set: gold Bard, leather Archer, chain Rogue, iron Miner." : h);
            return true;
        }
        if (!EvadeHCF.staff(s)) {
            EvadeHCF.bad(s, "Staff only.");
            return true;
        }
        switch (c) {
            case "vanish" -> {
                if (s instanceof Player p) setVanish(p, !vanished(p));
            }
            case "invsee", "ecsee" -> {
                if (!(s instanceof Player p) || a.length < 1) {
                    EvadeHCF.bad(s, "Use &f/" + c + " <player>");
                    return true;
                }
                Player t = Bukkit.getPlayerExact(a[0]);
                if (t == null) {
                    EvadeHCF.bad(s, a[0] + " isn't online.");
                    return true;
                }
                hcf.getLogger().info("STAFF " + p.getName() + " /" + c + " " + t.getName());
                p.openInventory(c.equals("ecsee") ? t.getEnderChest() : t.getInventory());
            }
            case "lookup" -> {
                if (a.length < 1) {
                    EvadeHCF.bad(s, "Use &f/lookup <player>");
                    return true;
                }
                lookup(s, a[0]);
            }
            case "alts" -> {
                if (a.length < 1) {
                    EvadeHCF.bad(s, "Use &f/alts <player>");
                    return true;
                }
                Set<String> out = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
                for (Set<String> names : byNet.values()) if (names.stream().anyMatch(n -> n.equalsIgnoreCase(a[0]))) out.addAll(names);
                out.removeIf(n -> n.equalsIgnoreCase(a[0]));
                EvadeHCF.msg(s, out.isEmpty() ? "&7No other accounts seen on &f" + a[0] + "&7's network since the last restart."
                        : "&7Same network as &f" + a[0] + "&7: &c" + String.join("&7, &c", out) + " &8(since the last restart)");
            }
            case "replay" -> {
                if (!(s instanceof Player p)) return true;
                if (a.length == 0) {
                    if (fights.isEmpty()) {
                        EvadeHCF.msg(p, "&7No fights saved yet. Fights are saved when someone dies after a fight (last " + CAP + ").");
                        return true;
                    }
                    DateTimeFormatter f = DateTimeFormatter.ofPattern("HH:mm").withZone(hcf.extras == null ? ZoneId.of("America/New_York") : hcf.extras.zone);
                    p.sendMessage(EvadeHCF.c("&8&m      &r &d&lREPLAYS &7(newest first, click one) &8&m      "));
                    int i = 1;
                    for (Fight fi : fights) {
                        if (i > 10) break;
                        p.sendMessage(EvadeHCF.c(" &8#" + i + " &7" + f.format(Instant.ofEpochMilli(fi.at())) + " &f" + fi.a() + " &7died to &f" + fi.b() + " &8(" + fi.fa().size() / HZ + " s)")
                                .clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/replay #" + i)));
                        i++;
                    }
                    return true;
                }
                Fight pick = null;
                if (a[0].startsWith("#")) {
                    try {
                        int n = Integer.parseInt(a[0].substring(1));
                        pick = fights.stream().skip(n - 1L).findFirst().orElse(null);
                    } catch (NumberFormatException ignored) {
                    }
                } else for (Fight fi : fights) if (fi.a().equalsIgnoreCase(a[0]) || fi.b().equalsIgnoreCase(a[0])) {
                    pick = fi;
                    break;
                }
                if (pick == null) EvadeHCF.bad(p, "No saved fight for " + a[0] + ". &f/replay &cto list them.");
                else play(p, pick);
            }
            default -> {
            }
        }
        return true;
    }

    /** X32: one staff card with what a moderator needs before acting on someone. */
    private void lookup(CommandSender s, String name) {
        OfflinePlayer op = Bukkit.getPlayerExact(name);
        if (op == null) op = Bukkit.getOfflinePlayerIfCached(name);
        if (op == null || !op.hasPlayedBefore() && !op.isOnline()) {
            EvadeHCF.bad(s, name + " has never joined.");
            return;
        }
        UUID u = op.getUniqueId();
        DateTimeFormatter df = DateTimeFormatter.ofPattern("MMM d, HH:mm").withZone(hcf.extras == null ? ZoneId.of("America/New_York") : hcf.extras.zone);
        Player on = op.getPlayer();
        s.sendMessage(EvadeHCF.c("&8&m        &r &c&l" + op.getName() + " &8&m        "));
        s.sendMessage(EvadeHCF.c(" &7Status: " + (on != null ? "&aOnline &8(" + on.getWorld().getName() + ", " + on.getPing() + " ms" + (vanished(on) ? ", vanished" : "") + ")" : "&cOffline &8(Last seen " + df.format(Instant.ofEpochMilli(op.getLastSeen())) + ")")));
        s.sendMessage(EvadeHCF.c(" &7First joined: &f" + df.format(Instant.ofEpochMilli(op.getFirstPlayed())) + " &8| &7Played: &f" + op.getStatistic(org.bukkit.Statistic.PLAY_ONE_MINUTE) / 72000 + "h"));
        Team t = hcf.team(u);
        s.sendMessage(EvadeHCF.c(" &7Team: " + (t == null ? "&8none" : "&f" + t.name + " &8(DTR " + String.format(Locale.ROOT, "%.2f", t.dtr) + ")")));
        long ban = hcf.banLeft(u);
        Long ct = hcf.combat.get(u);
        s.sendMessage(EvadeHCF.c(" &7Deathban: " + (ban > 0 ? "&c" + (ban + 59_999) / 60_000 + " min left" : "&anone") + " &8| &7Combat: " + (ct != null && ct > System.currentTimeMillis() ? "&ctagged" : "&anone")));
        if (hcf.kitpvp != null) {
            var st = hcf.kitpvp.statsFile();
            s.sendMessage(EvadeHCF.c(" &7KitPvP: &a" + st.getInt("players." + u + ".kills") + " &7kills, &c" + st.getInt("players." + u + ".deaths") + " &7deaths, best streak &f" + st.getInt("players." + u + ".best")));
        }
        Set<String> alts = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        String nm = op.getName();
        for (Set<String> names : byNet.values()) if (nm != null && names.stream().anyMatch(n -> n.equalsIgnoreCase(nm))) alts.addAll(names);
        if (nm != null) alts.removeIf(n -> n.equalsIgnoreCase(nm));
        long saved = fights.stream().filter(f -> f.a().equalsIgnoreCase(nm) || f.b().equalsIgnoreCase(nm)).count();
        s.sendMessage(EvadeHCF.c(" &7Same network: " + (alts.isEmpty() ? "&8None seen" : "&c" + String.join("&7, &c", alts)) + " &8| &7Saved fights: &f" + saved));
        if (s instanceof Player sp && on != null) sp.sendMessage(EvadeHCF.c(" &8[&cInventory&8] ").clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/invsee " + nm))
                .append(EvadeHCF.c("&8[&cEnder chest&8] ").clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/ecsee " + nm)))
                .append(EvadeHCF.c("&8[&cFreeze&8] ").clickEvent(net.kyori.adventure.text.event.ClickEvent.suggestCommand("/freeze " + nm)))
                .append(EvadeHCF.c("&8[&dReplay&8]").clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/replay " + nm))));
        if (s instanceof Player sp2) {
            var row = EvadeHCF.c(" &8[&4Punish&8] ").clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/punish " + nm))
                    .append(EvadeHCF.c("&8[&7Punish history&8] ").clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/punish history " + nm)));
            if (StaffPlus.anticheat())
                row = row.append(EvadeHCF.c("&8[&cAnti-cheat flags&8]").clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/guard info " + nm)));
            sp2.sendMessage(row);
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        if (a.length != 1) return List.of();
        String last = a[0].toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) if (p.getName().toLowerCase(Locale.ROOT).startsWith(last)) out.add(p.getName());
        return out;
    }

    /** Removes any stand-ins left by a replay that was cut short by a restart. */
    static void sweep() {
        for (World w : Bukkit.getWorlds())
            for (ArmorStand s : w.getEntitiesByClass(ArmorStand.class)) if (s.getScoreboardTags().contains("evade_replay")) s.remove();
    }
}
