package net.evadeclient.gametest;

import com.google.gson.JsonParser;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.TreeSet;

/**
 * {@code -Devade.mixinaudit=true}: loads every game class Evade changes, says which ones fail and why, and quits before
 * the window opens. The quick check after porting to another Minecraft version (one run lists every broken hook, where a
 * normal start stops at the first).
 */
public final class MixinAudit implements PreLaunchEntrypoint {
    private static byte[] read(String name) throws IOException {
        try (var in = MixinAudit.class.getClassLoader().getResourceAsStream(name)) {
            if (in == null) throw new IOException("missing " + name);
            return in.readAllBytes();
        }
    }

    @Override
    public void onPreLaunch() {
        if (!Boolean.getBoolean("evade.mixinaudit")) return;
        int failed = 0;
        TreeSet<String> targets = new TreeSet<>();
        try {
            var o = JsonParser.parseString(new String(read("evade.mixins.json"), StandardCharsets.UTF_8)).getAsJsonObject();
            for (var e : o.getAsJsonArray("client")) {
                ClassNode c = new ClassNode();
                new ClassReader(read("net/evadeclient/mixin/" + e.getAsString() + ".class")).accept(c, ClassReader.SKIP_CODE);
                for (AnnotationNode a : c.invisibleAnnotations) {
                    if (!a.desc.endsWith("/Mixin;")) continue;
                    for (int i = 0; i < a.values.size(); i += 2)
                        if (a.values.get(i + 1) instanceof List<?> l) for (Object t : l)
                            targets.add(t instanceof org.objectweb.asm.Type y ? y.getClassName() : t.toString().replace('/', '.'));
                }
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        for (String t : targets) {
            try {
                Class.forName(t, false, MixinAudit.class.getClassLoader());
            } catch (Throwable e) {
                failed++;
                Throwable root = e;
                while (root.getCause() != null) root = root.getCause();
                System.out.println("[mixinaudit] FAIL " + t + ": " + root.getClass().getSimpleName() + ": " + root.getMessage());
            }
        }
        System.out.println("[mixinaudit] " + targets.size() + " classes, " + failed + " failed");
        Runtime.getRuntime().halt(failed == 0 ? 0 : 1);
    }
}
