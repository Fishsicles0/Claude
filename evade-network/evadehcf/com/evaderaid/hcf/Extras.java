package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.block.DoubleChest;
import org.bukkit.block.Sign;
import org.bukkit.block.data.type.WallSign;
import org.bukkit.block.sign.Side;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.InventoryHolder;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * The extra HCF systems: combat loggers, /logout, earned lives and /lives revive, the scheduled daily KOTH,
 * team points and /f top, /f focus, staff /freeze, and [Subclaim] signs on chests.
 */
final class Extras implements Listener {
    static final String LOGGER = "hcf_logger";

    private final EvadeHCF hcf;
    final Map<UUID, Integer> lives = new HashMap<>();
    final Map<String, Integer> points = new HashMap<>(); // team id -> points
    final Map<String, Integer> kothWins = new HashMap<>();
    final Map<String, UUID> focus = new HashMap<>(); // team id -> focused player
    final Set<UUID> frozen = new HashSet<>();
    final Set<UUID> loggerKilled = new HashSet<>(); // their logger died: wipe them when they come back
    private final Map<UUID, UUID> loggers = new HashMap<>(); // player -> villager

    /** A combat logger is still standing, or died while they were away: their login must go through the HCF logger rules. */
    boolean loggerPending(UUID u) {
        return loggers.containsKey(u) || loggerKilled.contains(u);
    }
    private final Map<UUID, ItemStack[]> loggerItems = new HashMap<>(); // villager -> items
    final Set<UUID> safeLogout = new HashSet<>();
    private final Map<UUID, Double> loggerArmour = new HashMap<>();
    private final Map<UUID, Integer> logoutTask = new HashMap<>();
    private String lastKothSlot = "";

    final int maxLives, loggerSeconds, logoutSeconds;
    final List<String> kothTimes;
    final ZoneId zone;

