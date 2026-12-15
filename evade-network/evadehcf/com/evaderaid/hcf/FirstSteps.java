package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerJoinEvent;

import java.io.File;
import java.util.*;

/**
 * H99: "First Steps", a short HCF quest line for new players: join or make a team, claim land, brew a potion,
 * kill a blaze, stand on a KOTH while it's being capped, and focus an enemy. Each step pays a few shards; all six
 * earn the cosmetic [Trailblazer] tag. Progress shows with /firststeps; nothing here sells or gives gear.
 */
final class FirstSteps implements Listener {
    enum Step {
        TEAM("Join or create a team", "/f create <name> or accept an invite"),
        CLAIM("Your team claims land", "/f claim with a claiming wand"),
        BREW("Brew a potion", "take a finished potion out of a brewing stand"),
        BLAZE("Kill a blaze", "Nether fortresses and blaze spawners"),
        KOTH("Stand on a KOTH while it runs", "/koth shows the next one"),
        FOCUS("Focus an enemy", "/f focus <player> marks them for your team");

        final String title, hint;

        Step(String title, String hint) {
            this.title = title;
            this.hint = hint;
        }
    }

    private final EvadeHCF hcf;
    private final File file;
    private final YamlConfiguration y;
    private final Set<UUID> tagged = java.util.concurrent.ConcurrentHashMap.newKeySet(); // read on the chat thread

