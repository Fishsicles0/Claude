package net.evadeclient.older.data;

/** A filled map's number. */
public record MapId(int id) {
    public String key() { return net.minecraft.world.item.MapItem.makeKey(id); }
}
