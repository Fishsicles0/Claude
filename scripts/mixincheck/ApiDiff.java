import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/**
 * Compares two Minecraft jars in Mojang names (an older and a newer version) for the classes listed in a file, and
 * proposes member renames: in each class, a method (or field) that's gone and one that's new with the same
 * descriptor (after class moves). Usage: java ApiDiff.java old.jar new.jar classes.txt moves.txt
 * (moves.txt: "old/Name new/Name" per line). Prints "RENAME owner old new desc" and "GONE owner name desc".
 */
public class ApiDiff {
    public static void main(String[] a) throws Exception {
        Map<String, ClassNode> o = load(a[0]), n = load(a[1]);
        Map<String, String> moves = new HashMap<>();
        for (String l : Files.readAllLines(Path.of(a[3]))) { String[] p = l.trim().split("\\s+"); if (p.length == 2) moves.put(p[0], p[1]); }
        for (String cls : Files.readAllLines(Path.of(a[2]))) {
            cls = cls.trim();
            ClassNode oc = o.get(cls), nc = n.get(moves.getOrDefault(cls, cls));
            if (oc == null || nc == null) continue;
            Map<String, List<String>> goneByDesc = new HashMap<>(), newByDesc = new HashMap<>();
            Set<String> oldSigs = new HashSet<>(), newSigs = new HashSet<>();
            for (MethodNode m : oc.methods) if ((m.access & Opcodes.ACC_SYNTHETIC) == 0) oldSigs.add(m.name + map(m.desc, moves));
            for (MethodNode m : nc.methods) if ((m.access & Opcodes.ACC_SYNTHETIC) == 0) newSigs.add(m.name + m.desc);
            Set<String> oldNames = new HashSet<>(), newNames = new HashSet<>();
            for (MethodNode m : oc.methods) oldNames.add(m.name);
            for (MethodNode m : nc.methods) newNames.add(m.name);
            for (MethodNode m : oc.methods) {
                String d = map(m.desc, moves);
                if (newSigs.contains(m.name + d) || m.name.startsWith("lambda$") || (m.access & Opcodes.ACC_SYNTHETIC) != 0) continue;
                goneByDesc.computeIfAbsent(d, k -> new ArrayList<>()).add(m.name);
            }
            for (MethodNode m : nc.methods) {
                if (oldSigs.contains(m.name + m.desc) || m.name.startsWith("lambda$") || (m.access & Opcodes.ACC_SYNTHETIC) != 0) continue;
                newByDesc.computeIfAbsent(m.desc, k -> new ArrayList<>()).add(m.name);
            }
            for (var e : goneByDesc.entrySet()) {
                List<String> g = e.getValue(), nw = newByDesc.getOrDefault(e.getKey(), List.of());
                Set<String> gs = new TreeSet<>(g), ns = new TreeSet<>(nw);
                gs.removeIf(newNames::contains); ns.removeIf(oldNames::contains);
                if (gs.size() == 1 && ns.size() == 1) System.out.println("RENAME " + cls + " " + gs.iterator().next() + " " + ns.iterator().next() + " " + e.getKey());
                else for (String x : gs) System.out.println("GONE " + cls + " " + x + " " + e.getKey() + (ns.isEmpty() ? "" : " candidates=" + ns));
            }
            Map<String, String> of = new HashMap<>(), nf = new HashMap<>();
            for (FieldNode f : oc.fields) of.put(f.name, map(f.desc, moves));
            for (FieldNode f : nc.fields) nf.put(f.name, f.desc);
            for (var e : of.entrySet()) {
                if (nf.containsKey(e.getKey())) continue;
                List<String> c = new ArrayList<>();
                for (var f : nf.entrySet()) if (f.getValue().equals(e.getValue()) && !of.containsKey(f.getKey())) c.add(f.getKey());
                if (c.size() == 1) System.out.println("FRENAME " + cls + " " + e.getKey() + " " + c.get(0));
                else System.out.println("FGONE " + cls + " " + e.getKey() + " " + e.getValue() + " " + c);
            }
        }
    }

    static String map(String desc, Map<String, String> moves) {
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (i < desc.length()) {
            char c = desc.charAt(i);
            if (c == 'L') { int j = desc.indexOf(';', i); String t = desc.substring(i + 1, j); sb.append('L').append(moves.getOrDefault(t, t)).append(';'); i = j + 1; }
            else { sb.append(c); i++; }
        }
        return sb.toString();
    }

    static Map<String, ClassNode> load(String jar) throws IOException {
        Map<String, ClassNode> m = new HashMap<>();
        try (ZipFile z = new ZipFile(jar)) {
            for (var en = z.entries(); en.hasMoreElements(); ) {
                ZipEntry e = en.nextElement();
                if (!e.getName().endsWith(".class")) continue;
                ClassNode cn = new ClassNode();
                try (InputStream in = z.getInputStream(e)) { new ClassReader(in.readAllBytes()).accept(cn, ClassReader.SKIP_CODE); }
                m.put(cn.name, cn);
            }
        }
        return m;
    }
}
