package net.evadeclient.module.mods;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.setting.KeySetting;
import net.evadeclient.setting.NumberSetting;
import net.evadeclient.util.Keys;
import net.evadeclient.util.Notifications;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeCollection;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractCraftingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.display.RecipeDisplayEntry;
import net.minecraft.world.item.crafting.display.RecipeDisplayId;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;

/**
 * Faster Craft: a Craft All button on the crafting table and your inventory. Put one recipe in the grid (by hand or
 * from the recipe book), press Craft All, and Evade repeats the two vanilla moves for you until you run out of
 * ingredients or room: the recipe book's shift-click (fills the grid as full as it goes) and a shift-click on the
 * result (crafts every set into your inventory). 576 emeralds become 64 emerald blocks per round.
 * <p>
 * Nothing a player can't do by hand: the same clicks the recipe book and the result slot send, at a capped pace
 * (Speed, at most 20 actions a second, one per game tick), and it stops when the screen closes.
 */
public class FasterCraft extends Module {
    public final NumberSetting speed = add(new NumberSetting("Speed", 10, 2, 20, 1)
            .describe("Clicks a second while crafting (one fill of the grid or one take of the result is one click). 10 crafts about 5 full grids a second."));
    public final net.evadeclient.setting.ItemListSetting craftItem = add(new net.evadeclient.setting.ItemListSetting("Craft Item", "",
            "Pick an item, or leave empty to use the grid", true)
            .describe("Pick what Craft All makes (like Block of Emerald): press Craft All in a crafting table and it crafts that, no need to fill the grid. Empty: whatever is in the grid or last clicked in the recipe book."));
    public final net.evadeclient.setting.BooleanSetting dropWhenFull = add(new net.evadeclient.setting.BooleanSetting("Drop When Full", true)
            .describe("Keep crafting when your inventory is full: what doesn't fit is dropped at your feet (the same as Ctrl+Q on the result). Off: stops when full."));
    public final KeySetting craftKey = add(new KeySetting("Craft All Key", Keys.NONE)
            .describe("Press in a crafting screen to Craft All (or Stop), the same as the button."));

    /** The recipe the recipe book last placed, and the menu it was placed in. */
    private static RecipeDisplayId lastPlaced;
    private static int lastPlacedMenu = -1;

    private enum Step { FILL, WAIT_FILL, TAKE, WAIT_TAKE }

    private boolean running;
    private Step step;
    private RecipeDisplayId recipe;
    private ItemStack product = ItemStack.EMPTY;
    private int menuId;
    private int wait, waited;
    private int startCount, rounds, dropped;
    private Button button;

    public FasterCraft() {
        super("Faster Craft", "A Craft All button on crafting screens: crafts every set you have of one recipe (like emerald blocks) in one click.", Category.MODS);
        setEnabled(true);
    }

    public static FasterCraft active() {
        if (EvadeClient.modules == null) return null;
        FasterCraft m = EvadeClient.modules.get(FasterCraft.class);
        return m != null && m.isEnabled() ? m : null;
    }

    /** From the recipe book (MultiPlayerGameMode.handlePlaceRecipe): remembers what to repeat. */
    public static void notePlaced(int containerId, RecipeDisplayId id) {
        FasterCraft m = active();
        if (m != null && m.running) return;           // our own fills
        lastPlaced = id;
        lastPlacedMenu = containerId;
    }

    // ------------------------------------------------------------------ the button

