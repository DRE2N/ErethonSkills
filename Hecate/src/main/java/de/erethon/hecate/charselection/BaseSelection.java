package de.erethon.hecate.charselection;

import de.erethon.hecate.Hecate;
import de.erethon.hecate.data.DatabaseManager;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public abstract class BaseSelection implements Listener {

    protected final Hecate plugin = Hecate.getInstance();
    protected final DatabaseManager databaseManager = plugin.getDatabaseManager();
    protected final Player player;
    protected List<BaseDisplay> displayed = new ArrayList<>();
    protected final Set<TextDisplay> emptySlotDisplays = new HashSet<>();
    protected boolean playerIsDone = false;

    public BaseSelection(Player player) {
        this.player = player;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    public abstract void onRightClick(BaseDisplay display);
    public abstract void onLeftClick(BaseDisplay display);

    protected abstract void setup();

    public void done() {
        playerIsDone = true;
        for (BaseDisplay display : displayed) {
            if (player.isOnline()) display.remove(player);
            if (display instanceof Listener listener) HandlerList.unregisterAll(listener);
        }
        displayed.clear();
        emptySlotDisplays.forEach(Entity::remove);
        emptySlotDisplays.clear();
        HandlerList.unregisterAll(this);
    }

    @EventHandler
    private void onQuit(PlayerQuitEvent event) {
        if (event.getPlayer() == player) done();
    }

    protected void showPrivateEntity(Entity entity) {
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline() && entity.isValid()) {
                player.showEntity(plugin, entity);
            }
        }, 2L);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline() && entity.isValid()) {
                player.showEntity(plugin, entity);
            }
        }, 10L);
    }

    @EventHandler
    private void onDrop(PlayerDropItemEvent event) {
        if (event.getPlayer() == player) event.setCancelled(true);
    }

    @EventHandler
    private void onPickup(EntityPickupItemEvent event) {
        if (event.getEntity() == player) event.setCancelled(true);
    }

    @EventHandler
    private void onInventoryClick(InventoryClickEvent event) {
        if (event.getWhoClicked() == player) event.setCancelled(true);
    }

    @EventHandler
    private void onInventoryDrag(InventoryDragEvent event) {
        if (event.getWhoClicked() == player) event.setCancelled(true);
    }

    @EventHandler
    private void onSwapHands(PlayerSwapHandItemsEvent event) {
        if (event.getPlayer() == player) event.setCancelled(true);
    }

    @EventHandler
    private void onInteract(PlayerInteractEvent event) {
        if (event.getPlayer() == player) event.setCancelled(true);
    }

    @EventHandler
    private void onInteractWithEntity(PlayerInteractEntityEvent event) {
        if (event.getPlayer() == player) event.setCancelled(true);
    }

    @EventHandler
    private void onDamage(EntityDamageEvent event) {
        if (event.getEntity() == player || event instanceof EntityDamageByEntityEvent attack && attack.getDamager() == player) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    private void onBreak(BlockBreakEvent event) {
        if (event.getPlayer() == player) event.setCancelled(true);
    }

    @EventHandler
    private void onPlace(BlockPlaceEvent event) {
        if (event.getPlayer() == player) event.setCancelled(true);
    }

    @EventHandler
    private void onPreCommand(PlayerCommandPreprocessEvent event) {
        if (event.getPlayer() != player) {
            return;
        }
        String message = event.getMessage();
        if (message.startsWith("/")) {
            event.setCancelled(true);
            player.sendMessage(Component.translatable("hecate.combat.no_commands_in_selection"));
        }
    }


}
