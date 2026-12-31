package net.evadeclient.older;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Set;

/**
 * This version's font library reads past the end of a cut-off font file and draws whatever is there, which can take
 * forever: the game then hung on "Saving world". Later versions' library turns such a file down, so here it is checked first.
 */
public final class WholeFont {
    /** The parts the library reads: cmap, loca, head, glyf, hhea, hmtx, CFF, kern and GPOS. Damage elsewhere does no harm. */
    private static final Set<Integer> READ = Set.of(0x636D6170, 0x6C6F6361, 0x68656164, 0x676C7966, 0x68686561, 0x686D7478, 0x43464620, 0x6B65726E, 0x47504F53);

    /** Whether every part the library reads lies inside the file. */
    public static boolean check(ByteBuffer file) {
        ByteBuffer in = file.duplicate().order(ByteOrder.BIG_ENDIAN);
        int start = in.position(), size = in.remaining();
        if (size < 12) return false;
        int parts = in.getShort(start + 4) & 0xFFFF;
        if (12 + parts * 16 > size) return false;
        for (int i = 0; i < parts; i++) {
            int at = start + 12 + i * 16;
            if (!READ.contains(in.getInt(at))) continue;
            long from = in.getInt(at + 8) & 0xFFFFFFFFL, length = in.getInt(at + 12) & 0xFFFFFFFFL;
            if (from + length > size) return false;
        }
        return true;
    }
}
