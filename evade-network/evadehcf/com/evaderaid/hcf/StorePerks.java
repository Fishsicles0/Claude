package com.evaderaid.hcf;

import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerLoginEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.*;

/**
 * 1.62.0 (re-audit, guide ch. 15 "cosmetic ranks"): what the EvadeNetwork.com store sells, given out in game.
 * Cosmetics only (John, Dec 15: no lives, keys or gear). Everything here plugs into the playtime-rank cosmetics
 * (Ranks.java): a store item unlocks the matching chat colour, trail or kill effect there, so there is one menu (/rank).
 * <ul>
 * <li>Store ranks Supporter < Elite < Legend < Evade+: a chat prefix and name colour; Elite+ bold name; Legend+ every chat
 *     colour and every store tag; Evade+ every kill effect, trail and join message, a custom tag (set by staff) and /nick.</li>
 * <li>Picks: Elite picks 2 kill effects and 1 trail, Legend 3 more kill effects and 2 more trails, Supporter 1 join message.
 *     A locked one in /rank can be claimed with a pick.</li>
 * <li>Tags and join messages: /perks.</li>
 * <li>HCF Reserved Slot (hcf-reserved): lets you in when the server is full. Nobody is kicked.</li>
 * <li>Delivery: polls guide51.store.url + "/pending" every 30 s with guide51.store.token (off while either is empty),
 *     grants, then POSTs "/delivered". Every order id is remembered in store-perks.yml, so nothing is given twice.
 *     Unknown or not-yet-supported item ids are NOT delivered; staff get told. /hcf store give|take|revoke|list|tag.</li>
 * </ul>
 */
final class StorePerks implements Listener {
    private final EvadeHCF hcf;
    private final File file;
    private final YamlConfiguration y;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private volatile boolean polling;

    static final List<String> RANKS = List.of("supporter", "elite", "legend", "evadeplus");
    static final Map<String, String> PREFIX = Map.of("supporter", "&b&l[SUPPORTER]", "elite", "&a&l[ELITE]", "legend", "&6&l[LEGEND]", "evadeplus", "&c&l[EVADE+]");
    static final Map<String, String> RANK_NAME = Map.of("supporter", "&bSupporter", "elite", "&aElite", "legend", "&6Legend", "evadeplus", "&cEvade+");
    static final Map<String, Integer> RANK_COLOUR = Map.of("supporter", 0x55FFFF, "elite", 0x55FF55, "legend", 0xFFAA00, "evadeplus", 0xFF4A57);

    /** store id -> Ranks id, per kind. */
    static final Map<String, String> HUE = Map.of("color-crimson", "red", "color-gold", "gold", "color-aqua", "aqua", "color-lime", "green",
            "color-pink", "pink", "color-inferno", "inferno", "color-frost", "frost", "color-rainbow", "rainbow");
    static final Map<String, String> TRAIL = Map.of("trail-flame", "flame", "trail-ender", "ender", "trail-hearts", "hearts", "trail-crimson", "evade",
            "trail-notes", "notes", "trail-sparks", "sparks");
    static final Map<String, String> KILL = Map.of("kill-lightning", "lightning", "kill-blood", "blood", "kill-firework", "firework", "kill-soul", "soul",
            "kill-heart", "hearts", "kill-shatter", "shatter", "kill-tornado", "tornado", "kill-sigil", "sigil");
    static final LinkedHashMap<String, String> TAGS = new LinkedHashMap<>();
    static final LinkedHashMap<String, String> JOINS = new LinkedHashMap<>();
    static final Map<String, List<String>> BUNDLES = Map.of(
            "bundle-starter", List.of("supporter", "tag-clutch", "color-crimson"),
            "bundle-killer", List.of("kill-lightning", "kill-blood", "kill-firework"),
            "bundle-style", List.of("color-inferno", "trail-crimson", "tag-goat", "join-legend"));
    /** Things the plugin supports apart from the maps above. Gift cards are store credit: the website handles them. */
    static final Set<String> OTHER = Set.of("hcf-reserved", "gift-5", "gift-10", "gift-25");

