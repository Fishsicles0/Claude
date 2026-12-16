package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.*;

/**
 * The parts of the master guide's 11 plugins (EvadeCombatLog, EvadeStaff, EvadeSeasons ...) that EvadeHCF didn't
 * have yet, built in as our own code instead of installing the guide jars (which would double every command).
 * Every part can be switched off under guide-upgrades in config.yml; all default on.
 *
 * - CombatLog: "You're no longer combat tagged." when an HCF combat tag runs out.
 * - Seasons: SOTW tells everyone when it ends by itself (it only did for /sotw end), with countdown reminders.
 * - Staff: /sc with no message toggles staff chat mode; frozen players take no damage at all (not just from players);
 *   vanished staff don't pick up items, aren't targeted by mobs, don't trip pressure plates and can't hit players.
 */
final class GuideUpgrades implements Listener {
    private final EvadeHCF hcf;
    private final Set<UUID> wasTagged = new HashSet<>();
    final Set<UUID> staffChat = new HashSet<>();
    private boolean sotwWas;
    private long sotwEndSeen;
    private final Set<Long> sotwMarksSent = new HashSet<>();
    static final long[] SOTW_MARKS = {7200, 3600, 1800, 600, 300, 60, 30, 10, 5, 4, 3, 2, 1};

    GuideUpgrades(EvadeHCF hcf) {
        this.hcf = hcf;
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 40L, 20L);
    }

    private boolean on(String part) {
        return hcf.getConfig().getBoolean("guide-upgrades." + part, true);
    }

    // ================================================================ every second

    private void tick() {
        long now = System.currentTimeMillis();
        // combat tag ran out
        if (on("tag-ended-message")) {
            for (Map.Entry<UUID, Long> en : hcf.combat.entrySet()) if (en.getValue() > now) wasTagged.add(en.getKey());
            for (Iterator<UUID> it = wasTagged.iterator(); it.hasNext(); ) {
                UUID u = it.next();
                Long until = hcf.combat.get(u);
                if (until != null && until > now) continue;
                it.remove();
                Player p = Bukkit.getPlayer(u);
                if (p == null || p.isDead() || until == null) continue; // a death clears the tag: no message then
                p.sendActionBar(EvadeHCF.c("&aYou're no longer combat tagged."));
                EvadeHCF.msg(p, "&aYou're no longer combat tagged.");
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.5f, 1.6f);
            }
        } else wasTagged.clear();
        // SOTW countdown and its natural end
        boolean sotw = hcf.sotw();
        if (hcf.sotwEnd != sotwEndSeen) { // a new SOTW (or /sotw end) resets the reminders
            sotwEndSeen = hcf.sotwEnd;
            sotwMarksSent.clear();
        }
        if (sotw && on("sotw-countdown")) {
            long left = (hcf.sotwEnd - now + 999) / 1000;
            for (long m : SOTW_MARKS)
                if (left == m && sotwMarksSent.add(m)) {
                    EvadeHCF.hcfCast(EvadeHCF.c("&a&lSOTW &7ends in &f" + EvadeHCF.time(m) + "&7. PvP turns on after that."));
                    if (m <= 5) for (Player p : Bukkit.getOnlinePlayers())
                        if (hcf.inMap(p.getLocation())) p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.7f, 1.8f);
                }
        }
        if (sotwWas && !sotw && hcf.sotwEnd > 0 && on("sotw-end-announce")) { // /sotw end sets sotwEnd to 0 and announces itself
            EvadeHCF.hcfCast(EvadeHCF.c("&a&lSOTW &7is over. &c&lPvP is on!"));
            EvadeHCF.discord(":crossed_swords: SOTW is over on the HCF map. PvP is on.");
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.35f, 1.4f);
                if (hcf.inMap(p.getLocation()))
                    p.showTitle(net.kyori.adventure.title.Title.title(EvadeHCF.c("&c&lPvP IS ON"), EvadeHCF.c("&7SOTW is over. Good luck.")));
            }
        }
        sotwWas = sotw;
    }

    // ================================================================ staff chat mode

    /** /sc with no message: every chat line goes to staff until /sc again. */
    void toggleStaffChat(Player p) {
        if (!staffChat.remove(p.getUniqueId())) {
            staffChat.add(p.getUniqueId());
            EvadeHCF.msg(p, "Staff chat &aon&7: everything you type goes to staff only. &f/sc &7again to turn it off.");
        } else EvadeHCF.msg(p, "Staff chat &coff&7: you're talking in public chat again.");
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onStaffChat(io.papermc.paper.event.player.AsyncChatEvent e) {
        Player p = e.getPlayer();
        if (!staffChat.contains(p.getUniqueId())) return;
        if (!EvadeHCF.staff(p)) { // lost staff since
            staffChat.remove(p.getUniqueId());
            return;
        }
        e.setCancelled(true);
        String text = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(e.message());
        Bukkit.getScheduler().runTask(hcf, () -> {
            String line = "&8[&4Staff&8] &c" + p.getName() + "&7: &f" + text; // same line as /sc <message>
            for (Player o : Bukkit.getOnlinePlayers()) if (EvadeHCF.staff(o)) o.sendMessage(EvadeHCF.c(line));
            hcf.getLogger().info("STAFFCHAT " + p.getName() + ": " + text);
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        staffChat.remove(e.getPlayer().getUniqueId());
        wasTagged.remove(e.getPlayer().getUniqueId());
    }

    // ================================================================ freeze: no damage of any kind

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFrozenDamage(EntityDamageEvent e) {
        if (!on("freeze-no-damage") || !(e.getEntity() instanceof Player p) || hcf.extras == null) return;
        if (hcf.extras.frozen.contains(p.getUniqueId()) && e.getCause() != EntityDamageEvent.DamageCause.KILL
                && e.getCause() != EntityDamageEvent.DamageCause.WORLD_BORDER) {
            e.setCancelled(true);
            p.setFireTicks(0);
        }
    }

    // ================================================================ vanish

    private boolean vanished(Player p) {
        return hcf.staffTools != null && hcf.staffTools.vanished(p) && on("vanish-extras");
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onVanishPickup(EntityPickupItemEvent e) {
        if (e.getEntity() instanceof Player p && vanished(p) && !p.isSneaking()) e.setCancelled(true); // sneak to pick up on purpose
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onVanishTarget(EntityTargetLivingEntityEvent e) {
        if (e.getTarget() instanceof Player p && vanished(p)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onVanishPlate(PlayerInteractEvent e) {
        if (e.getAction() == Action.PHYSICAL && vanished(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onVanishHit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player v)) return;
        Player a = EvadeHCF.attacker(e.getDamager());
        if (a == null || a == v || !vanished(a) || a.getGameMode() == GameMode.CREATIVE) return;
        e.setCancelled(true);
        a.sendActionBar(EvadeHCF.c("&cYou're vanished: &f/vanish &cto fight."));
    }
}
