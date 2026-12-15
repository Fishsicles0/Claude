package com.evaderaid.hcf;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;

import java.io.File;
import java.io.IOException;
import java.util.*;

/**
 * X31 /staff: one toggle for moderating. Saves your items to disk (so a crash can't lose them), vanishes you, lets you
 * fly, makes you untouchable, and gives a staff hotbar: random player, inspect, freeze, anti-cheat info, lookup,
 * replays, vanish, leave. Leaving (or logging out, or a restart) gives everything back exactly as it was.
 */
final class StaffMode implements Listener {
    private final StaffPlus sp;
    private final NamespacedKey key;
    private final File dir;
    private final Set<UUID> on = new HashSet<>();
    private final Map<UUID, Long> clickCd = new HashMap<>();

    StaffMode(StaffPlus sp) {
        this.sp = sp;
        key = new NamespacedKey(sp.hcf, "staff_tool");
        dir = new File(sp.hcf.getDataFolder(), "staffmode");
        dir.mkdirs();
        // anyone left in staff mode by a crash gets their items back on the next join
        Bukkit.getScheduler().runTaskLater(sp.hcf, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) if (file(p).exists()) restore(p, false);
        }, 20L);
    }

    boolean in(Player p) {
        return on.contains(p.getUniqueId());
    }

    private File file(Player p) {
        return new File(dir, p.getUniqueId() + ".yml");
    }

    void toggle(Player p) {
        if (in(p)) exit(p);
        else enter(p);
    }

    // ---------------------------------------------------------------- enter / leave

    private void enter(Player p) {
        if (sp.hcf.tagged(p)) {
            EvadeHCF.bad(p, "You're combat tagged. Finish the fight first.");
            return;
        }
        YamlConfiguration y = new YamlConfiguration();
        y.set("contents", Arrays.asList(p.getInventory().getContents()));
        y.set("ender", null);
        y.set("gamemode", p.getGameMode().name());
        y.set("location", p.getLocation());
        y.set("allow-flight", p.getAllowFlight());
        y.set("flying", p.isFlying());
        y.set("level", p.getLevel());
        y.set("exp", (double) p.getExp());
        y.set("health", p.getHealth());
        y.set("food", p.getFoodLevel());
        y.set("saturation", (double) p.getSaturation());
        y.set("fire", p.getFireTicks());
        y.set("effects", new ArrayList<>(p.getActivePotionEffects()));
        y.set("was-vanished", sp.hcf.staffTools != null && sp.hcf.staffTools.vanished(p));
        try {
            y.save(file(p));
        } catch (IOException e) {
            EvadeHCF.bad(p, "Couldn't save your items, so staff mode wasn't turned on: " + e.getMessage());
            return;
        }
        on.add(p.getUniqueId());
        p.getInventory().clear();
        for (PotionEffect pe : p.getActivePotionEffects()) p.removePotionEffect(pe.getType());
        p.setGameMode(GameMode.SURVIVAL);
        p.setAllowFlight(true);
        p.setFlying(true);
        p.setInvulnerable(true);
        p.setFoodLevel(20);
        p.setFireTicks(0);
        if (sp.hcf.staffTools != null && !sp.hcf.staffTools.vanished(p)) sp.hcf.staffTools.setVanish(p, true);
        hotbar(p);
        Extras.staffMsg("&b" + p.getName() + " &7went into staff mode.");
        EvadeHCF.msg(p, "&bStaff mode on. &7Your items are saved. Right-click players with the tools; &f/staff &7again to leave.");
    }

    void exit(Player p) {
        if (!on.contains(p.getUniqueId()) && !file(p).exists()) return;
        restore(p, true);
        Extras.staffMsg("&b" + p.getName() + " &7left staff mode.");
    }

    @SuppressWarnings("unchecked")
    private void restore(Player p, boolean say) {
        on.remove(p.getUniqueId());
        File f = file(p);
        p.setInvulnerable(false);
        if (!f.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        p.getInventory().clear();
        List<?> items = y.getList("contents", List.of());
        ItemStack[] arr = new ItemStack[p.getInventory().getContents().length];
        for (int i = 0; i < Math.min(arr.length, items.size()); i++) arr[i] = items.get(i) instanceof ItemStack it ? it : null;
        p.getInventory().setContents(arr);
        try {
            p.setGameMode(GameMode.valueOf(y.getString("gamemode", "SURVIVAL")));
        } catch (IllegalArgumentException ignored) {
        }
        Location l = y.getLocation("location");
        if (l != null && l.getWorld() != null) p.teleport(l);
        p.setAllowFlight(y.getBoolean("allow-flight"));
        p.setFlying(y.getBoolean("allow-flight") && y.getBoolean("flying"));
        p.setLevel(y.getInt("level"));
        p.setExp((float) y.getDouble("exp"));
        double max = p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH) == null ? 20 : p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue();
        p.setHealth(Math.max(1, Math.min(max, y.getDouble("health", 20))));
        p.setFoodLevel(y.getInt("food", 20));
        p.setSaturation((float) y.getDouble("saturation", 5));
        p.setFireTicks(y.getInt("fire"));
        for (PotionEffect pe : p.getActivePotionEffects()) p.removePotionEffect(pe.getType());
        for (Object o : y.getList("effects", List.of())) if (o instanceof PotionEffect pe) p.addPotionEffect(pe);
        if (sp.hcf.staffTools != null && !y.getBoolean("was-vanished") && sp.hcf.staffTools.vanished(p)) sp.hcf.staffTools.setVanish(p, false);
        if (!f.delete()) sp.hcf.getLogger().warning("Couldn't delete " + f);
        if (say) EvadeHCF.msg(p, "Staff mode off. Your items, spot and effects are back.");
    }

    void exitAll() {
        for (UUID u : new ArrayList<>(on)) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) restore(p, false);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) {
        if (in(e.getPlayer())) restore(e.getPlayer(), false);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (file(p).exists()) Bukkit.getScheduler().runTaskLater(sp.hcf, () -> {
            if (p.isOnline()) {
                restore(p, false);
                EvadeHCF.msg(p, "You were in staff mode when the server stopped. Your items are back.");
            }
        }, 10L);
    }

    // ---------------------------------------------------------------- hotbar

    private ItemStack tool(Material m, String id, String name, String... lore) {
        ItemStack i = new ItemStack(m);
        ItemMeta im = i.getItemMeta();
        im.displayName(EvadeHCF.c("&r" + name).decoration(TextDecoration.ITALIC, false));
        List<Component> l = new ArrayList<>();
        for (String s : lore) l.add(EvadeHCF.c("&r&7" + s).decoration(TextDecoration.ITALIC, false));
        im.lore(l);
        im.addItemFlags(ItemFlag.values());
        im.getPersistentDataContainer().set(key, PersistentDataType.STRING, id);
        i.setItemMeta(im);
        return i;
    }

    private void hotbar(Player p) {
        var inv = p.getInventory();
        inv.setItem(0, tool(Material.COMPASS, "random", "&b&lRandom player", "Right-click: teleport to a random", "player who isn't staff (fighters first)."));
        inv.setItem(1, tool(Material.BOOK, "inspect", "&e&lInspect", "Right-click a player: their inventory,", "armour, health and staff buttons (read-only)."));
        inv.setItem(2, tool(Material.PACKED_ICE, "freeze", "&b&lFreeze", "Right-click a player to freeze or unfreeze."));
        inv.setItem(3, tool(Material.SHIELD, "guard", "&c&lAnti-cheat", "Right-click a player: their anti-cheat flags."));
        inv.setItem(4, tool(Material.NAME_TAG, "lookup", "&f&lLookup", "Right-click a player: the /lookup staff card."));
        inv.setItem(5, tool(Material.ENDER_EYE, "replay", "&d&lReplays", "Right-click: the last saved fights."));
        boolean v = sp.hcf.staffTools != null && sp.hcf.staffTools.vanished(p);
        inv.setItem(7, tool(v ? Material.LIME_DYE : Material.GRAY_DYE, "vanish", "&a&lVanish: " + (v ? "&aON" : "&cOFF"), "Right-click to switch."));
        inv.setItem(8, tool(Material.RED_DYE, "leave", "&c&lLeave staff mode", "Gives your items back."));
        inv.setHeldItemSlot(0);
    }

    private String toolId(ItemStack i) {
        if (i == null || !i.hasItemMeta()) return null;
        return i.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
    }

    private boolean cooldown(Player p) {
        long now = System.currentTimeMillis();
        if (now - clickCd.getOrDefault(p.getUniqueId(), 0L) < 250) return true;
        clickCd.put(p.getUniqueId(), now);
        return false;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onUse(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (!in(p)) return;
        e.setCancelled(true); // no doors, chests or buttons in staff mode
        if (e.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        String id = toolId(e.getItem());
        if (id == null || cooldown(p)) return;
        switch (id) {
            case "random" -> randomPlayer(p);
            case "replay" -> p.performCommand("replay");
            case "vanish" -> {
                if (sp.hcf.staffTools != null) {
                    sp.hcf.staffTools.setVanish(p, !sp.hcf.staffTools.vanished(p));
                    hotbar(p);
                }
            }
            case "leave" -> exit(p);
            default -> EvadeHCF.msg(p, "Right-click a player with that.");
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onUseOn(PlayerInteractEntityEvent e) {
        Player p = e.getPlayer();
        if (!in(p)) return;
        e.setCancelled(true);
        if (e.getHand() != org.bukkit.inventory.EquipmentSlot.HAND || !(e.getRightClicked() instanceof Player t) || cooldown(p)) return;
        String id = toolId(p.getInventory().getItemInMainHand());
        if (id == null) return;
        switch (id) {
            case "inspect" -> inspect(p, t);
            case "freeze" -> sp.hcf.extras.freezeCommand(p, new String[]{t.getName()});
            case "guard" -> {
                if (StaffPlus.anticheat()) p.performCommand("guard info " + t.getName());
                else EvadeHCF.bad(p, "The EvadeAC anti-cheat isn't installed.");
            }
            case "lookup" -> p.performCommand("lookup " + t.getName());
            default -> {
            }
        }
    }

    private void randomPlayer(Player p) {
        List<Player> all = new ArrayList<>(), fighting = new ArrayList<>();
        for (Player o : Bukkit.getOnlinePlayers()) {
            if (o == p || EvadeHCF.staff(o) || o.getGameMode() == GameMode.SPECTATOR) continue;
            if (sp.hcf.hub != null && sp.hcf.hub.in(o)) continue;
            all.add(o);
            if (sp.hcf.tagged(o) || sp.hcf.kitpvp != null && sp.hcf.kitpvp.tagged(o)) fighting.add(o);
        }
        List<Player> pick = fighting.isEmpty() ? all : fighting;
        if (pick.isEmpty()) {
            EvadeHCF.bad(p, "Nobody to watch right now (everyone is staff or in the hub).");
            return;
        }
        Player t = pick.get(new Random().nextInt(pick.size()));
        p.teleport(t.getLocation().add(0, 2, 0));
        EvadeHCF.msg(p, "Watching &f" + t.getName() + (fighting.contains(t) ? " &c(in a fight)" : "") + "&7.");
    }

    // ---------------------------------------------------------------- inspect (read-only)

    private static final class InspectHolder implements InventoryHolder {
        final UUID target;
        Inventory inv;

        InspectHolder(UUID t) {
            target = t;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private static ItemStack named(Material m, String name, String... lore) {
        ItemStack i = new ItemStack(m);
        ItemMeta im = i.getItemMeta();
        im.displayName(EvadeHCF.c("&r" + name).decoration(TextDecoration.ITALIC, false));
        List<Component> l = new ArrayList<>();
        for (String s : lore) l.add(EvadeHCF.c("&r&7" + s).decoration(TextDecoration.ITALIC, false));
        im.lore(l);
        i.setItemMeta(im);
        return i;
    }

    void inspect(Player staff, Player t) {
        InspectHolder h = new InspectHolder(t.getUniqueId());
        Inventory inv = Bukkit.createInventory(h, 54, EvadeHCF.c("&8Inspecting " + t.getName()));
        h.inv = inv;
        ItemStack[] c = t.getInventory().getStorageContents();
        for (int i = 9; i < 36 && i < c.length; i++) inv.setItem(i - 9, c[i] == null ? null : c[i].clone()); // main inventory: rows 1-3
        for (int i = 0; i < 9 && i < c.length; i++) inv.setItem(27 + i, c[i] == null ? null : c[i].clone()); // hotbar: row 4
        ItemStack[] armour = t.getInventory().getArmorContents();
        for (int i = 0; i < 4; i++) inv.setItem(39 - i, armour[i] == null ? null : armour[i].clone());
        inv.setItem(40, t.getInventory().getItemInOffHand().clone());
        int pots = 0;
        for (ItemStack i : c) if (i != null && i.getType() == Material.SPLASH_POTION) pots += i.getAmount();
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        if (head.getItemMeta() instanceof SkullMeta sm) {
            sm.setOwningPlayer(t);
            sm.displayName(EvadeHCF.c("&r&f" + t.getName()).decoration(TextDecoration.ITALIC, false));
            Team team = sp.hcf.team(t);
            sm.lore(List.of(
                    EvadeHCF.c("&r&7Health &c" + Math.round(t.getHealth()) + "&7/20  Food &f" + t.getFoodLevel()).decoration(TextDecoration.ITALIC, false),
                    EvadeHCF.c("&r&7Ping &f" + t.getPing() + " ms  &7Mode &f" + t.getGameMode().name().toLowerCase(Locale.ROOT)).decoration(TextDecoration.ITALIC, false),
                    EvadeHCF.c("&r&7Splash potions &d" + pots + "  &7Effects &f" + t.getActivePotionEffects().size()).decoration(TextDecoration.ITALIC, false),
                    EvadeHCF.c("&r&7Team &f" + (team == null ? "none" : team.name) + "  &7World &f" + t.getWorld().getName()).decoration(TextDecoration.ITALIC, false)));
            head.setItemMeta(sm);
        }
        inv.setItem(36, head);
        inv.setItem(45, named(Material.PACKED_ICE, "&b&lFreeze", "Freeze or unfreeze " + t.getName()));
        inv.setItem(46, named(Material.ENDER_PEARL, "&a&lTeleport", "Go to " + t.getName()));
        inv.setItem(47, named(Material.ENDER_EYE, "&d&lReplay", "Their last saved fight"));
        inv.setItem(48, named(Material.NAME_TAG, "&f&lLookup", "The staff card"));
        inv.setItem(49, named(Material.SHIELD, "&c&lAnti-cheat", "Anti-cheat flags"));
        inv.setItem(50, named(Material.ENDER_CHEST, "&5&lEnder chest", "Opens /ecsee"));
        inv.setItem(52, named(Material.ANVIL, "&4&lPunish", "Open the punish menu"));
        inv.setItem(53, named(Material.SUNFLOWER, "&e&lRefresh"));
        staff.openInventory(inv);
        sp.hcf.getLogger().info("STAFF " + staff.getName() + " inspected " + t.getName());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInvClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getView().getTopInventory().getHolder() instanceof InspectHolder h) {
            e.setCancelled(true);
            if (e.getClickedInventory() != e.getView().getTopInventory()) return;
            Player t = Bukkit.getPlayer(h.target);
            if (t == null) {
                EvadeHCF.bad(p, "They logged out.");
                p.closeInventory();
                return;
            }
            String n = t.getName();
            switch (e.getSlot()) {
                case 45 -> sp.hcf.extras.freezeCommand(p, new String[]{n});
                case 46 -> p.teleport(t.getLocation());
                case 47 -> p.performCommand("replay " + n);
                case 48 -> p.performCommand("lookup " + n);
                case 49 -> p.performCommand("guard info " + n);
                case 50 -> p.performCommand("ecsee " + n);
                case 52 -> p.performCommand("punish " + n);
                case 53 -> inspect(p, t);
                default -> {
                    return;
                }
            }
            if (e.getSlot() != 53 && e.getSlot() != 52 && e.getSlot() != 50) p.closeInventory();
            return;
        }
        if (in(p) && (toolId(e.getCurrentItem()) != null || toolId(e.getCursor()) != null || e.getClickedInventory() == p.getInventory())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInvDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof InspectHolder || e.getWhoClicked() instanceof Player p && in(p)) e.setCancelled(true);
    }

    // ---------------------------------------------------------------- nothing touches a staff member in staff mode

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(PlayerDropItemEvent e) {
        if (in(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPickup(EntityPickupItemEvent e) {
        if (e.getEntity() instanceof Player p && in(p)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        if (in(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBreak(BlockBreakEvent e) {
        if (in(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlace(BlockPlaceEvent e) {
        if (in(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p && in(p)) e.setCancelled(true);
        if (e instanceof EntityDamageByEntityEvent be && EvadeHCF.attacker(be.getDamager()) instanceof Player a && in(a)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onTarget(EntityTargetLivingEntityEvent e) {
        if (e.getTarget() instanceof Player p && in(p)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onHunger(FoodLevelChangeEvent e) {
        if (e.getEntity() instanceof Player p && in(p)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent e) {
        if (in(e.getEntity())) {
            e.getDrops().clear(); // staff tools never drop
            e.setKeepInventory(true);
        }
    }

    /** Items the staff member owned are on disk; never let a teleport plugin or world change strip the hotbar. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorld(PlayerChangedWorldEvent e) {
        Player p = e.getPlayer();
        if (in(p)) Bukkit.getScheduler().runTask(sp.hcf, () -> {
            if (in(p)) {
                p.setAllowFlight(true);
                p.setFlying(true);
                hotbar(p);
            }
        });
    }

    @SuppressWarnings("unused")
    private static boolean isEntityPlayer(Entity e) {
        return e instanceof Player;
    }
}
