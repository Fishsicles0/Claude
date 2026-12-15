package com.evaderaid.hcf;

import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.time.ZonedDateTime;
import java.util.*;

/**
 * Three more HCF events from the gap list (Dec 14 plan, H17, H20, H23). Each one is started by staff with
 * /events start killconfirmed|egghunt|boss, and can run on its own schedule once more-events.<id>.times is set
 * (empty by default: John picks the times). They go through the same event gate as Stairway and the Core
 * (players online, gap from other events, no KOTH/Conquest/Citadel at the same time).
 *
 * - Kill Confirmed (H20): for 20 minutes every player kill on the map drops a dog tag. Pick up an enemy's tag to
 *   confirm the kill for your team; pick up a teammate's to deny it. Most confirmed tags wins (team points + Rare keys).
 * - Egg Hunt (H23): 30 glowing eggs hidden round the warzone for 10 minutes. Right-click one to collect it. Most eggs
 *   wins a Rare key; every egg is worth a few shards.
 * - Warzone Boss (H17): a Ravager boss with Vindicator guards somewhere in the warzone. The team that deals the most
 *   damage gets team points, the last hit a Rare key, the most guard kills shards. It leaves after 15 minutes.
 * Rewards are our own currencies only (points, shards, keys). Kills between recent teammates, AFK players and
 * same-connection alts never pay.
 */
final class MoreEvents implements Listener {
    private final EvadeHCF hcf;
    private final NamespacedKey tagKey, eggKey, bossKey;
    private final Random rnd = new Random();
    private final Map<String, String> lastSlot = new HashMap<>();

