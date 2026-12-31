package net.evadeclient.older;

/**
 * Up to 1.20.4 the game reads fonts with another library than later versions: the size is a line's height there, not the
 * letters', so all text came out about a fifth smaller and at another height, with the space before a letter counted twice.
 */
public interface EmSized {
    /** Sizes this font by its em, in picture pixels, and puts its letters where later versions do. */
    void evade$sizeByEm(int pixels);

    boolean evade$byEm();
}