    Extras(EvadeHCF hcf) {
        this.hcf = hcf;
        var c = hcf.getConfig();
        maxLives = c.getInt("lives.max", 3);
        loggerSeconds = c.getInt("combat-logger-seconds", 30);
        logoutSeconds = c.getInt("logout-seconds", 30);
        kothTimes = c.getStringList("koth.schedule");
        ZoneId z;
        try {
            z = ZoneId.of(c.getString("koth.timezone", "America/New_York"));
        } catch (Exception ex) {
            z = ZoneId.of("America/New_York");
        }
        zone = z;
        YamlConfiguration y = hcf.pendingKoth;
        if (y != null) {
            ConfigurationSection s = y.getConfigurationSection("lives");
            if (s != null) for (String k : s.getKeys(false)) lives.put(UUID.fromString(k), s.getInt(k));
            s = y.getConfigurationSection("points");
            if (s != null) for (String k : s.getKeys(false)) points.put(k, s.getInt(k));
            s = y.getConfigurationSection("kothwins");
            if (s != null) for (String k : s.getKeys(false)) kothWins.put(k, s.getInt(k));
            for (String k : y.getStringList("loggerkilled")) loggerKilled.add(UUID.fromString(k));
            lastKothSlot = y.getString("lastKothSlot", "");
        }
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 20L, 20L);
    }

    void save(YamlConfiguration y) {
        lives.forEach((u, n) -> {
            if (n > 0) y.set("lives." + u, n);
        });
        points.forEach((t, n) -> y.set("points." + t, n));
        kothWins.forEach((t, n) -> y.set("kothwins." + t, n));
        y.set("loggerkilled", loggerKilled.stream().map(UUID::toString).collect(Collectors.toList()));
        y.set("lastKothSlot", lastKothSlot);
    }

    int points(Team t) {
        return t.kills + points.getOrDefault(t.id, 0);
    }

    // ================================================================ every second

    private void tick() {
        // scheduled KOTH, with warnings 10, 5 and 1 minute before
        if (!kothTimes.isEmpty() && !hcf.koth.names().isEmpty()) {
            ZonedDateTime now = ZonedDateTime.now(zone);
            for (String hm : kothTimes) {
                String[] p = hm.split(":");
                int h = Integer.parseInt(p[0].trim()), m = Integer.parseInt(p[1].trim());
                ZonedDateTime at = now.withHour(h).withMinute(m).withSecond(0).withNano(0);
                long secs = java.time.Duration.between(now, at).getSeconds();
                if ((secs == 600 || secs == 300 || secs == 60) && Bukkit.getOnlinePlayers().size() >= hcf.getConfig().getInt("koth.min-online", 6))
                    {
                        EvadeHCF.hcfCast(EvadeHCF.c("&9&lKOTH " + kothLabel(kothPick(now.toLocalDate(), hm)) + " &7starts in &f" + (secs / 60) + " minute" + (secs == 60 ? "" : "s") + "&7!"));
                        if (secs == 600) EvadeHCF.discord(":crossed_swords: A KOTH starts on the HCF map in 10 minutes.");
                    }
                String slot = now.toLocalDate() + " " + hm;
                if (secs <= 0 && secs > -60 && !slot.equals(lastKothSlot) && !hcf.koth.running()) {
                    lastKothSlot = slot;
                    List<String> names = new ArrayList<>(hcf.koth.names());
                    // the keeps take turns, slot by slot, so with 4 times a day and 2 keeps each one runs twice a day
                    String pick = kothPick(now.toLocalDate(), hm);
                    int need = hcf.getConfig().getInt("koth.min-online", 6);
                    if (Bukkit.getOnlinePlayers().size() < need)
                        EvadeHCF.hcfCast(EvadeHCF.c("&9&lKOTH &7skipped: it needs &f" + need + " &7players online. Next one at the next slot (&f/schedule&7)."));
                    else if (!hcf.conquest.running() && !hcf.community.citadelRunning() && !hcf.sotw()) { hcf.autoEventStarted(); Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "koth start " + pick); }
                    hcf.save();
                }
            }
        }
        // focus: teammates see where their target is
        for (Map.Entry<String, UUID> e : focus.entrySet()) {
            Team t = hcf.teams.get(e.getKey());
            Player target = Bukkit.getPlayer(e.getValue());
            if (t == null || target == null) continue;
            for (UUID u : t.members.keySet()) {
                Player m = Bukkit.getPlayer(u);
                if (m == null || m.getWorld() != target.getWorld()) continue;
                m.spawnParticle(Particle.DUST, target.getLocation().add(0, 2.6, 0), 4, 0.15, 0.1, 0.15, 0,
                        new Particle.DustOptions(Color.fromRGB(255, 40, 40), 1.6f));
            }
        }
        // frozen players are reminded every few seconds
        if (System.currentTimeMillis() / 1000 % 4 == 0)
            for (UUID u : frozen) {
                Player p = Bukkit.getPlayer(u);
                if (p != null) p.showTitle(net.kyori.adventure.title.Title.title(EvadeHCF.c("&c&lFROZEN"),
                        EvadeHCF.c("&7Don't log out. Join the staff call / follow staff in chat."),
                        net.kyori.adventure.title.Title.Times.times(java.time.Duration.ZERO, java.time.Duration.ofSeconds(5), java.time.Duration.ZERO)));
            }
    }

    String focusHud(Player p) {
        Team t = hcf.team(p);
        if (t == null) return null;
        UUID f = focus.get(t.id);
        Player target = f == null ? null : Bukkit.getPlayer(f);
        if (target == null) return null;
        String d = target.getWorld() == p.getWorld() ? (int) target.getLocation().distance(p.getLocation()) + "m" : target.getWorld().getName();
        return "&4&lFocus &c" + target.getName() + " &7" + d;
    }

    // ================================================================ KOTH rewards, lives, points

    void kothWin(Player p, String koth) {
        kothWin(p, koth, true);
    }

    void kothWin(Player p, String koth, boolean loot) {
        Team t = hcf.team(p);
        if (hcf.progress != null) hcf.progress.eventWin(p);
        if (hcf.recap != null) hcf.recap.kothCap(p);
        if (!loot) { // 1.60.0: this KOTH's prize is its own (e.g. the End KOTH's team Speed III); points and stats still count
            if (t != null) {
                points.merge(t.id, hcf.getConfig().getInt("points.koth", 10), Integer::sum);
                if (hcf.quests != null) hcf.quests.add(t, "koth", 1);
                kothWins.merge(t.id, 1, Integer::sum);
            }
            hcf.save();
            return;
        }
        if (t == null) {
            luckyLife(p);
            hcf.shop.add(p, hcf.getConfig().getInt("shards.per-koth", 25), "KOTH");
            hcf.spawnExtras.giveKey(p, 1, 1, "KOTH win");
            hcf.save();
            return;
        }
        points.merge(t.id, hcf.getConfig().getInt("points.koth", 10), Integer::sum);
        if (hcf.quests != null) hcf.quests.add(t, "koth", 1);
        hcf.shop.onKoth(t);
        kothWins.merge(t.id, 1, Integer::sum);
        // the 0.1% life roll only for members who were actually at the KOTH (not AFK, one per IP)
        for (Player m : took(hcf, t, p.getLocation())) luckyLife(m);
        hcf.teamMsg(t, "KOTH win! Every active online member got a &bRare key&a.");
        hcf.save();
    }

    /** The KOTH bonus: a 1 in 1000 shot at an extra life. */
    void luckyLife(Player p) {
        if (java.util.concurrent.ThreadLocalRandom.current().nextInt(1000) != 0) return;
        giveLife(p.getUniqueId(), 1);
        EvadeHCF.hcfCast(EvadeHCF.c("&6&lLUCKY! &f" + p.getName() + " &7pulled the &f0.1% &7bonus from a KOTH: &aan extra life&7!"));
    }

    /**
     * Online members of a team who took part in the event: within 250 blocks of it in the same world, not AFK
     * (moved, chatted or used a command in the last 5 minutes), and only one reward per IP so alts on the team get nothing.
     */
    static List<Player> took(EvadeHCF hcf, Team t, Location at) {
        List<Player> out = new ArrayList<>();
        Set<String> ips = new HashSet<>();
        long now = System.currentTimeMillis();
        for (Player m : Bukkit.getOnlinePlayers()) {
            if (hcf.team(m) != t) continue;
            if (at != null && (m.getWorld() != at.getWorld() || m.getLocation().distanceSquared(at) > 250 * 250)) continue;
            if (now - Ranks.ACTIVE.getOrDefault(m.getUniqueId(), now) >= Ranks.AFK_AFTER_MS) {
                EvadeHCF.msg(m, "&7You were AFK, so you missed this event's rewards.");
                continue;
            }
            String ip = m.getAddress() == null ? m.getUniqueId().toString() : m.getAddress().getAddress().getHostAddress();
            if (!ips.add(ip)) {
                EvadeHCF.msg(m, "&7Event rewards go to one account per connection.");
                continue;
            }
            out.add(m);
        }
        return out;
    }

    void giveLife(UUID u, int n) {
        lives.put(u, Math.max(0, Math.min(maxLives, lives.getOrDefault(u, 0) + n)));
        Player p = Bukkit.getPlayer(u);
        if (p != null && n > 0) EvadeHCF.msg(p, "You earned a life. You have &f" + lives.get(u) + "&7.");
    }

    void livesCommand(CommandSender s, String[] a) {
        if (a.length >= 2 && a[0].equalsIgnoreCase("revive")) {
            if (!(s instanceof Player p)) return;
            OfflinePlayer o = Bukkit.getOfflinePlayer(a[1]);
            if (hcf.banLeft(o.getUniqueId()) <= 0) {
                EvadeHCF.bad(p, a[1] + " isn't deathbanned.");
                return;
            }
            int have = lives.getOrDefault(p.getUniqueId(), 0);
            if (have <= 0) {
                EvadeHCF.bad(p, "You have no lives. Win KOTHs to earn them.");
                return;
            }
            lives.put(p.getUniqueId(), have - 1);
            hcf.deathban.remove(o.getUniqueId());
            EvadeHCF.hcfCast(EvadeHCF.c("&a" + p.getName() + " &7used a life to revive &a" + o.getName() + "&7."));
            hcf.save();
            return;
        }
        if (a.length >= 2 && a[0].equalsIgnoreCase("send")) { // lives are only ever earned, so passing one on is safe
            if (!(s instanceof Player p)) return;
            OfflinePlayer o = Bukkit.getOfflinePlayer(a[1]);
            if (o.getUniqueId().equals(p.getUniqueId()) || (!o.hasPlayedBefore() && !o.isOnline())) {
                EvadeHCF.bad(p, "Send a life to someone else who has played here.");
                return;
            }
            int have = lives.getOrDefault(p.getUniqueId(), 0);
            if (have <= 0) {
                EvadeHCF.bad(p, "You have no lives to send. Win KOTHs to earn them.");
                return;
            }
            if (lives.getOrDefault(o.getUniqueId(), 0) >= maxLives) {
                EvadeHCF.bad(p, o.getName() + " already has the most lives (" + maxLives + ").");
                return;
            }
            lives.put(p.getUniqueId(), have - 1);
            giveLife(o.getUniqueId(), 1);
            EvadeHCF.msg(p, "Sent a life to &f" + o.getName() + "&7. You have &f" + (have - 1) + "&7 left.");
            if (o.getPlayer() != null) EvadeHCF.msg(o.getPlayer(), "&f" + p.getName() + " &7sent you a life. &f/lives");
            hcf.save();
            return;
        }
        if (a.length >= 3 && a[0].equalsIgnoreCase("give") && EvadeHCF.staff(s)) {
            OfflinePlayer o = Bukkit.getOfflinePlayer(a[1]);
            giveLife(o.getUniqueId(), Integer.parseInt(a[2]));
            EvadeHCF.msg(s, o.getName() + " now has " + lives.getOrDefault(o.getUniqueId(), 0) + " lives.");
            hcf.save();
            return;
        }
        if (s instanceof Player p) {
            EvadeHCF.msg(p, "You have &f" + lives.getOrDefault(p.getUniqueId(), 0) + "&7/" + maxLives + " lives. Earn them by winning KOTHs.");
            EvadeHCF.msg(p, "&f/lives revive <name> &7un-deathbans a player and uses one life. &f/lives send <name> &7gives one away.");
        }
    }

    void top(CommandSender s) {
        List<Team> ts = new ArrayList<>(hcf.teams.values());
        ts.sort((x, y) -> Integer.compare(points(y), points(x)));
        s.sendMessage(EvadeHCF.c("&4&m          &r &c&lᴛᴏᴘ ᴛᴇᴀᴍꜱ &4&m          "));
        if (ts.isEmpty()) s.sendMessage(EvadeHCF.c(" &7No teams yet."));
        for (int i = 0; i < Math.min(10, ts.size()); i++) {
            Team t = ts.get(i);
            s.sendMessage(EvadeHCF.c(" &c" + (i + 1) + ". &f" + t.name + " &8- &c" + points(t) + " pts &7(" + t.kills + " kills, "
                    + kothWins.getOrDefault(t.id, 0) + " KOTH)"));
        }
        s.sendMessage(EvadeHCF.c(" &8Kill = 1 pt, KOTH = " + hcf.getConfig().getInt("points.koth", 10) + " pts"));
    }

    void focusCommand(Player p, String[] a) {
        Team t = hcf.team(p);
        if (t == null) {
            EvadeHCF.bad(p, "You need a team to focus someone.");
            return;
        }
        if (a.length < 2) {
            if (focus.remove(t.id) != null) hcf.teamMsg(t, p.getName() + " cleared the focus.");
            else EvadeHCF.bad(p, "Usage: /f focus <player>");
            return;
        }
        Player target = Bukkit.getPlayerExact(a[1]);
        if (target == null || hcf.team(target) == t) {
            EvadeHCF.bad(p, "Pick an online enemy.");
            return;
        }
        focus.put(t.id, target.getUniqueId());
        if (hcf.firstSteps != null) hcf.firstSteps.focused(p);
        hcf.teamMsg(t, p.getName() + " focused &c" + target.getName() + "&a. A red marker shows above them for your team.");
    }

    // ================================================================ combat loggers and /logout

    /** Called from onQuit. Returns true when a logger villager was left behind. */
    boolean leaveLogger(Player p) {
        if (safeLogout.remove(p.getUniqueId())) return false;
        Location l = p.getLocation();
        List<ItemStack> items = new ArrayList<>();
        for (ItemStack it : p.getInventory().getContents()) if (it != null && !it.getType().isAir()) items.add(it.clone());
        Villager v = l.getWorld().spawn(l, Villager.class, vi -> {
            vi.addScoreboardTag(LOGGER);
            vi.customName(EvadeHCF.c("&c" + p.getName() + " &7(logged out)"));
            vi.setCustomNameVisible(true);
            vi.setAI(false);
            vi.setPersistent(false);
            vi.setRemoveWhenFarAway(false);
            var max = vi.getAttribute(Attribute.MAX_HEALTH);
            if (max != null) max.setBaseValue(Math.max(1, p.getHealth()));
            vi.setHealth(Math.max(1, p.getHealth()));
        });
        loggers.put(p.getUniqueId(), v.getUniqueId());
        var ar = p.getAttribute(Attribute.ARMOR);
        if (ar != null) loggerArmour.put(v.getUniqueId(), ar.getValue());
        loggerItems.put(v.getUniqueId(), items.toArray(new ItemStack[0]));
        // keep the chunk loaded so logging out somewhere nobody is around doesn't make the villager vanish
        org.bukkit.Chunk ch = l.getChunk();
        ch.addPluginChunkTicket(hcf);
        EvadeHCF.hcfCast(EvadeHCF.c("&c" + p.getName() + " &7logged out in combat. Their villager stays for &f" + loggerSeconds + "s&7."));
        Bukkit.getScheduler().runTaskLater(hcf, () -> {
            Entity e = Bukkit.getEntity(v.getUniqueId());
            if (e != null && !e.isDead()) e.remove();
            loggers.remove(p.getUniqueId(), v.getUniqueId());
            loggerItems.remove(v.getUniqueId());
            loggerArmour.remove(v.getUniqueId());
            releaseTicket(ch);
        }, loggerSeconds * 20L);
        return true;
    }

    /** Drop our chunk ticket unless another logger still stands in that chunk. */
    private void releaseTicket(org.bukkit.Chunk ch) {
        for (UUID vid : loggers.values()) {
            Entity o = Bukkit.getEntity(vid);
            if (o != null && o.getLocation().getChunk().equals(ch)) return;
        }
        ch.removePluginChunkTicket(hcf);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onLoggerHurt(EntityDamageByEntityEvent e) {
        if (!e.getEntity().getScoreboardTags().contains(LOGGER)) return;
        Player a = EvadeHCF.attacker(e.getDamager());
        if (a == null) return;
        UUID owner = null;
        for (Map.Entry<UUID, UUID> m : loggers.entrySet()) if (m.getValue().equals(e.getEntity().getUniqueId())) owner = m.getKey();
        if (owner != null && hcf.team(owner) != null && hcf.team(owner) == hcf.team(a)) e.setCancelled(true);
        else if (owner != null && (hcf.hasPvpTimer(a) || hcf.sotw() || hcf.inSafezone(e.getEntity().getLocation()))) {
            e.setCancelled(true);
            EvadeHCF.bad(a, "You can't hit a combat logger right now.");
        } else if (owner != null) {
            hcf.tag(a);
            // the villager wears what the player wore, so it takes the hits the player would have
            Double armour = loggerArmour.get(e.getEntity().getUniqueId());
            if (armour != null) e.setDamage(e.getDamage() * (1 - Math.min(20, armour) * 0.04));
        }
    }

    @EventHandler
    public void onLoggerDeath(EntityDeathEvent e) {
        if (!e.getEntity().getScoreboardTags().contains(LOGGER)) return;
        e.getDrops().clear();
        e.setDroppedExp(0);
        UUID vid = e.getEntity().getUniqueId();
        UUID owner = null;
        for (Map.Entry<UUID, UUID> m : loggers.entrySet()) if (m.getValue().equals(vid)) owner = m.getKey();
        ItemStack[] items = loggerItems.remove(vid);
        if (items != null) for (ItemStack it : items) e.getEntity().getWorld().dropItemNaturally(e.getEntity().getLocation(), it);
        if (owner == null) return;
        loggers.remove(owner);
        loggerKilled.add(owner);
        OfflinePlayer o = Bukkit.getOfflinePlayer(owner);
        Player killer = e.getEntity().getKiller();
        EvadeHCF.hcfCast(EvadeHCF.c("&c" + o.getName() + "&7's combat logger was killed" + (killer != null ? " by &c" + killer.getName() : "") + "&7."));
        hcf.loggerDeath(owner, killer, e.getEntity().getLocation());
        hcf.save();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onJoinLogger(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        UUID vid = loggers.remove(p.getUniqueId());
        if (vid != null) {
            Entity v = Bukkit.getEntity(vid);
            loggerItems.remove(vid);
            if (v instanceof LivingEntity le && !v.isDead()) {
                p.teleport(v.getLocation());
                p.setHealth(Math.min(p.getHealth(), Math.max(1, le.getHealth())));
                v.remove();
            }
        }
        if (loggerKilled.remove(p.getUniqueId())) {
            p.getInventory().clear();
            p.setExp(0);
            p.setLevel(0);
            p.teleport(hcf.hcfSpawn());
            EvadeHCF.bad(p, "Your combat logger was killed while you were away, so you lost your items.");
            hcf.save();
        }
    }

    void logout(Player p) {
        if (logoutTask.containsKey(p.getUniqueId())) return;
        Location start = p.getLocation();
        EvadeHCF.msg(p, "Logging out safely in &f" + logoutSeconds + "s&7. Don't move or take damage.");
        int[] left = {logoutSeconds};
        int id = Bukkit.getScheduler().runTaskTimer(hcf, () -> {
            if (!p.isOnline()) {
                cancelLogout(p, null);
                return;
            }
            if (p.getWorld() != start.getWorld() || p.getLocation().distanceSquared(start) > 0.5) {
                cancelLogout(p, "you moved");
                return;
            }
            if (--left[0] <= 0) {
                cancelLogout(p, null);
                safeLogout.add(p.getUniqueId());
                hcf.combat.remove(p.getUniqueId());
                p.kick(EvadeHCF.c("&a&lLogged out safely.\n\n&7See you soon on Evade Network."));
            } else p.sendActionBar(EvadeHCF.c("&a&lLogout &f" + left[0] + "s"));
        }, 20L, 20L).getTaskId();
        logoutTask.put(p.getUniqueId(), id);
    }

    void cancelLogout(Player p, String why) {
        Integer id = logoutTask.remove(p.getUniqueId());
        if (id == null) return;
        Bukkit.getScheduler().cancelTask(id);
        if (why != null) EvadeHCF.bad(p, "Logout cancelled: " + why + ".");
    }

    @EventHandler(ignoreCancelled = true)
    public void onHurtCancelsLogout(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p) cancelLogout(p, "you took damage");
    }

    // ================================================================ staff freeze

    void freezeCommand(CommandSender s, String[] a) {
        if (!EvadeHCF.staff(s)) {
            EvadeHCF.bad(s, "Staff only.");
            return;
        }
        Player t = a.length < 1 ? null : Bukkit.getPlayerExact(a[0]);
        if (t == null) {
            EvadeHCF.bad(s, "Usage: /freeze <player>");
            return;
        }
        if (frozen.remove(t.getUniqueId())) {
            EvadeHCF.msg(t, "You were unfrozen.");
            t.clearTitle();
            staffMsg("&b" + t.getName() + " &7was unfrozen by &b" + s.getName() + "&7.");
        } else {
            frozen.add(t.getUniqueId());
            EvadeHCF.bad(t, "You were frozen by staff. Do NOT log out, or you'll be banned. Follow staff instructions in chat.");
            staffMsg("&b" + t.getName() + " &7was frozen by &b" + s.getName() + "&7.");
        }
    }

    static void staffMsg(String text) {
        for (Player p : Bukkit.getOnlinePlayers()) if (EvadeHCF.staff(p)) p.sendMessage(EvadeHCF.c("&b&lSTAFF &8» &7" + text));
        Bukkit.getConsoleSender().sendMessage(EvadeHCF.c("&b&lSTAFF &8» &7" + text));
    }

    @EventHandler(ignoreCancelled = true)
    public void onFrozenMove(PlayerMoveEvent e) {
        if (!frozen.contains(e.getPlayer().getUniqueId())) return;
        Location f = e.getFrom(), t = e.getTo();
        if (f.getX() != t.getX() || f.getZ() != t.getZ() || t.getY() > f.getY()) e.setTo(f.setDirection(t.getDirection()));
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFrozenHit(EntityDamageByEntityEvent e) {
        Player a = EvadeHCF.attacker(e.getDamager());
        if (a != null && frozen.contains(a.getUniqueId()) || e.getEntity() instanceof Player v && frozen.contains(v.getUniqueId()))
            e.setCancelled(true);
    }

    @EventHandler
    public void onFrozenQuit(PlayerQuitEvent e) {
        cancelLogout(e.getPlayer(), null);
        if (frozen.remove(e.getPlayer().getUniqueId()))
            staffMsg("&c&l" + e.getPlayer().getName() + " LOGGED OUT WHILE FROZEN.");
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFrozenCommand(PlayerCommandPreprocessEvent e) {
        if (!frozen.contains(e.getPlayer().getUniqueId())) return;
        String c = e.getMessage().toLowerCase(Locale.ROOT);
        if (c.startsWith("/msg ") || c.startsWith("/r ") || c.startsWith("/tell ") || c.startsWith("/w ")) return;
        e.setCancelled(true);
        EvadeHCF.bad(e.getPlayer(), "You're frozen.");
    }

    // ================================================================ subclaims

    @EventHandler(ignoreCancelled = true)
    public void onSubclaimSign(SignChangeEvent e) {
        String first = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(
                Objects.requireNonNullElse(e.line(0), net.kyori.adventure.text.Component.empty())).trim();
        if (!first.equalsIgnoreCase("[subclaim]")) return;
        Team t = hcf.team(e.getPlayer());
        if (t == null || hcf.claimAt(e.getBlock().getLocation()) != t) {
            EvadeHCF.bad(e.getPlayer(), "Subclaims only work in your own team's claim.");
            e.setCancelled(true);
            return;
        }
        e.line(0, EvadeHCF.c("&4&l[Subclaim]"));
        boolean any = false;
        for (int i = 1; i < 4; i++) {
            String n = e.line(i) == null ? "" : net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(e.line(i)).trim();
            any |= !n.isEmpty();
        }
        if (!any) e.line(1, EvadeHCF.c(e.getPlayer().getName()));
        EvadeHCF.msg(e.getPlayer(), "Subclaim made. Only the names on the sign (and leaders/captains) can open it.");
    }

    /** Names allowed by [Subclaim] signs on this container (or its other half), or null if it has none. */
    private Set<String> subclaimNames(Block b) {
        List<Block> parts = new ArrayList<>(List.of(b));
        BlockState st = b.getState();
        if (st instanceof org.bukkit.block.Chest ch && ch.getInventory().getHolder() instanceof DoubleChest dc) {
            for (InventoryHolder h : new InventoryHolder[]{dc.getLeftSide(), dc.getRightSide()})
                if (h instanceof org.bukkit.block.Chest c2 && !c2.getBlock().equals(b)) parts.add(c2.getBlock());
        }
        Set<String> names = null;
        for (Block part : parts)
            for (BlockFace f : new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST, BlockFace.UP}) {
                Block s = part.getRelative(f);
                if (!(s.getState() instanceof Sign sign)) continue;
                if (f != BlockFace.UP && !(s.getBlockData() instanceof WallSign ws && ws.getFacing() == f)) continue;
                var side = sign.getSide(Side.FRONT);
                String first = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(side.line(0)).trim();
                if (!first.equalsIgnoreCase("[subclaim]")) continue;
                if (names == null) names = new HashSet<>();
                for (int i = 1; i < 4; i++)
                    names.add(net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(side.line(i)).trim().toLowerCase(Locale.ROOT));
            }
        return names;
    }

    private boolean subclaimDenied(Player p, Block b) {
        if (EvadeHCF.staff(p) && p.getGameMode() == GameMode.CREATIVE) return false;
        Team owner = hcf.claimAt(b.getLocation());
        if (owner == null || owner.raidable() || owner != hcf.team(p)) return false;
        Team.Role r = owner.members.get(p.getUniqueId());
        if (r == Team.Role.LEADER || r == Team.Role.CAPTAIN) return false;
        Set<String> names = subclaimNames(b);
        return names != null && !names.contains(p.getName().toLowerCase(Locale.ROOT));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onOpenSubclaim(PlayerInteractEvent e) {
        if (e.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null) return;
        if (!(e.getClickedBlock().getState() instanceof Container)) return;
        if (subclaimDenied(e.getPlayer(), e.getClickedBlock())) {
            e.setCancelled(true);
            EvadeHCF.bad(e.getPlayer(), "That chest is subclaimed. Your name isn't on the sign.");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreakSubclaim(BlockBreakEvent e) {
        Block b = e.getBlock();
        Block target = b.getState() instanceof Container ? b
                : b.getBlockData() instanceof WallSign ws ? b.getRelative(ws.getFacing().getOppositeFace())
                : b.getBlockData() instanceof org.bukkit.block.data.type.Sign ? b.getRelative(org.bukkit.block.BlockFace.DOWN) : null;
        if (target != null && target.getState() instanceof Container && subclaimDenied(e.getPlayer(), target)) {
            e.setCancelled(true);
            EvadeHCF.bad(e.getPlayer(), "That chest is subclaimed.");
        }
    }

    /** No draining a subclaimed chest from below with a hopper. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHopperUnder(org.bukkit.event.block.BlockPlaceEvent e) {
        if (e.getBlock().getType() != Material.HOPPER) return;
        for (Block above : new Block[]{e.getBlock().getRelative(0, 1, 0), e.getBlockAgainst()})
            if (above.getState() instanceof Container && subclaimDenied(e.getPlayer(), above)) {
                e.setCancelled(true);
                EvadeHCF.bad(e.getPlayer(), "You can't put a hopper on a subclaimed chest.");
                return;
            }
    }

    // ================================================================ /schedule

    /** Which KOTH runs in a slot: the zones take turns, slot by slot. */
    String kothPick(java.time.LocalDate day, String hm) {
        List<String> names = new ArrayList<>(hcf.koth.names());
        if (names.isEmpty()) return "?";
        return names.get((int) Math.floorMod(day.toEpochDay() * kothTimes.size() + kothTimes.indexOf(hm), (long) names.size()));
    }

    /** "(Nether)", "(End)" or the keep's name. */
    String kothLabel(String name) {
        for (Koth.Zone z : hcf.koth.allZones())
            if (z.name().equalsIgnoreCase(name)) return z.world().endsWith("_nether") ? "&c(Nether)" : z.world().endsWith("_the_end") ? "&5(End)" : "&f(" + z.name() + ")";
        return "&f(" + name + ")";
    }

    /** The next KOTH slot's zone. */
    String nextKothName() {
        ZonedDateTime now = ZonedDateTime.now(zone);
        ZonedDateTime best = null;
        String bestHm = null;
        for (String hm : kothTimes) {
            String[] p = hm.split(":");
            ZonedDateTime at = now.withHour(Integer.parseInt(p[0].trim())).withMinute(Integer.parseInt(p[1].trim())).withSecond(0).withNano(0);
            if (!at.isAfter(now)) at = at.plusDays(1);
            if (best == null || at.isBefore(best)) {
                best = at;
                bestHm = hm;
            }
        }
        return best == null ? "?" : kothPick(best.toLocalDate(), bestHm);
    }

    void schedule(CommandSender s) {
        ZonedDateTime now = ZonedDateTime.now(zone);
        s.sendMessage(EvadeHCF.c("&4&m          &r &c&lꜱᴄʜᴇᴅᴜʟᴇ &4&m          "));
        if (hcf.sotw()) s.sendMessage(EvadeHCF.c(" &a&lSOTW &7ends in &f" + EvadeHCF.time((hcf.sotwEnd - System.currentTimeMillis()) / 1000)));
        // the daily events, soonest first; gated ones say what they need
        int online = Bukkit.getOnlinePlayers().size(), kNeed = hcf.getConfig().getInt("koth.min-online", 6), eNeed = hcf.getConfig().getInt("events.min-online", 4);
        record Row(String name, long secs, boolean live, int need) {}
        List<Row> rows = new ArrayList<>();
        if (!kothTimes.isEmpty()) rows.add(new Row("&9&lKOTH " + kothLabel(nextKothName()), EventsPlus.secsUntil(kothTimes, zone), hcf.koth.running(), kNeed));
        long st = hcf.eventsPlus.stairSecs();
        if (st >= 0 || hcf.eventsPlus.stairLive()) rows.add(new Row("&b&lStairway to Heaven", st, hcf.eventsPlus.stairLive(), eNeed));
        long dc = hcf.eventsPlus.dtcSecs();
        if (dc >= 0 || hcf.eventsPlus.coreLive()) rows.add(new Row("&5&lDestroy the Core", dc, hcf.eventsPlus.coreLive(), eNeed));
        rows.add(new Row("&e&lTreasure Hunt", HcfPlus.huntSecs(), hcf.plus.huntLive(), eNeed));
        if (hcf.seasons != null) {
            long so = hcf.seasons.secsUntil("sotw-schedule"), eo = hcf.seasons.secsUntil("eotw-schedule");
            if (so > 0) rows.add(new Row("&a&lSOTW &8(start of the world)", so, false, 0));
            if (eo > 0) rows.add(new Row("&4&lEOTW &8(end of the world)", eo, false, 0));
        }
        long ft = hcf.tournament.secsUntil();
        boolean ftLive = hcf.tournament.state != Tournament.State.IDLE;
        if (hcf.kitpvp != null && hcf.kitpvp.duels != null && hcf.kitpvp.duels.cup != null)
            rows.add(new Row("&b&lPractice Cup " + hcf.kitpvp.duels.cup.nextKitName() + " &8(4+ players)", hcf.kitpvp.duels.cup.secsUntil(), hcf.kitpvp.duels.cup.live(), 0));
        rows.add(new Row("&6&lMeteor Shower &8(about", hcf.plus.meteorSecs(), hcf.plus.meteorLive(), eNeed));
        if (hcf.moreEvents != null) rows.addAll(hcf.moreEvents.rows().stream().map(r -> new Row((String) r[0], (Long) r[1], (Boolean) r[2], eNeed)).toList());
        rows.sort(Comparator.comparingLong(r -> r.live() ? -1 : r.secs() < 0 ? Long.MAX_VALUE : r.secs()));
        Row first = rows.isEmpty() ? null : rows.get(0);
        if (first != null) s.sendMessage(EvadeHCF.c(first.live() ? " &a&lLIVE NOW: " + first.name().replace(" &8(about", "") : " &fNext: " + first.name().replace(" &8(about", "") + " &7in &f" + EvadeHCF.time(first.secs())));
        if (kothTimes.isEmpty()) s.sendMessage(EvadeHCF.c(" &9KOTH &7is started by staff."));
        for (Row r : rows) {
            String when = r.live() ? "&aLive now" : r.secs() < 0 ? "&7Staff only" : (r.name().endsWith("(about") ? "&f" + EvadeHCF.time(r.secs()) + "&8)" : "&7in &f" + EvadeHCF.time(r.secs()));
            String gate = !r.live() && online < r.need() ? " &c(needs " + r.need() + " online)" : "";
            s.sendMessage(EvadeHCF.c(" " + r.name() + " " + when + gate));
        }
        // weekly events, soonest first
        List<Map.Entry<Long, String>> weekly = new ArrayList<>();
        weekly.add(Map.entry(hcf.conquest.running() ? -1L : hcf.conquest.secsNext(), " &6&lConquest&7: Weekly, " + (hcf.conquest.running() ? "&aLive now" : hcf.conquest.next())));
        weekly.add(Map.entry(hcf.community.citadelRunning() ? -1L : hcf.community.citadelSecs(), " &4&lCitadel&7: Weekly, " + (hcf.community.citadelRunning() ? "&aLive now" : hcf.community.citadelNext())
                + (hcf.community.lastCitadelWinner.isEmpty() ? "" : " &8• &7held by &c" + hcf.community.lastCitadelWinner)));
        if (ft >= 0 || ftLive) weekly.add(Map.entry(ftLive ? -1L : ft, " &d&lFaction Tournament &7weekly, " + (ftLive ? "&aLive now" : hcf.getConfig().getString("team-tournament.day", "FRIDAY").substring(0, 1)
                + hcf.getConfig().getString("team-tournament.day", "FRIDAY").substring(1, 3).toLowerCase(Locale.ROOT) + " " + hcf.getConfig().getString("team-tournament.time", "21:00") + " ET &8(in " + EvadeHCF.time(ft) + ") &8(4+ teams)")));
        weekly.sort(Map.Entry.comparingByKey());
        for (var w : weekly) s.sendMessage(EvadeHCF.c(w.getValue()));
        s.sendMessage(EvadeHCF.c(" &a&lMOTW &7" + HcfPlus.motwState() + " &8(Mon 12-5 PM ET: under 5h on the map? fresh 30 min PvP timer, once a map)"));
        s.sendMessage(EvadeHCF.c(" &c&lCare packages &7every &f" + hcf.getConfig().getInt("care-package.every-minutes", 45) + " min &7with " + hcf.getConfig().getInt("care-package.min-players", 4) + "+ online"));
        if (hcf.koth.running()) s.sendMessage(EvadeHCF.c(" &a● A KOTH is live now: " + hcf.koth.hud()));
        long gap = hcf.getConfig().getInt("events.gap-minutes", 15) * 60L - (System.currentTimeMillis() - hcf.lastAutoEvent) / 1000;
        s.sendMessage(EvadeHCF.c(" &7Auto events need &f" + hcf.getConfig().getInt("events.min-online", 4) + "+ &7online and &f"
                + hcf.getConfig().getInt("events.gap-minutes", 15) + " min &7between them. "
                + (hcf.autoEventOk() ? "&aReady now." : gap > 0 ? "&eNext allowed in " + EvadeHCF.time(gap) + "." : "&eWaiting for players.")));
        s.sendMessage(EvadeHCF.c(" &7Map: &f" + (hcf.borderRadius * 2) + "x" + (hcf.borderRadius * 2) + "&7, warzone &f" + hcf.warzoneRadius
                + "&7, teams of &f" + hcf.roster + "&7, deathban &f" + hcf.banRule() + "&7."));
        s.sendMessage(EvadeHCF.c(" &7New teams lose no DTR for their first &f" + hcf.graceHours + "h&7."));
        s.sendMessage(EvadeHCF.c(" &6&lTeam quests &7three new ones every Monday: &f/f quests"));
        if (hcf.eventsMax != null) {
            Team th = hcf.eventsMax.citadelHolder();
            s.sendMessage(EvadeHCF.c(" &6&lEvent wins &f/events top &8• &f/events me &8• &f/events recent" + (th == null ? "" : " &8• &4Citadel treasury: &c" + th.name)));
        }
        s.sendMessage(EvadeHCF.c(" &7First 3h after SOTW: deaths cost half DTR. Event alerts also go to our Discord."));
        s.sendMessage(EvadeHCF.c(" &7No store, ever. Everything is earned. &8(/store)"));
    }

    // ================================================================ staff: last deaths and /restore

    record Death(long at, String cause, ItemStack[] items, int level) {
    }

    final Map<UUID, Deque<Death>> deaths = new HashMap<>();

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeathSnapshot(org.bukkit.event.entity.PlayerDeathEvent e) {
        Player p = e.getEntity();
        List<ItemStack> items = new ArrayList<>();
        for (ItemStack it : p.getInventory().getContents()) if (it != null && !it.getType().isAir()) items.add(it.clone());
        String cause = p.getKiller() != null ? "killed by " + p.getKiller().getName()
                : p.getLastDamageCause() != null ? p.getLastDamageCause().getCause().name().toLowerCase(Locale.ROOT) : "unknown";
        Deque<Death> d = deaths.computeIfAbsent(p.getUniqueId(), k -> new ArrayDeque<>());
        d.addFirst(new Death(System.currentTimeMillis(), cause, items.toArray(new ItemStack[0]), p.getLevel()));
        while (d.size() > 5) d.removeLast();
    }

    void restoreCommand(CommandSender s, String[] a, boolean list) {
        if (!EvadeHCF.staff(s)) {
            EvadeHCF.bad(s, "Staff only.");
            return;
        }
        if (a.length < 1) {
            EvadeHCF.bad(s, list ? "Usage: /lastdeaths <player>" : "Usage: /restore <player> [death #]");
            return;
        }
        OfflinePlayer o = Bukkit.getOfflinePlayer(a[0]);
        Deque<Death> d = deaths.get(o.getUniqueId());
        if (d == null || d.isEmpty()) {
            EvadeHCF.bad(s, "No deaths saved for " + a[0] + " since the last restart.");
            return;
        }
        List<Death> ds = new ArrayList<>(d);
        if (list) {
            for (int i = 0; i < ds.size(); i++) {
                Death x = ds.get(i);
                s.sendMessage(EvadeHCF.c(" &c#" + (i + 1) + " &f" + EvadeHCF.time((System.currentTimeMillis() - x.at()) / 1000) + " ago &7- " + x.cause()
                        + " &8(" + x.items().length + " stacks, lvl " + x.level() + ")"));
            }
            return;
        }
        int n = a.length > 1 ? Integer.parseInt(a[1]) : 1;
        if (n < 1 || n > ds.size()) {
            EvadeHCF.bad(s, "Pick a death from 1 to " + ds.size() + ".");
            return;
        }
        Player p = o.getPlayer();
        if (p == null) {
            EvadeHCF.bad(s, a[0] + " must be online.");
            return;
        }
        Death x = ds.get(n - 1);
        for (ItemStack it : p.getInventory().addItem(x.items()).values()) p.getWorld().dropItemNaturally(p.getLocation(), it);
        p.setLevel(Math.max(p.getLevel(), x.level()));
        d.remove(x);
        EvadeHCF.msg(p, "Staff restored the items from one of your deaths.");
        staffMsg("&b" + s.getName() + " &7restored death #" + n + " for &b" + p.getName() + "&7 (" + x.cause() + ").");
    }

    // ================================================================ O60: PvP timer can't grief or gear up

    private boolean timerLocked(Player p) {
        return hcf.getConfig().getBoolean("pvp-timer-locks", true) // O60: set false to revert
                && p.getGameMode() == org.bukkit.GameMode.SURVIVAL && hcf.inMap(p.getLocation()) && hcf.hasPvpTimer(p);
    }

    @EventHandler(ignoreCancelled = true)
    public void onTimerPlace(org.bukkit.event.block.BlockPlaceEvent e) {
        Material m = e.getBlockPlaced().getType();
        if ((m == Material.COBWEB || m == Material.TNT || m.name().endsWith("ANVIL")) && timerLocked(e.getPlayer())) {
            e.setCancelled(true);
            EvadeHCF.bad(e.getPlayer(), "You can't place that with a PvP timer. &f/pvp enable &cto end it.");
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onTimerLava(org.bukkit.event.player.PlayerBucketEmptyEvent e) {
        if (e.getBucket() == Material.LAVA_BUCKET && timerLocked(e.getPlayer())) {
            e.setCancelled(true);
            EvadeHCF.bad(e.getPlayer(), "No lava with a PvP timer.");
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onTimerFire(org.bukkit.event.player.PlayerInteractEvent e) {
        if (e.getItem() != null && e.getItem().getType() == Material.FLINT_AND_STEEL && e.getAction() == org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK && timerLocked(e.getPlayer())) {
            e.setCancelled(true);
            EvadeHCF.bad(e.getPlayer(), "No fire with a PvP timer.");
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onTimerPickup(org.bukkit.event.entity.EntityPickupItemEvent e) {
        if (!(e.getEntity() instanceof Player p) || !timerLocked(p)) return;
        Material m = e.getItem().getItemStack().getType();
        if (m == Material.BOW || m == Material.DIAMOND_SWORD || m == Material.DIAMOND_HELMET || m == Material.DIAMOND_CHESTPLATE
                || m == Material.DIAMOND_LEGGINGS || m == Material.DIAMOND_BOOTS) e.setCancelled(true);
    }
}