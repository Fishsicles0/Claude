package net.evadeclient.gametest;

import net.evadeclient.replay.ReplayFile;
import net.evadeclient.replay.ReplayPlayer;
import net.evadeclient.replay.ReplayProject;
import net.evadeclient.replay.ReplayRecorder;
import net.evadeclient.replay.ReplayRender;
import net.evadeclient.util.Notifications;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 3D replays, end to end in the real game: record a scripted scene (blocks, a mob, the player moving and
 * swinging), save it, leave, open the replay from the title screen and check the world came back: blocks,
 * the mob, the recorded player where they were, a spectator camera. Then play, seek both ways, render a camera
 * path to MP4, and check green screen.
 */
final class ReplayTest {
    private ReplayTest() {}

    static void check(boolean ok, String what) {
        System.out.println("[gametest] " + (ok ? "PASS" : "FAIL") + ": " + what);
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
    }

    /** Mean loudness (dB) of the video's sound in a narrow band around {@code hz}, from {@code at} for {@code len} s. */
    static double bandLevel(Path video, double at, double len, int hz) throws Exception {
        Process p = new ProcessBuilder("ffmpeg", "-hide_banner", "-ss", String.valueOf(Math.max(0, at)), "-t", String.valueOf(len),
                "-i", video.toString(), "-map", "0:a", "-af", "bandpass=f=" + hz + ":width_type=h:w=100,volumedetect", "-f", "null", "-")
                .redirectErrorStream(true).start();
        String log = new String(p.getInputStream().readAllBytes());
        p.waitFor();
        var m = java.util.regex.Pattern.compile("mean_volume: (-?[0-9.]+|-inf) dB").matcher(log);
        return m.find() && !m.group(1).equals("-inf") ? Double.parseDouble(m.group(1)) : -120;
    }

    /** When the first loud sound (above -20 dB below 1.5 kHz, so the test's 3 kHz voice tone doesn't count) starts and ends, in seconds. */
    static double[] loudSpan(Path video) throws Exception {
        Process p = new ProcessBuilder("ffmpeg", "-hide_banner", "-i", video.toString(), "-map", "0:a",
                "-af", "lowpass=f=1500,silencedetect=n=-20dB:d=0.15", "-f", "null", "-").redirectErrorStream(true).start();
        String log = new String(p.getInputStream().readAllBytes());
        p.waitFor();
        var on = java.util.regex.Pattern.compile("silence_end: ([0-9.]+)").matcher(log);
        double start = on.find() ? Double.parseDouble(on.group(1)) : -1;
        var off = java.util.regex.Pattern.compile("silence_start: ([0-9.]+)").matcher(log);
        double end = -1;
        while (off.find()) { double v = Double.parseDouble(off.group(1)); if (v > start) { end = v; break; } }
        if (end < 0) {
            var d = java.util.regex.Pattern.compile("Duration: (\\d+):(\\d+):([0-9.]+)").matcher(log);
            end = d.find() ? Integer.parseInt(d.group(1)) * 3600 + Integer.parseInt(d.group(2)) * 60 + Double.parseDouble(d.group(3)) : start;
        }
        return new double[]{start, end};
    }

    /**
     * Seconds from {@code from} until half the sound energy (below 1.5 kHz) of the next {@code len} seconds has
     * arrived. Slowing a sound to half speed stretches it in time, so this exactly doubles.
     */
    static double halfEnergyTime(Path video, double from, double len) throws Exception {
        Process p = new ProcessBuilder("ffmpeg", "-hide_banner", "-loglevel", "error", "-ss", String.valueOf(from), "-t", String.valueOf(len),
                "-i", video.toString(), "-map", "0:a", "-af", "lowpass=f=1500,lowpass=f=1500", "-ac", "1", "-ar", "48000", "-f", "s16le", "-")
                .start();
        byte[] b = p.getInputStream().readAllBytes();
        p.waitFor();
        int n = b.length / 2;
        double total = 0;
        double[] e = new double[n];
        for (int i = 0; i < n; i++) { double v = (short) ((b[2 * i] & 0xFF) | (b[2 * i + 1] << 8)); e[i] = v * v; total += e[i]; }
        double acc = 0;
        for (int i = 0; i < n; i++) { acc += e[i]; if (acc >= total / 2) return i / 48000.0; }
        return len;
    }

    /** Holds W while the replay plays at {@code speed} and returns how fast the camera moved, in blocks per real second. */
    static double flySpeed(ClientGameTestContext ctx, double speed, int ticks) {
        ctx.runOnClient(c -> {
            var p = ReplayPlayer.current();
            p.setSpeed(speed);
            p.setPlaying(true);
            c.player.setYRot(0);
            c.player.setXRot(0);
        });
        ctx.waitTicks(2);
        // get up to speed first, then measure
        ctx.runOnClient(c -> c.options.keyUp.setDown(true));
        ctx.waitTicks(Math.max(1, ticks / 3));
        net.minecraft.world.phys.Vec3 from = ctx.computeOnClient(c -> c.player.getEyePosition());
        long t0 = System.nanoTime();
        ctx.waitTicks(ticks);
        net.minecraft.world.phys.Vec3 to = ctx.computeOnClient(c -> c.player.getEyePosition());
        double secs = (System.nanoTime() - t0) / 1e9;
        ctx.runOnClient(c -> { c.options.keyUp.setDown(false); var p = ReplayPlayer.current(); p.setSpeed(1); p.setPlaying(false); });
        ctx.waitTicks(10);
        // At normal speed the game itself flies you, by ticks: count those, or a machine too slow for 20 a second reads
        // as a slow camera. Slowed down, Evade flies it by real time.
        return speed == 1 ? to.distanceTo(from) / ticks * 20 : to.distanceTo(from) / secs;
    }

