package net.evadeclient.gametest;

import com.mojang.blaze3d.textures.GpuTexture;

import java.util.ArrayList;
import java.util.List;

/** Every render pass, clear, copy and present of one frame, in order ({@link net.evadeclient.gametest.mixin.PassLogMixin}): finds full-screen work done for nothing. */
public final class PassLog {
    private PassLog() {}

    public static volatile List<String> log;

    public static void add(String kind, GpuTexture t) {
        List<String> l = log;
        if (l == null) return;
        l.add(kind + " -> " + (t == null ? "?" : t.getLabel() + " " + t.getWidth(0) + "x" + t.getHeight(0)));
    }

    /** Runs of the same line folded together ("12x ..."). */
    static List<String> folded(List<String> in) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < in.size(); ) {
            int j = i;
            while (j < in.size() && in.get(j).equals(in.get(i))) j++;
            out.add((j - i > 1 ? (j - i) + "x " : "") + in.get(i));
            i = j;
        }
        return out;
    }
}
