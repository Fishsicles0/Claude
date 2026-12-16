package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.*;

/**
 * Makes spawn look like the big servers: a floating title over the spawn point, four live boards (F-Top, top killers,
 * events and tips), statues of the top three factions' leaders on podiums, and some particles.
 */
final class SpawnShow {
    static final String BOARD = "hcf_board_", STATUE = "hcf_statue";
    private final EvadeHCF hcf;
    private int tick;

    SpawnShow(EvadeHCF hcf) {
        this.hcf = hcf;
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 100L, 20L);
    }

    void place(World w, Location c, Set<Long> used, SpawnExtras sx) {
        // floating title above the spawn point
        board(w, c.clone().add(0, 6.2, 0), "title", 2.2f);
        String[][] boards = {{"ftop", "fame"}, {"kills", "fame"}, {"events", "events"}, {"tips", "events"}};
        for (String[] b : boards) {
            Location at = b[1].equals("events") && hcf.districts.eventSpot(b[0].equals("events") ? 1 : 2) != null
                    ? hcf.districts.eventSpot(b[0].equals("events") ? 1 : 2).clone() : hcf.districts.slot(b[1], 8.0, used);
            if (at == null) {
                hcf.getLogger().warning("No room for the " + b[0] + " board.");
                continue;
            }
            board(w, at.add(0, 2.6, 0), b[0], 1.15f);
        }
        // podium spots for the top three, north of spawn behind the Guide
        for (int i = 0; i < 3; i++) {
            Location at = hcf.districts.slot("fame", 5.0, used);
            if (at == null) continue;
            int rank = i;
            w.spawn(at.clone(), Marker.class, m -> {
                m.addScoreboardTag(Guide.TAG);
                m.addScoreboardTag(STATUE + "_spot_" + rank);
                m.setPersistent(true);
            });
        }
        refresh();
    }

    void boardAt(World w, Location at, String id) {
        if (at == null) {
            hcf.getLogger().warning("No room for the " + id + " board.");
            return;
        }
        board(w, at.clone().add(0, 2.6, 0), id, 1.1f);
    }

    private void board(World w, Location at, String id, float scale) {
        w.spawn(at, TextDisplay.class, t -> {
            t.addScoreboardTag(Guide.TAG);
            t.addScoreboardTag(BOARD + id);
            t.setBillboard(Display.Billboard.VERTICAL);
            t.setAlignment(TextDisplay.TextAlignment.CENTER);
            t.setShadowed(true);
            t.setBackgroundColor(Color.fromARGB(150, 12, 0, 0));
            t.setViewRange(0.6f);
            t.setLineWidth(260);
            t.setPersistent(true);
            t.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(scale, scale, scale), new AxisAngle4f()));
            t.text(EvadeHCF.c(text(id)));
        });
    }

    private String text(String id) {
        StringBuilder b = new StringBuilder();
        switch (id) {
            case "title" -> b.append("&4&l✦ &c&lEVADE NETWORK &4&l✦\n&f&lHARDCORE FACTIONS\n&7play.evadenetwork.com");
            case "ftop" -> {
                b.append("&c&l⚔ FACTION TOP ⚔\n&8Points come from kills and events.\n");
                List<Team> l = new ArrayList<>(hcf.teams.values());
                l.sort((x, y) -> hcf.extras.points(y) - hcf.extras.points(x));
                for (int i = 0; i < 10; i++)
                    b.append("\n").append(i < 3 ? "&6" : "&7").append(i + 1).append(". ")
                            .append(i < l.size() ? "&f" + l.get(i).name + " &8- &c" + hcf.extras.points(l.get(i)) : "&8---");
                // 1.61.0: KOTH caps top 3 under the points
                List<Team> k = new ArrayList<>(hcf.teams.values());
                k.removeIf(t -> hcf.extras.kothWins.getOrDefault(t.id, 0) <= 0);
                k.sort((x, y) -> hcf.extras.kothWins.getOrDefault(y.id, 0) - hcf.extras.kothWins.getOrDefault(x.id, 0));
                b.append("\n\n&9&lKOTH CAPS");
                for (int i = 0; i < 3; i++)
                    b.append("\n&7").append(i + 1).append(". ").append(i < k.size() ? "&f" + k.get(i).name + " &8- &9" + hcf.extras.kothWins.get(k.get(i).id) : "&8---");
            }
            case "kills" -> {
                b.append("&c&l☠ TOP KILLERS ☠\n&8This map only.\n");
                List<Object[]> l = hcf.progress.topKillers(10);
                for (int i = 0; i < 10; i++)
                    b.append("\n").append(i < 3 ? "&6" : "&7").append(i + 1).append(". ")
                            .append(i < l.size() ? "&f" + l.get(i)[1] + " &8- &c" + l.get(i)[2] : "&8---");
            }
            case "events" -> {
                b.append("&6&l⏰ EVENTS ⏰\n&8All times are Eastern.\n");
                if (hcf.koth.running()) b.append("\n&a● LIVE &9KOTH &f").append(strip(hcf.koth.hud()));
                if (hcf.conquest.running()) b.append("\n&a● LIVE &6Conquest");
                if (hcf.community.citadelRunning()) b.append("\n&a● LIVE &4Citadel");
                String ev = hcf.eventsPlus.hud();
                if (ev != null) b.append("\n&a● LIVE ").append(ev);
                List<String> kt = hcf.getConfig().getStringList("koth.schedule");
                b.append("\n&9KOTH&7: ").append(kt.isEmpty() ? "Started by staff." : "Daily at " + joinAnd(kt) + ".");
                b.append("\n&6Conquest&7: ").append(strip(hcf.conquest.next())).append("&7.");
                b.append("\n&4Citadel&7: ").append(strip(hcf.community.citadelNext())).append("&7.");
                b.append("\n&bStairway to Heaven&7: ").append(strip(hcf.eventsPlus.stairNext())).append("&7.");
                b.append("\n&5Destroy the Core&7: ").append(strip(hcf.eventsPlus.dtcNext())).append("&7.");
                b.append("\n&cCare packages&7: Every ").append(hcf.getConfig().getInt("care-package.every-minutes", 45)).append(" minutes.");
                b.append("\n\n&7Type &f/schedule &7for more.");
            }
            case "duels" -> b.append(hcf.districts.duelText());
            case "parkour" -> b.append(hcf.districts.parkourText());
            case "bounties" -> b.append(hcf.districts.bountyText());
            default -> b.append("&e&l✎ GETTING STARTED ✎\n")
                    .append("\n&f/f create <name>&7: Make a team.")
                    .append("\n&f/class&7: Pick a class and get a free kit.")
                    .append("\n&f/missions&7: Daily shard missions.")
                    .append("\n&f/daily&7: A free crate key.")
                    .append("\n&f/schedule&7: Event times.")
                    .append("\n&f/help&7: Everything else.")
                    .append("\n\n&7Teams of &f").append(hcf.roster).append("&7. Protection 2, Sharpness 2.")
                    .append("\n&7Deathban: &f").append(hcf.banRule()).append("&7. New teams get 12 hours of grace.")
                    .append("\n\n&c&lNo store, ever. &7Everything is earned.");
        }
        return b.toString();
    }

    private static String joinAnd(List<String> l) {
        if (l.size() <= 1) return String.join("", l);
        return String.join(", ", l.subList(0, l.size() - 1)) + " and " + l.get(l.size() - 1);
    }

    private static String strip(String s) {
        return s == null ? "" : s.replaceAll("&8\\(", "&7(");
    }

    private void tick() {
        tick++;
        World w = hcf.world();
        if (w == null) return;
        Location c = hcf.hcfSpawn();
        if (!w.isChunkLoaded(c.getBlockX() >> 4, c.getBlockZ() >> 4)) return;
        boolean anyone = false;
        for (Player p : w.getPlayers()) if (p.getLocation().distanceSquared(c) < (hcf.spawnRadius + 40) * (hcf.spawnRadius + 40)) anyone = true;
        if (!anyone) return;
        if (tick % 10 == 0) refresh();
        // a slow red ring under the title
        for (int i = 0; i < 16; i++) {
            double a = (tick * 0.2) + i * Math.PI * 2 / 16;
            w.spawnParticle(Particle.DUST, c.clone().add(Math.cos(a) * 2.2, 5.2, Math.sin(a) * 2.2), 1, 0, 0, 0, 0,
                    new Particle.DustOptions(i % 2 == 0 ? Color.fromRGB(200, 20, 20) : Color.fromRGB(20, 20, 20), 1.4f));
        }
    }

    /** Rewrites every board and puts the current top three leaders on the podiums. */
    void refresh() {
        World w = hcf.world();
        if (w == null) return;
        Location c = hcf.hcfSpawn();
        List<Team> top = new ArrayList<>(hcf.teams.values());
        top.sort((x, y) -> hcf.extras.points(y) - hcf.extras.points(x));
        int r = hcf.spawnRadius + 8;
        for (Entity e : w.getNearbyEntities(c, r, 60, r)) {
            for (String tag : e.getScoreboardTags()) {
                if (tag.startsWith(BOARD) && e instanceof TextDisplay t) t.text(EvadeHCF.c(text(tag.substring(BOARD.length()))));
                if (tag.startsWith(STATUE + "_spot_") && e instanceof Marker m) statue(w, m, Integer.parseInt(tag.substring((STATUE + "_spot_").length())), top);
            }
        }
    }

    private final Map<Integer, String> showing = new HashMap<>();

    private void statue(World w, Marker spot, int rank, List<Team> top) {
        Team t = rank < top.size() ? top.get(rank) : null;
        String who = t == null ? "" : t.id + ":" + hcf.extras.points(t);
        if (who.equals(showing.get(rank)) && !w.getNearbyEntities(spot.getLocation(), 1, 3, 1, e -> e.getScoreboardTags().contains(STATUE)).isEmpty()) return;
        showing.put(rank, who);
        for (Entity e : w.getNearbyEntities(spot.getLocation(), 1, 4, 1)) if (e.getScoreboardTags().contains(STATUE)) e.remove();
        Location at = spot.getLocation();
        Material podium = rank == 0 ? Material.GOLD_BLOCK : rank == 1 ? Material.IRON_BLOCK : Material.COPPER_BLOCK;
        float h = rank == 0 ? 1.2f : rank == 1 ? 0.9f : 0.7f;
        w.spawn(at.clone().add(0, h / 2, 0), ItemDisplay.class, d -> {
            d.addScoreboardTag(Guide.TAG);
            d.addScoreboardTag(STATUE);
            d.setItemStack(new ItemStack(podium));
            d.setPersistent(true);
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(1.4f, h, 1.4f), new AxisAngle4f()));
        });
        String leader = "Steve";
        if (t != null) {
            OfflinePlayer op = Bukkit.getOfflinePlayer(t.leader);
            if (op.getName() != null) leader = op.getName();
        }
        String name = leader;
        Location stand = at.clone().add(0, h, 0);
        try {
            w.spawn(stand, Mannequin.class, m -> {
                m.addScoreboardTag(Guide.TAG);
                m.addScoreboardTag(STATUE);
                m.setPersistent(true);
                m.setInvulnerable(true);
                m.setGravity(false);
                m.setImmovable(true);
                m.setSilent(true);
                m.setCollidable(false);
                m.setProfile(io.papermc.paper.datacomponent.item.ResolvableProfile.resolvableProfile().name(name).build());
                m.setDescription(net.kyori.adventure.text.Component.empty());
                EntityEquipment eq = m.getEquipment();
                if (rank == 0) eq.setHelmet(new ItemStack(Material.GOLDEN_HELMET));
                eq.setItemInMainHand(new ItemStack(rank == 0 ? Material.DIAMOND_SWORD : Material.IRON_SWORD));
                for (EquipmentSlot s : EquipmentSlot.values()) {
                    try {
                        eq.setDropChance(s, 0f);
                    } catch (Throwable ignored) {
                    }
                }
            });
        } catch (Throwable ex) {
            hcf.getLogger().warning("Couldn't place a statue: " + ex);
        }
        String label = t == null ? "&7#" + (rank + 1) + "\n&8Your faction here" : (rank == 0 ? "&6&l#1 " : rank == 1 ? "&f&l#2 " : "&c&l#3 ") + "&f" + t.name
                + "\n&7" + hcf.extras.points(t) + " points &8• &7led by &f" + name;
        w.spawn(stand.clone().add(0, 2.3, 0), TextDisplay.class, d -> {
            d.addScoreboardTag(Guide.TAG);
            d.addScoreboardTag(STATUE);
            d.text(EvadeHCF.c(label));
            d.setBillboard(Display.Billboard.VERTICAL);
            d.setAlignment(TextDisplay.TextAlignment.CENTER);
            d.setShadowed(true);
            d.setBackgroundColor(Color.fromARGB(110, 10, 0, 0));
            d.setViewRange(0.4f);
            d.setPersistent(true);
        });
    }
}