    static void run(ClientGameTestContext ctx) {
        Path saved;
        int soundAt, voiceAt;
        BlockPos a = new BlockPos(3, -60, 3), b = new BlockPos(-3, -60, 5);
        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            sp.getClientWorld().waitForChunksRender();
            var server = sp.getServer();
            server.runCommand("time set 1000");
            server.runCommand("gamerule doDaylightCycle false");
            server.runCommand("gamerule advance_time false");
            server.runCommand("gamemode creative @a");
            server.runCommand("kill @e[type=!player]");
            server.runCommand("tp @a 0 -60 0 0 0");
            ctx.waitTicks(20);
            check(ctx.computeOnClient(c -> ReplayRecorder.active()), "replay capture runs in the background from joining");
            // built before recording starts: the replay must still show it (it's rebuilt from the session since joining)
            server.runCommand("setblock 3 -60 3 minecraft:gold_block");
            // Silent: its random groans could land in the explosion's window and read as the sound starting early.
            server.runCommand("summon minecraft:zombie 0 -60 6 {NoAI:1b,Silent:1b,PersistenceRequired:1b,CustomName:'\"Dummy\"'}");
            ctx.waitTicks(20);
            // something in hand, for the POV check (it's what their first-person hand should show)
            server.runCommand("item replace entity @a weapon.mainhand with minecraft:diamond_sword");
            ctx.waitTicks(2);
            boolean started = ctx.computeOnClient(c -> ReplayRecorder.start());
            check(started && ctx.computeOnClient(c -> ReplayRecorder.recording()), "start recording mid-session");
            ctx.waitTicks(10);
            ctx.runOnClient(c -> c.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND));
            ctx.runOnClient(c -> ReplayRecorder.marker("Gold block"));
            ctx.waitTicks(10);
            // move, then build a second block: the replay should show the player moving between the two
            server.runCommand("tp @a 6 -60 -4 90 0");
            ctx.waitTicks(10);
            // a loud sound at a known moment: the render's audio has to start right there
            soundAt = ctx.computeOnClient(c -> ReplayRecorder.recordedTicks());
            server.runCommand("playsound minecraft:entity.generic.explode master @a 0 -59 0 4 1");
            ctx.waitTicks(20);
            server.runCommand("setblock -3 -60 5 minecraft:diamond_block");
            ctx.waitTicks(5);
            // voice chat: half a second of a 3 kHz tone "said" by the recording player, through Simple Voice Chat's
            // own Opus (the plugin is loaded by the real mod), 20 ms frames arriving 2-3 per tick as they do live
            check(ctx.computeOnClient(c -> net.evadeclient.replay.ReplayVoice.available()), "Simple Voice Chat plugin loaded: voice can be recorded");
            voiceAt = ctx.computeOnClient(c -> ReplayRecorder.recordedTicks());
            java.util.UUID me = ctx.computeOnClient(c -> c.player.getUUID());
            int[] sent = {0};
            for (int t = 0; t < 10; t++) {
                int n = t % 2 == 0 ? 3 : 2;
                ctx.runOnClient(c -> {
                    for (int i = 0; i < n; i++) {
                        short[] pcm = new short[960];
                        for (int k = 0; k < pcm.length; k++) pcm[k] = (short) (12000 * Math.sin(2 * Math.PI * 3000 * (sent[0] * 960 + k) / 48000.0));
                        sent[0]++;
                        net.evadeclient.replay.ReplayVoice.recordEntity(me, 48, false, pcm);
                    }
                });
                ctx.waitTick();
            }
            ctx.waitTicks(25);
            System.out.println("[gametest] voice frames recorded: " + net.evadeclient.replay.ReplayVoice.framesRecorded);
            saved = ctx.computeOnClient(c -> ReplayRecorder.save());
            check(saved != null, "save replay");
            for (int i = 0; i < 100 && !(Files.exists(saved)); i++) ctx.waitTicks(5);
            check(Files.exists(saved), "replay file written: " + saved.getFileName());
        }
        ctx.waitTicks(10);
        ReplayFile.Meta meta;
        try { meta = ReplayFile.readMeta(saved); } catch (Exception e) { throw new AssertionError(e); }
        long size = saved.toFile().length();
        check(meta.endTick - meta.startTick >= 90 && meta.markers.size() == 1 && meta.markers.get(0).label().equals("Gold block"),
                "replay meta: " + (meta.endTick - meta.startTick) + " ticks kept, marker \"" + (meta.markers.isEmpty() ? "-" : meta.markers.get(0).label()) + "\", " + size / 1024 + " KB");

        // open it from the title screen
        ctx.runOnClient(c -> {
            try { ReplayPlayer.open(saved, new TitleScreen()); } catch (Exception e) { throw new RuntimeException(e); }
        });
        ctx.waitFor(c -> ReplayPlayer.active() && c.level != null && !ReplayPlayer.current().seeking() && c.screen == null, 20 * 60);
        ctx.waitTicks(20);
        System.out.println("[gametest] replay: " + ctx.computeOnClient(c -> ReplayPlayer.current().stats() + ", tick " + ReplayPlayer.current().tick()
                + ", camera at " + c.player.blockPosition().toShortString() + ", chunks " + c.level.getChunkSource().getLoadedChunksCount() + ", block at a: " + c.level.getBlockState(a)));
        check(ctx.computeOnClient(c -> c.level.getBlockState(a).is(Blocks.GOLD_BLOCK)), "replay rebuilds the world as it was when recording started (gold block built before)");
        check(ctx.computeOnClient(c -> !c.level.getBlockState(b).is(Blocks.DIAMOND_BLOCK)), "…and the diamond block placed later isn't yet");
        int zombies = ctx.computeOnClient(c -> c.level.getEntities(EntityType.ZOMBIE, c.player.getBoundingBox().inflate(64), e -> true).size());
        check(zombies == 1, "the zombie is back (" + zombies + ")");
        String selfInfo = ctx.computeOnClient(c -> {
            RemotePlayer self = ReplayPlayer.current().self();
            return self == null ? "missing" : self.getName().getString() + " at " + self.blockPosition().toShortString();
        });
        check(!selfInfo.equals("missing") && ctx.computeOnClient(c -> ReplayPlayer.current().self().distanceToSqr(0.5, -60, 0.5) < 4),
                "the recorded player is shown where they stood (" + selfInfo + ")");
        check(ctx.computeOnClient(c -> c.gameMode.getPlayerMode() == GameType.SPECTATOR && c.player.getId() == ReplayPlayer.CAMERA_ID),
                "you watch as a separate spectator camera");
        ctx.takeScreenshot("evade-replay-start");

        // play it: the player moves and the diamond block appears
        ctx.runOnClient(c -> ReplayPlayer.current().setPlaying(true));
        ctx.waitFor(c -> c.level != null && c.level.getBlockState(b).is(Blocks.DIAMOND_BLOCK), 20 * 20);
        check(true, "playing: the diamond block appears when it was placed");
        boolean moved = ctx.computeOnClient(c -> ReplayPlayer.current().self() != null && ReplayPlayer.current().self().distanceToSqr(6.5, -60, -3.5) < 6);
        check(moved, "playing: the recorded player moved to where they teleported");
        ctx.runOnClient(c -> ReplayPlayer.current().setPlaying(false));

        // seek back to the start (reloads and fast-forwards), then forward again
        ctx.runOnClient(c -> ReplayPlayer.current().seek(ReplayPlayer.current().startTick()));
        ctx.waitFor(c -> ReplayPlayer.active() && c.level != null && !ReplayPlayer.current().seeking() && c.screen == null, 20 * 60);
        ctx.waitTicks(5);
        check(ctx.computeOnClient(c -> c.level.getBlockState(a).is(Blocks.GOLD_BLOCK) && !c.level.getBlockState(b).is(Blocks.DIAMOND_BLOCK)),
                "seeking back rebuilds the earlier moment");
        int endTick = ctx.computeOnClient(c -> ReplayPlayer.current().endTick());
        ctx.runOnClient(c -> ReplayPlayer.current().seek(endTick - 5));
        ctx.waitFor(c -> ReplayPlayer.active() && !ReplayPlayer.current().seeking(), 20 * 60);
        ctx.waitTicks(5);
        check(ctx.computeOnClient(c -> c.level.getBlockState(b).is(Blocks.DIAMOND_BLOCK)), "seeking forward fast-forwards to the end");

        // green screen
        ctx.runOnClient(c -> {
            var p = ReplayPlayer.current();
            p.project.scene.greenScreen = true;
            c.player.snapTo(0.5, -50, 0.5, 0, -60);
        });
        ctx.waitTicks(5);
        Path shot = ctx.takeScreenshot("evade-replay-greenscreen");
        double green = greenShare(shot);
        check(green > 0.3, String.format("green screen: the sky is pure green (%.0f%% of the frame)", green * 100));
        ctx.runOnClient(c -> ReplayPlayer.current().project.scene.greenScreen = false);

        // a camera path, rendered to video
        double[][] normalSpan = new double[1][];
        Path[] normalSpanVideo = new Path[1];
        int start = ctx.computeOnClient(c -> ReplayPlayer.current().startTick());
        ctx.runOnClient(c -> {
            var p = ReplayPlayer.current();
            p.project.camera.clear();
            p.project.camera.add(new ReplayProject.CamKey(start + 10, -6, -56, -6, -45, 25, 0, 70));
            p.project.camera.add(new ReplayProject.CamKey(start + 40, 8, -55, -2, 60, 20, 10, 60));
            p.project.camera.add(new ReplayProject.CamKey(start + 70, 2, -52, 12, 180, 35, 0, 80));
            p.project.render.width = 640;
            p.project.render.height = 360;
            p.project.render.fps = 30;
            p.project.render.from = -1;
            p.project.render.to = -1;
            ReplayRender.start();
        });
        ctx.waitFor(c -> !ReplayRender.rendering(), 20 * 300);
        Path video = ReplayRender.lastResult;
        check(video != null && Files.exists(video), "render finished: " + (video == null ? ReplayRender.lastError : video.getFileName()));
        try {
            // ffprobe gives the stored size (H.264 pads to 16 internally) and counts every frame
            Process pr = new ProcessBuilder("ffprobe", "-v", "error", "-count_frames", "-select_streams", "v:0", "-show_entries",
                    "stream=width,height,nb_read_frames", "-of", "csv=p=0", video.toString()).redirectErrorStream(true).start();
            String[] f = new String(pr.getInputStream().readAllBytes()).trim().split(",");
            pr.waitFor();
            int w = Integer.parseInt(f[0]), h = Integer.parseInt(f[1]), frames = Integer.parseInt(f[2]);
            // 60 ticks of path = 3 s at 30 fps
            check(w == 640 && h == 360 && Math.abs(frames - 90) <= 3, "render: " + frames + " frames at " + w + "x" + h + " (3 s at 30 fps), whatever the window size");

            // the sound: an AAC track as long as the video, with the explosion where it happened (it reaches the client a
            // tick or two after the command; the zombie is silent)
            Process pa = new ProcessBuilder("ffprobe", "-v", "error", "-select_streams", "a:0", "-show_entries",
                    "stream=codec_name,sample_rate,channels,duration", "-of", "csv=p=0", video.toString()).redirectErrorStream(true).start();
            String[] au = new String(pa.getInputStream().readAllBytes()).trim().split(",");
            pa.waitFor();
            check(au.length >= 4 && au[0].equals("aac") && au[1].equals("48000") && au[2].equals("2") && Math.abs(Double.parseDouble(au[3]) - 3.0) < 0.1,
                    "render sound: " + String.join(" ", au) + " (AAC, 48 kHz stereo, 3 s)");
            Process ps = new ProcessBuilder("ffmpeg", "-hide_banner", "-i", video.toString(), "-map", "0:a", "-af", "silencedetect=n=-20dB:d=0.05",
                    "-f", "null", "-").redirectErrorStream(true).start();
            String log = new String(ps.getInputStream().readAllBytes());
            ps.waitFor();
            var m = java.util.regex.Pattern.compile("silence_end: ([0-9.]+)").matcher(log);
            double heard = m.find() ? Double.parseDouble(m.group(1)) : -1;
            double expected = (soundAt - 10) / 20.0;
            check(ReplayRender.lastAudioPeak > 3000 && heard >= expected - 0.05 && heard <= expected + 0.25,
                    String.format(java.util.Locale.ROOT, "render sound in sync: the explosion starts at %.2f s (expected %.2f s), peak %d",
                            heard, expected, ReplayRender.lastAudioPeak));

            // the voice: loud at 3 kHz from when it was said (plus the short start-up cushion), quiet there before
            System.out.println("[gametest] modules on: " + ctx.computeOnClient(c -> net.evadeclient.EvadeClient.modules.all().stream().filter(net.evadeclient.module.Module::isEnabled).map(net.evadeclient.module.Module::getName).toList()));
            System.out.println("[gametest] voice frames played: " + net.evadeclient.replay.ReplayVoice.framesPlayed + ", last: " + net.evadeclient.replay.ReplayVoice.lastSpeaker);
            double said = (voiceAt - 10) / 20.0;
            double before = bandLevel(video, said - 0.45, 0.35, 3000), during = bandLevel(video, said + 0.1, 0.35, 3000);
            check(during - before > 15, String.format(java.util.Locale.ROOT,
                    "voice chat in the render: the recorded voice is heard at %.2f s (%.0f dB at 3 kHz, %.0f dB just before)", said, during, before));
            normalSpan[0] = loudSpan(video);
            normalSpanVideo[0] = video;
        } catch (AssertionError e) {
            throw e;
        } catch (Exception e) {
            throw new AssertionError("render: can't read the video: " + e);
        }

        // slow motion: the same explosion rendered at half speed lasts about twice as long (pitched down, like tape)
        ctx.runOnClient(c -> {
            var p = ReplayPlayer.current();
            p.project.speeds.clear();
            p.project.speeds.add(new ReplayProject.SpeedKey(start, 0.5));
            p.project.render.from = start + soundAt - 4;
            p.project.render.to = start + soundAt + 56;
            Notifications.push("Render done", "The render before this one", true); // still up when the next render starts
            ReplayRender.start();
        });
        ctx.waitTicks(3);
        check(ctx.computeOnClient(c -> ReplayRender.rendering() && Notifications.cardsForTest().isEmpty()), "a notification on the screen stays out of the video");
        ctx.waitFor(c -> !ReplayRender.rendering(), 20 * 300);
        Path slow = ReplayRender.lastResult;
        check(slow != null, "slow-motion render finished: " + (slow == null ? ReplayRender.lastError : slow.getFileName()));
        try {
            // from the explosion's start: 1.1 s at normal speed (before the voice) against 2.2 s at half speed
            double normalOn = normalSpan[0][0], slowOn = loudSpan(slow)[0];
            double tNormal = halfEnergyTime(normalSpanVideo[0], normalOn - 0.05, 1.1), tSlow = halfEnergyTime(slow, slowOn - 0.1, 2.2);
            double ratio = tSlow / Math.max(0.001, tNormal);
            check(ratio > 1.7 && ratio < 2.3, String.format(java.util.Locale.ROOT,
                    "slow-motion sound: at half speed the explosion is stretched x%.2f (half its energy after %.2f s instead of %.2f s)", ratio, tSlow, tNormal));
        } catch (AssertionError e) {
            throw e;
        } catch (Exception e) {
            throw new AssertionError("slow-motion render: can't read the video: " + e);
        }
        ctx.runOnClient(c -> {
            var p = ReplayPlayer.current();
            p.project.speeds.clear();
            p.project.render.from = -1;
            p.project.render.to = -1;
        });

        extras(ctx, start);

        // the free camera flies at normal speed even when the replay runs at a quarter
        ctx.runOnClient(c -> { var p = ReplayPlayer.current(); p.seek(p.startTick()); });
        ctx.waitFor(c -> !ReplayPlayer.current().seeking() && c.screen == null, 20 * 60);
        ctx.runOnClient(c -> ReplayPlayer.current().project.previewPath = false); // flying freely, not along the camera path
        double normal = flySpeed(ctx, 1, 24), quarter = flySpeed(ctx, 0.25, 6);
        check(quarter > 0.7 * normal && quarter < 1.4 * normal, String.format(java.util.Locale.ROOT,
                "free camera at 0.25x replay speed flies at %.1f blocks/s, like at normal speed (%.1f blocks/s)", quarter, normal));

        // player POV: watch through the recorded player's eyes (V), render from there, then back to the free camera
        ctx.runOnClient(c -> { var p = ReplayPlayer.current(); p.seek(p.startTick() + 40); });
        ctx.waitFor(c -> !ReplayPlayer.current().seeking() && c.screen == null, 20 * 60);
        String view = ctx.computeOnClient(c -> net.evadeclient.replay.ReplayOverrides.cyclePov(ReplayPlayer.current()));
        ctx.runOnClient(c -> ReplayPlayer.current().setPlaying(true));
        ctx.waitTicks(10);
        ctx.runOnClient(c -> ReplayPlayer.current().setPlaying(false));
        ctx.waitTicks(3);
        String pov = ctx.computeOnClient(c -> {
            var p = ReplayPlayer.current();
            var self = p.self();
            var cam = c.gameRenderer.getMainCamera();
            double off = cam.position().distanceTo(self.getEyePosition());
            float turn = Math.abs(net.minecraft.util.Mth.wrapDegrees(cam.yRot() - self.getYRot()));
            return (c.getCameraEntity() == self) + "," + off + "," + turn;
        });
        ctx.takeScreenshot("evade-replay-pov");
        String[] pv = pov.split(",");
        check(pv[0].equals("true") && Double.parseDouble(pv[1]) < 0.5 && Double.parseDouble(pv[2]) < 5,
                String.format(java.util.Locale.ROOT, "player POV: \"%s\" puts the camera at their eyes (%.2f blocks off) facing their way (%.1f° off)",
                        view, Double.parseDouble(pv[1]), Double.parseDouble(pv[2])));
        String hands = ctx.computeOnClient(c -> (net.evadeclient.replay.ReplayOverrides.povPlayer() != null) + ","
                + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(c.player.getMainHandItem().getItem()));
        check(hands.equals("true,minecraft:diamond_sword"), "player POV shows their first-person hand holding what they held (" + hands + ")");
        ctx.runOnClient(c -> {
            var p = ReplayPlayer.current();
            p.project.render.from = p.startTick() + 20;
            p.project.render.to = p.startTick() + 40;
            ReplayRender.start();
        });
        ctx.waitFor(c -> !ReplayRender.rendering(), 20 * 300);
        Path povVideo = ReplayRender.lastResult;
        check(povVideo != null && ReplayRender.lastError == null, "player POV render: " + (povVideo == null ? ReplayRender.lastError : povVideo.getFileName()));
        String back = ctx.computeOnClient(c -> net.evadeclient.replay.ReplayOverrides.cyclePov(ReplayPlayer.current()));
        ctx.waitTicks(2);
        check(back.equals("Free camera") && ctx.computeOnClient(c -> c.getCameraEntity() == c.player), "V again goes back to the free camera");
        check(ctx.computeOnClient(c -> c.player.getMainHandItem().isEmpty()), "leaving POV puts the camera's hands away again");

        // track entity: the camera rides along with the recorded player at a fixed offset, also through their teleport
        ctx.runOnClient(c -> { var p = ReplayPlayer.current(); p.project.previewPath = false; p.seek(p.startTick() + 5); });
        ctx.waitFor(c -> !ReplayPlayer.current().seeking() && c.screen == null, 20 * 60);
        ctx.runOnClient(c -> {
            var p = ReplayPlayer.current();
            c.player.snapTo(p.self().getX() + 3, p.self().getY() + 2, p.self().getZ() - 3, 0, 20);
            net.evadeclient.replay.ReplayOverrides.follow(p.project, p.self());
        });
        ctx.waitTicks(3);
        java.util.function.Function<net.minecraft.client.Minecraft, double[]> offset = c -> {
            var self = ReplayPlayer.current().self();
            var eye = c.player.getEyePosition();
            return new double[]{eye.x - self.getX(), eye.y - self.getY(), eye.z - self.getZ(), self.getX(), self.getZ()};
        };
        double[] o1 = ctx.computeOnClient(offset::apply);
        ctx.runOnClient(c -> ReplayPlayer.current().setPlaying(true));
        ctx.waitTicks(40);
        ctx.runOnClient(c -> ReplayPlayer.current().setPlaying(false));
        ctx.waitTicks(3);
        double[] o2 = ctx.computeOnClient(offset::apply);
        double drift = Math.sqrt(Math.pow(o2[0] - o1[0], 2) + Math.pow(o2[1] - o1[1], 2) + Math.pow(o2[2] - o1[2], 2));
        double travelled = Math.hypot(o2[3] - o1[3], o2[4] - o1[4]);
        ctx.runOnClient(c -> ReplayPlayer.current().project.follow = "");
        check(travelled > 3 && drift < 0.3, String.format(java.util.Locale.ROOT,
                "follow camera: the player moved %.1f blocks and the camera kept its offset (%.2f blocks off)", travelled, drift));

        // time-of-day keyframes: halfway between morning (1000) and night (13000) the sky is at midday (7000)
        ctx.runOnClient(c -> {
            var p = ReplayPlayer.current();
            p.project.scene.timeKeys.clear();
            p.project.scene.timeKeys.add(new ReplayProject.TimeKey(p.startTick(), 1000));
            p.project.scene.timeKeys.add(new ReplayProject.TimeKey(p.startTick() + 60, 13000));
            p.seek(p.startTick() + 30);
        });
        ctx.waitFor(c -> !ReplayPlayer.current().seeking() && c.screen == null, 20 * 60);
        ctx.waitTicks(3);
        long midday = ctx.computeOnClient(c -> c.level.getDayTime() % 24000);
        ctx.runOnClient(c -> ReplayPlayer.current().project.scene.timeKeys.clear());
        check(Math.abs(midday - 7000) < 400, "time-of-day keyframes: halfway from morning to night the sky shows " + midday + " (7000 expected)");

        // HUD mods in the replay: one hidden is no longer drawn while the others still are
        String drawnName = ctx.computeOnClient(c -> {
            for (var m : net.evadeclient.EvadeClient.modules.hudElements()) if (m.isEnabled()) return m.getName();
            return null;
        });
        check(drawnName != null, "a HUD mod is on to test with (" + drawnName + ")");
        java.util.function.Supplier<java.util.Set<String>> drawn = () -> {
            ctx.runOnClient(c -> net.evadeclient.module.HudElementModule.STYLE_PROBE = new java.util.concurrent.ConcurrentHashMap<>());
            ctx.waitTicks(3);
            return ctx.computeOnClient(c -> {
                var seen = new java.util.HashSet<>(net.evadeclient.module.HudElementModule.STYLE_PROBE.keySet());
                net.evadeclient.module.HudElementModule.STYLE_PROBE = null;
                return seen;
            });
        };
        var before = drawn.get();
        ctx.runOnClient(c -> ReplayPlayer.current().project.scene.hiddenHud.add(drawnName));
        var after = drawn.get();
        ctx.runOnClient(c -> c.setScreen(new net.evadeclient.replay.ReplayHudScreen(null, ReplayPlayer.current().project)));
        ctx.waitTicks(5);
        double early = edgeLight(ctx.takeScreenshot("evade-replay-hud-mods"));
        ctx.waitTicks(30);
        double late = edgeLight(ctx.takeScreenshot("evade-replay-hud-mods-later"));
        check(late > early * 0.8 && late > 8, String.format(java.util.Locale.ROOT, "a menu in a replay shows the dimmed world behind it, not black (%.1f, 1.5 s later %.1f)", early, late));
        ctx.runOnClient(c -> { c.setScreen(null); ReplayPlayer.current().project.scene.hiddenHud.clear(); });
        var restored = drawn.get();
        check(before.contains(drawnName) && !after.contains(drawnName) && after.size() == before.size() - 1 && restored.contains(drawnName),
                "HUD mods in the replay: hiding \"" + drawnName + "\" takes only it off the screen (" + before.size() + " drawn, then " + after.size() + "), and it comes back");
        ctx.runOnClient(c -> { var p = ReplayPlayer.current(); p.project.render.from = -1; p.project.render.to = -1; });

        // the editor's three tabs
        ctx.runOnClient(c -> { ReplayPlayer.current().seek(ReplayPlayer.current().startTick() + 40); });
        ctx.waitFor(c -> !ReplayPlayer.current().seeking() && c.screen == null, 20 * 60);
        for (String tab : new String[]{"Camera", "Scene", "Render"}) {
            ctx.runOnClient(c -> { net.evadeclient.replay.ReplayEditorScreen.showTab(tab); c.setScreen(new net.evadeclient.replay.ReplayEditorScreen()); });
            ctx.waitTicks(5);
            ctx.takeScreenshot("evade-replay-editor-" + tab.toLowerCase());
        }
        ctx.runOnClient(c -> c.setScreen(null));

        // leave
        ctx.runOnClient(c -> ReplayPlayer.current().close());
        ctx.waitFor(c -> c.level == null && !ReplayPlayer.active(), 20 * 30);
        check(true, "leaving the replay returns to the menu");
        ctx.runOnClient(c -> c.setScreen(new net.evadeclient.replay.ReplayBrowserScreen(new TitleScreen())));
        ctx.waitTicks(5);
        ctx.takeScreenshot("evade-replay-browser");
        ctx.runOnClient(c -> c.setScreen(new TitleScreen()));
        multiplayer(ctx);
    }

    /** On a real server (over the network, compressed, with the configuration phase): record, leave (auto-save), replay. */
    static void multiplayer(ClientGameTestContext ctx) {
        Path before = ReplayRecorder.lastSaved;
        try (var server = ctx.worldBuilder().createServer(); var conn = server.connect()) {
            conn.getClientWorld().waitForChunksRender();
            server.runCommand("gamerule doDaylightCycle false");
            server.runCommand("op Player0");
            server.runCommand("setblock 2 -60 2 minecraft:emerald_block");
            server.runCommand("summon minecraft:skeleton 0 -60 5 {NoAI:1b,PersistenceRequired:1b}");
            ctx.waitTicks(20);
            check(ctx.computeOnClient(c -> ReplayRecorder.active()), "multiplayer: capture runs on a real server connection");
            ctx.runOnClient(c -> ReplayRecorder.start());
            ctx.waitTicks(10);
            server.runCommand("setblock -2 -60 2 minecraft:lapis_block");
            ctx.waitTicks(40);
        } // leaving saves the recording ("Save When Leaving")
        for (int i = 0; i < 100 && (ReplayRecorder.lastSaved == before || !Files.exists(ReplayRecorder.lastSaved)); i++) ctx.waitTicks(5);
        Path saved = ReplayRecorder.lastSaved;
        check(saved != before && Files.exists(saved), "multiplayer: leaving the server saved the replay (" + (saved == null ? "-" : saved.getFileName()) + ")");
        ctx.runOnClient(c -> { try { ReplayPlayer.open(saved, new TitleScreen()); } catch (Exception e) { throw new RuntimeException(e); } });
        ctx.waitFor(c -> ReplayPlayer.active() && c.level != null && !ReplayPlayer.current().seeking() && c.screen == null, 20 * 60);
        ctx.waitTicks(10);
        boolean emerald = ctx.computeOnClient(c -> c.level.getBlockState(new BlockPos(2, -60, 2)).is(Blocks.EMERALD_BLOCK));
        int skeletons = ctx.computeOnClient(c -> c.level.getEntities(EntityType.SKELETON, c.player.getBoundingBox().inflate(64), e -> true).size());
        check(emerald && skeletons == 1 && ctx.computeOnClient(c -> ReplayPlayer.current().self() != null),
                "multiplayer replay: world, mob and player are back (" + ctx.computeOnClient(c -> ReplayPlayer.current().stats()) + ")");
        ctx.runOnClient(c -> ReplayPlayer.current().setPlaying(true));
        ctx.waitFor(c -> c.level != null && c.level.getBlockState(new BlockPos(-2, -60, 2)).is(Blocks.LAPIS_BLOCK), 20 * 20);
        check(true, "multiplayer replay plays: the block placed while recording appears");
        ctx.runOnClient(c -> ReplayPlayer.current().close());
        ctx.waitFor(c -> c.level == null && !ReplayPlayer.active(), 20 * 30);
    }

    /** The mean brightness (0-255) of a strip along the top of a screenshot. */
    static double edgeLight(Path png) {
        try {
            var im = javax.imageio.ImageIO.read(png.toFile());
            long sum = 0;
            int h = Math.max(4, im.getHeight() / 40), n = 0;
            for (int y = 0; y < h; y++) for (int x = 0; x < im.getWidth(); x += 3, n++) {
                int c = im.getRGB(x, y);
                sum += ((c >> 16 & 255) + (c >> 8 & 255) + (c & 255)) / 3;
            }
            return sum / (double) n;
        } catch (java.io.IOException e) {
            throw new AssertionError("can't read " + png, e);
        }
    }

    /** ReplayMod-style extras: image sequence + depth map, 360° and VR 3D 360°, ambient lighting. */
    private static void extras(ClientGameTestContext ctx, int start) {
        // an image sequence with a depth map: one PNG per frame, the sound as a WAV, and a depth PNG for every frame
        ctx.runOnClient(c -> {
            var r = ReplayPlayer.current().project.render;
            r.width = 320; r.height = 180; r.fps = 30;
            r.from = start + 10; r.to = start + 30;
            r.format = "png"; r.depth = true;
            ReplayRender.start();
            // what an earlier picture of another width leaves behind (the game never resets it); a wider one would write
            // past the end of the depth map's memory and crash the game now or later, a narrower one only spoils the picture
            //#if MC26
            //#else
            org.lwjgl.opengl.GL11.glPixelStorei(org.lwjgl.opengl.GL12.GL_PACK_ROW_LENGTH, 1);
            //#endif
        });
        ctx.waitFor(c -> !ReplayRender.rendering(), 20 * 300);
        Path seq = ReplayRender.lastResult, depth = ReplayRender.lastDepth;
        check(seq != null && Files.isDirectory(seq), "image sequence render: " + (seq == null ? ReplayRender.lastError : seq.getFileName()));
        try {
            long frames, depths;
            try (var l = Files.list(seq)) { frames = l.filter(f -> f.getFileName().toString().matches("frame_\\d{6}\\.png")).count(); }
            check(Math.abs(frames - 30) <= 2 && Files.size(seq.resolve("sound.wav")) > 1000,
                    "image sequence: " + frames + " PNGs for 1 s at 30 fps, and the sound as sound.wav");
            var first = javax.imageio.ImageIO.read(seq.resolve("frame_000001.png").toFile());
            check(first.getWidth() == 320 && first.getHeight() == 180, "image sequence frames are 320x180: " + first.getWidth() + "x" + first.getHeight());
            check(depth != null && Files.isDirectory(depth), "depth map saved: " + (depth == null ? "none" : depth.getFileName()));
            try (var l = Files.list(depth)) { depths = l.filter(f -> f.getFileName().toString().matches("depth_\\d{6}\\.png")).count(); }
            check(depths == frames, "a depth frame for every picture frame (" + depths + " / " + frames + ")");
            var d = javax.imageio.ImageIO.read(depth.resolve("depth_000010.png").toFile());
            var raster = d.getRaster();
            var firstDepth = javax.imageio.ImageIO.read(depth.resolve("depth_000001.png").toFile()).getRaster();
            var secondDepth = javax.imageio.ImageIO.read(depth.resolve("depth_000002.png").toFile()).getRaster();
            double apart = 0;
            for (int y = 0; y < 180; y += 3) apart += Math.abs(rowMean(firstDepth, y) - rowMean(secondDepth, y)) / 60;
            check(apart < 1500, String.format(java.util.Locale.ROOT,
                    "depth map: the first picture is whole, whatever size was read off the screen before (%.0f apart from the second)", apart));
            int near = 0, sky = 0, n = 0, min = 65535, max = 0;
            for (int y = 0; y < d.getHeight(); y += 2) for (int x = 0; x < d.getWidth(); x += 2) {
                int v = raster.getSample(x, y, 0);
                n++;
                if (v == 0) sky++; else if (v > 40000) near++;
                min = Math.min(min, v); max = Math.max(max, v);
            }
            check(d.getColorModel().getComponentSize(0) == 16 && d.getWidth() == 320 && near > n / 20 && max - min > 20000,
                    String.format(java.util.Locale.ROOT, "depth map: 16-bit, near ground bright (%d%% of it), far/sky dark (%d%%), range %d..%d",
                            near * 100 / n, sky * 100 / n, min, max));
            // the top of the picture is further away than the bottom (camera looks down at the ground)
            check(rowMean(raster, d.getHeight() / 6) < rowMean(raster, d.getHeight() * 5 / 6),
                    "depth map: the ground at the bottom of the picture is nearer (brighter) than the top");
        } catch (AssertionError e) {
            throw e;
        } catch (Exception e) {
            throw new AssertionError("image sequence / depth: can't read the files: " + e);
        }

        // 360°: 1024x512 equirectangular, tagged as 360°; sky (green screen) at the top, ground at the bottom
        ctx.runOnClient(c -> {
            var p = ReplayPlayer.current();
            var r = p.project.render;
            r.format = "mp4"; r.depth = false;
            r.projection = "360"; r.width = 1024; r.height = 512;
            r.from = start + 10; r.to = start + 20;
            p.project.scene.greenScreen = true;
            ReplayRender.start();
        });
        ctx.waitFor(c -> !ReplayRender.rendering(), 20 * 300);
        Path sphere = ReplayRender.lastResult;
        check(sphere != null && ReplayRender.lastError == null, "360° render: " + (sphere == null ? ReplayRender.lastError : sphere.getFileName()));
        try {
            String probe = probe(sphere);
            check(probe.contains("width=1024") && probe.contains("height=512") && probe.contains("projection=equirectangular"),
                    "360° video is 1024x512 and marked equirectangular 360° (" + probe.replace('\n', ' ').trim() + ")");
            Path frame = frameAt(sphere, 0.25);
            var img = javax.imageio.ImageIO.read(frame.toFile());
            double top = greenBand(img, 0, img.getHeight() / 8), bottom = greenBand(img, img.getHeight() * 7 / 8, img.getHeight());
            check(top > 0.9 && bottom < 0.1, String.format(java.util.Locale.ROOT,
                    "360° frame: sky all round the top (%.0f%% green screen), ground all round the bottom (%.0f%%)", top * 100, bottom * 100));
            // no gaps or doubled strips where the cube's faces meet: the horizon is continuous across the seams
            double seam = 0, inside = 0;
            int[] seams = {128, 384, 640, 896};
            for (int sx : seams) { seam += columnDiff(img, sx - 1, sx); inside += columnDiff(img, sx + 20, sx + 21); }
            check(seam < inside * 2.5 + 6, String.format(java.util.Locale.ROOT,
                    "360° frame: no visible seams where the cube's faces meet (%.1f across seams, %.1f elsewhere)", seam / 4, inside / 4));
        } catch (AssertionError e) {
            throw e;
        } catch (Exception e) {
            throw new AssertionError("360° render: can't read the video: " + e);
        }

        // VR 3D 360°: left eye on top, right eye below, both marked; the two eyes see nearly the same picture
        ctx.runOnClient(c -> {
            var r = ReplayPlayer.current().project.render;
            r.projection = "360-3d";
            ReplayRender.start();
        });
        ctx.waitFor(c -> !ReplayRender.rendering(), 20 * 300);
        Path vr = ReplayRender.lastResult;
        check(vr != null && ReplayRender.lastError == null, "VR 3D 360° render: " + (vr == null ? ReplayRender.lastError : vr.getFileName()));
        try {
            String probe = probe(vr);
            check(probe.contains("width=1024") && probe.contains("height=1024") && probe.contains("top and bottom"),
                    "VR 3D video is 1024x1024, marked 360° top-and-bottom stereo (" + probe.replace('\n', ' ').trim() + ")");
            var img = javax.imageio.ImageIO.read(frameAt(vr, 0.25).toFile());
            double diff = 0;
            int n = 0;
            for (int y = 64; y < 448; y += 4) for (int x = 0; x < 1024; x += 4) {
                int t = img.getRGB(x, y), b = img.getRGB(x, y + 512);
                diff += Math.abs(((t >> 8) & 255) - ((b >> 8) & 255));
                n++;
            }
            check(diff / n < 25, String.format(java.util.Locale.ROOT, "VR 3D: the two eyes show the same scene (%.1f apart on average)", diff / n));
        } catch (AssertionError e) {
            throw e;
        } catch (Exception e) {
            throw new AssertionError("VR 3D render: can't read the video: " + e);
        }
        ctx.runOnClient(c -> {
            var p = ReplayPlayer.current();
            var r = p.project.render;
            r.projection = "flat"; r.width = 640; r.height = 360; r.from = -1; r.to = -1;
            p.project.scene.greenScreen = false;
        });
        check(ctx.computeOnClient(c -> Math.abs(c.player.getXRot()) < 89.5f && c.getCameraEntity() == c.player),
                "after a 360° render the camera is level and free again");

        // ambient lighting: at midnight the replay is far brighter with it on
        ctx.runOnClient(c -> {
            var p = ReplayPlayer.current();
            p.project.previewPath = false;
            p.project.scene.timeOfDay = 18000;
            p.seek(start + 30);
        });
        ctx.waitFor(c -> !ReplayPlayer.current().seeking() && c.screen == null, 20 * 60);
        ctx.waitTicks(10);
        double dark = brightness(ctx.takeScreenshot("evade-replay-midnight"));
        ctx.runOnClient(c -> ReplayPlayer.current().project.scene.ambientLight = true);
        ctx.waitTicks(40);
        double lit = brightness(ctx.takeScreenshot("evade-replay-ambient-light"));
        ctx.runOnClient(c -> { var p = ReplayPlayer.current(); p.project.scene.ambientLight = false; p.project.scene.timeOfDay = -1; });
        ctx.waitTicks(40);
        check(lit > dark * 1.6 && lit - dark > 25, String.format(java.util.Locale.ROOT,
                "ambient lighting: at midnight the picture is lit up (brightness %.0f, %.0f without)", lit, dark));
    }

    private static double rowMean(java.awt.image.Raster r, int y) {
        double s = 0;
        for (int x = 0; x < r.getWidth(); x++) s += r.getSample(x, y, 0);
        return s / r.getWidth();
    }

    private static String probe(Path video) throws Exception {
        Process p = new ProcessBuilder("ffprobe", "-v", "error", "-select_streams", "v:0", "-show_streams", video.toString())
                .redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes());
        p.waitFor();
        StringBuilder keep = new StringBuilder();
        for (String l : out.split("\n")) if (l.startsWith("width=") || l.startsWith("height=") || l.startsWith("projection=") || l.startsWith("type=")) keep.append(l).append('\n');
        return keep.toString();
    }

    private static Path frameAt(Path video, double at) throws Exception {
        Path png = Files.createTempFile("evade-frame", ".png");
        Process p = new ProcessBuilder("ffmpeg", "-v", "error", "-y", "-ss", String.valueOf(at), "-i", video.toString(), "-frames:v", "1", png.toString())
                .redirectErrorStream(true).start();
        p.getInputStream().readAllBytes();
        p.waitFor();
        return png;
    }

    private static double greenBand(java.awt.image.BufferedImage img, int y0, int y1) {
        int green = 0, n = 0;
        for (int y = y0; y < y1; y += 2) for (int x = 0; x < img.getWidth(); x += 2) {
            int c = img.getRGB(x, y);
            n++;
            if (((c >> 8) & 255) > 200 && ((c >> 16) & 255) < 60 && (c & 255) < 60) green++;
        }
        return green / (double) Math.max(1, n);
    }

    private static double columnDiff(java.awt.image.BufferedImage img, int x0, int x1) {
        double d = 0;
        for (int y = 0; y < img.getHeight(); y++) {
            int a = img.getRGB(x0, y), b = img.getRGB(x1, y);
            d += Math.abs(((a >> 16) & 255) - ((b >> 16) & 255)) + Math.abs(((a >> 8) & 255) - ((b >> 8) & 255)) + Math.abs((a & 255) - (b & 255));
        }
        return d / img.getHeight();
    }

    private static double brightness(Path png) {
        try {
            var img = javax.imageio.ImageIO.read(png.toFile());
            double s = 0;
            int n = 0;
            // the ground only (the sky isn't lit by light levels): below the horizon, left of the toasts, above the playback bar
            for (int y = img.getHeight() * 11 / 20; y < img.getHeight() * 3 / 4; y += 3) for (int x = img.getWidth() / 5; x < img.getWidth() / 2; x += 3) {
                int c = img.getRGB(x, y);
                s += 0.299 * ((c >> 16) & 255) + 0.587 * ((c >> 8) & 255) + 0.114 * (c & 255);
                n++;
            }
            return s / Math.max(1, n);
        } catch (Exception e) {
            return 0;
        }
    }

    private static double greenShare(Path png) {
        try {
            var img = javax.imageio.ImageIO.read(png.toFile());
            int green = 0, n = 0;
            for (int y = 0; y < img.getHeight() / 2; y += 4) for (int x = 0; x < img.getWidth(); x += 4) {
                int c = img.getRGB(x, y);
                n++;
                if (((c >> 8) & 255) > 240 && ((c >> 16) & 255) < 20 && (c & 255) < 20) green++;
            }
            return green / (double) Math.max(1, n);
        } catch (Exception e) {
            return 0;
        }
    }
}
