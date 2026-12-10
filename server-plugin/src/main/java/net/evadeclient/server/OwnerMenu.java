/*
 * Evade Server API - Copyright (c) 2026 Evade Client contributors
 * SPDX-License-Identifier: MIT (see LICENSE)
 */
package net.evadeclient.server;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The owner menu ({@code /evade menu}): a chest menu where the server owner (or anyone with
 * {@code evade.command.menu}) switches Evade mods off, limits their number settings, picks per-world rules and flips
 * the plugin's own options. Every change is written to config.yml and sent to every Evade player at once, exactly as
 * if config.yml had been edited and {@code /evade reload} run. Works from any client: the menu is a normal chest menu.
 */
final class OwnerMenu implements Listener {
    static final String PERMISSION = "evade.command.menu";

    private static final TextColor RED = TextColor.color(0xFF3B3B);
    private static final TextColor GREEN = TextColor.color(0x55E07A);
    private static final TextColor GOLD = TextColor.color(0xFFC94A);
    private static final TextColor GRAY = NamedTextColor.GRAY;
    private static final TextColor DARK = NamedTextColor.DARK_GRAY;
    private static final TextColor WHITE = NamedTextColor.WHITE;

    private static final int ROWS = 6, SIZE = ROWS * 9, PAGE = 45;

    private enum Page { HOME, CATEGORY, LIMITS, WORLDS, PLAYERS, OTHER }

    /** One open menu: what it shows, and what each slot does when clicked. */
    static final class Holder implements InventoryHolder {
        final Page page;
        final String category;
        final String mod;
        int pageIndex;
        /** null = whole server, else the world whose rules are being edited. */
        final String world;
        final Map<Integer, Consumer<ClickType>> actions = new HashMap<>();
        Inventory inventory;
        /** Who clicked last (the menu's owner). */
        Player clicker;

        Holder(Page page, String category, String mod, int pageIndex, String world) {
            this.page = page;
            this.category = category;
            this.mod = mod;
            this.pageIndex = pageIndex;
            this.world = world;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final EvadePlugin plugin;
    private ModCatalog catalog;

    OwnerMenu(EvadePlugin plugin) {
        this.plugin = plugin;
        this.catalog = ModCatalog.load();
    }

    int modCount() {
        return catalog.size();
    }

    // ------------------------------------------------------------------ opening

    void openHome(Player p, String world) {
        open(p, new Holder(Page.HOME, null, null, 0, world));
    }

    private void open(Player p, Holder h) {
        Component title = switch (h.page) {
            case HOME -> text("Evade Server Menu", DARK);
            case CATEGORY -> text("Evade › " + h.category + scopeSuffix(h.world), DARK);
            case LIMITS -> text("Limits › " + h.mod + scopeSuffix(h.world), DARK);
            case WORLDS -> text("Evade › Which rules to edit", DARK);
            case PLAYERS -> text("Evade › Players", DARK);
            case OTHER -> text("Evade › Other rules" + scopeSuffix(h.world), DARK);
        };
        h.inventory = plugin.getServer().createInventory(h, SIZE, title);
        render(h);
        p.openInventory(h.inventory);
    }

    private static String scopeSuffix(String world) {
        return world == null ? "" : " (" + world + ")";
    }

    /** Re-draws every open owner menu (after a change, so two owners never look at stale switches). */
    void refreshAll() {
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            Inventory top = p.getOpenInventory().getTopInventory();
            if (top != null && top.getHolder() instanceof Holder h) render(h);
        }
    }

    /** Closes every open owner menu (plugin disable). */
    void closeAll() {
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            Inventory top = p.getOpenInventory().getTopInventory();
            if (top != null && top.getHolder() instanceof Holder) p.closeInventory();
        }
    }

    private void render(Holder h) {
        h.actions.clear();
        Inventory inv = h.inventory;
        inv.clear();
        switch (h.page) {
            case HOME -> renderHome(h);
            case CATEGORY -> renderCategory(h);
            case LIMITS -> renderLimits(h);
            case WORLDS -> renderWorlds(h);
            case PLAYERS -> renderPlayers(h);
            case OTHER -> renderOther(h);
        }
        ItemStack filler = item(Material.BLACK_STAINED_GLASS_PANE, text(" ", DARK), List.of());
        for (int i = 0; i < SIZE; i++) if (inv.getItem(i) == null && (h.page == Page.HOME || i >= PAGE)) inv.setItem(i, filler);
    }

