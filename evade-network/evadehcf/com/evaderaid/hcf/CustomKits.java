package com.evaderaid.hcf;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.PotionMeta;

import java.io.File;
import java.security.SecureRandom;
import java.util.*;

/**
 * P58: custom kits by share code, for unranked duels and party fights only. A custom kit is a normal kit with some
 * things turned down (sharpness, protection, pearls, heal pots, golden apples, speed). It can only ever take away,
 * so it never adds an item or enchant that the normal kits don't already have: the banned-item list and 1.8 rules
 * stay as they are. /ck create nodebuff pearls=8 speed=off gives a code; /duel <player> <code> uses it.
 */
final class CustomKits {
    record Mods(String base, int sharp, int prot, int pearls, int heals, int gapples, boolean speed, String by) {
        String describe() {
            List<String> l = new ArrayList<>();
            if (sharp >= 0) l.add("Sharp ≤" + sharp);
            if (prot >= 0) l.add("Prot ≤" + prot);
            if (pearls >= 0) l.add(pearls + " pearls max");
            if (heals >= 0) l.add(heals + " heal pots max");
            if (gapples >= 0) l.add(gapples + " gapples max");
            if (!speed) l.add("no Speed");
            return l.isEmpty() ? "no changes" : String.join(", ", l);
        }
    }

    private static final String ALPHA = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final Set<String> BASES = Set.of("nodebuff", "debuff", "soup", "gapple", "combo", "diamond", "classic", "builduhc", "finaluhc", "archer", "hcf");
    private final EvadeHCF hcf;
    private final File file;
    private final YamlConfiguration y;
    private final SecureRandom rnd = new SecureRandom();

    CustomKits(EvadeHCF hcf) {
        this.hcf = hcf;
        file = new File(hcf.getDataFolder(), "customkits.yml");
        y = YamlConfiguration.loadConfiguration(file);
    }

    static boolean looksLikeCode(String s) {
        return s != null && s.length() == 6 && s.toUpperCase(Locale.ROOT).chars().allMatch(c -> ALPHA.indexOf(c) >= 0);
    }

    Mods get(String code) {
        if (code == null) return null;
        ConfigurationSection s = y.getConfigurationSection("codes." + code.toUpperCase(Locale.ROOT));
        if (s == null) return null;
        return new Mods(s.getString("base"), s.getInt("sharp", -1), s.getInt("prot", -1), s.getInt("pearls", -1), s.getInt("heals", -1),
                s.getInt("gapples", -1), s.getBoolean("speed", true), s.getString("by", "?"));
    }

    /** Called right after a kit is equipped, with the code stored on that unranked match or party fight. Only turns things down. */
    void applyFor(Player p, String kitId, String code) {
        if (code == null) return;
        Mods m = get(code);
        if (m == null || !m.base().equals(kitId)) return;
        PlayerInventory inv = p.getInventory();
        ItemStack[] armour = inv.getArmorContents();
        for (ItemStack it : armour) cap(it, Enchantment.PROTECTION, m.prot());
        inv.setArmorContents(armour);
        int pearls = m.pearls(), heals = m.heals(), gapples = m.gapples();
        ItemStack[] st = inv.getStorageContents();
        for (int i = 0; i < st.length; i++) {
            ItemStack it = st[i];
            if (it == null) continue;
            if (it.getType().name().endsWith("_SWORD") || it.getType().name().endsWith("_AXE")) cap(it, Enchantment.SHARPNESS, m.sharp());
            if (it.getType() == Material.ENDER_PEARL && pearls >= 0) {
                int keep = Math.min(pearls, it.getAmount());
                pearls -= keep;
                if (keep == 0) st[i] = null;
                else it.setAmount(keep);
            } else if ((it.getType() == Material.GOLDEN_APPLE) && gapples >= 0) {
                int keep = Math.min(gapples, it.getAmount());
                gapples -= keep;
                if (keep == 0) st[i] = null;
                else it.setAmount(keep);
            } else if (it.getItemMeta() instanceof PotionMeta pm && pm.getBasePotionType() != null) {
                String t = pm.getBasePotionType().name();
                if (!m.speed() && t.contains("SWIFTNESS")) st[i] = null;
                else if (t.contains("HEALING") && it.getType() == Material.SPLASH_POTION && heals >= 0) {
                    if (heals-- <= 0) st[i] = null;
                }
            }
        }
        inv.setStorageContents(st);
        EvadeHCF.msg(p, "&dCustom kit &f" + code + "&7: " + m.describe() + ".");
    }

    private static void cap(ItemStack it, Enchantment en, int max) {
        if (it == null || max < 0 || !it.containsEnchantment(en) || it.getEnchantmentLevel(en) <= max) return;
        it.removeEnchantment(en);
        if (max > 0) it.addUnsafeEnchantment(en, max);
    }

