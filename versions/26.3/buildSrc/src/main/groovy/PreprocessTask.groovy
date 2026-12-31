import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.tasks.*
import java.util.regex.Matcher
import java.util.regex.Pattern

/** Copies shared sources for the 26.x build: renames, MC26 blocks and per-version replacement files (see build.gradle). */
abstract class PreprocessTask extends DefaultTask {
    @InputDirectory @PathSensitive(PathSensitivity.RELATIVE) File from
    @Optional @InputFiles @PathSensitive(PathSensitivity.RELATIVE) File overlay
    @InputFile @PathSensitive(PathSensitivity.RELATIVE) File renames
    @OutputDirectory File into
    /** The "//#if <tag>" blocks this pass switches on. Blocks for other versions pass through untouched. */
    @Input String tag = 'MC26'

    @TaskAction
    void run() {
        project.delete(into)
        into.mkdirs()
        def table = []
        def scoped = [:] // file name -> its own rules, from "@Name.java,Other.java <rule>" lines
        renames.eachLine { line ->
            line = line.trim()
            if (!line || line.startsWith('#')) return
            def lists = [table]
            if (line.startsWith('@')) {
                def at = line.substring(1).split(/\s+/, 2)
                if (at.length != 2) throw new GradleException("renames.txt: bad line: $line")
                lists = at[0].split(',').collect { scoped.computeIfAbsent(it) { k -> [] } }
                line = at[1]
            }
            if (line.startsWith('re:')) {
                // "re: <java regex> => <replacement>" for rewrites that need context ($1 etc. allowed)
                def rp = line.substring(3).trim().split(/\s+=>\s+/, 2)
                if (rp.length != 2) throw new GradleException("renames.txt: bad line: $line")
                lists*.add([Pattern.compile(rp[0]), rp[1] == '""' ? '' : rp[1]])
                return
            }
            def parts = line.split(/\s*->\s*/)
            if (parts.length != 2) throw new GradleException("renames.txt: bad line: $line")
            // dotted names match as written; plain words only as whole identifiers
            lists*.add([Pattern.compile('(?<![\\w$])' + Pattern.quote(parts[0]) + '(?![\\w$])'), Matcher.quoteReplacement(parts[1])])
        }
        def ownFiles = [] as Set
        if (overlay != null && overlay.exists()) {
            overlay.eachFileRecurse { f -> if (f.isFile()) ownFiles << overlay.toPath().relativize(f.toPath()).toString().replace('\\', '/') }
        }
        from.eachFileRecurse { f ->
            if (!f.isFile()) return
            def rel = from.toPath().relativize(f.toPath()).toString().replace('\\', '/')
            if (ownFiles.contains(rel)) return
            def out = new File(into, rel)
            out.parentFile.mkdirs()
            if (rel.endsWith('.java') || rel.endsWith('.json')) out.setText(convert(f.getText('UTF-8'), table + (scoped[f.name] ?: []), rel, tag), 'UTF-8')
            else if (rel.endsWith('.vsh') || rel.endsWith('.fsh') || rel.endsWith('.glsl')) out.setText(convert(f.getText('UTF-8'), scoped[f.name] ?: [], rel, tag), 'UTF-8')
            else out.bytes = f.bytes
        }
        if (overlay != null && overlay.exists()) project.copy { it.from(overlay); it.into(into) }
    }

    static String convert(String text, List table, String rel, String tag) {
        def out = new StringBuilder()
        boolean other = false // inside another version's block: its markers are left for that version's pass
        int state = 0 // 0 shared, 1 inside "#if MC26", 2 inside its "#else"
        int n = 0
        for (String line : text.split('\n', -1)) {
            n++
            def t = line.trim()
            if (state == 0 && t.startsWith('//#if ') && t != '//#if ' + tag) other = true
            if (other) {
                if (t == '//#endif') other = false
                def l = line
                if (!t.startsWith('//') && !t.startsWith('*')) for (def r : table) l = r[0].matcher(l).replaceAll(r[1])
                out << l << '\n'
                continue
            }
            if (t == '//#if ' + tag) { if (state != 0) throw new GradleException("$rel:$n: nested #if"); state = 1; out << line << '\n'; continue }
            if (t == '//#else') { if (state != 1) throw new GradleException("$rel:$n: #else without #if"); state = 2; out << line << '\n'; continue }
            if (t == '//#endif') { if (state == 0) throw new GradleException("$rel:$n: #endif without #if"); state = 0; out << line << '\n'; continue }
            if (state == 1) {
                // "//$$ code" -> "code", keeping the indentation before the marker
                out << line.replaceFirst(/^(\s*)\/\/\$\$ ?/, '$1') << '\n'
            } else if (state == 2) {
                out << (t.isEmpty() ? line : line.replaceFirst(/^(\s*)/, '$1//')) << '\n'
            } else {
                def l = line
                if (!t.startsWith('//') && !t.startsWith('*')) for (def r : table) l = r[0].matcher(l).replaceAll(r[1])
                out << l << '\n'
            }
        }
        if (state != 0) throw new GradleException("$rel: #if $tag not closed")
        def s = out.toString()
        // every line, the last one too, got a '\n' above; the text's own line ends are the ones between lines
        return s.substring(0, s.length() - 1)
    }
}
