package com.evaderaid.hcf;

import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.*;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The two custom walk-in portal gates on the HCF plaza (replace the monument at 43,-46 and the vanilla portal in the
 * wooden building). Blocks come from the hcf-spawn-portals patch; this class adds what blocks can't:
 *  - a glowing, see-through "membrane" in each opening (BlockDisplays: no collision, so you walk straight in)
 *  - swirling particles, a hum when you're close
 *  - a board in front of each gate saying which is which
 *  - walk in = teleport (Nether: config spawn-portals.nether, End: spawn-portals.end-world arrival platform)
 * Everything is tagged Guide.TAG so /hcf npcs clears and rebuilds it. Register as a listener; call place(w) from
 * SpawnDistricts.place() (where MonumentCrown.place was) and tick() every 2 ticks.
 */
final class SpawnPortals implements Listener {
    static final String TAG = "hcf_portalgate";
    private static final MiniMessage MM = MiniMessage.miniMessage();
    // opening: x cx-2..cx+2, y 90..94 full width, y95 cx-1..cx+1, y96 cx (arched); frame z -50..-48; front faces south (+z)
    static final int NETHER_X = 41, END_X = 53, FLOOR = 90, PLANE_Z = -49;
    static final double MID_Z = -48.5;   // middle of the 3-deep frame
    private final EvadeHCF hcf;
    private final Map<UUID, Long> cooldown = new HashMap<>();
    private int step;

    SpawnPortals(EvadeHCF hcf) { this.hcf = hcf; }

    void place(World w) {
        membrane(w, NETHER_X, Material.RED_STAINED_GLASS.createBlockData(), Color.fromRGB(255, 40, 20));
        membrane(w, END_X, Material.MAGENTA_STAINED_GLASS.createBlockData(), Color.fromRGB(190, 60, 255));
        board(w, NETHER_X, "<dark_red>✦</dark_red> <bold><gradient:#ff3b1f:#ffb347>THE NETHER</gradient></bold> <dark_red>✦</dark_red>\n"
                + "<gray>Blaze + magma spawners, soul sand, wart</gray>\n<gray>Nether KOTH • full HCF rules</gray>\n<white>▶ Walk in</white>");
        board(w, END_X, endText());
    }

    /** 1.61.0: once the 4 End shrines are out on the map, this gate only points to them. */
    private String endText() {
        if (hcf.guide51 != null && hcf.guide51.builds.spawnEndClosed())
            return "<dark_purple>✦</dark_purple> <bold><gradient:#c86bff:#f2d1ff>THE END</gradient></bold> <dark_purple>✦</dark_purple>\n"
                    + "<gray>Reach it through one of the</gray>\n<white>4 End portals</white><gray> out on the map:</gray>\n<light_purple>"
                    + hcf.guide51.builds.shrineList().replace(", ", "</light_purple><gray> • </gray><light_purple>") + "</light_purple>";
        return "<dark_purple>✦</dark_purple> <bold><gradient:#c86bff:#f2d1ff>THE END</gradient></bold> <dark_purple>✦</dark_purple>\n"
                + "<gray>Endermen + pearls, XP, End KOTH</gray>\n<gray>Way out: the exit fountain</gray>\n<white>▶ Walk in</white>";
    }

    /** Rewrite the End board after the shrines are built or taken down. */
    void relabelEnd() {
        World w = hcf.world();
        if (w == null) return;
        Location at = new Location(w, END_X + 0.5, FLOOR + 1.8, -44.4);
        for (TextDisplay t : w.getEntitiesByClass(TextDisplay.class))
            if (t.getScoreboardTags().contains(TAG) && t.getLocation().distanceSquared(at) < 4) t.text(MM.deserialize(endText()));
    }

    private void membrane(World w, int cx, BlockData glass, Color glow) {
        // arched pane: 5x5, then 3x1, then 1x1 at the tip; 0.2 thick in the middle of the frame
        spawnPane(w, cx - 2, FLOOR, 5f, 5f, glass, glow);
        spawnPane(w, cx - 1, FLOOR + 5, 3f, 1f, glass, glow);
        spawnPane(w, cx, FLOOR + 6, 1f, 1f, glass, glow);
    }

