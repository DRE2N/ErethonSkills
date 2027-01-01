package de.erethon.hecate.ui;

import de.erethon.hecate.Hecate;
import de.erethon.hecate.data.Bank;
import de.erethon.hecate.hint.Hint;
import de.erethon.hecate.hint.Hints;
import de.erethon.papyrus.events.PlayerDataSaveEvent;
import de.erethon.rhea.Rhea;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.translation.GlobalTranslator;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Paginated inventory UI for player banks
 */
public class BankInventory implements InventoryHolder, Listener {

    private final Bank bank;
    private final Player viewer;
    private final boolean isOwner;
    private int currentPage;
    private final Inventory inventory;

    private static final int BACK_SLOT = 45;
    private static final int PREVIOUS_PAGE_SLOT = 48;
    private static final int PAGE_INFO_SLOT = 49;
    private static final int NEXT_PAGE_SLOT = 50;

    private static Rhea rhea;
    private static final Set<BankInventory> OPEN = new HashSet<>();

    public BankInventory(Bank bank, Player viewer, boolean isOwner) {
        this.bank = bank;
        this.viewer = viewer;
        this.isOwner = isOwner;
        this.currentPage = 0;
        this.inventory = Bukkit.createInventory(this, 54, BankStyle.title(text("title")));

        Bukkit.getPluginManager().registerEvents(this, Hecate.getInstance());
        OPEN.add(this);
        loadPage(0);
        viewer.closeDialog();
        if (!viewer.isOnline() || viewer.openInventory(inventory) == null) { // Left while the bank was loading, or not allowed to open it
            release();
            return;
        }
        // Nothing opens from the bank, so no window ever leads back to it
        rhea().enter(viewer, "bank", player -> { });
        viewer.playSound(viewer, Sound.BLOCK_CHEST_OPEN, SoundCategory.RECORDS, 1.0f, 1.0f);
        viewer.playSound(viewer, Sound.ENTITY_ENDERMAN_TELEPORT, SoundCategory.RECORDS, 1.0f, 1.0f);
    }

    /** Opens the player's own bank as soon as it is loaded. */
    public static void open(Player player) {
        Hecate.getInstance().getDatabaseManager().openBank(player.getUniqueId()).thenAccept(bank -> {
            if (bank == null) {
                player.sendMessage(Component.translatable("hecate.bank.load_failed"));
                return;
            }
            Bukkit.getScheduler().runTask(Hecate.getInstance(), () -> {
                new BankInventory(bank, player, true);
                Hints.show(player, Hint.BANK);
            });
        }).exceptionally(ex -> {
            player.sendMessage(Component.translatable("hecate.bank.load_failed"));
            ex.printStackTrace();
            return null;
        });
    }

    private static Rhea rhea() {
        if (rhea == null) {
            rhea = new Rhea(Hecate.getInstance());
        }
        return rhea;
    }

    private Component text(String key, Component... arguments) {
        return GlobalTranslator.render(Component.translatable("hecate.bank." + key, arguments), viewer.locale());
    }

    private void loadPage(int page) {
        if (page < 0 || page >= bank.getUnlockedPages()) {
            return;
        }

        this.currentPage = page;

        ItemStack[] pageContents = bank.getPageContents(page);
        for (int i = 0; i < 45; i++) { // Slots 0-44 are for bank items
            if (i < pageContents.length) {
                inventory.setItem(i, pageContents[i]);
            } else {
                inventory.setItem(i, null);
            }
        }
        updateNavigationItems();
    }

    private void switchPage(int page) {
        if (page < 0 || page >= bank.getUnlockedPages()) {
            return;
        }

        saveCurrentPage();
        loadPage(page);
    }

    private void updateNavigationItems() {
        for (int slot = BACK_SLOT; slot < 54; slot++) {
            inventory.setItem(slot, null);
        }
        inventory.setItem(BACK_SLOT, BankStyle.icon("back", text("back")));
        if (currentPage > 0) {
            inventory.setItem(PREVIOUS_PAGE_SLOT, BankStyle.icon("previous", text("previous")));
        }
        inventory.setItem(PAGE_INFO_SLOT, BankStyle.icon("page",
                text("page", Component.text(currentPage + 1), Component.text(bank.getUnlockedPages())),
                text("slots", Component.text(bank.getTotalSlots())),
                bank.getUnlockedPages() < Bank.MAX_PAGES
                        ? text("locked", Component.text(Bank.MAX_PAGES - bank.getUnlockedPages())) : text("complete")));
        if (currentPage < bank.getUnlockedPages() - 1) {
            inventory.setItem(NEXT_PAGE_SLOT, BankStyle.icon("next", text("next")));
        }
    }

