package net.evadeclient.util;

import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.StringDecomposer;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Shortcuts for work the game repeats for every player in a crowd, with the same result. -Devade.fastoff=true switches
 * them off, to measure what they save (TeamFight in the tests).
 */
public final class Fast {
    private Fast() {}

    private static final boolean OFF = Boolean.getBoolean("evade.fastoff");
    public static final boolean SERIALIZERS = !OFF, TEXT = !OFF, SCRATCH = !OFF;

    private static Thread renderThread;
    private static org.lwjgl.system.MemoryStack scratch;

    /** The render thread's scratch memory, or null on any other thread. */
    public static org.lwjgl.system.MemoryStack scratch() {
        if (!SCRATCH) return null;
        Thread now = Thread.currentThread();
        if (now == renderThread) return scratch;
        if (renderThread != null || !com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread()) return null;
        scratch = org.lwjgl.system.MemoryStack.stackGet();
        renderThread = now;
        return scratch;
    }

    /**
     * Left-to-right text without going through the bidirectional reordering, or null when the text needs it. The game
     * reorders every name tag, chat line and label each time one is made; only Hebrew, Arabic and their like (all
     * from U+0590 up) can come out any different.
     */
    public static FormattedCharSequence plainOrder(FormattedText text) {
        if (!TEXT) return null;
        Runs runs = new Runs();
        // An unfinished visit means a character that has to be reordered (or can't be told).
        if (text.visit((style, s) -> StringDecomposer.iterateFormatted(s, style, runs) ? Optional.empty() : FormattedText.STOP_ITERATION, Style.EMPTY).isPresent()) return null;
        runs.end();
        return runs.out.size() == 1 ? runs.out.getFirst() : FormattedCharSequence.composite(runs.out);
    }

    /** Collects characters into one run per style. */
    private static final class Runs implements net.minecraft.util.FormattedCharSink {
        final List<FormattedCharSequence> out = new ArrayList<>(2);
        final StringBuilder run = new StringBuilder();
        Style style;

        @Override
        public boolean accept(int index, Style s, int codePoint) {
            if (codePoint >= 0x590 && !(codePoint >= 0x1E00 && codePoint < 0x200E) && !(codePoint >= 0x2500 && codePoint < 0x2800)) return false;
            if (!s.equals(style)) {
                end();
                style = s;
            }
            run.appendCodePoint(codePoint);
            return true;
        }

        void end() {
            if (run.isEmpty()) return;
            out.add(FormattedCharSequence.forward(run.toString(), style));
            run.setLength(0);
        }
    }
}
