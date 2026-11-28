package net.evadeclient.gui.title;

/**
 * The "What's new" card on the main menu: the headline and highlights of the current release, as on the website's
 * changelog (site-src/pages/changelog.html). Update it with each feature release; the card links to the full
 * changelog. The card shows as many highlights as its height allows.
 */
public final class WhatsNew {
    private WhatsNew() {}

    public static final String VERSION = "v2.9.2";
    public static final String DATE = "28 Nov 2026";
    public static final String HEADLINE = "Cleaner cosmetic names and five new pets.";
    /** Short highlights, most important first. */
    public static final String[] POINTS = {
            "Five new pets: Jungle Parrot, Wolf Pup, Cave Bat, Baby Turtle and Pocket Axolotl",
            "Pets look around and blink, and never clip into you",
            "Clearer names for cosmetics and emotes",
    };
    public static final String URL = "https://evadeclient.com/changelog";
}