    // ------------------------------------------------------------------ pages

    private void renderHome(Holder h) {
        FileConfiguration c = plugin.getConfig();
        int evade = plugin.evadePlayers().size();
        Set<String> off = effectiveDisabled(h.world);

        set(h, 4, item(Material.NETHER_STAR, text("Evade Server Menu", RED, true), List.of(
                text("Evade Server API " + plugin.getDescription().getVersion(), GRAY),
                text(evade + " Evade player" + (evade == 1 ? "" : "s") + " online", GRAY),
                Component.empty(),
                text("Switch Evade mods off and limit their", GRAY),
                text("settings for everyone on this server.", GRAY),
                text("Changes save to config.yml and reach", GRAY),
                text("every Evade player at once.", GRAY))), null);

        int[] slots = {19, 20, 21, 22, 23};
        Material[] icons = {Material.ENDER_EYE, Material.PAINTING, Material.COMPASS, Material.CHEST, Material.NAME_TAG};
        for (int i = 0; i < ModCatalog.CATEGORIES.size(); i++) {
            String cat = ModCatalog.CATEGORIES.get(i);
            List<ModCatalog.Mod> mods = catalog.in(cat);
            long n = mods.stream().filter(m -> off.contains(lower(m.name()))).count();
            List<Component> lore = new ArrayList<>();
            lore.add(text(mods.size() + " mods", GRAY));
            lore.add(n == 0 ? text("All allowed", GREEN) : text(n + " switched off", RED));
            lore.add(Component.empty());
            lore.add(text("Click to open", GOLD));
            set(h, slots[i], glint(item(icons[i], text(cat, WHITE, true), lore), n > 0),
                    click -> open(viewer(h), new Holder(Page.CATEGORY, cat, null, 0, h.world)));
        }

        boolean addonsOff = off.contains("@addons");
        set(h, 24, glint(item(Material.PISTON, text("Addon mods", WHITE, true), List.of(
                text("Mods other people made for Evade", GRAY),
                text("(through the Evade Addon API).", GRAY),
                Component.empty(),
                addonsOff ? text("Switched off", RED) : text("Allowed", GREEN),
                Component.empty(),
                text("Click to " + (addonsOff ? "allow them" : "switch them all off"), GOLD))), addonsOff),
                click -> toggleDisabled(viewer(h), h.world, "@addons", addonsOff ? "Addon mods allowed" : "Addon mods switched off"));

        List<String> other = otherRules(h.world);
        set(h, 25, item(Material.PAPER, text("Other rules", WHITE, true), List.of(
                text(other.isEmpty() ? "None" : other.size() + " name" + (other.size() == 1 ? "" : "s") + " Evade doesn't list", GRAY),
                text("(typos, or one addon's mods).", GRAY),
                Component.empty(),
                text("Click to see them", GOLD))),
                click -> open(viewer(h), new Holder(Page.OTHER, null, null, 0, h.world)));

        // Which rules are being edited.
        List<Component> scopeLore = new ArrayList<>();
        if (h.world == null) {
            scopeLore.add(text("Rules for every world.", GRAY));
            long worldsWithOwn = plugin.getServer().getWorlds().stream().filter(w -> worldHasOwnList(w.getName())).count();
            if (worldsWithOwn > 0) scopeLore.add(text(worldsWithOwn + " world(s) have their own mod list.", GRAY));
        } else {
            scopeLore.add(text("Rules for the world " + h.world + " only.", GRAY));
            scopeLore.add(text(worldHasOwnList(h.world) ? "It has its own mod list." : "It uses the whole-server mod list", GRAY));
            if (!worldHasOwnList(h.world)) scopeLore.add(text("until you change something here.", GRAY));
        }
        scopeLore.add(Component.empty());
        scopeLore.add(text("Click to pick a world", GOLD));
        set(h, 28, item(h.world == null ? Material.BEACON : Material.FILLED_MAP,
                text("Editing: " + (h.world == null ? "Whole server" : h.world), WHITE, true), scopeLore),
                click -> open(viewer(h), new Holder(Page.WORLDS, null, null, 0, h.world)));

        boolean welcome = c.getBoolean("welcome.enabled", true);
        set(h, 30, switchItem(Material.OAK_SIGN, "Welcome message", welcome,
                "A notification each Evade player sees", "when they join this server."),
                click -> setOption(viewer(h), "welcome.enabled", !welcome, "Welcome message " + (welcome ? "off" : "on")));
        boolean kick = c.getBoolean("guard.kick", true);
        set(h, 31, switchItem(Material.SHIELD, "Kick on cheat tool", kick,
                "Kick a player whose Evade found a", "cheat injector or cheat client."),
                click -> setOption(viewer(h), "guard.kick", !kick, "Kick on cheat tool " + (kick ? "off" : "on")));
        boolean logJoins = c.getBoolean("log-joins", true);
        set(h, 32, switchItem(Material.WRITABLE_BOOK, "Log Evade joins", logJoins,
                "Write each Evade player's version", "to the console when they join."),
                click -> setOption(viewer(h), "log-joins", !logJoins, "Log Evade joins " + (logJoins ? "off" : "on")));

        boolean paste = c.getBoolean("paste.enabled", true);
        set(h, 33, switchItem(Material.STRUCTURE_BLOCK, "Schematic paste", paste,
                "Let players with evade.paste paste", "the schematic they placed in Evade."),
                click -> setOption(viewer(h), "paste.enabled", !paste, "Schematic paste " + (paste ? "off" : "on")));

        set(h, 34, item(Material.PLAYER_HEAD, text("Players", WHITE, true), List.of(
                text(evade + " of " + plugin.getServer().getOnlinePlayers().size() + " online use Evade", GRAY),
                Component.empty(),
                text("Click to see who and which version", GOLD))),
                click -> open(viewer(h), new Holder(Page.PLAYERS, null, null, 0, h.world)));

        set(h, 47, item(Material.MILK_BUCKET, text("Allow everything", WHITE, true), List.of(
                text("Allow every mod and remove every", GRAY),
                text("limit in " + (h.world == null ? "the whole-server rules." : h.world + "'s rules."), GRAY),
                Component.empty(),
                text("Shift-click to do it", GOLD))),
                click -> {
                    if (click.isShiftClick()) allowEverything(viewer(h), h.world);
                    else hint(viewer(h), "Shift-click to allow everything.");
                });
        set(h, 49, item(Material.BARRIER, text("Close", RED, true), List.of()), click -> viewer(h).closeInventory());
        set(h, 51, item(Material.REPEATER, text("Reload config.yml", WHITE, true), List.of(
                text("After editing config.yml by hand.", GRAY),
                Component.empty(),
                text("Click to reload", GOLD))),
                click -> {
                    plugin.reload();
                    refreshAll();
                    done(viewer(h), "Reloaded config.yml");
                });
    }

