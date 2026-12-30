import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/**
 * Checks every mixin in a compiled Evade build against a Minecraft jar in the same names, without starting the game:
 * each mixin's target class, the methods its injectors name, the @At targets (INVOKE / FIELD), shadows, accessors
 * and invokers. Prints one line per name that doesn't exist, so a port to a new Minecraft version shows every hook
 * that needs fixing in one run. Usage: java -cp asm.jar:asm-tree.jar MixinCheck.java <classes dir> <jar>...
 */
public class MixinCheck {
    static final Map<String, ClassNode> classes = new HashMap<>();
    static int problems = 0, checked = 0;

    public static void main(String[] a) throws Exception {
        for (int i = 1; i < a.length; i++) loadJar(Path.of(a[i]));
        Path root = Path.of(a[0]);
        List<Path> files;
        try (var s = Files.walk(root)) { files = s.filter(p -> p.toString().endsWith(".class")).toList(); }
        for (Path p : files) {
            ClassNode cn = read(Files.readAllBytes(p));
            AnnotationNode mixin = ann(both(cn.invisibleAnnotations, cn.visibleAnnotations), "Lorg/spongepowered/asm/mixin/Mixin;");
            if (mixin == null) continue;
            List<String> targets = new ArrayList<>();
            Object v = val(mixin, "value");
            if (v instanceof List<?> l) for (Object o : l) targets.add(((Type) o).getInternalName());
            Object t = val(mixin, "targets");
            if (t instanceof List<?> l) for (Object o : l) targets.add(((String) o).replace('.', '/'));
            for (String tg : targets) check(cn, tg);
        }
        System.out.println(checked + " names checked, " + problems + " problems");
        System.exit(problems == 0 ? 0 : 1);
    }

    static void check(ClassNode mx, String target) {
        String where = mx.name.substring(mx.name.lastIndexOf('/') + 1);
        ClassNode tc = classes.get(target);
        if (tc == null) { report(where, "target class not found: " + target); return; }
        for (FieldNode f : mx.fields) {
            AnnotationNode sh = ann(both(f.invisibleAnnotations, f.visibleAnnotations), "Lorg/spongepowered/asm/mixin/Shadow;");
            if (sh != null) {
                checked++;
                if (findField(target, strip(f.name, sh), null) == null)
                    report(where, "@Shadow field " + f.name + " not in " + target);
                else if (findField(target, strip(f.name, sh), f.desc) == null) report(where, "@Shadow field " + f.name + " isn't a " + f.desc + " in " + target);
            }
        }
        for (MethodNode m : mx.methods) {
            List<AnnotationNode> anns = both(m.invisibleAnnotations, m.visibleAnnotations);
            for (AnnotationNode an : anns) {
                String d = an.desc;
                if (d.equals("Lorg/spongepowered/asm/mixin/Shadow;")) {
                    checked++;
                    String n = strip(m.name, an);
                    if (findMethod(target, n, m.desc) == null && findMethod(target, n, null) == null) report(where, "@Shadow method " + n + m.desc + " not in " + target);
                    else if (findMethod(target, n, m.desc) == null) report(where, "@Shadow method " + n + " has other arguments than " + m.desc + " in " + target);
                } else if (d.equals("Lorg/spongepowered/asm/mixin/gen/Accessor;")) {
                    checked++;
                    String n = (String) val(an, "value");
                    if (n == null) n = derive(m.name);
                    if (findField(target, n, null) == null) report(where, "@Accessor " + n + " not in " + target);
                    else {
                        String t = m.desc.startsWith("()") ? m.desc.substring(2) : m.desc.substring(1, m.desc.indexOf(')'));
                        if (findField(target, n, t) == null) report(where, "@Accessor " + n + " isn't a " + t + " in " + target);
                    }
                } else if (d.equals("Lorg/spongepowered/asm/mixin/gen/Invoker;")) {
                    checked++;
                    String n = (String) val(an, "value");
                    if (n == null) n = derive(m.name);
                    if (findMethod(target, n, null) == null) report(where, "@Invoker " + n + " not in " + target);
                    else if (!n.equals("<init>") && findMethod(target, n, m.desc) == null) report(where, "@Invoker " + n + " has other arguments than " + m.desc + " in " + target);
                } else {
                    Object meth = val(an, "method");
                    if (!(meth instanceof List<?> ml)) continue;
                    List<MethodNode> bodies = new ArrayList<>();
                    boolean wildcard = false;
                    for (Object o : ml) {
                        checked++;
                        String spec = (String) o;
                        String name = spec, desc = null;
                        int paren = spec.indexOf('(');
                        if (paren >= 0) { name = spec.substring(0, paren); desc = spec.substring(paren); }
                        if (name.startsWith("L") && name.contains(";")) name = name.substring(name.indexOf(';') + 1);
                        if (name.contains("*")) { wildcard = true; continue; }
                        boolean found = false;
                        for (MethodNode tm : tc.methods) if (tm.name.equals(name) && (desc == null || tm.desc.equals(desc))) { found = true; bodies.add(tm); }
                        if (!found) report(where, an.desc.substring(an.desc.lastIndexOf('/') + 1).replace(";", "") + " method " + spec + " not in " + target);
                    }
                    checkAts(where, an);
                    if (!wildcard && !bodies.isEmpty()) checkCalled(where, an, bodies);
                    if (!wildcard && bodies.size() == 1) checkSignature(where, an, m, bodies.get(0));
                }
            }
        }
    }

