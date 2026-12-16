package com.evaderaid.hcf;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.*;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;

/** Spawn helpers: six medieval NPCs that open help menus, the menus themselves, and the once-per-map starter kit. */
final class Guide implements Listener {
    static final String TAG = "hcf_npc", NPC = "hcf_npc_";

    // id, title, subtitle, hand item, tunic colour, vanilla skin, menu
    private static final String[][] CAST = {
            {"guide", "&c&lᴛʜᴇ ɢᴜɪᴅᴇ", "New here? Start with me", "BOOK", "8B0000", "steve", "main"},
            {"marshal", "&c&lᴛʜᴇ ᴍᴀʀꜱʜᴀʟ", "Teams, claims & homes", "RED_BANNER", "B3202A", "kai", "teams"},
            {"herald", "&c&lᴛʜᴇ ʜᴇʀᴀʟᴅ", "KOTH, SOTW & your timers", "BELL", "B3202A", "sunny", "events"},
            {"warden", "&c&lᴛʜᴇ ᴡᴀʀᴅᴇɴ", "Rules & the map kit", "IRON_SWORD", "5A1010", "noor", "rules"},
            {"merchant", "&c&lᴛʜᴇ ᴍᴇʀᴄʜᴀɴᴛ", "Spend shards you earn playing", "PRISMARINE_SHARD", "B3202A", "alex", "shop"},
    };

    private final EvadeHCF hcf;
    final Set<UUID> kitTaken = new HashSet<>();

    Guide(EvadeHCF hcf) {
        this.hcf = hcf;
        if (hcf.pendingKoth != null)
            for (String k : hcf.pendingKoth.getStringList("starterkit")) kitTaken.add(UUID.fromString(k));
        Bukkit.getScheduler().runTaskTimer(hcf, this::look, 40L, 4L);
    }

    void save(YamlConfiguration y) {
        y.set("starterkit", kitTaken.stream().map(UUID::toString).collect(Collectors.toList()));
    }

    // ================================================================ NPCs

