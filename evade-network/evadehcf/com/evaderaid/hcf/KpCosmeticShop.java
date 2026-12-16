package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.ThrownPotion;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ProjectileLaunchEvent;

import java.util.*;

/**
 * X14: the coin cosmetics shop. Coins from kills, quests and events buy kill messages (the chat line when you get a
 * kill), projectile trails (arrows, pearls and splash potions) and chat titles. Bought once, kept for good, cosmetic
 * only: none of it changes a fight, and coins are earned in game only (never sold). The level-unlocked kill effects
 * stay where they are (/cosmetics opens both). Other players' trails can be hidden in /settings.
 */
final class KpCosmeticShop implements Listener {
    /** type: killmsg | trail | title. value: the message template ({k} killer, {v} victim), particle id, or title text. */
    record Item(String id, String type, String name, Material icon, int price, String value) {}

    static final List<Item> ITEMS = List.of(
            new Item("shadow", "killmsg", "&5Shadow Realm", Material.ENDER_EYE, 300, "&c{v} &7was sent to the shadow realm by &a{k}"),
            new Item("deleted", "killmsg", "&fDeleted", Material.BARRIER, 300, "&c{v} &7was deleted by &a{k}"),
            new Item("outplayed", "killmsg", "&eOutplayed", Material.GOLDEN_SWORD, 400, "&a{k} &7outplayed &c{v}"),
            new Item("cooked", "killmsg", "&6Cooked", Material.COOKED_BEEF, 400, "&c{v} &7got cooked by &a{k}"),
            new Item("bonk", "killmsg", "&dBonk", Material.STICK, 500, "&a{k} &7bonked &c{v} &7into next week"),
            new Item("evaded", "killmsg", "&cCouldn't Evade", Material.REDSTONE, 600, "&c{v} &7couldn't evade &a{k}"),
            new Item("humbled", "killmsg", "&bHumbled", Material.PRISMARINE_SHARD, 600, "&c{v} &7was humbled by &a{k}"),
            new Item("history", "killmsg", "&8Ancient History", Material.CRACKED_STONE_BRICKS, 800, "&c{v} &7is ancient history, thanks to &a{k}"),
            new Item("t_crit", "trail", "&fCrit Sparks", Material.IRON_SWORD, 400, "crit"),
            new Item("t_flame", "trail", "&6Flame Trail", Material.BLAZE_POWDER, 600, "flame"),
            new Item("t_notes", "trail", "&aMusic Notes", Material.NOTE_BLOCK, 600, "notes"),
            new Item("t_cherry", "trail", "&dCherry Petals", Material.CHERRY_LEAVES, 800, "cherry"),
            new Item("t_soul", "trail", "&3Soul Fire", Material.SOUL_LANTERN, 900, "soul"),
            new Item("t_endrod", "trail", "&fStarlight", Material.END_ROD, 1000, "endrod"),
            new Item("t_evade", "trail", "&cEvade Red", Material.REDSTONE_BLOCK, 1200, "evade"),
            new Item("t_rainbow", "trail", "&cR&6a&ei&an&bb&do&5w", Material.BEACON, 2000, "rainbow"),
            new Item("ti_sweat", "title", "&7Sweat", Material.WATER_BUCKET, 300, "&7Sweat"),
            new Item("ti_cold", "title", "&bCold", Material.PACKED_ICE, 500, "&bCold"),
            new Item("ti_clutch", "title", "&eClutch", Material.TOTEM_OF_UNDYING, 600, "&eClutch"),
            new Item("ti_menace", "title", "&5Menace", Material.WITHER_ROSE, 800, "&5Menace"),
            new Item("ti_lover", "title", "&dLover", Material.POPPY, 800, "&dLover not a Fighter"),
            new Item("ti_evade", "title", "&cEvade &fFan", Material.RED_BANNER, 1000, "&cEvade &fFan"),
            new Item("ti_rich", "title", "&6&lRich", Material.GOLD_BLOCK, 2500, "&6&lRich"),
            // Winter event (1.61.0): price 0 = can't be bought, only unwrapped from Presents (/winter)
            new Item("w_frost", "killmsg", "&bFrostbite", Material.BLUE_ICE, 0, "&c{v} &7was frozen solid by &a{k}"),
            new Item("w_snow", "trail", "&fSnowfall", Material.SNOWBALL, 0, "snow"),
            new Item("w_icicle", "trail", "&bIcicles", Material.PACKED_ICE, 0, "icicle"),
            new Item("w_jolly", "title", "&c&lJ&a&lo&c&ll&a&ll&c&ly", Material.CAKE, 0, "&c&lJ&a&lo&c&ll&a&ll&c&ly"),
            new Item("w_snowed", "title", "&fSnowed In", Material.SNOW_BLOCK, 0, "&fSnowed &bIn"));

