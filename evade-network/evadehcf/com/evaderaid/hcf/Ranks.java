package com.evaderaid.hcf;

import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.*;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.util.Vector;

import java.io.File;
import java.util.*;

/**
 * Playtime ranks across the whole network (hub, HCF and KitPvP share one playtime). Earned only, never sold,
 * and cosmetic only: chat tags, chat colours and gradients, name styles, hub trails, hub double jump and flight,
 * kill effects, join greetings and fanfares. No kits, no items, no gameplay edge.
 */
final class Ranks implements Listener, CommandExecutor {
    record Tier(int level, String name, String tag, long hours, Material icon, String greet, String perks) {
    }

    static final List<Tier> TIERS = List.of(
            new Tier(1, "Rookie", "&8[&7Rookie&8]", 3, Material.COPPER_INGOT,
                    "&7{name} &8joined. &8(&7Rookie&8)", "Rookie tag, 2 chat colours, join greeting"),
            new Tier(2, "Regular", "&8[&aRegular&8]", 24, Material.IRON_INGOT,
                    "&a{name} &7is back. &8(&aRegular&8)", "Regular tag, 2 more colours, 2 hub trails"),
            new Tier(3, "Dedicated", "&8[&eDedicated&8]", 24 * 3, Material.GOLD_INGOT,
                    "&eDedicated &f{name} &7has joined.", "Italic name, 2 more colours, 2 more trails"),
            new Tier(4, "Veteran", "&8[&b&lVeteran&8]", 24 * 7, Material.DIAMOND,
                    "&b&lVeteran &f{name} &7has joined the network.", "Bold name, hub double jump, kill effect, more trails"),
            new Tier(5, "Elite", "&8[&2&lElite&8]", 24 * 14, Material.EMERALD,
                    "&2&lElite &a{name} &7steps in.", "Bold italic name, first gradient, more trails and kill effects"),
            new Tier(6, "Legend", "&8[&6&l✦ Legend&8]", 24 * 30, Material.NETHERITE_INGOT,
                    "&6&l✦ Legend &e&l{name} &6&lhas arrived! ✦", "Hub flight, join fanfare, lightning kills, gold gradient"),
            new Tier(7, "Mythic", "&8[&d&l✧ Mythic&8]", 24 * 45, Material.AMETHYST_CLUSTER,
                    "&d&l✧ Mythic &f&l{name} &d&lhas entered. ✧", "Mythic gradients, soul kills, witch and glow trails"),
            new Tier(8, "Immortal", "&8[&c&l☠ Immortal&8]", 24 * 60, Material.NETHER_STAR,
                    "&c&l☠ Immortal &f&l{name} &c&lhas returned. ☠", "Evade red gradient, Evade trail, firework kills"),
            new Tier(9, "Eternal", "&4&l✦ &c&lETERNAL &4&l✦", 24 * 180, Material.DRAGON_EGG,
                    "&4&l✦ &c&lETERNAL &f&l{name} &c&lIS HERE &4&l✦", "Rainbow chat, rainbow trail, Evade helix kills"));

    /** A chat colour: id, name, icon, the tier that unlocks it, and one colour, two (a gradient) or none (rainbow). */
    record Hue(String id, String name, Material icon, int tier, int... rgb) {
    }

    /** Tier of cosmetics that only the store unlocks. */
    static final int STORE = 99;

    static final List<Hue> HUES = List.of(
            new Hue("white", "&fWhite", Material.WHITE_WOOL, 0, 0xFFFFFF),
            new Hue("gray", "&7Gray", Material.LIGHT_GRAY_WOOL, 1, 0xAAAAAA),
            new Hue("green", "&aGreen", Material.LIME_WOOL, 1, 0x55FF55),
            new Hue("aqua", "&bAqua", Material.LIGHT_BLUE_WOOL, 2, 0x55FFFF),
            new Hue("yellow", "&eYellow", Material.YELLOW_WOOL, 2, 0xFFFF55),
            new Hue("gold", "&6Gold", Material.ORANGE_WOOL, 3, 0xFFAA00),
            new Hue("pink", "&dPink", Material.PINK_WOOL, 3, 0xFF55FF),
            new Hue("red", "&cRed", Material.RED_WOOL, 4, 0xFF5555),
            new Hue("teal", "&3Teal", Material.CYAN_WOOL, 4, 0x00AAAA),
            new Hue("purple", "&5Purple", Material.PURPLE_WOOL, 5, 0xAA00AA),
            new Hue("forest", "&2Forest", Material.GREEN_WOOL, 5, 0x00AA00),
            new Hue("ocean", "&bOcean &3gradient", Material.PRISMARINE_CRYSTALS, 5, 0x55FFFF, 0x1E6BFF),
            new Hue("sunset", "&6Sunset &egradient", Material.HONEYCOMB, 6, 0xFFD23B, 0xFF5E3B),
            new Hue("toxic", "&aToxic &2gradient", Material.SLIME_BALL, 7, 0xB6FF3B, 0x1FA34A),
            new Hue("candy", "&dCandy &5gradient", Material.AMETHYST_SHARD, 7, 0xFF7AE6, 0x9B5CFF),
            new Hue("evade", "&cEvade &4gradient", Material.REDSTONE, 8, 0xFF3B3B, 0x8B0000),
            new Hue("rainbow", "&cR&6a&ei&an&bb&do&5w", Material.PRISMARINE_SHARD, 9),
            // 1.62.0: store-only (tier STORE): EvadeNetwork.com cosmetics, unlocked through StorePerks
            new Hue("inferno", "&eInferno &6gra&cdient", Material.MAGMA_CREAM, STORE, 0xFFD54A, 0xFF6A00, 0xE11D2E),
            new Hue("frost", "&fFrost &bgra&9dient", Material.BLUE_ICE, STORE, 0xFFFFFF, 0x7FE7FF, 0x3A7BFF));

    record Style(String id, String name, Material icon, int tier, boolean bold, boolean italic, boolean underline) {
    }

    static final List<Style> STYLES = List.of(
            new Style("plain", "&fPlain name", Material.PAPER, 0, false, false, false),
            new Style("italic", "&f&oItalic name", Material.FEATHER, 3, false, true, false),
            new Style("bold", "&f&lBold name", Material.ANVIL, 4, true, false, false),
            new Style("bolditalic", "&f&l&oBold italic name", Material.BLAZE_ROD, 5, true, true, false),
            new Style("underline", "&f&l&nBold underlined name", Material.GOLDEN_HELMET, 6, true, false, true));

