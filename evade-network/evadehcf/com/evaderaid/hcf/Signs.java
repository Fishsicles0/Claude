package com.evaderaid.hcf;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * The usual HCF signs, all free and all paid in shards only:
 *   [Elevator] Up / Down  - anyone, takes you to the next open floor above or below the sign
 *   [Buy] item, amount, price      - staff only, buy items for shards
 *   [Sell] item, amount, price     - staff only, sell items for shards
 *   [Kit] class                    - staff only, takes that class kit (same cooldown as the Class Hall)
 *   [Subclaim] lives in Extras. Killers also get a death sign of every player they kill.
 */
final class Signs implements Listener {
    private final EvadeHCF hcf;
    private final Map<UUID, Long> lastUse = new HashMap<>();

    Signs(EvadeHCF hcf) {
        this.hcf = hcf;
    }

    private static String plain(Component c) {
        return c == null ? "" : PlainTextComponentSerializer.plainText().serialize(c).trim();
    }

    // ================================================================ making signs

    @EventHandler(ignoreCancelled = true)
    public void onMake(SignChangeEvent e) {
        Player p = e.getPlayer();
        String first = plain(e.line(0)).toLowerCase(Locale.ROOT);
        switch (first) {
            case "[elevator]", "[elev]" -> {
                String dir = plain(e.line(1)).toLowerCase(Locale.ROOT);
                boolean down = dir.startsWith("d");
                e.line(0, EvadeHCF.c("&4&l[Elevator]"));
                e.line(1, EvadeHCF.c(down ? "&fDown" : "&fUp"));
                e.line(2, EvadeHCF.c("&7right-click"));
                e.line(3, Component.empty());
                EvadeHCF.msg(p, "Elevator made. Right-click it to go " + (down ? "down" : "up") + " to the next open floor.");
            }
            case "[buy]", "[sell]" -> {
                if (!EvadeHCF.staff(p)) {
                    EvadeHCF.bad(p, "Only staff can make shop signs. Use the Merchant at spawn.");
                    e.setCancelled(true);
                    return;
                }
                boolean buy = first.equals("[buy]");
                Material m = Material.matchMaterial(plain(e.line(1)).replace(' ', '_'));
                int amount = num(plain(e.line(2))), price = num(plain(e.line(3)).replaceAll("[^0-9]", ""));
                if (m == null || !m.isItem() || amount < 1 || amount > 64 || price < 1) {
                    EvadeHCF.bad(p, "Shop sign: line 2 an item (e.g. diamond), line 3 an amount (1-64), line 4 a price in shards.");
                    e.setCancelled(true);
                    return;
                }
                e.line(0, EvadeHCF.c(buy ? "&a&l[Buy]" : "&c&l[Sell]"));
                e.line(1, EvadeHCF.c("&f" + m.getKey().getKey()));
                e.line(2, EvadeHCF.c("&7x" + amount));
                e.line(3, EvadeHCF.c("&b" + price + " shards"));
                EvadeHCF.msg(p, "Shop sign made: " + (buy ? "buy" : "sell") + " " + amount + " " + m.getKey().getKey() + " for " + price + " shards.");
            }
            case "[kit]", "[class]" -> {
                if (!EvadeHCF.staff(p)) {
                    EvadeHCF.bad(p, "Only staff can make kit signs. Class kits are at the Class Hall or /class.");
                    e.setCancelled(true);
                    return;
                }
                String id = plain(e.line(1)).toLowerCase(Locale.ROOT);
                if (!List.of("archer", "bard", "rogue", "miner", "mage").contains(id)) {
                    EvadeHCF.bad(p, "Kit sign: line 2 is a class: archer, bard, rogue, miner or mage.");
                    e.setCancelled(true);
                    return;
                }
                e.line(0, EvadeHCF.c("&6&l[Kit]"));
                e.line(1, EvadeHCF.c("&f" + Character.toUpperCase(id.charAt(0)) + id.substring(1)));
                e.line(2, EvadeHCF.c("&7free, on cooldown"));
                e.line(3, EvadeHCF.c("&7right-click"));
            }
            default -> {
            }
        }
    }

