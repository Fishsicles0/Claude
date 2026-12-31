package net.evadeclient.older.data;

import java.util.List;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

/** A signed book's pages. */
public record WrittenBookContent(List<Filterable<Component>> pages) {
    static WrittenBookContent read(ListTag pages) {
        return new WrittenBookContent(pages.stream().map(Tag::getAsString).map(s -> new Filterable<>(page(s), (Component) null)).toList());
    }

    private static Component page(String json) {
        try {
            Component c = Component.Serializer.fromJson(json);
            if (c != null) return c;
        } catch (Exception e) {
            // not JSON: the game shows the text as it is
        }
        return Component.literal(json);
    }
}
