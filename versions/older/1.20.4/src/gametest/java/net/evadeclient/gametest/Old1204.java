package net.evadeclient.gametest;

import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.evadeclient.older.net.CustomPacketPayload;
import net.evadeclient.older.net.PayloadTypeRegistry;
import net.evadeclient.older.net.StreamCodec;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.item.ItemStack;

/** What the tests ask for in newer Minecraft's words, said the way 1.20.4 understands it. */
public final class Old1204 {
    private Old1204() {}

    static ClientboundDamageEventPacket hit(ClientLevel level, int hurt, Holder<DamageType> type, int cause, int direct) {
        return new ClientboundDamageEventPacket(hurt, level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getId(type.value()), cause, direct,
                java.util.Optional.empty());
    }

    /** One burst of a firework. */
    record Burst(int type, List<Integer> colors, List<Integer> fades, boolean trail, boolean flicker) {}

    static void fireworks(ClientLevel level, double x, double y, double z, double dx, double dy, double dz, List<Burst> bursts) {
        ListTag list = new ListTag();
        for (Burst b : bursts) {
            CompoundTag t = new CompoundTag();
            t.putByte("Type", (byte) b.type);
            t.putIntArray("Colors", b.colors);
            t.putIntArray("FadeColors", b.fades);
            t.putBoolean("Trail", b.trail);
            t.putBoolean("Flicker", b.flicker);
            list.add(t);
        }
        CompoundTag all = new CompoundTag();
        all.put("Explosions", list);
        level.createFireworks(x, y, z, dx, dy, dz, all);
    }

    static void fill(ItemStack box, List<ItemStack> items) {
        ListTag list = new ListTag();
        for (int i = 0; i < items.size(); i++) {
            CompoundTag t = new CompoundTag();
            t.putByte("Slot", (byte) i);
            list.add(items.get(i).save(t));
        }
        box.getOrCreateTagElement("BlockEntityTag").put("Items", list);
    }

    record ServerContext(net.minecraft.server.level.ServerPlayer player, Sender responseSender) {}

    interface Sender { void sendPacket(CustomPacketPayload payload); }

    interface Handler<T> { void receive(T payload, ServerContext context); }

    @SuppressWarnings("unchecked")
    static <T extends CustomPacketPayload> void onServer(CustomPacketPayload.Type<T> type, StreamCodec<? super FriendlyByteBuf, T> in,
                                                         StreamCodec<? super FriendlyByteBuf, ?> out, Handler<T> handler) {
        ServerPlayNetworking.registerGlobalReceiver(type.id(), (server, player, listener, buf, sender) -> {
            T payload = ((StreamCodec<FriendlyByteBuf, T>) in).decode(buf);
            server.execute(() -> handler.receive(payload, new ServerContext(player, p -> {
                FriendlyByteBuf b = PacketByteBufs.create();
                ((StreamCodec<FriendlyByteBuf, CustomPacketPayload>) out).encode(b, p);
                sender.sendPacket(p.type().id(), b);
            })));
        });
    }

    // ------------------------------------------------------------------ commands

    private static final Map<String, String> PATTERNS = Map.of("stripe_top", "ts", "cross", "cr");
    private static final List<String> DYES = List.of("white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan",
            "purple", "blue", "brown", "green", "red", "black");

    public static String command(String c) {
        c = swap(c, "\\bcount:(\\d+)", m -> "Count:" + m[1] + "b");
        c = swap(c, "components:\\{\"minecraft:map_id\":(\\d+)}", m -> "tag:{map:" + m[1] + "}");
        c = swap(c, "components:\\{\"minecraft:dyed_color\":(\\d+)}", m -> "tag:{display:{color:" + m[1] + "}}");
        c = swap(c, "components:\\{\"minecraft:enchantment_glint_override\":true}", m -> "tag:{Enchantments:[{}]}");
        c = swap(c, "equipment:\\{saddle:\\{id:\"minecraft:saddle\"(?:,Count:1b)?}}", m -> "SaddleItem:{id:\"minecraft:saddle\",Count:1b}");
        c = swap(c, "equipment:\\{((?:\\w+:\\{(?:[^{}]|\\{(?:[^{}]|\\{[^{}]*})*})*},?)*)}", m -> equipment(m[1]));
        c = swap(c, "(?i)\\battributes:\\[(.*?)]", m -> "Attributes:[" + m[1].replace("id:\"minecraft:jump_strength", "Name:\"minecraft:horse.jump_strength")
                .replaceAll("id:\"minecraft:(?!horse)", "Name:\"minecraft:generic.").replace("base:", "Base:") + "]");
        c = swap(c, "\\b(CustomName|text):\"([^\"]*)\"", m -> m[1] + ":'\"" + m[2] + "\"'");
        c = swap(c, "\\[(minecraft:)?(stored_)?enchantments=\\{([^}]*)}]", m -> "{" + (m[2] == null ? "Enchantments" : "StoredEnchantments") + ":["
                + m[3].replaceAll("\"?((?:minecraft:)?[a-z_]+)\"?:(\\d+)", "{id:\"$1\",lvl:$2s}") + "]}");
        c = swap(c, "\\[(minecraft:)?map_id=(\\d+)]", m -> "{map:" + m[2] + "}");
        c = swap(c, "(with|give @\\w) (\\S+)\\[damage=(\\d+)]", m -> m[1] + " " + m[2] + "{Damage:" + m[3] + "}");
        c = swap(c, "\\[minecraft:banner_patterns=\\[(.*)]]", m -> "{BlockEntityTag:{Patterns:[" + swap(m[1],
                "\\{pattern:\"minecraft:(\\w+)\",color:\"(\\w+)\"}", p -> "{Pattern:\"" + PATTERNS.get(p[1]) + "\",Color:" + DYES.indexOf(p[2]) + "}") + "]}}");
        c = swap(c, "\\[minecraft:written_book_content=\\{(.*),pages:\\[(.*)]}]", m -> "{" + m[1] + ",pages:[" + m[2] + "]}");
        return c;
    }

    /** equipment:{head:{..},mainhand:{..}} as the two lists this version has: feet to head, then the hands. */
    private static String equipment(String body) {
        Map<String, String> by = new java.util.HashMap<>();
        Matcher m = Pattern.compile("(\\w+):(\\{(?:[^{}]|\\{(?:[^{}]|\\{[^{}]*})*})*})").matcher(body);
        while (m.find()) by.put(m.group(1), m.group(2));
        java.util.function.Function<String, String> at = k -> by.getOrDefault(k, "{}");
        return "ArmorItems:[" + at.apply("feet") + "," + at.apply("legs") + "," + at.apply("chest") + "," + at.apply("head") + "],HandItems:["
                + at.apply("mainhand") + "," + at.apply("offhand") + "]";
    }

    private static String swap(String s, String find, java.util.function.Function<String[], String> with) {
        return Pattern.compile(find).matcher(s).replaceAll(r -> {
            String[] g = new String[r.groupCount() + 1];
            for (int i = 0; i < g.length; i++) g[i] = r.group(i);
            return Matcher.quoteReplacement(with.apply(g));
        });
    }

    /** Damage events name their kind by its number in this world. */
    static int typeId(net.minecraft.core.Holder<net.minecraft.world.damagesource.DamageType> type) {
        return net.minecraft.client.Minecraft.getInstance().level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE).getId(type.value());
    }
}
