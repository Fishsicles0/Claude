package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * John: "separate outposts in the nether too but far out and away from each other that give small strength, speed and
 * fire res 1 for 10 minutes", "they only take 1 minute to capture", "you can't stack them either".
 * <ul>
 * <li>Three outposts, each in the middle of its own Nether road (Strength east, Speed west, Fire Resistance north,
 *     nether-outposts.distance blocks out, default 600): a 9x9 coloured pad with a beacon-style light column.</li>
 * <li>Stand on the pad for nether-outposts.capture-seconds (60) with nobody from another team on it. Leaving or an
 *     enemy stepping on pauses it (progress drains slowly).</li>
 * <li>The capturing team (or a solo player) gets the effect at level I for nether-outposts.minutes (10), topped up for
 *     every member who's online. Then the outpost goes neutral again.</li>
 * <li>No stacking: a team can hold one Nether outpost at a time and the effect is always level I.</li>
 * <li>/hcf netheroutposts build|undo|status.</li>
 * </ul>
 */
final class NetherOutposts {
    private final EvadeHCF hcf;
    final WorldBuilds.Log log;
    private final File file;

    static final class Post {
        final String id, name, dir;
        final PotionEffectType fx;
        final Material tile;
        final Particle.DustOptions dust;
        Location at;
        String owner;      // team id, or "p:<uuid>" for a solo player
        String ownerName;
        long until;        // effect end, epoch millis
        String capper;     // who is capturing now
        int progress;      // seconds

        Post(String id, String name, String dir, PotionEffectType fx, Material tile, org.bukkit.Color c) {
            this.id = id;
            this.name = name;
            this.dir = dir;
            this.fx = fx;
            this.tile = tile;
            this.dust = new Particle.DustOptions(c, 1.6f);
        }
    }

    final List<Post> posts = List.of(
            new Post("strength", "&4&lStrength Outpost", "east", PotionEffectType.STRENGTH, Material.RED_CONCRETE, org.bukkit.Color.fromRGB(200, 30, 30)),
            new Post("speed", "&b&lSpeed Outpost", "west", PotionEffectType.SPEED, Material.LIGHT_BLUE_CONCRETE, org.bukkit.Color.fromRGB(80, 200, 255)),
            new Post("fireres", "&6&lFire Res Outpost", "north", PotionEffectType.FIRE_RESISTANCE, Material.ORANGE_CONCRETE, org.bukkit.Color.fromRGB(255, 140, 30)));