    FirstSteps(EvadeHCF hcf) {
        this.hcf = hcf;
        file = new File(hcf.getDataFolder(), "firststeps.yml");
        y = YamlConfiguration.loadConfiguration(file);
        for (String k : y.getKeys(false)) if (y.getBoolean(k + ".finished")) try {
            tagged.add(UUID.fromString(k));
        } catch (IllegalArgumentException ignored) {
        }
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 100L, 100L);
    }

    private void save() {
        try {
            y.save(file);
        } catch (Exception e) {
            hcf.getLogger().warning("firststeps.yml: " + e);
        }
    }

    private Set<String> done(UUID u) {
        return new HashSet<>(y.getStringList(u + ".done"));
    }

    boolean finished(UUID u) {
        return y.getBoolean(u + ".finished");
    }

    /** Marks a step done and pays for it; finishing all six gives the tag. */
    void complete(Player p, Step s) {
        UUID u = p.getUniqueId();
        if (finished(u)) return;
        Set<String> d = done(u);
        if (!d.add(s.name())) return;
        y.set(u + ".done", new ArrayList<>(d));
        String ipPath = "ip." + Collector.ipKey(p), owner = y.getString(ipPath);
        if (owner == null) y.set(ipPath, owner = u.toString());
        boolean paid = owner.equals(u.toString()); // shards go to the first account per connection; alts still get the tag
        int pay = hcf.getConfig().getInt("first-steps.shards-per-step", 10);
        if (paid) hcf.shop.add(p, pay, "First Steps");
        else if (d.size() == 1) EvadeHCF.msg(p, "&7First Steps shards go to one account per connection. You can still earn the tag.");
        EvadeHCF.msg(p, "&a&lFIRST STEPS &8» &f" + s.title + " &a✔ &8(" + d.size() + "/" + Step.values().length + ")");
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.5f, 1.6f);
        if (d.size() >= Step.values().length) {
            y.set(u + ".finished", true);
            tagged.add(u);
            int bonus = hcf.getConfig().getInt("first-steps.finish-bonus", 25);
            if (paid) hcf.shop.add(p, bonus, "First Steps done");
            EvadeHCF.msg(p, "&6&lFIRST STEPS COMPLETE! &7You earned the &a[Trailblazer] &7chat tag" + (paid ? " and &b" + bonus + " shards" : "") + "&7.");
            Bukkit.broadcast(EvadeHCF.c("&a" + p.getName() + " &7finished their &aFirst Steps&7 on HCF."));
        }
        save();
    }

    void show(Player p) {
        UUID u = p.getUniqueId();
        Set<String> d = done(u);
        p.sendMessage(EvadeHCF.c("&8&m        &r &a&lFIRST STEPS &7" + d.size() + "/" + Step.values().length + " &8&m        "));
        for (Step s : Step.values()) {
            boolean ok = d.contains(s.name()) || finished(u);
            p.sendMessage(EvadeHCF.c(" " + (ok ? "&a✔ &7" + s.title : "&8○ &f" + s.title + " &8- &7" + s.hint)));
        }
        p.sendMessage(EvadeHCF.c(finished(u) ? " &6Done! &7You wear the &a[Trailblazer] &7tag." : " &7Each step pays &b" + hcf.getConfig().getInt("first-steps.shards-per-step", 10) + " shards&7; all six earn the &a[Trailblazer] &7tag."));
    }

    // ---------------------------------------------------------------- checks

    private void tick() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!hcf.inMap(p.getLocation()) || finished(p.getUniqueId())) continue;
            Team t = hcf.team(p);
            if (t != null) {
                complete(p, Step.TEAM);
                if (!t.claims.isEmpty()) complete(p, Step.CLAIM);
            }
            if (onLiveKoth(p)) complete(p, Step.KOTH);
        }
    }

    private boolean onLiveKoth(Player p) {
        if (hcf.koth == null || !hcf.koth.running()) return false;
        Location l = p.getLocation();
        for (Koth.Zone z : hcf.koth.zoneList()) {
            if (!z.world().equals(l.getWorld().getName())) continue;
            if (l.getBlockX() >= Math.min(z.x1(), z.x2()) && l.getBlockX() <= Math.max(z.x1(), z.x2())
                    && l.getBlockZ() >= Math.min(z.z1(), z.z2()) && l.getBlockZ() <= Math.max(z.z1(), z.z2())
                    && l.getBlockY() >= Math.min(z.y1(), z.y2()) - 1 && l.getBlockY() <= Math.max(z.y1(), z.y2()) + 3) return true;
        }
        return false;
    }

    /** Stand slots holding a potion that a brew actually finished ("world,x,y,z:slot"); cleared when taken. */
    private final Set<String> brewed = new HashSet<>();

    private static String standKey(Location l, int slot) {
        return l.getWorld().getName() + "," + l.getBlockX() + "," + l.getBlockY() + "," + l.getBlockZ() + ":" + slot;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBrewDone(org.bukkit.event.inventory.BrewEvent e) {
        if (brewed.size() > 20_000) brewed.clear();
        for (int i = 0; i < 3; i++) {
            var it = e.getResults().size() > i ? e.getResults().get(i) : null;
            if (it != null && !it.getType().isAir()) brewed.add(standKey(e.getBlock().getLocation(), i));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHopper(org.bukkit.event.inventory.InventoryMoveItemEvent e) {
        if (e.getSource().getType() != InventoryType.BREWING || e.getSource().getLocation() == null) return;
        for (int i = 0; i < 3; i++) brewed.remove(standKey(e.getSource().getLocation(), i)); // a hopper took it: nobody gets the step
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBrew(InventoryClickEvent e) {
        if (e.getView().getTopInventory().getType() != InventoryType.BREWING || !(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() != e.getView().getTopInventory() || e.getSlot() > 2) return;
        Location stand = e.getView().getTopInventory().getLocation();
        if (stand == null || !brewed.remove(standKey(stand, e.getSlot()))) return; // only potions brewed in this stand
        var it = e.getCurrentItem();
        if (it != null && it.getType().name().endsWith("POTION") && it.getItemMeta() instanceof org.bukkit.inventory.meta.PotionMeta pm
                && pm.getBasePotionType() != null && !pm.getBasePotionType().name().matches("WATER|AWKWARD|MUNDANE|THICK") && hcf.inMap(p.getLocation()))
            complete(p, Step.BREW);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onKill(EntityDeathEvent e) {
        if (e.getEntityType() == EntityType.BLAZE && e.getEntity().getKiller() != null) complete(e.getEntity().getKiller(), Step.BLAZE);
    }

    /** Called by /f focus once a focus is set. */
    void focused(Player p) {
        complete(p, Step.FOCUS);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (finished(p.getUniqueId())) return;
        int n = done(p.getUniqueId()).size();
        if (n == 0 && p.hasPlayedBefore()) return; // only nudge people who started, or brand-new players
        Bukkit.getScheduler().runTaskLater(hcf, () -> {
            if (p.isOnline() && hcf.inMap(p.getLocation()))
                p.sendMessage(EvadeHCF.c("&a&lFIRST STEPS &8» &7" + n + "/" + Step.values().length + " done. ")
                        .append(EvadeHCF.c("&e[SHOW]").clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/firststeps"))));
        }, 120L);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChat(io.papermc.paper.event.player.AsyncChatEvent e) {
        if (!tagged.contains(e.getPlayer().getUniqueId())) return;
        var tc = EvadeHCF.c("&a[Trailblazer] ");
        var old = e.renderer();
        e.renderer((src, name, msg, viewer) -> tc.append(old.render(src, name, msg, viewer)));
    }
}
