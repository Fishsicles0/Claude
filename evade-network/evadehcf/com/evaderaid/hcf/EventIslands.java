package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.io.File;
import java.util.*;

/**
 * HCF event islands (John, Dec 14: "event islands that boost farming or have island buffs").
 * Three floating islands out in the wilderness, each reached by ladder pillars. A team that holds the
 * capture pad alone for 60 seconds owns the island for 45 minutes (or until someone takes it):
 * <ul>
 * <li>Harvest Isle: crops in the holding team's claims grow an extra stage half the time.</li>
 * <li>Hunter's Isle: mobs the team kills drop double loot and double XP (grinders included).</li>
 * <li>Miner's Isle: Haste I in the HCF world, and ores the team mines drop extra a third of the time.</li>
 * </ul>
 * /hcf islands build | undo | status. Every block changed is logged in islands.yml, so undo puts the land back.
 */
final class EventIslands implements Listener {
    enum Kind {
        HARVEST("&a&lHarvest Isle", "&aCrops in your claims grow faster.", Material.HAY_BLOCK),
        HUNTER("&c&lHunter's Isle", "&cDouble mob drops and XP.", Material.BONE_BLOCK),
        MINER("&b&lMiner's Isle", "&bHaste I and extra ore drops.", Material.IRON_ORE);
        final String name, perk;
        final Material decor;

        Kind(String name, String perk, Material decor) {
            this.name = name;
            this.perk = perk;
            this.decor = decor;
        }
    }

    static final int CAP = 60, R = 9;
    static final long HOLD_MS = 45 * 60_000L;

    final class Isle {
        final Kind kind;
        final int x, y, z, ground;
        String holder; // team id
        long until;
        String capper;
        int progress;

        Isle(Kind kind, int x, int y, int z, int ground) {
            this.kind = kind;
            this.x = x;
            this.y = y;
            this.z = z;
            this.ground = ground;
        }

        Location pad() {
            return new Location(hcf.world(), x + 0.5, y + 1, z + 0.5);
        }

        boolean contains(Block b) {
            return Math.abs(b.getX() - x) <= R + 3 && Math.abs(b.getZ() - z) <= R + 3 && b.getY() >= ground && b.getY() <= y + 10;
        }

        Team team() {
            return holder == null ? null : hcf.teams.get(holder);
        }
    }

    private final EvadeHCF hcf;
    private final File file;
    private final LinkedHashMap<String, String> before = new LinkedHashMap<>();
    final List<Isle> isles = new ArrayList<>();
    private static final Random RND = new Random();

