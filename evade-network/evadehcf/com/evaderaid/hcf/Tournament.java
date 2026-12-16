package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionType;

import java.util.*;

/**
 * Faction tournament: teams sign up, then fight one match at a time in a sky arena above spawn with the same kit.
 * Nobody really dies, nothing is lost: inventories are put back after each fight. Winners get shards and F-Top points.
 */
final class Tournament implements Listener {
    enum State {IDLE, SIGNUP, RUNNING}

    private record Saved(ItemStack[] inv, ItemStack[] armor, ItemStack off, double health, int food, Collection<PotionEffect> fx, Location at) {
    }

    private final EvadeHCF hcf;
    State state = State.IDLE;
    private final List<String> signed = new ArrayList<>();
    private List<String> round = new ArrayList<>();
    private final List<String> winners = new ArrayList<>();
    private String a, b;
    private final Map<UUID, String> fighting = new HashMap<>();
    private final Map<UUID, Saved> saved = new HashMap<>();
    private long fightFrom;
    private int roundNo;
    private static final int Y = 220, HALF = 16;

    Tournament(EvadeHCF hcf) {
        this.hcf = hcf;
        Bukkit.getScheduler().runTaskTimer(hcf, this::schedule, 100L, 20L);
    }

    private String lastSlot = "";
    private boolean auto;

    /** Seconds until the next scheduled faction tournament (-1 if turned off). */
    long secsUntil() {
        var c = hcf.getConfig();
        if (!c.getBoolean("team-tournament.enabled", true)) return -1;
        java.time.ZoneId z;
        try {
            z = java.time.ZoneId.of(c.getString("team-tournament.timezone", "America/New_York"));
        } catch (Exception ex) {
            z = java.time.ZoneId.of("America/New_York");
        }
        java.time.DayOfWeek day;
        try {
            day = java.time.DayOfWeek.valueOf(c.getString("team-tournament.day", "FRIDAY").toUpperCase(Locale.ROOT));
        } catch (Exception ex) {
            day = java.time.DayOfWeek.FRIDAY;
        }
        java.time.ZonedDateTime now = java.time.ZonedDateTime.now(z);
        String[] hm = c.getString("team-tournament.time", "21:00").split(":");
        java.time.ZonedDateTime at = now.withHour(Integer.parseInt(hm[0].trim())).withMinute(Integer.parseInt(hm[1].trim())).withSecond(0).withNano(0);
        while (at.getDayOfWeek() != day || !at.isAfter(now)) at = at.plusDays(1);
        return java.time.Duration.between(now, at).getSeconds();
    }

    /** O87: the team tournament runs itself every week (default Friday 9 PM ET): sign-ups 10 minutes before, 4+ teams. */
    private void schedule() {
        var c = hcf.getConfig();
        if (!c.getBoolean("team-tournament.enabled", true)) return;
        java.time.ZoneId z;
        try {
            z = java.time.ZoneId.of(c.getString("team-tournament.timezone", "America/New_York"));
        } catch (Exception ex) {
            z = java.time.ZoneId.of("America/New_York");
        }
        java.time.ZonedDateTime now = java.time.ZonedDateTime.now(z);
        java.time.DayOfWeek day;
        try {
            day = java.time.DayOfWeek.valueOf(c.getString("team-tournament.day", "FRIDAY").toUpperCase(Locale.ROOT));
        } catch (Exception ex) {
            day = java.time.DayOfWeek.FRIDAY;
        }
        if (now.getDayOfWeek() != day) return;
        String[] hm = c.getString("team-tournament.time", "21:00").split(":");
        java.time.ZonedDateTime at = now.withHour(Integer.parseInt(hm[0].trim())).withMinute(Integer.parseInt(hm[1].trim())).withSecond(0).withNano(0);
        long secs = java.time.Duration.between(now, at).getSeconds();
        String slot = now.toLocalDate().toString();
        if (state == State.IDLE && secs <= 600 && secs > 540 && !slot.equals(lastSlot)) {
            lastSlot = slot;
            // scheduled tournaments aren't held back by the HCF event-spacing gate; only their own 4+ team minimum applies
            command(Bukkit.getConsoleSender(), new String[]{"open"});
            auto = true;
            joinLine("10 minutes");
        }
        if (auto && state == State.SIGNUP) {
            if (secs == 300 || secs == 60) joinLine((secs / 60) + " minute" + (secs == 60 ? "" : "s"));
            if (secs <= 0) {
                auto = false;
                int need = c.getInt("team-tournament.min-teams", 4);
                if (signed.size() < need) {
                    state = State.IDLE;
                    EvadeHCF.hcfCast(EvadeHCF.c("&d&lTournament &7cancelled: it needs &f" + need + " teams &7(" + signed.size() + " signed up)."));
                } else {
                    hcf.autoEventStarted();
                    command(Bukkit.getConsoleSender(), new String[]{"start"});
                }
            }
        }
    }