    static Item item(String id) {
        for (Item i : ITEMS) if (i.id().equals(id)) return i;
        return null;
    }

    private final KpPlus pl;
    /** Projectiles with a trail, and whose trail it is. */
    private final Map<Projectile, Object[]> flying = new HashMap<>();

    KpCosmeticShop(KpPlus pl) {
        this.pl = pl;
        Bukkit.getScheduler().runTaskTimer(pl.hcf, this::trailTick, 2L, 2L);
    }

    boolean owns(UUID u, Item it) {
        return pl.data.getBoolean(pl.k(u, "own." + it.id()), false);
    }

    String ownedTitle(UUID u, String id) {
        Item it = item(id);
        return it != null && it.type().equals("title") && owns(u, it) ? it.value() : null;
    }

    private String selected(UUID u, String type) {
        String id = pl.data.getString(pl.k(u, "use." + type));
        Item it = id == null ? null : item(id);
        return it != null && owns(u, it) ? it.value() : null;
    }

    /** KitPvp.died(): the killer's chosen kill line, or null for the normal one. hp: the killer's hearts left. */
    String killLine(UUID killer, String k, String v, String hp) {
        String t = selected(killer, "killmsg");
        return t == null ? null : t.replace("{k}", k).replace("{v}", v) + " &7(&c" + hp + "❤&7)";
    }

    // ================================================================ menus

    void open(Player p) {
        UUID u = p.getUniqueId();
        KpPlus.Menu m = new KpPlus.Menu(36, "&8Cosmetics");
        KpPlus.frame(m);
        m.set(4, KpPlus.named(Material.SUNFLOWER, 1, "&e&lYour coins: &f" + pl.ex.coins(u), "&7Everything here is cosmetic only.", "&7Earn coins from kills, quests and events."), null);
        m.set(19, KpPlus.named(Material.NETHER_STAR, 1, "&c&lKill effects", "&7Unlocked by KitPvP level.", "&eClick to open"), () -> pl.ex.openCosmetics(p));
        m.set(21, KpPlus.named(Material.PAPER, 1, "&f&lKill messages", "&7Your line in chat when you get a kill.", "&eClick to open"), () -> openType(p, "killmsg"));
        m.set(23, KpPlus.named(Material.SPECTRAL_ARROW, 1, "&b&lProjectile trails", "&7Behind your arrows, pearls and splash potions.", "&eClick to open"), () -> openType(p, "trail"));
        m.set(25, KpPlus.named(Material.NAME_TAG, 1, "&e&lTitles", "&7Earned from achievements or bought here.", "&eClick to open"), () -> openType(p, "title"));
        m.set(31, KpPlus.named(Material.BARRIER, 1, "&cClose"), p::closeInventory);
        p.openInventory(m.inv);
    }

    void openType(Player p, String type) {
        UUID u = p.getUniqueId();
        String head = switch (type) {
            case "killmsg" -> "Kill messages";
            case "trail" -> "Projectile trails";
            default -> "Titles";
        };
        KpPlus.Menu m = new KpPlus.Menu(45, "&8" + head);
        KpPlus.frame(m);
        m.set(4, KpPlus.named(Material.SUNFLOWER, 1, "&e&lYour coins: &f" + pl.ex.coins(u), "&7Bought once, yours for good."), null);
        String use = pl.data.getString(pl.k(u, type.equals("title") ? "title" : "use." + type));
        if (type.equals("title") && use != null && use.startsWith("shop:")) use = use.substring(5);
        int s = 10;
        for (Item it : ITEMS) {
            if (!it.type().equals(type)) continue;
            boolean own = owns(u, it), on = it.id().equals(use);
            List<String> lore = new ArrayList<>();
            if (type.equals("killmsg")) lore.add(it.value().replace("{k}", p.getName()).replace("{v}", "Steve") + " &7(&c7.5❤&7)");
            if (type.equals("title")) lore.add("&8[" + it.value() + "&8] &f" + p.getName() + "&7: gg");
            if (type.equals("trail")) lore.add("&7Follows your arrows, pearls and splash potions.");
            lore.add("");
            lore.add(own ? (on ? "&a&lIN USE &8• &eclick to take off" : "&eClick to use")
                    : it.price() <= 0 ? "&bWinter event reward only &8• &7/winter" : "&7Price: &e" + it.price() + " coins &8• &eclick to buy");
            final String cur = use;
            m.set(s, KpPlus.named(own ? it.icon() : Material.GRAY_DYE, 1, it.name() + (on ? " &a&l(ON)" : ""), lore.toArray(new String[0])), () -> click(p, it, cur));
            s += s % 9 == 7 ? 3 : 1;
        }
        m.set(36, KpPlus.named(Material.ARROW, 1, "&7Back"), () -> open(p));
        m.set(40, KpPlus.named(Material.BARRIER, 1, "&cClose"), p::closeInventory);
        p.openInventory(m.inv);
    }

