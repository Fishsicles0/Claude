package net.evadeclient.gui.title;

import java.util.List;

/**
 * The "What's new" card on the main menu: the latest releases with their highlights, as on the website's changelog
 * (site-src/pages/changelog.html). Update it with each release (newest first); the card shows the newest release
 * and then as many earlier ones as its height allows, never cutting a highlight, and links to the full changelog.
 */
public final class WhatsNew {
    private WhatsNew() {}

    /** One release: its version, date, one-line summary and short highlights. */
    public record Release(String version, String date, String headline, List<String> points) {}

    public static final List<Release> RELEASES = List.of(
            new Release("v3.10.2", "2 Jan 2027", "Evade 3.10.2: Toggle Sprint stays on while you fight.", List.of(
                    "Pressing the sprint key while you run no longer turns sprint off",
                    "To turn it off, tap sprint when you aren't moving forward",
                    "Want the old way? Turn off Keep Sprint While Running in Toggle Sprint's settings")),
            new Release("v3.10.1", "31 Dec 2026", "Evade 3.10.1: Evade's look in the game is your choice. Only waypoints show by themselves.", List.of(
                    "Server Menus, Server Timers, the Team HUD, the Energy Bar and Evade's pause menu now start off",
                    "They were on by themselves before, so this update switches them off once. Turn on the ones you like",
                    "Waypoints a server sends, such as spawn and events, still show right away")),
            new Release("v3.10.0", "31 Dec 2026", "Evade 3.10: a Team HUD, moving lights, your own body in first person and Evade Shaders 3.1.", List.of(
                    "A Team HUD and an Energy Bar, on servers that send them",
                    "Instant Swing: your arm moves the moment you click",
                    "New mods, off by default: Dynamic Lights, First-Person Body, Player Animations, Smooth Hotbar and AFK Timer",
                    "Evade Shaders 3.1: clear water, moving lava, and Nether fog that hides as much as the plain game does",
                    "Server Waypoints: the Waypoints mod shows more of the waypoints servers send. There's a switch in its settings")),
            new Release("v3.9.1", "30 Dec 2026", "Evade 3.9.1: Evade Network's menus as Evade screens, a Wardrobe studio and Evade Shaders 3.0.", List.of(
                    "Server Menus: kits, shops, crates and events on Evade Network open as Evade screens. Prefer chests? Turn it off",
                    "Wardrobe studio: poses, light, close-ups and materials like metal, glass and holographic",
                    "Your cape's art shows on your elytra. Turn off Cape On Elytra for the plain one",
                    "Evade Shaders 3.0: a new sky, 3D clouds, new water and puddles",
                    "New PvP mods, off by default: Hit Sound, Hit Direction and Jump Timing")),
            new Release("v3.9.0", "30 Dec 2026", "Evade 3.9: new menus and HUD, one code for your whole setup, and Minecraft 26.4.1 and 1.8.9.", List.of(
                    "A new Evade menu, HUD Editor, Wardrobe, main menu, pause menu and server list, dark or light",
                    "One loadout code carries your HUD, mod settings and outfit",
                    "Target HUD: name, armor and distance of the player you're fighting, off by default",
                    "Browsing the whole Wardrobe no longer fills the game's memory",
                    "About 50 fixes across saving, profiles, replays, schematics and chat")),
            new Release("v3.8.6", "12 Dec 2026", "Evade 3.8.6: schematic ghosts near you look like the real blocks, and four new Angel capes.", List.of(
                    "Ghost Style: unbuilt blocks within 20 blocks of you show as the real block, see-through",
                    "The Block Info card says when a block is in a hidden layer",
                    "New free capes: Angel Skyline, Angel Drift, Angel Heart and Angel Vinyl")),
            new Release("v3.8.5", "11 Dec 2026", "Evade 3.8.5: the printer builds snow to the right height, and a free Angel 999 Cape.", List.of(
                    "The printer stacks snow layers, sea pickles and candles to the schematic's count",
                    "Snow on top of snow is printed too",
                    "New free cosmetic: the animated Angel 999 Cape")),
            new Release("v3.8.4", "11 Dec 2026", "Evade 3.8.4: the printer uses your whole inventory, and ghost blocks tell you what they are.", List.of(
                    "From Whole Inventory: the printer swaps blocks from your inventory into a free hotbar slot",
                    "Schematic Block Info: look at a ghost block to see its name, facing and how many you carry",
                    "Launcher 2.16.1: Play never opens a folder window when the Minecraft Launcher is missing")),
            new Release("v3.8.3", "10 Dec 2026", "Evade 3.8.3: schematic pastes on servers keep working after you join.", List.of(
                    "Fixed: on servers that allow it, Paste no longer says singleplayer only a few seconds after joining",
                    "Pressing Paste asks the server again if it hasn't answered yet",
                    "The website shows off Evade Network: play.evadenetwork.com")),
            new Release("v3.8.2", "10 Dec 2026", "Evade 3.8.2: the printer can turn you to place, and schematics paste on servers that allow it.", List.of(
                    "Turn To Place: the printer turns your view to place blocks that need you to face another way",
                    "Paste schematics on servers whose Evade plugin allows you, with undo",
                    "Server owners get an in-game menu to set Evade's rules")),
            new Release("v3.8.1", "10 Dec 2026", "Evade 3.8.1: a faster schematic printer, 10 million block pastes, sharper cosmetics and a free 999 cape.", List.of(
                    "The schematic printer goes up to 20 blocks a second, one every game tick",
                    "Paste in Singleplayer takes builds of up to 10 million blocks, with undo",
                    "Galaxy Swirl and Void Portal redrawn, and every item skin is a proper sword",
                    "The 999 cape is free for everyone")),
            new Release("v3.8.0", "9 Dec 2026", "Evade 3.8: settings history with undo, FPS Doctor, profile compare and faster frames in busy scenes.", List.of(
                    "Profiles > History lists every setting you changed, with Undo, and a daily copy for 14 days",
                    "FPS Doctor finds which visual mod costs you frames, and Evade warns you if a settings change drops your FPS",
                    "Compare two profiles and take any setting across; HUD widgets can show only while you hold a weapon, sneak and more",
                    "Server party, friend and duel requests pop up with Accept and Deny keys (F9 and F10)",
                    "Far mobs and far signs draw less, and the HUD is cached from 60 FPS, for more frames in busy places")),
            new Release("v3.7.0", "9 Dec 2026", "Evade 3.7: chat search, exact schematic placement, an injection guard and easier settings.", List.of(
                    "Press Ctrl+F in chat to show only the messages you're looking for",
                    "Schematics: type exact X, Y and Z, turn in exact steps, see whole big builds without lag, and a printer for servers that allow it",
                    "Cheat injectors and cheat clients close the game, and servers running Evade's plugin are told",
                    "Long settings pages open on the main settings first, and dragging a visual slider shows the game live",
                    "Every menu text is easier to read, the mod list filters On, Off and Pinned, and the Auto Clicker is gone")),
            new Release("v3.6.0", "8 Dec 2026", "Evade 3.6: tidier settings, new mods, smoother frames and menus in six languages.", List.of(
                    "Every mod's settings sit in named sections, with options that need a switch tucked under it",
                    "New mods: Nametags, Color Grading, 3D Skin Layers, Mount HUD, Pickup Feed, Inventory Search, Now Playing, WorldEdit Selection and more",
                    "Smoother frames: less garbage per frame, Dynamic Resolution, and Evade Shaders 2.1 with colored light",
                    "Change your skin in game, sync settings, and one-switch Minimal Mode",
                    "Menus in Spanish, Portuguese, German, French, Polish and Russian; key clashes get a one-click Fix")),
            new Release("v3.5.1", "6 Dec 2026", "Cosmetics fit properly: no skin showing through, and flat tool skins.", List.of(
                    "Your skin no longer shows through outfits: the armour closes its gaps and your skin's outer layer stays under it",
                    "Hats and masks sit just clear of your skin, so they no longer flicker",
                    "Item skins on pickaxes, axes, shovels, hoes, maces and spears are flat like the vanilla tools")),
            new Release("v3.5.0", "6 Dec 2026", "Evade 3.5: the Evade Redline set, skins on every tool and cleaner notifications.", List.of(
                    "New Evade Redline set: armour, wings, cap, mask, aura, blade and red lightning effects, all free",
                    "Item skins now cover pickaxes, axes, shovels, hoes, maces and spears, not just swords",
                    "Wings are a quarter smaller, and the Wardrobe has a Take off all button",
                    "Search finds settings, keys and typos; the Keybinds screen has a keyboard map",
                    "Notifications slide in cleanly, wrap long text, and cosmetics hide in combat by default")),
            new Release("v3.4.0", "6 Dec 2026", "Evade 3.4: play Minecraft 26.3, the newest version.", List.of(
                    "Evade now runs on Minecraft 26.3 as well as 1.21.11, with every module, cosmetics, Clips and replays",
                    "The launcher has a new Versions page: pick a Minecraft version and it opens (or makes) an instance for it",
                    "Each version gets the performance mods built for it, so mods never cross between versions",
                    "Your 1.21.11 instances stay exactly as they are")),
            new Release("v3.3.1", "6 Dec 2026", "Smoother frame rate with cosmetics, and outfits over armour.", List.of(
                    "Animated cosmetics cost far less frame rate: frames now blend in one quick pass",
                    "Outfits show while you wear armour (Cosmetics setting: Outfits Over Armour)",
                    "The Lava Lamp Cape is redrawn as a shaded chrome lamp with glowing wax")),
            new Release("v3.3.0", "5 Dec 2026", "Evade 3.3: full armour sets, bigger wings and a cosmetics store.", List.of(
                    "New Outfits: ten full armour sets from helm to boots, each animated and glowing",
                    "Wings are bigger and bend as they beat, many with swinging chains and charms",
                    "Every animated cosmetic now blends smoothly between frames, with no stepping",
                    "Over 50 more animated cosmetics and the Evade Redline Cloak, all free")),
            new Release("v3.2.1", "5 Dec 2026", "PvP Essentials pack, a smoother launcher and smoother clips.", List.of(
                    "New optional PvP Essentials pack: smaller held items, clear hit particles, no clouds or vignette",
                    "Turn it on in Performance or the Resource Packs screen; it is off until you do",
                    "The launcher shows animated loading and update screens with speed and time left",
                    "Evade Clips records every real frame, with truer colours")),
            new Release("v3.2.0", "5 Dec 2026", "Evade 3.2: twice the cosmetics, and every one is free.", List.of(
                    "Over 140 new cosmetics, most of them animated: capes, wings, hats, auras, pets, swords, emotes and effects",
                    "Every cosmetic is free for everyone: open the Wardrobe and wear anything",
                    "Capes ripple like cloth when you run, wings sway, hat tips and tails dangle, pets bob as you move",
                    "New particle shapes: helix and ribbon trails, shockwaves, lightning, fireworks and more")),
            new Release("v3.1.8", "3 Dec 2026", "Small polish: tidier Wardrobe, HUD editor and emote wheel.", List.of(
                    "The Wardrobe header has an icon tile like the other screens",
                    "Add widget marks the widget its preview is showing with a red edge",
                    "Emote wheel numbers stay readable over bright ground")),
            new Release("v3.1.7", "3 Dec 2026", "Settings fixes: your choices stay put.", List.of(
                    "Auto GG's gg and the Clock's am/pm no longer change after a restart",
                    "Scrolling a settings page no longer nudges the sliders, and a server's limit never overwrites your own value",
                    "A mod's Reset keeps its HUD position and can be undone",
                    "New installs: Zoom is on Z and Party Ping on R, so nothing clashes with Minecraft's own keys")),
            new Release("v3.1.6", "3 Dec 2026", "Auto Clicker upgrades: charge-aware hits and finer control.", List.of(
                    "Cooldown mode swings only once your own attack has fully charged, for full-strength hits",
                    "Only On Target clicks just when your crosshair is on a mob or player",
                    "A mining tool pauses the moment you aim at a block, and spears count as a weapon",
                    "CPS sliders now take half steps, like 11.5, still capped at 12")),
            new Release("v3.1.5", "3 Dec 2026", "The Auto Clicker is back, tuned for PvP.", List.of(
                    "Hold left, right or both, or use a Clicker Key, at up to 12 CPS and never more",
                    "No stall after a miss when you turn from one player to the next",
                    "Pause On Blocks only pauses when you mine, not when you aim across the ground")),
            new Release("v3.1.4", "2 Dec 2026", "Back to 3.1.1 while we look into a launch problem.", List.of(
                    "Evade 3.1.4 is the same as 3.1.1: the Auto Clicker and the 3.1.3 polish are paused for now",
                    "They will come back in a later update")),
            new Release("v3.1.1", "1 Dec 2026", "The 2.9 look is back, with everything 3.x added.", List.of(
                    "Red switches, red-lit mods in every view and the slimmer 2.9 title screen",
                    "Evade Glass only where it looks best: the title, emote wheel and HUD editor",
                    "Tidier small windows: full tool names, a logo that fits, windows sized to their content")),
            new Release("v3.1.0", "30 Nov 2026", "Evade 3.1: the new look, finished.", List.of(
                    "Seven polish rounds on 3.0: a steadier HUD at every window size, calmer red and clearer names",
                    "Evade Glass stays readable over anything, and every mod has its own icon",
                    "Key binds that read as actions, dialogs with real buttons, and a teal colour swatch")),
            new Release("v3.0.3", "30 Nov 2026", "Polish round three: calmer glass and clearer names.", List.of(
                    "Small windows move HUD widgets to the empty side instead of next to the crosshair",
                    "Key names you can read at a glance (Open world map, Save clip), and dialogs whose text fits",
                    "Lite glass panels stay readable over anything, and the colour picker has a teal swatch")),
            new Release("v3.0.2", "29 Nov 2026", "Polish round two: a steadier HUD and plainer words.", List.of(
                    "HUD widgets keep their order at every window size, and the compass stays on top",
                    "Every mod has its own icon, and dialogs have proper buttons",
                    "Plainer names and labels (Auto GG, Toggle Sprint, Save hotbar) with your settings kept")),
            new Release("v3.0.1", "29 Nov 2026", "Polish round: a cleaner HUD and calmer menus.", List.of(
                    "HUD widgets no longer overlap in small windows, and the panels stay dark over a bright sky",
                    "Less red: quieter toggles, neutral selections and text fields, one red button per screen",
                    "Clearer names (No Fog, Better Tooltips) and simpler key binding")),
            new Release("v3.0.0", "29 Nov 2026", "A whole new look: Evade 3.0.", List.of(
                    "Every menu, panel and editor rebuilt with sharper text, depth and smooth motion",
                    "Evade Glass: lit glass that bends the world behind it (Auto, Full, Lite or Off)",
                    "Pets restyled to fit Minecraft, and capes now face the right way")),
            new Release("v2.9.2", "28 Nov 2026", "Cleaner cosmetic names and five new pets.", List.of(
                    "Five new pets: Jungle Parrot, Wolf Pup, Cave Bat, Baby Turtle and Pocket Axolotl",
                    "Pets look around and blink, and never clip into you",
                    "Clearer names for cosmetics and emotes")),
            new Release("v2.9.1", "26 Nov 2026", "Every cosmetic upgraded.", List.of(
                    "All 130 cosmetics rebuilt to a stricter quality test",
                    "Shop previews in full resolution with real lighting",
                    "Tall hats and pets no longer cut off in the Wardrobe")),
            new Release("v2.9.0", "26 Nov 2026", "Schematics and technical tools.", List.of(
                    "Load schematics as a hologram, layer by layer, with a material list",
                    "Tech Info HUD, Tech Overlays and Placement Lock",
                    "54 new cosmetics, including 12 new emotes")));

    public static final String VERSION = RELEASES.get(0).version();
    public static final String DATE = RELEASES.get(0).date();
    public static final String HEADLINE = RELEASES.get(0).headline();
    public static final String URL = "https://evadeclient.com/changelog";
}
