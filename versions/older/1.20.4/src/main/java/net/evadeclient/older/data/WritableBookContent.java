package net.evadeclient.older.data;

import java.util.List;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** A book and quill's pages. */
public record WritableBookContent(List<Filterable<String>> pages) {
    static WritableBookContent read(ListTag pages) {
        return new WritableBookContent(pages.stream().map(Tag::getAsString).map(s -> new Filterable<>(s, (String) null)).toList());
    }
}