    private void renderCategory(Holder h) {
        List<ModCatalog.Mod> mods = catalog.in(h.category);
        Set<String> off = effectiveDisabled(h.world);
        int pages = Math.max(1, (mods.size() + PAGE - 1) / PAGE);
        h.pageIndex = Math.min(h.pageIndex, pages - 1);
        for (int i = 0; i < PAGE; i++) {
            int idx = h.pageIndex * PAGE + i;
            if (idx >= mods.size()) break;
            ModCatalog.Mod m = mods.get(idx);
            boolean isOff = off.contains(lower(m.name()));
            List<Component> lore = new ArrayList<>();
            for (String line : wrap(m.description(), 36)) lore.add(text(line, GRAY));
            lore.add(Component.empty());
            lore.add(isOff ? text("● Switched off by this server", RED) : text("● Allowed", GREEN));
            Map<String, Object> limits = effectiveLimits(h.world, m.name());
            int shown = 0;
            for (Map.Entry<String, Object> e : limits.entrySet()) {
                if (shown++ == 3) { lore.add(text("  and " + (limits.size() - 3) + " more limits", GRAY)); break; }
                lore.add(text("  " + e.getKey() + ": " + describeLimit(e.getValue()), GOLD));
            }
            lore.add(Component.empty());
            lore.add(text(isOff ? "Click to allow it again" : "Click to switch it off", GOLD));
            if (!m.sliders().isEmpty()) lore.add(text("Right-click for number limits (" + m.sliders().size() + ")", GOLD));
            ItemStack it = item(isOff ? Material.GRAY_DYE : Material.LIME_DYE, text(m.name(), isOff ? RED : GREEN, true), lore);
            set(h, i, glint(it, !limits.isEmpty()), click -> {
                if (click.isRightClick() && !m.sliders().isEmpty()) {
                    open(viewer(h), new Holder(Page.LIMITS, h.category, m.name(), 0, h.world));
                } else if (click.isLeftClick()) {
                    toggleDisabled(viewer(h), h.world, m.name(), m.name() + (isOff ? " allowed" : " switched off"));
                }
            });
        }
        set(h, 45, item(Material.ARROW, text("Back", WHITE, true), List.of()), click -> openHome(viewer(h), h.world));
        if (h.pageIndex > 0)
            set(h, 46, item(Material.SPECTRAL_ARROW, text("Previous page", WHITE, true), List.of()), click -> { h.pageIndex--; render(h); });
        if (h.pageIndex < pages - 1)
            set(h, 52, item(Material.SPECTRAL_ARROW, text("Next page", WHITE, true), List.of()), click -> { h.pageIndex++; render(h); });
        set(h, 48, item(Material.RED_CONCRETE, text("Switch all off", RED, true), List.of(
                text("Every " + h.category + " mod.", GRAY), Component.empty(), text("Shift-click to do it", GOLD))),
                click -> {
                    if (!click.isShiftClick()) { hint(viewer(h), "Shift-click to switch every " + h.category + " mod off."); return; }
                    setMany(viewer(h), h.world, mods, true);
                });
        set(h, 49, scopeBadge(h.world), null);
        set(h, 50, item(Material.LIME_CONCRETE, text("Allow all", GREEN, true), List.of(
                text("Every " + h.category + " mod.", GRAY), Component.empty(), text("Click to do it", GOLD))),
                click -> setMany(viewer(h), h.world, mods, false));
    }