    /** Removes the old helpers and stands six new ones in a ring around the spawn point, facing it. */
    void spawnNpcs() {
        Location c = hcf.hcfSpawn();
        World w = c.getWorld();
        if (w == null) return;
        int sweep = hcf.spawnRadius + 8;
        for (Entity e : w.getNearbyEntities(c, sweep, 60, sweep))
            if (e.getScoreboardTags().contains(TAG)) e.remove();
        // chunks nobody is standing in keep their entities unloaded; load each one so its old signs go too (no doubles)
        for (int cx = (c.getBlockX() - sweep) >> 4; cx <= (c.getBlockX() + sweep) >> 4; cx++)
            for (int cz = (c.getBlockZ() - sweep) >> 4; cz <= (c.getBlockZ() + sweep) >> 4; cz++)
                for (Entity e : w.getChunkAt(cx, cz).getEntities())
                    if (e.getScoreboardTags().contains(TAG)) e.remove();
        int n = CAST.length;
        hcf.districts.begin();
        Set<Long> used = hcf.districts.taken;
        for (int i = 0; i < n; i++) {
            String[] d = CAST[i];
            String area = switch (d[0]) {
                case "armourer", "quartermaster" -> "classes";
                case "herald" -> "events";
                case "merchant" -> "market";
                default -> "plaza";
            };
            int pi = 0, pn = 0;
            for (int j = 0; j < n; j++) {
                boolean pl = !Set.of("herald", "merchant").contains(CAST[j][0]);
                if (pl && j < i) pi++;
                if (pl) pn++;
            }
            Location at = area.equals("plaza") ? hcf.districts.plazaSpot(pi, pn, used)
                    : area.equals("events") && hcf.districts.eventSpot(0) != null ? hcf.districts.eventSpot(0).clone() : hcf.districts.slot(area, 5.0, used);
            if (at == null) {
                hcf.getLogger().warning("No room for the " + d[0] + " NPC.");
                continue;
            }
            Color col = Color.fromRGB(Integer.parseInt(d[4], 16));
            try {
                w.spawn(at, Mannequin.class, m -> {
                    m.addScoreboardTag(TAG);
                    m.addScoreboardTag(NPC + d[0]);
                    m.setPersistent(true);
                    m.setInvulnerable(true);
                    m.setGravity(false);
                    m.setImmovable(true);
                    m.setSilent(true);
                    m.setCollidable(false);
                    m.setProfile(io.papermc.paper.datacomponent.item.ResolvableProfile.resolvableProfile()
                            .name("Evade" + d[0].substring(0, 1).toUpperCase(Locale.ROOT) + d[0].substring(1, Math.min(d[0].length(), 10)))
                            .skinPatch(sp -> sp.body(net.kyori.adventure.key.Key.key("minecraft", "entity/player/wide/" + d[5])))
                            .build());
                    m.setDescription(Component.empty());
                    EntityEquipment eq = m.getEquipment();
                    eq.setChestplate(dyed(Material.LEATHER_CHESTPLATE, col));
                    eq.setLeggings(dyed(Material.LEATHER_LEGGINGS, Color.fromRGB(25, 25, 28)));
                    eq.setBoots(dyed(Material.LEATHER_BOOTS, Color.fromRGB(25, 25, 28)));
                    eq.setItemInMainHand(new ItemStack(Material.valueOf(d[3])));
                    for (EquipmentSlot s : EquipmentSlot.values()) {
                        try {
                            eq.setDropChance(s, 0f);
                        } catch (Throwable ignored) {
                        }
                    }
                });
            } catch (Throwable t) {
                hcf.getLogger().warning("Couldn't spawn the " + d[0] + " NPC: " + t);
                continue;
            }
            Location top = at.clone().add(0, 2.35, 0);
            w.spawn(top, TextDisplay.class, t -> {
                t.addScoreboardTag(TAG);
                t.text(EvadeHCF.c(d[1] + "\n&7" + d[2] + "\n&e&lʀɪɢʜᴛ-ᴄʟɪᴄᴋ"));
                t.setBillboard(Display.Billboard.VERTICAL);
                t.setAlignment(TextDisplay.TextAlignment.CENTER);
                t.setShadowed(true);
                t.setBackgroundColor(Color.fromARGB(110, 10, 0, 0));
                t.setViewRange(0.4f);
                t.setPersistent(true);
                t.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(0.9f, 0.9f, 0.9f), new AxisAngle4f()));
            });
        }
        hcf.getLogger().info("Placed " + n + " spawn NPCs.");
        if (hcf.spawnExtras != null) hcf.spawnExtras.place();
    }

    /** The helpers turn to face the nearest player within 10 blocks. */
    private void look() {
        World w = hcf.world();
        if (w == null) return;
        Location c = hcf.hcfSpawn();
        Map<Mannequin, Player> best = new HashMap<>();
        Map<Mannequin, Double> dist = new HashMap<>();
        for (Player p : w.getPlayers()) {
            if (p.getLocation().distanceSquared(c) > (hcf.spawnRadius + 10) * (hcf.spawnRadius + 10)) continue;
            for (Entity e : p.getNearbyEntities(10, 6, 10)) {
                if (!(e instanceof Mannequin m) || !m.getScoreboardTags().contains(TAG)) continue;
                double d = e.getLocation().distanceSquared(p.getLocation());
                if (d < dist.getOrDefault(m, Double.MAX_VALUE)) {
                    dist.put(m, d);
                    best.put(m, p);
                }
            }
        }
        best.forEach((m, p) -> {
            Location eye = p.getEyeLocation();
            m.lookAt(eye.getX(), eye.getY(), eye.getZ(), io.papermc.paper.entity.LookAnchor.EYES);
        });
    }

    private boolean click(Player p, Entity e) {
        for (String[] d : CAST)
            if (e.getScoreboardTags().contains(NPC + d[0])) {
                p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_TRADE, 0.6f, 1.1f);
                if (d[6].equals("kit")) starterKit(p);
                else if (d[6].equals("shop")) hcf.shop.open(p);
                else open(p, d[6]);
                return true;
            }
        return false;
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onNpc(PlayerInteractEntityEvent e) {
        if (e.getHand() == EquipmentSlot.HAND && click(e.getPlayer(), e.getRightClicked())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onNpcAt(PlayerInteractAtEntityEvent e) {
        if (e.getRightClicked().getScoreboardTags().contains(TAG)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onNpcHurt(EntityDamageEvent e) {
        if (e.getEntity().getScoreboardTags().contains(TAG)) e.setCancelled(true);
    }

    // ================================================================ starter kit

    /** The free starter kit (also shown in /kit layout). */
    static ItemStack[] starterItems() {
        return new ItemStack[]{new ItemStack(Material.STONE_SWORD), new ItemStack(Material.STONE_PICKAXE), new ItemStack(Material.STONE_AXE),
                new ItemStack(Material.STONE_SHOVEL), new ItemStack(Material.COOKED_BEEF, 32), new ItemStack(Material.OAK_LOG, 16)};
    }

    void starterKit(Player p) {
        if (!hcf.inMap(p.getLocation())) {
            EvadeHCF.bad(p, "Go to the HCF map first.");
            return;
        }
        if (kitTaken.contains(p.getUniqueId())) {
            EvadeHCF.bad(p, "You already took your starter kit this map.");
            return;
        }
        ItemStack[] kit = starterItems();
        int free = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) if (it == null || it.getType().isAir()) free++;
        if (free < kit.length) {
            EvadeHCF.bad(p, "Make room for " + kit.length + " items first.");
            return;
        }
        if (hcf.hcfLayouts != null) hcf.hcfLayouts.give(p, "starter", new java.util.ArrayList<>(java.util.List.of(kit)));
        else p.getInventory().addItem(kit);
        kitTaken.add(p.getUniqueId());
        p.closeInventory();
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.2f);
        EvadeHCF.msg(p, "Starter kit received: stone tools, 32 steak and 16 logs. Good luck out there.");
        hcf.save();
    }

    // ================================================================ menus

    static final class Menu implements InventoryHolder {
        final String id;
        final Map<Integer, BiConsumer<Player, ClickType>> actions = new HashMap<>();
        Inventory inv;

        Menu(String id) {
            this.id = id;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    static ItemStack item(Material m, String name, List<String> lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(EvadeHCF.c(name).decoration(TextDecoration.ITALIC, false));
        List<Component> l = new ArrayList<>();
        for (String s : lore) l.add(EvadeHCF.c(s).decoration(TextDecoration.ITALIC, false));
        meta.lore(l);
        meta.addItemFlags(ItemFlag.values());
        it.setItemMeta(meta);
        return it;
    }

    static ItemStack item(Material m, String name, String... lore) {
        return item(m, name, Arrays.asList(lore));
    }

    private static ItemStack dyed(Material m, Color c) {
        ItemStack it = new ItemStack(m);
        if (it.getItemMeta() instanceof LeatherArmorMeta meta) {
            meta.setColor(c);
            it.setItemMeta(meta);
        }
        return it;
    }

    private Menu frame(String id, String title, int rows) {
        Menu m = new Menu(id);
        m.inv = Bukkit.createInventory(m, rows * 9, EvadeHCF.c(title));
        ItemStack black = item(Material.BLACK_STAINED_GLASS_PANE, " "), red = item(Material.RED_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < rows * 9; i++) {
            int r = i / 9, col = i % 9;
            if (r == 0 || r == rows - 1 || col == 0 || col == 8) m.inv.setItem(i, (r + col) % 2 == 0 ? red : black);
        }
        return m;
    }

    private void put(Menu m, int slot, ItemStack it, BiConsumer<Player, ClickType> act) {
        m.inv.setItem(slot, it);
        if (act != null) m.actions.put(slot, act);
    }

    private void back(Menu m, int slot) {
        put(m, slot, item(Material.ARROW, "&7« Back"), (p, c) -> open(p, "main"));
    }

    private static void suggest(Player p, String cmd, String what) {
        p.closeInventory();
        p.sendMessage(Component.text("ʜᴄꜰ ", EvadeHCF.DARK, TextDecoration.BOLD)
                .append(EvadeHCF.c("&8» &e&n" + what + "&7 (click, then finish typing)"))
                .clickEvent(ClickEvent.suggestCommand(cmd))
                .hoverEvent(HoverEvent.showText(EvadeHCF.c("&7Puts &f" + cmd + " &7in your chat box"))));
    }

    private static void run(Player p, String cmd) {
        p.closeInventory();
        p.performCommand(cmd);
    }

    void open(Player p, String id) {
        Menu m = switch (id) {
            case "teams" -> teams(p);
            case "classes" -> classes();
            case "events" -> events(p);
            case "rules" -> rules();
            default -> main(p);
        };
        p.openInventory(m.inv);
    }

    private Menu main(Player p) {
        Menu m = frame("main", "&4&lᴇᴠᴀᴅᴇ ɴᴇᴛᴡᴏʀᴋ &8» &0Help", 5);
        put(m, 10, item(Material.BOOK, "&c&lGetting started",
                "&71. &fLeave spawn by one of the four roads.",
                "&72. &fMake or join a team: &c/f create <name>",
                "&73. &fClaim land past the warzone with &c/f claim&f.",
                "&74. &fSet a team home with &c/f sethome&f.",
                "&75. &fMine, build, raid, win KOTHs.",
                "",
                "&7New players get a &f" + hcf.pvpTimerMin + " min &7PvP timer.",
                "&7Grab your free kit with &c/starterkit&7."), null);
        put(m, 12, item(Material.RED_BANNER, "&c&lYour team", "&7Create, join, invite, home,", "&7claim and more.", "", "&e» Click to open"),
                (pl, c) -> open(pl, "teams"));
        put(m, 14, item(Material.GOLDEN_CHESTPLATE, "&c&lClasses", "&7Wear a full set to become an", "&7Archer, Bard, Rogue, Miner or Mage.", "&7Class kits are crate prizes.", "", "&e» Click to pick one &8(/class)"),
                (pl, c) -> hcf.spawnExtras.classMenu(pl));
        put(m, 20, item(Material.WRITABLE_BOOK, "&e&lDaily missions", "&7Three new missions every day.", "&7Each pays shards, all three", "&7give a crate key.", "", "&e» Click &8(/missions)"),
                (pl, c) -> hcf.progress.missionsCommand(pl));
        put(m, 22, item(Material.TRIPWIRE_HOOK, "&6&lKeys & crates", "&7Your crate keys and how to", "&7earn them. Free key daily.", "", "&e» Click &8(/daily)"),
                (pl, c) -> hcf.spawnShops.keyMaster(pl));
        put(m, 24, item(Material.SKELETON_SKULL, "&c&lYour stats", "&7Kills, deaths, KDR and", "&7your best killstreak.", "", "&e» Click &8(/stats)"),
                (pl, c) -> {
                    pl.closeInventory();
                    hcf.progress.statsCommand(pl, new String[0]);
                });
        put(m, 16, item(Material.BEACON, "&c&lEvents & timers", "&7KOTH, SOTW, your PvP timer", "&7and cooldowns.", "", "&e» Click to open"),
                (pl, c) -> open(pl, "events"));
        put(m, 28, item(Material.GOLDEN_HOE, "&c&lClaims & DTR",
                "&fOne claim per team, up to &c" + hcf.maxSide + "x" + hcf.maxSide + "&f.",
                "&7Must be outside the warzone (&f" + hcf.warzoneRadius + "&7 blocks)",
                "&7and &f" + hcf.buffer + "&7 blocks from other land and roads.",
                "",
                "&fDTR &7(deaths till raidable): &f" + EvadeHCF.dtr(hcf.dtrBase) + "&7 solo, " + (hcf.dtrPerMember > 0 ? "&f" + EvadeHCF.dtr(hcf.dtrPerMember) + "&7 per member for 2+ (max &f" + EvadeHCF.dtr(hcf.dtrCap) + "&7)." : "&f+" + EvadeHCF.dtr(hcf.dtrPer) + "&7 per extra member."),
                "&7Each death costs &f" + EvadeHCF.dtr(hcf.dtrLoss) + "&7 and freezes regen.",
                "&7New teams lose no DTR for &f" + hcf.graceHours + "h&7.",
                "&7At &c0 DTR&7 your team is &craidable&7:",
                "&7enemies can break in and open chests.",
                "&7TNT never breaks claimed blocks."), null);
        put(m, 30, item(Material.IRON_SWORD, "&c&lCombat & deaths",
                "&fCombat tag: &c" + hcf.combatSec + "s&7. Tagged players can't",
                "&7enter spawn or use /spawn or /f home.",
                "&7Logging out tagged leaves a villager for",
                "&7" + hcf.extras.loggerSeconds + "s. If it dies, you die. Use &f/logout&7.",
                "",
                "&fDying = &c" + hcf.banRule() + " deathban &7from the server.",
                "&7Pearls &f" + hcf.pearlSec + "s&7, golden apples &f" + hcf.gappleSec + "s&7,",
                "&7enchanted golden apples &f" + EvadeHCF.time(hcf.godAppleSec) + "&7.",
                "&7No PvP in spawn or during SOTW.",
                "",
                "&fLives: &7earned by winning KOTHs (max " + hcf.extras.maxLives + ").",
                "&f/lives revive <name> &7un-deathbans a friend."), null);
        put(m, 32, item(Material.ENCHANTED_BOOK, "&c&lRules & map kit", "&7Server rules, enchant limits", "&7and items that are turned off.", "", "&e» Click to read"),
                (pl, c) -> open(pl, "rules"));
        boolean took = kitTaken.contains(p.getUniqueId());
        put(m, 34, item(took ? Material.MINECART : Material.CHEST_MINECART, "&c&lStarter kit",
                "&7Stone tools, 32 steak, 16 logs.", "&7Once per map.", "", took ? "&8You already took it." : "&e» Click to claim"),
                (pl, c) -> starterKit(pl));
        put(m, 38, item(Material.FILLED_MAP, "&c&lSpawn map", "&7Spawn is big. Jump to the Market,", "&7Class Hall, Crate Yard, Duel Arena,", "&7Parkour Tower and more.", "", "&e» Click &8(/places)"),
                (pl, c) -> hcf.districts.placesMenu(pl));
        put(m, 42, item(Material.DIAMOND_SWORD, "&c&lDuels & bounties", "&f/duel <player> &71v1, nothing lost", "&f/duel queue &7get matched", "&f/bounty <player> <shards>", "&f/parkour &7tower times"), null);
        put(m, 40, item(Material.BARRIER, "&cClose"), (pl, c) -> pl.closeInventory());
        return m;
    }

    private Menu teams(Player p) {
        Team t = hcf.team(p);
        Menu m = frame("teams", "&4&lᴛᴇᴀᴍꜱ &8» &0" + (t == null ? "No team" : t.name), 5);
        if (t == null) {
            put(m, 11, item(Material.WHITE_BANNER, "&a&lCreate a team", "&7Teams hold &f" + hcf.roster + "&7 players.", "", "&e» Click, then type a name"),
                    (pl, c) -> suggest(pl, "/f create ", "Click to name your team"));
            List<Team> inv = hcf.teams.values().stream().filter(x -> x.invites.contains(p.getUniqueId())).limit(5).collect(Collectors.toList());
            if (inv.isEmpty())
                put(m, 13, item(Material.PAPER, "&f&lNo invites yet", "&7Ask a team leader to run", "&c/f invite " + p.getName()), null);
            for (int i = 0; i < inv.size(); i++) {
                Team x = inv.get(i);
                put(m, 13 + i, item(Material.RED_BANNER, "&a&lJoin " + x.name, "&7" + x.members.size() + "/" + hcf.roster + " members, DTR " + EvadeHCF.dtr(x.dtr), "", "&e» Click to join"),
                        (pl, c) -> run(pl, "f join " + x.name));
            }
        } else {
            List<String> who = new ArrayList<>();
            for (Map.Entry<UUID, Team.Role> e : t.members.entrySet()) {
                OfflinePlayer o = Bukkit.getOfflinePlayer(e.getKey());
                who.add((o.isOnline() ? "&a● " : "&8● &7") + (o.getName() == null ? "?" : o.getName())
                        + (e.getValue() == Team.Role.LEADER ? " &c**" : e.getValue() == Team.Role.CAPTAIN ? " &c*" : ""));
            }
            List<String> lore = new ArrayList<>(List.of("&7DTR: " + (t.raidable() ? "&c" : "&a") + EvadeHCF.dtr(t.dtr) + "&7/" + EvadeHCF.dtr(hcf.maxDtr(t)),
                    "&7Home: &f" + (t.home == null ? "not set" : t.home.getBlockX() + ", " + t.home.getBlockY() + ", " + t.home.getBlockZ()),
                    "&7Claim: &f" + (t.claims.isEmpty() ? "none" : t.claims.get(0).toString()), "&7Kills: &f" + t.kills, ""));
            lore.addAll(who);
            put(m, 4, item(Material.RED_BANNER, "&c&l" + t.name, lore), null);
            put(m, 19, item(Material.RED_BED, "&c&lTeam home", "&7" + hcf.homeWarmup + "s warmup, not while tagged.", "", "&e» Click to go"), (pl, c) -> run(pl, "f home"));
            put(m, 20, item(Material.COMPASS, "&c&lSet home here", "&7Leader or captain, inside your claim.", "", "&e» Click to set"), (pl, c) -> run(pl, "f sethome"));
            put(m, 21, item(Material.GOLDEN_HOE, "&c&lClaim wand", "&7Left and right click two corners,", "&7then &c/f claim confirm&7.", "", "&e» Click to get it"), (pl, c) -> run(pl, "f claim"));
            put(m, 22, item(Material.PLAYER_HEAD, "&c&lInvite a player", "&7" + t.members.size() + "/" + hcf.roster + " members.", "", "&e» Click, then type a name"),
                    (pl, c) -> suggest(pl, "/f invite ", "Click to invite a player"));
            put(m, 23, item(Material.OAK_SIGN, "&c&lTeam chat", "&7Toggle talking to your team only.", "", "&e» Click to toggle"), (pl, c) -> run(pl, "f chat"));
            put(m, 24, item(Material.FILLED_MAP, "&c&lClaims map", "&7Shows nearby claims in chat.", "", "&e» Click"), (pl, c) -> run(pl, "f map"));
            put(m, 25, item(Material.ENDER_EYE, "&c&lStuck?", "&7Teleports you out of enemy land", "&7after " + hcf.stuckWarmup + "s.", "", "&e» Click"), (pl, c) -> run(pl, "f stuck"));
            put(m, 31, item(Material.TNT_MINECART, "&4&lLeave team", "&7Shift-click to leave &f" + t.name + "&7.", "&8(Leaders disband with /f disband)"),
                    (pl, c) -> {
                        if (c.isShiftClick()) run(pl, "f leave");
                    });
        }
        put(m, 29, item(Material.WRITABLE_BOOK, "&c&lAll teams", "&7Lists every team and its DTR.", "", "&e» Click"), (pl, c) -> run(pl, "f list"));
        put(m, 33, item(Material.GOLD_INGOT, "&6&lTop teams", "&7Kills and KOTH wins leaderboard.", "", "&e» Click"), (pl, c) -> run(pl, "f top"));
        back(m, 36);
        return m;
    }

    private Menu classes() {
        Menu m = frame("classes", "&4&lᴄʟᴀꜱꜱᴇꜱ &8» &0Wear a full set", 4);
        put(m, 10, item(Material.DIAMOND_CHESTPLATE, "&b&lDiamond", "&7No effects, best armour.", "&7What most of your team wears."), null);
        put(m, 12, item(Material.GOLDEN_CHESTPLATE, "&6&lBard &7(gold)",
                "&fSpeed II, Regeneration I, Resistance II",
                "&7Gains &fenergy&7 (+1/s, max 100).",
                "&7Hold an item to buff you and teammates in 20 blocks:",
                "&f sugar, iron, blaze powder, ghast tear,",
                "&f feather, magma cream",
                "&7Right-click it to spend energy on a burst.",
                "&7No bursts in spawn or with a PvP timer."), null);
        put(m, 13, item(Material.LEATHER_CHESTPLATE, "&a&lArcher &7(leather)",
                "&fSpeed III, Resistance II",
                "&7Critical arrows &cmark&7 the target for 10s:",
                "&7they glow and take &c+25%&7 damage."), null);
        put(m, 14, item(Material.CHAINMAIL_CHESTPLATE, "&7&lRogue &7(chain)",
                "&fSpeed III, Jump Boost II, Resistance I",
                "&7Hit from behind with a &6gold sword&7",
                "&7to &cbackstab&7 for 3 hearts.",
                "&7The sword breaks; 10s cooldown."), null);
        put(m, 16, item(Material.GOLDEN_HELMET, "&5&lMage &7(gold helmet + boots, chain body)",
                "&fSpeed II, Regeneration I, Resistance II",
                "&7Gains &fenergy&7. Right-click to curse enemies",
                "&7within 15 blocks:",
                "&f coal &7weakness, &fspider eye &7wither,",
                "&f slime ball &7slowness, &fgold nugget &7poison,",
                "&f rotten flesh &7hunger, &fink sac &7blindness"), null);
        put(m, 15, item(Material.IRON_CHESTPLATE, "&f&lMiner &7(iron)",
                "&fHaste II, Fire Resistance, Night Vision",
                "&7Invisible while deep underground", "&7(lost for 10s when you fight)."), null);
        put(m, 22, item(Material.PAPER, "&c&lTeam limits",
                "&7Each team can run at most:",
                "&f " + hcf.classes.limit(Classes.Kit.BARD) + " Bards, " + hcf.classes.limit(Classes.Kit.ARCHER) + " Archers,",
                "&f " + hcf.classes.limit(Classes.Kit.ROGUE) + " Rogues, " + hcf.classes.limit(Classes.Kit.MAGE) + " Mage",
                "&7Extra class armour gives no effects."), null);
        back(m, 27);
        return m;
    }

    private Menu events(Player p) {
        Menu m = frame("events", "&4&lᴇᴠᴇɴᴛꜱ &8» &0Timers", 5);
        long sotwLeft = (hcf.sotwEnd - System.currentTimeMillis()) / 1000;
        put(m, 10, item(Material.CLOCK, "&e&lSOTW", hcf.sotw() ? "&aOn: &fPvP is off for " + EvadeHCF.time(sotwLeft) : "&7Off. PvP is on.",
                "&7Start of the World: a PvP-free", "&7start when a new map opens."), null);
        List<String> k = new ArrayList<>(List.of("&7Daily at &f" + String.join(", ", hcf.extras.kothTimes) + " ET&7. Stand in the cap zone for", "&f" + hcf.getConfig().getInt("koth.cap-minutes", 5) + " min&7. Getting knocked out resets it.", ""));
        k.addAll(hcf.koth.lines());
        put(m, 12, item(Material.BEACON, "&9&lKOTH", k), null);
        Integer pt = hcf.pvpTimer.get(p.getUniqueId());
        boolean has = hcf.hasPvpTimer(p);
        put(m, 14, item(has ? Material.TOTEM_OF_UNDYING : Material.IRON_SWORD, "&a&lPvP timer",
                has ? "&fYou're protected for &a" + EvadeHCF.time(pt == null ? 0 : pt) : "&7You have no PvP timer.",
                "&7With a timer you can't hurt or be hurt,",
                "&7and can't enter other teams' claims.",
                "", has ? "&cShift-click to drop it now" : ""),
                (pl, c) -> {
                    if (has && c.isShiftClick()) run(pl, "pvp enable");
                });
        Long ban = hcf.deathban.get(p.getUniqueId());
        put(m, 16, item(Material.SKELETON_SKULL, "&c&lDeathbans", "&7Dying bans you from the server", "&7for &f" + hcf.deathbanMin + " min&7, or &f" + hcf.getConfig().getInt("repeat-deathban-minutes", 10) + " min &7if it's", "&7your 2nd death in 30 min.",
                "&7Your team loses &f" + EvadeHCF.dtr(hcf.dtrLoss) + " DTR&7."), null);
        put(m, 20, item(Material.GOLDEN_HELMET, "&6&lConquest", "&7Weekly, " + hcf.conquest.next(),
                "&7Four shrines at the Conquest Grounds",
                "&7(south road) go live. Hold one with",
                "&7only your team on it to score.",
                "&7First team to &f" + hcf.getConfig().getInt("conquest.points-to-win", 150) + "&7 points wins",
                "&7shards, a life each and F-Top points."), null);
        put(m, 24, item(Material.CHEST, "&c&lCare packages", "&7A loot chest drops in the wilderness",
                "&7every &f" + hcf.getConfig().getInt("care-package.every-minutes", 45) + " min &7when " + hcf.getConfig().getInt("care-package.min-players", 4) + "+ players are on.",
                "&7Its coordinates go out in chat."), null);
        put(m, 31, item(Material.RED_BANNER, "&4&lCitadel", "&7Weekly, " + hcf.community.citadelNext(),
                "&7Hold the keep on the north road with",
                "&7only your team for &f" + EvadeHCF.time(hcf.getConfig().getInt("citadel.cap-seconds", 300)) + "&7. Contesting pauses it.",
                "&7Winners hold it for the week and get",
                "&7keys, shards, a life each and F-Top points."), null);
        put(m, 29, item(Material.QUARTZ_STAIRS, "&b&lStairway to Heaven", "&7" + hcf.eventsPlus.stairNext(),
                "&7Race up the giant staircase in the", "&7south-east corner of the warzone.", "&7Hold the gold summit alone for a minute.", "&7Knock people off: falling never hurts."), null);
        put(m, 33, item(Material.AMETHYST_BLOCK, "&5&lDestroy the Core", "&7" + hcf.eventsPlus.dtcNext(),
                "&7The core wakes in the Core Sanctum,", "&7in the north-west corner of the warzone.", "&7Mine it down. The team with the", "&7most breaks wins a key and shards."), null);
        put(m, 22, item(Material.NETHERITE_SWORD, "&d&lFaction tournament",
                "&7Staff open sign-ups. Leaders join with",
                "&f/tournament join&7. Teams fight in a sky arena",
                "&7with the same kit. Nothing is lost.",
                "&7Winners get shards and F-Top points."), null);
        back(m, 36);
        return m;
    }

    private Menu rules() {
        Menu m = frame("rules", "&4&lʀᴜʟᴇꜱ &8» &0Map kit", 4);
        put(m, 11, item(Material.PAPER, "&c&lRules",
                "&f1. &7No cheats, macros or x-ray.",
                "&f2. &7No bug abuse. Report bugs to staff.",
                "&f3. &7Teams max &f" + hcf.roster + "&7. No teaming with other teams.",
                "&f4. &7No logging out to dodge a fight.",
                "&f5. &7No hate speech or doxxing.",
                "&f6. &7Punished unfairly? &f/appeal &7- read by",
                "&7   staff who weren't involved.",
                "&f7. &7See a cheater? &f/report <name> <why>",
                "",
                "&c&lNo store, ever. &7Nothing here is for sale.",
                "&7Rules changes go to a vote: &f/poll",
                "",
                "&8NOT AN OFFICIAL MINECRAFT SERVER. NOT APPROVED",
                "&8BY OR ASSOCIATED WITH MOJANG OR MICROSOFT."), null);
        List<String> kit = new ArrayList<>(List.of("&7Highest level from tables and anvils:"));
        hcf.enchantCaps.entrySet().stream().sorted(Comparator.comparing(e -> e.getKey().getKey().getKey()))
                .forEach(e -> kit.add("&f " + nice(e.getKey().getKey().getKey()) + " &8» " + (e.getValue() == 0 ? "&cdisabled" : "&a" + e.getValue())));
        put(m, 13, item(Material.ENCHANTED_BOOK, "&c&lMap kit", kit), null);
        List<String> off = new ArrayList<>(List.of("&7Can't be crafted or used here:"));
        hcf.banned.stream().map(x -> nice(x.name())).sorted().forEach(x -> off.add("&f " + x));
        put(m, 15, item(Material.BARRIER, "&c&lTurned off", off), null);
        back(m, 27);
        return m;
    }

    private static String nice(String s) {
        String[] w = s.toLowerCase(Locale.ROOT).split("_");
        StringBuilder b = new StringBuilder();
        for (String x : w) b.append(b.length() == 0 ? "" : " ").append(Character.toUpperCase(x.charAt(0))).append(x.substring(1));
        return b.toString();
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Menu m)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getView().getTopInventory()) return;
        BiConsumer<Player, ClickType> a = m.actions.get(e.getRawSlot());
        if (a == null) return;
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.4f, 1.2f);
        a.accept(p, e.getClick());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHelp(org.bukkit.event.player.PlayerCommandPreprocessEvent e) {
        String m = e.getMessage().trim().toLowerCase(Locale.ROOT);
        if (m.equals("/help") || m.equals("/?") || m.equals("/menu")) {
            e.setCancelled(true);
            open(e.getPlayer(), "main");
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }
}