    /** A hub trail: shown behind you while you walk in the hub only. */
    record Trail(String id, String name, Material icon, int tier, Particle particle) {
    }

    static final List<Trail> TRAILS = List.of(
            new Trail("none", "&7No trail", Material.BARRIER, 0, null),
            new Trail("green", "&aHappy Sparks", Material.EMERALD, 2, Particle.HAPPY_VILLAGER),
            new Trail("notes", "&dMusic Notes", Material.NOTE_BLOCK, 2, Particle.NOTE),
            new Trail("hearts", "&cHearts", Material.POPPY, 3, Particle.HEART),
            new Trail("crit", "&fCrits", Material.IRON_SWORD, 3, Particle.CRIT),
            new Trail("flame", "&6Flames", Material.BLAZE_POWDER, 4, Particle.FLAME),
            new Trail("enchant", "&bRunes", Material.ENCHANTING_TABLE, 4, Particle.ENCHANT),
            new Trail("cherry", "&dCherry Petals", Material.CHERRY_SAPLING, 5, Particle.CHERRY_LEAVES),
            new Trail("endrod", "&fStarlight", Material.END_ROD, 5, Particle.END_ROD),
            new Trail("soul", "&3Soul Fire", Material.SOUL_LANTERN, 6, Particle.SOUL_FIRE_FLAME),
            new Trail("totem", "&eTotem Magic", Material.TOTEM_OF_UNDYING, 6, Particle.TOTEM_OF_UNDYING),
            new Trail("witch", "&5Witchcraft", Material.CAULDRON, 7, Particle.WITCH),
            new Trail("glow", "&bGlow", Material.GLOW_INK_SAC, 7, Particle.GLOW),
            new Trail("evade", "&cEvade Red", Material.REDSTONE_BLOCK, 8, Particle.DUST),
            new Trail("rainbow", "&cR&6a&ei&an&bb&do&5w", Material.BEACON, 9, Particle.DUST),
            new Trail("ender", "&5Ender Swirl", Material.ENDER_PEARL, STORE, Particle.PORTAL),
            new Trail("sparks", "&eSparks", Material.LIGHTNING_ROD, STORE, Particle.ELECTRIC_SPARK));

    record KillFx(String id, String name, Material icon, int tier) {
    }

    static final List<KillFx> KILLS = List.of(
            new KillFx("none", "&7No kill effect", Material.BARRIER, 0),
            new KillFx("hearts", "&cHeart Burst", Material.RED_DYE, 4),
            new KillFx("blood", "&4Blood Splash", Material.REDSTONE_BLOCK, 5),
            new KillFx("flame", "&6Flame Burst", Material.BLAZE_POWDER, 5), // guide EvadeCosmetics "flame"
            new KillFx("lightning", "&eLightning", Material.LIGHTNING_ROD, 6),
            new KillFx("soul", "&3Soul Release", Material.SOUL_SAND, 7),
            new KillFx("firework", "&6Firework Burst", Material.FIREWORK_ROCKET, 8),
            new KillFx("helix", "&cEvade Helix", Material.NETHER_STAR, 9),
            new KillFx("shatter", "&bShatter", Material.GLASS, STORE),
            new KillFx("tornado", "&7Tornado", Material.GRAY_DYE, STORE),
            new KillFx("sigil", "&cEvade Sigil", Material.RED_CANDLE, STORE));

    static final int JUMP = 4, FLY = 6, FANFARE = 6;

    private final EvadeHCF hcf;
    private final File file;
    private final YamlConfiguration data;
    private final Map<UUID, Location> lastPos = new HashMap<>();
    private final Set<UUID> jumped = new HashSet<>();
    private int tick;

    Ranks(EvadeHCF hcf) {
        this.hcf = hcf;
        file = new File(hcf.getDataFolder(), "ranks.yml");
        data = YamlConfiguration.loadConfiguration(file);
        GRANTS.clear();
        var gs = data.getConfigurationSection("grants");
        if (gs != null) for (String k : gs.getKeys(false)) GRANTS.put(k.toLowerCase(Locale.ROOT), gs.getInt(k));
        Bukkit.getScheduler().runTaskTimer(hcf, this::trails, 40L, 2L);
    }

    // ================================================================ tiers

    /** Ranks given by the owner with /rank grant, by lower-case player name. */
    static final Map<String, Integer> GRANTS = new HashMap<>();

    /** Minutes spent AFK (5+ minutes without moving, looking round, chatting or using a command). They don't count toward ranks. */
    static final Map<UUID, Integer> AFK = new HashMap<>();
    static final Map<UUID, Long> ACTIVE = new HashMap<>();
    static final long AFK_AFTER_MS = 300_000L;

    /** Playtime that counts for ranks, in minutes: the game's own playtime minus time spent AFK. */
    static long activeMinutes(Player p) {
        return Math.max(0, p.getStatistic(Statistic.PLAY_ONE_MINUTE) / 20L / 60L - AFK.getOrDefault(p.getUniqueId(), 0));
    }

    static long hours(Player p) {
        long h = activeMinutes(p) / 60L;
        Integer g = GRANTS.get(p.getName().toLowerCase(Locale.ROOT));
        if (g != null && g > 0 && g <= TIERS.size()) h = Math.max(h, TIERS.get(g - 1).hours());
        return h;
    }

    static long minutes(Player p) {
        return activeMinutes(p);
    }

