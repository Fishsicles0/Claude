package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.io.File;
import java.time.LocalDate;
import java.util.*;

/**
 * Spreads spawn out into themed areas (Hall of Fame, Class Hall, Crate Yard, Market, Event Square, Duel Arena, Parkour Tower)
 * with signposts and a /places menu, and runs the three spawn activities: parkour, duels and bounties.
 */
final class SpawnDistricts implements Listener {
    static final String SIGN = "hcf_sign", DUELIST = "hcf_duelist";

    /** ty: the floor height to look for room at (0 = spawn height). Raised courtyards are reached from the plaza signposts. */
    record Area(String id, String name, String blurb, Material icon, int tx, int tz, int ty) {
    }

    static final List<Area> AREAS = List.of(
            new Area("plaza", "&4&lSpawn Plaza", "The Guide, the rules and the roads out.", Material.BEACON, 0, 0, 0),
            new Area("fame", "&6&lHall of Fame", "Top teams, top killers and the podium.", Material.GOLDEN_HELMET, 63, -77, 124),
            new Area("classes", "&a&lClass Hall", "Pick a class and see each class's kit.", Material.BOW, 66, -27, 125),
            new Area("crates", "&e&lCrate Yard", "Open crates and claim your daily key.", Material.CHEST, -65, 78, 105),
            new Area("market", "&b&lMarket", "The Merchant, Black Market and Blacksmith.", Material.EMERALD, -36, 37, 85),
            new Area("events", "&d&lEvent Square", "Event times, bounties and tips.", Material.BELL, -40, -34, 0),
            new Area("duels", "&c&lDuel Arena", "Duels are in KitPvP now. Walk in to go there.", Material.DIAMOND_SWORD, 43, -46, 0),
            new Area("parkour", "&f&lParkour Tower", "Climb it for a daily shard reward.", Material.FEATHER, -40, -62, 0));

    private final EvadeHCF hcf;
    final Map<String, Location> centers = new HashMap<>();
    private final Map<String, Integer> slotNo = new HashMap<>();
    final Set<Long> taken = new HashSet<>();

