package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;

import java.io.File;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * C13: while a team is raidable, every block an outsider breaks or places in its claim, and every container they open,
 * is written down (kept 48 hours, saved across restarts). The team reads it with /f raidlog; staff can put the
 * blocks back with /f raidlog undo <team> <minutes> when a raid came from a bug (items taken from chests can't be restored).
 */
final class RaidLog implements Listener {
    record Entry(long at, UUID who, String name, char act, String world, int x, int y, int z, String data) {
        String line() {
            return at + "|" + who + "|" + name + "|" + act + "|" + world + "|" + x + "|" + y + "|" + z + "|" + data;
        }

        static Entry parse(String s) {
            String[] p = s.split("\\|", 9);
            return new Entry(Long.parseLong(p[0]), UUID.fromString(p[1]), p[2], p[3].charAt(0), p[4], Integer.parseInt(p[5]), Integer.parseInt(p[6]), Integer.parseInt(p[7]), p[8]);
        }
    }

    private static final long KEEP = 48 * 3_600_000L;
    private static final int CAP = 20_000;
    private final EvadeHCF hcf;
    private final File file;
    private final Map<String, Deque<Entry>> log = new HashMap<>(); // team id -> entries, oldest first
    private boolean dirty;

    RaidLog(EvadeHCF hcf) {
        this.hcf = hcf;
        file = new File(hcf.getDataFolder(), "raidlog.yml");
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        long cut = System.currentTimeMillis() - KEEP;
        for (String id : y.getKeys(false))
            for (String s : y.getStringList(id))
                try {
                    Entry e = Entry.parse(s);
                    if (e.at() >= cut) log.computeIfAbsent(id, k -> new ArrayDeque<>()).addLast(e);
                } catch (RuntimeException ignored) {
                }
        Bukkit.getScheduler().runTaskTimer(hcf, () -> save(true), 6000L, 6000L);
    }

    void save() {
        save(true);
    }

    /** Builds the YAML on the main thread; writes it off-thread unless the server is stopping. */
    void save(boolean async) {
        if (!dirty) return;
        dirty = false;
        long cut = System.currentTimeMillis() - KEEP;
        YamlConfiguration y = new YamlConfiguration();
        for (var en : log.entrySet()) {
            Deque<Entry> d = en.getValue();
            while (!d.isEmpty() && d.peekFirst().at() < cut) d.pollFirst();
            if (!d.isEmpty()) y.set(en.getKey(), d.stream().map(Entry::line).toList());
        }
        log.values().removeIf(Deque::isEmpty);
        String text = y.saveToString();
        Runnable write = () -> {
            try {
                java.nio.file.Files.writeString(file.toPath(), text);
            } catch (Exception e) {
                hcf.getLogger().warning("raidlog.yml: " + e);
            }
        };
        if (async && hcf.isEnabled()) Bukkit.getScheduler().runTaskAsynchronously(hcf, write);
        else write.run();
    }

    /** The raidable team whose claim this is, when p is not one of them. */
    private Team target(Player p, Location l) {
        if (!hcf.inMap(l)) return null;
        Team t = hcf.claimAt(l);
        if (t == null || !t.raidable() || t.members.containsKey(p.getUniqueId())) return null;
        return t;
    }

    /** Entries for a team after a time, oldest first. */
    List<Entry> since(String teamId, long after) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : log.getOrDefault(teamId, new ArrayDeque<>())) if (e.at() > after) out.add(e);
        return out;
    }

    private static final UUID NOBODY = new UUID(0, 0);

    private void add(Team t, Player p, char act, Block b, String data) {
        add(t, p == null ? NOBODY : p.getUniqueId(), p == null ? "Explosion" : p.getName(), act, b, data);
    }

    private void add(Team t, UUID who, String name, char act, Block b, String data) {
        Deque<Entry> d = log.computeIfAbsent(t.id, k -> new ArrayDeque<>());
        d.addLast(new Entry(System.currentTimeMillis(), who, name, act, b.getWorld().getName(), b.getX(), b.getY(), b.getZ(), data));
        while (d.size() > CAP) d.pollFirst();
        dirty = true;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Team t = target(e.getPlayer(), e.getBlock().getLocation());
        if (t != null) broke(t, e.getPlayer(), e.getBlock());
    }

    /** Logs a broken block with its tile state, and the other half of doors, beds and tall plants. */
    private void broke(Team t, Player p, Block b) {
        add(t, p, 'B', b, snapshot(b));
        Block other = otherHalf(b);
        if (other != null && other.getType() == b.getType()) add(t, p, 'B', other, snapshot(other));
    }

    private static Block otherHalf(Block b) {
        var data = b.getBlockData();
        if (data instanceof org.bukkit.block.data.type.Bed bed)
            return b.getRelative(bed.getPart() == org.bukkit.block.data.type.Bed.Part.HEAD ? bed.getFacing().getOppositeFace() : bed.getFacing());
        if (data instanceof org.bukkit.block.data.Bisected bi && !(data instanceof org.bukkit.block.data.type.Stairs) && !(data instanceof org.bukkit.block.data.type.TrapDoor))
            return b.getRelative(bi.getHalf() == org.bukkit.block.data.Bisected.Half.TOP ? org.bukkit.block.BlockFace.DOWN : org.bukkit.block.BlockFace.UP);
        return null;
    }

    private static final String SEP = " ## ", LINE = " ~ ";

    /** BlockData, plus a spawner's mob or a sign's front lines. */
    private static String snapshot(Block b) {
        String s = b.getBlockData().getAsString();
        var st = b.getState();
        if (st instanceof org.bukkit.block.CreatureSpawner cs && cs.getSpawnedType() != null) s += SEP + "S" + cs.getSpawnedType().name();
        else if (st instanceof org.bukkit.block.Sign sign) {
            var plain = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText();
            StringBuilder sb = new StringBuilder(SEP + "G");
            for (var c : sign.getSide(org.bukkit.block.sign.Side.FRONT).lines()) sb.append(plain.serialize(c).replace("|", "/").replace("#", "").replace("~", "-")).append(LINE);
            s += sb;
        }
        return s.replace("|", "/").replace("\n", " ");
    }

    private static void restore(Block b, String snap) {
        String[] parts = snap.split(java.util.regex.Pattern.quote(SEP), 2);
        b.setBlockData(Bukkit.createBlockData(parts[0]), false);
        if (parts.length < 2 || parts[1].isEmpty()) return;
        var st = b.getState();
        if (parts[1].charAt(0) == 'S' && st instanceof org.bukkit.block.CreatureSpawner cs) {
            try {
                cs.setSpawnedType(org.bukkit.entity.EntityType.valueOf(parts[1].substring(1)));
                cs.update(true, false);
            } catch (IllegalArgumentException ignored) {
            }
        } else if (parts[1].charAt(0) == 'G' && st instanceof org.bukkit.block.Sign sign) {
            String[] lines = parts[1].substring(1).split(java.util.regex.Pattern.quote(LINE), -1);
            var side = sign.getSide(org.bukkit.block.sign.Side.FRONT);
            for (int i = 0; i < 4 && i < lines.length; i++) side.line(i, net.kyori.adventure.text.Component.text(lines[i]));
            sign.update(true, false);
        }
    }

    // explosions in a raidable claim, credited to whoever lit the TNT when that's known
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onExplode(org.bukkit.event.entity.EntityExplodeEvent e) {
        Player src = null;
        if (e.getEntity() instanceof org.bukkit.entity.TNTPrimed tnt && tnt.getSource() instanceof Player sp) src = sp;
        exploded(e.blockList(), src);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplode(org.bukkit.event.block.BlockExplodeEvent e) {
        exploded(e.blockList(), null);
    }

    private void exploded(List<Block> blocks, Player src) {
        for (Block b : blocks) {
            if (!hcf.inMap(b.getLocation())) continue;
            Team t = hcf.claimAt(b.getLocation());
            if (t == null || !t.raidable() || (src != null && t.members.containsKey(src.getUniqueId()))) continue;
            add(t, src, 'B', b, snapshot(b));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        Team t = target(e.getPlayer(), e.getBlock().getLocation());
        if (t != null) add(t, e.getPlayer(), 'P', e.getBlock(), e.getBlockPlaced().getType().name() + ";" + e.getBlockReplacedState().getBlockData().getAsString());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent e) {
        if (!(e.getPlayer() instanceof Player p)) return;
        var holder = e.getInventory().getHolder();
        Block b;
        if (holder instanceof org.bukkit.block.DoubleChest dc && dc.getLeftSide() instanceof Container left) b = left.getBlock();
        else if (holder instanceof Container c) b = c.getBlock();
        else return;
        Team t = target(p, b.getLocation());
        if (t != null) add(t, p, 'O', b, b.getType().name());
    }

    // ---------------------------------------------------------------- /f raidlog

    void command(CommandSender p, String[] a) {
        if (a.length >= 2 && a[1].equalsIgnoreCase("undo")) {
            undo(p, a);
            return;
        }
        Team t = p instanceof Player pl ? hcf.team(pl) : null;
        if (EvadeHCF.staff(p) && a.length >= 2) t = hcf.byName(a[1]);
        else if (!(p instanceof Player) && a.length < 2) {
            EvadeHCF.bad(p, "Use &ff raidlog <team>");
            return;
        }
        if (t == null) {
            EvadeHCF.bad(p, a.length >= 2 ? "No faction called " + a[1] + "." : "You're not in a team.");
            return;
        }
        Deque<Entry> d = log.getOrDefault(t.id, new ArrayDeque<>());
        if (d.isEmpty()) {
            EvadeHCF.msg(p, "Nothing in the raid log for &f" + t.name + "&7 (last 48 hours). It records while the team is raidable.");
            return;
        }
        Map<String, int[]> by = new LinkedHashMap<>();
        for (Entry e : d) {
            int[] c = by.computeIfAbsent(e.name(), k -> new int[3]);
            c[e.act() == 'B' ? 0 : e.act() == 'P' ? 1 : 2]++;
        }
        p.sendMessage(EvadeHCF.c("&8&m        &r &c&lRAID LOG &f" + t.name + " &8(last 48 h) &8&m        "));
        by.forEach((n, c) -> p.sendMessage(EvadeHCF.c(" &f" + n + " &8» &c" + c[0] + " &7broken, &e" + c[1] + " &7placed, &6" + c[2] + " &7containers opened")));
        DateTimeFormatter f = DateTimeFormatter.ofPattern("MMM d HH:mm").withZone(hcf.extras == null ? ZoneId.of("America/New_York") : hcf.extras.zone);
        List<Entry> all = new ArrayList<>(d);
        p.sendMessage(EvadeHCF.c(" &7Latest:"));
        for (int i = all.size() - 1, n = 0; i >= 0 && n < 10; i--, n++) {
            Entry e = all.get(i);
            String what = switch (e.act()) {
                case 'B' -> "&cbroke &f" + pretty(e.data().split("\\[| ## ")[0]);
                case 'P' -> "&eplaced &f" + pretty(e.data().split(";")[0]);
                default -> "&6opened &f" + pretty(e.data());
            };
            p.sendMessage(EvadeHCF.c("  &8" + f.format(Instant.ofEpochMilli(e.at())) + " &f" + e.name() + " " + what + " &8at " + e.x() + " " + e.y() + " " + e.z()));
        }
    }

    private static String pretty(String id) {
        String s = id.replace("minecraft:", "").toLowerCase(Locale.ROOT).replace('_', ' ');
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** Staff: /f raidlog undo <team> <minutes> puts broken blocks back and removes placed ones, newest first. */
    private void undo(CommandSender p, String[] a) {
        if (!EvadeHCF.staff(p)) {
            EvadeHCF.bad(p, "Staff only.");
            return;
        }
        if (a.length < 4) {
            EvadeHCF.bad(p, "Use &f/f raidlog undo <team> <minutes>&c (blocks only; items taken from chests can't come back)");
            return;
        }
        Team t = hcf.byName(a[2]);
        int mins;
        try {
            mins = Math.max(1, Math.min(2880, Integer.parseInt(a[3])));
        } catch (NumberFormatException e) {
            EvadeHCF.bad(p, "Minutes must be a number.");
            return;
        }
        if (t == null) {
            EvadeHCF.bad(p, "No faction called " + a[2] + ".");
            return;
        }
        long cut = System.currentTimeMillis() - mins * 60_000L;
        List<Entry> d = new ArrayList<>(log.getOrDefault(t.id, new ArrayDeque<>()));
        int put = 0, removed = 0, skipped = 0;
        for (int i = d.size() - 1; i >= 0; i--) {
            Entry e = d.get(i);
            if (e.at() < cut) break;
            World w = Bukkit.getWorld(e.world());
            if (w == null || e.act() == 'O') continue;
            Block b = w.getBlockAt(e.x(), e.y(), e.z());
            try {
                if (e.act() == 'B') {
                    if (b.getType().isAir() || b.isLiquid()) {
                        restore(b, e.data());
                        put++;
                    } else skipped++;
                } else {
                    String[] parts = e.data().split(";", 2);
                    if (b.getType().name().equals(parts[0])) {
                        Block other = otherHalf(b); // a placed door or bed goes as a whole
                        if (other != null && other.getType() == b.getType()) other.setType(Material.AIR, false);
                        b.setBlockData(parts.length > 1 ? Bukkit.createBlockData(parts[1]) : Material.AIR.createBlockData(), false);
                        removed++;
                    } else skipped++;
                }
            } catch (IllegalArgumentException ex) {
                skipped++;
            }
        }
        hcf.getLogger().info("Raid undo by " + p.getName() + " on " + t.name + " (" + mins + " min): " + put + " restored, " + removed + " removed, " + skipped + " skipped");
        EvadeHCF.msg(p, "Undid the last &f" + mins + " min&7 of raiding on &f" + t.name + "&7: &a" + put + " &7blocks back, &e" + removed + " &7placed blocks removed, &8" + skipped + " skipped (changed since)&7.");
    }
}