    private void renderLimits(Holder h) {
        ModCatalog.Mod m = catalog.get(h.mod);
        if (m == null) { set(h, 45, item(Material.ARROW, text("Back", WHITE, true), List.of()), click -> openHome(viewer(h), h.world)); return; }
        Map<String, Object> own = limitsAt(h.world, m.name());
        Map<String, Object> inherited = h.world == null ? Map.of() : limitsAt(null, m.name());
        for (int i = 0; i < m.sliders().size() && i < PAGE; i++) {
            ModCatalog.Slider s = m.sliders().get(i);
            Object limit = find(own, s.name());
            Object fromServer = limit == null ? find(inherited, s.name()) : null;
            double step = step(s);
            List<Component> lore = new ArrayList<>();
            lore.add(text("In Evade: " + fmt(s.min()) + " to " + fmt(s.max()) + ", default " + fmt(s.def()), GRAY));
            if (limit != null) lore.add(text("Server limit: " + describeLimit(limit), GOLD));
            else if (fromServer != null) lore.add(text("Whole-server limit: " + describeLimit(fromServer), GOLD));
            else lore.add(text("No limit", GREEN));
            lore.add(Component.empty());
            lore.add(text("Left-click: lower the max by " + fmt(step), GOLD));
            lore.add(text("Right-click: raise the max by " + fmt(step), GOLD));
            lore.add(text("Shift-click: remove this limit", GOLD));
            ItemStack it = item(limit != null ? Material.REPEATER : Material.COMPARATOR,
                    text(s.name(), limit != null ? GOLD : WHITE, true), lore);
            set(h, i, glint(it, limit != null), click -> adjustLimit(viewer(h), h.world, m, s, limit, fromServer, click));
        }
        set(h, 45, item(Material.ARROW, text("Back", WHITE, true), List.of()),
                click -> open(viewer(h), new Holder(Page.CATEGORY, h.category == null ? m.category() : h.category, null, 0, h.world)));
        set(h, 49, item(Material.BOOK, text(m.name() + " limits", WHITE, true), List.of(
                text("Evade players can't set these past", GRAY),
                text("the limit while on this server. Their", GRAY),
                text("own setting comes back when they leave.", GRAY),
                Component.empty(),
                text("Shift-click to remove every limit", GOLD))),
                click -> {
                    if (!click.isShiftClick()) return;
                    setPath(limitsPath(h.world) + "." + modKey(h.world, m.name()), null);
                    apply(viewer(h), "Removed every " + m.name() + " limit" + scopeSuffix(h.world));
                });
        set(h, 53, scopeBadge(h.world), null);
    }