    static {
        TAGS.put("tag-goat", "&6[GOAT]");
        TAGS.put("tag-raider", "&c[Raider]");
        TAGS.put("tag-clutch", "&b[Clutch]");
        TAGS.put("tag-sweat", "&a[Sweat]");
        TAGS.put("tag-potgod", "&d[Pot God]");
        TAGS.put("tag-pearl", "&5[Pearl God]");
        TAGS.put("tag-nightowl", "&9[Night Owl]");
        TAGS.put("tag-og", "&f[OG]");
        JOINS.put("join-warzone", "&c{name} &7has entered the warzone.");
        JOINS.put("join-back", "&c{name} &7is back. Lock your doors.");
        JOINS.put("join-raid", "&4Raid alarm! &f{name} &7just logged in.");
        JOINS.put("join-legend", "&6A legend has arrived: &e&l{name}&6.");
    }

    StorePerks(EvadeHCF hcf) {
        this.hcf = hcf;
        file = new File(hcf.getDataFolder(), "store-perks.yml");
        y = YamlConfiguration.loadConfiguration(file);
        Bukkit.getScheduler().runTaskTimer(hcf, this::poll, 20L * 40, 20L * 30);
    }

    static boolean known(String id) {
        return RANKS.contains(id) || HUE.containsKey(id) || TRAIL.containsKey(id) || KILL.containsKey(id) || TAGS.containsKey(id)
                || JOINS.containsKey(id) || BUNDLES.containsKey(id) || OTHER.contains(id);
    }

    private void save() {
        SafeStore.mark(y, file);
    }

    private void saveNow() {
        try {
            y.save(file);
        } catch (Exception e) {
            hcf.getLogger().warning("store-perks.yml: " + e);
        }
    }

    // ---------------------------------------------------------------- what a player owns

    Set<String> owned(UUID u) {
        return new LinkedHashSet<>(y.getStringList("owned." + u));
    }

    boolean owns(UUID u, String id) {
        return y.getStringList("owned." + u).contains(id);
    }

    /** 0 none, 1 Supporter, 2 Elite, 3 Legend, 4 Evade+. */
    int rank(UUID u) {
        int r = 0;
        for (String id : y.getStringList("owned." + u)) r = Math.max(r, RANKS.indexOf(id) + 1);
        return r;
    }

    String rankId(UUID u) {
        int r = rank(u);
        return r == 0 ? null : RANKS.get(r - 1);
    }

    boolean any(Player p) {
        return !y.getStringList("owned." + p.getUniqueId()).isEmpty();
    }

    private List<String> picks(UUID u, String kind) {
        return y.getStringList("picks." + u + "." + kind);
    }

    int picksAllowed(UUID u, String kind) {
        int r = rank(u);
        return switch (kind) {
            case "kill" -> r >= 4 ? 0 : r == 3 ? 5 : r == 2 ? 2 : 0;
            case "trail" -> r >= 4 ? 0 : r == 3 ? 3 : r == 2 ? 1 : 0;
            case "join" -> r >= 4 ? 0 : r >= 1 ? 1 : 0;
            default -> 0;
        };
    }

    int picksLeft(UUID u, String kind) {
        return Math.max(0, picksAllowed(u, kind) - picks(u, kind).size());
    }

    /** Uses a rank pick on a cosmetic. True if it worked. */
    boolean pick(Player p, String kind, String id) {
        UUID u = p.getUniqueId();
        if (picksLeft(u, kind) <= 0) return false;
        List<String> l = new ArrayList<>(picks(u, kind));
        if (l.contains(id)) return false;
        l.add(id);
        y.set("picks." + u + "." + kind, l);
        saveNow();
        return true;
    }

