package net.evadeclient.util;

import net.evadeclient.module.mods.Performance;

import java.util.Collection;
import java.util.Iterator;
import java.util.NoSuchElementException;

/**
 * One reusable iterator over a snapshot array, refreshed when the collection's size changes (ModelPartLoopMixin).
 * A class of its own: inside the mixin, the game's log warned about it at every start.
 */
public final class PartIterator implements Iterator<Object> {
    private Object[] items = new Object[0];
    /** The map or list the snapshot was taken from (a map's values() view may be a new object each call). */
    private Object source;
    private int i;
    private boolean busy;

    public boolean busy() { return busy; }

    public PartIterator start(Collection<?> c, Object owner) {
        if (owner != source || c.size() != items.length) {
            items = c.toArray();
            source = owner;
        }
        i = 0;
        busy = items.length > 0;
        Performance.modelLoopsReused++;
        return this;
    }

    @Override public boolean hasNext() {
        if (i < items.length) return true;
        busy = false;
        return false;
    }

    @Override public Object next() {
        if (i >= items.length) throw new NoSuchElementException();
        return items[i++];
    }
}
