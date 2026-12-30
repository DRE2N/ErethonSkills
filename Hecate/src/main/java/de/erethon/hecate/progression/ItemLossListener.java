package de.erethon.hecate.progression;

import de.erethon.hecate.Hecate;
import de.erethon.hecate.data.HCharacter;
import de.erethon.hecate.events.CombatModeReason;
import de.erethon.hecate.hint.Hint;
import de.erethon.hecate.hint.Hints;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemStack;

/** New characters keep their items when they die. Later on, players drop what they really carry. */
public final class ItemLossListener implements Listener {

    /** The first level at which a death costs items. */
    public static final int ITEM_LOSS_LEVEL = 10;

    private static final int HOTBAR_SIZE = 9;

    private final Hecate plugin;

    public ItemLossListener(Hecate plugin) {
        this.plugin = plugin;
    }

    static boolean keepsItems(int level) {
        return level < ITEM_LOSS_LEVEL;
    }

    static boolean startsLosingItems(int oldLevel, int newLevel) {
        return keepsItems(oldLevel) && !keepsItems(newLevel);
    }

    // After wars, the tutorial and other places that let everyone keep their items
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getPlayer();
        HCharacter character = plugin.getDatabaseManager().getCurrentCharacter(player);
        if (character == null || event.getKeepInventory() || plugin.getArenaManager().isInMatch(player.getUniqueId())) {
            return;
        }
        if (plugin.getCombatAlpha().keepItems() || keepsItems(character.getLevel())) {
            event.setKeepInventory(true);
            event.getDrops().clear();
            event.setKeepLevel(true);
            event.setDroppedExp(0);
            return;
        }
        if (character.isInCastMode()) {
            dropRealHotbar(event, player, character);
        }
        Hints.show(player, Hint.ITEM_LOSS);
    }

    /** In combat mode the hotbar shows skills and a copy of the weapon. The items behind them have to drop instead. */
    private void dropRealHotbar(PlayerDeathEvent event, Player player, HCharacter character) {
        for (int slot = 0; slot < HOTBAR_SIZE; slot++) {
            event.getDrops().remove(player.getInventory().getItem(slot));
        }
        event.getDrops().remove(player.getInventory().getItemInOffHand());
        character.switchCastMode(CombatModeReason.PLUGIN, false);
        for (int slot = 0; slot < HOTBAR_SIZE; slot++) {
            drop(event, player.getInventory().getItem(slot));
        }
        drop(event, player.getInventory().getItemInOffHand());
        // Leaving combat mode saved the items that are about to drop
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (player.isOnline() && plugin.getDatabaseManager().getCurrentCharacter(player) == character) {
                character.saveCharacterPlayerData(false);
            }
        });
    }

    private static void drop(PlayerDeathEvent event, ItemStack item) {
        if (item != null && !item.isEmpty() && !item.containsEnchantment(Enchantment.VANISHING_CURSE)) {
            event.getDrops().add(item.clone());
        }
    }
}
