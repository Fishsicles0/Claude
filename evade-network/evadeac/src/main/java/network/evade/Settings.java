package network.evade;

import java.nio.file.*;
import java.util.*;
import org.bukkit.configuration.file.YamlConfiguration;

final class Settings {
    static final List<String> CHECKS=List.of("tracking","reach","horizontal","placement");
    YamlConfiguration yaml;
    private Path file;
    private String original;
    private final Set<String> active=new HashSet<>();
    long revision;

    boolean enabled(String key) {return active.contains(key);}
    List<String> names(String path) {
        var section=yaml.getConfigurationSection(path);
        return section==null?List.of():new ArrayList<>(section.getKeys(false));
    }
    void load(Path path) throws Exception {
        String text=Files.readString(path);
        YamlConfiguration next=new YamlConfiguration();
        next.loadFromString(text);
        if(!next.isConfigurationSection("profiles."+next.getString("profile","practice")))
            throw new IllegalArgumentException("Missing default profile");
        file=path;
        install(text,next);
    }
    private void install(String text,YamlConfiguration next) {
        original=text;
        yaml=next;
        active.clear();
        for(String k:CHECKS) if(next.getBoolean("checks."+k,true)) active.add(k);
        revision++;
    }
    void save(long expected,String key,Object value) throws Exception {
        if(expected!=revision || !original.equals(Files.readString(file)))
            throw new IllegalStateException("Settings changed; reopen menu or restart for external edits.");
        YamlConfiguration next=new YamlConfiguration();
        next.loadFromString(original);
        next.set(key,value);
        String text=next.saveToString();
        Path tmp=Files.createTempFile(file.getParent(),"evadeac-", ".tmp");
        try {
            Files.writeString(tmp,text);
            try { Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING); }
            catch(java.nio.file.AtomicMoveNotSupportedException ex) { Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING); } // 1.6.0: overlay/Docker filesystems
        } finally {Files.deleteIfExists(tmp);}
        install(text,next);
    }
}

