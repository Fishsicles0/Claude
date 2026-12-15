package rig;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

/** Test-rig probe: logs combat facts as "PROBE ..." lines for the bot harness to parse. */
public final class Probe extends JavaPlugin implements Listener {
    @Override public void onEnable() {
        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskLater(this, () -> {
            for (Class<?> c : new Class<?>[]{EntityDamageByEntityEvent.class, EntityDamageEvent.class})
                try {
                    org.bukkit.event.HandlerList hl = (org.bukkit.event.HandlerList) c.getMethod("getHandlerList").invoke(null);
                    for (org.bukkit.plugin.RegisteredListener r : hl.getRegisteredListeners())
                        getLogger().info("PROBE listener " + c.getSimpleName() + " " + r.getPriority() + " " + r.getPlugin().getName() + " " + r.getListener().getClass().getName() + " ignoreCancelled=" + r.isIgnoringCancelled());
                } catch (Exception ex) { ex.printStackTrace(); }
        }, 100L);
        // every tick: log blocking state of everyone who holds a sword (cheap, rig only)
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getScoreboardTags().contains("probe")) {
                    getLogger().info("PROBE tick " + p.getName() + " t=" + Bukkit.getCurrentTick() + " ping=" + p.getPing() + " sprint=" + p.isSprinting() + " blocking=" + p.isBlocking() + " hand=" + p.isHandRaised()
                        + " off=" + p.getInventory().getItemInOffHand().getType() + " main=" + p.getInventory().getItemInMainHand().getType()
                        + " pos=" + fmt(p.getLocation().toVector()) + " vel=" + fmt(p.getVelocity()) + " ground=" + p.isOnGround());
                }
            }
        }, 1L, 1L);
    }
    static String fmt(Vector v) { return String.format("%.4f,%.4f,%.4f", v.getX(), v.getY(), v.getZ()); }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDmg(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player v)) return;
        String d = e.getDamager() instanceof Player a ? a.getName() : e.getDamager().getType().name();
        getLogger().info("PROBE hit t=" + Bukkit.getCurrentTick() + " " + d + "->" + v.getName() + " cancelled=" + e.isCancelled() + " raw=" + String.format("%.3f", e.getDamage())
            + " final=" + String.format("%.3f", e.getFinalDamage()) + " blockingMod=" + String.format("%.3f", e.getDamage(EntityDamageEvent.DamageModifier.BLOCKING))
            + " victimBlocking=" + v.isBlocking() + " victimOff=" + v.getInventory().getItemInOffHand().getType() + " hp=" + String.format("%.2f", v.getHealth()));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onVel(PlayerVelocityEvent e) {
        getLogger().info("PROBE vel t=" + Bukkit.getCurrentTick() + " " + e.getPlayer().getName() + " cancelled=" + e.isCancelled() + " v=" + fmt(e.getVelocity()));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteract(PlayerInteractEvent e) {
        getLogger().info("PROBE interact t=" + Bukkit.getCurrentTick() + " " + e.getPlayer().getName() + " action=" + e.getAction() + " hand=" + e.getHand()
            + " item=" + (e.getItem() == null ? "null" : e.getItem().getType()) + " useItem=" + e.useItemInHand() + " cancelled=" + e.isCancelled());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onLaunch(ProjectileLaunchEvent e) {
        if (e.getEntity().getShooter() instanceof Player p)
            getLogger().info("PROBE launch t=" + Bukkit.getCurrentTick() + " " + p.getName() + " " + e.getEntity().getType() + " v=" + fmt(e.getEntity().getVelocity())
                + " playerVel=" + fmt(p.getVelocity()) + " from=" + fmt(e.getEntity().getLocation().toVector()) + " yaw=" + p.getLocation().getYaw() + " pitch=" + p.getLocation().getPitch());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSplash(PotionSplashEvent e) {
        if (e.getEntity().getShooter() instanceof Player p)
            getLogger().info("PROBE splash t=" + Bukkit.getCurrentTick() + " " + p.getName() + " at=" + fmt(e.getEntity().getLocation().toVector()) + " thrower=" + fmt(p.getLocation().toVector())
                + " intensity=" + String.format("%.3f", e.getIntensity(p)) + " affected=" + e.getAffectedEntities().size());
    }

    private final java.util.Map<Integer, Boolean> lastState = new java.util.HashMap<>();
    private void cp(EntityDamageByEntityEvent e, String pr) {
        if (!(e.getEntity() instanceof Player)) return;
        int k = System.identityHashCode(e);
        Boolean was = lastState.put(k, e.isCancelled());
        if (was == null ? e.isCancelled() : was != e.isCancelled()) getLogger().info("PROBE cancelchange at " + pr + " -> " + e.isCancelled());
        if (lastState.size() > 200) lastState.clear();
    }
    @EventHandler(priority = EventPriority.LOWEST) public void c0(EntityDamageByEntityEvent e) { cp(e, "LOWEST(before others)"); }
    @EventHandler(priority = EventPriority.LOW) public void c1(EntityDamageByEntityEvent e) { cp(e, "after LOWEST"); }
    @EventHandler(priority = EventPriority.NORMAL) public void c2(EntityDamageByEntityEvent e) { cp(e, "after LOW"); }
    @EventHandler(priority = EventPriority.HIGH) public void c3(EntityDamageByEntityEvent e) { cp(e, "after NORMAL"); }
    @EventHandler(priority = EventPriority.HIGHEST) public void c4(EntityDamageByEntityEvent e) { cp(e, "after HIGH"); }
    @EventHandler(priority = EventPriority.MONITOR) public void c5(EntityDamageByEntityEvent e) { cp(e, "after HIGHEST"); }
}