    static void checkAts(String where, AnnotationNode an) {
        for (Object at : atList(an)) {
            AnnotationNode a = (AnnotationNode) at;
            String value = (String) val(a, "value");
            String tgt = (String) val(a, "target");
            if (tgt == null || tgt.isEmpty() || value == null) continue;
            if (!(value.equals("INVOKE") || value.equals("FIELD") || value.equals("INVOKE_ASSIGN") || value.equals("NEW"))) continue;
            checked++;
            if (value.equals("NEW")) { String cls = tgt.startsWith("L") ? tgt.substring(1, tgt.length() - (tgt.endsWith(";") ? 1 : 0)) : tgt; if (cls.contains("(")) continue; if (!classes.containsKey(cls) && !cls.startsWith("java/") && !cls.startsWith("org/joml/")) report(where, "@At NEW " + tgt); continue; }
            int semi = tgt.indexOf(';');
            if (!tgt.startsWith("L") || semi < 0) continue;
            String owner = tgt.substring(1, semi), rest = tgt.substring(semi + 1);
            if (owner.startsWith("java/") || owner.startsWith("org/joml") || owner.startsWith("com/google")) continue;
            if (!classes.containsKey(owner)) { if (owner.startsWith("net/minecraft") || owner.startsWith("com/mojang")) report(where, "@At owner not found: " + tgt); continue; }
            if (rest.contains(":")) {
                String n = rest.substring(0, rest.indexOf(':')), dd = rest.substring(rest.indexOf(':') + 1);
                if (findField(owner, n, dd) == null) report(where, "@At FIELD " + tgt);
            } else {
                int p = rest.indexOf('(');
                String n = p < 0 ? rest : rest.substring(0, p), dd = p < 0 ? null : rest.substring(p);
                if (findMethod(owner, n, dd) == null) report(where, "@At INVOKE " + tgt);
            }
        }
    }

    /** Whether each INVOKE / FIELD @At target is actually used inside the method(s) the injector names. */
    static void checkCalled(String where, AnnotationNode an, List<MethodNode> bodies) {
        for (Object at : atList(an)) {
            AnnotationNode a = (AnnotationNode) at;
            String value = (String) val(a, "value");
            String tgt = (String) val(a, "target");
            if (tgt == null || value == null || !(value.equals("INVOKE") || value.equals("FIELD") || value.equals("INVOKE_ASSIGN"))) continue;
            int semi = tgt.indexOf(';');
            if (!tgt.startsWith("L") || semi < 0) continue;
            String rest = tgt.substring(semi + 1);
            boolean field = rest.contains(":");
            String n = field ? rest.substring(0, rest.indexOf(':')) : rest.substring(0, Math.max(0, rest.indexOf('(')) == 0 && !rest.contains("(") ? rest.length() : rest.indexOf('('));
            String dd = field ? rest.substring(rest.indexOf(':') + 1) : (rest.contains("(") ? rest.substring(rest.indexOf('(')) : null);
            boolean hit = false;
            for (MethodNode b : bodies) {
                if (b.instructions == null) continue;
                for (var insn : b.instructions) {
                    if (!field && insn instanceof org.objectweb.asm.tree.MethodInsnNode mi && mi.name.equals(n) && (dd == null || mi.desc.equals(dd))) hit = true;
                    if (field && insn instanceof org.objectweb.asm.tree.FieldInsnNode fi && fi.name.equals(n) && fi.desc.equals(dd)) hit = true;
                }
            }
            if (!hit) report(where, "@At " + value + " " + tgt + " never used in " + bodies.get(0).name);
        }
    }