    private void joinLine(String in) {
        EvadeHCF.hcfCast(EvadeHCF.c("&d&lFACTION TOURNAMENT &7starts in &f" + in + "&7 on the HCF map. Leaders and captains: ")
                .append(EvadeHCF.c("&a&l[SIGN UP]").clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/tournament join"))
                        .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(EvadeHCF.c("&7Sign your team up")))));
    }

    boolean inArena(Location l) {
        World w = hcf.world();
        return l != null && w != null && l.getWorld() == w && Math.abs(l.getBlockX()) <= HALF + 1 && Math.abs(l.getBlockZ()) <= HALF + 1
                && l.getBlockY() >= Y - 1 && l.getBlockY() <= Y + 12;
    }

    private void build() {
        World w = hcf.world();
        for (int x = -HALF - 1; x <= HALF + 1; x++)
            for (int z = -HALF - 1; z <= HALF + 1; z++) {
                boolean edge = Math.abs(x) == HALF + 1 || Math.abs(z) == HALF + 1;
                w.getBlockAt(x, Y - 1, z).setType(edge ? Material.POLISHED_BLACKSTONE_BRICKS
                        : (x == 0 || z == 0) ? Material.RED_NETHER_BRICKS : ((x + z) & 1) == 0 ? Material.BLACKSTONE : Material.POLISHED_BLACKSTONE, false);
                for (int y = Y; y <= Y + 10; y++)
                    w.getBlockAt(x, y, z).setType(edge ? (y <= Y + 1 ? Material.RED_STAINED_GLASS : Material.BARRIER) : Material.AIR, false);
                w.getBlockAt(x, Y + 11, z).setType(Material.BARRIER, false);
            }
        for (int[] o : new int[][]{{-HALF, -HALF}, {HALF, -HALF}, {-HALF, HALF}, {HALF, HALF}}) w.getBlockAt(o[0], Y, o[1]).setType(Material.SHROOMLIGHT, false);
    }

    private Location side(boolean first) {
        Location l = new Location(hcf.world(), first ? -HALF + 3.5 : HALF - 2.5, Y, 0.5);
        l.setYaw(first ? -90 : 90);
        return l;
    }

    // ================================================================ commands

    void command(CommandSender s, String[] a0) {
        String sub = a0.length == 0 ? "status" : a0[0].toLowerCase(Locale.ROOT);
        boolean staff = EvadeHCF.staff(s);
        switch (sub) {
            case "join" -> {
                if (!(s instanceof Player p)) return;
                Team t = hcf.team(p);
                if (state != State.SIGNUP) EvadeHCF.bad(p, "Sign-ups aren't open.");
                else if (t == null) EvadeHCF.bad(p, "You need a team. /f create <name>");
                else if (!t.isOfficer(p.getUniqueId())) EvadeHCF.bad(p, "Only the leader or a captain can sign the team up.");
                else if (signed.contains(t.id)) EvadeHCF.bad(p, "Your team is already in.");
                else {
                    signed.add(t.id);
                    EvadeHCF.hcfCast(EvadeHCF.c("&d&lTournament &c" + t.name + " &7signed up &8(" + signed.size() + " teams)"));
                }
            }
            case "leave" -> {
                if (!(s instanceof Player p)) return;
                Team t = hcf.team(p);
                if (state == State.SIGNUP && t != null && t.isOfficer(p.getUniqueId()) && signed.remove(t.id))
                    EvadeHCF.msg(p, "Your team left the tournament.");
                else EvadeHCF.bad(p, "Nothing to leave.");
            }
            case "open" -> {
                if (!staff) return;
                if (state != State.IDLE) {
                    EvadeHCF.bad(s, "A tournament is already on.");
                    return;
                }
                build();
                state = State.SIGNUP;
                signed.clear();
                EvadeHCF.hcfCast(EvadeHCF.c("&d&m          &r &d&lFACTION TOURNAMENT &d&m          "));
                EvadeHCF.hcfCast(EvadeHCF.c(" &7Sign-ups are open. Leaders and captains: &f/tournament join"));
                EvadeHCF.hcfCast(EvadeHCF.c(" &7Same kit for everyone, nothing is lost, no deathbans. Winners get shards and F-Top points."));
            }
            case "start" -> {
                if (!staff) return;
                if (state != State.SIGNUP || signed.size() < 2) {
                    EvadeHCF.bad(s, "Open sign-ups first and get at least 2 teams.");
                    return;
                }
                state = State.RUNNING;
                round = new ArrayList<>(signed);
                Collections.shuffle(round);
                winners.clear();
                roundNo = 1;
                EvadeHCF.hcfCast(EvadeHCF.c("&d&lTournament &7starts now with &f" + round.size() + " teams&7."));
                Bukkit.getScheduler().runTaskLater(hcf, this::nextMatch, 60L);
            }
            case "stop" -> {
                if (!staff) return;
                for (UUID u : new ArrayList<>(fighting.keySet())) {
                    Player p = Bukkit.getPlayer(u);
                    if (p != null) restore(p);
                }
                fighting.clear();
                state = State.IDLE;
                EvadeHCF.hcfCast(EvadeHCF.c("&d&lTournament &7was stopped."));
            }
            default -> {
                if (state == State.IDLE) {
                    long n = secsUntil();
                    EvadeHCF.msg(s, n < 0 ? "No tournament right now. Staff start one with &f/tournament open&7."
                            : "Next faction tournament in &f" + EvadeHCF.time(n) + " &7(" + hcf.getConfig().getString("team-tournament.day", "FRIDAY").charAt(0)
                            + hcf.getConfig().getString("team-tournament.day", "FRIDAY").substring(1).toLowerCase(Locale.ROOT) + " " + hcf.getConfig().getString("team-tournament.time", "21:00")
                            + " ET). Sign-ups open in &f" + EvadeHCF.time(Math.max(0, n - 600)) + "&7, needs &f" + hcf.getConfig().getInt("team-tournament.min-teams", 4) + " teams&7.");
                    if (hcf.kitpvp != null && hcf.kitpvp.duels != null && hcf.kitpvp.duels.cup != null)
                        EvadeHCF.msg(s, "Practice Cup (1v1) in &f" + EvadeHCF.time(hcf.kitpvp.duels.cup.secsUntil()) + " &7(" + hcf.kitpvp.duels.cup.nextKitName() + "&7): &f/ptourney");
                }
                else if (state == State.SIGNUP) EvadeHCF.msg(s, "Sign-ups open: &f" + names(signed) + "&7. Leaders: &f/tournament join");
                else EvadeHCF.msg(s, "Round " + roundNo + ". Now fighting: &c" + name(a) + " &7vs &c" + name(b) + "&7. Still in: &f" + names(round) + (winners.isEmpty() ? "" : ", " + names(winners)));
                if (staff) EvadeHCF.msg(s, "Staff: /tournament open | start | stop");
            }
        }
    }

    private String name(String id) {
        Team t = id == null ? null : hcf.teams.get(id);
        return t == null ? "?" : t.name;
    }

    private String names(List<String> ids) {
        List<String> n = new ArrayList<>();
        for (String id : ids) n.add(name(id));
        return n.isEmpty() ? "none" : String.join(", ", n);
    }

    // ================================================================ matches

    private List<Player> lineup(String teamId) {
        List<Player> out = new ArrayList<>();
        Team t = hcf.teams.get(teamId);
        if (t == null) return out;
        for (UUID u : t.members.keySet()) {
            Player p = Bukkit.getPlayer(u);
            // a player mid-fight in the wilderness stays in that fight: the tournament is no escape from a combat tag
            if (p != null && !p.isDead() && !hcf.tagged(p) && out.size() < hcf.roster) out.add(p);
        }
        return out;
    }

    private void nextMatch() {
        if (state != State.RUNNING) return;
        round.removeIf(id -> !hcf.teams.containsKey(id));
        if (round.size() < 2) {
            winners.addAll(round); // a bye
            round.clear();
            if (winners.size() <= 1) {
                finish(winners.isEmpty() ? null : winners.get(0));
                return;
            }
            round = new ArrayList<>(winners);
            winners.clear();
            roundNo++;
            EvadeHCF.hcfCast(EvadeHCF.c("&d&lTournament &7Round &f" + roundNo + "&7: " + names(round)));
        }
        a = round.remove(0);
        b = round.remove(0);
        List<Player> la = lineup(a), lb = lineup(b);
        if (la.isEmpty() || lb.isEmpty()) {
            String w = la.isEmpty() && lb.isEmpty() ? null : la.isEmpty() ? b : a;
            EvadeHCF.hcfCast(EvadeHCF.c("&d&lTournament &c" + name(a) + " &7vs &c" + name(b) + "&7: no one online for " + (w == null ? "either team" : name(w.equals(a) ? b : a)) + ", forfeit."));
            if (w != null) winners.add(w);
            Bukkit.getScheduler().runTaskLater(hcf, this::nextMatch, 40L);
            return;
        }
        EvadeHCF.hcfCast(EvadeHCF.c("&d&lTournament &c" + name(a) + " &7(" + la.size() + ") &7vs &c" + name(b) + " &7(" + lb.size() + ") &7- fight in 5 seconds!"));
        for (Player p : la) enter(p, a, true);
        for (Player p : lb) enter(p, b, false);
        fightFrom = System.currentTimeMillis() + 5000;
        for (int i = 5; i >= 1; i--) {
            int n = i;
            Bukkit.getScheduler().runTaskLater(hcf, () -> {
                for (UUID u : fighting.keySet()) {
                    Player p = Bukkit.getPlayer(u);
                    if (p != null) {
                        p.showTitle(net.kyori.adventure.title.Title.title(EvadeHCF.c("&d&l" + n), EvadeHCF.c("&7Get ready!")));
                        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1f);
                    }
                }
            }, (5 - i) * 20L);
        }
        Bukkit.getScheduler().runTaskLater(hcf, () -> {
            for (UUID u : fighting.keySet()) {
                Player p = Bukkit.getPlayer(u);
                if (p != null) {
                    p.showTitle(net.kyori.adventure.title.Title.title(EvadeHCF.c("&c&lFIGHT"), EvadeHCF.c("")));
                    p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.5f, 1.4f);
                }
            }
        }, 100L);
    }

    private void enter(Player p, String team, boolean first) {
        saved.put(p.getUniqueId(), new Saved(p.getInventory().getStorageContents().clone(), p.getInventory().getArmorContents().clone(),
                p.getInventory().getItemInOffHand().clone(), p.getHealth(), p.getFoodLevel(), new ArrayList<>(p.getActivePotionEffects()), p.getLocation()));
        hcf.combat.remove(p.getUniqueId());
        p.getInventory().clear();
        for (PotionEffect fx : p.getActivePotionEffects()) p.removePotionEffect(fx.getType());
        kit(p);
        p.setHealth(p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue());
        p.setFoodLevel(20);
        p.setSaturation(20);
        p.setFireTicks(0);
        p.setGameMode(GameMode.SURVIVAL);
        fighting.put(p.getUniqueId(), team);
        p.teleport(side(first));
    }

    private static ItemStack ench(Material m, Object... e) {
        ItemStack it = new ItemStack(m);
        for (int i = 0; i < e.length; i += 2) it.addUnsafeEnchantment((Enchantment) e[i], (int) e[i + 1]);
        return it;
    }

    private static ItemStack pot(Material m, PotionType t) {
        ItemStack it = new ItemStack(m);
        PotionMeta pm = (PotionMeta) it.getItemMeta();
        pm.setBasePotionType(t);
        it.setItemMeta(pm);
        return it;
    }

    private void kit(Player p) {
        var inv = p.getInventory();
        inv.setHelmet(ench(Material.DIAMOND_HELMET, Enchantment.PROTECTION, 2, Enchantment.UNBREAKING, 3));
        inv.setChestplate(ench(Material.DIAMOND_CHESTPLATE, Enchantment.PROTECTION, 2, Enchantment.UNBREAKING, 3));
        inv.setLeggings(ench(Material.DIAMOND_LEGGINGS, Enchantment.PROTECTION, 2, Enchantment.UNBREAKING, 3));
        inv.setBoots(ench(Material.DIAMOND_BOOTS, Enchantment.PROTECTION, 2, Enchantment.FEATHER_FALLING, 4, Enchantment.UNBREAKING, 3));
        inv.setItem(0, ench(Material.DIAMOND_SWORD, Enchantment.SHARPNESS, 2, Enchantment.UNBREAKING, 3));
        inv.setItem(1, new ItemStack(Material.ENDER_PEARL, 8));
        inv.setItem(2, pot(Material.POTION, PotionType.STRONG_SWIFTNESS));
        inv.setItem(3, pot(Material.POTION, PotionType.LONG_FIRE_RESISTANCE));
        inv.setItem(8, new ItemStack(Material.COOKED_BEEF, 32));
        inv.setItem(17, pot(Material.POTION, PotionType.STRONG_SWIFTNESS));
        for (int i = 4; i < 36; i++) if (inv.getItem(i) == null) inv.setItem(i, pot(Material.SPLASH_POTION, PotionType.STRONG_HEALING));
    }

    private void restore(Player p) {
        Saved s = saved.remove(p.getUniqueId());
        fighting.remove(p.getUniqueId());
        hcf.combat.remove(p.getUniqueId());
        p.getInventory().clear();
        for (PotionEffect fx : p.getActivePotionEffects()) p.removePotionEffect(fx.getType());
        if (s != null) {
            p.getInventory().setStorageContents(s.inv());
            p.getInventory().setArmorContents(s.armor());
            p.getInventory().setItemInOffHand(s.off());
            p.setHealth(Math.min(s.health(), p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue()));
            p.setFoodLevel(s.food());
            p.addPotionEffects(s.fx());
        }
        p.setFireTicks(0);
        if (p.isOnline()) p.teleport(s != null && s.at() != null && hcf.inMap(s.at()) && !hcf.inWarzone(s.at()) ? s.at() : hcf.hcfSpawn());
    }

    private void out(Player p, String why) {
        String team = fighting.get(p.getUniqueId());
        if (team == null) return;
        restore(p);
        EvadeHCF.hcfCast(EvadeHCF.c("&d&lTournament &c" + p.getName() + " &7(" + name(team) + ") " + why + "."));
        if (fighting.containsValue(team)) return;
        String won = team.equals(a) ? b : a;
        for (UUID u : new ArrayList<>(fighting.keySet())) {
            Player o = Bukkit.getPlayer(u);
            if (o != null) restore(o);
            else fighting.remove(u);
        }
        winners.add(won);
        EvadeHCF.hcfCast(EvadeHCF.c("&d&lTournament &c" + name(won) + " &7beat &c" + name(team) + "&7!"));
        a = b = null;
        Bukkit.getScheduler().runTaskLater(hcf, this::nextMatch, 100L);
    }

    private void finish(String id) {
        state = State.IDLE;
        Team t = id == null ? null : hcf.teams.get(id);
        if (t == null) {
            EvadeHCF.hcfCast(EvadeHCF.c("&d&lTournament &7ended with no winner."));
            return;
        }
        EvadeHCF.hcfCast(EvadeHCF.c("&d&m          &r &d&lTOURNAMENT WON &d&m          "));
        EvadeHCF.hcfCast(EvadeHCF.c(" &c" + t.name + " &7are the champions!"));
        hcf.extras.points.merge(t.id, hcf.getConfig().getInt("points.tournament", 20), Integer::sum);
        for (Player m : Bukkit.getOnlinePlayers()) m.playSound(m.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.1f);
        for (Player m : Extras.took(hcf, t, null)) {
            hcf.shop.add(m, hcf.getConfig().getInt("shards.per-tournament", 40), "tournament");
            hcf.spawnExtras.giveKey(m, 1, 1, "tournament win");
            if (hcf.progress != null) hcf.progress.eventWin(m);
        }
        if (hcf.eventsMax != null) hcf.eventsMax.won("tournament", "Faction Tournament", t, null, null);
        hcf.save();
    }

    void shutdown() {
        for (UUID u : new ArrayList<>(fighting.keySet())) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) restore(p);
        }
    }

    // ================================================================ rules inside the arena

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onArenaHit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player v) || !inArena(v.getLocation())) return;
        Player at = EvadeHCF.attacker(e.getDamager());
        String tv = fighting.get(v.getUniqueId()), ta = at == null ? null : fighting.get(at.getUniqueId());
        boolean ok = tv != null && ta != null && !tv.equals(ta) && System.currentTimeMillis() >= fightFrom;
        e.setCancelled(!ok);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onArenaDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p) || !fighting.containsKey(p.getUniqueId())) return;
        if (System.currentTimeMillis() < fightFrom) {
            e.setCancelled(true);
            return;
        }
        if (e.getFinalDamage() >= p.getHealth()) {
            e.setCancelled(true);
            Player k = e instanceof EntityDamageByEntityEvent be ? EvadeHCF.attacker(be.getDamager()) : null;
            out(p, k != null ? "was knocked out by &c" + k.getName() : "was knocked out");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onArenaHunger(FoodLevelChangeEvent e) {
        if (fighting.containsKey(e.getEntity().getUniqueId()) && e.getFoodLevel() < 20) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onArenaDrop(PlayerDropItemEvent e) {
        if (fighting.containsKey(e.getPlayer().getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onArenaCommand(PlayerCommandPreprocessEvent e) {
        if (!fighting.containsKey(e.getPlayer().getUniqueId())) return;
        String m = e.getMessage().toLowerCase(Locale.ROOT);
        if (m.startsWith("/msg") || m.startsWith("/r ") || m.startsWith("/tell") || m.startsWith("/tournament")) return;
        e.setCancelled(true);
        EvadeHCF.bad(e.getPlayer(), "No commands during a tournament fight.");
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onArenaQuit(PlayerQuitEvent e) {
        if (fighting.containsKey(e.getPlayer().getUniqueId())) out(e.getPlayer(), "left the game");
    }

    @EventHandler
    public void onJoinInArena(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(hcf, () -> {
            if (p.isOnline() && inArena(p.getLocation()) && !fighting.containsKey(p.getUniqueId())) p.teleport(hcf.hcfSpawn());
        }, 5L);
    }
}