    private void renderWorlds(Holder h) {
        set(h, 0, glint(item(Material.BEACON, text("Whole server", WHITE, true), List.of(
                text("Rules for every world. A world with", GRAY),
                text("its own mod list uses that instead.", GRAY),
                Component.empty(),
                text("Click to edit these", GOLD))), h.world == null),
                click -> openHome(viewer(h), null));
        int slot = 9;
        for (World w : plugin.getServer().getWorlds()) {
            if (slot >= PAGE) break;
            String name = w.getName();
            boolean own = worldHasOwnList(name);
            Material icon = switch (w.getEnvironment()) {
                case NETHER -> Material.NETHERRACK;
                case THE_END -> Material.END_STONE;
                default -> Material.GRASS_BLOCK;
            };
            List<Component> lore = new ArrayList<>();
            lore.add(text(w.getPlayers().size() + " player(s) here", GRAY));
            lore.add(own ? text("Own mod list: " + effectiveDisabled(name).size() + " off", GOLD) : text("Uses the whole-server mod list", GRAY));
            lore.add(Component.empty());
            lore.add(text("Click to edit this world's rules", GOLD));
            if (own) lore.add(text("Shift-right-click: back to the whole-server list", GOLD));
            set(h, slot++, glint(item(icon, text(name, WHITE, true), lore), name.equals(h.world)), click -> {
                if (own && click == ClickType.SHIFT_RIGHT) {
                    setPath(worldPath(name) + "." + "disabled-mods", null);
                    apply(viewer(h), name + " uses the whole-server mod list again");
                } else {
                    openHome(viewer(h), name);
                }
            });
        }
        set(h, 45, item(Material.ARROW, text("Back", WHITE, true), List.of()), click -> openHome(viewer(h), h.world));
    }

    private void renderPlayers(Holder h) {
        List<Player> online = new ArrayList<>(plugin.getServer().getOnlinePlayers());
        online.sort((a, b) -> Boolean.compare(plugin.info(b) != null, plugin.info(a) != null));
        int pages = Math.max(1, (online.size() + PAGE - 1) / PAGE);
        h.pageIndex = Math.min(h.pageIndex, pages - 1);
        for (int i = 0; i < PAGE; i++) {
            int idx = h.pageIndex * PAGE + i;
            if (idx >= online.size()) break;
            Player p = online.get(idx);
            EvadeClientInfo info = plugin.info(p);
            List<Component> lore = new ArrayList<>();
            if (info != null) {
                lore.add(text("Evade Client " + info.version(), GREEN));
                lore.add(text("API " + info.api() + ", " + info.features().size() + " features", GRAY));
                lore.add(text("World: " + p.getWorld().getName(), GRAY));
            } else {
                lore.add(text(plugin.isLegacy(p) ? "Older Evade Client (rules only)" : "Not using Evade Client", GRAY));
            }
            ItemStack head = item(Material.PLAYER_HEAD, text(p.getName(), info != null ? WHITE : GRAY, true), lore);
            if (head.getItemMeta() instanceof SkullMeta sm) {
                sm.setOwningPlayer(p);
                head.setItemMeta(sm);
            }
            set(h, i, head, null);
        }
        set(h, 45, item(Material.ARROW, text("Back", WHITE, true), List.of()), click -> openHome(viewer(h), h.world));
        if (h.pageIndex > 0)
            set(h, 46, item(Material.SPECTRAL_ARROW, text("Previous page", WHITE, true), List.of()), click -> { h.pageIndex--; render(h); });
        if (h.pageIndex < pages - 1)
            set(h, 52, item(Material.SPECTRAL_ARROW, text("Next page", WHITE, true), List.of()), click -> { h.pageIndex++; render(h); });
    }

    private void renderOther(Holder h) {
        List<String> other = otherRules(h.world);
        for (int i = 0; i < other.size() && i < PAGE; i++) {
            String name = other.get(i);
            set(h, i, item(Material.PAPER, text(name, RED, true), List.of(
                    text(name.startsWith("@addon:") ? "Switches off one addon's mods." : "Not a mod name Evade knows.", GRAY),
                    Component.empty(),
                    text("Click to remove it", GOLD))),
                    click -> toggleDisabled(viewer(h), h.world, name, "Removed " + name));
        }
        if (other.isEmpty()) set(h, 22, item(Material.LIME_DYE, text("Nothing here", GREEN, true), List.of(
                text("Every name in the mod list is one", GRAY), text("Evade knows.", GRAY))), null);
        set(h, 45, item(Material.ARROW, text("Back", WHITE, true), List.of()), click -> openHome(viewer(h), h.world));
        set(h, 49, scopeBadge(h.world), null);
    }