    /** Does the store unlock this Ranks cosmetic? kind: hue, style, trail, kill. */
    boolean unlocks(Player p, String kind, String id) {
        UUID u = p.getUniqueId();
        Set<String> own = owned(u);
        if (own.isEmpty()) return false;
        int r = rank(u);
        switch (kind) {
            case "hue" -> {
                if (r >= 3 || (r >= 1 && id.equals("aqua"))) return true;
                for (Map.Entry<String, String> en : HUE.entrySet()) if (en.getValue().equals(id) && own.contains(en.getKey())) return true;
            }
            case "style" -> {
                return r >= 4 || (r >= 2 && id.equals("bold"));
            }
            case "trail" -> {
                if (r >= 4 || picks(u, "trail").contains(id)) return true;
                for (Map.Entry<String, String> en : TRAIL.entrySet()) if (en.getValue().equals(id) && own.contains(en.getKey())) return true;
            }
            case "kill" -> {
                if (r >= 4 || picks(u, "kill").contains(id)) return true;
                for (Map.Entry<String, String> en : KILL.entrySet()) if (en.getValue().equals(id) && own.contains(en.getKey())) return true;
            }
            default -> {
            }
        }
        return false;
    }

    boolean hasTag(UUID u, String tagId) {
        return rank(u) >= 3 || owns(u, tagId);
    }

    boolean hasJoin(UUID u, String joinId) {
        return rank(u) >= 4 || owns(u, joinId) || picks(u, "join").contains(joinId);
    }

    /** The chat prefix from the store: rank, then the picked tag (or the staff-set custom tag for Evade+). "" if none. */
    String prefix(Player p) {
        UUID u = p.getUniqueId();
        String r = rankId(u);
        StringBuilder b = new StringBuilder();
        if (r != null && y.getBoolean("show-rank." + u, true)) b.append(PREFIX.get(r));
        String tag = y.getString("tag." + u, "");
        if (tag.equals("custom") && rank(u) >= 4 && !y.getString("custom-tag." + u, "").isBlank()) tag = "&e[" + y.getString("custom-tag." + u) + "]";
        else tag = TAGS.containsKey(tag) && hasTag(u, tag) ? TAGS.get(tag) : "";
        if (!tag.isEmpty()) b.append(b.length() > 0 ? " " : "").append(tag);
        return b.toString();
    }

    /** RGB for the name in chat from the store rank, or -1. */
    int nameColour(Player p) {
        String r = rankId(p.getUniqueId());
        return r == null ? -1 : RANK_COLOUR.get(r);
    }

    String nick(Player p) {
        if (rank(p.getUniqueId()) < 4) return null;
        String n = y.getString("nick." + p.getUniqueId(), "");
        return n.isBlank() ? null : n;
    }

    /** The store join message for this player, or null. */
    String joinMessage(Player p) {
        String j = y.getString("join." + p.getUniqueId(), "");
        return JOINS.containsKey(j) && hasJoin(p.getUniqueId(), j) ? JOINS.get(j).replace("{name}", p.getName()) : null;
    }

    // ---------------------------------------------------------------- granting

