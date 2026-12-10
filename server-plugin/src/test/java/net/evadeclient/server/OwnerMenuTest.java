/*
 * Evade Server API - Copyright (c) 2026 Evade Client contributors
 * SPDX-License-Identifier: MIT (see LICENSE)
 */
package net.evadeclient.server;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class OwnerMenuTest {
    private ServerMock server;
    private EvadePlugin plugin;
    private PlayerMock owner;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        server.addSimpleWorld("world");
        plugin = MockBukkit.load(EvadePlugin.class);
        owner = server.addPlayer("Owner");
        owner.setOp(true);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private OwnerMenu.Holder open() {
        assertTrue(owner.performCommand("evade menu"));
        return holder();
    }

    private OwnerMenu.Holder holder() {
        Inventory top = owner.getOpenInventory().getTopInventory();
        assertInstanceOf(OwnerMenu.Holder.class, top.getHolder(), "the owner menu is open");
        return (OwnerMenu.Holder) top.getHolder();
    }

    private InventoryClickEvent click(int slot, ClickType type) {
        InventoryView view = owner.getOpenInventory();
        InventoryClickEvent e = new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER, slot, type, InventoryAction.PICKUP_ALL);
        server.getPluginManager().callEvent(e);
        return e;
    }

    private static String name(ItemStack it) {
        return PlainTextComponentSerializer.plainText().serialize(it.getItemMeta().displayName());
    }

    private int slotOf(String itemName) {
        Inventory top = owner.getOpenInventory().getTopInventory();
        for (int i = 0; i < top.getSize(); i++) {
            ItemStack it = top.getItem(i);
            if (it != null && it.hasItemMeta() && it.getItemMeta().hasDisplayName() && name(it).equals(itemName)) return i;
        }
        fail("no item called " + itemName + " in the open menu");
        return -1;
    }

    private YamlConfiguration onDisk() {
        return YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "config.yml"));
    }

    @Test
    void homeShowsCategoriesAndOptions() {
        OwnerMenu.Holder h = open();
        Inventory top = h.getInventory();
        assertEquals(54, top.getSize());
        assertEquals(Material.NETHER_STAR, top.getItem(4).getType());
        for (String cat : ModCatalog.CATEGORIES) slotOf(cat);
        slotOf("Welcome message");
        slotOf("Kick on cheat tool");
        slotOf("Schematic paste");
        slotOf("Editing: Whole server");
        assertTrue(plugin.menu().modCount() > 100, "the mod list from the client is built into the jar");
    }

    @Test
    void playersWithoutPermissionCantOpenOrClick() {
        PlayerMock guest = server.addPlayer("Guest");
        guest.performCommand("evade menu");
        Inventory top = guest.getOpenInventory().getTopInventory();
        assertFalse(top != null && top.getHolder() instanceof OwnerMenu.Holder);
    }

    @Test
    void consoleGetsAHint() {
        assertTrue(server.dispatchCommand(server.getConsoleSender(), "evade menu"));
    }

    @Test
    void switchingAModOffSavesAndSendsRules() {
        open();
        click(slotOf("Controls"), ClickType.LEFT);
        assertEquals("Controls", holder().category);
        int freelook = slotOf("Freelook");
        // The default config already switches Freelook off; one click allows it, the next switches it off again.
        boolean wasOff = plugin.settings().disabledMods.stream().anyMatch(s -> s.equalsIgnoreCase("Freelook"));
        assertTrue(wasOff);
        assertEquals(Material.GRAY_DYE, holder().getInventory().getItem(freelook).getType());
        click(freelook, ClickType.LEFT);
        assertFalse(plugin.settings().disabledMods.stream().anyMatch(s -> s.equalsIgnoreCase("Freelook")));
        assertFalse(onDisk().getStringList("disabled-mods").contains("Freelook"));
        assertEquals(Material.LIME_DYE, holder().getInventory().getItem(freelook).getType(), "the menu re-draws");

        click(slotOf("Zoom"), ClickType.LEFT);
        assertTrue(plugin.settings().disabledMods.contains("Zoom"));
        assertTrue(onDisk().getStringList("disabled-mods").contains("Zoom"));
    }

    @Test
    void menuItemsCantBeTaken() {
        open();
        InventoryClickEvent e = click(4, ClickType.LEFT);
        assertTrue(e.isCancelled());
        InventoryClickEvent shift = click(60, ClickType.SHIFT_LEFT); // the player's own inventory below the menu
        assertTrue(shift.isCancelled());
    }

    @Test
    void numberLimitsStepDownAndClear() {
        open();
        click(slotOf("Controls"), ClickType.LEFT);
        click(slotOf("Zoom"), ClickType.RIGHT);
        assertEquals("Zoom", holder().mod);
        int maxZoom = slotOf("Max Zoom");
        click(maxZoom, ClickType.LEFT); // first click: the default (50)
        Object v = plugin.settings().settings.get("Zoom").get("Max Zoom");
        assertEquals(50, ((Number) v).intValue());
        click(maxZoom, ClickType.LEFT); // one step (10) lower
        assertEquals(40, ((Number) plugin.settings().settings.get("Zoom").get("Max Zoom")).intValue());
        click(maxZoom, ClickType.RIGHT);
        assertEquals(50, ((Number) plugin.settings().settings.get("Zoom").get("Max Zoom")).intValue());
        click(maxZoom, ClickType.SHIFT_LEFT);
        Map<String, Object> zoom = plugin.settings().settings.get("Zoom");
        assertTrue(zoom == null || !zoom.containsKey("Max Zoom"));
    }

    @Test
    void namesWithDotsStayOneKey() {
        open();
        click(slotOf("Visuals"), ClickType.LEFT);
        // 1.7 Animations may be on page 1 or 2 of Visuals.
        if (!hasItem("1.7 Animations")) click(52, ClickType.LEFT);
        click(slotOf("1.7 Animations"), ClickType.RIGHT);
        int slot = owner.getOpenInventory().getTopInventory().getItem(0) == null ? -1 : 0;
        assertEquals(0, slot);
        click(0, ClickType.LEFT);
        ConfigurationSection settings = onDisk().getConfigurationSection("settings");
        // A dot would split the YAML path (1 -> 7 Animations), so the key is written 1-7 Animations; Evade matches
        // limit names on letters and digits only, so the client still finds the mod.
        assertTrue(settings.getValues(false).containsKey("1-7 Animations"), "saved as one key: " + settings.getValues(true).keySet());
        assertEquals(1, plugin.settings().settings.get("1-7 Animations").size());
        assertTrue(owner.getOpenInventory().getTopInventory().getItem(0).getType() == Material.REPEATER, "the menu shows the limit");
    }

    private boolean hasItem(String itemName) {
        Inventory top = owner.getOpenInventory().getTopInventory();
        for (ItemStack it : top.getContents())
            if (it != null && it.hasItemMeta() && it.getItemMeta().hasDisplayName() && name(it).equals(itemName)) return true;
        return false;
    }

    @Test
    void worldRulesStartFromTheWholeServerList() {
        open();
        click(slotOf("Editing: Whole server"), ClickType.LEFT);
        click(slotOf("world"), ClickType.LEFT);
        assertEquals("world", holder().world);
        click(slotOf("Controls"), ClickType.LEFT);
        click(slotOf("Zoom"), ClickType.LEFT);
        List<String> worldList = plugin.settings().disabledModsFor("world");
        assertTrue(worldList.contains("Zoom"));
        assertTrue(worldList.stream().anyMatch(s -> s.equalsIgnoreCase("Freelook")), "copied from the whole-server list");
        assertFalse(plugin.settings().disabledMods.contains("Zoom"), "the whole-server list is unchanged");
        assertTrue(onDisk().getStringList("worlds.world.disabled-mods").contains("Zoom"));
    }

    @Test
    void allowEverythingNeedsShiftClick() {
        open();
        int slot = slotOf("Allow everything");
        click(slot, ClickType.LEFT);
        assertFalse(plugin.settings().disabledMods.isEmpty());
        click(slot, ClickType.SHIFT_LEFT);
        assertTrue(plugin.settings().disabledMods.isEmpty());
    }

    @Test
    void optionsToggle() {
        open();
        assertTrue(plugin.settings().welcomeEnabled);
        click(slotOf("Welcome message"), ClickType.LEFT);
        assertFalse(plugin.settings().welcomeEnabled);
        assertFalse(onDisk().getBoolean("welcome.enabled", true));
        // Comments in config.yml survive the save.
        String text;
        try {
            text = java.nio.file.Files.readString(new File(plugin.getDataFolder(), "config.yml").toPath(), StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
        assertTrue(text.contains("#"), "comments kept");
    }
}