    private void click(Player p, Item it, String cur) {
        UUID u = p.getUniqueId();
        String slot = it.type().equals("title") ? "title" : "use." + it.type();
        if (!owns(u, it)) {
            if (it.price() <= 0) {
                EvadeHCF.bad(p, "That's a Winter event reward: it comes out of Presents (&f/winter&c), it can't be bought.");
                return;
            }
            if (pl.ex.coins(u) < it.price()) {
                EvadeHCF.bad(p, "You need &f" + it.price() + " coins &cfor that (you have " + pl.ex.coins(u) + ").");
                return;
            }
            pl.ex.addCoins(u, -it.price());
            pl.ex.save();
            pl.data.set(pl.k(u, "own." + it.id()), true);
            pl.data.set(pl.k(u, slot), it.type().equals("title") ? "shop:" + it.id() : it.id());
            pl.save();
            pl.refreshChat(u);
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f);
            EvadeHCF.msg(p, "Bought " + it.name() + " &7for &e" + it.price() + " coins&7. It's on now.");
        } else {
            boolean on = it.id().equals(cur);
            pl.data.set(pl.k(u, slot), on ? null : it.type().equals("title") ? "shop:" + it.id() : it.id());
            pl.save();
            pl.refreshChat(u);
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
        }
        openType(p, it.type());
    }

    // ================================================================ trails

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLaunch(ProjectileLaunchEvent e) {
        Projectile pr = e.getEntity();
        if (!(pr.getShooter() instanceof Player p) || !KitPvp.realm(p.getWorld()) || !pl.kp.in(p)) return;
        if (!(pr instanceof AbstractArrow || pr instanceof EnderPearl || pr instanceof ThrownPotion)) return;
        String t = selected(p.getUniqueId(), "trail");
        if (t == null) return;
        flying.put(pr, new Object[]{p.getUniqueId(), t, System.currentTimeMillis()});
    }

    private static final Particle.DustOptions RED = new Particle.DustOptions(Color.fromRGB(220, 20, 20), 1.0f);
    private static final Color[] RAINBOW = {Color.RED, Color.ORANGE, Color.YELLOW, Color.LIME, Color.AQUA, Color.BLUE, Color.PURPLE};

    private void trailTick() {
        if (flying.isEmpty()) return;
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<Projectile, Object[]>> it = flying.entrySet().iterator();
        while (it.hasNext()) {
            var en = it.next();
            Projectile pr = en.getKey();
            long at = (long) en.getValue()[2];
            if (!pr.isValid() || now - at > 8000 || pr instanceof AbstractArrow a && a.isInBlock()) {
                it.remove();
                continue;
            }
            UUID owner = (UUID) en.getValue()[0];
            String t = (String) en.getValue()[1];
            Location l = pr.getLocation();
            for (Player v : pr.getWorld().getPlayers()) {
                if (v.getLocation().distanceSquared(l) > 64 * 64) continue;
                if (!v.getUniqueId().equals(owner) && !pl.wants(v, "trails")) continue;
                draw(v, t, l, now);
            }
        }
    }

    private static void draw(Player v, String t, Location l, long now) {
        switch (t) {
            case "crit" -> v.spawnParticle(Particle.CRIT, l, 3, 0.05, 0.05, 0.05, 0.02);
            case "flame" -> v.spawnParticle(Particle.FLAME, l, 2, 0.03, 0.03, 0.03, 0.005);
            case "notes" -> v.spawnParticle(Particle.NOTE, l, 1, 0.1, 0.1, 0.1, 1);
            case "cherry" -> v.spawnParticle(Particle.CHERRY_LEAVES, l, 2, 0.1, 0.1, 0.1, 0);
            case "soul" -> v.spawnParticle(Particle.SOUL_FIRE_FLAME, l, 2, 0.03, 0.03, 0.03, 0.005);
            case "endrod" -> v.spawnParticle(Particle.END_ROD, l, 1, 0.02, 0.02, 0.02, 0.005);
            case "snow" -> v.spawnParticle(Particle.SNOWFLAKE, l, 2, 0.08, 0.08, 0.08, 0.005);
            case "icicle" -> v.spawnParticle(Particle.ITEM_SNOWBALL, l, 2, 0.05, 0.05, 0.05, 0);
            case "evade" -> v.spawnParticle(Particle.DUST, l, 3, 0.06, 0.06, 0.06, 0, RED);
            case "rainbow" -> v.spawnParticle(Particle.DUST, l, 3, 0.06, 0.06, 0.06, 0,
                    new Particle.DustOptions(RAINBOW[(int) (now / 120 % RAINBOW.length)], 1.0f));
            default -> {
            }
        }
    }
}