    EventIslands(EvadeHCF hcf) {
        this.hcf = hcf;
        file = new File(hcf.getDataFolder(), "islands.yml");
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        for (String s : y.getStringList("blocks")) {
            int i = s.indexOf('|');
            if (i > 0) before.put(s.substring(0, i), s.substring(i + 1));
        }
        for (String s : y.getStringList("isles")) {
            String[] q = s.split(" ");
            try {
                Isle is = new Isle(Kind.valueOf(q[0]), Integer.parseInt(q[1]), Integer.parseInt(q[2]), Integer.parseInt(q[3]), Integer.parseInt(q[4]));
                if (q.length >= 7 && !q[5].equals("-")) {
                    is.holder = q[5];
                    is.until = Long.parseLong(q[6]);
                }
                isles.add(is);
            } catch (Exception ignored) {
            }
        }
        Bukkit.getPluginManager().registerEvents(this, hcf);
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 20L, 20L);
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        List<String> out = new ArrayList<>(before.size());
        for (var e : before.entrySet()) out.add(e.getKey() + "|" + e.getValue());
        y.set("blocks", out);
        List<String> is = new ArrayList<>();
        for (Isle i : isles) is.add(i.kind + " " + i.x + " " + i.y + " " + i.z + " " + i.ground + " " + (i.holder == null ? "-" : i.holder) + " " + i.until);
        y.set("isles", is);
        try {
            y.save(file);
        } catch (Exception ex) {
            hcf.getLogger().warning("islands.yml save failed: " + ex);
        }
    }

    private void put(Block b, BlockData d) {
        before.putIfAbsent(b.getWorld().getName() + " " + b.getX() + " " + b.getY() + " " + b.getZ(), b.getBlockData().getAsString());
        b.setBlockData(d, false);
    }

    private void put(Block b, Material m) {
        put(b, m.createBlockData());
    }

    private void say(CommandSender s, String m) {
        hcf.getLogger().info(EvadeHCF.strip(m));
        if (s != null && !(s instanceof org.bukkit.command.ConsoleCommandSender)) EvadeHCF.msg(s, m);
    }

    // ---------------------------------------------------------------- building

    private int groundAt(World w, int x, int z) {
        int y = w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        while (y > w.getMinHeight() && !w.getBlockAt(x, y, z).getType().isSolid()) y--;
        return y;
    }

    /** Wild, unclaimed, dry land with nothing in the island's space. */
    private boolean siteOk(World w, int x, int z) {
        for (int dx = -R - 4; dx <= R + 4; dx += 4)
            for (int dz = -R - 4; dz <= R + 4; dz += 4) {
                Location l = new Location(w, x + dx, 64, z + dz);
                if (hcf.zone(l) != EvadeHCF.Zone.WILDERNESS) return false;
            }
        Block top = w.getBlockAt(x, w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING), z);
        return !top.isLiquid();
    }

    void build(CommandSender s) {
        if (!before.isEmpty()) {
            EvadeHCF.bad(s, "The event islands are already in. /hcf islands undo first.");
            return;
        }
        World w = hcf.world();
        if (w == null) return;
        int dist = Math.min(hcf.warzoneRadius + 130, Math.max(hcf.warzoneRadius + 40, hcf.borderRadius - 80));
        isles.clear();
        Kind[] kinds = Kind.values();
        List<String> miss = new ArrayList<>();
        for (int i = 0; i < kinds.length; i++) {
            // on the diagonals, halfway between the four spawn roads (the old 3-way spread put Miner's Isle on the north road)
            double base = Math.PI / 4 + i * Math.PI / 2;
            Isle made = null;
            for (int tries = 0; tries < 24 && made == null; tries++) {
                double a = base + (tries % 2 == 0 ? 1 : -1) * (tries / 2) * 0.04; // stays within about 25 degrees of the diagonal
                int r = dist + (tries / 8) * 20;
                int x = (int) Math.round(Math.cos(a) * r), z = (int) Math.round(Math.sin(a) * r);
                if (!siteOk(w, x, z)) continue;
                int hi = Integer.MIN_VALUE, lo = Integer.MAX_VALUE;
                for (int dx = -R; dx <= R; dx += 3)
                    for (int dz = -R; dz <= R; dz += 3) {
                        int g = groundAt(w, x + dx, z + dz);
                        hi = Math.max(hi, w.getHighestBlockYAt(x + dx, z + dz, HeightMap.MOTION_BLOCKING));
                        lo = Math.min(lo, g);
                    }
                int y = Math.min(w.getMaxHeight() - 20, hi + 18);
                made = new Isle(kinds[i], x, y, z, lo);
            }
            if (made == null) miss.add(kinds[i].name());
            else isles.add(made);
        }
        if (!miss.isEmpty()) {
            isles.clear();
            say(s, "Event islands not built: no free wilderness for " + String.join(", ", miss) + ". Nothing was changed.");
            return;
        }
        for (Isle is : isles) island(w, is);
        save();
        StringBuilder at = new StringBuilder();
        for (Isle is : isles) at.append(" ").append(EvadeHCF.strip(is.kind.name)).append(" (").append(is.x).append(", ").append(is.y).append(", ").append(is.z).append(")");
        say(s, "Event islands in:" + at + " (" + before.size() + " blocks logged; /hcf islands undo).");
    }

    private static final Set<Material> NATURAL = EnumSet.of(Material.GRASS_BLOCK, Material.DIRT, Material.COARSE_DIRT, Material.STONE,
            Material.ANDESITE, Material.DIORITE, Material.GRANITE, Material.GRAVEL, Material.PODZOL, Material.ROOTED_DIRT, Material.DIRT_PATH,
            Material.SHORT_GRASS, Material.TALL_GRASS, Material.FERN, Material.DANDELION, Material.POPPY, Material.AIR);

    /**
     * Smooths the ground round an island so it doesn't sit over 1-block terraces with bare dirt faces (John, Dec 15:
     * "scarred" ground). Each column moves at most 3 blocks towards the 5x5 average; trees, water and builds are left.
     */
    private void smoothGround(World w, int cx, int cz, int rad) {
        int n = rad * 2 + 1;
        int[][] h = new int[n][n];
        boolean[][] skip = new boolean[n][n];
        for (int i = 0; i < n; i++)
            for (int j = 0; j < n; j++) {
                int x = cx - rad + i, z = cz - rad + j;
                h[i][j] = groundAt(w, x, z);
                Material top = w.getBlockAt(x, h[i][j], z).getType(), above = w.getBlockAt(x, h[i][j] + 1, z).getType();
                skip[i][j] = !NATURAL.contains(top) || !NATURAL.contains(above) || hcf.zone(new Location(w, x, 64, z)) != EvadeHCF.Zone.WILDERNESS;
            }
        for (int pass = 0; pass < 2; pass++) {
            int[][] out = new int[n][n];
            for (int i = 0; i < n; i++)
                for (int j = 0; j < n; j++) {
                    int sum = 0, c = 0;
                    for (int di = -2; di <= 2; di++)
                        for (int dj = -2; dj <= 2; dj++) {
                            int a = i + di, b = j + dj;
                            if (a < 0 || b < 0 || a >= n || b >= n) continue;
                            sum += h[a][b];
                            c++;
                        }
                    out[i][j] = Math.round(sum / (float) c);
                }
            for (int i = 0; i < n; i++)
                for (int j = 0; j < n; j++) {
                    if (skip[i][j]) continue;
                    double edge = Math.max(Math.abs(i - rad), Math.abs(j - rad)) / (double) rad; // feather into the land outside
                    int want = (int) Math.round(out[i][j] * (1 - edge * edge) + h[i][j] * edge * edge);
                    want = Math.max(h[i][j] - 3, Math.min(h[i][j] + 3, want));
                    int x = cx - rad + i, z = cz - rad + j;
                    if (want > h[i][j]) for (int y = h[i][j]; y < want; y++) put(w.getBlockAt(x, y, z), Material.DIRT);
                    else if (want < h[i][j]) for (int y = h[i][j]; y > want; y--) put(w.getBlockAt(x, y, z), Material.AIR);
                    if (want != h[i][j]) {
                        put(w.getBlockAt(x, want, z), Material.GRASS_BLOCK);
                        Block up = w.getBlockAt(x, want + 1, z);
                        if (!up.getType().isAir() && NATURAL.contains(up.getType())) put(up, Material.AIR);
                    }
                    h[i][j] = want;
                }
        }
    }

    private void island(World w, Isle is) {
        int cx = is.x, cy = is.y, cz = is.z;
        smoothGround(w, cx, cz, R + 14);
        for (int dx = -R; dx <= R; dx++)
            for (int dz = -R; dz <= R; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d > R + 0.3) continue;
                // a deep, jagged rock underside that tapers to a point, like a real floating island
                int depth = (int) Math.round((R + 0.3 - d) * 1.5 + RND.nextDouble() * 2.5);
                if (d < 3 && RND.nextInt(3) == 0) depth += 2 + RND.nextInt(3);
                for (int h = 0; h <= depth; h++) {
                    // no grass or green on event floors (John's rule): each island gets its own earthy top
                    Material top = is.kind == Kind.HARVEST ? (RND.nextInt(4) == 0 ? Material.MUD_BRICKS : Material.PACKED_MUD)
                            : is.kind == Kind.HUNTER ? (RND.nextInt(4) == 0 ? Material.BROWN_TERRACOTTA : Material.SPRUCE_PLANKS)
                            : (RND.nextInt(4) == 0 ? Material.GRAVEL : Material.ANDESITE);
                    int r = RND.nextInt(10);
                    Material m = h == 0 ? top : h == 1 ? (r < 7 ? Material.DIRT : Material.COARSE_DIRT)
                            : h == depth && r < 3 ? Material.MOSSY_COBBLESTONE
                            : r < 5 ? Material.STONE : r < 7 ? Material.ANDESITE : r < 9 ? Material.TUFF : Material.COBBLESTONE;
                    put(w.getBlockAt(cx + dx, cy - h, cz + dz), m);
                }
                for (int h = 1; h <= 6; h++) put(w.getBlockAt(cx + dx, cy + h, cz + dz), Material.AIR);
            }
        // capture pad: 5x5 stone bricks, lodestone in the middle, lantern posts at the corners
        for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++)
                put(w.getBlockAt(cx + dx, cy, cz + dz), dx == 0 && dz == 0 ? Material.LODESTONE : Math.abs(dx) == 2 || Math.abs(dz) == 2 ? Material.POLISHED_ANDESITE : Material.STONE_BRICKS);
        for (int[] c : new int[][]{{-3, -3}, {3, -3}, {-3, 3}, {3, 3}}) {
            put(w.getBlockAt(cx + c[0], cy + 1, cz + c[1]), Material.SPRUCE_FENCE);
            put(w.getBlockAt(cx + c[0], cy + 2, cz + c[1]), Material.LANTERN);
        }
        // the island's theme: low single blocks round the rim, no tall pillars
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4 + RND.nextDouble() * 0.3;
            int x = cx + (int) Math.round(Math.cos(a) * 6.5), z = cz + (int) Math.round(Math.sin(a) * 6.5);
            put(w.getBlockAt(x, cy + 1, z), is.kind.decor);
        }
        // a 3x3 stone brick tower on the east and west, ground to island edge, ladder up its outer face
        for (int side : new int[]{-1, 1}) {
            int tx = cx + side * (R + 2), lx = cx + side * (R + 4);
            int g = Integer.MAX_VALUE;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) g = Math.min(g, groundAt(w, tx + dx, cz + dz));
            for (int y = g; y <= cy; y++)
                for (int dx = -1; dx <= 1; dx++)
                    for (int dz = -1; dz <= 1; dz++) {
                        boolean corner = Math.abs(dx) == 1 && Math.abs(dz) == 1;
                        Material m = y == cy ? Material.STONE_BRICKS : (y - g) % 6 == 5 ? Material.CHISELED_STONE_BRICKS
                                : corner ? Material.POLISHED_ANDESITE : RND.nextInt(5) == 0 ? Material.MOSSY_STONE_BRICKS : Material.STONE_BRICKS;
                        put(w.getBlockAt(tx + dx, y, cz + dz), m);
                    }
            for (int y = g + 1; y <= cy + 1; y++) {
                Directional lad = (Directional) Material.LADDER.createBlockData();
                lad.setFacing(side > 0 ? BlockFace.EAST : BlockFace.WEST);
                put(w.getBlockAt(lx, y, cz), lad);
            }
            // a lantern on each tower top
            put(w.getBlockAt(tx, cy + 1, cz + 1), Material.LANTERN);
        }
    }
    int undo() {
        List<Map.Entry<String, String>> list = new ArrayList<>(before.entrySet());
        Collections.reverse(list);
        int n = 0;
        for (var e : list) {
            String[] p = e.getKey().split(" ");
            World w = Bukkit.getWorld(p[0]);
            if (w == null) continue;
            try {
                w.getBlockAt(Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3])).setBlockData(Bukkit.createBlockData(e.getValue()), false);
                n++;
            } catch (Exception ignored) {
            }
        }
        before.clear();
        isles.clear();
        save();
        return n;
    }

    void command(CommandSender s, String[] a) {
        String sub = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "status";
        switch (sub) {
            case "build" -> build(s);
            case "undo" -> say(s, "Event islands removed: " + undo() + " blocks put back.");
            default -> {
                if (isles.isEmpty()) EvadeHCF.msg(s, "&7Event islands: not built &8(/hcf islands build | undo)");
                for (Isle is : isles) {
                    Team t = is.team();
                    EvadeHCF.msg(s, is.kind.name + " &8» &f" + is.x + ", " + is.z + " &8• " + (t == null ? "&7unclaimed" : "&7held by &c" + t.name + " &7for " + EvadeHCF.time((int) ((is.until - System.currentTimeMillis()) / 1000))) + " &8• " + is.kind.perk);
                }
            }
        }
    }

    // ---------------------------------------------------------------- capturing

    private boolean active(Player p) {
        Long t = Ranks.ACTIVE.get(p.getUniqueId());
        return t != null && System.currentTimeMillis() - t < Ranks.AFK_AFTER_MS;
    }

    private void tick() {
        World w = hcf.world();
        if (w == null || isles.isEmpty()) return;
        long now = System.currentTimeMillis();
        boolean dirty = false;
        for (Isle is : isles) {
            if (is.holder != null && (now > is.until || is.team() == null)) {
                Team t = is.team();
                is.holder = null;
                dirty = true;
                for (Player p : w.getPlayers()) p.sendMessage(EvadeHCF.c(is.kind.name + " &8» &7" + (t == null ? "It" : "&c" + t.name + "&7's hold") + " ran out. It's up for grabs at &f" + is.x + ", " + is.z + "&7."));
            }
            Location pad = is.pad();
            Set<String> teams = new HashSet<>();
            List<Player> on = new ArrayList<>();
            for (Player p : w.getPlayers()) {
                if (p.getGameMode() != GameMode.SURVIVAL || p.isDead() || !active(p)) continue;
                if (Math.abs(p.getX() - pad.getX()) > 2.6 || Math.abs(p.getZ() - pad.getZ()) > 2.6 || Math.abs(p.getY() - pad.getY()) > 3) continue;
                Team t = hcf.team(p);
                if (t == null) continue;
                teams.add(t.id);
                on.add(p);
            }
            if (teams.size() == 1) {
                String tid = teams.iterator().next();
                if (tid.equals(is.holder)) {
                    is.until = Math.max(is.until, now + HOLD_MS); // standing on your own island keeps it
                    is.capper = null;
                    is.progress = 0;
                } else {
                    if (!tid.equals(is.capper)) {
                        is.capper = tid;
                        is.progress = 0;
                    }
                    is.progress++;
                    for (Player p : on) p.sendActionBar(EvadeHCF.c(is.kind.name + " &8» &7Capturing &f" + is.progress + "/" + CAP + "s"));
                    if (is.progress >= CAP) {
                        Team t = hcf.teams.get(tid);
                        is.holder = tid;
                        is.until = now + HOLD_MS;
                        is.capper = null;
                        is.progress = 0;
                        dirty = true;
                        for (Player p : w.getPlayers())
                            p.sendMessage(EvadeHCF.c(is.kind.name + " &8» &c" + (t == null ? "A team" : t.name) + " &7took the island for 45 minutes! &8(" + is.kind.perk + "&8)"));
                        for (Player p : on) p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.1f);
                    }
                }
            } else {
                if (teams.size() > 1) for (Player p : on) p.sendActionBar(EvadeHCF.c(is.kind.name + " &8» &cContested!"));
                is.capper = null;
                is.progress = 0;
            }
            Team t = is.team();
            w.spawnParticle(Particle.DUST, pad.clone().add(0, 0.2, 0), 10, 2, 0.05, 2,
                    new Particle.DustOptions(t == null ? Color.fromRGB(160, 160, 160) : Color.fromRGB(220, 30, 30), 1.4f));
            if (now / 1000 % 3 == 0) w.spawnParticle(Particle.END_ROD, pad.clone().add(0, 4, 0), 6, 0.2, 3, 0.2, 0);
        }
        // Miner's Isle: Haste I for the holding team, wherever they are in HCF
        for (Isle is : isles)
            if (is.kind == Kind.MINER && is.team() != null && now / 1000 % 3 == 0)
                for (Player p : w.getPlayers())
                    if (hcf.team(p) == is.team()) p.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, 80, 0, true, false, true));
        if (dirty) save();
    }

    private Team holder(Kind k) {
        for (Isle is : isles) if (is.kind == k) return is.team();
        return null;
    }

    // ---------------------------------------------------------------- the buffs

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGH)
    public void onGrow(org.bukkit.event.block.BlockGrowEvent e) {
        Team t = holder(Kind.HARVEST);
        if (t == null || e.getBlock().getWorld() != hcf.world() || hcf.claimAt(e.getBlock().getLocation()) != t) return;
        if (!(e.getNewState().getBlockData() instanceof Ageable ag) || RND.nextBoolean()) return;
        ag.setAge(Math.min(ag.getMaximumAge(), ag.getAge() + 1));
        e.getNewState().setBlockData(ag);
    }

    @EventHandler(ignoreCancelled = true)
    public void onMobDeath(org.bukkit.event.entity.EntityDeathEvent e) {
        if (e.getEntity() instanceof Player) return;
        Player k = e.getEntity().getKiller();
        Team t = holder(Kind.HUNTER);
        if (k == null || t == null || hcf.team(k) != t) return;
        List<ItemStack> extra = new ArrayList<>();
        for (ItemStack i : e.getDrops()) if (i != null) extra.add(i.clone());
        e.getDrops().addAll(extra);
        e.setDroppedExp(e.getDroppedExp() * 2);
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGH)
    public void onOre(org.bukkit.event.block.BlockBreakEvent e) {
        Block b = e.getBlock();
        if (b.getWorld() != hcf.world()) return;
        // the islands themselves can't be broken (staff excepted)
        for (Isle is : isles)
            if (is.contains(b) && before.containsKey(b.getWorld().getName() + " " + b.getX() + " " + b.getY() + " " + b.getZ()) && !EvadeHCF.staff(e.getPlayer())) {
                e.setCancelled(true);
                return;
            }
        Team t = holder(Kind.MINER);
        if (t == null || hcf.team(e.getPlayer()) != t || !b.getType().name().endsWith("_ORE") || RND.nextInt(3) != 0) return;
        if (e.getPlayer().getGameMode() != GameMode.SURVIVAL) return;
        ItemStack tool = e.getPlayer().getInventory().getItemInMainHand();
        if (tool.containsEnchantment(org.bukkit.enchantments.Enchantment.SILK_TOUCH)) return;
        Location at = b.getLocation().add(0.5, 0.5, 0.5);
        for (ItemStack i : b.getDrops(tool, e.getPlayer())) b.getWorld().dropItemNaturally(at, i);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(org.bukkit.event.block.BlockPlaceEvent e) {
        Block b = e.getBlock();
        if (b.getWorld() != hcf.world() || EvadeHCF.staff(e.getPlayer())) return;
        for (Isle is : isles)
            if (is.contains(b) && b.getY() >= is.y - 1) {
                e.setCancelled(true);
                EvadeHCF.bad(e.getPlayer(), "You can't build on an event island.");
                return;
            }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBoom(org.bukkit.event.entity.EntityExplodeEvent e) {
        if (e.getLocation().getWorld() != hcf.world() || before.isEmpty()) return;
        e.blockList().removeIf(b -> before.containsKey(b.getWorld().getName() + " " + b.getX() + " " + b.getY() + " " + b.getZ()));
    }
}