    /** Gives one store item (bundles unpack). Returns null when it worked, or why not. */
    String grant(UUID u, String id) {
        id = id.toLowerCase(Locale.ROOT);
        if (!known(id)) return "unknown or unsupported item '" + id + "'";
        if (id.startsWith("gift-")) return null; // store credit lives on the website
        if (BUNDLES.containsKey(id)) {
            for (String in : BUNDLES.get(id)) {
                String why = grant(u, in);
                if (why != null) return why;
            }
            return null;
        }
        List<String> l = new ArrayList<>(y.getStringList("owned." + u));
        if (!l.contains(id)) l.add(id);
        y.set("owned." + u, l);
        if (RANKS.contains(id) && hcf.ranks != null) Bukkit.getScheduler().runTask(hcf, () -> {
            Player p = Bukkit.getPlayer(u);
            if (p != null) p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.2f);
        });
        return null;
    }

    void take(UUID u, String id) {
        List<String> drop = BUNDLES.getOrDefault(id, List.of(id));
        List<String> l = new ArrayList<>(y.getStringList("owned." + u));
        l.removeAll(drop);
        y.set("owned." + u, l.isEmpty() ? null : l);
        if (RANKS.contains(id)) y.set("picks." + u, null);
    }

    private static String pretty(String id) {
        if (RANK_NAME.containsKey(id)) return RANK_NAME.get(id) + " rank";
        if (TAGS.containsKey(id)) return "the " + TAGS.get(id) + " &7tag";
        String s = id.replaceFirst("^(color|trail|kill|join|bundle|hcf|tag)-", "").replace('-', ' ');
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ---------------------------------------------------------------- delivery from the website

    private String url() {
        String u = hcf.getConfig().getString("guide51.store.url", "");
        return u == null ? "" : u.replaceAll("/+$", "");
    }

    private String token() {
        String t = hcf.getConfig().getString("guide51.store.token", "");
        return t == null ? "" : t;
    }

    boolean live() {
        return !url().isEmpty() && !token().isEmpty();
    }

    private void poll() {
        if (!live() || polling) return;
        polling = true;
        String base = url(), tok = token();
        Bukkit.getScheduler().runTaskAsynchronously(hcf, () -> {
            try {
                HttpRequest r = HttpRequest.newBuilder(URI.create(base + "/pending")).timeout(Duration.ofSeconds(10))
                        .header("Authorization", "Bearer " + tok).GET().build();
                HttpResponse<String> res = http.send(r, HttpResponse.BodyHandlers.ofString());
                if (res.statusCode() / 100 != 2) {
                    if (res.statusCode() != 503) hcf.getLogger().warning("Store: /pending HTTP " + res.statusCode());
                    polling = false;
                    return;
                }
                var json = com.google.gson.JsonParser.parseString(res.body()).getAsJsonObject();
                var orders = json.has("orders") ? json.getAsJsonArray("orders") : new com.google.gson.JsonArray();
                // name -> UUID here, off the main thread: a name that never joined means a web lookup
                Map<String, UUID> ids = new HashMap<>();
                for (var el : orders)
                    try {
                        var o = el.getAsJsonObject();
                        List<String> names = new ArrayList<>(List.of(o.get("player").getAsString()));
                        for (var it : o.getAsJsonArray("items")) {
                            var io = it.getAsJsonObject();
                            if (io.has("giftTo") && !io.get("giftTo").isJsonNull()) names.add(io.get("giftTo").getAsString());
                        }
                        for (String n : names)
                            if (n.matches("[A-Za-z0-9_]{3,16}") && !ids.containsKey(n.toLowerCase(Locale.ROOT)))
                                ids.put(n.toLowerCase(Locale.ROOT), Bukkit.getOfflinePlayer(n).getUniqueId());
                    } catch (Exception ignored) { // a malformed order is reported by deliver()
                    }
                Bukkit.getScheduler().runTask(hcf, () -> deliver(orders, base, tok, ids));
            } catch (Exception ex) {
                hcf.getLogger().warning("Store poll failed: " + ex.getMessage());
                polling = false;
            }
        });
    }

    /** Orders already reported to staff this run, so a stuck order alerts once, not every 30 seconds. */
    private final Set<String> alerted = new HashSet<>();

    private void deliver(com.google.gson.JsonArray orders, String base, String tok, Map<String, UUID> ids) {
        List<String> done = new ArrayList<>();
        try {
            for (var el : orders) {
                com.google.gson.JsonObject o;
                String id;
                try {
                    o = el.getAsJsonObject();
                    id = o.get("id").getAsString();
                } catch (Exception ex) {
                    if (alerted.add("?" + el)) alert("Store sent an order the server can't read: " + String.valueOf(el).substring(0, Math.min(120, String.valueOf(el).length())));
                    continue;
                }
                if (!id.matches("[A-Za-z0-9_]{4,80}")) continue;
                if (y.isConfigurationSection("delivered." + id)) { // given already (a lost /delivered): just confirm it again
                    done.add(id);
                    continue;
                }
                String buyer;
                List<String[]> lines = new ArrayList<>(); // item, receiver name
                try {
                    buyer = o.get("player").getAsString();
                    for (var it : o.getAsJsonArray("items")) {
                        var io = it.getAsJsonObject();
                        String gift = io.has("giftTo") && !io.get("giftTo").isJsonNull() ? io.get("giftTo").getAsString() : null;
                        lines.add(new String[]{io.get("id").getAsString(), gift == null || gift.isBlank() ? buyer : gift});
                    }
                } catch (Exception ex) {
                    if (alerted.add(id)) alert("Store order " + id + " NOT delivered: it can't be read (" + ex.getMessage() + ").");
                    continue;
                }
                // check everything first: one bad item and the whole order waits for staff
                String bad = null;
                for (String[] l : lines) {
                    if (!known(l[0].toLowerCase(Locale.ROOT))) bad = "item '" + l[0] + "' isn't supported in game";
                    else if (!l[1].matches("[A-Za-z0-9_]{3,16}")) bad = "player name '" + l[1] + "' isn't a Minecraft name";
                }
                for (String[] l : lines)
                    if (bad == null && !ids.containsKey(l[1].toLowerCase(Locale.ROOT))) bad = "couldn't look up player '" + l[1] + "'";
                if (bad != null) {
                    if (alerted.add(id)) alert("Store order " + id + " for " + buyer + " NOT delivered: " + bad + ". It stays waiting.");
                    continue;
                }
                List<String> rec = new ArrayList<>();
                for (String[] l : lines) {
                    OfflinePlayer to = Bukkit.getOfflinePlayer(ids.get(l[1].toLowerCase(Locale.ROOT))); // by UUID: items wait for offline players
                    String why = grant(to.getUniqueId(), l[0]);
                    if (why != null) {
                        alert("Store order " + id + ": " + why);
                        continue;
                    }
                    rec.add(to.getUniqueId() + " " + l[0].toLowerCase(Locale.ROOT));
                    Player on = to.getPlayer();
                    if (on != null) {
                        EvadeHCF.msg(on, "&aThanks for supporting Evade Network! &f" + pretty(l[0].toLowerCase(Locale.ROOT)) + " &ais yours. &7/rank &8or &7/perks");
                        if (!l[1].equalsIgnoreCase(buyer)) EvadeHCF.msg(on, "&7It's a gift from &f" + buyer + "&7.");
                    }
                }
                y.set("delivered." + id + ".at", System.currentTimeMillis());
                y.set("delivered." + id + ".buyer", buyer);
                y.set("delivered." + id + ".items", rec);
                done.add(id);
            }
        } finally {
            if (!done.isEmpty()) saveNow();
        }
        if (done.isEmpty()) {
            polling = false;
            return;
        }
        String body = "{\"ids\":[" + String.join(",", done.stream().map(s -> "\"" + s + "\"").toList()) + "]}";
        Bukkit.getScheduler().runTaskAsynchronously(hcf, () -> {
            try {
                HttpRequest r = HttpRequest.newBuilder(URI.create(base + "/delivered")).timeout(Duration.ofSeconds(10))
                        .header("Authorization", "Bearer " + tok).header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body)).build();
                HttpResponse<String> res = http.send(r, HttpResponse.BodyHandlers.ofString());
                if (res.statusCode() / 100 != 2) hcf.getLogger().warning("Store: /delivered HTTP " + res.statusCode());
            } catch (Exception ex) {
                hcf.getLogger().warning("Store confirm failed: " + ex.getMessage());
            } finally {
                polling = false;
            }
        });
    }

    private void alert(String s) {
        hcf.getLogger().warning(s);
        for (Player p : Bukkit.getOnlinePlayers()) if (EvadeHCF.staff(p)) EvadeHCF.bad(p, "[Store] " + s);
        if (Bukkit.getPluginManager().isPluginEnabled("EvadeDiscord"))
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "evadediscord notify [Store] " + s);
    }

    // ---------------------------------------------------------------- reserved slot

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onFull(PlayerLoginEvent e) {
        if (e.getResult() != PlayerLoginEvent.Result.KICK_FULL) return;
        if (owns(e.getPlayer().getUniqueId(), "hcf-reserved") || rank(e.getPlayer().getUniqueId()) >= 4) e.allow();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (owns(p.getUniqueId(), "hcf-reserved") && Bukkit.getOnlinePlayers().size() > Bukkit.getMaxPlayers())
            Bukkit.getScheduler().runTaskLater(hcf, () -> EvadeHCF.msg(p, "&aThe server was full: your Reserved Slot got you in."), 40L);
    }

    // ---------------------------------------------------------------- /perks: tags and join messages

    private static final class Menu implements InventoryHolder {
        Inventory inv;
        final Map<Integer, Runnable> act = new HashMap<>();

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private static ItemStack named(Material m, String name, List<String> lore, boolean glow) {
        ItemStack it = new ItemStack(m);
        var im = it.getItemMeta();
        im.displayName(EvadeHCF.c(name).decoration(TextDecoration.ITALIC, false));
        List<net.kyori.adventure.text.Component> l = new ArrayList<>();
        for (String s : lore) l.add(EvadeHCF.c(s).decoration(TextDecoration.ITALIC, false));
        im.lore(l);
        if (glow) im.setEnchantmentGlintOverride(true);
        im.addItemFlags(org.bukkit.inventory.ItemFlag.values());
        it.setItemMeta(im);
        return it;
    }

    void open(Player p) {
        UUID u = p.getUniqueId();
        Menu m = new Menu();
        m.inv = Bukkit.createInventory(m, 54, EvadeHCF.c("&4&lꜱᴛᴏʀᴇ ᴘᴇʀᴋꜱ &8» &0cosmetics only"));
        ItemStack black = Guide.item(Material.BLACK_STAINED_GLASS_PANE, " "), red = Guide.item(Material.RED_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < 54; i++) if (i < 9 || i >= 45 || i % 9 == 0 || i % 9 == 8) m.inv.setItem(i, i % 2 == 0 ? red : black);
        String r = rankId(u);
        Set<String> own = owned(u);
        m.inv.setItem(4, named(Material.NETHER_STAR, "&c&lYour store perks", List.of(
                "&7Rank: " + (r == null ? "&7none" : RANK_NAME.get(r)), "&7Items: &f" + own.size(),
                "&7Kill effect picks left: &f" + picksLeft(u, "kill") + " &8| &7trail picks: &f" + picksLeft(u, "trail"),
                "&7Chat colours, trails and kill effects", "&7are picked in &f/rank&7.", "", "&8Nothing here changes a fight."), false));
        if (r != null) {
            boolean show = y.getBoolean("show-rank." + u, true);
            m.inv.setItem(6, named(Material.NAME_TAG, "&fShow " + RANK_NAME.get(r) + " &fprefix", List.of(show ? "&aShown" : "&cHidden", "&eClick to switch"), show));
            m.act.put(6, () -> {
                y.set("show-rank." + u, !show);
                save();
                open(p);
            });
        }
        m.inv.setItem(2, named(Material.CLOCK, "&e&lChat colour, trail, kill effect", List.of("&7Open &f/rank&7 to use them."), false));
        m.act.put(2, () -> {
            if (hcf.ranks != null) hcf.ranks.open(p);
        });
        // tags
        String curTag = y.getString("tag." + u, "");
        int slot = 10;
        m.inv.setItem(slot, named(Material.PAPER, "&7No store tag", List.of(curTag.isEmpty() ? "&a✔ Selected" : "&eClick to use"), curTag.isEmpty()));
        m.act.put(slot++, () -> setTag(p, ""));
        for (Map.Entry<String, String> en : TAGS.entrySet()) {
            boolean ok = hasTag(u, en.getKey()), sel = en.getKey().equals(curTag);
            String id = en.getKey();
            m.inv.setItem(slot, named(ok ? Material.NAME_TAG : Material.GRAY_DYE, en.getValue(), List.of(ok ? (sel ? "&a✔ Selected" : "&eClick to use") : "&8From the store"), sel));
            if (ok) m.act.put(slot, () -> setTag(p, id));
            slot++;
        }
        if (rank(u) >= 4) {
            String ct = y.getString("custom-tag." + u, "");
            m.inv.setItem(19, named(Material.WRITABLE_BOOK, "&e&lCustom tag", List.of(ct.isBlank() ? "&7Ask staff to set yours (checked first)." : "&7Yours: &e[" + ct + "]",
                    curTag.equals("custom") ? "&a✔ Selected" : ct.isBlank() ? "" : "&eClick to use"), curTag.equals("custom")));
            if (!ct.isBlank()) m.act.put(19, () -> setTag(p, "custom"));
        }
        // join messages
        String curJoin = y.getString("join." + u, "");
        int js = 28;
        m.inv.setItem(js, named(Material.PAPER, "&7No join message", List.of(curJoin.isEmpty() ? "&a✔ Selected" : "&eClick to use"), curJoin.isEmpty()));
        m.act.put(js++, () -> setJoin(p, ""));
        for (Map.Entry<String, String> en : JOINS.entrySet()) {
            String id = en.getKey();
            boolean ok = hasJoin(u, id), sel = id.equals(curJoin), canPick = !ok && picksLeft(u, "join") > 0;
            m.inv.setItem(js, named(ok ? Material.BELL : Material.GRAY_DYE, "&f" + pretty(id), List.of(en.getValue().replace("{name}", p.getName()), "",
                    ok ? (sel ? "&a✔ Selected" : "&eClick to use") : canPick ? "&6Click to pick it with your rank" : "&8From the store"), sel));
            if (ok) m.act.put(js, () -> setJoin(p, id));
            else if (canPick) m.act.put(js, () -> {
                if (pick(p, "join", id)) setJoin(p, id);
            });
            js++;
        }
        m.inv.setItem(49, named(Material.BARRIER, "&cClose", List.of(), false));
        m.act.put(49, p::closeInventory);
        p.openInventory(m.inv);
    }

    private void setTag(Player p, String id) {
        y.set("tag." + p.getUniqueId(), id.isEmpty() ? null : id);
        save();
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
        open(p);
    }

    private void setJoin(Player p, String id) {
        y.set("join." + p.getUniqueId(), id.isEmpty() ? null : id);
        save();
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
        open(p);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Menu m)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;
        Runnable r = m.act.get(e.getRawSlot());
        if (r != null) r.run();
    }

    // ---------------------------------------------------------------- commands

    /** /perks (players) and /nick (Evade+). */
    void perksCommand(Player p) {
        open(p);
    }

    void nickCommand(Player p, String[] a) {
        if (rank(p.getUniqueId()) < 4) {
            EvadeHCF.bad(p, "/nick is an Evade+ cosmetic.");
            return;
        }
        if (a.length == 0 || a[0].equalsIgnoreCase("off")) {
            y.set("nick." + p.getUniqueId(), null);
            save();
            EvadeHCF.msg(p, "Nickname off: chat shows your real name.");
            return;
        }
        String n = a[0];
        if (!n.matches("[A-Za-z0-9_]{3,16}") || (hcf.chatGuard != null && hcf.chatGuard.check(UUID.randomUUID(), n, System.currentTimeMillis(), false) != null)) {
            EvadeHCF.bad(p, "Nicknames are 3-16 letters, numbers or _, and must pass the chat filter.");
            return;
        }
        OfflinePlayer other = Bukkit.getOfflinePlayerIfCached(n);
        if (other != null && !other.getUniqueId().equals(p.getUniqueId())) {
            EvadeHCF.bad(p, "That's another player's name.");
            return;
        }
        y.set("nick." + p.getUniqueId(), n);
        save();
        EvadeHCF.msg(p, "Chat now shows &f~" + n + "&7. Hover it to see your real name. &8(staff always see who you are)");
    }

    /** /hcf store give|take|list|revoke|tag (staff and console). */
    void staffCommand(CommandSender s, String[] a) {
        if (!EvadeHCF.staff(s)) {
            EvadeHCF.bad(s, "Staff only.");
            return;
        }
        String sub = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "";
        switch (sub) {
            case "give", "take" -> {
                if (a.length < 4) {
                    EvadeHCF.bad(s, "/hcf store " + sub + " <player> <item id>");
                    return;
                }
                OfflinePlayer o = Bukkit.getOfflinePlayer(a[2]);
                String id = a[3].toLowerCase(Locale.ROOT);
                if (sub.equals("give")) {
                    String why = grant(o.getUniqueId(), id);
                    if (why != null) {
                        EvadeHCF.bad(s, why);
                        return;
                    }
                } else take(o.getUniqueId(), id);
                saveNow();
                EvadeHCF.msg(s, (sub.equals("give") ? "Gave " : "Took ") + id + (sub.equals("give") ? " to " : " from ") + a[2] + ".");
            }
            case "list" -> {
                if (a.length < 3) {
                    EvadeHCF.bad(s, "/hcf store list <player>");
                    return;
                }
                OfflinePlayer o = Bukkit.getOfflinePlayer(a[2]);
                EvadeHCF.msg(s, a[2] + " owns: &f" + (owned(o.getUniqueId()).isEmpty() ? "nothing" : String.join(", ", owned(o.getUniqueId()))));
            }
            case "revoke" -> { // refunds and chargebacks: takes away everything that order gave
                if (a.length < 3 || !y.isConfigurationSection("delivered." + a[2])) {
                    EvadeHCF.bad(s, "/hcf store revoke <order id>  (an order id we delivered)");
                    return;
                }
                int n = 0;
                for (String line : y.getStringList("delivered." + a[2] + ".items")) {
                    String[] p = line.split(" ", 2);
                    take(UUID.fromString(p[0]), p[1]);
                    n++;
                }
                y.set("delivered." + a[2] + ".revoked", System.currentTimeMillis());
                saveNow();
                EvadeHCF.msg(s, "Revoked order " + a[2] + ": " + n + " item(s) taken back.");
            }
            case "tag" -> {
                if (a.length < 4) {
                    EvadeHCF.bad(s, "/hcf store tag <player> <text|off>  (Evade+ custom tag, up to 12 characters)");
                    return;
                }
                OfflinePlayer o = Bukkit.getOfflinePlayer(a[2]);
                String t = a[3];
                if (t.equalsIgnoreCase("off")) y.set("custom-tag." + o.getUniqueId(), null);
                else if (!t.matches("[A-Za-z0-9 _!?.+-]{1,12}")) {
                    EvadeHCF.bad(s, "Letters, numbers and a few symbols, 12 characters at most (no colours).");
                    return;
                } else y.set("custom-tag." + o.getUniqueId(), t);
                saveNow();
                EvadeHCF.msg(s, "Custom tag for " + a[2] + ": " + (t.equalsIgnoreCase("off") ? "off" : "[" + t + "]") + ".");
            }
            default -> EvadeHCF.msg(s, "&7Store delivery: " + (live() ? "&aon" : "&coff &7(guide51.store.url + token)") + "&7. "
                    + "/hcf store give|take <player> <item> | list <player> | revoke <order id> | tag <player> <text|off>");
        }
    }

    /** /store: the website once the store is live, the old "nothing for sale" text until then. */
    boolean storeInfo(CommandSender s) {
        String site = hcf.getConfig().getString("guide51.store.site", "");
        if (!live() || site == null || site.isBlank()) return false;
        s.sendMessage(EvadeHCF.c("&4&m          &r &c&lEVADE STORE &4&m          "));
        s.sendMessage(EvadeHCF.c(" &7Cosmetics and fair perks only: &fnothing on the store affects a fight&7."));
        s.sendMessage(EvadeHCF.c(" &7No lives, keys, kits or gear are sold. Shards, keys and lives are earned by playing."));
        s.sendMessage(EvadeHCF.c(" &f" + site));
        return true;
    }

    // ---------------------------------------------------------------- self-test hook

    ConfigurationSection raw() {
        return y;
    }
}