    /** From the screen's init hook: a Craft All button above the top-left corner of crafting screens. */
    public static Button attach(AbstractContainerScreen<?> screen, int leftPos, int topPos) {
        FasterCraft m = active();
        if (m == null) return null;
        m.button = null;
        if (!(screen.getMenu() instanceof AbstractCraftingMenu)) return null;
        if (topPos - 16 < 2) return null;
        Button b = Button.builder(Component.literal("Craft All"), x -> m.toggleRun())
                .bounds(leftPos, topPos - 16, 62, 14)
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
                        "Crafts every set you have of the recipe in the grid (or the one you last clicked in the recipe book).")))
                .build();
        m.button = b;
        return b;
    }

    /** Each screen tick: follows the container when the recipe book opens or closes, and shows the progress. */
    public static void place(int leftPos, int topPos) {
        FasterCraft m = EvadeClient.modules == null ? null : EvadeClient.modules.get(FasterCraft.class);
        if (m == null || m.button == null) return;
        m.button.visible = m.isEnabled(); // switched off by a key or the server while the screen is open
        m.button.setPosition(leftPos, topPos - 16);
        m.button.setMessage(Component.literal(m.running ? "Stop" : "Craft All"));
    }

    /** From keyPressed: the Craft All key. */
    public static boolean key(int key) {
        FasterCraft m = active();
        if (m == null || m.craftKey.get() == Keys.NONE || m.craftKey.get() != key) return false;
        if (!(Minecraft.getInstance().screen instanceof AbstractContainerScreen<?> s) || !(s.getMenu() instanceof AbstractCraftingMenu)) return false;
        m.toggleRun();
        return true;
    }

    public boolean running() { return running; }
    public Button buttonForTest() { return button; }
    public static void forgetPlacedForTest() { lastPlaced = null; lastPlacedMenu = -1; }

    /** The recipe-book entry that makes {@code item}, or null (for tests). */
    public static RecipeDisplayId recipeForTest(LocalPlayer p, net.minecraft.world.item.Item item) {
        var ctx = SlotDisplayContext.fromLevel(p.level());
        for (RecipeCollection c : p.getRecipeBook().getCollections())
            for (RecipeDisplayEntry e : c.getRecipes())
                for (ItemStack s : e.resultItems(ctx)) if (s.is(item)) return e.id();
        return null;
    }

    public void toggleRun() {
        if (running) { finish("Stopped"); return; }
        start();
    }

    // ------------------------------------------------------------------ the loop

    public void start() {
        LocalPlayer p = mc.player;
        if (p == null || mc.gameMode == null || !(p.containerMenu instanceof AbstractCraftingMenu menu)) return;
        ItemStack inGrid = menu.getResultSlot().getItem();
        var chosen = craftItem.items();
        RecipeDisplayId id;
        if (!chosen.isEmpty()) {
            id = recipeFor(p, menu, chosen.get(0));
            if (id == null) {
                Notifications.push(getName(), "No recipe for " + new ItemStack(chosen.get(0)).getHoverName().getString() + " in your recipe book.", false);
                return;
            }
            if (!inGrid.isEmpty() && !inGrid.is(chosen.get(0))) inGrid = ItemStack.EMPTY;   // the fill swaps the grid out
        } else id = pick(p, menu, inGrid);
        if (id == null) {
            Notifications.push(getName(), inGrid.isEmpty()
                    ? "Put one recipe in the grid first, or click it in the recipe book."
                    : "That recipe isn't in your recipe book yet, so it can't be refilled.", false);
            return;
        }
        recipe = id;
        product = inGrid.isEmpty() ? resultOf(p, id) : inGrid.copy();
        if (product.isEmpty()) { Notifications.push(getName(), "Couldn't tell what that recipe makes.", false); return; }
        if (!fitsGrid(entry(p, id), menu)) { Notifications.push(getName(), "That recipe needs a crafting table.", false); return; }
        menuId = menu.containerId;
        startCount = count(p.getInventory(), product);
        dropped = 0;
        rounds = 0;
        running = true;
        if (button != null) button.setMessage(Component.literal("Stop"));
        // something is already in the grid: take it first, then refill
        step = inGrid.isEmpty() ? Step.FILL : Step.TAKE;
        wait = 0;
    }

    @Override
    public void onTick() {
        if (!running) return;
        LocalPlayer p = mc.player;
        if (p == null || mc.gameMode == null || !(p.containerMenu instanceof AbstractCraftingMenu menu) || menu.containerId != menuId
                || !(mc.screen instanceof AbstractContainerScreen<?>)) {
            finish(null);
            return;
        }
        if (wait > 0) { wait--; return; }
        int gap = Math.max(1, Math.round(20f / speed.get().floatValue()));
        ItemStack result = menu.getResultSlot().getItem();
        switch (step) {
            case FILL -> {
                // nothing left for another set: stop here rather than ask the server (which would only show a red ghost recipe)
                if (!canCraft(p, menu, recipe)) { finish(rounds == 0 ? "Not enough ingredients for that recipe" : "Out of ingredients"); return; }
                mc.gameMode.handlePlaceRecipe(menuId, recipe, true);
                step = Step.WAIT_FILL;
                waited = 0;
                wait = gap - 1;
            }
            case WAIT_FILL -> {
                if (!result.isEmpty() && ItemStack.isSameItem(result, product)) { step = Step.TAKE; return; }
                if (++waited > 20) finish(rounds == 0 ? "Not enough ingredients for that recipe" : "Out of ingredients");
            }
            case TAKE -> {
                if (result.isEmpty()) { step = Step.FILL; return; }
                if (!hasRoom(p.getInventory(), result)) {
                    if (!dropWhenFull.get()) { finish("Inventory full"); return; }
                    // Ctrl+Q on the result: crafts every set left in the grid and drops them
                    dropped += sets(menu) * result.getCount();
                    click(menu.getResultSlot().index, 1, true);
                } else click(menu.getResultSlot().index, 0, false);
                rounds++;
                step = Step.WAIT_TAKE;
                waited = 0;
                wait = gap - 1;
            }
            case WAIT_TAKE -> {
                // the server crafts every set in the grid into the inventory; an empty grid means it all fit
                if (result.isEmpty() && gridEmpty(menu)) { step = Step.FILL; return; }
                // part of it fit and the inventory is now full: take the rest again (dropping it when allowed)
                if (waited >= 2 && !result.isEmpty() && !hasRoom(p.getInventory(), result)) { step = Step.TAKE; return; }
                if (++waited > 20) finish("Inventory full");
            }
        }
    }

    private void click(int slot, int button, boolean drop) {
        LocalPlayer p = mc.player;
        //#if MC26
        //$$ mc.gameMode.handleContainerInput(menuId, slot, button, drop ? net.minecraft.world.inventory.ContainerInput.THROW : net.minecraft.world.inventory.ContainerInput.QUICK_MOVE, p);
        //#else
        mc.gameMode.handleInventoryMouseClick(menuId, slot, button, drop ? net.minecraft.world.inventory.ClickType.THROW : net.minecraft.world.inventory.ClickType.QUICK_MOVE, p);
        //#endif
    }

    private void finish(String why) {
        if (!running) return;
        running = false;
        if (button != null) button.setMessage(Component.literal("Craft All"));
        LocalPlayer p = mc.player;
        int made = p == null ? 0 : Math.max(0, count(p.getInventory(), product) - startCount);
        if (made > 0 || dropped > 0 || why != null) {
            String what = product.getHoverName().getString();
            String text = made + dropped > 0 ? (dropped > 0
                    ? "Crafted " + what + ": " + made + " in your inventory, the rest dropped at your feet (inventory full)"
                    : "Crafted " + made + " × " + what) + (why == null ? "" : ". " + why) : why;
            Notifications.push(getName(), text, made + dropped > 0);
        }
    }

    @Override
    protected void onDisable() { finish(null); }

    // ------------------------------------------------------------------ helpers

    /** The recipe to repeat: the one the recipe book last placed in this menu if it makes what's in the grid, else the recipe-book entry that makes it. */
    private static RecipeDisplayId pick(LocalPlayer p, AbstractCraftingMenu menu, ItemStack inGrid) {
        if (lastPlaced != null && lastPlacedMenu == menu.containerId
                && (inGrid.isEmpty() || ItemStack.isSameItem(resultOf(p, lastPlaced), inGrid))) return lastPlaced;
        if (inGrid.isEmpty()) return null;
        RecipeDisplayEntry best = null;
        var ctx = SlotDisplayContext.fromLevel(p.level());
        for (RecipeCollection c : p.getRecipeBook().getCollections())
            for (RecipeDisplayEntry e : c.getRecipes()) {
                boolean makes = false;
                for (ItemStack s : e.resultItems(ctx)) if (ItemStack.isSameItem(s, inGrid)) { makes = true; break; }
                if (!makes) continue;
                if (best == null) best = e;
                if (fitsGrid(e, menu) && isCraftable(c, e)) return e.id();
            }
        return best == null ? null : best.id();
    }

    private static boolean isCraftable(RecipeCollection c, RecipeDisplayEntry e) {
        try { return c.isCraftable(e.id()); } catch (RuntimeException ex) { return true; }
    }

    private static boolean fitsGrid(RecipeDisplayEntry e, AbstractCraftingMenu menu) {
        if (e == null) return true;
        if (e.display() instanceof net.minecraft.world.item.crafting.display.ShapedCraftingRecipeDisplay s)
            return s.width() <= menu.getGridWidth() && s.height() <= menu.getGridHeight();
        if (e.display() instanceof net.minecraft.world.item.crafting.display.ShapelessCraftingRecipeDisplay s)
            return s.ingredients().size() <= menu.getGridWidth() * menu.getGridHeight();
        return true;
    }

    private static RecipeDisplayEntry entry(LocalPlayer p, RecipeDisplayId id) {
        for (RecipeCollection c : p.getRecipeBook().getCollections())
            for (RecipeDisplayEntry e : c.getRecipes()) if (e.id().equals(id)) return e;
        return null;
    }

    private static ItemStack resultOf(LocalPlayer p, RecipeDisplayId id) {
        RecipeDisplayEntry e = entry(p, id);
        if (e == null) return ItemStack.EMPTY;
        var items = e.resultItems(SlotDisplayContext.fromLevel(p.level()));
        return items.isEmpty() ? ItemStack.EMPTY : items.get(0).copy();
    }

    private static boolean canCraft(LocalPlayer p, AbstractCraftingMenu menu, RecipeDisplayId id) {
        RecipeDisplayEntry e = entry(p, id);
        if (e == null) return true;                       // can't tell: let the server decide
        var st = new net.minecraft.world.entity.player.StackedItemContents();
        p.getInventory().fillStackedContents(st);
        menu.fillCraftSlotsStackedContents(st);
        return e.canCraft(st);
    }

    /** The recipe-book recipe that makes {@code item} and fits this grid, craftable ones first. */
    private static RecipeDisplayId recipeFor(LocalPlayer p, AbstractCraftingMenu menu, net.minecraft.world.item.Item item) {
        var ctx = SlotDisplayContext.fromLevel(p.level());
        RecipeDisplayId fallback = null;
        for (RecipeCollection c : p.getRecipeBook().getCollections())
            for (RecipeDisplayEntry e : c.getRecipes()) {
                boolean makes = false;
                for (ItemStack s : e.resultItems(ctx)) if (s.is(item)) { makes = true; break; }
                if (!makes || !fitsGrid(e, menu)) continue;
                if (canCraft(p, menu, e.id())) return e.id();
                if (fallback == null) fallback = e.id();
            }
        return fallback;
    }

    /** Whether one more {@code stack} fits in the inventory (a free slot or a matching stack with room). */
    static boolean hasRoom(Inventory inv, ItemStack stack) {
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            ItemStack s = inv.getItem(i);
            if (s.isEmpty()) return true;
            if (ItemStack.isSameItemSameComponents(s, stack) && s.getCount() + stack.getCount() <= s.getMaxStackSize()) return true;
        }
        return false;
    }

    /** How many sets the grid holds now (the smallest stack among filled slots). */
    private static int sets(AbstractCraftingMenu menu) {
        int n = Integer.MAX_VALUE;
        for (var s : menu.getInputGridSlots()) if (!s.getItem().isEmpty()) n = Math.min(n, s.getItem().getCount());
        return n == Integer.MAX_VALUE ? 0 : n;
    }

    private static boolean gridEmpty(AbstractCraftingMenu menu) {
        for (var s : menu.getInputGridSlots()) if (!s.getItem().isEmpty()) return false;
        return true;
    }

    static int count(Inventory inv, ItemStack like) {
        int n = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && ItemStack.isSameItemSameComponents(s, like)) n += s.getCount();
        }
        return n;
    }
}