    NetherOutposts(EvadeHCF hcf) {
        this.hcf = hcf;
        log = hcf.builds.new Log(new File(hcf.getDataFolder(), "netheroutposts.yml"));
        file = new File(hcf.getDataFolder(), "netheroutposts-state.yml");
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        for (Post p : posts) {
            String id = p.id;
            List<Integer> c = y.getIntegerList(id + ".at");
            if (c.size() == 3) p.at = new Location(null, c.get(0) + 0.5, c.get(1), c.get(2) + 0.5);
            p.owner = y.getString(id + ".owner");
            p.ownerName = y.getString(id + ".owner-name");
            p.until = y.getLong(id + ".until");
        }
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 400L, 20L);
    }

    private World nether() {
        return Bukkit.getWorld(hcf.worldName + "_nether");
    }

    private int capSecs() {
        return Math.max(5, hcf.getConfig().getInt("nether-outposts.capture-seconds", 60));
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Post p : posts) {
            if (p.at != null) y.set(p.id + ".at", List.of(p.at.getBlockX(), p.at.getBlockY(), p.at.getBlockZ()));
            y.set(p.id + ".owner", p.owner);
            y.set(p.id + ".owner-name", p.ownerName);
            y.set(p.id + ".until", p.until);
        }
        try {
            y.save(file);
        } catch (Exception ex) {
            hcf.getLogger().warning("netheroutposts-state.yml: " + ex);
        }
    }

    private String side(Player p) {
        Team t = hcf.team(p);
        return t != null ? t.id : "p:" + p.getUniqueId();
    }

    private String sideName(Player p) {
        Team t = hcf.team(p);
        return t != null ? t.name : p.getName();
    }

    /** Is anyone on this side (team or solo player) holding a Nether outpost right now? */
    private Post holding(String side) {
        long now = System.currentTimeMillis();
        for (Post p : posts) if (side.equals(p.owner) && p.until > now) return p;
        return null;
    }

    private boolean members(String side, Player pl) {
        return side.equals(side(pl));
    }

    private boolean onPad(Player pl, Location c) {
        Location l = pl.getLocation();
        return l.getWorld() == c.getWorld() && Math.abs(l.getX() - c.getX()) <= 4.5 && Math.abs(l.getZ() - c.getZ()) <= 4.5
                && l.getY() >= c.getY() - 1 && l.getY() <= c.getY() + 4;
    }

    private void tick() {
        World w = nether();
        if (w == null) return;
        long now = System.currentTimeMillis();
        int cap = capSecs();
        boolean dirty = false;
        for (Post p : posts) {
            if (p.at == null) continue;
            Location c = p.at.clone();
            c.setWorld(w);
            if (!w.isChunkLoaded(c.getBlockX() >> 4, c.getBlockZ() >> 4)) continue;
            // a held outpost runs out and goes neutral
            if (p.owner != null && p.until <= now) {
                EvadeHCF.hcfCast(EvadeHCF.c("&4&lNETHER &8» " + p.name + " &7is neutral again. &8(" + EvadeHCF.strip(p.ownerName == null ? "?" : p.ownerName) + "'s effect ran out)"));
                p.owner = null;
                p.ownerName = null;
                dirty = true;
            }
            // top up the holder's effect for every member online, whatever world they're in
            if (p.owner != null) {
                int left = (int) Math.max(20, (p.until - now) / 50);
                for (Player pl : Bukkit.getOnlinePlayers())
                    if (members(p.owner, pl)) {
                        PotionEffect cur = pl.getPotionEffect(p.fx);
                        if (cur == null || cur.getAmplifier() == 0 && cur.getDuration() < left - 40)
                            pl.addPotionEffect(new PotionEffect(p.fx, left, 0, true, true, true));
                    }
            }
            // who is on the pad
            List<Player> on = new ArrayList<>();
            for (Player pl : w.getPlayers())
                if (onPad(pl, c) && !pl.isDead() && pl.getGameMode() != org.bukkit.GameMode.SPECTATOR && pl.getGameMode() != org.bukkit.GameMode.CREATIVE)
                    on.add(pl);
            Set<String> sides = new HashSet<>();
            for (Player pl : on) sides.add(side(pl));
            if (p.owner != null) {
                // held: nobody can take it until it runs out
                if (!on.isEmpty() && now % 5000 < 1000)
                    for (Player pl : on) pl.sendActionBar(EvadeHCF.c(p.name + " &8» &7Held by &f" + EvadeHCF.strip(p.ownerName) + " &7for &f" + EvadeHCF.time((p.until - now) / 1000)));
                continue;
            }
            if (sides.size() == 1) {
                String sd = sides.iterator().next();
                Post other = holding(sd);
                if (other != null) {
                    for (Player pl : on) pl.sendActionBar(EvadeHCF.c(p.name + " &8» &cYour team already holds the " + EvadeHCF.strip(other.name) + "&c. Outposts don't stack."));
                    continue;
                }
                if (!sd.equals(p.capper)) {
                    p.capper = sd;
                    p.progress = 0;
                }
                p.progress++;
                for (Player pl : on) pl.sendActionBar(EvadeHCF.c(p.name + " &8» &7Capturing &f" + p.progress + "/" + cap + "s"));
                if (p.progress >= cap) {
                    Player first = on.get(0);
                    p.owner = sd;
                    p.ownerName = sideName(first);
                    p.until = now + Math.max(1, hcf.getConfig().getInt("nether-outposts.minutes", 10)) * 60_000L;
                    p.capper = null;
                    p.progress = 0;
                    dirty = true;
                    EvadeHCF.hcfCast(EvadeHCF.c("&4&lNETHER &8» &f" + EvadeHCF.strip(p.ownerName) + " &7captured the " + p.name + "&7: " + effectName(p) + " I for "
                            + hcf.getConfig().getInt("nether-outposts.minutes", 10) + " minutes."));
                    w.playSound(c, Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
                }
            } else if (sides.size() > 1) {
                for (Player pl : on) pl.sendActionBar(EvadeHCF.c(p.name + " &8» &cContested!"));
            } else if (p.progress > 0) {
                p.progress = Math.max(0, p.progress - 2); // nobody on it: progress drains
                if (p.progress == 0) p.capper = null;
            }
            // the light column, coloured by the outpost
            if (now % 2000 < 1000)
                for (double h = 0.5; h < 12; h += 1.5) w.spawnParticle(Particle.DUST, c.clone().add(0, h, 0), 2, 0.2, 0.2, 0.2, 0, p.dust);
        }
        if (dirty) save();
    }

    static String effectName(Post p) {
        return p.fx == PotionEffectType.STRENGTH ? "Strength" : p.fx == PotionEffectType.SPEED ? "Speed" : "Fire Resistance";
    }

    // ---------------------------------------------------------------- building

    void command(CommandSender s, String[] a) {
        String sub = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "status";
        switch (sub) {
            case "build" -> build(s);
            case "undo" -> {
                int n = log.undo();
                for (Post p : posts) {
                    p.at = null;
                    p.owner = null;
                }
                save();
                say(s, "Nether outposts removed: " + n + " blocks put back.");
            }
            case "reset" -> {
                for (Post p : posts) {
                    p.owner = null;
                    p.until = 0;
                    p.progress = 0;
                    p.capper = null;
                }
                save();
                say(s, "Nether outposts are all neutral.");
            }
            default -> {
                StringBuilder sb = new StringBuilder("Nether outposts:");
                long now = System.currentTimeMillis();
                for (Post p : posts)
                    sb.append("\n &8- ").append(p.name).append(" &7").append(p.at == null ? "not built" : p.at.getBlockX() + ", " + p.at.getBlockY() + ", " + p.at.getBlockZ())
                            .append(p.owner != null && p.until > now ? " &8| &fheld by " + EvadeHCF.strip(p.ownerName) + " &7(" + EvadeHCF.time((p.until - now) / 1000) + " left)" : " &8| &7neutral");
                EvadeHCF.msg(s, sb + "\n&8(/hcf netheroutposts build | undo | reset)");
            }
        }
    }

    private void say(CommandSender s, String m) {
        hcf.getLogger().info(EvadeHCF.strip(m));
        if (s != null) EvadeHCF.msg(s, m);
    }

    private static int floor(World w, int x, int z) {
        boolean air = false;
        for (int y = 100; y > 32; y--) {
            Material m = w.getBlockAt(x, y, z).getType();
            if (m.isAir()) air = true;
            else if (air) return m.isSolid() ? y : Integer.MIN_VALUE;
        }
        return Integer.MIN_VALUE;
    }

    private void build(CommandSender s) {
        if (!log.before.isEmpty()) {
            EvadeHCF.bad(s, "The Nether outposts are already in. /hcf netheroutposts undo first.");
            return;
        }
        World w = nether();
        if (w == null) {
            EvadeHCF.bad(s, "No Nether world is loaded.");
            return;
        }
        int dist = hcf.getConfig().getInt("nether-outposts.distance", 600);
        StringBuilder at = new StringBuilder();
        for (Post p : posts) {
            String dir = hcf.getConfig().getString("nether-outposts.roads." + p.id, p.dir).toLowerCase(Locale.ROOT);
            int cx = 0, cz = 0;
            switch (dir) {
                case "north" -> cz = -dist;
                case "south" -> cz = dist;
                case "east" -> cx = dist;
                case "west" -> cx = -dist;
                default -> {
                    say(s, "nether-outposts.roads." + p.id + ": '" + dir + "' is not north, south, east or west.");
                    continue;
                }
            }
            int y = floor(w, cx, cz);
            if (y == Integer.MIN_VALUE || Math.abs(y - 60) > 15) y = 60;
            for (int dx = -4; dx <= 4; dx++)
                for (int dz = -4; dz <= 4; dz++) {
                    Block b = w.getBlockAt(cx + dx, y, cz + dz);
                    boolean rim = Math.abs(dx) == 4 || Math.abs(dz) == 4;
                    log.put(b.getRelative(0, -1, 0), Material.NETHER_BRICKS);
                    log.put(b, rim ? Material.POLISHED_BLACKSTONE_BRICKS : dx == 0 && dz == 0 ? Material.SHROOMLIGHT : p.tile);
                    for (int h = 1; h <= 5; h++) log.put(b.getRelative(0, h, 0), Material.AIR);
                    if (rim && Math.abs(dx) == 4 && Math.abs(dz) == 4) { // corner posts
                        log.put(b.getRelative(0, 1, 0), Material.POLISHED_BLACKSTONE_WALL);
                        log.put(b.getRelative(0, 2, 0), Material.POLISHED_BLACKSTONE_WALL);
                        log.put(b.getRelative(0, 3, 0), Material.SHROOMLIGHT);
                    }
                }
            p.at = new Location(w, cx + 0.5, y + 1, cz + 0.5);
            p.owner = null;
            at.append(" ").append(EvadeHCF.strip(p.name)).append(" (").append(dir).append(") ").append(cx).append(",").append(y + 1).append(",").append(cz).append(";");
        }
        log.save();
        save();
        say(s, "Nether outposts in:" + at + " (" + log.before.size() + " blocks logged; /hcf netheroutposts undo).");
    }
}
