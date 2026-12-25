package de.erethon.hecate.hint;

import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import de.erethon.hecate.Hecate;
import de.erethon.hecate.data.HCharacter;
import de.erethon.hecate.events.CombatModeEnterEvent;
import de.erethon.hecate.events.PlayerDodgeEvent;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/** Hints about fighting. */
public final class HintListener implements Listener {

    private final Hecate plugin;
    private final HintManager manager;

    public HintListener(Hecate plugin, HintManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        Entity attacker = event.getDamageSource().getCausingEntity();
        if (event.getEntity() instanceof Player player && attacker != null && attacker != player) {
            manager.show(player, isFighting(player) ? Hint.DODGE : Hint.COMBAT_MODE);
        } else if (attacker instanceof Player player && event.getEntity() instanceof Enemy && !isFighting(player)) {
            manager.show(player, Hint.COMBAT_MODE);
        }
    }

    private boolean isFighting(Player player) {
        HCharacter character = plugin.getDatabaseManager().getCurrentCharacter(player);
        return character != null && character.isInCastMode();
    }

    @EventHandler
    public void onCombatMode(CombatModeEnterEvent event) {
        manager.learned(event.getPlayer(), Hint.COMBAT_MODE);
        manager.show(event.getPlayer(), Hint.SKILLS);
    }

    @EventHandler
    public void onDodge(PlayerDodgeEvent event) {
        if (!event.isSkill()) manager.learned(event.getPlayer(), Hint.DODGE);
    }

    @EventHandler
    public void onRespawn(PlayerPostRespawnEvent event) {
        manager.show(event.getPlayer(), Hint.DEATH);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        manager.unload(event.getPlayer().getUniqueId());
    }
}
