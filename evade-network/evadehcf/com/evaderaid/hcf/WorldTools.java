package com.evaderaid.hcf;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.extent.clipboard.BlockArrayClipboard;
import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.extent.clipboard.io.BuiltInClipboardFormat;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormat;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormats;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardReader;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardWriter;
import com.sk89q.worldedit.function.mask.AbstractMask;
import com.sk89q.worldedit.function.mask.Mask;
import com.sk89q.worldedit.function.operation.ForwardExtentCopy;
import com.sk89q.worldedit.function.operation.Operations;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.session.ClipboardHolder;
import com.sk89q.worldedit.world.block.BlockTypes;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.CommandSender;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;

/**
 * Console-friendly WorldEdit steps for the decorating work, since //paste and //schem need a player:
 * /hcf savebox name world x1 y1 z1 x2 y2 z2   saves a read-only copy to plugins/EvadeHCF/exports/name.schem
 * /hcf pastepatch file world x y z            pastes plugins/EvadeHCF/patches/file with its min corner at x y z,
 *                                             air included and structure_void skipped (like //paste -o -m !structure_void)
 * Owner or console only. Back up first: pastes change the world.
 */
final class WorldTools {
    private WorldTools() {}

    private static int i(String s) {
        return Integer.parseInt(s.trim());
    }

    static void savebox(EvadeHCF hcf, CommandSender s, String[] a) {
        if (a.length < 9) {
            EvadeHCF.bad(s, "Use /hcf savebox <name> <world> <x1> <y1> <z1> <x2> <y2> <z2>");
            return;
        }
        World w = Bukkit.getWorld(a[2]);
        if (w == null) {
            EvadeHCF.bad(s, "No world " + a[2]);
            return;
        }
        String name = a[1].replaceAll("[^A-Za-z0-9_-]", "");
        try {
            BlockVector3 p1 = BlockVector3.at(i(a[3]), i(a[4]), i(a[5])), p2 = BlockVector3.at(i(a[6]), i(a[7]), i(a[8]));
            CuboidRegion r = new CuboidRegion(BukkitAdapter.adapt(w), p1, p2);
            BlockArrayClipboard clip = new BlockArrayClipboard(r);
            clip.setOrigin(r.getMinimumPoint());
            try (EditSession es = WorldEdit.getInstance().newEditSession(BukkitAdapter.adapt(w))) {
                ForwardExtentCopy copy = new ForwardExtentCopy(es, r, clip, r.getMinimumPoint());
                copy.setCopyingEntities(false);
                Operations.complete(copy);
            }
            File dir = new File(hcf.getDataFolder(), "exports");
            dir.mkdirs();
            File out = new File(dir, name + ".schem");
            try (ClipboardWriter wr = BuiltInClipboardFormat.SPONGE_V3_SCHEMATIC.getWriter(new FileOutputStream(out))) {
                wr.write(clip);
            }
            EvadeHCF.msg(s, "Saved " + out.getName() + " (" + r.getWidth() + "x" + r.getHeight() + "x" + r.getLength() + ", min corner "
                    + r.getMinimumPoint().x() + "," + r.getMinimumPoint().y() + "," + r.getMinimumPoint().z() + ", " + out.length() / 1024 + " KB).");
            hcf.getLogger().info("savebox " + name + " min " + r.getMinimumPoint() + " size " + r.getDimensions() + " bytes " + out.length());
        } catch (Throwable t) {
            EvadeHCF.bad(s, "Save failed: " + t);
        }
    }

    /** Saves a box to a Sponge v3 file with its origin at the min corner. Throws on failure. */
    static void saveRegion(World w, File out, int x1, int y1, int z1, int x2, int y2, int z2) throws Exception {
        CuboidRegion r = new CuboidRegion(BukkitAdapter.adapt(w), BlockVector3.at(x1, y1, z1), BlockVector3.at(x2, y2, z2));
        BlockArrayClipboard clip = new BlockArrayClipboard(r);
        clip.setOrigin(r.getMinimumPoint());
        try (EditSession es = WorldEdit.getInstance().newEditSession(BukkitAdapter.adapt(w))) {
            ForwardExtentCopy copy = new ForwardExtentCopy(es, r, clip, r.getMinimumPoint());
            copy.setCopyingEntities(false);
            Operations.complete(copy);
        }
        out.getParentFile().mkdirs();
        File tmp = new File(out.getPath() + ".tmp");
        try (ClipboardWriter wr = BuiltInClipboardFormat.SPONGE_V3_SCHEMATIC.getWriter(new FileOutputStream(tmp))) {
            wr.write(clip);
        }
        java.nio.file.Files.move(tmp.toPath(), out.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    static void pastepatch(EvadeHCF hcf, CommandSender s, String[] a) {
        if (a.length < 6) {
            EvadeHCF.bad(s, "Use /hcf pastepatch <file> <world> <x> <y> <z>   (min corner)");
            return;
        }
        World w = Bukkit.getWorld(a[2]);
        File f = new File(new File(hcf.getDataFolder(), "patches"), a[1].replace("..", ""));
        if (!f.exists()) f = new File(hcf.getDataFolder(), a[1].replace("..", "").replace("/", "").replace("\\", ""));
        if (w == null || !f.exists()) {
            EvadeHCF.bad(s, (w == null ? "No world " + a[2] : "No file patches/" + a[1]));
            return;
        }
        try {
            ClipboardFormat fmt = ClipboardFormats.findByFile(f);
            Clipboard clip;
            try (ClipboardReader r = fmt.getReader(new FileInputStream(f))) {
                clip = r.read();
            }
            BlockVector3 lo = clip.getRegion().getMinimumPoint(), o = clip.getOrigin();
            BlockVector3 to = BlockVector3.at(i(a[3]) - (lo.x() - o.x()), i(a[4]) - (lo.y() - o.y()), i(a[5]) - (lo.z() - o.z()));
            Mask notVoid = new AbstractMask() {
                @Override
                public boolean test(BlockVector3 v) {
                    return clip.getBlock(v).getBlockType() != BlockTypes.STRUCTURE_VOID;
                }

                public Mask copy() {
                    return this;
                }
            };
            try (EditSession es = WorldEdit.getInstance().newEditSession(BukkitAdapter.adapt(w))) {
                Operations.complete(new ClipboardHolder(clip).createPaste(es).to(to).ignoreAirBlocks(false).copyEntities(false).maskSource(notVoid).build());
            }
            EvadeHCF.msg(s, "Pasted patches/" + f.getName() + " " + clip.getDimensions() + " with min corner " + a[3] + "," + a[4] + "," + a[5] + " in " + w.getName() + ".");
            hcf.getLogger().info("pastepatch " + f.getName() + " at " + a[3] + "," + a[4] + "," + a[5] + " " + w.getName());
        } catch (Throwable t) {
            EvadeHCF.bad(s, "Paste failed: " + t);
        }
    }
}