    private static int num(String s) {
        try {
            return Integer.parseInt(s.replace("x", "").trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    // ================================================================ using signs

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null || e.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) return;
        Block b = e.getClickedBlock();
        if (!(b.getState() instanceof Sign s)) return;
        String first = plain(s.getSide(Side.FRONT).line(0)).toLowerCase(Locale.ROOT);
        if (!first.equals("[elevator]") && !first.equals("[buy]") && !first.equals("[sell]") && !first.equals("[kit]")) return;
        if (!s.getSide(Side.FRONT).line(0).hasStyling() && !first.equals("[elevator]")) return; // only signs we formatted
        e.setCancelled(true); // never opens the sign editor
        Player p = e.getPlayer();
        long now = System.currentTimeMillis();
        if (now - lastUse.getOrDefault(p.getUniqueId(), 0L) < 400) return;
        lastUse.put(p.getUniqueId(), now);
        switch (first) {
            case "[elevator]" -> elevator(p, b, plain(s.getSide(Side.FRONT).line(1)).toLowerCase(Locale.ROOT).startsWith("d"));
            case "[buy]", "[sell]" -> {
                Material m = Material.matchMaterial(plain(s.getSide(Side.FRONT).line(1)));
                int amount = num(plain(s.getSide(Side.FRONT).line(2))), price = num(plain(s.getSide(Side.FRONT).line(3)).replaceAll("[^0-9]", ""));
                if (m == null || amount < 1 || price < 1) return;
                if (first.equals("[buy]")) buy(p, m, amount, price);
                else sell(p, m, amount, price);
            }
            case "[kit]" -> hcf.spawnExtras.kit(p, plain(s.getSide(Side.FRONT).line(1)).toLowerCase(Locale.ROOT));
            default -> {
            }
        }
    }

    /** Up: the first open floor above the ceiling over the sign. Down: the first open floor below the floor under it. */
    private void elevator(Player p, Block sign, boolean down) {
        World w = sign.getWorld();
        int x = sign.getX(), z = sign.getZ(), y0 = sign.getY();
        int min = w.getMinHeight() + 1, max = w.getMaxHeight() - 2;
        boolean wall = false;
        Integer to = null;
        if (!down) {
            for (int y = y0 + 1; y <= max; y++) {
                if (!w.getBlockAt(x, y, z).isPassable()) wall = true;
                else if (wall && open(w, x, y, z)) {
                    to = y;
                    break;
                }
            }
        } else {
            for (int y = y0 - 1; y >= min; y--) {
                if (!w.getBlockAt(x, y, z).isPassable()) wall = true;
                else if (wall && open(w, x, y, z)) {
                    to = y;
                    break;
                }
            }
        }
        if (to == null) {
            EvadeHCF.bad(p, "No open floor " + (down ? "below" : "above") + " this elevator.");
            return;
        }
        Location l = new Location(w, x + 0.5, to, z + 0.5, p.getLocation().getYaw(), p.getLocation().getPitch());
        p.teleport(l);
        p.playSound(l, Sound.ENTITY_ENDERMAN_TELEPORT, 0.5f, 1.6f);
    }

    /** Room to stand: solid floor, two passable blocks, no lava. */
    private static boolean open(World w, int x, int y, int z) {
        Block feet = w.getBlockAt(x, y, z), head = w.getBlockAt(x, y + 1, z), floor = w.getBlockAt(x, y - 1, z);
        return feet.isPassable() && head.isPassable() && !feet.isLiquid() && !head.isLiquid() && floor.getType().isSolid();
    }

    private void buy(Player p, Material m, int amount, int price) {
        int have = hcf.shop.get(p.getUniqueId());
        if (have < price) {
            EvadeHCF.bad(p, "You need " + price + " shards (you have " + have + ").");
            return;
        }
        hcf.shop.shards.merge(p.getUniqueId(), -price, Integer::sum);
        hcf.shop.spent(price);
        for (ItemStack left : p.getInventory().addItem(new ItemStack(m, amount)).values()) p.getWorld().dropItemNaturally(p.getLocation(), left);
        EvadeHCF.msg(p, "Bought " + amount + " " + m.getKey().getKey() + " for &b" + price + " shards&7.");
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
        hcf.save();
    }

    private void sell(Player p, Material m, int amount, int price) {
        int have = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) if (it != null && it.getType() == m && !it.hasItemMeta()) have += it.getAmount();
        if (have < amount) {
            EvadeHCF.bad(p, "You need " + amount + " " + m.getKey().getKey() + ".");
            return;
        }
        int pay = hcf.spawnShops.claimSell(p, price);
        if (pay <= 0) return;
        p.getInventory().removeItem(new ItemStack(m, amount));
        hcf.shop.add(p, pay, "sold " + amount + " " + m.getKey().getKey());
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
        hcf.save();
    }

    // ================================================================ death signs

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        Player v = e.getEntity(), k = v.getKiller();
        if (k == null || k == v) return;
        ItemStack it = new ItemStack(Material.SPRUCE_SIGN);
        if (it.getItemMeta() instanceof BlockStateMeta bm && bm.getBlockState() instanceof Sign s) {
            String when = LocalDate.now(hcf.extras.zone).format(DateTimeFormatter.ofPattern("MMM d yyyy", Locale.ENGLISH));
            s.getSide(Side.FRONT).line(0, EvadeHCF.c("&4&lDeath Sign"));
            s.getSide(Side.FRONT).line(1, EvadeHCF.c("&f" + v.getName()));
            s.getSide(Side.FRONT).line(2, EvadeHCF.c("&7slain by &f" + k.getName()));
            s.getSide(Side.FRONT).line(3, EvadeHCF.c("&8" + when));
            s.setWaxed(true);
            bm.setBlockState(s);
            bm.displayName(EvadeHCF.c("&4&lDeath Sign &8- &f" + v.getName()).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
            bm.lore(List.of(EvadeHCF.c("&7" + v.getName() + " slain by " + k.getName()).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false),
                    EvadeHCF.c("&8" + when).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false)));
            it.setItemMeta(bm);
        }
        for (ItemStack left : k.getInventory().addItem(it).values()) k.getWorld().dropItemNaturally(k.getLocation(), left);
    }
}