    // Late, so a click that isn't allowed is already cancelled before a stack is moved by hand
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getInventory().getHolder() != this) {
            return;
        }

        int slot = event.getRawSlot();

        if (slot >= 45 && slot < 54) {
            event.setCancelled(true);

            if (slot == BACK_SLOT) {
                // The window must not close while its click is being handled
                Bukkit.getScheduler().runTask(Hecate.getInstance(), () -> {
                    if (viewer.getOpenInventory().getTopInventory().getHolder() == this) {
                        viewer.closeInventory();
                        rhea().back(viewer);
                    }
                });
            } else if (slot == PREVIOUS_PAGE_SLOT && currentPage > 0) {
                switchPage(currentPage - 1);
            } else if (slot == NEXT_PAGE_SLOT && currentPage < bank.getUnlockedPages() - 1) {
                switchPage(currentPage + 1);
            }
            return;
        }
        if (slot >= 54 && event.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY && !event.isCancelled()) {
            event.setCancelled(true);
            moveIntoPage(event);
        }
    }

    /** Left to itself, a shift-clicked stack also goes into the free slots between the buttons, which are never saved. */
    private void moveIntoPage(InventoryClickEvent event) {
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.isEmpty()) {
            return;
        }
        ItemStack rest = clicked.clone();
        for (int i = 0; i < Bank.SLOTS_PER_PAGE && !rest.isEmpty(); i++) {
            ItemStack stored = inventory.getItem(i);
            if (stored == null || !stored.isSimilar(rest)) {
                continue;
            }
            int moved = Math.min(rest.getAmount(), stored.getMaxStackSize() - stored.getAmount());
            if (moved > 0) {
                inventory.setItem(i, stored.asQuantity(stored.getAmount() + moved));
                rest.subtract(moved);
            }
        }
        for (int i = 0; i < Bank.SLOTS_PER_PAGE && !rest.isEmpty(); i++) {
            ItemStack stored = inventory.getItem(i);
            if (stored == null || stored.isEmpty()) {
                inventory.setItem(i, rest.clone());
                rest.setAmount(0);
            }
        }
        event.setCurrentItem(rest.isEmpty() ? null : rest);
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() != this) {
            return;
        }
        for (int slot : event.getRawSlots()) {
            if (slot >= 45 && slot < 54) {
                event.setCancelled(true);
                return;
            }
        }
    }

    // The viewer's inventory is saved now. Without the bank, a crash would bring back what was taken out since it
    // was opened, and lose what was put in.
    @EventHandler
    public void onPlayerDataSave(PlayerDataSaveEvent event) {
        if (event.getPlayer() == viewer) {
            save();
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder() != this) {
            return;
        }

        save();
        if (bank.getOwner().getPlayerId().equals(viewer.getUniqueId()) || isOwner) {
            // Save to ensure data consistency if the owner is the viewer
            Hecate.getInstance().getDatabaseManager().savePlayerData(bank.getOwner());
        }

        release();
    }

    /** Frees the bank for others. Whatever changed has to be handed over for saving before this. */
    private void release() {
        OPEN.remove(this);
        Hecate.getInstance().getDatabaseManager().closeBank(bank.getOwner().getPlayerId());
        InventoryClickEvent.getHandlerList().unregister(this);
        InventoryCloseEvent.getHandlerList().unregister(this);
        InventoryDragEvent.getHandlerList().unregister(this);
        PlayerDataSaveEvent.getHandlerList().unregister(this);
    }

    /**
     * Closes every bank window, for a shutdown. They only write when they close, and nothing tells them once the
     * listeners are gone. Closing also returns an item on the cursor before the inventories are saved.
     */
    public static void closeAll() {
        for (BankInventory open : List.copyOf(OPEN)) {
            try {
                open.viewer.closeInventory();
            } catch (RuntimeException e) {
                Hecate.log("Could not close the bank window of " + open.viewer.getName() + ": " + e);
            }
            if (OPEN.contains(open)) { // Closing did not reach this window
                open.save();
                open.release();
            }
        }
    }

    /** Hands over what the window holds for saving. */
    private void save() {
        saveCurrentPage();
        try {
            Hecate.getInstance().getDatabaseManager().saveBankData(
                bank.getOwner().getPlayerId(),
                bank.serialize(),
                bank.getUnlockedPages()
            );
        } catch (RuntimeException e) { // What was saved before stays
            Hecate.log("The bank of " + bank.getOwner().getPlayerId() + " was not saved: " + e);
            e.printStackTrace();
        }
    }

    private void saveCurrentPage() {
        ItemStack[] pageContents = new ItemStack[Bank.SLOTS_PER_PAGE];
        for (int i = 0; i < Bank.SLOTS_PER_PAGE; i++) {
            pageContents[i] = inventory.getItem(i);
        }
        bank.setPageContents(currentPage, pageContents);
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

}