    // ------------------------------------------------------------------ clicks

    @EventHandler(ignoreCancelled = false)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder h)) return;
        event.setCancelled(true); // nothing moves in or out of the menu, shift-clicks from the player's inventory included
        if (!(event.getWhoClicked() instanceof Player p)) return;
        if (event.getClickedInventory() != event.getView().getTopInventory()) return;
        Consumer<ClickType> action = h.actions.get(event.getRawSlot());
        if (action == null) return;
        if (!p.hasPermission(PERMISSION)) {
            p.closeInventory();
            p.sendMessage(EvadeCommand.PREFIX + "§cYou don't have permission to do that.");
            return;
        }
        h.clicker = p;
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.2f);
        try {
            action.accept(event.getClick());
        } catch (RuntimeException e) {
            plugin.getLogger().log(java.util.logging.Level.WARNING, "Owner menu click failed", e);
            p.sendMessage(EvadeCommand.PREFIX + "§cThat didn't work: " + e.getMessage());
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) event.setCancelled(true);
    }

    // ------------------------------------------------------------------ changes

    private void toggleDisabled(Player p, String world, String name, String message) {
        List<String> list = new ArrayList<>(editableList(world));
        boolean removed = list.removeIf(s -> s.equalsIgnoreCase(name));
        if (!removed) list.add(name);
        setPath(disabledPath(world), list);
        apply(p, message + scopeSuffix(world));
    }

    private void setMany(Player p, String world, List<ModCatalog.Mod> mods, boolean off) {
        List<String> list = new ArrayList<>(editableList(world));
        for (ModCatalog.Mod m : mods) {
            list.removeIf(s -> s.equalsIgnoreCase(m.name()));
            if (off) list.add(m.name());
        }
        setPath(disabledPath(world), list);
        apply(p, (off ? "Switched off " : "Allowed ") + mods.size() + " mods" + scopeSuffix(world));
    }

    private void allowEverything(Player p, String world) {
        setPath(disabledPath(world), new ArrayList<String>());
        setPath(limitsPath(world), null);
        apply(p, "Everything allowed" + scopeSuffix(world));
    }

    private void setOption(Player p, String path, boolean value, String message) {
        plugin.getConfig().set(path, value);
        apply(p, message);
    }

    private void adjustLimit(Player p, String world, ModCatalog.Mod m, ModCatalog.Slider s, Object current, Object inherited, ClickType click) {
        String path = limitsPath(world) + "." + modKey(world, m.name()) + "." + settingKey(world, m.name(), s.name());
        if (click.isShiftClick()) {
            if (current == null) return;
            setPath(path, null);
            apply(p, m.name() + " " + s.name() + ": no limit" + scopeSuffix(world));
            return;
        }
        double step = step(s);
        Object base = current != null ? current : inherited;
        double max = maxOf(base);
        Double min = minOf(base);
        if (Double.isNaN(max)) max = click.isLeftClick() ? Math.min(s.def(), s.max()) + step : s.max();
        double next = click.isLeftClick() ? max - step : max + step;
        next = round(Math.max(s.min(), next), step);
        if (min != null && next < min) next = min;
        if (next >= s.max() && min == null) {
            setPath(path, null);
            apply(p, m.name() + " " + s.name() + ": no limit" + scopeSuffix(world));
            return;
        }
        next = Math.min(next, s.max());
        Object value = number(next);
        if (min != null) {
            Map<String, Object> both = new java.util.LinkedHashMap<>();
            both.put("min", number(min));
            both.put("max", value);
            value = both;
        }
        setPath(path, value);
        apply(p, m.name() + " " + s.name() + ": " + describeLimit(value) + scopeSuffix(world));
    }

    /** Saves config.yml, re-sends the rules to every Evade player and re-draws open menus. */
    private void apply(Player p, String message) {
        plugin.saveConfig();
        plugin.reload();
        refreshAll();
        plugin.getLogger().info(p.getName() + " (owner menu): " + message);
        done(p, message);
    }

    private void done(Player p, String message) {
        p.sendActionBar(text(message, GREEN));
    }

    private void hint(Player p, String message) {
        p.sendActionBar(text(message, GOLD));
    }

    // ------------------------------------------------------------------ config.yml

    private void setPath(String path, Object value) {
        plugin.getConfig().set(path, value);
    }

    /**
     * A mod or setting name as a config.yml key. Keys can't hold a dot (it splits the path), so "1.7 Animations" is
     * written "1-7 Animations": Evade matches limit names ignoring everything but letters and digits.
     */
    static String key(String name) {
        return name.replace('.', '-');
    }

    /** Lower case, letters and digits only: how Evade matches mod and setting names in limits. */
    static String norm(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (char c : s.toLowerCase(Locale.ROOT).toCharArray()) if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) b.append(c);
        return b.toString();
    }

    /** The config key a world uses (an existing key in any case, else the world's own name). */
    private String worldKey(String world) {
        ConfigurationSection ws = plugin.getConfig().getConfigurationSection("worlds");
        if (ws != null) for (String k : ws.getKeys(false)) if (k.equalsIgnoreCase(world)) return k;
        return world;
    }

    private String worldPath(String world) {
        return "worlds" + "." + worldKey(world);
    }

    private String disabledPath(String world) {
        return world == null ? "disabled-mods" : worldPath(world) + "." + "disabled-mods";
    }

    private String limitsPath(String world) {
        return world == null ? "settings" : worldPath(world) + "." + "settings";
    }

    private boolean worldHasOwnList(String world) {
        return plugin.getConfig().isList(disabledPath(world));
    }

    /** The list a click edits: the world's own (started from a copy of the whole-server list) or the global one. */
    private List<String> editableList(String world) {
        FileConfiguration c = plugin.getConfig();
        if (world != null && !c.isList(disabledPath(world))) return c.getStringList("disabled-mods");
        return c.getStringList(disabledPath(world));
    }

    /** Lower-case names switched off where {@code world} is (null = the whole-server list). */
    private Set<String> effectiveDisabled(String world) {
        Set<String> out = new LinkedHashSet<>();
        for (String s : editableList(world)) out.add(lower(s));
        return out;
    }

    /** Names in the list that aren't Evade mods (or are "@addon:..." rules). */
    private List<String> otherRules(String world) {
        List<String> out = new ArrayList<>();
        for (String s : editableList(world)) if (catalog.get(s) == null && !s.equalsIgnoreCase("@addons")) out.add(s);
        return out;
    }

    /** Setting -> limit as written in config.yml at {@code world}'s level (not merged). */
    private Map<String, Object> limitsAt(String world, String mod) {
        ConfigurationSection s = plugin.getConfig().getConfigurationSection(limitsPath(world));
        if (s == null) return Map.of();
        String want = norm(mod);
        for (Map.Entry<String, Object> e : s.getValues(false).entrySet()) {
            if (!norm(e.getKey()).equals(want) || !(e.getValue() instanceof ConfigurationSection ms)) continue;
            Map<String, Object> out = new java.util.LinkedHashMap<>();
            for (Map.Entry<String, Object> v : ms.getValues(false).entrySet())
                out.put(v.getKey(), v.getValue() instanceof ConfigurationSection cs ? cs.getValues(false) : v.getValue());
            return out;
        }
        return Map.of();
    }

    /** What applies in {@code world}: the whole-server limits with the world's on top. */
    private Map<String, Object> effectiveLimits(String world, String mod) {
        Map<String, Object> out = new java.util.LinkedHashMap<>(limitsAt(null, mod));
        if (world != null) out.putAll(limitsAt(world, mod));
        return out;
    }

    /** The key a mod already has under {@code world}'s settings (any spelling Evade accepts), else a new one. */
    private String modKey(String world, String mod) {
        ConfigurationSection s = plugin.getConfig().getConfigurationSection(limitsPath(world));
        if (s != null) for (String k : s.getKeys(false)) if (norm(k).equals(norm(mod))) return k;
        return key(mod);
    }

    /** The key a setting already has in config.yml, so a click edits it instead of adding a twin. */
    private String settingKey(String world, String mod, String setting) {
        for (String k : limitsAt(world, mod).keySet()) if (norm(k).equals(norm(setting))) return k;
        return key(setting);
    }

    private static Object find(Map<String, Object> limits, String setting) {
        for (Map.Entry<String, Object> e : limits.entrySet()) if (norm(e.getKey()).equals(norm(setting))) return e.getValue();
        return null;
    }

    // ------------------------------------------------------------------ helpers

    private static double maxOf(Object limit) {
        if (limit instanceof Number n) return n.doubleValue();
        if (limit instanceof Map<?, ?> m && m.get("max") instanceof Number n) return n.doubleValue();
        return Double.NaN;
    }

    private static Double minOf(Object limit) {
        return limit instanceof Map<?, ?> m && m.get("min") instanceof Number n ? n.doubleValue() : null;
    }

    static String describeLimit(Object limit) {
        if (limit instanceof Number n) return "at most " + fmt(n.doubleValue());
        if (limit instanceof Map<?, ?> m) {
            Object lo = m.get("min"), hi = m.get("max");
            if (lo instanceof Number a && hi instanceof Number b) return fmt(a.doubleValue()) + " to " + fmt(b.doubleValue());
            if (lo instanceof Number a) return "at least " + fmt(a.doubleValue());
            if (hi instanceof Number b) return "at most " + fmt(b.doubleValue());
        }
        return String.valueOf(limit);
    }

    /** About a twentieth of the range, rounded to 1, 2 or 5 times a power of ten. */
    static double step(ModCatalog.Slider s) {
        double raw = (s.max() - s.min()) / 20;
        if (raw <= 0) return 1;
        double pow = Math.pow(10, Math.floor(Math.log10(raw)));
        double f = raw / pow;
        double nice = f < 1.5 ? 1 : f < 3.5 ? 2 : f < 7.5 ? 5 : 10;
        return nice * pow;
    }

    private static double round(double v, double step) {
        return BigDecimal.valueOf(Math.round(v / step) * step).setScale(6, java.math.RoundingMode.HALF_UP).doubleValue();
    }

    private static Object number(double v) {
        return v == Math.rint(v) && Math.abs(v) < 1e9 ? (Object) (int) v : (Object) v;
    }

    static String fmt(double v) {
        return BigDecimal.valueOf(v).stripTrailingZeros().toPlainString();
    }

    private static String lower(String s) {
        return s.toLowerCase(Locale.ROOT);
    }

    private static Player viewer(Holder h) {
        return h.clicker;
    }

    private static void set(Holder h, int slot, ItemStack item, Consumer<ClickType> action) {
        h.inventory.setItem(slot, item);
        if (action != null) h.actions.put(slot, action);
    }

    private ItemStack scopeBadge(String world) {
        return item(world == null ? Material.BEACON : Material.FILLED_MAP,
                text("Editing: " + (world == null ? "Whole server" : world), WHITE, true),
                List.of(text("Change it on the first page.", GRAY)));
    }

    private static ItemStack switchItem(Material icon, String name, boolean on, String line1, String line2) {
        return glint(item(icon, text(name, WHITE, true), List.of(
                text(line1, GRAY), text(line2, GRAY), Component.empty(),
                on ? text("● On", GREEN) : text("● Off", RED),
                Component.empty(),
                text("Click to switch " + (on ? "off" : "on"), GOLD))), on);
    }

    private static ItemStack item(Material material, Component name, List<Component> lore) {
        ItemStack it = new ItemStack(material);
        ItemMeta meta = it.getItemMeta();
        if (meta != null) {
            meta.displayName(name);
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.values());
            it.setItemMeta(meta);
        }
        return it;
    }

    private static ItemStack glint(ItemStack it, boolean on) {
        ItemMeta meta = it.getItemMeta();
        if (meta != null && on) {
            meta.setEnchantmentGlintOverride(true);
            it.setItemMeta(meta);
        }
        return it;
    }

    private static Component text(String s, TextColor color) {
        return text(s, color, false);
    }

    private static Component text(String s, TextColor color, boolean bold) {
        return Component.text(s, color).decoration(TextDecoration.ITALIC, false).decoration(TextDecoration.BOLD, bold);
    }

    static List<String> wrap(String s, int width) {
        List<String> out = new ArrayList<>();
        if (s == null || s.isBlank()) return out;
        StringBuilder line = new StringBuilder();
        for (String word : s.split("\\s+")) {
            if (line.length() > 0 && line.length() + 1 + word.length() > width) {
                out.add(line.toString());
                line.setLength(0);
            }
            if (line.length() > 0) line.append(' ');
            line.append(word);
        }
        if (line.length() > 0) out.add(line.toString());
        return out.size() > 6 ? new ArrayList<>(out.subList(0, 6)) : out;
    }
}
