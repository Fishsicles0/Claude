package net.evadeclient.serverui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.equipment.trim.ArmorTrim;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Reads what a server menu contains. Everything here came from a server, so every reader has a limit and a default,
 * and nothing it says can become more than text, a number or a picture of an item.
 */
public final class UiData {
    private UiData() {}

    private static final int MAX_LIST = 256;
    /** Letters servers use to fake a small-caps font, back to letters our font has. */
    private static final String SMALL = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ", PLAIN = "abcdefghijklmnopqrstuvwxyz";

    // ------------------------------------------------------------------ readers

    public static String str(JsonObject o, String key, int max) {
        if (o == null || !(o.get(key) instanceof JsonPrimitive p)) return "";
        return clean(p.getAsString(), max);
    }

    /** An id: used only for lookups and sent back as it came. */
    public static String id(JsonObject o, String key) {
        if (o == null || !(o.get(key) instanceof JsonPrimitive p)) return "";
        String s = p.getAsString();
        return s.length() > 80 ? s.substring(0, 80) : s;
    }

    public static double num(JsonObject o, String key, double def) {
        if (o == null || !(o.get(key) instanceof JsonPrimitive p) || !p.isNumber()) return def;
        try {
            double d = p.getAsDouble();
            return Double.isFinite(d) ? d : def;
        } catch (NumberFormatException e) {
            return def;
        }
    }

    public static boolean bool(JsonObject o, String key, boolean def) {
        return o != null && o.get(key) instanceof JsonPrimitive p && p.isBoolean() ? p.getAsBoolean() : def;
    }

    public static JsonObject obj(JsonObject o, String key) {
        return o != null && o.get(key) instanceof JsonObject x ? x : null;
    }

    public static List<JsonObject> list(JsonObject o, String key) {
        List<JsonObject> out = new ArrayList<>();
        if (o != null && o.get(key) instanceof JsonArray a)
            for (JsonElement e : a) if (e instanceof JsonObject x && out.size() < MAX_LIST) out.add(x);
        return out;
    }

    /** One line of plain text: no formatting codes, no control characters, small capitals as normal letters. */
    public static String clean(String s, int max) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(Math.min(max, s.length()));
        boolean small = false, first = true;
        for (int i = 0; i < s.length() && b.length() < max; i++) {
            char c = s.charAt(i);
            if (c == '§') { i++; continue; }
            if (c < 32 || c == 127 || c >= 0x200B && c <= 0x200F || c >= 0x202A && c <= 0x202E || c >= 0x2060 && c <= 0x206F) continue;
            int k = SMALL.indexOf(c);
            // 'x' looks the same in small capitals: it only counts as one inside such a word
            if (k >= 0 && (c != 'x' || small)) {
                b.append(first ? Character.toUpperCase(PLAIN.charAt(k)) : PLAIN.charAt(k));
                small = true;
                first = false;
            } else {
                b.append(c);
                if (Character.isLetterOrDigit(c)) first = false;
                else if (c != '\'' && c != '’') { first = true; small = false; }
            }
        }
        return b.toString().strip();
    }

    // ------------------------------------------------------------------ live changes

    /** Applies a change to {@code to}: objects merge, null removes, {@code {"$ids": {...}}} patches list entries by id. */
    public static void merge(JsonObject to, JsonObject patch) { merge(to, patch, 0); }

    private static void merge(JsonObject to, JsonObject patch, int depth) {
        if (depth > 24) return;
        for (Map.Entry<String, JsonElement> e : patch.entrySet()) {
            JsonElement v = e.getValue(), old = to.get(e.getKey());
            if (v.isJsonNull()) to.remove(e.getKey());
            else if (v instanceof JsonObject p && old instanceof JsonArray a && p.get("$ids") instanceof JsonObject ids) {
                for (JsonElement x : a)
                    if (x instanceof JsonObject o && o.get("id") instanceof JsonPrimitive id && ids.get(id.getAsString()) instanceof JsonObject c) merge(o, c, depth + 1);
            } else if (v instanceof JsonObject p && old instanceof JsonObject o) merge(o, p, depth + 1);
            else to.add(e.getKey(), v);
        }
    }

    // ------------------------------------------------------------------ items

    private static final Map<JsonObject, ItemStack> ITEMS = new IdentityHashMap<>();

    /** Forgets built items: called when a menu opens, changes or closes. */
    public static void forgetItems() { ITEMS.clear(); }

    /** The item a menu describes, for drawing only. Unknown ids show a barrier. */
    public static ItemStack item(JsonObject o) {
        if (o == null) return ItemStack.EMPTY;
        ItemStack s = ITEMS.get(o);
        if (s != null) return s;
        try {
            s = build(o);
        } catch (RuntimeException e) {
            s = new ItemStack(Items.BARRIER);
        }
        ITEMS.put(o, s);
        return s;
    }

    private static ItemStack build(JsonObject o) {
        Identifier id = Identifier.tryParse(id(o, "id"));
        var item = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        if (item == null) return new ItemStack(Items.BARRIER);
        ItemStack s = new ItemStack(item, (int) Math.max(1, Math.min(99, num(o, "n", 1))));
        String name = str(o, "name", 80);
        if (!name.isEmpty()) s.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        if (bool(o, "glint", false)) s.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        if (o.has("color")) {
            int c = (int) num(o, "color", 0) & 0xFFFFFF;
            if (s.has(DataComponents.POTION_CONTENTS)) s.set(DataComponents.POTION_CONTENTS, new PotionContents(Optional.empty(), Optional.of(c), List.of(), Optional.empty()));
            else s.set(DataComponents.DYED_COLOR, new DyedItemColor(c));
        }
        JsonObject t = obj(o, "trim");
        var level = Minecraft.getInstance().level;
        if (t != null && level != null) {
            var pattern = holder(level.registryAccess().lookupOrThrow(Registries.TRIM_PATTERN), Registries.TRIM_PATTERN, id(t, "p"));
            var material = holder(level.registryAccess().lookupOrThrow(Registries.TRIM_MATERIAL), Registries.TRIM_MATERIAL, id(t, "m"));
            if (pattern != null && material != null) s.set(DataComponents.TRIM, new ArmorTrim(material, pattern));
        }
        return s;
    }

    private static <T> Holder<T> holder(net.minecraft.core.Registry<T> reg, ResourceKey<? extends net.minecraft.core.Registry<T>> key, String id) {
        Identifier i = Identifier.tryParse(id);
        return i == null ? null : reg.get(ResourceKey.create(key, i)).orElse(null);
    }

    /** The lines under an item's name: enchants, effects, then whatever else the server wrote. */
    public static List<String> itemLines(JsonObject o) {
        List<String> out = new ArrayList<>();
        for (String k : new String[]{"ench", "fx", "lore"})
            if (o.get(k) instanceof JsonArray a) for (JsonElement e : a) {
                if (!(e instanceof JsonPrimitive p) || out.size() >= 14) continue;
                String l = clean(p.getAsString(), 90);
                if (!l.isEmpty()) out.add(l);
            }
        return out;
    }

    public static String itemName(JsonObject o) {
        String n = str(o, "name", 80);
        return n.isEmpty() ? item(o).getHoverName().getString() : n;
    }
}