    MoreEvents(EvadeHCF hcf) {
        this.hcf = hcf;
        tagKey = new NamespacedKey(hcf, "kc_tag");
        eggKey = new NamespacedKey(hcf, "egg_hunt");
        bossKey = new NamespacedKey(hcf, "warzone_boss");
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 20L, 20L);
        // an egg, tag or boss left over from a crash or a restart mid-event
        Bukkit.getScheduler().runTaskLater(hcf, this::sweep, 200L);
    }

    static final List<String> IDS = List.of("killconfirmed", "egghunt", "boss");

    private static String title(String id) {
        return switch (id) {
            case "killconfirmed" -> "&4&lKill Confirmed";
            case "egghunt" -> "&d&lEgg Hunt";
            default -> "&5&lWarzone Boss";
        };
    }

    private int cfg(String path, int def) {
        return hcf.getConfig().getInt("more-events." + path, def);
    }

    boolean running() {
        return kcEnd > 0 || eggEnd > 0 || boss != null;
    }

    // ================================================================ commands and schedule

    boolean handles(String[] a) {
        return a.length >= 2 && (a[0].equalsIgnoreCase("start") || a[0].equalsIgnoreCase("stop")) && IDS.contains(a[1].toLowerCase(Locale.ROOT));
    }

    void command(CommandSender s, String[] a) {
        if (!EvadeHCF.staff(s)) {
            EvadeHCF.bad(s, "Staff start events. /schedule shows when the next one is.");
            return;
        }
        String id = a[1].toLowerCase(Locale.ROOT);
        if (a[0].equalsIgnoreCase("stop")) {
            switch (id) {
                case "killconfirmed" -> endKc(false);
                case "egghunt" -> endEgg(false);
                default -> endBoss(false, null);
            }
            EvadeHCF.msg(s, "Stopped " + id + ".");
            return;
        }
        if (hcf.world() == null) {
            EvadeHCF.bad(s, "The HCF map isn't loaded.");
            return;
        }
        if (running()) {
            EvadeHCF.bad(s, "One of these events is already running.");
            return;
        }
        String why = switch (id) {
            case "killconfirmed" -> startKc();
            case "egghunt" -> startEgg();
            default -> startBoss();
        };
        if (why == null) EvadeHCF.msg(s, "Started " + id + ".");
        else EvadeHCF.bad(s, why);
    }

    /** more-events.<id>.times: ["HH:MM"] in ET, and .days: [WEDNESDAY...] (empty = every day). Both empty by default. */
    private void tick() {
        kcTick();
        eggTick();
        bossTick();
        if (hcf.sotw() || hcf.world() == null) return;
        ZonedDateTime now = ZonedDateTime.now(hcf.extras.zone);
        String hm = String.format("%02d:%02d", now.getHour(), now.getMinute());
        for (String id : IDS) {
            List<String> times = hcf.getConfig().getStringList("more-events." + id + ".times");
            List<String> days = hcf.getConfig().getStringList("more-events." + id + ".days");
            if (times.isEmpty()) continue;
            if (!days.isEmpty() && days.stream().noneMatch(d -> d.equalsIgnoreCase(now.getDayOfWeek().name()))) continue;
            hcf.preWarn(title(id), t -> times.contains(EvadeHCF.hm(t)) && (days.isEmpty() || days.stream().anyMatch(d -> d.equalsIgnoreCase(t.getDayOfWeek().name()))));
            String slot = now.toLocalDate() + " " + hm;
            if (!times.contains(hm) || slot.equals(lastSlot.get(id))) continue;
            lastSlot.put(id, slot);
            if (running() || !hcf.autoEventOk()) {
                if (!Bukkit.getOnlinePlayers().isEmpty()) Bukkit.broadcast(EvadeHCF.c(title(id) + " &7skipped: " + (running() ? "another event is running" : hcf.autoEventWhyNot()) + "."));
                continue;
            }
            hcf.autoEventStarted();
            String why = switch (id) {
                case "killconfirmed" -> startKc();
                case "egghunt" -> startEgg();
                default -> startBoss();
            };
            if (why != null) hcf.getLogger().warning(id + " didn't start: " + why);
        }
    }

    /** For /schedule: {name, seconds until next (-1 = staff only), live} for each event that is live or has daily times. */
    List<Object[]> rows() {
        List<Object[]> out = new ArrayList<>();
        for (String id : IDS) {
            boolean live = switch (id) {
                case "killconfirmed" -> kcEnd > 0;
                case "egghunt" -> eggEnd > 0;
                default -> boss != null;
            };
            List<String> times = hcf.getConfig().getStringList("more-events." + id + ".times");
            boolean daily = !times.isEmpty() && hcf.getConfig().getStringList("more-events." + id + ".days").isEmpty();
            if (live || daily) out.add(new Object[]{title(id), daily ? EventsPlus.secsUntil(times, hcf.extras.zone) : -1L, live});
        }
        return out;
    }

    /** For /schedule: one line per event that has times set. */
    List<String> scheduleLines() {
        List<String> out = new ArrayList<>();
        for (String id : IDS) {
            List<String> times = hcf.getConfig().getStringList("more-events." + id + ".times");
            if (times.isEmpty()) continue;
            List<String> days = hcf.getConfig().getStringList("more-events." + id + ".days");
            out.add(title(id) + " &7" + String.join(", ", times) + " ET" + (days.isEmpty() ? " daily" : " on " + String.join(", ", days.stream().map(d -> d.charAt(0) + d.substring(1, 3).toLowerCase(Locale.ROOT)).toList())));
        }
        return out;
    }

    /** Can these two pay each other anything? Not as recent teammates, and not from the same connection. */
    private boolean fair(Player a, Player b) {
        if (a == null || b == null || a == b) return false;
        if (hcf.recentMates(a.getUniqueId(), b.getUniqueId())) return false;
        if (!hcf.getConfig().getBoolean("more-events.same-ip-counts", false) && a.getAddress() != null && b.getAddress() != null
                && a.getAddress().getAddress().equals(b.getAddress().getAddress())) return false;
        return true;
    }

    private static String side(EvadeHCF hcf, Player p) {
        Team t = hcf.team(p);
        return t != null ? t.id : "p:" + p.getUniqueId();
    }

    private String sideName(String side) {
        if (side.startsWith("p:")) {
            String n = Bukkit.getOfflinePlayer(UUID.fromString(side.substring(2))).getName();
            return n == null ? "?" : n;
        }
        Team t = hcf.teams.get(side);
        return t == null ? "?" : t.name;
    }

    /** Pays the winning side: team points (teams only), a key for each member who took part (not AFK, one per IP). */
    private void pay(String id, String side, int points, int keyTier, int keys, Location at) {
        Team t = side.startsWith("p:") ? null : hcf.teams.get(side);
        List<Player> got = new ArrayList<>();
        if (t != null) {
            hcf.extras.points.merge(t.id, points, Integer::sum);
            got.addAll(Extras.took(hcf, t, at));
        } else {
            Player p = Bukkit.getPlayer(UUID.fromString(side.substring(2)));
            if (p != null) got.add(p);
        }
        for (Player m : got) {
            if (keys > 0) hcf.spawnExtras.giveKey(m, keyTier, keys, strip(title(id)) + " win");
            if (hcf.progress != null) hcf.progress.eventWin(m);
        }
        if (hcf.eventsMax != null) hcf.eventsMax.won(id, strip(title(id)), t, t != null || got.isEmpty() ? null : got.get(0), at);
        hcf.save();
    }

    private static String legacy(String s) {
        return s.replace('&', '\u00a7');
    }

    private static String strip(String s) {
        return s.replaceAll("&[0-9a-fk-or]", "");
    }

    // ================================================================ Kill Confirmed

    private long kcEnd;
    private final Map<String, Integer> confirmed = new HashMap<>();
    private BossBar kcBar;

    private String startKc() {
        int mins = cfg("killconfirmed.minutes", 20);
        kcEnd = System.currentTimeMillis() + mins * 60_000L;
        confirmed.clear();
        kcBar = Bukkit.createBossBar(legacy("&4&lKill Confirmed &7- pick up enemy dog tags"), BarColor.RED, BarStyle.SEGMENTED_10);
        Bukkit.broadcast(EvadeHCF.c("&4&m        &r &4&lKILL CONFIRMED &4&m        "));
        Bukkit.broadcast(EvadeHCF.c(" &7For &f" + mins + " minutes&7, every kill on the map drops a &fdog tag&7."));
        Bukkit.broadcast(EvadeHCF.c(" &7Pick up an enemy's tag to &aconfirm &7it for your team, a teammate's to &cdeny &7it."));
        Bukkit.broadcast(EvadeHCF.c(" &7Most confirmed tags wins &f" + cfg("killconfirmed.points", 15) + " team points &7and &fRare keys&7."));
        EvadeHCF.discord(":label: Kill Confirmed has started on the HCF map: " + mins + " minutes, every kill drops a dog tag.");
        return null;
    }

    private void kcTick() {
        if (kcEnd == 0) return;
        long left = kcEnd - System.currentTimeMillis();
        if (left <= 0) {
            endKc(true);
            return;
        }
        if (kcBar != null) {
            kcBar.setProgress(Math.max(0, Math.min(1, left / (cfg("killconfirmed.minutes", 20) * 60_000.0))));
            String lead = leader(confirmed);
            kcBar.setTitle(legacy("&4&lKill Confirmed &f" + EvadeHCF.time(left / 1000) + (lead == null ? "" : " &8| &7lead: &f" + sideName(lead) + " &7(" + confirmed.get(lead) + ")")));
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (hcf.inMap(p.getLocation())) kcBar.addPlayer(p);
                else kcBar.removePlayer(p);
            }
        }
    }

    private static String leader(Map<String, Integer> m) {
        String best = null;
        int bv = 0;
        for (var e : m.entrySet())
            if (e.getValue() > bv) {
                bv = e.getValue();
                best = e.getKey();
            }
        return best;
    }

    private void endKc(boolean pay) {
        if (kcEnd == 0) return;
        kcEnd = 0;
        if (kcBar != null) kcBar.removeAll();
        kcBar = null;
        // tags still on the ground vanish
        World w = hcf.world();
        if (w != null) for (Item it : w.getEntitiesByClass(Item.class)) if (isTag(it.getItemStack())) it.remove();
        String win = leader(confirmed);
        if (!pay || win == null) {
            Bukkit.broadcast(EvadeHCF.c("&4&lKill Confirmed &7is over. " + (win == null ? "Nobody confirmed a tag." : "")));
            confirmed.clear();
            return;
        }
        Bukkit.broadcast(EvadeHCF.c("&4&lKill Confirmed &7won by &c" + sideName(win) + " &7with &f" + confirmed.get(win) + " &7confirmed tags!"));
        EvadeHCF.titleAll("&4&lKILL CONFIRMED", "&c" + sideName(win) + " &7wins");
        pay("killconfirmed", win, cfg("killconfirmed.points", 15), 1, 1, null);
        confirmed.clear();
    }

    private boolean isTag(ItemStack it) {
        return it != null && it.hasItemMeta() && it.getItemMeta().getPersistentDataContainer().has(tagKey, PersistentDataType.STRING);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onKcDeath(PlayerDeathEvent e) {
        if (kcEnd == 0) return;
        Player v = e.getEntity(), k = v.getKiller();
        if (!hcf.inMap(v.getLocation()) || !fair(k, v)) return;
        ItemStack tag = new ItemStack(Material.NAME_TAG);
        var meta = tag.getItemMeta();
        meta.displayName(EvadeHCF.c("&c" + v.getName() + "'s dog tag").decoration(TextDecoration.ITALIC, false));
        meta.getPersistentDataContainer().set(tagKey, PersistentDataType.STRING, v.getUniqueId() + "|" + k.getUniqueId() + "|" + side(hcf, v));
        tag.setItemMeta(meta);
        Item drop = v.getWorld().dropItem(v.getLocation().add(0, 0.3, 0), tag);
        drop.setVelocity(new org.bukkit.util.Vector(0, 0.15, 0)); // straight up, so it lands where they died
        drop.setGlowing(true);
        drop.setCustomNameVisible(true);
        drop.customName(EvadeHCF.c("&c" + v.getName() + "'s tag"));
        drop.setUnlimitedLifetime(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onKcPickup(EntityPickupItemEvent e) {
        ItemStack it = e.getItem().getItemStack();
        if (!isTag(it)) return;
        e.setCancelled(true);
        if (!(e.getEntity() instanceof Player p)) return;
        if (kcEnd == 0) {
            e.getItem().remove();
            return;
        }
        String[] d = it.getItemMeta().getPersistentDataContainer().get(tagKey, PersistentDataType.STRING).split("\\|");
        UUID victim = UUID.fromString(d[0]);
        String victimSide = d[2];
        e.getItem().remove();
        String mine = side(hcf, p);
        String vn = Bukkit.getOfflinePlayer(victim).getName();
        if (mine.equals(victimSide) || p.getUniqueId().equals(victim)) {
            EvadeHCF.msg(p, "&cDenied &7" + vn + "'s tag. Nobody scores it.");
            p.playSound(p.getLocation(), Sound.BLOCK_CHAIN_BREAK, 1f, 1f);
            return;
        }
        // an alt or an ex-teammate picking it up doesn't score (the kill itself was already checked)
        Player vp = Bukkit.getPlayer(victim);
        if (vp != null && !fair(p, vp)) {
            EvadeHCF.msg(p, "&7That tag can't score for you.");
            return;
        }
        int n = confirmed.merge(mine, 1, Integer::sum);
        EvadeHCF.msg(p, "&aConfirmed &7" + vn + "'s tag. &f" + sideName(mine) + " &7has &f" + n + "&7.");
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.4f);
    }

    // ================================================================ Egg Hunt

    private long eggEnd;
    private final Map<String, Integer> eggs = new HashMap<>(); // side -> eggs
    private final Map<UUID, Integer> eggFinder = new HashMap<>();
    private final Set<UUID> eggIds = new HashSet<>();

    private String startEgg() {
        World w = hcf.world();
        int n = cfg("egghunt.eggs", 30), mins = cfg("egghunt.minutes", 10);
        int lo = hcf.getConfig().getInt("spawn-radius", 102) + 10, hi = Math.max(lo + 20, hcf.warzoneRadius - 10);
        eggIds.clear();
        eggEnd = System.currentTimeMillis() + mins * 60_000L; // set first: spawning loads chunks, and the cleaner skips eggs while a hunt runs
        for (int tries = 0; tries < n * 20 && eggIds.size() < n; tries++) {
            double a = rnd.nextDouble() * Math.PI * 2, d = lo + rnd.nextDouble() * (hi - lo);
            int x = (int) (Math.cos(a) * d), z = (int) (Math.sin(a) * d);
            if (hcf.claimAt(new Location(w, x, 64, z)) != null) continue;
            Block top = w.getHighestBlockAt(x, z);
            if (top.isLiquid() || top.getType() == Material.BARRIER || top.getY() < w.getMinHeight() + 2) continue;
            Location at = top.getLocation().add(0.5, 1, 0.5);
            ArmorStand st = w.spawn(at, ArmorStand.class, s -> {
                s.setInvisible(true);
                s.setSmall(true);
                s.setGravity(false);
                s.setInvulnerable(true);
                s.setPersistent(true); // saved with its chunk, so an egg nobody is near doesn't vanish
                s.setGlowing(true);
                s.addScoreboardTag("evade_egg");
                s.getEquipment().setHelmet(new ItemStack(Material.TURTLE_EGG));
                s.getPersistentDataContainer().set(eggKey, PersistentDataType.BYTE, (byte) 1);
            });
            eggIds.add(st.getUniqueId());
        }
        if (eggIds.isEmpty()) {
            eggEnd = 0;
            return "No room for eggs in the warzone.";
        }
        eggs.clear();
        eggFinder.clear();
        Entity first = Bukkit.getEntity(eggIds.iterator().next());
        if (first != null) hcf.getLogger().info("Egg Hunt: " + eggIds.size() + " eggs placed, one at " + first.getLocation().getBlockX() + " " + first.getLocation().getBlockY() + " " + first.getLocation().getBlockZ() + ".");
        Bukkit.broadcast(EvadeHCF.c("&d&m        &r &d&lEGG HUNT &d&m        "));
        Bukkit.broadcast(EvadeHCF.c(" &f" + eggIds.size() + " &7glowing eggs are hidden round the &cwarzone &7for &f" + mins + " minutes&7."));
        Bukkit.broadcast(EvadeHCF.c(" &7Right-click one to collect it (&f+" + cfg("egghunt.shards-per-egg", 3) + " shards&7). Most eggs wins a &fRare key&7. PvP is on."));
        EvadeHCF.discord(":egg: An Egg Hunt has started in the HCF warzone: " + eggIds.size() + " eggs, " + mins + " minutes.");
        return null;
    }

    private void eggTick() {
        if (eggEnd == 0) return;
        if (System.currentTimeMillis() >= eggEnd || eggIds.isEmpty()) {
            endEgg(true);
            return;
        }
        long left = (eggEnd - System.currentTimeMillis()) / 1000;
        for (UUID id : eggIds) {
            Entity s = Bukkit.getEntity(id); // null while its chunk is unloaded
            if (s != null) s.getWorld().spawnParticle(Particle.END_ROD, s.getLocation().add(0, 0.9, 0), 2, 0.1, 0.3, 0.1, 0.01);
        }
        if (left == 120 || left == 60 || left == 30)
            Bukkit.broadcast(EvadeHCF.c("&d&lEgg Hunt &f" + eggIds.size() + " &7eggs left, &f" + left + "s &7to go."));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onEggClick(org.bukkit.event.player.PlayerInteractEntityEvent e) {
        // the base event: clients send a plain interact and/or an interact-at for armour stands; both land here
        if (!(e.getRightClicked() instanceof ArmorStand st) || !st.getPersistentDataContainer().has(eggKey, PersistentDataType.BYTE)) return;
        e.setCancelled(true);
        if (e.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        if (eggEnd == 0) {
            st.remove();
            return;
        }
        if (hcf.hasPvpTimer(p) || p.getGameMode() == GameMode.SPECTATOR || p.getGameMode() == GameMode.CREATIVE) {
            EvadeHCF.bad(p, "Turn your PvP timer off first (&f/pvp enable&c): the hunt is a PvP event.");
            return;
        }
        if (!eggIds.remove(st.getUniqueId())) {
            st.remove();
            return;
        }
        st.remove();
        String side = side(hcf, p);
        int n = eggs.merge(side, 1, Integer::sum);
        eggFinder.merge(p.getUniqueId(), 1, Integer::sum);
        hcf.shop.add(p, cfg("egghunt.shards-per-egg", 3), "Egg Hunt");
        p.playSound(p.getLocation(), Sound.ENTITY_CHICKEN_EGG, 1f, 1.2f);
        EvadeHCF.msg(p, "&dEgg found! &f" + sideName(side) + " &7has &f" + n + "&7. &f" + eggIds.size() + " &7left.");
    }

    @EventHandler(ignoreCancelled = true)
    public void onEggHit(EntityDamageByEntityEvent e) {
        if (e.getEntity() instanceof ArmorStand st && st.getPersistentDataContainer().has(eggKey, PersistentDataType.BYTE)) e.setCancelled(true);
    }

    private void endEgg(boolean pay) {
        if (eggEnd == 0) return;
        eggEnd = 0;
        for (UUID id : eggIds) {
            Entity s = Bukkit.getEntity(id);
            if (s != null) s.remove(); // unloaded ones go when their chunk loads (onEntitiesLoad)
        }
        eggIds.clear();
        String win = leader(eggs);
        if (!pay || win == null) {
            Bukkit.broadcast(EvadeHCF.c("&d&lEgg Hunt &7is over." + (win == null ? " Nobody found an egg." : "")));
            return;
        }
        Bukkit.broadcast(EvadeHCF.c("&d&lEgg Hunt &7won by &d" + sideName(win) + " &7with &f" + eggs.get(win) + " &7eggs!"));
        pay("egghunt", win, cfg("egghunt.points", 5), 1, 1, null);
    }

    // ================================================================ Warzone Boss

    private Ravager boss;
    private BossBar bossBar;
    private long bossEnd;
    private final Map<String, Double> bossDamage = new HashMap<>(); // side -> damage
    private final Map<UUID, Integer> guardKills = new HashMap<>();
    private final List<Vindicator> guards = new ArrayList<>();
    private Location bossHome;
    private long nextGuards;
    private boolean bossSpawning;

    private String startBoss() {
        World w = hcf.world();
        int lo = hcf.getConfig().getInt("spawn-radius", 102) + 25, hi = Math.max(lo + 20, hcf.warzoneRadius - 25);
        Location at = null;
        for (int tries = 0; tries < 80 && at == null; tries++) {
            double a = rnd.nextDouble() * Math.PI * 2, d = lo + rnd.nextDouble() * (hi - lo);
            int x = (int) (Math.cos(a) * d), z = (int) (Math.sin(a) * d);
            if (Math.abs(x) < 12 || Math.abs(z) < 12 || hcf.claimAt(new Location(w, x, 64, z)) != null) continue; // off the roads
            Block top = w.getHighestBlockAt(x, z);
            if (top.isLiquid() || top.getType() == Material.BARRIER) continue;
            at = top.getLocation().add(0.5, 1, 0.5);
        }
        if (at == null) return "No open ground in the warzone for the boss.";
        bossHome = at;
        at.getChunk().addPluginChunkTicket(hcf); // keep the boss ticking even with nobody near
        double hp = cfg("boss.health", 600);
        bossSpawning = true;
        boss = w.spawn(at, Ravager.class, r -> {
            r.customName(EvadeHCF.c("&5&lWarzone Boss"));
            r.setCustomNameVisible(true);
            r.setPersistent(true);
            r.setRemoveWhenFarAway(false);
            r.addScoreboardTag("evade_boss");
            var mh = r.getAttribute(Attribute.MAX_HEALTH);
            if (mh != null) mh.setBaseValue(hp);
            r.setHealth(hp);
            r.getPersistentDataContainer().set(bossKey, PersistentDataType.BYTE, (byte) 1);
        });
        bossSpawning = false;
        bossEnd = System.currentTimeMillis() + cfg("boss.minutes", 15) * 60_000L;
        bossDamage.clear();
        guardKills.clear();
        guards.clear();
        nextGuards = 0;
        bossBar = Bukkit.createBossBar(legacy("&5&lWarzone Boss"), BarColor.PURPLE, BarStyle.SEGMENTED_20);
        int x = at.getBlockX(), z = at.getBlockZ();
        Bukkit.broadcast(EvadeHCF.c("&5&m        &r &5&lWARZONE BOSS &5&m        "));
        Bukkit.broadcast(EvadeHCF.c(" &7A boss with &f" + (int) hp + " HP &7and guards is at &f" + x + ", " + z + "&7 in the warzone."));
        Bukkit.broadcast(EvadeHCF.c(" &7Most damage: &f" + cfg("boss.points", 20) + " team points&7. Last hit: &fRare key&7. Most guard kills: &f" + cfg("boss.guard-shards", 25) + " shards&7."));
        EvadeHCF.discord(":japanese_ogre: A Warzone Boss has spawned on the HCF map at " + x + ", " + z + ".");
        return null;
    }

    private boolean isBossMob(Entity e) {
        return e.getPersistentDataContainer().has(bossKey, PersistentDataType.BYTE);
    }

    private void bossTick() {
        if (boss == null) return;
        if (!boss.isValid()) {
            if (!boss.isDead()) endBoss(false, null); // unloaded or removed
            return;
        }
        long now = System.currentTimeMillis();
        if (now >= bossEnd) {
            Bukkit.broadcast(EvadeHCF.c("&5&lWarzone Boss &7got away. Nobody finished it in time."));
            endBoss(false, null);
            return;
        }
        // leash: a boss dragged out of the warzone (or into spawn) goes home
        if (!hcf.inWarzone(boss.getLocation()) || hcf.inSafezone(boss.getLocation()) || boss.getLocation().distanceSquared(bossHome) > 60 * 60) {
            boss.teleport(bossHome);
            boss.setTarget(null);
        }
        guards.removeIf(g -> !g.isValid());
        if (now >= nextGuards && guards.size() < cfg("boss.guards", 4)) {
            nextGuards = now + cfg("boss.guard-respawn-seconds", 30) * 1000L;
            while (guards.size() < cfg("boss.guards", 4)) {
                Location g = boss.getLocation().add(rnd.nextInt(9) - 4, 0, rnd.nextInt(9) - 4);
                g.setY(g.getWorld().getHighestBlockYAt(g) + 1);
                guards.add(g.getWorld().spawn(g, Vindicator.class, v -> {
                    v.customName(EvadeHCF.c("&5Boss Guard"));
                    v.setPersistent(true);
                    v.setRemoveWhenFarAway(false);
                    v.addScoreboardTag("evade_boss");
                    v.setCanJoinRaid(false);
                    v.setPatrolLeader(false);
                    v.getEquipment().setItemInMainHand(new ItemStack(Material.IRON_AXE));
                    v.getEquipment().setItemInMainHandDropChance(0f);
                    v.getPersistentDataContainer().set(bossKey, PersistentDataType.BYTE, (byte) 2);
                }));
            }
        }
        var mh = boss.getAttribute(Attribute.MAX_HEALTH);
        double max = mh == null ? 600 : mh.getValue();
        bossBar.setProgress(Math.max(0, Math.min(1, boss.getHealth() / max)));
        String lead = leaderD();
        bossBar.setTitle(legacy("&5&lWarzone Boss &f" + (int) boss.getHealth() + " HP &8| &f" + EvadeHCF.time((bossEnd - now) / 1000) + (lead == null ? "" : " &8| &7top: &f" + sideName(lead))));
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getWorld() == boss.getWorld() && p.getLocation().distanceSquared(boss.getLocation()) < 150 * 150) bossBar.addPlayer(p);
            else bossBar.removePlayer(p);
        }
    }

    private String leaderD() {
        String best = null;
        double bv = 0;
        for (var e : bossDamage.entrySet())
            if (e.getValue() > bv) {
                bv = e.getValue();
                best = e.getKey();
            }
        return best;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBossHit(EntityDamageByEntityEvent e) {
        if (boss == null || e.getEntity() != boss) return;
        Player a = EvadeHCF.attacker(e.getDamager());
        if (a == null || hcf.shop.afk(a)) return;
        bossDamage.merge(side(hcf, a), Math.min(e.getFinalDamage(), boss.getHealth()), Double::sum);
    }

    /** Guards and the boss only go after players: never each other, never at spawn. */
    @EventHandler(ignoreCancelled = true)
    public void onBossTarget(EntityTargetEvent e) {
        if (!isBossMob(e.getEntity())) return;
        if (e.getTarget() != null && (isBossMob(e.getTarget()) || !(e.getTarget() instanceof Player) || hcf.inSafezone(e.getTarget().getLocation()))) e.setCancelled(true);
    }

    @EventHandler
    public void onBossDeath(EntityDeathEvent e) {
        if (!isBossMob(e.getEntity())) return;
        e.getDrops().clear();
        e.setDroppedExp(e.getEntity() == boss ? 200 : 10);
        Player k = e.getEntity().getKiller();
        if (e.getEntity() != boss) {
            if (k != null) guardKills.merge(k.getUniqueId(), 1, Integer::sum);
            return;
        }
        endBoss(true, k);
    }

    private void endBoss(boolean killed, Player lastHit) {
        if (boss == null) return;
        Location at = boss.getLocation();
        if (boss.isValid()) boss.remove();
        boss = null;
        if (bossHome != null) bossHome.getChunk().removePluginChunkTicket(hcf);
        for (Vindicator g : guards) g.remove();
        guards.clear();
        if (bossBar != null) bossBar.removeAll();
        bossBar = null;
        if (!killed) return;
        String top = leaderD();
        Bukkit.broadcast(EvadeHCF.c("&5&lWarzone Boss &7is dead!" + (lastHit == null ? "" : " Last hit: &f" + lastHit.getName() + "&7.")));
        if (top != null) {
            Bukkit.broadcast(EvadeHCF.c(" &7Most damage: &d" + sideName(top) + " &7(" + Math.round(bossDamage.get(top)) + ")."));
            pay("boss", top, cfg("boss.points", 20), 0, 0, null);
        }
        if (lastHit != null && !hcf.shop.afk(lastHit)) hcf.spawnExtras.giveKey(lastHit, 1, 1, "Warzone Boss last hit");
        UUID gk = null;
        int gv = 0;
        for (var en : guardKills.entrySet())
            if (en.getValue() > gv) {
                gv = en.getValue();
                gk = en.getKey();
            }
        Player gp = gk == null ? null : Bukkit.getPlayer(gk);
        if (gp != null) {
            hcf.shop.add(gp, cfg("boss.guard-shards", 25), "most Boss Guard kills");
            Bukkit.broadcast(EvadeHCF.c(" &7Most guard kills: &f" + gp.getName() + " &7(" + gv + ")."));
        }
        at.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, at, 2);
        at.getWorld().playSound(at, Sound.ENTITY_RAVAGER_DEATH, 2f, 0.7f);
    }

    // ================================================================ cleanup

    @EventHandler
    public void onEntitiesLoad(org.bukkit.event.world.EntitiesLoadEvent e) {
        if (!hcf.inMap(e.getChunk().getBlock(0, 64, 0).getLocation())) return;
        int n = clean(e.getEntities());
        if (n > 0) hcf.getLogger().info("More events: removed " + n + " leftover eggs, tags or boss mobs in a loaded chunk.");
    }

    private void sweep() {
        World w = hcf.world();
        if (w == null) return;
        int n = clean(w.getEntities());
        if (n > 0) hcf.getLogger().info("More events: removed " + n + " leftover eggs, tags or boss mobs.");
    }

    private int clean(List<Entity> list) {
        int n = 0;
        for (Entity e : list) {
            // only while that event is off: a stand or mob being spawned right now loads its chunk before we know its id
            if (e instanceof ArmorStand st && eggEnd == 0 && st.getPersistentDataContainer().has(eggKey, PersistentDataType.BYTE)) {
                e.remove();
                n++;
            } else if (isBossMob(e) && boss == null && !bossSpawning) {
                e.remove();
                n++;
            } else if (e instanceof Item it && isTag(it.getItemStack()) && kcEnd == 0) {
                e.remove();
                n++;
            }
        }
        return n;
    }

    void shutdown() {
        endKc(false);
        endEgg(false);
        endBoss(false, null);
    }
}
