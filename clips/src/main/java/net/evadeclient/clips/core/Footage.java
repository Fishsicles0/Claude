package net.evadeclient.clips.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Turns captured MPEG-TS footage into one MP4. Footage from one capture is copied as it is. When capture restarted in
 * between, the pieces are lined up one after the other: still a plain copy if they have the same picture size, encoder
 * and sound tracks, otherwise encoded once into the format most of the footage has (a track a piece doesn't have is
 * silent there), so the clip plays from start to end in every player.
 */
final class Footage {
    private Footage() {}

    /** What a capture writes: pieces that match can be joined without encoding them again. */
    record Format(String encoder, int width, int height, int fps, int quality, List<String> tracks) {}

    /** Consecutive footage from one capture. */
    record Piece(Path ts, Format format) {}

    /** The pieces need encoding to be joined, and there's more of them than the caller allows. */
    static final class TooLong extends IOException {
        TooLong(String m) { super(m); }
    }

    private record Measured(Piece piece, Ffmpeg.MediaInfo info) {
        double length() { return info.duration(); }

        boolean matches(Measured o) {
            Format a = piece.format, b = o.piece.format;
            return a.encoder().equals(b.encoder()) && a.fps() == b.fps() && a.quality() == b.quality() && a.tracks().equals(b.tracks())
                    && info.width() == o.info.width() && info.height() == o.info.height() && info.audioTracks() == o.info.audioTracks();
        }
    }

    /**
     * Writes {@code pieces}, in order, to {@code mp4} and returns the length of each (0 for one with no usable video).
     *
     * @param maxEncodeSeconds more footage than this is never encoded again: {@link TooLong} instead (nothing written)
     */
    static double[] join(List<Piece> pieces, Path mp4, double maxEncodeSeconds) throws IOException {
        Files.createDirectories(mp4.getParent());
        long size = 0;
        for (Piece p : pieces) size += Files.exists(p.ts) ? Files.size(p.ts) : 0;
        checkSpace(size, Files.getFileStore(mp4.getParent()).getUsableSpace());
        double[] lengths = new double[pieces.size()];
        if (pieces.size() == 1) {
            Piece p = pieces.get(0);
            List<String> a = new ArrayList<>(List.of("-fflags", "+genpts+discardcorrupt", "-i", p.ts.toString(), "-map", "0", "-c", "copy"));
            a.addAll(outputArgs(mp4, p.format.tracks(), Ffmpeg.isHevc(p.format.encoder())));
            Ffmpeg.run(a);
            return lengths;
        }
        List<Measured> all = new ArrayList<>();
        double total = 0;
        for (int i = 0; i < lengths.length; i++) {
            Piece p = pieces.get(i);
            try {
                if (Files.size(p.ts) == 0) continue;
                Ffmpeg.MediaInfo info = Ffmpeg.probe(p.ts);
                if (!info.hasVideo() || info.duration() <= 0) continue;
                all.add(new Measured(p, info));
                total += lengths[i] = info.duration();
            } catch (IOException e) {
                System.err.println("[clips] a piece of footage can't be read, leaving it out: " + e.getMessage());
            }
        }
        if (all.isEmpty()) throw new IOException("No video in the captured footage");
        if (all.size() == 1) {
            join(List.of(all.get(0).piece), mp4, maxEncodeSeconds);
            return lengths;
        }
        Measured first = all.get(0);
        try {
            if (all.stream().allMatch(first::matches)) copy(all, mp4);
            else if (total > maxEncodeSeconds) throw new TooLong(String.format(Locale.ROOT, "%.0f s of footage in different formats", total));
            else encode(all, mp4);
        } catch (IOException e) {
            Files.deleteIfExists(mp4);
            throw e;
        }
        return lengths;
    }

    /**
     * The MP4 is about as big as its footage. Without room for it, writing it would fill the drive to the last byte
     * and take the running capture down as well, so nothing is started (a recording then stays as the .ts it is).
     */
    static void checkSpace(long needed, long free) throws IOException {
        if (free > 0 && free < needed + needed / 20 + SPARE_BYTES)
            throw new IOException(String.format(Locale.ROOT, "Not enough free space on the clips drive: this needs %.1f GB", (needed + SPARE_BYTES) / 1e9));
    }

    /** Room left for the replay buffer while an MP4 is written. */
    private static final long SPARE_BYTES = 100_000_000;

    /** ffmpeg's concat demuxer places each piece right after the one before, so the timeline runs straight through. */
    private static void copy(List<Measured> all, Path mp4) throws IOException {
        StringBuilder list = new StringBuilder("ffconcat version 1.0\n");
        for (Measured m : all) list.append("file '").append(m.piece.ts.toAbsolutePath().toString().replace("'", "'\\''")).append("'\n");
        Path script = Files.createTempFile("evade-parts", ".ffconcat");
        try {
            Files.writeString(script, list.toString());
            List<String> a = new ArrayList<>(List.of("-f", "concat", "-safe", "0", "-fflags", "+genpts+discardcorrupt",
                    "-i", script.toString(), "-map", "0", "-c", "copy"));
            Format f = all.get(0).piece.format;
            a.addAll(outputArgs(mp4, f.tracks(), Ffmpeg.isHevc(f.encoder())));
            Ffmpeg.run(a);
        } finally {
            Files.deleteIfExists(script);
        }
    }

