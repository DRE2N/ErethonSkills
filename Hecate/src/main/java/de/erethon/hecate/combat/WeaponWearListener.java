package de.erethon.hecate.combat;

import de.erethon.hecate.Hecate;
import de.erethon.hecate.data.HCharacter;
import io.papermc.paper.datacomponent.DataComponentTypes;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.inventory.ItemStack;

/** Carries the wear of the weapon in combat mode over to the real one. */
public final class WeaponWearListener implements Listener {

    private final Hecate plugin;

    public WeaponWearListener(Hecate plugin) {
        this.plugin = plugin;
    }

    /** Nobody can leave combat mode in a match, so nothing may break there. */
    @EventHandler(ignoreCancelled = true)
    public void onArenaWear(PlayerItemDamageEvent event) {
        if (plugin.getArenaManager().isInMatch(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onWear(PlayerItemDamageEvent event) {
        Player player = event.getPlayer();
        ItemStack item = event.getItem();
        if (!item.equals(player.getInventory().getItemInMainHand())) return;
        HCharacter character = plugin.getDatabaseManager().getCurrentCharacter(player);
        if (character == null || !character.isInCastMode()) return;
        int damage = item.getDataOrDefault(DataComponentTypes.DAMAGE, 0) + event.getDamage();
        character.setWeaponDamage(Math.clamp(damage, 0, item.getDataOrDefault(DataComponentTypes.MAX_DAMAGE, damage)));
    }
}