    private void spawnPane(World w, double x0, double y0, float wdt, float hgt, BlockData glass, Color glow) {
        w.spawn(new Location(w, x0, y0, MID_Z), BlockDisplay.class, d -> {
            d.addScoreboardTag(Guide.TAG); d.addScoreboardTag(TAG);
            d.setBlock(glass);
            d.setBrightness(new Display.Brightness(15, 15));
            // no glow outline: it drew through walls (John, 16 Dec)
            d.setViewRange(1.5f);
            d.setPersistent(true);
            // pane from z -48.6 to -48.4
            d.setTransformation(new Transformation(new Vector3f(0f, 0f, -0.1f), new AxisAngle4f(), new Vector3f(wdt, hgt, 0.2f), new AxisAngle4f()));
        });
    }

    private void board(World w, int cx, String text) {
        w.spawn(new Location(w, cx + 0.5, FLOOR + 1.8, -44.4), TextDisplay.class, t -> {
            t.addScoreboardTag(Guide.TAG); t.addScoreboardTag(TAG);
            t.text(MM.deserialize(text));
            t.setBillboard(Display.Billboard.VERTICAL);
            t.setAlignment(TextDisplay.TextAlignment.CENTER);
            t.setShadowed(true);
            t.setLineWidth(220);
            t.setBackgroundColor(Color.fromARGB(170, 10, 4, 14));
            t.setBrightness(new Display.Brightness(15, 15));
            t.setViewRange(1.0f);
            t.setPersistent(true);
            t.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(0.9f, 0.9f, 0.9f), new AxisAngle4f()));
        });
    }

    void tick() {
        World w = hcf.world();
        if (w == null || !w.isChunkLoaded(47 >> 4, -49 >> 4)) return;
        step++;
        double t = step * 0.25;
        for (int i = 0; i < 2; i++) {
            double a = t + i * Math.PI;
            // a slow spiral inside each opening
            double ox = Math.cos(a) * 1.8, oy = 3.0 + Math.sin(a * 0.7) * 2.4;
            w.spawnParticle(Particle.DUST, NETHER_X + 0.5 + ox, FLOOR + oy, MID_Z, 1, 0, 0, 0, new Particle.DustOptions(Color.fromRGB(255, 70, 20), 1.4f));
            w.spawnParticle(Particle.DUST, END_X + 0.5 + ox, FLOOR + oy, MID_Z, 1, 0, 0, 0, new Particle.DustOptions(Color.fromRGB(200, 80, 255), 1.4f));
        }
        if (step % 3 == 0) {
            w.spawnParticle(Particle.CRIMSON_SPORE, NETHER_X + 0.5, FLOOR + 3, MID_Z + 0.3, 4, 1.6, 2.2, 0.15, 0);
            w.spawnParticle(Particle.FLAME, NETHER_X + 0.5, FLOOR + 0.3, MID_Z + 0.2, 2, 1.6, 0.05, 0.1, 0.005);
            w.spawnParticle(Particle.REVERSE_PORTAL, END_X + 0.5, FLOOR + 3, MID_Z + 0.3, 5, 1.6, 2.2, 0.15, 0.02);
            w.spawnParticle(Particle.END_ROD, END_X + 0.5, FLOOR + 3, MID_Z + 0.2, 2, 1.6, 2.2, 0.1, 0.01);
        }
        if (step % 40 == 0) {
            w.playSound(new Location(w, NETHER_X + 0.5, FLOOR + 2, MID_Z), Sound.BLOCK_PORTAL_AMBIENT, 0.15f, 0.8f);
            w.playSound(new Location(w, END_X + 0.5, FLOOR + 2, MID_Z), Sound.BLOCK_BEACON_AMBIENT, 0.25f, 1.4f);
        }
    }

    private static boolean inOpening(Location l, int cx) {
        int z = l.getBlockZ();
        return Math.abs(l.getBlockX() - cx) <= 2 && z >= PLANE_Z && z <= PLANE_Z + 1 && l.getBlockY() >= FLOOR && l.getBlockY() <= FLOOR + 5;
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Location to = e.getTo();
        if (to == null || to.getWorld() != hcf.world() || e.getFrom().getBlock().equals(to.getBlock())) return;
        boolean nether = inOpening(to, NETHER_X), end = !nether && inOpening(to, END_X);
        if (!nether && !end) return;
        Player p = e.getPlayer();
        long now = System.currentTimeMillis();
        if (now - cooldown.getOrDefault(p.getUniqueId(), 0L) < 3000) return;
        cooldown.put(p.getUniqueId(), now);
        if (!hcf.getConfig().getBoolean("allow-dimensions", true)) {
            EvadeHCF.bad(p, "The Nether and the End are closed on this map.");
            bounce(p); return;
        }
        if (hcf.tagged(p)) { EvadeHCF.bad(p, "Not while you're in combat."); bounce(p); return; }
        if (end && hcf.guide51 != null && hcf.guide51.builds.spawnEndClosed()) {
            EvadeHCF.bad(p, "The End is reached through the 4 End portals out on the map: &f" + hcf.guide51.builds.shrineList() + "&c.");
            bounce(p); return;
        }
        Location dest = nether ? netherDest() : endDest();
        if (dest == null) { EvadeHCF.bad(p, (nether ? "The Nether" : "The End") + " isn't open yet."); bounce(p); return; }
        p.teleport(dest, PlayerTeleportEvent.TeleportCause.PLUGIN);
        p.playSound(dest, nether ? Sound.BLOCK_PORTAL_TRAVEL : Sound.BLOCK_END_PORTAL_SPAWN, 0.35f, nether ? 1.2f : 1.0f);
        p.showTitle(net.kyori.adventure.title.Title.title(MM.deserialize(nether ? "<bold><gradient:#ff3b1f:#ffb347>THE NETHER</gradient></bold>" : "<bold><gradient:#c86bff:#f2d1ff>THE END</gradient></bold>"),
                MM.deserialize("<gray>Full HCF rules apply</gray>")));
    }

    /** Step them back out onto the dais so they don't sit inside the opening. */
    private void bounce(Player p) {
        Location l = p.getLocation().clone();
        l.setZ(-43.5);
        p.teleport(l);
    }

    /** config spawn-portals.nether: "x y z [yaw]" in the HCF Nether; default = the Nether's spawn point. */
    private Location netherDest() {
        World n = Bukkit.getWorld(hcf.worldName + "_nether");
        if (n == null) return null;
        String s = hcf.getConfig().getString("spawn-portals.nether") == null ? "" : hcf.getConfig().getString("spawn-portals.nether");
        if (!s.isBlank()) {
            String[] a = s.trim().split("\\s+");
            return new Location(n, Double.parseDouble(a[0]) + 0.5, Double.parseDouble(a[1]), Double.parseDouble(a[2]) + 0.5, a.length > 3 ? Float.parseFloat(a[3]) : 0f, 0f);
        }
        return n.getSpawnLocation().add(0.5, 0, 0.5);
    }

    /** config spawn-portals.end-world (default <world>_the_end, or the uploaded End once it's set up) +
     *  spawn-portals.end: "x y z [yaw]"; default = the vanilla arrival platform at 100 49 0 facing the island. */
    private Location endDest() {
        World en = Bukkit.getWorld(hcf.getConfig().getString("spawn-portals.end-world", hcf.worldName + "_the_end"));
        if (en == null) return null;
        String s = hcf.getConfig().getString("spawn-portals.end") == null ? "" : hcf.getConfig().getString("spawn-portals.end");
        if (!s.isBlank()) {
            String[] a = s.trim().split("\\s+");
            return new Location(en, Double.parseDouble(a[0]) + 0.5, Double.parseDouble(a[1]), Double.parseDouble(a[2]) + 0.5, a.length > 3 ? Float.parseFloat(a[3]) : 90f, 0f);
        }
        return new Location(en, 100.5, 49, 0.5, 90f, 0f);
    }
}