    /** Handler parameters against the target: @Inject takes the target's arguments, @WrapOperation the call's. */
    static void checkSignature(String where, AnnotationNode an, MethodNode h, MethodNode target) {
        Type[] hp = Type.getArgumentTypes(h.desc);
        String kind = an.desc.substring(an.desc.lastIndexOf('/') + 1).replace(";", "");
        if (kind.equals("Inject")) {
            Type[] tp = Type.getArgumentTypes(target.desc);
            if (hp.length == 1 || hp.length > 1 && hp[0].getClassName().contains(".callback.CallbackInfo")) return; // CallbackInfo only (or then locals)
            for (int i = 0; i < tp.length; i++) {
                if (i >= hp.length || !hp[i].equals(tp[i])) {
                    report(where, "@Inject " + h.name + h.desc + " doesn't take " + target.name + target.desc + "'s arguments");
                    return;
                }
            }
            // what follows the target's arguments starts with the callback: anything else is an argument the target lost
            if (hp.length > 0 && (hp.length <= tp.length || !hp[tp.length].getClassName().contains(".callback.CallbackInfo")))
                report(where, "@Inject " + h.name + h.desc + " takes more than " + target.name + target.desc + "'s arguments");
        } else if (kind.equals("WrapOperation")) {
            for (Object at : atList(an)) {
                AnnotationNode a = (AnnotationNode) at;
                String tgt = (String) val(a, "target");
                if (tgt == null || !"INVOKE".equals(val(a, "value"))) continue;
                int semi = tgt.indexOf(';');
                String owner = tgt.substring(1, semi), rest = tgt.substring(semi + 1);
                if (!rest.contains("(")) continue;
                String n = rest.substring(0, rest.indexOf('(')), dd = rest.substring(rest.indexOf('('));
                MethodNode called = findMethod(owner, n, dd);
                if (called == null) continue;
                List<Type> want = new ArrayList<>();
                if ((called.access & Opcodes.ACC_STATIC) == 0) want.add(Type.getObjectType(owner));
                want.addAll(Arrays.asList(Type.getArgumentTypes(dd)));
                for (int i = 0; i < want.size(); i++) {
                    if (i >= hp.length || !hp[i].equals(want.get(i))) {
                        report(where, "@WrapOperation " + h.name + h.desc + " doesn't match the call " + tgt);
                        break;
                    }
                }
            }
        }
    }

    static List<Object> atList(AnnotationNode an) {
        List<Object> out = new ArrayList<>();
        Object at = val(an, "at");
        if (at instanceof AnnotationNode a) out.add(a);
        else if (at instanceof List<?> l) out.addAll(l);
        return out;
    }

    static String strip(String n, AnnotationNode shadow) {
        Object pre = val(shadow, "prefix");
        String p = pre == null ? "shadow$" : (String) pre;
        return n.startsWith(p) ? n.substring(p.length()) : n;
    }

    static String derive(String n) {
        for (String p : new String[]{"get", "set", "is", "call", "invoke", "new", "create"})
            if (n.startsWith(p) && n.length() > p.length() && Character.isUpperCase(n.charAt(p.length())))
                return Character.toLowerCase(n.charAt(p.length())) + n.substring(p.length() + 1);
        return n;
    }

    static FieldNode findField(String owner, String n, String d) {
        for (ClassNode c = classes.get(owner); c != null; c = c.superName == null ? null : classes.get(c.superName)) {
            for (FieldNode f : c.fields) if (f.name.equals(n) && (d == null || f.desc.equals(d))) return f;
            if (c.interfaces != null) for (String i : c.interfaces) { FieldNode f = findField(i, n, d); if (f != null) return f; }
        }
        return null;
    }

    static MethodNode findMethod(String owner, String n, String d) {
        ClassNode c = classes.get(owner);
        if (c == null) return null;
        for (MethodNode m : c.methods) if (m.name.equals(n) && (d == null || m.desc.equals(d))) return m;
        if (c.superName != null) { MethodNode m = findMethod(c.superName, n, d); if (m != null) return m; }
        if (c.interfaces != null) for (String i : c.interfaces) { MethodNode m = findMethod(i, n, d); if (m != null) return m; }
        if (c.superName == null || c.superName.startsWith("java/")) return null;
        return null;
    }

    static void report(String where, String what) { problems++; System.out.println(where + ": " + what); }

    static List<AnnotationNode> both(List<AnnotationNode> a, List<AnnotationNode> b) {
        List<AnnotationNode> o = new ArrayList<>();
        if (a != null) o.addAll(a);
        if (b != null) o.addAll(b);
        return o;
    }

    static AnnotationNode ann(List<AnnotationNode> l, String d) {
        if (l == null) return null;
        for (AnnotationNode a : l) if (a.desc.equals(d)) return a;
        return null;
    }

    static Object val(AnnotationNode a, String k) {
        if (a == null || a.values == null) return null;
        for (int i = 0; i < a.values.size(); i += 2) if (a.values.get(i).equals(k)) return a.values.get(i + 1);
        return null;
    }

    static ClassNode read(byte[] b) {
        ClassNode cn = new ClassNode();
        new ClassReader(b).accept(cn, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return cn;
    }

    static void loadJar(Path jar) throws IOException {
        try (ZipFile z = new ZipFile(jar.toFile())) {
            for (var en = z.entries(); en.hasMoreElements(); ) {
                ZipEntry e = en.nextElement();
                if (!e.getName().endsWith(".class")) continue;
                try (InputStream in = z.getInputStream(e)) { ClassNode cn = read(in.readAllBytes()); classes.putIfAbsent(cn.name, cn); }
            }
        }
    }
}