    void command(Player p, String[] a) {
        String sub = a.length == 0 ? "help" : a[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "create", "new" -> {
                if (a.length < 2 || !BASES.contains(a[1].toLowerCase(Locale.ROOT)) || !KpDuels.KITS.containsKey(a[1].toLowerCase(Locale.ROOT))) {
                    EvadeHCF.bad(p, "Use &f/ck create <kit> [sharp=N] [prot=N] [pearls=N] [heals=N] [gapples=N] [speed=off]&c. Kits: &f" + String.join(", ", new TreeSet<>(BASES)));
                    return;
                }
                ConfigurationSection mine = y.getConfigurationSection("by." + p.getUniqueId());
                if (mine != null && mine.getKeys(false).size() >= 10 && !EvadeHCF.staff(p)) {
                    EvadeHCF.bad(p, "You have 10 custom kits. Remove one with &f/ck remove <code>&c.");
                    return;
                }
                Map<String, Integer> v = new HashMap<>();
                boolean speed = true;
                for (int i = 2; i < a.length; i++) {
                    String[] kv = a[i].toLowerCase(Locale.ROOT).split("=", 2);
                    if (kv.length != 2) continue;
                    if (kv[0].equals("speed")) {
                        speed = !kv[1].matches("off|no|false|0");
                        continue;
                    }
                    if (!Set.of("sharp", "prot", "pearls", "heals", "gapples").contains(kv[0])) {
                        EvadeHCF.bad(p, "Unknown option &f" + kv[0] + "&c.");
                        return;
                    }
                    try {
                        v.put(kv[0], Math.max(0, Math.min(64, Integer.parseInt(kv[1]))));
                    } catch (NumberFormatException ex) {
                        EvadeHCF.bad(p, kv[0] + " needs a number.");
                        return;
                    }
                }
                String code;
                do {
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < 6; i++) sb.append(ALPHA.charAt(rnd.nextInt(ALPHA.length())));
                    code = sb.toString();
                } while (y.contains("codes." + code));
                String b = "codes." + code + ".";
                y.set(b + "base", a[1].toLowerCase(Locale.ROOT));
                for (String k : List.of("sharp", "prot", "pearls", "heals", "gapples")) y.set(b + k, v.getOrDefault(k, -1));
                y.set(b + "speed", speed);
                y.set(b + "by", p.getName());
                y.set("by." + p.getUniqueId() + "." + code, true);
                save();
                Mods m = get(code);
                EvadeHCF.msg(p, "&dCustom kit &f&l" + code + " &7(" + KpDuels.KITS.get(m.base()).name() + "&7): " + m.describe()
                        + ". Use it with &f/duel <player> " + code + " &7or &f/party fight <leader> " + code + "&7. Unranked only.");
            }
            case "info" -> {
                Mods m = a.length > 1 ? get(a[1]) : null;
                if (m == null) EvadeHCF.bad(p, "No custom kit with that code.");
                else EvadeHCF.msg(p, "&dCustom kit &f" + a[1].toUpperCase(Locale.ROOT) + " &7by &f" + m.by() + "&7: " + KpDuels.KITS.get(m.base()).name() + " &7with " + m.describe() + ".");
            }
            case "list", "mine" -> {
                ConfigurationSection mine = y.getConfigurationSection("by." + p.getUniqueId());
                if (mine == null || mine.getKeys(false).isEmpty()) {
                    EvadeHCF.msg(p, "You haven't made a custom kit. &f/ck create <kit> ...");
                    return;
                }
                for (String c : mine.getKeys(false)) {
                    Mods m = get(c);
                    if (m != null) p.sendMessage(EvadeHCF.c(" &d" + c + " &8- " + KpDuels.KITS.get(m.base()).name() + " &7" + m.describe()));
                }
            }
            case "remove", "delete" -> {
                String c = a.length > 1 ? a[1].toUpperCase(Locale.ROOT) : "";
                if (!y.contains("by." + p.getUniqueId() + "." + c) && !EvadeHCF.staff(p)) {
                    EvadeHCF.bad(p, "That isn't one of your custom kits.");
                    return;
                }
                y.set("codes." + c, null);
                y.set("by." + p.getUniqueId() + "." + c, null);
                save();
                EvadeHCF.msg(p, "Removed custom kit &f" + c + "&7.");
            }
            default -> EvadeHCF.msg(p, "&dCustom kits &7turn a normal kit down (fewer pearls, lower sharpness, no speed...) and give you a code to share. "
                    + "&f/ck create <kit> [sharp=N] [prot=N] [pearls=N] [heals=N] [gapples=N] [speed=off]&7, &f/ck list&7, &f/ck info <code>&7, &f/ck remove <code>&7. Unranked duels and party fights only.");
        }
    }

    private void save() {
        try {
            y.save(file);
        } catch (Exception e) {
            hcf.getLogger().warning("customkits.yml: " + e);
        }
    }
}