    private void loadAfk(Player p) {
        AFK.putIfAbsent(p.getUniqueId(), data.getInt(key(p, "afk"), 0));
        ACTIVE.putIfAbsent(p.getUniqueId(), System.currentTimeMillis());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoinAfk(PlayerJoinEvent e) {
        ACTIVE.put(e.getPlayer().getUniqueId(), System.currentTimeMillis());
        loadAfk(e.getPlayer());
    }

    @EventHandler(ignoreCancelled = true)
    public void onActiveMove(PlayerMoveEvent e) {
        var f = e.getFrom();
        var to = e.getTo();
        if (f.getYaw() != to.getYaw() || f.getPitch() != to.getPitch() || f.getBlockX() != to.getBlockX() || f.getBlockZ() != to.getBlockZ())
            ACTIVE.put(e.getPlayer().getUniqueId(), System.currentTimeMillis());
    }

    @EventHandler
    public void onActiveCmd(org.bukkit.event.player.PlayerCommandPreprocessEvent e) {
        ACTIVE.put(e.getPlayer().getUniqueId(), System.currentTimeMillis());
    }

    static Tier tier(Player p) {
        return tierFor(hours(p));
    }

    static Tier tierFor(long hours) {
        Tier best = null;
        for (Tier t : TIERS) if (hours >= t.hours()) best = t;
        return best;
    }

    static Tier next(Player p) {
        long h = hours(p);
        for (Tier t : TIERS) if (h < t.hours()) return t;
        return null;
    }

    static int level(Player p) {
        Tier t = tier(p);
        return t == null ? 0 : t.level();
    }

    private String key(Player p, String k) {
        return "players." + p.getUniqueId() + "." + k;
    }

    private String str(Player p, String k, String def) {
        return data.getString(key(p, k), def);
    }

    private boolean flag(Player p, String k, boolean def) {
        return data.getBoolean(key(p, k), def);
    }

    private void set(Player p, String k, Object v) {
        data.set(key(p, k), v);
        save();
    }

    /** Unlocked by playtime, or by the store (StorePerks). kind: hue, style, trail, kill. */
    boolean ok(Player p, String kind, String id, int tier) {
        if (tier <= level(p)) return true;
        return hcf.storePerks != null && hcf.storePerks.unlocks(p, kind, id);
    }

    Hue hue(Player p) {
        String id = str(p, "color", "white");
        for (Hue h : HUES) if (h.id().equals(id) && ok(p, "hue", h.id(), h.tier())) return h;
        return HUES.get(0);
    }

    Style style(Player p) {
        int lv = level(p);
        String id = str(p, "style", null);
        if (id == null) { // default: bold from Veteran, like before
            Style best = STYLES.get(0);
            for (Style s : STYLES) if ((s.tier() <= lv && s.tier() <= 4) || (s.id().equals("bold") && ok(p, "style", "bold", s.tier()))) best = s;
            return best;
        }
        for (Style s : STYLES) if (s.id().equals(id) && ok(p, "style", s.id(), s.tier())) return s;
        return STYLES.get(0);
    }

    Trail trail(Player p) {
        String id = str(p, "trail", "none");
        for (Trail t : TRAILS) if (t.id().equals(id) && ok(p, "trail", t.id(), t.tier())) return t;
        return TRAILS.get(0);
    }

    KillFx killFx(Player p) {
        String id = str(p, "killfx", null);
        int lv = level(p);
        if (id == null) {
            KillFx best = KILLS.get(0);
            for (KillFx k : KILLS) if (k.tier() <= lv && k.tier() < STORE) best = k;
            return best;
        }
        for (KillFx k : KILLS) if (k.id().equals(id) && ok(p, "kill", k.id(), k.tier())) return k;
        return KILLS.get(0);
    }

    /** The tag shown in chat, or "". 0 = your best tag, -1 = off, n = the tag of tier n. */
    String tag(Player p) {
        int lv = level(p);
        if (lv == 0) return "";
        int pick = data.getInt(key(p, "tag"), 0);
        if (pick < 0) return "";
        if (pick == 0 || pick > lv) return TIERS.get(lv - 1).tag();
        return TIERS.get(pick - 1).tag();
    }

    // ================================================================ chat

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        Player p = e.getPlayer();
        ACTIVE.put(p.getUniqueId(), System.currentTimeMillis());
        StorePerks sp = hcf.storePerks;
        boolean store = sp != null && sp.any(p);
        if (level(p) == 0 && !store) return;
        String storeTag = store ? sp.prefix(p) : "";
        int nameRgb = store ? sp.nameColour(p) : -1;
        String nick = store ? sp.nick(p) : null;
        String tag = (storeTag + (storeTag.isEmpty() || tag(p).isEmpty() ? "" : " ") + tag(p)).trim();
        Hue hue = hue(p);
        Style st = style(p);
        String plain = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(e.message());
        Component msg = hue.id().equals("white") ? e.message()
                : paint(plain, hue.rgb());
        ChatRenderer old = e.renderer();
        e.renderer((source, name, message, viewer) -> {
            Component n = name;
            if (nick != null) n = Component.text("~" + nick).hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(EvadeHCF.c("&7Real name: &f" + p.getName())));
            if (nameRgb >= 0) n = n.color(TextColor.color(nameRgb));
            if (st.bold()) n = n.decorate(TextDecoration.BOLD);
            if (st.italic()) n = n.decorate(TextDecoration.ITALIC);
            if (st.underline()) n = n.decorate(TextDecoration.UNDERLINED);
            Component out = old.render(source, n, msg, viewer);
            return tag.isEmpty() ? out : EvadeHCF.c(tag + " ").append(out);
        });
    }

    /** Colour text: one colour, a two-stop gradient, or a rainbow when no colours are given. */
    static Component paint(String s, int... rgb) {
        if (rgb.length == 1) return Component.text(s, TextColor.color(rgb[0]));
        var b = Component.text();
        int n = Math.max(1, s.codePointCount(0, s.length()) - 1), i = 0;
        for (int off = 0; off < s.length(); ) {
            int cp = s.codePointAt(off);
            float f = i++ / (float) n;
            TextColor c;
            if (rgb.length == 0) {
                java.awt.Color h = java.awt.Color.getHSBColor(f * 0.85f, 0.85f, 1f);
                c = TextColor.color(h.getRed(), h.getGreen(), h.getBlue());
            } else if (rgb.length == 2) c = TextColor.lerp(f, TextColor.color(rgb[0]), TextColor.color(rgb[1]));
            else { // 3+ stops: lerp inside the stretch f falls in
                float pos = f * (rgb.length - 1);
                int seg = Math.min(rgb.length - 2, (int) pos);
                c = TextColor.lerp(pos - seg, TextColor.color(rgb[seg]), TextColor.color(rgb[seg + 1]));
            }
            b.append(Component.text(new String(Character.toChars(cp)), c));
            off += Character.charCount(cp);
        }
        return b.build();
    }

    // ================================================================ join greeting, fanfare and rank-ups

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(hcf, () -> {
            if (!p.isOnline()) return;
            record(p);
            Tier t = tier(p);
            int seen = data.getInt(key(p, "seen"), 0);
            String storeJoin = hcf.storePerks == null ? null : hcf.storePerks.joinMessage(p);
            if ((t != null || storeJoin != null) && flag(p, "greet", true)) {
                String g = storeJoin != null ? storeJoin : t.greet().replace("{name}", p.getName());
                for (Player o : Bukkit.getOnlinePlayers()) if (o != p) o.sendMessage(EvadeHCF.c(g));
            }
            if (t != null) {
                Tier n = next(p);
                p.sendMessage(EvadeHCF.c("&7Welcome back, &f" + p.getName() + "&7. Playtime rank: " + t.tag() + "&7. "
                        + (n == null ? "&cYou hold the highest rank." : "&f" + fmt(n.hours() - hours(p)) + " &7to " + n.tag() + "&7.") + " &f/rank"));
            }
            if (t != null && t.level() >= FANFARE && flag(p, "fanfare", true)) fanfare(p);
            if (t != null && t.level() > seen) rankUp(p, t);
            hubPerks(p);
        }, 30L);
    }

    void fanfare(Player p) {
        Location l = p.getLocation().add(0, 1, 0);
        World w = p.getWorld();
        w.spawnParticle(Particle.TOTEM_OF_UNDYING, l, 60, 0.6, 1, 0.6, 0.4);
        w.spawnParticle(Particle.FIREWORK, l.clone().add(0, 1.5, 0), 40, 0.3, 0.3, 0.3, 0.15);
        for (Player o : w.getPlayers())
            if (o.getLocation().distanceSquared(l) < 64 * 64) o.playSound(l, Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, 0.8f, 1f);
        p.playSound(l, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.5f, 1.4f);
    }

    void rankUp(Player p, Tier t) {
        set(p, "seen", t.level());
        p.showTitle(net.kyori.adventure.title.Title.title(EvadeHCF.c(t.tag()), EvadeHCF.c("&7New playtime rank! &f/rank &7to see your perks")));
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1f);
        fanfare(p);
        Bukkit.broadcast(EvadeHCF.c("&c&lEVADE &8» &f" + p.getName() + " &7reached " + t.tag() + " &7with &f" + fmt(t.hours()) + " &7of playtime!"));
        p.sendMessage(EvadeHCF.c("&7Unlocked: &f" + t.perks() + "&7. Open &f/rank &7to use them."));
        // EvadeDiscord posts it in Discord's #milestones (does nothing without EvadeDiscord)
        if (Bukkit.getPluginManager().isPluginEnabled("EvadeDiscord"))
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "evadediscord milestone " + p.getName() + " **" + t.name() + "** with " + fmt(t.hours()) + " of playtime");
        // a one-off KitPvP crate key for every rank reached by playtime (earned, never sold)
        try {
            long real = activeMinutes(p) / 60L;
            // only for playtime really played: a staff /rank grant pays no key
            if (real >= t.hours() && hcf.kitpvp != null && hcf.kitpvp.extras != null) {
                KpExtras.Key k = t.level() >= 7 ? KpExtras.Key.LEGENDARY : t.level() >= 5 ? KpExtras.Key.EPIC : t.level() >= 3 ? KpExtras.Key.RARE : KpExtras.Key.COMMON;
                hcf.kitpvp.extras.giveKey(p.getUniqueId(), k, 1);
                p.sendMessage(EvadeHCF.c("&7Rank reward: &f1 " + k.name().charAt(0) + k.name().substring(1).toLowerCase() + " Key &7for the KitPvP crates."));
            }
        } catch (Throwable ignored) {
        }
    }

    private void record(Player p) {
        data.set(key(p, "name"), p.getName());
        data.set(key(p, "minutes"), minutes(p));
    }

    /** Called every minute: catch rank-ups while online and keep the leaderboard fresh. */
    void tick() {
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            loadAfk(p);
            if (now - ACTIVE.getOrDefault(p.getUniqueId(), now) >= AFK_AFTER_MS) {
                int a = AFK.merge(p.getUniqueId(), 1, Integer::sum);
                data.set(key(p, "afk"), a);
            }
            record(p);
            Tier t = tier(p);
            if (t != null && t.level() > data.getInt(key(p, "seen"), 0)) rankUp(p, t);
        }
        save();
    }

    // ================================================================ hub trails, double jump and flight

    /** Trails show in the hub, HCF spawn and the KitPvP island (1.62.0; never in fights). */
    private boolean trailZone(Player p) {
        if (inHub(p)) return true;
        Location l = p.getLocation();
        if (hcf.inMap(l) && hcf.overworld(l) && hcf.inSafezone(l) && !hcf.tagged(p)) return true;
        return hcf.kitpvp != null && hcf.kitpvp.safe(l);
    }

    private static boolean inHub(Player p) {
        return Hub.WORLD.equals(p.getWorld().getName());
    }

    private void trails() {
        tick++;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!trailZone(p) || p.getGameMode() == GameMode.SPECTATOR) {
                lastPos.remove(p.getUniqueId());
                continue;
            }
            Location now = p.getLocation();
            Location was = lastPos.put(p.getUniqueId(), now);
            if (was == null || was.getWorld() != now.getWorld() || was.distanceSquared(now) < 0.004) continue;
            Trail t = trail(p);
            if (t.particle() == null) continue;
            Location at = now.clone().add(0, 0.15, 0);
            try {
                switch (t.id()) {
                    case "evade" -> p.getWorld().spawnParticle(Particle.DUST, at, 4, 0.2, 0.05, 0.2, 0,
                            new Particle.DustOptions(Color.fromRGB(tick % 4 < 2 ? 0xFF3B3B : 0x8B0000), 1.2f));
                    case "rainbow" -> {
                        java.awt.Color c = java.awt.Color.getHSBColor((tick % 60) / 60f, 1f, 1f);
                        p.getWorld().spawnParticle(Particle.DUST, at, 4, 0.2, 0.05, 0.2, 0,
                                new Particle.DustOptions(Color.fromRGB(c.getRed(), c.getGreen(), c.getBlue()), 1.3f));
                    }
                    case "notes" -> p.getWorld().spawnParticle(Particle.NOTE, at.add(0, 1.9, 0), 1, 0.3, 0.1, 0.3, 1);
                    case "ender" -> p.getWorld().spawnParticle(Particle.PORTAL, at.clone().add(0, 0.6, 0), 6, 0.25, 0.4, 0.25, 0.3);
                    case "sparks" -> {
                        p.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, at, 3, 0.2, 0.05, 0.2, 0.02);
                        if (tick % 4 == 0) p.getWorld().spawnParticle(Particle.WAX_OFF, at, 1, 0.2, 0.05, 0.2, 0);
                    }
                    case "hearts" -> {
                        if (tick % 3 == 0) p.getWorld().spawnParticle(Particle.HEART, at.add(0, 0.3, 0), 1, 0.25, 0.1, 0.25, 0);
                    }
                    default -> p.getWorld().spawnParticle(t.particle(), at, 3, 0.2, 0.05, 0.2, 0.01);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private String move(Player p) {
        int lv = level(p);
        return str(p, "move", lv >= FLY ? "fly" : lv >= JUMP ? "jump" : "off");
    }

    /** Set double jump / flight for a player in the hub. Called by the hub on arrival. */
    void hubPerks(Player p) {
        if (!inHub(p) || p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) return;
        int lv = level(p);
        String mode = move(p);
        boolean fly = mode.equals("fly") && lv >= FLY, jump = mode.equals("jump") && lv >= JUMP;
        p.setAllowFlight(fly || jump);
        if (!fly) p.setFlying(false);
    }

    @EventHandler(ignoreCancelled = true)
    public void onToggleFlight(PlayerToggleFlightEvent e) {
        Player p = e.getPlayer();
        if (!inHub(p) || p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR || !e.isFlying()) return;
        int lv = level(p);
        String mode = move(p);
        if (mode.equals("fly") && lv >= FLY) return;
        e.setCancelled(true);
        p.setFlying(false);
        p.setAllowFlight(false);
        if (!mode.equals("jump") || lv < JUMP) return;
        jumped.add(p.getUniqueId());
        Vector v = p.getLocation().getDirection().setY(0).normalize().multiply(1.1).setY(0.85);
        p.setVelocity(v);
        p.getWorld().spawnParticle(Particle.CLOUD, p.getLocation(), 12, 0.3, 0.05, 0.3, 0.02);
        p.playSound(p.getLocation(), Sound.ENTITY_BREEZE_JUMP, 0.7f, 1.2f);
    }

    @SuppressWarnings("deprecation")
    @EventHandler(ignoreCancelled = true)
    public void onLand(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (!jumped.contains(p.getUniqueId())) return;
        if (!inHub(p)) {
            jumped.remove(p.getUniqueId());
            return;
        }
        if (p.isOnGround()) {
            jumped.remove(p.getUniqueId());
            hubPerks(p);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorld(PlayerChangedWorldEvent e) {
        Player p = e.getPlayer();
        jumped.remove(p.getUniqueId());
        if (Hub.WORLD.equals(e.getFrom().getName()) && !inHub(p)
                && (p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE)) {
            p.setFlying(false);
            p.setAllowFlight(false);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        lastPos.remove(e.getPlayer().getUniqueId());
        jumped.remove(e.getPlayer().getUniqueId());
        record(e.getPlayer());
    }

    // ================================================================ kill effects

    @EventHandler(priority = EventPriority.MONITOR)
    public void onKill(PlayerDeathEvent e) {
        Player v = e.getEntity(), k = v.getKiller();
        if (k == null || k == v) return;
        KillFx fx = killFx(k);
        Location l = v.getLocation().add(0, 1, 0);
        World w = l.getWorld();
        try {
            switch (fx.id()) {
                case "hearts" -> w.spawnParticle(Particle.HEART, l, 12, 0.5, 0.5, 0.5, 0);
                case "blood" -> {
                    w.spawnParticle(Particle.BLOCK, l, 80, 0.4, 0.6, 0.4, 0.1, Material.REDSTONE_BLOCK.createBlockData());
                    w.playSound(l, Sound.ENTITY_PLAYER_HURT_SWEET_BERRY_BUSH, 1f, 0.7f);
                }
                case "flame" -> {
                    w.spawnParticle(Particle.FLAME, l, 60, 0.4, 0.6, 0.4, 0.02);
                    w.playSound(l, Sound.ITEM_FIRECHARGE_USE, 0.8f, 1f);
                }
                case "lightning" -> w.strikeLightningEffect(v.getLocation());
                case "soul" -> {
                    w.spawnParticle(Particle.SOUL, l, 30, 0.4, 0.8, 0.4, 0.04);
                    w.spawnParticle(Particle.SCULK_SOUL, l, 10, 0.3, 0.5, 0.3, 0.05);
                    w.playSound(l, Sound.PARTICLE_SOUL_ESCAPE, 1.5f, 0.8f);
                }
                case "firework" -> {
                    w.spawnParticle(Particle.FIREWORK, l.clone().add(0, 0.5, 0), 70, 0.2, 0.2, 0.2, 0.25);
                    w.playSound(l, Sound.ENTITY_FIREWORK_ROCKET_LARGE_BLAST, 1f, 1f);
                }
                case "shatter" -> { // glass bursts out and tinkles
                    w.spawnParticle(Particle.BLOCK, l, 90, 0.35, 0.7, 0.35, 0.2, Material.GLASS.createBlockData());
                    w.spawnParticle(Particle.BLOCK, l, 30, 0.35, 0.7, 0.35, 0.2, Material.LIGHT_BLUE_STAINED_GLASS.createBlockData());
                    w.playSound(l, Sound.BLOCK_GLASS_BREAK, 1f, 0.9f);
                }
                case "tornado" -> { // a spinning smoke column that rises
                    Location base = v.getLocation();
                    for (int i = 0; i < 60; i++) {
                        double a = i * 0.5, yy = i * 0.06, r = 0.25 + i * 0.012;
                        w.spawnParticle(Particle.LARGE_SMOKE, base.clone().add(Math.cos(a) * r, yy, Math.sin(a) * r), 1, 0, 0.02, 0, 0.01);
                        if (i % 3 == 0) w.spawnParticle(Particle.CLOUD, base.clone().add(-Math.cos(a) * r, yy, -Math.sin(a) * r), 1, 0, 0, 0, 0.01);
                    }
                    w.playSound(l, Sound.ITEM_ELYTRA_FLYING, 0.5f, 1.6f);
                }
                case "sigil" -> { // the Evade E burns into the ground
                    Location g = v.getLocation().add(0, 0.1, 0);
                    Particle.DustOptions red = new Particle.DustOptions(Color.fromRGB(0xFF3B3B), 1.2f);
                    double[][] e5 = {{-0.6, -1}, {0.6, -1}, {-0.6, 0}, {0.3, 0}, {-0.6, 1}, {0.6, 1}};
                    for (double t = -1; t <= 1.001; t += 0.1) w.spawnParticle(Particle.DUST, g.clone().add(-0.6, 0, t), 1, 0, 0, 0, 0, red);
                    for (int k2 = 0; k2 < 6; k2 += 2)
                        for (double t = e5[k2][0]; t <= e5[k2 + 1][0] + 0.001; t += 0.1) w.spawnParticle(Particle.DUST, g.clone().add(t, 0, e5[k2][1]), 1, 0, 0, 0, 0, red);
                    w.spawnParticle(Particle.FLAME, g, 25, 0.6, 0.05, 0.9, 0.01);
                    w.playSound(l, Sound.ITEM_FIRECHARGE_USE, 0.8f, 0.7f);
                }
                case "helix" -> {
                    Particle.DustOptions red = new Particle.DustOptions(Color.fromRGB(0xFF3B3B), 1.3f);
                    Particle.DustOptions dark = new Particle.DustOptions(Color.fromRGB(0x8B0000), 1.3f);
                    for (int i = 0; i < 40; i++) {
                        double a = i * 0.45, y = i * 0.07;
                        w.spawnParticle(Particle.DUST, v.getLocation().add(Math.cos(a) * 0.8, y, Math.sin(a) * 0.8), 1, 0, 0, 0, 0, red);
                        w.spawnParticle(Particle.DUST, v.getLocation().add(-Math.cos(a) * 0.8, y, -Math.sin(a) * 0.8), 1, 0, 0, 0, 0, dark);
                    }
                    w.playSound(l, Sound.ENTITY_WITHER_SHOOT, 0.6f, 1.6f);
                }
                default -> {
                }
            }
        } catch (Throwable ignored) {
        }
    }

    // ================================================================ menus

    private static final class Menu implements InventoryHolder {
        Inventory inv;
        final Map<Integer, Runnable> actions = new HashMap<>();
        boolean main;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private static ItemStack named(Material m, String name, List<String> lore, boolean glow) {
        ItemStack it = new ItemStack(m);
        ItemMeta im = it.getItemMeta();
        im.displayName(EvadeHCF.c(name).decoration(TextDecoration.ITALIC, false));
        List<Component> l = new ArrayList<>();
        for (String s : lore) l.add(EvadeHCF.c(s).decoration(TextDecoration.ITALIC, false));
        im.lore(l);
        im.addItemFlags(ItemFlag.values());
        if (glow) im.setEnchantmentGlintOverride(true);
        it.setItemMeta(im);
        return it;
    }

    private static ItemStack named(Material m, String name, String... lore) {
        return named(m, name, List.of(lore), false);
    }

    static String fmt(long h) {
        if (h <= 0) return "0h";
        return h >= 24 ? h / 24 + "d" + (h % 24 > 0 ? " " + h % 24 + "h" : "") : h + "h";
    }

    static String bar(long have, long need) {
        int n = need <= 0 ? 20 : (int) Math.max(0, Math.min(20, have * 20 / need));
        return "&a" + "|".repeat(n) + "&8" + "|".repeat(20 - n);
    }

    private Menu frame(String title, int size) {
        Menu m = new Menu();
        m.inv = Bukkit.createInventory(m, size, EvadeHCF.c(title));
        ItemStack red = named(Material.RED_STAINED_GLASS_PANE, " "), black = named(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < size; i++) m.inv.setItem(i, i < 9 || i >= size - 9 || i % 9 == 0 || i % 9 == 8 ? red : black);
        return m;
    }

    private void put(Menu m, int slot, ItemStack it, Runnable r) {
        m.inv.setItem(slot, it);
        if (r != null) m.actions.put(slot, r);
    }

    void open(Player p) {
        Menu m = frame("&4&lPlaytime Ranks", 54);
        m.main = true;
        long h = hours(p);
        int lv = level(p);
        Tier cur = tier(p), nx = next(p);
        // your card
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta sm = (SkullMeta) head.getItemMeta();
        sm.setPlayerProfile(p.getPlayerProfile()); // the online profile already has the skin: no Mojang lookup
        sm.displayName(EvadeHCF.c("&f&l" + p.getName()).decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        long base = cur == null ? 0 : cur.hours();
        for (String s : List.of("&7Rank: " + (cur == null ? "&7None yet" : cur.tag()), "&7Playtime: &e" + fmt(h),
                nx == null ? "&cYou hold the highest rank." : "&7Next: " + nx.tag() + " &7in &f" + fmt(nx.hours() - h),
                nx == null ? "" : bar(h - base, nx.hours() - base),
                " ", "&8Earned by playing. Never sold.", "&8Cosmetic only: no kits, no edge."))
            lore.add(EvadeHCF.c(s).decoration(TextDecoration.ITALIC, false));
        sm.lore(lore);
        head.setItemMeta(sm);
        put(m, 4, head, null);
        // the rank road
        for (int i = 0; i < TIERS.size(); i++) {
            Tier t = TIERS.get(i);
            boolean got = lv >= t.level();
            List<String> l = List.of("&7Needs &f" + fmt(t.hours()) + " &7of playtime",
                    got ? "&a✔ Unlocked" : "&7Progress: " + bar(h, t.hours()) + " &e" + Math.min(100, h * 100 / t.hours()) + "%",
                    " ", "&7Perks:", "&f" + t.perks());
            put(m, 9 + i, named(got ? t.icon() : Material.GRAY_STAINED_GLASS_PANE, t.tag(), l, got && t == cur), null);
        }
        // categories
        put(m, 28, named(Material.PINK_DYE, "&d&lChat Colour", List.of("&7Now: " + hue(p).name(), "&7" + HUES.stream().filter(x -> ok(p, "hue", x.id(), x.tier())).count() + "/" + HUES.size() + " unlocked", "&eClick to change"), false), () -> openColours(p));
        put(m, 29, named(Material.NAME_TAG, "&f&lChat Tag", List.of("&7Now: " + (tag(p).isEmpty() ? "&7Off" : tag(p)), "&7Show any tag you've earned.", "&eClick to change"), false), () -> openTags(p));
        put(m, 30, named(Material.ANVIL, "&f&lName Style", List.of("&7Now: " + style(p).name(), "&eClick to change"), false), () -> openStyles(p));
        put(m, 31, named(Material.BLAZE_POWDER, "&6&lTrail", List.of("&7Now: " + trail(p).name(), "&7" + TRAILS.stream().filter(x -> ok(p, "trail", x.id(), x.tier())).count() + "/" + TRAILS.size() + " unlocked", "&7Shows behind you in the hub,", "&7HCF spawn and the KitPvP island.", "&eClick to change"), false), () -> openTrails(p));
        if (hcf.storePerks != null)
            put(m, 47, named(Material.NETHER_STAR, "&c&lStore Perks", List.of("&7Store rank, tags and join messages.", "&8Cosmetics only. Nothing changes a fight.", "&eClick to open"), false), () -> hcf.storePerks.open(p));
        put(m, 32, named(Material.IRON_SWORD, "&c&lKill Effect", List.of("&7Now: " + killFx(p).name(), "&7Plays where your victim fell.", "&7Unlocks at " + TIERS.get(JUMP - 1).tag() + "&7.", "&eClick to change"), false), () -> openKills(p));
        put(m, 33, named(Material.FEATHER, "&b&lHub Movement", List.of(moveLine(p), "&7Double jump at " + TIERS.get(JUMP - 1).tag(), "&7Flight at " + TIERS.get(FLY - 1).tag(), "&eClick to cycle"), false), () -> {
            cycleMove(p);
            open(p);
        });
        put(m, 34, named(Material.BELL, "&e&lJoin Greeting", List.of("&7Greeting: " + (flag(p, "greet", true) ? "&aOn" : "&cOff"),
                "&7Fanfare: " + (lv < FANFARE ? "&cUnlocks at " + TIERS.get(FANFARE - 1).tag() : flag(p, "fanfare", true) ? "&aOn" : "&cOff"),
                "&eLeft click: greeting", "&eRight click: fanfare"), false), null);
        put(m, 49, named(Material.GOLDEN_HELMET, "&6&lTop Playtime", List.of("&7The ten players with the most hours.", "&eClick to view"), false), () -> openTop(p));
        put(m, 53, named(Material.BARRIER, "&cClose"), p::closeInventory);
        p.openInventory(m.inv);
    }

    private String moveLine(Player p) {
        int lv = level(p);
        if (lv < JUMP) return "&7Now: &clocked";
        String mode = move(p);
        return "&7Now: " + (mode.equals("fly") && lv >= FLY ? "&aFlight" : mode.equals("jump") ? "&aDouble jump" : "&cOff");
    }

    private void cycleMove(Player p) {
        int lv = level(p);
        if (lv < JUMP) {
            EvadeHCF.bad(p, "Hub movement unlocks at " + TIERS.get(JUMP - 1).name() + ".");
            return;
        }
        String nxt = switch (move(p)) {
            case "off" -> "jump";
            case "jump" -> lv >= FLY ? "fly" : "off";
            default -> "off";
        };
        set(p, "move", nxt);
        hubPerks(p);
    }

    private String need(int tier) {
        if (tier >= STORE) return "&6Store cosmetic &8(evadenetwork.com)";
        return tier == 0 ? "&7Everyone" : "&cUnlocks at " + TIERS.get(tier - 1).tag();
    }

    private static final int[] GRID = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34};

    private void back(Menu m, Player p) {
        put(m, 45, named(Material.ARROW, "&7« Back"), () -> open(p));
    }

    private String state(boolean ok, boolean selected, int tier) {
        return ok ? (selected ? "&a✔ Selected" : "&eClick to use") : need(tier);
    }

    void openColours(Player p) {
        Menu m = frame("&4&lChat Colour", 54);
        int lv = level(p);
        Hue cur = hue(p);
        for (int i = 0; i < HUES.size() && i < GRID.length; i++) {
            Hue h = HUES.get(i);
            boolean ok = ok(p, "hue", h.id(), h.tier());
            put(m, GRID[i], named(ok ? h.icon() : Material.GRAY_DYE, h.name(), List.of(state(ok, h == cur, h.tier())), h == cur), ok ? () -> {
                set(p, "color", h.id());
                p.sendMessage(EvadeHCF.c("&7Chat colour set to " + h.name() + "&7."));
                openColours(p);
            } : null);
        }
        back(m, p);
        p.openInventory(m.inv);
    }

    void openTags(Player p) {
        Menu m = frame("&4&lChat Tag", 54);
        int lv = level(p);
        int pick = data.getInt(key(p, "tag"), 0);
        put(m, 10, named(Material.NAME_TAG, "&fBest tag &7(auto)", List.of("&7Always shows your highest rank", pick == 0 ? "&a✔ Selected" : "&eClick to use"), pick == 0), () -> {
            set(p, "tag", 0);
            openTags(p);
        });
        put(m, 11, named(Material.PAPER, "&7No tag", List.of(pick < 0 ? "&a✔ Selected" : "&eClick to hide your tag"), pick < 0), () -> {
            set(p, "tag", -1);
            openTags(p);
        });
        for (int i = 0; i < TIERS.size(); i++) {
            Tier t = TIERS.get(i);
            boolean ok = t.level() <= lv;
            put(m, GRID[i + 7], named(ok ? t.icon() : Material.GRAY_DYE, t.tag(), List.of(state(ok, pick == t.level(), t.level())), pick == t.level()),
                    ok ? () -> {
                        set(p, "tag", t.level());
                        openTags(p);
                    } : null);
        }
        back(m, p);
        p.openInventory(m.inv);
    }

    void openStyles(Player p) {
        Menu m = frame("&4&lName Style", 54);
        int lv = level(p);
        Style cur = style(p);
        for (int i = 0; i < STYLES.size(); i++) {
            Style s = STYLES.get(i);
            boolean ok = ok(p, "style", s.id(), s.tier());
            put(m, 20 + i, named(ok ? s.icon() : Material.GRAY_DYE, s.name(), List.of(state(ok, s == cur, s.tier())), s == cur),
                    ok ? () -> {
                        set(p, "style", s.id());
                        openStyles(p);
                    } : null);
        }
        back(m, p);
        p.openInventory(m.inv);
    }

    void openTrails(Player p) {
        Menu m = frame("&4&lTrail", 54);
        int lv = level(p);
        Trail cur = trail(p);
        for (int i = 0; i < TRAILS.size() && i < GRID.length; i++) {
            Trail t = TRAILS.get(i);
            boolean ok = ok(p, "trail", t.id(), t.tier());
            boolean canPick = !ok && hcf.storePerks != null && hcf.storePerks.picksLeft(p.getUniqueId(), "trail") > 0;
            put(m, GRID[i], named(ok ? t.icon() : Material.GRAY_DYE, t.name(), List.of(canPick ? "&6Click to pick it with your store rank" : state(ok, t == cur, t.tier())), t == cur),
                    ok ? () -> {
                        set(p, "trail", t.id());
                        openTrails(p);
                    } : canPick ? () -> {
                        if (hcf.storePerks.pick(p, "trail", t.id())) set(p, "trail", t.id());
                        openTrails(p);
                    } : null);
        }
        back(m, p);
        p.openInventory(m.inv);
    }

    void openKills(Player p) {
        Menu m = frame("&4&lKill Effect", 54);
        int lv = level(p);
        KillFx cur = killFx(p);
        for (int i = 0; i < KILLS.size(); i++) {
            KillFx k = KILLS.get(i);
            boolean ok = ok(p, "kill", k.id(), k.tier());
            boolean canPick = !ok && hcf.storePerks != null && hcf.storePerks.picksLeft(p.getUniqueId(), "kill") > 0;
            put(m, GRID[i + 7], named(ok ? k.icon() : Material.GRAY_DYE, k.name(), List.of(canPick ? "&6Click to pick it with your store rank" : state(ok, k == cur, k.tier())), k == cur),
                    ok ? () -> {
                        set(p, "killfx", k.id());
                        openKills(p);
                    } : canPick ? () -> {
                        if (hcf.storePerks.pick(p, "kill", k.id())) set(p, "killfx", k.id());
                        openKills(p);
                    } : null);
        }
        back(m, p);
        p.openInventory(m.inv);
    }

    List<Map.Entry<String, Long>> top() {
        List<Map.Entry<String, Long>> l = new ArrayList<>();
        ConfigurationSection s = data.getConfigurationSection("players");
        if (s != null) for (String u : s.getKeys(false)) {
            String n = s.getString(u + ".name");
            if (n != null) l.add(Map.entry(n, s.getLong(u + ".minutes")));
        }
        l.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
        return l.size() > 10 ? l.subList(0, 10) : l;
    }

    void openTop(Player p) {
        for (Player o : Bukkit.getOnlinePlayers()) record(o);
        Menu m = frame("&4&lTop Playtime", 54);
        List<Map.Entry<String, Long>> t = top();
        Material[] medal = {Material.GOLD_BLOCK, Material.IRON_BLOCK, Material.COPPER_BLOCK};
        int[] slots = {13, 21, 23, 28, 29, 30, 31, 32, 33, 34};
        for (int i = 0; i < t.size(); i++) {
            long hrs = t.get(i).getValue() / 60;
            Tier tr = tierFor(hrs);
            put(m, slots[i], named(i < 3 ? medal[i] : Material.PAPER, "&e#" + (i + 1) + " &f" + t.get(i).getKey(),
                    List.of("&7Playtime: &e" + fmt(hrs), "&7Rank: " + (tr == null ? "&7none" : tr.tag())), i == 0), null);
        }
        back(m, p);
        p.openInventory(m.inv);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Menu m)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getView().getTopInventory()) return;
        int s = e.getRawSlot();
        if (m.main && s == 34) { // greeting / fanfare
            if (e.isRightClick()) {
                if (level(p) < FANFARE) {
                    EvadeHCF.bad(p, "The join fanfare unlocks at " + TIERS.get(FANFARE - 1).name() + ".");
                    return;
                }
                set(p, "fanfare", !flag(p, "fanfare", true));
            } else set(p, "greet", !flag(p, "greet", true));
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
            open(p);
            return;
        }
        Runnable r = m.actions.get(s);
        if (r == null) return;
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
        r.run();
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (a.length > 0 && a[0].equalsIgnoreCase("grant")) {
            if (s instanceof Player pl && !pl.isOp()) {
                EvadeHCF.bad(s, "Only the owner can give playtime ranks.");
                return true;
            }
            if (a.length < 3) {
                EvadeHCF.bad(s, "Usage: /rank grant <player> <rank name|none>");
                return true;
            }
            int lvl = 0;
            for (Tier t : TIERS) if (t.name().equalsIgnoreCase(a[2]) || String.valueOf(t.level()).equals(a[2])) lvl = t.level();
            if (lvl == 0 && !a[2].equalsIgnoreCase("none")) {
                EvadeHCF.bad(s, "Unknown rank. Ranks: " + String.join(", ", TIERS.stream().map(Tier::name).toList()));
                return true;
            }
            String n = a[1].toLowerCase(Locale.ROOT);
            if (lvl == 0) { GRANTS.remove(n); data.set("grants." + n, null); }
            else { GRANTS.put(n, lvl); data.set("grants." + n, lvl); }
            save();
            s.sendMessage(EvadeHCF.c("&a" + a[1] + (lvl == 0 ? " &7no longer has a given rank." : " &7now has " + TIERS.get(lvl - 1).tag() + "&7.")));
            return true;
        }
        if (a.length > 0 && a[0].equalsIgnoreCase("top")) {
            if (s instanceof Player p) {
                openTop(p);
                return true;
            }
            int i = 1;
            for (Map.Entry<String, Long> e : top()) s.sendMessage(i++ + ". " + e.getKey() + " " + fmt(e.getValue() / 60));
            return true;
        }
        if (a.length > 0 && !(s instanceof Player && a[0].equalsIgnoreCase(s.getName()))) {
            Player t = Bukkit.getPlayerExact(a[0]);
            if (t == null) {
                EvadeHCF.bad(s, "That player isn't online.");
                return true;
            }
            Tier tr = tier(t);
            s.sendMessage(EvadeHCF.c("&f" + t.getName() + "&7: " + (tr == null ? "&7No rank yet" : tr.tag()) + " &7with &e" + fmt(hours(t)) + " &7of playtime."));
            return true;
        }
        if (s instanceof Player p) {
            switch (label.toLowerCase(Locale.ROOT)) {
                case "chatcolor", "chatcolour" -> openColours(p);
                case "tags" -> openTags(p);
                case "trails" -> openTrails(p);
                default -> open(p);
            }
        }
        return true;
    }

    String placeholder(Player p, String id) {
        return switch (id) {
            case "rank" -> {
                Tier t = tier(p);
                yield t == null ? "" : t.name();
            }
            case "rank_tag" -> {
                Tier t = tier(p);
                yield t == null ? "&7None" : t.tag();
            }
            case "playtime" -> fmt(hours(p));
            case "next_rank" -> {
                Tier n = next(p);
                yield n == null ? "&cMax rank" : n.tag() + " &7in &f" + fmt(n.hours() - hours(p));
            }
            default -> null;
        };
    }

    void save() {
        try {
            data.save(file);
        } catch (Exception ex) {
            hcf.getLogger().warning("Could not save ranks.yml: " + ex);
        }
    }
}
