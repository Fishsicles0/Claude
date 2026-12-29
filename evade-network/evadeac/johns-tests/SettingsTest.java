package network.evade;

import java.nio.file.*;
import org.bukkit.configuration.file.YamlConfiguration;

public class SettingsTest {
    static int count;
    static void check(boolean ok) {
        if(!ok) throw new AssertionError("Settings assertion "+(count+1));
        count++;
    }
    public static void main(String[] args) throws Exception {
        Path file=Files.createTempFile("evadeac-test",".yml");
        try {
            var info=new YamlConfiguration();
            info.load(Path.of("plugin.yml").toFile());
            check(info.getBoolean("permissions.evadeac.admin.children.evadeac.staff",false)
                || info.saveToString().contains("evadeac.staff: true"));
            // /evadeac checks evadeac.staff (or evadehcf.admin) in code since the 1.0.0 merge
            check(info.contains("permissions.evadeac.staff"));
            Files.writeString(file,Files.readString(Path.of("evadeac.yml")).replaceAll("(?m)^checks:.*$",""));
            Settings a=new Settings();
            a.load(file);
            for(String k:Settings.CHECKS) check(a.enabled(k));
            long rev=a.revision;
            a.save(rev,"checks.tracking",false);
            check(!a.enabled("tracking"));
            try {a.save(rev,"profile","hcf");throw new AssertionError();}
            catch(IllegalStateException expected) {check(a.yaml.getString("profile").equals("practice"));}
            a.save(a.revision,"profiles.hcf.placements",26);
            a.save(a.revision,"profiles.practice.reach",3.75);
            a.save(a.revision,"worlds.duels","practice");
            a.save(a.revision,"worlds.hcf",null);
            a.save(a.revision,"profile","kitpvp");
            Settings b=new Settings();
            b.load(file);
            check(!b.enabled("tracking") && b.enabled("reach"));
            check(b.yaml.getInt("profiles.hcf.placements")==26);
            check(b.yaml.getDouble("profiles.practice.reach")==3.75);
            check(b.yaml.getDouble("profiles.practice.blocks-per-second")==9.5);
            check("practice".equals(b.yaml.getString("worlds.duels")));
            check(!b.yaml.contains("worlds.hcf"));
            check("kitpvp".equals(b.yaml.getString("profile")));
            Files.writeString(file,"# external edit",StandardOpenOption.APPEND);
            try {b.save(b.revision,"checks.reach",false);throw new AssertionError();}
            catch(IllegalStateException expected) {check(b.enabled("reach") && Files.readString(file).endsWith("external edit"));}
            System.out.println(count+" settings assertions passed");
        } finally { Files.deleteIfExists(file); }
    }
}
