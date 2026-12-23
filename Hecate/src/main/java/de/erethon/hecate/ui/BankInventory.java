package de.erethon.hecate.ui;

import de.erethon.hecate.Hecate;
import de.erethon.hecate.data.Bank;
import de.erethon.rhea.Rhea;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.translation.GlobalTranslator;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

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

    public BankInventory(Bank bank, Player viewer, boolean isOwner) {
        this.bank = bank;
        this.viewer = viewer;
        this.isOwner = isOwner;
        this.currentPage = 0;
        this.inventory = Bukkit.createInventory(this, 54, BankStyle.title(text("title")));

        Bukkit.getPluginManager().registerEvents(this, Hecate.getInstance());
        loadPage(0);
        viewer.closeDialog();
        viewer.openInventory(inventory);
        // Nothing opens from the bank, so no window ever leads back to it
        rhea().enter(viewer, "bank", player -> { });
        viewer.playSound(viewer, Sound.BLOCK_CHEST_OPEN, SoundCategory.RECORDS, 1.0f, 1.0f);
        viewer.playSound(viewer, Sound.ENTITY_ENDERMAN_TELEPORT, SoundCategory.RECORDS, 1.0f, 1.0f);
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

    @EventHandler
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
        if (bank.getOwner().getPlayerId().equals(viewer.getUniqueId()) || isOwner) {
            // Save to ensure data consistency if the owner is the viewer
            Hecate.getInstance().getDatabaseManager().savePlayerData(bank.getOwner());
        }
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
        if (bank.getOwner().getPlayerId().equals(viewer.getUniqueId()) || isOwner) {
            // Save to ensure data consistency if the owner is the viewer
            Hecate.getInstance().getDatabaseManager().savePlayerData(bank.getOwner());
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder() != this) {
            return;
        }

        saveCurrentPage();
        Hecate.getInstance().getDatabaseManager().saveBankData(
            bank.getOwner().getPlayerId(),
            bank.serialize(),
            bank.getUnlockedPages()
        );
        if (bank.getOwner().getPlayerId().equals(viewer.getUniqueId()) || isOwner) {
            // Save to ensure data consistency if the owner is the viewer
            Hecate.getInstance().getDatabaseManager().savePlayerData(bank.getOwner());
        }


        InventoryClickEvent.getHandlerList().unregister(this);
        InventoryCloseEvent.getHandlerList().unregister(this);
        InventoryDragEvent.getHandlerList().unregister(this);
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