    private static void encode(List<Measured> all, Path mp4) throws IOException {
        // The format with the most footage wins, so most of the clip keeps its exact size.
        Measured to = all.get(0);
        double most = 0;
        for (Measured m : all) {
            double sum = all.stream().filter(m::matches).mapToDouble(Measured::length).sum();
            if (sum > most) { most = sum; to = m; }
        }
        int w = to.info.width() & ~1, h = to.info.height() & ~1, fps = Math.max(1, to.piece.format.fps());
        List<String> tracks = new ArrayList<>();
        for (String known : List.of("Game", "Mic", "Voice chat")) if (all.stream().anyMatch(m -> m.piece.format.tracks().contains(known))) tracks.add(known);
        for (Measured m : all) for (String t : m.piece.format.tracks()) if (!tracks.contains(t)) tracks.add(t);

        List<String> a = new ArrayList<>();
        StringBuilder g = new StringBuilder(), order = new StringBuilder();
        for (int i = 0; i < all.size(); i++) {
            Measured m = all.get(i);
            a.addAll(List.of("-fflags", "+genpts+discardcorrupt", "-i", m.piece.ts.toString()));
            g.append('[').append(i).append(":v:0]scale=").append(w).append(':').append(h).append(":force_original_aspect_ratio=decrease:flags=bicubic,pad=")
                    .append(w).append(':').append(h).append(":(ow-iw)/2:(oh-ih)/2,setsar=1,fps=").append(fps).append(":start_time=0,format=yuv420p[v").append(i).append("];");
            order.append("[v").append(i).append(']');
            for (int t = 0; t < tracks.size(); t++) {
                int have = m.piece.format.tracks().indexOf(tracks.get(t));
                if (have >= 0 && have < m.info.audioTracks()) g.append('[').append(i).append(":a:").append(have).append("]aresample=48000:async=1:first_pts=0,");
                else g.append("anullsrc=r=48000:cl=stereo,atrim=duration=").append(Library.fmt(m.length())).append(',');
                String label = "[a" + i + "_" + t + "]";
                g.append("aformat=sample_fmts=fltp:channel_layouts=stereo").append(label).append(';');
                order.append(label);
            }
        }
        g.append(order).append("concat=n=").append(all.size()).append(":v=1:a=").append(tracks.size()).append("[v]");
        for (int t = 0; t < tracks.size(); t++) g.append("[a").append(t).append(']');
        a.addAll(List.of("-filter_complex", g.toString(), "-map", "[v]"));
        for (int t = 0; t < tracks.size(); t++) a.addAll(List.of("-map", "[a" + t + "]"));
        String enc = Ffmpeg.bestEncoder();
        a.addAll(List.of("-c:v", enc));
        long cap = Ffmpeg.liveCapBits("h264", 3, fps, w, h);
        // On the CPU: a fast preset, because a game is usually running.
        if (enc.equals("libx264")) a.addAll(List.of("-preset", "veryfast", "-crf", "18", "-maxrate", cap / 1000 + "k", "-bufsize", cap * 2 / 1000 + "k"));
        else a.addAll(Exporter.qualityArgs(enc, 18, cap));
        a.addAll(List.of("-pix_fmt", "yuv420p", "-g", String.valueOf(fps * 2), "-colorspace", "bt709", "-color_primaries", "bt709",
                "-color_trc", "bt709", "-color_range", "tv"));
        if (!tracks.isEmpty()) a.addAll(List.of("-c:a", "aac", "-b:a", "192k"));
        a.addAll(outputArgs(mp4, tracks, false));
        Ffmpeg.run(a);
    }

    /** Output options shared by every MP4 from the capture: HEVC tag, track names, faststart. */
    private static List<String> outputArgs(Path mp4, List<String> tracks, boolean hevc) {
        List<String> a = new ArrayList<>();
        if (hevc) a.addAll(List.of("-tag:v", "hvc1")); // plays in QuickTime / iOS / browsers
        for (int i = 0; i < tracks.size(); i++) {
            // MP4 keeps a track's name in handler_name ("title" is dropped); write both.
            a.addAll(List.of("-metadata:s:a:" + i, "title=" + tracks.get(i), "-metadata:s:a:" + i, "handler_name=" + tracks.get(i)));
        }
        a.addAll(List.of("-avoid_negative_ts", "make_zero", "-movflags", "+faststart", mp4.toString()));
        return a;
    }
}
