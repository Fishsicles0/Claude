package com.evaderaid.hcf;

import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.*;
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
 * The two walk-in exit gates out of the HCF Nether (John, Dec 16: "2 ways to get out of the nether ... down 2 roads then
 * out in the wilderness ... on opposite sides of the map"). Blocks come from patches/nether-exits/; this adds what blocks
 * can't, in the same style as SpawnPortals:
 *  - a glowing sky-blue see-through membrane in each opening (BlockDisplays, no collision: you walk straight in)
 *  - drifting particles and a hum, a board in front saying where it goes
 *  - walk in = back to the overworld HCF spawn (hcfSpawn(), same place /spawn goes), not while combat-tagged
 * East gate: opening x 431..435, y 61..67, plane z 50 (faces north to the east road).
 * West gate: opening x -499..-495, y 61..67, plane z -50 (faces south to the west road).
 * Everything is tagged Guide.TAG + "hcf_netherexit" so /hcf npcs clears and rebuilds it.
 * Wiring: register as a listener; call place(nether) wherever SpawnPortals.place runs (after the Nether world loads);
 * call tick() every 2 ticks.
 */
final class NetherExits implements Listener {
    static final String TAG = "hcf_netherexit";
    private static final MiniMessage MM = MiniMessage.miniMessage();
    static final int FLOOR = 61;
    /** {cx, plane z, toward-road z step (-1 = road is north)} */
    static final int[][] GATES = {{433, 50, -1}, {-497, -50, 1}};
    private final EvadeHCF hcf;
    private final Map<UUID, Long> cooldown = new HashMap<>();
    private int step;

    NetherExits(EvadeHCF hcf) { this.hcf = hcf; }

    World nether() { return Bukkit.getWorld(hcf.worldName + "_nether"); }

    void place(World n) {
        if (n == null) return;
        // the gates are ~450 blocks out: load their chunks first so old boards are found and removed (no doubles)
        for (int[] g : GATES)
            for (int z = g[1] - 40; z <= g[1] + 40; z += 16)
                for (int x = g[0] - 8; x <= g[0] + 8; x += 16)
                    for (Entity e : n.getChunkAt(x >> 4, z >> 4).getEntities())
                        if (e.getScoreboardTags().contains(TAG)) e.remove();
        for (int[] g : GATES) {
            int cx = g[0], pz = g[1], dir = g[2];
            double mid = pz + 0.5;
            pane(n, cx - 2, FLOOR, mid, 5f, 5f);
            pane(n, cx - 1, FLOOR + 5, mid, 3f, 1f);
            pane(n, cx, FLOOR + 6, mid, 1f, 1f);
            board(n, cx + 0.5, pz + 0.5 + dir * 5.9, "<aqua>✦</aqua> <bold><gradient:#7fe3ff:#fff6b0>THE OVERWORLD</gradient></bold> <aqua>✦</aqua>\n"
                    + "<gray>Back to the HCF spawn</gray>\n<gray>Not while combat-tagged</gray>\n<white>▶ Walk in</white>");
            // a small marker at the road end of the causeway, so people riding the road see it
            board(n, cx + 0.5, pz + 0.5 + dir * 37.5, "<bold><gradient:#7fe3ff:#fff6b0>⇧ EXIT TO OVERWORLD</gradient></bold>");
        }
    }

    private void pane(World w, double x0, double y0, double z, float wdt, float hgt) {
        w.spawn(new Location(w, x0, y0, z), BlockDisplay.class, d -> {
            d.addScoreboardTag(Guide.TAG); d.addScoreboardTag(TAG);
            d.setBlock(Material.LIGHT_BLUE_STAINED_GLASS.createBlockData());
            d.setBrightness(new Display.Brightness(15, 15));
            // no glow outline: John didn't want gates showing through blocks (same as SpawnPortals, 1.60.1)
            d.setViewRange(1.5f);
            d.setPersistent(true);
            d.setTransformation(new Transformation(new Vector3f(0f, 0f, -0.1f), new AxisAngle4f(), new Vector3f(wdt, hgt, 0.2f), new AxisAngle4f()));
        });
    }

    private void board(World w, double x, double z, String text) {
        w.spawn(new Location(w, x, FLOOR + 0.3, z), TextDisplay.class, t -> {
            t.addScoreboardTag(Guide.TAG); t.addScoreboardTag(TAG);
            t.text(MM.deserialize(text));
            t.setBillboard(Display.Billboard.VERTICAL);
            t.setAlignment(TextDisplay.TextAlignment.CENTER);
            t.setShadowed(true);
            t.setLineWidth(220);
            t.setBackgroundColor(Color.fromARGB(170, 6, 12, 20));
            t.setBrightness(new Display.Brightness(15, 15));
            t.setViewRange(1.0f);
            t.setPersistent(true);
            t.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(0.9f, 0.9f, 0.9f), new AxisAngle4f()));
        });
    }

    void tick() {
        World n = nether();
        if (n == null) return;
        step++;
        double t = step * 0.25;
        for (int[] g : GATES) {
            int cx = g[0];
            double mid = g[1] + 0.5;
            if (!n.isChunkLoaded(cx >> 4, g[1] >> 4)) continue;
            for (int i = 0; i < 2; i++) {
                double a = t + i * Math.PI;
                n.spawnParticle(Particle.DUST, cx + 0.5 + Math.cos(a) * 1.8, FLOOR + 3.0 + Math.sin(a * 0.7) * 2.4, mid, 1, 0, 0, 0,
                        new Particle.DustOptions(Color.fromRGB(130, 225, 255), 1.4f));
            }
            if (step % 3 == 0) {
                n.spawnParticle(Particle.END_ROD, cx + 0.5, FLOOR + 3, mid, 2, 1.6, 2.2, 0.12, 0.01);
                n.spawnParticle(Particle.WAX_OFF, cx + 0.5, FLOOR + 3, mid, 3, 1.6, 2.2, 0.15, 0);
            }
            if (step % 40 == 0) n.playSound(new Location(n, cx + 0.5, FLOOR + 2, mid), Sound.BLOCK_BEACON_AMBIENT, 0.3f, 1.6f);
        }
    }

    private static int[] gateAt(Location l) {
        for (int[] g : GATES) {
            int z = l.getBlockZ();
            if (Math.abs(l.getBlockX() - g[0]) <= 2 && z >= g[1] - 1 && z <= g[1] + 1 && l.getBlockY() >= FLOOR && l.getBlockY() <= FLOOR + 5) return g;
        }
        return null;
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Location to = e.getTo();
        if (to == null || to.getWorld() != nether() || e.getFrom().getBlock().equals(to.getBlock())) return;
        int[] g = gateAt(to);
        if (g == null) return;
        Player p = e.getPlayer();
        long now = System.currentTimeMillis();
        if (now - cooldown.getOrDefault(p.getUniqueId(), 0L) < 3000) return;
        cooldown.put(p.getUniqueId(), now);
        if (hcf.tagged(p)) {
            EvadeHCF.bad(p, "Not while you're in combat.");
            Location l = p.getLocation().clone();
            l.setZ(g[1] + 0.5 + g[2] * 4);
            p.teleport(l);
            return;
        }
        Location dest = hcf.hcfSpawn();
        if (dest == null) return;
        p.teleport(dest, PlayerTeleportEvent.TeleportCause.PLUGIN);
        p.playSound(dest, Sound.BLOCK_PORTAL_TRAVEL, 0.35f, 1.5f);
        p.showTitle(net.kyori.adventure.title.Title.title(MM.deserialize("<bold><gradient:#7fe3ff:#fff6b0>THE OVERWORLD</gradient></bold>"),
                MM.deserialize("<gray>Back at spawn</gray>")));
    }
}