    SpawnDistricts(EvadeHCF hcf) {
        this.hcf = hcf;
        YamlConfiguration y = hcf.pendingKoth;
        if (y != null) {
            ConfigurationSection s = y.getConfigurationSection("districts");
            if (s != null) for (String k : s.getKeys(false)) {
                List<Integer> v = s.getIntegerList(k);
                if (v.size() == 3) centers.put(k, new Location(null, v.get(0) + 0.5, v.get(1), v.get(2) + 0.5));
            }
            List<Integer> pk = y.getIntegerList("parkour.origin");
            if (pk.size() == 3) pkOrigin = new int[]{pk.get(0), pk.get(1), pk.get(2)};
            List<Integer> du = y.getIntegerList("duels.arena");
            if (du.size() == 3) arena = new int[]{du.get(0), du.get(1), du.get(2)};
            List<Integer> gt = y.getIntegerList("duels.gate");
            if (gt.size() == 3) gate = new int[]{gt.get(0), gt.get(1), gt.get(2)};
            ConfigurationSection b = y.getConfigurationSection("parkour.best");
            if (b != null) for (String k : b.getKeys(false)) best.put(UUID.fromString(k), b.getLong(k));
            ConfigurationSection pd = y.getConfigurationSection("parkour.day");
            if (pd != null) for (String k : pd.getKeys(false)) pkDay.put(UUID.fromString(k), pd.getString(k));
            ConfigurationSection dw = y.getConfigurationSection("duels.record");
            if (dw != null) for (String k : dw.getKeys(false)) {
                List<Integer> v = dw.getIntegerList(k);
                if (v.size() == 2) record.put(UUID.fromString(k), new int[]{v.get(0), v.get(1)});
            }
            ConfigurationSection bo = y.getConfigurationSection("bounties");
            if (bo != null) for (String k : bo.getKeys(false)) bounty.put(UUID.fromString(k), bo.getInt(k));
            ConfigurationSection nm = y.getConfigurationSection("district-names");
            if (nm != null) for (String k : nm.getKeys(false)) names.put(UUID.fromString(k), nm.getString(k));
        }
        if (pkOrigin != null) index();
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 20L, 20L);
    }

    void save(YamlConfiguration y) {
        centers.forEach((k, l) -> y.set("districts." + k, List.of(l.getBlockX(), l.getBlockY(), l.getBlockZ())));
        if (pkOrigin != null) y.set("parkour.origin", List.of(pkOrigin[0], pkOrigin[1], pkOrigin[2]));
        if (arena != null) y.set("duels.arena", List.of(arena[0], arena[1], arena[2]));
        if (gate != null) y.set("duels.gate", List.of(gate[0], gate[1], gate[2]));
        best.forEach((u, t) -> y.set("parkour.best." + u, t));
        pkDay.forEach((u, d) -> y.set("parkour.day." + u, d));
        record.forEach((u, r) -> y.set("duels.record." + u, List.of(r[0], r[1])));
        bounty.forEach((u, n) -> {
            if (n > 0) y.set("bounties." + u, n);
        });
        names.forEach((u, n) -> y.set("district-names." + u, n));
    }

    private String name(UUID u) {
        Player p = Bukkit.getPlayer(u);
        if (p != null) names.put(u, p.getName());
        return names.getOrDefault(u, "?");
    }

    // ================================================================ finding room

    static long key(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    private static long key(int x, int y, int z) {
        return ((long) (x & 0x3ffffff) << 38) | ((long) (z & 0x3ffffff) << 12) | (y & 0xfff);
    }

    /** A spot near (tx, tz) where a circle of the given radius is walkable, flat, and clear for {@code height} blocks. */
    private Location findOpen(World w, int tx, int tz, int refY, int rad, int height, int search) {
        for (int d = 0; d <= search; d++)
            for (int x = tx - d; x <= tx + d; x++)
                for (int z = tz - d; z <= tz + d; z++) {
                    if (Math.max(Math.abs(x - tx), Math.abs(z - tz)) != d) continue;
                    if (Math.abs(x) + rad > hcf.spawnRadius - 2 || Math.abs(z) + rad > hcf.spawnRadius - 2) continue;
                    int y = hcf.standY(w, x, z, refY - 1);
                    if (y == Integer.MIN_VALUE) continue;
                    if (clear(w, x, y, z, rad, height)) return new Location(w, x + 0.5, y, z + 0.5);
                }
        return null;
    }

    /** Like findOpen, but only the middle has to be walkable: the rest just needs open air above (for the tower). */
    private Location findSky(World w, int tx, int tz, int refY, int rad, int height, int search) {
        for (int d = 0; d <= search; d++)
            for (int x = tx - d; x <= tx + d; x++)
                for (int z = tz - d; z <= tz + d; z++) {
                    if (Math.max(Math.abs(x - tx), Math.abs(z - tz)) != d) continue;
                    if (Math.abs(x) + rad > hcf.spawnRadius - 2 || Math.abs(z) + rad > hcf.spawnRadius - 2) continue;
                    int y = hcf.standY(w, x, z, refY - 1);
                    if (y == Integer.MIN_VALUE || !clear(w, x, y, z, 1, 3)) continue;
                    // the start step (east of the middle) needs ground under it and room to walk up to it
                    boolean ok = w.getBlockAt(x + 6, y - 1, z).getType().isSolid() && w.getBlockAt(x + 7, y - 1, z).getType().isSolid()
                            && w.getBlockAt(x + 7, y, z).getType().isAir() && w.getBlockAt(x + 7, y + 1, z).getType().isAir() && w.getBlockAt(x + 8, y + 1, z).getType().isAir();
                    for (int dx = -rad; dx <= rad && ok; dx++)
                        for (int dz = -rad; dz <= rad && ok; dz++) {
                            if (dx * dx + dz * dz > rad * rad + 1) continue;
                            for (int h = 0; h <= height && ok; h++) if (!w.getBlockAt(x + dx, y + h, z + dz).getType().isAir()) ok = false;
                        }
                    if (ok) return new Location(w, x + 0.5, y, z + 0.5);
                }
        return null;
    }

    private boolean clear(World w, int x, int y, int z, int rad, int height) {
        for (int dx = -rad; dx <= rad; dx++)
            for (int dz = -rad; dz <= rad; dz++) {
                if (dx * dx + dz * dz > rad * rad) continue;
                Block g = w.getBlockAt(x + dx, y - 1, z + dz);
                if (!g.getType().isSolid() || g.isLiquid()) {
                    Block g2 = w.getBlockAt(x + dx, y, z + dz); // a slab or carpet step up is fine
                    if (!(g2.getType().isSolid() && w.getBlockAt(x + dx, y + 1, z + dz).getType().isAir())) return false;
                }
                for (int h = 1; h <= height; h++) if (!w.getBlockAt(x + dx, y + h, z + dz).getType().isAir()) return false;
            }
        return true;
    }

    /** Where an area's middle is. Found once on open ground near its target and remembered. */
    Location center(String id) {
        World w = hcf.world();
        Location c = id.equals("plaza") ? null : centers.get(id);
        if (c != null) {
            Location l = c.clone();
            l.setWorld(w);
            return l;
        }
        Location s = hcf.hcfSpawn();
        if (id.equals("plaza")) return new Location(w, s.getBlockX() + 0.5, s.getBlockY(), s.getBlockZ() + 0.5);
        Area a = area(id);
        int ry = a == null || a.ty() == 0 ? s.getBlockY() : a.ty();
        Location f = a == null ? null : findOpen(w, a.tx(), a.tz(), ry, 3, 3, 16);
        if (f == null) f = a == null ? s : findOpen(w, a.tx(), a.tz(), ry, 1, 2, 20);
        if (f == null) f = s;
        centers.put(id, f.clone());
        return f;
    }

    static Area area(String id) {
        for (Area a : AREAS) if (a.id().equals(id)) return a;
        return null;
    }

    /** Clears remembered spots so /hcf npcs looks again (the activities keep theirs). */
    void begin() {
        slotNo.clear();
        taken.clear();
        centers.keySet().removeIf(k -> !k.equals("parkour") && !k.equals("duels"));
        eventSpots = null;
    }

    private List<Location> eventSpots;

    /**
     * Event Square laid out on purpose: the Herald on the most open spot of the square (on a small paved dais), and
     * the three boards (events, tips, bounties) round him, each at least five blocks from the others so they never
     * overlap, all facing him. 0 is the Herald, 1..3 the boards; null if there is no room for that one.
     */
    Location eventSpot(int i) {
        if (eventSpots == null) eventSpots = layEventSquare();
        return i < eventSpots.size() ? eventSpots.get(i) : null;
    }

    private List<Location> layEventSquare() {
        List<Location> out = new ArrayList<>();
        Location c = center("events");
        World w = c.getWorld();
        if (w == null) return out;
        int cy = c.getBlockY(), R = 12;
        // the open, walkable floor of the square, flood-filled from its middle
        Map<Long, Integer> open = new HashMap<>();
        Deque<int[]> q = new ArrayDeque<>();
        int sy = standNear(w, c.getBlockX(), c.getBlockZ(), cy);
        if (sy == Integer.MIN_VALUE) return out;
        open.put(key(c.getBlockX(), c.getBlockZ()), sy);
        q.add(new int[]{c.getBlockX(), c.getBlockZ(), sy});
        while (!q.isEmpty()) {
            int[] p = q.poll();
            for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int x = p[0] + o[0], z = p[1] + o[1];
                if (Math.hypot(x - c.getBlockX(), z - c.getBlockZ()) > R || open.containsKey(key(x, z)) || taken.contains(key(x, z))) continue;
                int y = standNear(w, x, z, p[2]);
                if (y != p[2] || !w.getBlockAt(x, y + 2, z).getType().isAir()) continue;
                open.put(key(x, z), y);
                q.add(new int[]{x, z, y});
            }
        }
        // how far each open spot is from the nearest wall, tree or drop
        Map<Long, Integer> room = new HashMap<>();
        Deque<long[]> bq = new ArrayDeque<>();
        for (long k : open.keySet()) {
            int x = (int) (k >> 32), z = (int) k;
            boolean edge = false;
            for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) edge |= !open.containsKey(key(x + o[0], z + o[1]));
            if (edge) {
                room.put(k, 0);
                bq.add(new long[]{x, z});
            }
        }
        while (!bq.isEmpty()) {
            long[] p = bq.poll();
            int r0 = room.get(key((int) p[0], (int) p[1]));
            for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                long k = key((int) p[0] + o[0], (int) p[1] + o[1]);
                if (!open.containsKey(k) || room.containsKey(k)) continue;
                room.put(k, r0 + 1);
                bq.add(new long[]{p[0] + o[0], p[1] + o[1]});
            }
        }
        if (room.isEmpty()) return out;
        // the Herald: the roomiest spot, nearest the middle on a tie
        long best = 0;
        double bestScore = -1e9;
        for (Map.Entry<Long, Integer> e : room.entrySet()) {
            int x = (int) (e.getKey() >> 32), z = (int) (long) e.getKey();
            double s = Math.min(e.getValue(), 4) * 10 - Math.hypot(x - c.getBlockX(), z - c.getBlockZ());
            if (s > bestScore) {
                bestScore = s;
                best = e.getKey();
            }
        }
        int hx = (int) (best >> 32), hz = (int) best, hy = open.get(best);
        Location herald = new Location(w, hx + 0.5, hy, hz + 0.5);
        out.add(herald);
        // a little dais under him: a chiseled block ringed with smooth stone, flush with the floor
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                Block b = w.getBlockAt(hx + dx, hy - 1, hz + dz);
                if (open.containsKey(key(hx + dx, hz + dz)) && b.getType().isOccluding())
                    b.setType(dx == 0 && dz == 0 ? Material.CHISELED_STONE_BRICKS : Material.SMOOTH_STONE, false);
                taken.add(key(hx + dx, hz + dz));
            }
        // the boards: roomy spots 4 to 8 blocks from him, spread apart
        List<long[]> picks = new ArrayList<>();
        for (double minApart : new double[]{6, 5, 4}) {
            picks.clear();
            List<Map.Entry<Long, Integer>> cand = new ArrayList<>(room.entrySet());
            cand.sort((a, b) -> b.getValue() - a.getValue());
            for (Map.Entry<Long, Integer> e : cand) {
                int x = (int) (e.getKey() >> 32), z = (int) (long) e.getKey();
                double dh = Math.hypot(x - hx, z - hz);
                if (dh < 4 || dh > 8 || e.getValue() < 1) continue;
                boolean ok = true;
                for (long[] p : picks) ok &= Math.hypot(x - p[0], z - p[1]) >= minApart;
                if (ok) picks.add(new long[]{x, z});
                if (picks.size() == 3) break;
            }
            if (picks.size() == 3) break;
        }
        for (long[] p : picks) {
            int x = (int) p[0], z = (int) p[1];
            Location l = new Location(w, x + 0.5, open.get(key(x, z)), z + 0.5);
            l.setYaw((float) Math.toDegrees(Math.atan2(-(herald.getX() - l.getX()), herald.getZ() - l.getZ())));
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) taken.add(key(x + dx, z + dz));
            out.add(l);
        }
        // the Herald looks out at the square
        herald.setYaw((float) Math.toDegrees(Math.atan2(-(c.getX() - herald.getX()), c.getZ() - herald.getZ())));
        hcf.getLogger().info("EVENT SQUARE herald at " + hx + "," + hz + " (room " + room.get(best) + "), " + picks.size() + " boards, open floor " + open.size());
        return out;
    }

    /**
     * The next free spot on a ring round an area, starting on the side away from the plaza and working round both ways,
     * so the things in each area face the middle of it and leave the path in from spawn open.
     */
    /** Feet height within a block of y where you can stand (works under low ceilings, unlike standY). */
    private static int standNear(World w, int x, int z, int y) {
        for (int yy : new int[]{y, y + 1, y - 1}) {
            org.bukkit.block.Block g = w.getBlockAt(x, yy - 1, z);
            if (!g.getType().isSolid() || g.isLiquid()) continue;
            if (w.getBlockAt(x, yy, z).isPassable() && w.getBlockAt(x, yy + 1, z).isPassable() && !w.getBlockAt(x, yy, z).isLiquid()) return yy;
        }
        return Integer.MIN_VALUE;
    }

    /** You can walk in a straight line from the area's middle to x,z: no step over 1 block, head room all the way. */
    private boolean walkable(World w, int x, int y, int z, Location c) {
        double dx = x + 0.5 - c.getX(), dz = z + 0.5 - c.getZ();
        int n = (int) Math.ceil(Math.hypot(dx, dz) * 2);
        int prev = c.getBlockY();
        for (int i = 1; i <= n; i++) {
            int bx = (int) Math.floor(c.getX() + dx * i / n), bz = (int) Math.floor(c.getZ() + dz * i / n);
            int sy = standNear(w, bx, bz, prev);
            if (sy == Integer.MIN_VALUE || Math.abs(sy - prev) > 1) return false;
            if (!w.getBlockAt(bx, sy, bz).isPassable() || !w.getBlockAt(bx, sy + 1, bz).isPassable()) return false;
            prev = sy;
        }
        return prev == y;
    }

    Location slot(String id, double radius, Set<Long> used) {
        // tighter rings if the first one has no room (indoor areas)
        for (double r = radius; r >= 2.0; r = r * 0.7) {
            Location l = slotAt(id, r, used);
            if (l != null) return l;
        }
        hcf.getLogger().warning("No free spot left in the " + id + " area.");
        return null;
    }

    private Location slotAt(String id, double radius, Set<Long> used) {
        Location c = center(id);
        World w = c.getWorld();
        Location s = hcf.hcfSpawn();
        double away = id.equals("plaza") ? Math.PI : Math.atan2(-(c.getX() - s.getX()), c.getZ() - s.getZ());
        int i = slotNo.merge(id + radius, 1, Integer::sum) - 1;
        for (int tries = 0; tries < 14; tries++, i++) {
            int step = (i + 1) / 2;
            double a = away + (i % 2 == 1 ? 1 : -1) * step * (3.2 / radius);
            if (step * (3.2 / radius) > Math.PI) break;
            int tx = (int) Math.floor(c.getX() - Math.sin(a) * radius), tz = (int) Math.floor(c.getZ() + Math.cos(a) * radius);
            for (int d = 0; d <= 2; d++)
                for (int x = tx - d; x <= tx + d; x++)
                    for (int z = tz - d; z <= tz + d; z++) {
                        if (Math.max(Math.abs(x - tx), Math.abs(z - tz)) != d || used.contains(key(x, z))) continue;
                        int y = standNear(w, x, z, c.getBlockY());
                        if (y == Integer.MIN_VALUE || Math.abs(y - c.getBlockY()) > 2 || !w.getBlockAt(x, y + 2, z).getType().isAir()) continue;
                        if (!walkable(w, x, y, z, c)) continue; // not on a lower roof or behind a pillar
                        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) used.add(key(x + dx, z + dz));
                        slotNo.put(id + radius, i + 1);
                        Location l = new Location(w, x + 0.5, y, z + 0.5);
                        l.setYaw((float) Math.toDegrees(Math.atan2(-(c.getX() - l.getX()), c.getZ() - l.getZ())));
                        return l;
                    }
        }
        return null;
    }

    // ================================================================ placing it all

    /** Signs over each area, signposts round the plaza, and the activities. Run last by /hcf npcs. */
    void place(World w, Set<Long> used) {
        Location plaza = center("plaza");
        for (Area a : AREAS) {
            Location c = center(a.id());
            if (!a.id().equals("plaza") && (hcfDuels() || !a.id().equals("duels")))
                text(w, c.clone().add(0, 4.4, 0), a.name() + "\n&7" + a.blurb(), 1.5f, SIGN);
            if (a.id().equals("plaza")) continue;
            if (a.ty() != 0) {
                // raised courtyards: a way back down beside the arrival spot
                Location back = dest(a.id()).clone().add(0, 0, 0);
                text(w, back.clone().add(0, 2.3, 0), "&a« &lBack to the plaza\n&e&lʀɪɢʜᴛ-ᴄʟɪᴄᴋ", 0.9f, SIGN);
                goButton(w, back, "plaza", 0.9f, 2.4f);
            }
        }
        plazaDecor(w, used);
        if (hcf.spawnPortals != null) hcf.spawnPortals.place(w); // the walk-in Nether and End gates
        if (hcf.netherExits != null) hcf.netherExits.place(hcf.netherExits.nether()); // the two Nether exit gates
        buildParkour(null);
        buildArena(null);
        gateDecor(w);
        // the old monument crown (MonumentCrown, 1.58.0) is gone: the plaza gates replaced the monument
        for (org.bukkit.entity.Entity ce : w.getEntities()) if (ce.getScoreboardTags().contains("hcf_crown")) ce.remove();
        Location d = arena != null && arena[1] < 60 ? new Location(w, arena[0] + 3.5, arena[1] + 5, arena[2] - ROOM + 3.5, 180, 0) : slot("duels", 10.5, used);
        if (d != null) duelist(w, d);
        if (hcf.spawnShow != null) {
            // the duels board stands on the south balcony walkway, facing the way in across the pit
            hcf.spawnShow.boardAt(w, arena != null && arena[1] < 60
                    ? new Location(w, arena[0] + 0.5, arena[1] + 5, arena[2] + ROOM - 1.5, 180, 0) : slot("duels", 12.5, used), "duels");
            hcf.spawnShow.boardAt(w, slot("parkour", 10.5, used), "parkour");
            Location bs = eventSpot(3);
            hcf.spawnShow.boardAt(w, bs != null ? bs : slot("events", 6.5, used), "bounties");
        }
    }

    // ================================================================ the plaza: paving, a travel ring and room for the helpers

    static final double RING = 7.5;

    /** The areas round the plaza, in compass order, each with the angle its travel pillar stands at (evenly spaced). */
    LinkedHashMap<String, Double> ringAngles() {
        Location s = center("plaza");
        List<Object[]> l = new ArrayList<>();
        for (Area a : AREAS) {
            if (a.id().equals("plaza")) continue;
            Location c = center(a.id());
            l.add(new Object[]{a.id(), Math.atan2(c.getZ() - s.getZ(), c.getX() - s.getX())});
        }
        l.sort(Comparator.comparingDouble(o -> (double) o[1]));
        int n = l.size();
        double step = 2 * Math.PI / n, sx = 0, sy = 0;
        for (int k = 0; k < n; k++) {
            double b = (double) l.get(k)[1] - k * step;
            sx += Math.cos(b);
            sy += Math.sin(b);
        }
        double base = Math.atan2(sy, sx);
        // snap the ring so it is mirror-even about the north-south line, with a gap due north for the helpers
        double snap = -Math.PI / 2 + step / 2;
        double kk = Math.round((base - snap) / step);
        base = snap + kk * step;
        LinkedHashMap<String, Double> out = new LinkedHashMap<>();
        for (int k = 0; k < n; k++) out.put((String) l.get(k)[0], base + k * step);
        return out;
    }

    /** Spots for the plaza helpers: halfway between travel pillars, on an inner ring, so nobody stands in front of a pillar. */
    Location plazaSpot(int i, int of, Set<Long> used) {
        Location s = center("plaza");
        World w = s.getWorld();
        List<Double> angs = new ArrayList<>(ringAngles().values());
        int n = angs.size();
        double step = 2 * Math.PI / n;
        double a = -Math.PI / 2 + (of <= 1 ? 0 : (i - (of - 1) / 2.0) * 0.62);
        for (double r = 4.5; r >= 3.0; r -= 0.5)
            for (double da : new double[]{0, 0.12, -0.12, 0.24, -0.24}) {
                int x = (int) Math.floor(s.getX() + Math.cos(a + da) * r), z = (int) Math.floor(s.getZ() + Math.sin(a + da) * r);
                if (used.contains(key(x, z))) continue;
                int y = standNear(w, x, z, s.getBlockY());
                if (y == Integer.MIN_VALUE || Math.abs(y - s.getBlockY()) > 1 || !w.getBlockAt(x, y + 2, z).getType().isAir()) continue;
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) used.add(key(x + dx, z + dz));
                Location l = new Location(w, x + 0.5, y, z + 0.5);
                l.setYaw((float) Math.toDegrees(Math.atan2(-(s.getX() - l.getX()), s.getZ() - l.getZ())));
                return l;
            }
        return null;
    }

    private static final Set<Material> PLAZA_PAVE = EnumSet.of(Material.COBBLESTONE, Material.STONE, Material.MOSSY_COBBLESTONE, Material.GRAVEL,
            Material.ANDESITE, Material.STONE_BRICKS, Material.POLISHED_ANDESITE, Material.SMOOTH_STONE, Material.CHISELED_STONE_BRICKS,
            Material.CRACKED_STONE_BRICKS, Material.MOSSY_STONE_BRICKS, Material.COBBLESTONE_SLAB, Material.STONE_SLAB, Material.STONE_BRICK_SLAB,
            Material.POLISHED_ANDESITE_SLAB, Material.SMOOTH_STONE_SLAB, Material.MOSSY_STONE_BRICK_SLAB, Material.ANDESITE_SLAB);

    /** Lays m on the plaza floor, as the matching bottom slab where the floor there is a slab, so the height never changes. */
    private static void pave(World w, int x, int y, int z, Material m) {
        Block b = w.getBlockAt(x, y, z);
        if (!(b.getBlockData() instanceof org.bukkit.block.data.type.Slab)) {
            b.setType(m, false);
            return;
        }
        Material s = switch (m) {
            case POLISHED_ANDESITE -> Material.POLISHED_ANDESITE_SLAB;
            case SMOOTH_STONE -> Material.SMOOTH_STONE_SLAB;
            case MOSSY_STONE_BRICKS -> Material.MOSSY_STONE_BRICK_SLAB;
            default -> Material.STONE_BRICK_SLAB;
        };
        b.setBlockData(Bukkit.createBlockData(s.getKey() + "[type=bottom]"), false);
    }

    /**
     * Lays a paved rose over the open plaza floor (only the open floor joined to the spawn point is touched), and stands
     * a travel pillar for every area round it: a stone plinth with the area's icon turning on top, its name, and a click
     * box that takes you there.
     */
    private void plazaDecor(World w, Set<Long> used) {
        spinners.clear();
        undoFountain(w);
        hcf.getLogger().info("PLAZA floor " + center("plaza").clone().add(0, -1, 0).getBlock().getType() + " at y" + (center("plaza").getBlockY() - 1));
        Location s = center("plaza");
        int sx = s.getBlockX(), sz = s.getBlockZ(), fy = s.getBlockY() - 1, R = 15;
        // the open floor, flood-filled from the spawn point
        Set<Long> open = new HashSet<>();
        Deque<int[]> q = new ArrayDeque<>();
        q.add(new int[]{sx, sz});
        open.add(key(sx, sz));
        while (!q.isEmpty()) {
            int[] c = q.poll();
            for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int x = c[0] + o[0], z = c[1] + o[1];
                if ((x - sx) * (x - sx) + (z - sz) * (z - sz) > R * R || open.contains(key(x, z))) continue;
                if (!PLAZA_PAVE.contains(w.getBlockAt(x, fy, z).getType()) || !w.getBlockAt(x, fy + 1, z).isPassable()) continue;
                open.add(key(x, z));
                q.add(new int[]{x, z});
            }
        }
        hcf.getLogger().info("PLAZA open floor: " + open.size() + " blocks");
        clearStubs(w, sx, sz, fy, open);
        java.util.Random rnd = new java.util.Random(7);
        for (int x = sx - R; x <= sx + R; x++)
            for (int z = sz - R; z <= sz + R; z++) {
                if (!open.contains(key(x, z))) continue;
                int dx = x - sx, dz = z - sz;
                double d = Math.hypot(dx, dz);
                boolean spoke = dx == 0 || dz == 0 || Math.abs(dx) == Math.abs(dz);
                Material m;
                if (d <= 1.5) m = Material.CHISELED_STONE_BRICKS;
                else if (d <= 3.5) m = spoke ? Material.SMOOTH_STONE : Material.POLISHED_ANDESITE;
                else if (Math.abs(d - 4.5) < 0.5) m = Material.SMOOTH_STONE;
                else if (Math.abs(d - RING) < 0.6) m = Material.SMOOTH_STONE;
                else if (Math.abs(d - (RING + 3)) < 0.5) m = Material.POLISHED_ANDESITE;
                else if (spoke) m = Material.POLISHED_ANDESITE;
                else m = rnd.nextInt(10) == 0 ? Material.CRACKED_STONE_BRICKS : rnd.nextInt(14) == 0 ? Material.MOSSY_STONE_BRICKS : Material.STONE_BRICKS;
                pave(w, x, fy, z, m);
            }
        // the travel ring
        Location plaza = s;
        for (Map.Entry<String, Double> e : ringAngles().entrySet()) {
            Area a = area(e.getKey());
            Location c = center(a.id());
            double ang = e.getValue();
            int px = Integer.MIN_VALUE, pz = 0;
            for (int step = 0; step < 25 && px == Integer.MIN_VALUE; step++) {
                double r = RING + new double[]{0, 0.6, -0.6, 1.2, 1.8}[step % 5], ang2 = ang + new double[]{0, 0.1, -0.1, 0.2, -0.2}[step / 5];
                int x = (int) Math.floor(sx + 0.5 + Math.cos(ang2) * r), z = (int) Math.floor(sz + 0.5 + Math.sin(ang2) * r);
                if (open.contains(key(x, z)) && w.getBlockAt(x, fy + 1, z).getType().isAir() && w.getBlockAt(x, fy + 2, z).getType().isAir()) {
                    px = x;
                    pz = z;
                }
            }
            if (px == Integer.MIN_VALUE) {
                hcf.getLogger().warning("No room on the plaza for the " + a.id() + " travel pillar.");
                continue;
            }
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++) {
                    if (open.contains(key(px + dx, pz + dz))) pave(w, px + dx, fy, pz + dz, Material.SMOOTH_STONE);
                    used.add(key(px + dx, pz + dz));
                }
            w.getBlockAt(px, fy + 1, pz).setType(Material.CHISELED_STONE_BRICKS, false);
            w.getBlockAt(px, fy + 2, pz).setBlockData(Bukkit.createBlockData("minecraft:stone_brick_slab[type=bottom]"), false);
            Location top = new Location(w, px + 0.5, fy + 2.5, pz + 0.5);
            w.spawn(top.clone().add(0, 0.55, 0), ItemDisplay.class, d -> {
                d.addScoreboardTag(Guide.TAG);
                d.addScoreboardTag(SIGN);
                d.addScoreboardTag(SPIN);
                d.setItemStack(new ItemStack(a.icon()));
                d.setPersistent(true);
                d.setBillboard(Display.Billboard.FIXED);
                d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(0.8f, 0.8f, 0.8f), new AxisAngle4f()));
                spinners.add(d.getUniqueId());
            });
            double dx = c.getX() - plaza.getX(), dz = c.getZ() - plaza.getZ();
            text(w, top.clone().add(0, 1.5, 0), a.name() + "\n&7" + a.blurb() + "\n&8" + Math.round(Math.hypot(dx, dz)) + " blocks " + compass(dx, dz) + "."
                    + "\n&e&lʀɪɢʜᴛ-ᴄʟɪᴄᴋ ᴛᴏ ᴛʀᴀᴠᴇʟ", 0.85f, SIGN);
            goButton(w, new Location(w, px + 0.5, fy + 1, pz + 0.5), a.id(), 1.4f, 2.6f);
        }
        text(w, new Location(w, sx + 0.5, fy + 4.2, sz + 0.5), "&c&lᴡᴇʟᴄᴏᴍᴇ ᴛᴏ ᴇᴠᴀᴅᴇ\n&7Click a pillar around the plaza to travel,\n&7or type &f/places&7 anywhere in spawn.", 1.0f, SIGN);
    }

    private static final Set<Material> STUB = EnumSet.of(Material.CHISELED_STONE_BRICKS, Material.STONE_BRICK_SLAB, Material.STONE_BRICK_WALL,
            Material.LANTERN, Material.STONE_BRICKS, Material.SMOOTH_STONE_SLAB, Material.POLISHED_ANDESITE, Material.SMOOTH_STONE,
            Material.CRACKED_STONE_BRICKS, Material.MOSSY_STONE_BRICKS, Material.POLISHED_ANDESITE_SLAB, Material.TORCH, Material.CHEST);

    /**
     * Old travel pillars, pedestals and lamp posts left on the plaza by earlier layouts: little stone stacks up to three
     * high standing on the paving. Taken away (with any dropped items) so the new layout starts on a clean floor.
     * The edge of the plaza (its low walls and steps) is left alone.
     */
    private void clearStubs(World w, int sx, int sz, int fy, Set<Long> open) {
        int n = 0, R = 13;
        for (int x = sx - R; x <= sx + R; x++)
            for (int z = sz - R; z <= sz + R; z++) {
                double d = Math.hypot(x - sx, z - sz);
                if (d > R || !PLAZA_PAVE.contains(w.getBlockAt(x, fy, z).getType())) continue;
                Block b1 = w.getBlockAt(x, fy + 1, z), b2 = w.getBlockAt(x, fy + 2, z), b3 = w.getBlockAt(x, fy + 3, z);
                if (b1.getType().isAir() || !w.getBlockAt(x, fy + 4, z).getType().isAir()) continue;
                boolean pillar = b1.getType() == Material.CHISELED_STONE_BRICKS && b2.getType() == Material.STONE_BRICK_SLAB && b3.getType().isAir();
                boolean stub = d <= 11.6 && STUB.contains(b1.getType()) && (b2.getType().isAir() || STUB.contains(b2.getType())) && (b3.getType().isAir() || STUB.contains(b3.getType()));
                if (!pillar && !stub) continue;
                // a stub stands free: at least two open sides at its foot (a wall or step run has floor on one side only)
                int free = 0;
                for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}})
                    if (w.getBlockAt(x + o[0], fy + 1, z + o[1]).isPassable()) free++;
                if (!pillar && free < 2) continue;
                for (Block b : new Block[]{b3, b2, b1}) if (!b.getType().isAir()) {
                    b.setType(Material.AIR, false);
                    n++;
                }
                open.add(key(x, z));
            }
        int items = 0;
        for (Entity e : w.getNearbyEntities(new Location(w, sx + 0.5, fy + 1, sz + 0.5), 18, 6, 18))
            if (e instanceof org.bukkit.entity.Item) {
                e.remove();
                items++;
            }
        hcf.getLogger().info("PLAZA stubs cleared: " + n + " blocks, " + items + " dropped items");
    }

    /**
     * Takes the 1.20 fountain plaza back out (the fountain, its rim lanterns, the tall lamps, the benches and planters)
     * and puts the spawn point back on the middle of the plaza, so the old plaza can be laid again. Does nothing once done.
     */
    private void undoFountain(World w) {
        int fy = 84;
        boolean fountain = false;
        for (int x = -6; x <= 5; x++)
            for (int z = -6; z <= 5; z++)
                if (w.getBlockAt(x, fy, z).getType() == Material.WATER || w.getBlockAt(x, fy + 4, z).getType() == Material.WATER) fountain = true;
        if (Math.abs(hcf.spawnZ - 7.5) < 0.01) {
            hcf.spawnX = 0.5;
            hcf.spawnZ = 0.5;
            w.setSpawnLocation(hcf.hcfSpawn());
            hcf.save();
        }
        if (!fountain) return;
        int n = 0;
        for (int x = -6; x <= 5; x++)
            for (int z = -6; z <= 5; z++) {
                double d = Math.hypot(x + 0.5, z + 0.5);
                if (d > 4.8) continue;
                for (int y = fy + 1; y <= fy + 7; y++) {
                    Block b = w.getBlockAt(x, y, z);
                    if (!b.getType().isAir()) {
                        b.setType(Material.AIR, false);
                        n++;
                    }
                }
                w.getBlockAt(x, fy - 2, z).setType(Material.STONE, false);
                w.getBlockAt(x, fy - 1, z).setType(Material.STONE, false);
                w.getBlockAt(x, fy, z).setBlockData(Bukkit.createBlockData("minecraft:stone_brick_slab[type=bottom]"), false);
            }
        // the tall lamp posts on the diagonals
        for (int[] o : new int[][]{{6, 6}, {-7, 6}, {6, -7}, {-7, -7}})
            if (w.getBlockAt(o[0], fy + 4, o[1]).getType() == Material.LANTERN && w.getBlockAt(o[0], fy + 1, o[1]).getType() == Material.CHISELED_STONE_BRICKS)
                for (int y = fy + 1; y <= fy + 4; y++) w.getBlockAt(o[0], y, o[1]).setType(Material.AIR, false);
        // benches and planters round the edge
        for (int x = -18; x <= 18; x++)
            for (int z = -18; z <= 18; z++) {
                Block b = w.getBlockAt(x, fy + 1, z), up = w.getBlockAt(x, fy + 2, z);
                if (b.getType() == Material.MOSS_BLOCK && up.getType() == Material.FLOWERING_AZALEA_LEAVES) {
                    b.setType(Material.AIR, false);
                    up.setType(Material.AIR, false);
                    w.getBlockAt(x, fy, z).setBlockData(Bukkit.createBlockData("minecraft:stone_brick_slab[type=bottom]"), false);
                    n += 2;
                } else if (b.getType() == Material.SPRUCE_STAIRS && up.getType().isAir() && PLAZA_PAVE.contains(w.getBlockAt(x, fy, z).getType())) {
                    b.setType(Material.AIR, false);
                    n++;
                }
            }
        hcf.getLogger().info("PLAZA fountain taken out: " + n + " blocks");
    }
    /** A planter: a moss block with a flowering azalea bush on it. */
    private static void bush(World w, Set<Long> open, Set<Long> used, int x, int fy, int z) {
        if (!open.contains(key(x, z)) || used.contains(key(x, z)) || !w.getBlockAt(x, fy + 1, z).getType().isAir() || !w.getBlockAt(x, fy + 2, z).getType().isAir()) return;
        w.getBlockAt(x, fy, z).setType(Material.POLISHED_ANDESITE, false);
        w.getBlockAt(x, fy + 1, z).setType(Material.MOSS_BLOCK, false);
        w.getBlockAt(x, fy + 2, z).setBlockData(Bukkit.createBlockData("minecraft:flowering_azalea_leaves[persistent=true]"), false);
        used.add(key(x, z));
    }

    /** Open plaza floor: a paving block with room to stand on it. */
    private static boolean floorAt(World w, int x, int fy, int z) {
        return PLAZA_PAVE.contains(w.getBlockAt(x, fy, z).getType()) && w.getBlockAt(x, fy + 1, z).isPassable() && w.getBlockAt(x, fy + 1, z).getType() != Material.WATER;
    }

    /** Three spots for the crates on the plaza, in a row on the side across the fountain from the spawn point, facing it. */
    List<Location> plazaCrateSpots(Set<Long> used) {
        List<Location> out = new ArrayList<>();
        Location s = center("plaza");
        World w = s.getWorld();
        if (w == null) return out;
        double ox = s.getX(), oz = s.getZ();
        // the gap between pillars nearest straight north (across the fountain from where players arrive)
        List<Double> angs = new ArrayList<>(ringAngles().values());
        Collections.sort(angs);
        double best = -Math.PI / 2, bestD = 9;
        for (int k = 0; k < angs.size(); k++) {
            double a0 = angs.get(k), a1 = k + 1 < angs.size() ? angs.get(k + 1) : angs.get(0) + 2 * Math.PI;
            double mid = (a0 + a1) / 2, dd = Math.abs(Math.atan2(Math.sin(mid + Math.PI / 2), Math.cos(mid + Math.PI / 2)));
            if (dd < bestD) {
                bestD = dd;
                best = mid;
            }
        }
        double r = 8.0, cu = Math.cos(best), cv = Math.sin(best), tu = -cv, tv = cu;
        for (double t : new double[]{-2.6, 0, 2.6}) {
            int x = (int) Math.floor(ox + cu * r + tu * t), z = (int) Math.floor(oz + cv * r + tv * t);
            int y = standNear(w, x, z, s.getBlockY());
            if (y == Integer.MIN_VALUE || Math.abs(y - s.getBlockY()) > 1 || used.contains(key(x, z))) return new ArrayList<>();
            Location l = new Location(w, x + 0.5, y, z + 0.5);
            l.setYaw((float) Math.toDegrees(Math.atan2(-(ox - l.getX()), oz - l.getZ())));
            out.add(l);
        }
        for (Location l : out) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) used.add(key(l.getBlockX() + dx, l.getBlockZ() + dz));
        return out;
    }
    static final String SPIN = "hcf_spin";
    private final List<UUID> spinners = new ArrayList<>();
    private float spinAngle;

    /** Turns the icons on the travel pillars, a quarter turn a second, smoothly. */
    private void spin() {
        if (spinners.isEmpty()) {
            World w = hcf.world();
            if (w == null) return;
            for (Entity e : w.getNearbyEntities(center("plaza"), 20, 10, 20))
                if (e instanceof ItemDisplay && e.getScoreboardTags().contains(SPIN)) spinners.add(e.getUniqueId());
            if (spinners.isEmpty()) return;
        }
        spinAngle += (float) (Math.PI / 2);
        spinners.removeIf(id -> {
            Entity e = Bukkit.getEntity(id);
            if (!(e instanceof ItemDisplay d)) return true;
            if (!d.getLocation().isChunkLoaded()) return false;
            d.setInterpolationDelay(0);
            d.setInterpolationDuration(20);
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(spinAngle, 0, 1, 0), new Vector3f(0.8f, 0.8f, 0.8f), new AxisAngle4f()));
            return false;
        });
    }

    private static String compass(double dx, double dz) {
        String[] n = {"south", "south-west", "west", "north-west", "north", "north-east", "east", "south-east"};
        int i = (int) Math.round(Math.toDegrees(Math.atan2(-dx, dz)) / 45.0);
        return n[((i % 8) + 8) % 8];
    }

    private static String arrow(double dx, double dz) {
        return Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? "→" : "←") : (dz > 0 ? "↓" : "↑");
    }

    private void text(World w, Location at, String text, float scale, String tag) {
        w.spawn(at, TextDisplay.class, t -> {
            t.addScoreboardTag(Guide.TAG);
            t.addScoreboardTag(tag);
            t.text(EvadeHCF.c(text));
            t.setBillboard(Display.Billboard.VERTICAL);
            t.setAlignment(TextDisplay.TextAlignment.CENTER);
            t.setShadowed(true);
            t.setBackgroundColor(Color.fromARGB(120, 12, 0, 0));
            t.setViewRange(0.8f);
            t.setPersistent(true);
            t.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(scale, scale, scale), new AxisAngle4f()));
        });
    }

    static final String GO = "hcf_go:";

    /** An invisible click box that sends you to an area (or back to the plaza). */
    private void goButton(World w, Location at, String id, float width, float height) {
        w.spawn(at, Interaction.class, i -> {
            i.addScoreboardTag(Guide.TAG);
            i.addScoreboardTag(GO + id);
            i.setInteractionWidth(width);
            i.setInteractionHeight(height);
            i.setResponsive(true);
            i.setPersistent(true);
        });
    }

    /** A travel button that overlaps a crate never wins: if the player is looking at a crate, the crate opens instead. */
    private boolean crateFirst(Player p) {
        Location eye = p.getEyeLocation();
        var hit = p.getWorld().rayTraceEntities(eye, eye.getDirection(), 5, 0.05,
                en -> en.getScoreboardTags().stream().anyMatch(s -> s.startsWith(SpawnExtras.CRATE)));
        if (hit == null || hit.getHitEntity() == null) return false;
        for (String s : hit.getHitEntity().getScoreboardTags())
            if (s.startsWith(SpawnExtras.CRATE)) {
                int tier = Arrays.asList(SpawnExtras.TIERS).indexOf(s.substring(SpawnExtras.CRATE.length()));
                if (tier < 0) return false;
                hcf.spawnExtras.crateMenu(p, tier);
                return true;
            }
        return false;
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onGoClick(PlayerInteractEntityEvent e) {
        if (e.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) return;
        for (String t : e.getRightClicked().getScoreboardTags())
            if (t.startsWith(GO)) {
                e.setCancelled(true);
                if (crateFirst(e.getPlayer())) return;
                if (t.equals(GO + "menu")) placesMenu(e.getPlayer());
                else go(e.getPlayer(), t.substring(GO.length()));
                return;
            }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onGoHit(org.bukkit.event.entity.EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player p)) return;
        for (String t : e.getEntity().getScoreboardTags())
            if (t.startsWith(GO)) {
                e.setCancelled(true);
                if (crateFirst(p)) return;
                if (t.equals(GO + "menu")) placesMenu(p);
                else go(p, t.substring(GO.length()));
                return;
            }
    }

    private void duelist(World w, Location at) {
        try {
            w.spawn(at, Mannequin.class, m -> {
                m.addScoreboardTag(Guide.TAG);
                m.addScoreboardTag(DUELIST);
                m.setPersistent(true);
                m.setInvulnerable(true);
                m.setGravity(false);
                m.setImmovable(true);
                m.setSilent(true);
                m.setCollidable(false);
                m.setProfile(io.papermc.paper.datacomponent.item.ResolvableProfile.resolvableProfile().name("EvadeDuelist")
                        .skinPatch(sp -> sp.body(net.kyori.adventure.key.Key.key("minecraft", "entity/player/wide/kai"))).build());
                m.setDescription(net.kyori.adventure.text.Component.empty());
                EntityEquipment eq = m.getEquipment();
                eq.setChestplate(new ItemStack(Material.DIAMOND_CHESTPLATE));
                eq.setItemInMainHand(new ItemStack(Material.DIAMOND_SWORD));
                for (org.bukkit.inventory.EquipmentSlot s : org.bukkit.inventory.EquipmentSlot.values()) {
                    try {
                        eq.setDropChance(s, 0f);
                    } catch (Throwable ignored) {
                    }
                }
            });
        } catch (Throwable t) {
            hcf.getLogger().warning("Couldn't spawn the Duelist: " + t);
            return;
        }
        text(w, at.clone().add(0, 2.35, 0), hcfDuels() ? "&c&lᴛʜᴇ ᴅᴜᴇʟɪꜱᴛ\n&7Duel menu: queue, record and top players.\n&e&lʀɪɢʜᴛ-ᴄʟɪᴄᴋ" : DUELS_MOVED, 0.9f, SIGN);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onDuelistClick(PlayerInteractEntityEvent e) {
        if (e.getHand() != org.bukkit.inventory.EquipmentSlot.HAND || !e.getRightClicked().getScoreboardTags().contains(DUELIST)) return;
        e.setCancelled(true);
        duelMenu(e.getPlayer());
    }

    // ================================================================ /places

    private static final class PlacesMenu implements InventoryHolder {
        Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    void placesMenu(Player p) {
        PlacesMenu h = new PlacesMenu();
        h.inv = Bukkit.createInventory(h, 27, EvadeHCF.c("&4&lꜱᴘᴀᴡɴ &8» &0Go somewhere"));
        ItemStack pane = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta pm = pane.getItemMeta();
        pm.displayName(EvadeHCF.c(" "));
        pane.setItemMeta(pm);
        for (int i = 0; i < 27; i++) h.inv.setItem(i, pane);
        int[] slots = {10, 11, 12, 13, 14, 15, 16, 22};
        for (int i = 0; i < AREAS.size() && i < slots.length; i++) {
            Area a = AREAS.get(i);
            ItemStack it = new ItemStack(a.icon());
            ItemMeta m = it.getItemMeta();
            m.displayName(EvadeHCF.c(a.name()).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
            Location c = center(a.id());
            m.lore(List.of(EvadeHCF.c("&7" + a.blurb()).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false),
                    EvadeHCF.c("&8" + c.getBlockX() + ", " + c.getBlockZ()).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false),
                    EvadeHCF.c("").decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false),
                    EvadeHCF.c("&e» Click to go there").decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false)));
            it.setItemMeta(m);
            h.inv.setItem(slots[i], it);
        }
        p.openInventory(h.inv);
    }

    @EventHandler
    public void onPlacesClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof PlacesMenu)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getView().getTopInventory()) return;
        int[] slots = {10, 11, 12, 13, 14, 15, 16, 22};
        for (int i = 0; i < slots.length && i < AREAS.size(); i++)
            if (slots[i] == e.getSlot()) {
                p.closeInventory();
                go(p, AREAS.get(i).id());
            }
    }

    void go(Player p, String id) {
        go(p, id, false);
    }

    /** fromWarp: /warp already checked where the player stands (spawn or their own claim, 1.60.6). */
    void go(Player p, String id, boolean fromWarp) {
        if (!fromWarp && !hcf.inSafezone(p.getLocation())) {
            EvadeHCF.bad(p, "You can only do this inside spawn. Use &f/spawn&c to get back first.");
            return;
        }
        if (hcf.tagged(p) || inFight(p)) {
            EvadeHCF.bad(p, "Not while you're in combat.");
            return;
        }
        Location c = dest(id);
        runs.remove(p.getUniqueId());
        allowTp.add(p.getUniqueId());
        p.teleport(c);
        Area a = area(id);
        p.sendActionBar(EvadeHCF.c(a == null ? "" : a.name()));
        p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.2f);
    }

    /**
     * Where /places drops you: on the plaza side of an area, outside the Duel Arena walls and outside the Parkour Tower,
     * on a block you can stand on, facing into the area.
     */
    Location dest(String id) {
        Location s = hcf.hcfSpawn();
        if (id.equals("plaza")) return s;
        if (id.equals("duels") && arena != null && arena[1] < 60) return balcony();
        Location c = center(id);
        World w = c.getWorld();
        double dx = s.getX() - c.getX(), dz = s.getZ() - c.getZ(), len = Math.max(1, Math.sqrt(dx * dx + dz * dz));
        double out = id.equals("duels") ? HALF + 3 : id.equals("parkour") ? 9 : 2.5;
        for (double r = out; r <= out + 8; r += 1) {
            for (int side = 0; side < 7; side++) {
                double ang = (side % 2 == 1 ? 1 : -1) * ((side + 1) / 2) * 0.35;
                double ux = dx / len * Math.cos(ang) - dz / len * Math.sin(ang), uz = dx / len * Math.sin(ang) + dz / len * Math.cos(ang);
                int x = (int) Math.floor(c.getX() + ux * r), z = (int) Math.floor(c.getZ() + uz * r);
                int y = hcf.standY(w, x, z, c.getBlockY() - 1);
                if (y == Integer.MIN_VALUE || Math.abs(y - c.getBlockY()) > 4) continue;
                Location l = new Location(w, x + 0.5, y, z + 0.5);
                if (inArena(l)) continue;
                l.setYaw((float) Math.toDegrees(Math.atan2(-(c.getX() - l.getX()), c.getZ() - l.getZ())));
                return l;
            }
        }
        return s;
    }

    // ================================================================ parkour

    private static final int PK_STEPS = 36, PK_CP1 = 12, PK_CP2 = 24;
    private static final double PK_R = 5.5, PK_DT = 0.52;
    private int[] pkOrigin; // x, foot y, z of the tower's middle
    private final Map<Long, Integer> pkIndex = new HashMap<>();
    private final Map<UUID, long[]> runs = new HashMap<>(); // start ms, checkpoint
    final Map<UUID, Long> best = new HashMap<>();
    private final Map<UUID, String> pkDay = new HashMap<>();
    private final Set<UUID> allowTp = new HashSet<>();
    private final Map<UUID, String> names = new HashMap<>();

    /** Every block of the course: index 0 is the start, PK_STEPS the finish (with a 3x3 platform). */
    private List<int[]> pkPath() {
        List<int[]> out = new ArrayList<>();
        if (pkOrigin == null) return out;
        for (int k = 0; k <= PK_STEPS; k++) {
            int x = pkOrigin[0] + (int) Math.round(PK_R * Math.cos(k * PK_DT)), z = pkOrigin[2] + (int) Math.round(PK_R * Math.sin(k * PK_DT));
            int y = pkOrigin[1] + k;
            if (k == PK_STEPS) {
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) out.add(new int[]{x + dx, y, z + dz, k});
            } else out.add(new int[]{x, y, z, k});
        }
        return out;
    }

    private void index() {
        pkIndex.clear();
        for (int[] b : pkPath()) pkIndex.put(key(b[0], b[1], b[2]), b[3]);
    }

    private static final Set<Material> PK_BLOCKS = EnumSet.of(Material.CRYING_OBSIDIAN, Material.POLISHED_BLACKSTONE_BRICKS, Material.RED_CONCRETE,
            Material.GOLD_BLOCK, Material.QUARTZ_BRICKS, Material.CHISELED_POLISHED_BLACKSTONE, Material.SEA_LANTERN, Material.LANTERN, Material.RED_STAINED_GLASS);

    private void clearParkour(World w) {
        if (pkOrigin == null) return;
        for (int[] b : pkPath()) {
            Block bl = w.getBlockAt(b[0], b[1], b[2]);
            if (PK_BLOCKS.contains(bl.getType())) bl.setType(Material.AIR, false);
        }
        for (int y = pkOrigin[1]; y <= pkOrigin[1] + PK_STEPS; y++) {
            Block bl = w.getBlockAt(pkOrigin[0], y, pkOrigin[2]);
            if (PK_BLOCKS.contains(bl.getType())) bl.setType(Material.AIR, false);
        }
    }

    /** Builds the tower on open ground in the parkour area. Keeps the old spot unless asked to move it. */
    boolean buildParkour(CommandSender by) {
        World w = hcf.world();
        if (w == null) return false;
        if (pkOrigin == null || by != null) {
            clearParkour(w);
            Area a = area("parkour");
            Location s = hcf.hcfSpawn();
            Location f = null;
            int[][] tries = {{a.tx(), a.tz()}, {-43, -71}, {-35, -49}, {-55, 7}, {-41, -11}, {-11, 41}};
            for (int[] t : tries) {
                if (f == null) f = findSky(w, t[0], t[1], s.getBlockY(), 6, PK_STEPS + 3, 26);
            }
            if (f == null) {
                hcf.getLogger().warning("No open sky for the Parkour Tower near " + a.tx() + "," + a.tz() + ".");
                if (by != null) EvadeHCF.bad(by, "No open sky for the Parkour Tower there.");
                return false;
            }
            pkOrigin = new int[]{f.getBlockX(), f.getBlockY(), f.getBlockZ()};
            index();
        }
        centers.put("parkour", new Location(w, pkOrigin[0] + 0.5, pkOrigin[1], pkOrigin[2] + 0.5));
        for (int[] b : pkPath()) {
            Material m = b[3] == 0 ? Material.CRYING_OBSIDIAN : b[3] == PK_STEPS ? Material.QUARTZ_BRICKS
                    : (b[3] == PK_CP1 || b[3] == PK_CP2) ? Material.GOLD_BLOCK : b[3] % 2 == 0 ? Material.POLISHED_BLACKSTONE_BRICKS : Material.RED_CONCRETE;
            w.getBlockAt(b[0], b[1], b[2]).setType(m, false);
        }
        // a pillar up the middle with a light on top
        for (int y = pkOrigin[1]; y < pkOrigin[1] + PK_STEPS - 3; y++)
            w.getBlockAt(pkOrigin[0], y, pkOrigin[2]).setType(y % 6 == 0 ? Material.SEA_LANTERN : Material.CHISELED_POLISHED_BLACKSTONE, false);
        w.getBlockAt(pkOrigin[0], pkOrigin[1] + PK_STEPS - 3, pkOrigin[2]).setType(Material.RED_STAINED_GLASS, false);
        int[] start = pkPath().get(0);
        text(w, new Location(w, start[0] + 0.5, start[1] + 3.2, start[2] + 0.5), "&f&lPARKOUR START\n&7Stand on the crying obsidian to start.\n&7Gold blocks are checkpoints.", 1.0f, SIGN);
        int[] fin = pkPath().get(pkPath().size() - 5);
        text(w, new Location(w, fin[0] + 0.5, fin[1] + 3.0, fin[2] + 0.5), "&6&lFINISH", 1.4f, SIGN);
        if (by != null) EvadeHCF.msg(by, "Parkour Tower built at " + pkOrigin[0] + ", " + pkOrigin[1] + ", " + pkOrigin[2] + ".");
        return true;
    }

    int[] parkourOrigin() {
        return pkOrigin;
    }

    /** True if every jump on the course is makeable: 2 to 3.7 blocks apart, one up, nothing in the way. */
    String parkourProblem() {
        World w = hcf.world();
        List<int[]> p = pkPath();
        if (p.isEmpty()) return "not built";
        int[] prev = null;
        for (int[] b : p) {
            if (w.getBlockAt(b[0], b[1], b[2]).getType().isAir()) return "block " + b[3] + " is missing";
            for (int h = 1; h <= 2; h++) {
                Block above = w.getBlockAt(b[0], b[1] + h, b[2]);
                if (!above.getType().isAir() && !above.getType().name().contains("SIGN")) return "no headroom over jump " + b[3];
            }
            if (prev != null && b[3] == prev[3] + 1 && b[3] < PK_STEPS) {
                double d = Math.hypot(b[0] - prev[0], b[2] - prev[2]);
                if (d < 2 || d > 3.8) return "jump " + b[3] + " is " + String.format("%.1f", d) + " blocks";
            }
            if (prev != null && b[3] == PK_STEPS) {
                double near = Double.MAX_VALUE;
                for (int[] f : p) if (f[3] == PK_STEPS) near = Math.min(near, Math.hypot(f[0] - prev[0], f[2] - prev[2]));
                if (near > 3.8) return "the finish is " + String.format("%.1f", near) + " blocks from the last jump";
            }
            if (b[3] < PK_STEPS) prev = b;
        }
        return null;
    }

    void parkourCommand(CommandSender s, String[] a) {
        String sub = a.length == 0 ? "top" : a[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "build" -> {
                if (EvadeHCF.staff(s)) buildParkour(s);
            }
            case "cp", "checkpoint" -> {
                if (!(s instanceof Player p)) return;
                long[] r = runs.get(p.getUniqueId());
                if (r == null || r[1] == 0) {
                    EvadeHCF.bad(p, "You haven't reached a checkpoint. Start on the crying obsidian.");
                    return;
                }
                for (int[] b : pkPath())
                    if (b[3] == r[1]) {
                        allowTp.add(p.getUniqueId());
                        p.teleport(new Location(p.getWorld(), b[0] + 0.5, b[1] + 1, b[2] + 0.5, p.getLocation().getYaw(), p.getLocation().getPitch()));
                        return;
                    }
            }
            case "leave", "quit" -> {
                if (s instanceof Player p && runs.remove(p.getUniqueId()) != null) EvadeHCF.msg(p, "You left your parkour run.");
            }
            default -> {
                EvadeHCF.msg(s, "&f&lParkour Tower &7in the north-west of spawn. Finish once a day for &b"
                        + hcf.getConfig().getInt("parkour.daily-shards", 15) + " shards&7. &f/parkour cp &7back to your checkpoint.");
                List<Map.Entry<UUID, Long>> l = new ArrayList<>(best.entrySet());
                l.sort(Map.Entry.comparingByValue());
                for (int i = 0; i < Math.min(5, l.size()); i++)
                    s.sendMessage(EvadeHCF.c(" &6" + (i + 1) + ". &f" + name(l.get(i).getKey()) + " &7" + secs(l.get(i).getValue())));
                if (s instanceof Player p && best.containsKey(p.getUniqueId())) s.sendMessage(EvadeHCF.c(" &7Your best: &f" + secs(best.get(p.getUniqueId()))));
            }
        }
    }

    private static String secs(long ms) {
        return String.format("%.2fs", ms / 1000.0);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onParkourMove(PlayerMoveEvent e) {
        if (pkOrigin == null) return;
        Location to = e.getTo();
        if (to.getBlockX() == e.getFrom().getBlockX() && to.getBlockY() == e.getFrom().getBlockY() && to.getBlockZ() == e.getFrom().getBlockZ()) return;
        if (Math.abs(to.getBlockX() - pkOrigin[0]) > 9 || Math.abs(to.getBlockZ() - pkOrigin[2]) > 9) {
            Player p = e.getPlayer();
            if (runs.remove(p.getUniqueId()) != null) p.sendActionBar(EvadeHCF.c("&7Parkour run ended."));
            return;
        }
        Player p = e.getPlayer();
        Block under = to.clone().subtract(0, 0.25, 0).getBlock();
        Integer idx = pkIndex.get(key(under.getX(), under.getY(), under.getZ()));
        long[] run = runs.get(p.getUniqueId());
        if (idx == null) return;
        if (idx == 0) {
            if (p.isFlying() || p.isGliding()) return;
            if (p.hasPotionEffect(PotionEffectType.JUMP_BOOST)) {
                p.sendActionBar(EvadeHCF.c("&cTake off your class armour: no Jump Boost on the tower."));
                return;
            }
            if (run == null || run[1] != 0 || System.currentTimeMillis() - run[0] > 1500) {
                runs.put(p.getUniqueId(), new long[]{System.currentTimeMillis(), 0});
                p.sendActionBar(EvadeHCF.c("&f&lParkour &7started. Go!"));
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, 1.4f);
            }
            return;
        }
        if (run == null) return;
        if (p.isFlying() || p.isGliding() || p.hasPotionEffect(PotionEffectType.JUMP_BOOST)) {
            runs.remove(p.getUniqueId());
            p.sendActionBar(EvadeHCF.c("&cRun cancelled."));
            return;
        }
        if ((idx == PK_CP1 && run[1] < PK_CP1) || (idx == PK_CP2 && run[1] == PK_CP1)) {
            run[1] = idx;
            p.sendActionBar(EvadeHCF.c("&6Checkpoint " + (idx == PK_CP1 ? 1 : 2) + " &7" + secs(System.currentTimeMillis() - run[0]) + " &8• &f/parkour cp"));
            p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
        } else if (idx == PK_STEPS) {
            if (run[1] != PK_CP2) {
                p.sendActionBar(EvadeHCF.c("&cYou skipped a checkpoint."));
                return;
            }
            finish(p, System.currentTimeMillis() - run[0]);
        }
    }

    private void finish(Player p, long ms) {
        runs.remove(p.getUniqueId());
        UUID u = p.getUniqueId();
        names.put(u, p.getName());
        Long old = best.get(u);
        long record = best.values().stream().min(Long::compare).orElse(Long.MAX_VALUE);
        if (old == null || ms < old) best.put(u, ms);
        p.showTitle(net.kyori.adventure.title.Title.title(EvadeHCF.c("&6&lFINISHED"), EvadeHCF.c("&f" + secs(ms) + (old != null && ms < old ? " &a(new best)" : ""))));
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.2f);
        if (ms < record) EvadeHCF.hcfCast(EvadeHCF.c("&f&lParkour &c" + p.getName() + " &7set a new tower record: &f" + secs(ms) + "&7!"));
        String today = LocalDate.now(hcf.extras.zone).toString();
        if (!today.equals(pkDay.get(u)) && hcf.inMap(p.getLocation())) {
            pkDay.put(u, today);
            hcf.shop.add(p, hcf.getConfig().getInt("parkour.daily-shards", 15), "daily parkour");
        } else p.sendMessage(EvadeHCF.c("&7You already got today's parkour shards. Your time still counts."));
        Bukkit.getScheduler().runTaskLater(hcf, () -> {
            if (!p.isOnline() || pkOrigin == null) return;
            allowTp.add(u);
            p.teleport(dest("parkour"));
        }, 60L);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAnyTeleport(PlayerTeleportEvent e) {
        UUID u = e.getPlayer().getUniqueId();
        if (allowTp.remove(u)) return;
        runs.remove(u);
    }

    // ================================================================ duels

    private static final int HALF = 15;
    private int[] arena; // x, foot y, z of the arena's middle
    private final Deque<UUID> queue = new ArrayDeque<>();
    private final Deque<UUID[]> pairs = new ArrayDeque<>();
    private final Map<UUID, UUID> asks = new HashMap<>(); // asked -> asker
    private final Map<UUID, Long> askAt = new HashMap<>();
    private UUID fa, fb;
    private long fightFrom, fightEnds;
    final Map<UUID, int[]> record = new HashMap<>(); // wins, losses
    final Map<UUID, Integer> bounty = new HashMap<>();

    private File saveFile(UUID u) {
        File d = new File(hcf.getDataFolder(), "duel-saves");
        d.mkdirs();
        return new File(d, u + ".yml");
    }

    boolean inArena(Location l) {
        return arena != null && l != null && l.getWorld() == hcf.world() && Math.abs(l.getBlockX() - arena[0]) <= HALF && Math.abs(l.getBlockZ() - arena[2]) <= HALF
                && l.getBlockY() >= arena[1] - 1 && l.getBlockY() <= arena[1] + 12;
    }

    boolean inFight(Player p) {
        return p.getUniqueId().equals(fa) || p.getUniqueId().equals(fb);
    }

    boolean arenaBuilt() {
        World w = hcf.world();
        return arena != null && arena[1] < 60 && w.getBlockAt(arena[0], arena[1] - 1, arena[2]).getType() == Material.REDSTONE_BLOCK
                && w.getBlockAt(arena[0], arena[1] + 3, arena[2]).getType().isAir();
    }

    // The arena is a big underground hall below the plaza: a sunken pit for the fight, a balcony all round to watch from,
    // and a gate on the surface that takes you down (and one on the balcony that brings you back up).
    private static final int ROOM = 21, SHELL = 23;

    /** The Duel Arena's block box for /hcf recolor: x1 z1 x2 z2 y1 y2, flag 0. */
    int[] arenaBox() {
        if (arena == null || arena[1] >= 60) return null;
        return new int[]{arena[0] - SHELL - 1, arena[2] - SHELL - 1, arena[0] + SHELL + 1, arena[2] + SHELL + 1, arena[1] - 3, arena[1] + 20, 0};
    }
    private int[] gate; // x, foot y, z of the surface gate's middle

    private int arenaY() {
        return hcf.getConfig().getInt("duels.arena-y", 30);
    }

    /** Where you arrive on the balcony, facing the pit. */
    Location balcony() {
        return new Location(hcf.world(), arena[0] + 0.5, arena[1] + 5, arena[2] - ROOM + 2.5, 0, 10);
    }

    Location gateExit() {
        if (gate == null) return hcf.hcfSpawn();
        return new Location(hcf.world(), gate[0] + 0.5, gate[1], gate[2] + 3.5, 0, 0);
    }

    boolean buildArena(CommandSender by) {
        World w = hcf.world();
        if (w == null) return false;
        boolean fresh = arena == null || arena[1] >= 60 || by != null;
        if (!fresh && arenaBuilt()) {
            centers.put("duels", new Location(w, arena[0] + 0.5, arena[1] + 5, arena[2] - ROOM + 2.5));
            return true;
        }
        if (arena != null && arena[1] >= 60) clearArena(w); // the old ring on the walkway
        arena = new int[]{0, arenaY(), 0};
        int ax = arena[0], ay = arena[1], az = arena[2];
        for (int dx = -SHELL; dx <= SHELL; dx++)
            for (int dz = -SHELL; dz <= SHELL; dz++) {
                int ad = Math.max(Math.abs(dx), Math.abs(dz));
                for (int y = ay - 3; y <= ay + 18; y++) {
                    Material m;
                    if (ad > ROOM || y <= ay - 2 || y >= ay + 17) {
                        // the shell: two blocks of solid rock so caves and water can't get in
                        m = ad == ROOM + 1 || y == ay - 2 || y == ay + 17 ? Material.POLISHED_BLACKSTONE_BRICKS : Material.DEEPSLATE_TILES;
                        if (y == ay + 17 && ad <= ROOM && Math.floorMod(dx, 6) == 0 && Math.floorMod(dz, 6) == 0) m = Material.SHROOMLIGHT;
                        if (ad == ROOM + 1 && (y == ay + 9 || y == ay + 15)) m = Material.RED_NETHER_BRICKS;
                    } else if (ad <= HALF) {
                        // the pit
                        if (y == ay - 1)
                            m = ad == HALF ? Material.POLISHED_BLACKSTONE_BRICKS : (dx == 0 || dz == 0) ? Material.RED_NETHER_BRICKS
                                    : ad % 5 == 0 ? Material.CHISELED_POLISHED_BLACKSTONE : ((dx + dz) & 1) == 0 ? Material.BLACKSTONE : Material.POLISHED_BLACKSTONE;
                        else m = Material.AIR;
                    } else {
                        // the balcony ring: solid up to ay+4, walk on ay+5, railing round the pit
                        if (y <= ay + 3) m = ad == HALF + 1 && y >= ay && y <= ay + 2 && Math.floorMod(dx + dz, 4) == 0 ? Material.SHROOMLIGHT
                                : ad == HALF + 1 ? Material.POLISHED_BLACKSTONE_BRICKS : Material.DEEPSLATE_TILES;
                        else if (y == ay + 4) m = ad == HALF + 1 ? Material.RED_NETHER_BRICKS : ((dx + dz) & 1) == 0 ? Material.POLISHED_BLACKSTONE : Material.POLISHED_DEEPSLATE;
                        else if (ad == HALF + 1 && y == ay + 5) m = Material.RED_STAINED_GLASS;
                        else if (ad == HALF + 1 && y <= ay + 16) m = Material.BARRIER;
                        else if (Math.abs(dx) == ROOM && Math.abs(dz) == ROOM) m = y <= ay + 15 ? Material.POLISHED_BLACKSTONE_BRICKS : Material.AIR;
                        else m = Material.AIR;
                    }
                    w.getBlockAt(ax + dx, y, az + dz).setType(m, false);
                }
            }
        // lanterns on the balcony corners, and the way back up
        for (int[] c : new int[][]{{ROOM, ROOM}, {-ROOM, ROOM}, {ROOM, -ROOM}, {-ROOM, -ROOM}})
            w.getBlockAt(ax + c[0], ay + 16, az + c[1]).setType(Material.LANTERN, false);
        int rz = az - ROOM; // the north wall
        for (int dx = -2; dx <= 2; dx++)
            for (int y = ay + 5; y <= ay + 10; y++) {
                boolean frame = Math.abs(dx) == 2 || y == ay + 10;
                w.getBlockAt(ax + dx, y, rz).setType(frame ? Material.RED_NETHER_BRICKS : Material.CRYING_OBSIDIAN, false);
            }
        decorateArena(w, ax, ay, az);
        centers.put("duels", new Location(w, ax + 0.5, ay + 5, rz + 2.5));
        if (gate == null && hcfDuels()) buildGate(w);
        if (by != null) EvadeHCF.msg(by, "Duel Arena built under spawn at " + ax + ", " + ay + ", " + az + ". Gate down at " + (gate == null ? "?" : gate[0] + ", " + gate[2]) + ".");
        hcf.save();
        return true;
    }

    private static void bd(World w, int x, int y, int z, String d) {
        w.getBlockAt(x, y, z).setBlockData(Bukkit.createBlockData(d), false);
    }

    /** Face of a square ring at distance k: 0 north, 1 east, 2 south, 3 west; a runs along it. */
    private static int[] ring(int ax, int az, int f, int a, int k) {
        return switch (f) {
            case 0 -> new int[]{ax + a, az - k};
            case 1 -> new int[]{ax + k, az + a};
            case 2 -> new int[]{ax + a, az + k};
            default -> new int[]{ax - k, az + a};
        };
    }

    private static final String[] FACE = {"north", "east", "south", "west"};

    /**
     * Dresses the hall: an emblem on the pit floor with marked start pads, banners round the pit, tiered seats on the
     * balcony, pillars and banners on the walls, a chandelier over the pit and lights in the corners.
     */
    private void decorateArena(World w, int ax, int ay, int az) {
        // the pit floor: rings, spokes and a red heart, with the two start pads marked
        for (int dx = -(HALF - 1); dx <= HALF - 1; dx++)
            for (int dz = -(HALF - 1); dz <= HALF - 1; dz++) {
                double d = Math.hypot(dx, dz);
                Material m;
                if (d <= 2.5) m = d <= 1 ? Material.REDSTONE_BLOCK : Material.RED_CONCRETE;
                else if (d < 3.5) m = Material.GOLD_BLOCK;
                else if (Math.abs(d - 7) < 0.55) m = Material.GILDED_BLACKSTONE;
                else if (Math.abs(d - 12) < 0.55) m = Material.RED_NETHER_BRICKS;
                else if (dx == 0 || dz == 0) m = Material.RED_NETHER_BRICKS;
                else if (Math.abs(dx) == Math.abs(dz)) m = Material.CHISELED_POLISHED_BLACKSTONE;
                else if (Math.max(Math.abs(dx), Math.abs(dz)) == HALF - 1) m = Material.POLISHED_BLACKSTONE_BRICKS;
                else m = ((dx * 7 + dz * 13) & 7) == 0 ? Material.CRACKED_POLISHED_BLACKSTONE_BRICKS : ((dx + dz) & 1) == 0 ? Material.BLACKSTONE : Material.POLISHED_BLACKSTONE;
                w.getBlockAt(ax + dx, ay - 1, az + dz).setType(m, false);
            }
        for (int s : new int[]{-9, 9})
            for (int dz = -1; dz <= 1; dz++)
                for (int dx = -1; dx <= 1; dx++)
                    w.getBlockAt(ax + s + dx, ay - 1, az + dz).setType(dx == 0 && dz == 0 ? Material.CRYING_OBSIDIAN : Material.POLISHED_BLACKSTONE_BRICKS, false);
        // banners hanging on the pit wall, facing in
        for (int f = 0; f < 4; f++)
            for (int a : new int[]{-10, -5, 5, 10}) {
                int[] p = ring(ax, az, f, a, HALF);
                if (!w.getBlockAt(p[0], ay + 2, p[1]).getType().isAir()) continue;
                bd(w, p[0], ay + 2, p[1], "minecraft:red_wall_banner[facing=" + FACE[(f + 2) % 4] + "]");
            }
        // tiered seats round the balcony (clear walkways on the four axes and at the corners)
        for (int f = 0; f < 4; f++)
            for (int a = -(ROOM - 3); a <= ROOM - 3; a++) {
                if (Math.abs(a) <= 2) continue;
                String face = FACE[f]; // seats face the pit, so the high back is toward the wall
                int[] low = ring(ax, az, f, a, ROOM - 1), high = ring(ax, az, f, a, ROOM);
                bd(w, low[0], ay + 5, low[1], "minecraft:polished_blackstone_brick_stairs[facing=" + face + "]");
                w.getBlockAt(high[0], ay + 5, high[1]).setType(Material.POLISHED_BLACKSTONE_BRICKS, false);
                bd(w, high[0], ay + 6, high[1], "minecraft:polished_blackstone_brick_stairs[facing=" + face + "]");
                if (Math.floorMod(a, 4) == 0) w.getBlockAt(low[0], ay + 4, low[1]).setType(Material.RED_NETHER_BRICKS, false);
            }
        // red carpet runners on the four walkways
        for (int f = 0; f < 4; f++)
            for (int k = HALF + 2; k <= ROOM; k++)
                for (int a = -1; a <= 1; a++) {
                    int[] p = ring(ax, az, f, a, k);
                    if (w.getBlockAt(p[0], ay + 5, p[1]).getType().isAir()) w.getBlockAt(p[0], ay + 5, p[1]).setType(Material.RED_CARPET, false);
                }
        // the walls: pillars every 6 with chiseled caps, banners and inset lights between them
        for (int f = 0; f < 4; f++)
            for (int a = -ROOM; a <= ROOM; a++) {
                int[] p = ring(ax, az, f, a, ROOM + 1);
                if (Math.floorMod(a, 6) == 0 && Math.abs(a) != 0) {
                    int[] q = ring(ax, az, f, a, ROOM);
                    for (int y = ay + 7; y <= ay + 16; y++)
                        w.getBlockAt(q[0], y, q[1]).setType(y == ay + 16 || y == ay + 7 ? Material.CHISELED_POLISHED_BLACKSTONE
                                : y == ay + 11 ? Material.RED_NETHER_BRICKS : Material.POLISHED_BLACKSTONE_BRICKS, false);
                } else if (Math.floorMod(a, 6) == 3) {
                    w.getBlockAt(p[0], ay + 13, p[1]).setType(Material.SHROOMLIGHT, false);
                    int[] q = ring(ax, az, f, a, ROOM);
                    bd(w, q[0], ay + 11, q[1], "minecraft:red_wall_banner[facing=" + FACE[(f + 2) % 4] + "]");
                }
            }
        // the chandelier over the pit
        for (int y = ay + 12; y <= ay + 16; y++) w.getBlockAt(ax, y, az).setType(Material.IRON_CHAIN, false);
        for (int dx = -3; dx <= 3; dx++)
            for (int dz = -3; dz <= 3; dz++) {
                double d = Math.hypot(dx, dz);
                if (Math.abs(d - 3) < 0.5) w.getBlockAt(ax + dx, ay + 11, az + dz).setType(Material.POLISHED_BLACKSTONE_BRICK_WALL, false);
            }
        w.getBlockAt(ax, ay + 11, az).setType(Material.REDSTONE_BLOCK, false);
        for (int[] o : new int[][]{{3, 0}, {-3, 0}, {0, 3}, {0, -3}, {2, 2}, {-2, 2}, {2, -2}, {-2, -2}})
            bd(w, ax + o[0], ay + 10, az + o[1], "minecraft:lantern[hanging=true]");
        for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) w.getBlockAt(ax + o[0], ay + 11, az + o[1]).setType(Material.RED_NETHER_BRICKS, false);
        // hanging lights over the balcony corners
        for (int[] c : new int[][]{{1, 1}, {-1, 1}, {1, -1}, {-1, -1}}) {
            int x = ax + c[0] * (ROOM - 2), z = az + c[1] * (ROOM - 2);
            for (int y = ay + 12; y <= ay + 16; y++) w.getBlockAt(x, y, z).setType(Material.IRON_CHAIN, false);
            bd(w, x, ay + 11, z, "minecraft:lantern[hanging=true]");
        }
    }

    /** A dark archway on the surface where the old ring was. Walk through it to go down to the arena. */
    private void buildGate(World w) {
        Area a = area("duels");
        Location f = findOpen(w, a.tx(), a.tz(), hcf.hcfSpawn().getBlockY(), 3, 7, 14);
        if (f == null) f = findOpen(w, a.tx(), a.tz(), hcf.hcfSpawn().getBlockY(), 2, 6, 20);
        if (f == null) {
            hcf.getLogger().warning("No room for the Duel Arena gate near " + a.tx() + "," + a.tz() + ".");
            return;
        }
        gate = new int[]{f.getBlockX(), f.getBlockY(), f.getBlockZ()};
        gateBlocks(w);
    }

    static final String GATE_MENU = "hcf_duelmenu", GATE_STATS = "hcf_gatestats";
    static final String DUELS_MOVED = "&c&lᴅᴜᴇʟꜱ &8» &f&lᴋɪᴛᴘᴠᴘ\n&7Duels have moved to KitPvP.\n&e&lʀɪɢʜᴛ-ᴄʟɪᴄᴋ &7to go there.";

    /** Relabels the duel boards already standing at spawn when HCF duels are off, without rebuilding anything. */
    /** Signs placed once by /hcf npcs keep their old wording; bring them up to the current text without rebuilding anything. */
    void relabelSigns() {
        World w = hcf.world();
        if (w == null) return;
        var plain = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText();
        int n = 0;
        for (TextDisplay t : w.getEntitiesByClass(TextDisplay.class)) {
            if (!t.getScoreboardTags().contains(SIGN)) continue;
            String raw = plain.serialize(t.text());
            String[] ln = raw.split("\n");
            String now = null;
            if (raw.startsWith("ᴡᴇʟᴄᴏᴍᴇ ᴛᴏ ᴇᴠᴀᴅᴇ"))
                now = "&c&lᴡᴇʟᴄᴏᴍᴇ ᴛᴏ ᴇᴠᴀᴅᴇ\n&7Click a pillar around the plaza to travel,\n&7or type &f/places&7 anywhere in spawn.";
            else if (raw.startsWith("PARKOUR START"))
                now = "&f&lPARKOUR START\n&7Stand on the crying obsidian to start.\n&7Gold blocks are checkpoints.";
            else for (Area a : AREAS) {
                String nm = EvadeHCF.strip(a.name());
                if (!ln[0].equals(nm)) continue;
                if (ln.length >= 4 && ln[2].contains(" blocks ")) {
                    String dist = ln[2].endsWith(".") ? ln[2] : ln[2] + ".";
                    now = a.name() + "\n&7" + a.blurb() + "\n&8" + dist + "\n&e&lʀɪɢʜᴛ-ᴄʟɪᴄᴋ ᴛᴏ ᴛʀᴀᴠᴇʟ";
                } else if (ln.length == 2) now = a.name() + "\n&7" + a.blurb();
                break;
            }
            if (now == null || plain.serialize(EvadeHCF.c(now)).equals(raw)) continue;
            t.text(EvadeHCF.c(now));
            n++;
        }
        if (n > 0) hcf.getLogger().info("Relabelled " + n + " spawn signs to the current wording.");
    }

    void relabelDuelBoards() {
        relabelSigns();
        if (hcfDuels() || hcf.world() == null) return;
        int n = 0;
        for (TextDisplay t : hcf.world().getEntitiesByClass(TextDisplay.class)) {
            if (!t.getScoreboardTags().contains(SIGN)) continue;
            String raw = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(t.text());
            if (raw.contains("ᴅᴜᴇʟ ᴍᴇɴᴜ") || raw.contains("ᴛʜᴇ ᴅᴜᴇʟɪꜱᴛ")) {
                t.text(EvadeHCF.c(DUELS_MOVED));
                n++;
            }
        }
        if (n > 0) hcf.getLogger().info("Relabelled " + n + " HCF duel boards to point at KitPvP.");
        removeGateEntities();
    }

    /** With HCF duels off, the gatehouse signs, swords, menu buttons and stats board come down (the blocks are a fountain now). */
    void removeGateEntities() {
        World w = hcf.world();
        if (hcfDuels() || w == null) return;
        int gx = gate != null ? gate[0] : 43, gy = gate != null ? gate[1] : 88, gz = gate != null ? gate[2] : -46;
        int n = 0;
        for (org.bukkit.entity.Entity e : w.getNearbyEntities(new Location(w, gx + 0.5, gy + 5, gz + 0.5), 4, 7, 4)) {
            Set<String> tags = e.getScoreboardTags();
            if (!tags.contains(Guide.TAG) && !tags.contains(GATE_MENU)) continue;
            if (tags.contains(SpawnPortals.TAG)) continue;   // the Nether portal board sits inside this box now
            if (!(e instanceof TextDisplay || e instanceof ItemDisplay || e instanceof Interaction)) continue;
            e.remove();
            n++;
        }
        gateStats = null;
        if (n > 0) hcf.getLogger().info("Removed " + n + " old Duel Arena gate displays (fountain now).");
    }

    @EventHandler
    public void onSignsLoad(org.bukkit.event.world.EntitiesLoadEvent e) {
        if (e.getWorld() != hcf.world()) return;
        for (org.bukkit.entity.Entity x : e.getEntities())
            if (x instanceof TextDisplay && x.getScoreboardTags().contains(SIGN)) {
                Bukkit.getScheduler().runTask(hcf, this::relabelSigns);
                return;
            }
    }

    @EventHandler
    public void onGateEntitiesLoad(org.bukkit.event.world.EntitiesLoadEvent e) {
        if (hcfDuels() || e.getWorld() != hcf.world()) return;
        int gx = gate != null ? gate[0] : 43, gz = gate != null ? gate[2] : -46;
        int cx = e.getChunk().getX(), cz = e.getChunk().getZ();
        if (cx < (gx - 4) >> 4 || cx > (gx + 4) >> 4 || cz < (gz - 4) >> 4 || cz > (gz + 4) >> 4) return;
        Bukkit.getScheduler().runTask(hcf, this::removeGateEntities);
    }
    private TextDisplay gateStats;

    private static final Set<Material> PLAZA_FLOOR = EnumSet.of(Material.COBBLESTONE, Material.STONE, Material.ANDESITE, Material.GRAVEL,
            Material.MOSSY_COBBLESTONE, Material.DIRT, Material.GRASS_BLOCK, Material.COARSE_DIRT, Material.POLISHED_ANDESITE, Material.STONE_BRICKS,
            Material.RED_NETHER_BRICKS, Material.SMOOTH_STONE, Material.CRACKED_STONE_BRICKS, Material.CHISELED_STONE_BRICKS, Material.MOSSY_STONE_BRICKS, Material.DIRT_PATH);

    /** The gatehouse in the spawn's stone: brick pillars, an arched doorway, a red band, banners, lanterns and a paved court. */
    private void gateBlocks(World w) {
        int gx = gate[0], gy = gate[1], gz = gate[2];
        // paved court round the gate, only over plain plaza floor with open air above
        for (int dx = -5; dx <= 5; dx++)
            for (int dz = -5; dz <= 5; dz++) {
                Block b = w.getBlockAt(gx + dx, gy - 1, gz + dz);
                if (!PLAZA_FLOOR.contains(b.getType()) || !b.getRelative(0, 1, 0).getType().isAir() && Math.abs(dx) > 3) continue;
                int ax = Math.abs(dx), d = Math.max(ax, Math.abs(dz));
                Material m = d == 5 ? Material.STONE_BRICKS : ax <= 1 ? (dz == 0 ? Material.CHISELED_STONE_BRICKS : Material.SMOOTH_STONE)
                        : ax == 2 ? Material.POLISHED_ANDESITE : ((dx + dz) & 1) == 0 ? Material.STONE_BRICKS : Material.POLISHED_ANDESITE;
                b.setType(m, false);
            }
        for (int dx = -3; dx <= 3; dx++)
            for (int dz = -1; dz <= 1; dz++)
                for (int y = gy; y <= gy + 7; y++) {
                    int ax = Math.abs(dx), h = y - gy;
                    String s;
                    if (h <= 4 && ax == 3) s = h == 2 && dz == 0 ? "minecraft:chiseled_stone_bricks" : dz == 0 ? "minecraft:stone_bricks" : "minecraft:polished_andesite";
                    else if (h <= 3 && ax == 2) s = "minecraft:stone_bricks";
                    else if (h == 4 && ax == 2) s = "minecraft:chiseled_stone_bricks";
                    else if (h == 4 && ax == 1) s = "minecraft:stone_brick_stairs[facing=" + (dx < 0 ? "west" : "east") + ",half=top]";
                    else if (h == 5) s = dz != 0 && ax <= 2 ? (ax == 0 ? "minecraft:chiseled_stone_bricks" : "minecraft:polished_andesite") : "minecraft:stone_bricks";
                    else if (h == 6) s = ax == 3 && dz != 0 ? "minecraft:stone_brick_wall" : ax <= 2 ? "minecraft:stone_brick_slab" : "minecraft:stone_bricks";
                    else if (h == 7) s = ax == 3 && dz != 0 ? "minecraft:lantern" : "minecraft:air";
                    else s = "minecraft:air";
                    bd(w, gx + dx, y, gz + dz, s);
                }
        // red banners on both faces of each pillar, lanterns hung under the arch
        for (int sx : new int[]{-3, 3}) {
            bd(w, gx + sx, gy + 3, gz - 2, "minecraft:light_gray_wall_banner[facing=north]");
            bd(w, gx + sx, gy + 3, gz + 2, "minecraft:light_gray_wall_banner[facing=south]");
        }
        bd(w, gx, gy + 4, gz, "minecraft:lantern[hanging=true]");
    }

    /** Signs, crossed swords, a live queue board and a click-for-menu button on the gate. Run by /hcf npcs. */
    private void gateDecor(World w) {
        if (gate == null || !hcfDuels()) return; // John, Dec 15: the gatehouse is gone, a fountain stands there now
        gateBlocks(w);
        int gx = gate[0], gy = gate[1], gz = gate[2];
        text(w, new Location(w, gx + 0.5, gy + 8.2, gz + 0.5), "&c&l⚔ ᴅᴜᴇʟ ᴀʀᴇɴᴀ ⚔\n&71v1, same kit for both, nothing is lost\n&fWalk through the gate to go down", 1.3f, SIGN);
        for (int i = 0; i < 2; i++) {
            float ang = (float) Math.toRadians(i == 0 ? 45 : -45);
            boolean flip = i == 1;
            w.spawn(new Location(w, gx + 0.5, gy + 6.9, gz + 0.5), ItemDisplay.class, d -> {
                d.addScoreboardTag(Guide.TAG);
                d.addScoreboardTag(SIGN);
                d.setItemStack(new ItemStack(Material.DIAMOND_SWORD));
                d.setBillboard(Display.Billboard.VERTICAL);
                d.setPersistent(true);
                d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(ang, 0, 0, 1),
                        new Vector3f(flip ? -1.1f : 1.1f, 1.1f, 1.1f), new AxisAngle4f()));
            });
        }
        // a board on each face: how it works and who's waiting, plus a button that opens the menu
        for (int side : new int[]{-1, 1}) {
            Location at = new Location(w, gx + 0.5 + side * 3.0, gy + 1.5, gz + 0.5 + side * -3.0);
            text(w, at, hcfDuels() ? "&c&lᴅᴜᴇʟ ᴍᴇɴᴜ\n&7Queue, your record and the top duelists.\n&e&lʀɪɢʜᴛ-ᴄʟɪᴄᴋ" : DUELS_MOVED, 0.85f, SIGN);
            w.spawn(at.clone().add(0, -1.5, 0), Interaction.class, it -> {
                it.addScoreboardTag(Guide.TAG);
                it.addScoreboardTag(GATE_MENU);
                it.setInteractionWidth(1.4f);
                it.setInteractionHeight(2.2f);
                it.setResponsive(true);
                it.setPersistent(true);
            });
        }
        gateStats = w.spawn(new Location(w, gx + 0.5, gy + 1.2, gz - 2.6), TextDisplay.class, t -> {
            t.addScoreboardTag(Guide.TAG);
            t.addScoreboardTag(SIGN);
            t.addScoreboardTag(GATE_STATS);
            t.setBillboard(Display.Billboard.VERTICAL);
            t.setAlignment(TextDisplay.TextAlignment.CENTER);
            t.setShadowed(true);
            t.setBackgroundColor(Color.fromARGB(120, 12, 0, 0));
            t.setViewRange(0.6f);
            t.setPersistent(true);
        });
        updateGateStats();
    }

    private void updateGateStats() {
        if (gateStats == null || !gateStats.isValid()) return;
        String now = fa == null ? "&aArena free" : "&cFighting: &f" + name(fa) + " &7vs &f" + name(fb);
        Map.Entry<UUID, int[]> top = record.entrySet().stream().max(Comparator.comparingInt(e -> e.getValue()[0])).orElse(null);
        gateStats.text(EvadeHCF.c(now + "\n&7In queue: &f" + queue.size()
                + (top == null ? "" : "\n&6Top duelist: &f" + name(top.getKey()) + " &a" + top.getValue()[0] + "W")));
    }

    private static final class DuelMenu implements InventoryHolder {
        Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    /** John, Dec 15: duels live in KitPvP only. duels.hcf-enabled: true brings the HCF spawn pit back; nothing is deleted. */
    boolean hcfDuels() {
        return hcf.getConfig().getBoolean("duels.hcf-enabled", false);
    }

    /** Points an HCF player at KitPvP duels, with a click that takes them there. */
    void toKitPvp(Player p) {
        p.sendMessage(EvadeHCF.c("&c&lDuels &7are in &fKitPvP &7now: ranked, unranked, parties and 15 kits. ")
                .append(EvadeHCF.c("&a&l[Go to KitPvP]").clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/kitpvp"))
                        .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(EvadeHCF.c("&7Then &f/duel <player> &7or &f/queue"))))
        );
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.6f, 1.4f);
    }

    void duelMenu(Player p) {
        if (!hcfDuels()) {
            toKitPvp(p);
            return;
        }
        DuelMenu h = new DuelMenu();
        h.inv = Bukkit.createInventory(h, 27, EvadeHCF.c("&4&lᴅᴜᴇʟ ᴀʀᴇɴᴀ &8» &0Menu"));
        ItemStack red = Guide.item(Material.RED_STAINED_GLASS_PANE, " "), black = Guide.item(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < 27; i++) h.inv.setItem(i, i % 2 == 0 ? red : black);
        boolean in = queue.contains(p.getUniqueId());
        h.inv.setItem(4, Guide.item(Material.BOOK, "&c&lHow it works", "&7Both players get the same kit.", "&7Nothing you carry is touched,",
                "&7and losing costs nothing: no deathban,", "&7no lost items, no lost lives.", "", "&f/duel <player> &7to challenge someone"));
        h.inv.setItem(11, Guide.item(Material.DIAMOND_SWORD, in ? "&c&lLeave the queue" : "&a&lJoin the queue",
                "&7" + queue.size() + " waiting", "&7You get matched with the next player.", "", "&e» Click"));
        int[] r = record.getOrDefault(p.getUniqueId(), new int[2]);
        h.inv.setItem(13, Guide.item(Material.NAME_TAG, "&f&lYour record", "&a" + r[0] + " wins &8| &c" + r[1] + " losses"));
        List<Map.Entry<UUID, int[]>> l = new ArrayList<>(record.entrySet());
        l.sort((x, y) -> y.getValue()[0] - x.getValue()[0]);
        List<String> lore = new ArrayList<>();
        for (int i = 0; i < Math.min(5, l.size()); i++)
            lore.add("&6" + (i + 1) + ". &f" + name(l.get(i).getKey()) + " &a" + l.get(i).getValue()[0] + "W &c" + l.get(i).getValue()[1] + "L");
        if (lore.isEmpty()) lore.add("&7No duels yet. Be the first.");
        h.inv.setItem(15, Guide.item(Material.GOLDEN_HELMET, "&6&lTop duelists", lore));
        h.inv.setItem(22, Guide.item(Material.LADDER, "&f&lGo down to the arena", "&7Watch from the balcony.", "", "&e» Click"));
        p.openInventory(h.inv);
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
    }

    @EventHandler
    public void onDuelMenuClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof DuelMenu)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getView().getTopInventory()) return;
        switch (e.getSlot()) {
            case 11 -> {
                p.closeInventory();
                duelCommand(p, new String[]{"queue"});
                updateGateStats();
            }
            case 22 -> {
                p.closeInventory();
                enterArena(p);
            }
            default -> {
            }
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onGateMenuClick(PlayerInteractEntityEvent e) {
        if (e.getHand() != org.bukkit.inventory.EquipmentSlot.HAND || !e.getRightClicked().getScoreboardTags().contains(GATE_MENU)) return;
        e.setCancelled(true);
        duelMenu(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onGateMenuHit(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player p && e.getEntity().getScoreboardTags().contains(GATE_MENU)) {
            e.setCancelled(true);
            duelMenu(p);
        }
    }

    private void enterArena(Player p) {
        if (!hcfDuels()) {
            toKitPvp(p);
            return;
        }
        if (hcf.tagged(p)) {
            EvadeHCF.bad(p, "Not while you're in combat.");
            return;
        }
        if (!arenaBuilt()) buildArena(null);
        allowTp.add(p.getUniqueId());
        p.teleport(balcony());
        p.playSound(p.getLocation(), Sound.BLOCK_PORTAL_TRAVEL, 0.25f, 1.6f);
        p.sendActionBar(EvadeHCF.c("&c&lDuel Arena &7- &f/duel <player> &7or talk to the Duelist"));
    }
    private boolean inGate(Location l) {
        return hcfDuels() && gate != null && l.getWorld() == hcf.world() && Math.abs(l.getBlockX() - gate[0]) <= 1 && l.getBlockZ() == gate[2]
                && l.getBlockY() >= gate[1] && l.getBlockY() <= gate[1] + 3;
    }

    private boolean inReturnGate(Location l) {
        return arena != null && arena[1] < 60 && l.getWorld() == hcf.world() && Math.abs(l.getBlockX() - arena[0]) <= 1
                && l.getBlockZ() <= arena[2] - ROOM + 1 && l.getBlockY() >= arena[1] + 5 && l.getBlockY() <= arena[1] + 8;
    }

    @EventHandler(ignoreCancelled = true)
    public void onGateMove(PlayerMoveEvent e) {
        if (e.getTo() == null || e.getFrom().getBlock().equals(e.getTo().getBlock())) return;
        Player p = e.getPlayer();
        Location to = e.getTo();
        if (inGate(to) && !inGate(e.getFrom())) {
            enterArena(p);
        } else if (inReturnGate(to) && !inFight(p)) {
            allowTp.add(p.getUniqueId());
            p.teleport(gateExit());
            p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.2f);
        }
    }

    private void gateFx() {
        World w = hcf.world();
        if (w == null || gate == null || !hcfDuels() || !w.isChunkLoaded(gate[0] >> 4, gate[2] >> 4)) return;
        w.spawnParticle(Particle.DUST, gate[0] + 0.5, gate[1] + 1.6, gate[2] + 0.5, 14, 0.7, 1.0, 0.05, new Particle.DustOptions(Color.RED, 1.2f));
        w.spawnParticle(Particle.PORTAL, gate[0] + 0.5, gate[1] + 1.4, gate[2] + 0.5, 10, 0.6, 0.9, 0.05, 0.2);
    }

    private void clearArena(World w) {
        for (int dx = -7; dx <= 7; dx++)
            for (int dz = -7; dz <= 7; dz++)
                for (int h = -1; h <= 10; h++) {
                    Block b = w.getBlockAt(arena[0] + dx, arena[1] + h, arena[2] + dz);
                    Material m = b.getType();
                    if (h >= 0 && (m == Material.BARRIER || m == Material.RED_STAINED_GLASS || m == Material.LANTERN || m == Material.POLISHED_BLACKSTONE_BRICKS))
                        b.setType(Material.AIR, false);
                    // the old floor goes back to the plaza's cobblestone
                    if (h == -1 && (m == Material.POLISHED_BLACKSTONE_BRICKS || m == Material.RED_NETHER_BRICKS || m == Material.BLACKSTONE || m == Material.POLISHED_BLACKSTONE))
                        b.setType(Material.COBBLESTONE, false);
                }
    }
    private String canDuel(Player p) {
        if (!hcf.inSafezone(p.getLocation())) return p.getName() + " has to be in spawn.";
        if (hcf.tagged(p)) return p.getName() + " is combat tagged.";
        if (inFight(p)) return p.getName() + " is already fighting.";
        if (hcf.tournament != null && hcf.tournament.inArena(p.getLocation())) return p.getName() + " is in the tournament.";
        if (runs.containsKey(p.getUniqueId())) return null;
        return null;
    }

    void duelCommand(CommandSender s, String[] a) {
        if (!(s instanceof Player p)) {
            if (a.length > 0 && a[0].equalsIgnoreCase("build")) buildArena(s);
            else EvadeHCF.msg(s, "HCF spawn duel pit " + (arenaBuilt() ? "built" : "not built") + ". Queue: " + queue.size() + ". (KitPvP duels have their own arenas: /duels)");
            return;
        }
        if (!hcfDuels() && !(a.length > 0 && a[0].equalsIgnoreCase("build") && EvadeHCF.staff(p))) {
            toKitPvp(p);
            return;
        }
        if (a.length == 0) {
            duelMenu(p);
            return;
        }
        String sub = a[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "build" -> {
                if (EvadeHCF.staff(p)) buildArena(p);
            }
            case "queue", "q" -> {
                if (queue.remove(p.getUniqueId())) {
                    EvadeHCF.msg(p, "You left the duel queue.");
                    return;
                }
                String why = canDuel(p);
                if (why != null) {
                    EvadeHCF.bad(p, why);
                    return;
                }
                queue.add(p.getUniqueId());
                EvadeHCF.msg(p, "You're in the duel queue &8(" + queue.size() + " waiting)&7. Run it again to leave.");
            }
            case "accept" -> {
                UUID from = a.length > 1 ? Optional.ofNullable(Bukkit.getPlayerExact(a[1])).map(Player::getUniqueId).orElse(null) : asks.get(p.getUniqueId());
                if (from == null || !from.equals(asks.get(p.getUniqueId())) || System.currentTimeMillis() - askAt.getOrDefault(p.getUniqueId(), 0L) > 60_000) {
                    EvadeHCF.bad(p, "No duel request to accept.");
                    return;
                }
                asks.remove(p.getUniqueId());
                Player o = Bukkit.getPlayer(from);
                if (o == null) {
                    EvadeHCF.bad(p, "They logged off.");
                    return;
                }
                pairs.add(new UUID[]{from, p.getUniqueId()});
                EvadeHCF.msg(p, "Duel accepted." + (fa != null ? " The arena is busy, you're next in line." : ""));
                EvadeHCF.msg(o, p.getName() + " accepted your duel.");
            }
            case "deny" -> {
                if (asks.remove(p.getUniqueId()) != null) EvadeHCF.msg(p, "Duel request turned down.");
            }
            case "top" -> {
                EvadeHCF.msg(p, "&c&lTop duelists");
                List<Map.Entry<UUID, int[]>> l = new ArrayList<>(record.entrySet());
                l.sort((x, y) -> y.getValue()[0] - x.getValue()[0]);
                for (int i = 0; i < Math.min(10, l.size()); i++)
                    p.sendMessage(EvadeHCF.c(" &6" + (i + 1) + ". &f" + name(l.get(i).getKey()) + " &a" + l.get(i).getValue()[0] + "W &c" + l.get(i).getValue()[1] + "L"));
            }
            case "help" -> {
                EvadeHCF.msg(p, "&c&lDuel Arena &7(under spawn, take the gate north-east of the plaza). Same kit for both, nothing is lost, no deathban.");
                p.sendMessage(EvadeHCF.c(" &f/duel <player> &7challenge someone in spawn"));
                p.sendMessage(EvadeHCF.c(" &f/duel accept &8| &f/duel deny"));
                p.sendMessage(EvadeHCF.c(" &f/duel queue &7get matched with anyone"));
                p.sendMessage(EvadeHCF.c(" &f/duel top &7best duelists"));
            }
            default -> {
                Player t = Bukkit.getPlayerExact(a[0]);
                if (t == null || t == p) {
                    EvadeHCF.bad(p, "That player isn't online.");
                    return;
                }
                if (!arenaBuilt()) {
                    EvadeHCF.bad(p, "The Duel Arena isn't built yet.");
                    return;
                }
                String why = canDuel(p);
                if (why == null) why = canDuel(t);
                if (why != null) {
                    EvadeHCF.bad(p, why);
                    return;
                }
                asks.put(t.getUniqueId(), p.getUniqueId());
                askAt.put(t.getUniqueId(), System.currentTimeMillis());
                EvadeHCF.msg(p, "Duel request sent to &f" + t.getName() + "&7.");
                t.sendMessage(EvadeHCF.c("&c&lDuel &f" + p.getName() + " &7wants to duel you. Same kit, nothing is lost."));
                t.sendMessage(EvadeHCF.c(" &a/duel accept &7or &c/duel deny &8(60s)"));
                t.playSound(t.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 0.8f, 1.2f);
            }
        }
    }

    private int statsTick;

    private void tick() {
        gateFx();
        spin();
        if (++statsTick % 3 == 0) updateGateStats();
        if (arena != null)
            for (Player p : hcf.world().getPlayers())
                if (inArena(p.getLocation()) && !inFight(p) && p.getGameMode() != GameMode.SPECTATOR && !EvadeHCF.staff(p)) {
                    allowTp.add(p.getUniqueId());
                    p.teleport(exit());
                    p.sendActionBar(EvadeHCF.c("&7The pit is for duels. Watch from the balcony."));
                }
        if (fa != null && System.currentTimeMillis() > fightEnds) {
            Player x = Bukkit.getPlayer(fa), y = Bukkit.getPlayer(fb);
            EvadeHCF.hcfCast(EvadeHCF.c("&c&lDuel &f" + (x == null ? "?" : x.getName()) + " &7and &f" + (y == null ? "?" : y.getName()) + " &7ran out of time: a draw."));
            end(null);
        }
        if (fa != null || !arenaBuilt()) return;
        while (!pairs.isEmpty()) {
            UUID[] pr = pairs.poll();
            if (start(pr[0], pr[1])) return;
        }
        queue.removeIf(u -> {
            Player p = Bukkit.getPlayer(u);
            return p == null || canDuel(p) != null;
        });
        if (queue.size() >= 2) start(queue.poll(), queue.poll());
    }

    private boolean start(UUID ua, UUID ub) {
        Player a = Bukkit.getPlayer(ua), b = Bukkit.getPlayer(ub);
        if (a == null || b == null || canDuel(a) != null || canDuel(b) != null) {
            if (a != null) EvadeHCF.bad(a, "The duel was called off.");
            if (b != null) EvadeHCF.bad(b, "The duel was called off.");
            return false;
        }
        queue.remove(ua);
        queue.remove(ub);
        runs.remove(ua);
        runs.remove(ub);
        asks.remove(ua);
        asks.remove(ub);
        fa = ua;
        fb = ub;
        fightFrom = System.currentTimeMillis() + 3000;
        fightEnds = System.currentTimeMillis() + 3 * 60_000;
        enter(a, true);
        enter(b, false);
        EvadeHCF.hcfCast(EvadeHCF.c("&c&lDuel &f" + a.getName() + " &7vs &f" + b.getName() + " &7in the Duel Arena. &8(/places to watch)"));
        for (int i = 3; i >= 0; i--) {
            int n = i;
            Bukkit.getScheduler().runTaskLater(hcf, () -> {
                for (Player p : new Player[]{Bukkit.getPlayer(ua), Bukkit.getPlayer(ub)})
                    if (p != null && inFight(p)) {
                        p.showTitle(net.kyori.adventure.title.Title.title(EvadeHCF.c(n == 0 ? "&c&lFIGHT" : "&c&l" + n), EvadeHCF.c("")));
                        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1f);
                    }
            }, (3 - i) * 20L);
        }
        return true;
    }

    private void enter(Player p, boolean first) {
        UUID u = p.getUniqueId();
        names.put(u, p.getName());
        YamlConfiguration y = new YamlConfiguration();
        y.set("inv", Arrays.asList(p.getInventory().getStorageContents()));
        y.set("armor", Arrays.asList(p.getInventory().getArmorContents()));
        y.set("off", p.getInventory().getItemInOffHand());
        y.set("health", p.getHealth());
        y.set("food", p.getFoodLevel());
        try {
            y.save(saveFile(u));
        } catch (Exception ex) {
            hcf.getLogger().warning("Couldn't back up " + p.getName() + "'s inventory for a duel: " + ex);
        }
        p.getInventory().clear();
        for (PotionEffect fx : p.getActivePotionEffects()) p.removePotionEffect(fx.getType());
        kit(p);
        p.setHealth(p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue());
        p.setFoodLevel(20);
        p.setSaturation(20);
        p.setFireTicks(0);
        p.setGameMode(GameMode.SURVIVAL);
        Location l = new Location(hcf.world(), arena[0] + 0.5 + (first ? -9 : 9), arena[1], arena[2] + 0.5, first ? -90 : 90, 0);
        allowTp.add(u);
        p.teleport(l);
    }

    private static ItemStack ench(Material m, Object... e) {
        ItemStack it = new ItemStack(m);
        for (int i = 0; i < e.length; i += 2) it.addUnsafeEnchantment((Enchantment) e[i], (int) e[i + 1]);
        return it;
    }

    private static ItemStack pot(Material m, PotionType t) {
        ItemStack it = new ItemStack(m);
        PotionMeta pm = (PotionMeta) it.getItemMeta();
        pm.setBasePotionType(t);
        it.setItemMeta(pm);
        return it;
    }

    private void kit(Player p) {
        var inv = p.getInventory();
        inv.setHelmet(ench(Material.DIAMOND_HELMET, Enchantment.PROTECTION, 2, Enchantment.UNBREAKING, 3));
        inv.setChestplate(ench(Material.DIAMOND_CHESTPLATE, Enchantment.PROTECTION, 2, Enchantment.UNBREAKING, 3));
        inv.setLeggings(ench(Material.DIAMOND_LEGGINGS, Enchantment.PROTECTION, 2, Enchantment.UNBREAKING, 3));
        inv.setBoots(ench(Material.DIAMOND_BOOTS, Enchantment.PROTECTION, 2, Enchantment.UNBREAKING, 3));
        inv.setItem(0, ench(Material.DIAMOND_SWORD, Enchantment.SHARPNESS, 2, Enchantment.UNBREAKING, 3));
        inv.setItem(1, pot(Material.POTION, PotionType.STRONG_SWIFTNESS));
        inv.setItem(8, new ItemStack(Material.COOKED_BEEF, 16));
        for (int i = 2; i < 36; i++) if (inv.getItem(i) == null) inv.setItem(i, pot(Material.SPLASH_POTION, PotionType.STRONG_HEALING));
    }

    @SuppressWarnings("unchecked")
    private void restore(Player p) {
        UUID u = p.getUniqueId();
        File f = saveFile(u);
        p.getInventory().clear();
        for (PotionEffect fx : p.getActivePotionEffects()) p.removePotionEffect(fx.getType());
        if (f.exists()) {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
            List<?> inv = y.getList("inv"), arm = y.getList("armor");
            if (inv != null) p.getInventory().setStorageContents(inv.toArray(new ItemStack[0]));
            if (arm != null) p.getInventory().setArmorContents(arm.toArray(new ItemStack[0]));
            p.getInventory().setItemInOffHand(y.getItemStack("off"));
            p.setHealth(Math.max(1, Math.min(y.getDouble("health", 20), p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue())));
            p.setFoodLevel(y.getInt("food", 20));
            if (!f.delete()) hcf.getLogger().warning("Couldn't delete " + f.getName());
        }
        p.setFireTicks(0);
        hcf.combat.remove(u);
    }

    private Location exit() {
        if (arena != null && arena[1] < 60) return balcony();
        if (arena == null) return hcf.hcfSpawn();
        Location s = hcf.hcfSpawn();
        double dx = s.getX() - arena[0], dz = s.getZ() - arena[2], len = Math.max(1, Math.sqrt(dx * dx + dz * dz));
        int x = (int) Math.floor(arena[0] + dx / len * (HALF + 3)), z = (int) Math.floor(arena[2] + dz / len * (HALF + 3));
        int y = hcf.standY(hcf.world(), x, z, arena[1] - 1);
        if (y == Integer.MIN_VALUE) return s;
        return new Location(hcf.world(), x + 0.5, y, z + 0.5, (float) Math.toDegrees(Math.atan2(-(arena[0] - x), arena[2] - z)), 0);
    }

    /** Ends the fight. winner null means a draw (time ran out or the server is stopping). */
    private void end(UUID winner) {
        UUID a = fa, b = fb;
        fa = fb = null;
        for (UUID u : new UUID[]{a, b}) {
            Player p = u == null ? null : Bukkit.getPlayer(u);
            if (p == null) continue;
            restore(p);
            allowTp.add(u);
            p.teleport(exit());
        }
        if (winner != null) {
            UUID loser = winner.equals(a) ? b : a;
            record.computeIfAbsent(winner, k -> new int[2])[0]++;
            if (loser != null) record.computeIfAbsent(loser, k -> new int[2])[1]++;
            Player w = Bukkit.getPlayer(winner);
            EvadeHCF.hcfCast(EvadeHCF.c("&c&lDuel &f" + name(winner) + " &7beat &f" + (loser == null ? "?" : name(loser))
                    + (w != null ? " &8(" + String.format("%.1f", w.getHealth() / 2) + "❤ left before healing)" : "") + "&7."));
            if (w != null) w.playSound(w.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.3f);
        }
    }

    void shutdown() {
        if (fa != null) end(null);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDuelHit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player v) || !inArena(v.getLocation())) return;
        Player at = EvadeHCF.attacker(e.getDamager());
        boolean ok = at != null && inFight(v) && inFight(at) && at != v && System.currentTimeMillis() >= fightFrom;
        e.setCancelled(!ok);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDuelDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p) || !inFight(p)) return;
        if (System.currentTimeMillis() < fightFrom) {
            e.setCancelled(true);
            return;
        }
        if (e.getFinalDamage() >= p.getHealth()) {
            e.setCancelled(true);
            end(p.getUniqueId().equals(fa) ? fb : fa);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDuelDrop(PlayerDropItemEvent e) {
        if (inFight(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDuelCommand(PlayerCommandPreprocessEvent e) {
        if (!inFight(e.getPlayer())) return;
        String m = e.getMessage().toLowerCase(Locale.ROOT);
        if (m.startsWith("/msg") || m.startsWith("/r ") || m.startsWith("/tell") || m.startsWith("/duel")) return;
        e.setCancelled(true);
        EvadeHCF.bad(e.getPlayer(), "No commands during a duel.");
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDuelQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        queue.remove(p.getUniqueId());
        runs.remove(p.getUniqueId());
        if (inFight(p)) {
            UUID other = p.getUniqueId().equals(fa) ? fb : fa;
            EvadeHCF.hcfCast(EvadeHCF.c("&c&lDuel &f" + p.getName() + " &7left mid-fight."));
            end(other);
        }
    }

    @EventHandler
    public void onDuelJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(hcf, () -> {
            if (!p.isOnline() || inFight(p)) return;
            if (saveFile(p.getUniqueId()).exists()) {
                restore(p);
                EvadeHCF.msg(p, "Your items from before your duel were given back.");
            }
            if (inArena(p.getLocation())) {
                allowTp.add(p.getUniqueId());
                p.teleport(exit());
            }
        }, 10L);
    }

    String duelText() {
        StringBuilder b = new StringBuilder("&c&l⚔ DUEL ARENA ⚔\n&8Same kit, nothing lost.\n");
        if (fa != null) b.append("\n&a● LIVE &f").append(name(fa)).append(" &7vs &f").append(name(fb)).append("\n");
        List<Map.Entry<UUID, int[]>> l = new ArrayList<>(record.entrySet());
        l.sort((x, y) -> y.getValue()[0] - x.getValue()[0]);
        for (int i = 0; i < 5; i++)
            b.append("\n").append(i < 3 ? "&6" : "&7").append(i + 1).append(". ")
                    .append(i < l.size() ? "&f" + name(l.get(i).getKey()) + " &a" + l.get(i).getValue()[0] + "W &c" + l.get(i).getValue()[1] + "L" : "&8---");
        b.append("\n\n&7Type &f/duel <player> &7or &f/duel queue&7,\n&7or right-click the Duelist.");
        return b.toString();
    }

    String parkourText() {
        StringBuilder b = new StringBuilder("&f&l⬆ PARKOUR TOWER ⬆\n&8Fastest climbs.\n");
        List<Map.Entry<UUID, Long>> l = new ArrayList<>(best.entrySet());
        l.sort(Map.Entry.comparingByValue());
        for (int i = 0; i < 5; i++)
            b.append("\n").append(i < 3 ? "&6" : "&7").append(i + 1).append(". ").append(i < l.size() ? "&f" + name(l.get(i).getKey()) + " &7" + secs(l.get(i).getValue()) : "&8---");
        b.append("\n\n&7Finish once a day: &b").append(hcf.getConfig().getInt("parkour.daily-shards", 15)).append(" shards.");
        b.append("\n&f/parkour cp&7: Back to your checkpoint.");
        return b.toString();
    }

    // ================================================================ bounties

    void bountyCommand(CommandSender s, String[] a) {
        if (a.length < 2) {
            EvadeHCF.msg(s, "&6&lBounties&7: Kill them and take the shards. Type &f/bounty <player> <shards>&7.");
            List<Map.Entry<UUID, Integer>> l = new ArrayList<>(bounty.entrySet());
            l.sort((x, y) -> y.getValue() - x.getValue());
            if (l.isEmpty()) s.sendMessage(EvadeHCF.c(" &7No bounties right now."));
            for (int i = 0; i < Math.min(10, l.size()); i++)
                s.sendMessage(EvadeHCF.c(" &6" + (i + 1) + ". &f" + name(l.get(i).getKey()) + " &b" + l.get(i).getValue() + " shards"));
            return;
        }
        if (!(s instanceof Player p)) return;
        OfflinePlayer t = Bukkit.getOfflinePlayerIfCached(a[0]);
        if (t == null || (!t.hasPlayedBefore() && !t.isOnline())) {
            EvadeHCF.bad(p, "Nobody called " + a[0] + " has played here.");
            return;
        }
        int n;
        try {
            n = Integer.parseInt(a[1]);
        } catch (NumberFormatException ex) {
            EvadeHCF.bad(p, "/bounty <player> <shards>");
            return;
        }
        int min = hcf.getConfig().getInt("bounty.min", 25);
        if (n < min || n > 100_000) {
            EvadeHCF.bad(p, "A bounty is " + min + " shards or more.");
            return;
        }
        if (t.getUniqueId().equals(p.getUniqueId())) {
            EvadeHCF.bad(p, "You can't put a bounty on yourself.");
            return;
        }
        Team mine = hcf.team(p);
        if (mine != null && mine == hcf.team(t.getUniqueId())) {
            EvadeHCF.bad(p, "They're on your team.");
            return;
        }
        int have = hcf.shop.get(p.getUniqueId());
        if (have < n) {
            EvadeHCF.bad(p, "You only have " + have + " shards.");
            return;
        }
        hcf.shop.shards.put(p.getUniqueId(), have - n);
        hcf.shop.spent(n);
        if (t.getName() != null) names.put(t.getUniqueId(), t.getName());
        int total = bounty.merge(t.getUniqueId(), n, Integer::sum);
        EvadeHCF.hcfCast(EvadeHCF.c("&6&lBounty &f" + p.getName() + " &7put &b" + n + " shards &7on &c" + name(t.getUniqueId()) + "&7. Total: &b" + total));
        hcf.save();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onBountyDeath(PlayerDeathEvent e) {
        Player v = e.getEntity(), k = v.getKiller();
        Integer n = bounty.get(v.getUniqueId());
        if (n == null || k == null || k == v || !hcf.inMap(v.getLocation())) return;
        if (hcf.recentMates(v.getUniqueId(), k.getUniqueId())) {
            EvadeHCF.bad(k, "No bounty: you and " + v.getName() + " were teammates in the last 24 hours.");
            return; // a teammate, or someone who just left the team, can't cash in
        }
        bounty.remove(v.getUniqueId());
        hcf.shop.add(k, n, "bounty on " + v.getName());
        EvadeHCF.hcfCast(EvadeHCF.c("&6&lBounty &c" + k.getName() + " &7claimed the &b" + n + " shard &7bounty on &f" + v.getName() + "&7!"));
    }

    String bountyText() {
        StringBuilder b = new StringBuilder("&6&l☠ BOUNTIES ☠\n&8Kill them and take the shards.\n");
        List<Map.Entry<UUID, Integer>> l = new ArrayList<>(bounty.entrySet());
        l.sort((x, y) -> y.getValue() - x.getValue());
        for (int i = 0; i < 5; i++)
            b.append("\n").append(i < 3 ? "&6" : "&7").append(i + 1).append(". ").append(i < l.size() ? "&f" + name(l.get(i).getKey()) + " &b" + l.get(i).getValue() : "&8---");
        b.append("\n\n&7Type &f/bounty <player> <shards>&7.");
        return b.toString();
    }
}
