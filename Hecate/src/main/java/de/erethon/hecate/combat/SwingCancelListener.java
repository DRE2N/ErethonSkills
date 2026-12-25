package de.erethon.hecate.combat;

import de.erethon.hecate.Hecate;
import de.erethon.hecate.data.HCharacter;
import de.erethon.hecate.events.CombatModeLeaveEvent;
import de.erethon.hecate.events.PlayerDodgeEvent;
import de.erethon.spellbook.events.MovementSkillEvent;
import io.papermc.paper.event.player.PlayerArmSwingEvent;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A dodge or dash skips the rest of the weapon's recharge, so the next hit is a full one. This raises
 * attack speed until that hit, because the client works out its own charge indicator from it.
 */
public final class SwingCancelListener implements Listener {

    private static final NamespacedKey KEY = new NamespacedKey("hecate", "swing_cancel");
    private static final AttributeModifier READY = new AttributeModifier(KEY, 1000, AttributeModifier.Operation.ADD_NUMBER);

    private final Hecate plugin;
    private final Map<UUID, Integer> lastCancel = new HashMap<>();

    public SwingCancelListener(Hecate plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onDodge(PlayerDodgeEvent event) {
        cancelSwing(event.getPlayer());
    }

    @EventHandler
    public void onMovementSkill(MovementSkillEvent event) {
        cancelSwing(event.getPlayer());
    }

    private void cancelSwing(Player player) {
        FlowConfig config = plugin.getFlowConfig();
        HCharacter character = plugin.getDatabaseManager().getCurrentCharacter(player);
        if (!config.swingCancel() || character == null || !character.isInCastMode() || player.getAttackCooldown() >= 1) {
            return;
        }
        int tick = Bukkit.getCurrentTick();
        Integer last = lastCancel.get(player.getUniqueId());
        if (last != null && tick - last < config.swingCancelGapTicks()) {
            return;
        }
        AttributeInstance speed = player.getAttribute(Attribute.ATTACK_SPEED);
        if (speed == null) {
            return;
        }
        speed.removeModifier(KEY);
        speed.addTransientModifier(READY);
        lastCancel.put(player.getUniqueId(), tick);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Integer latest = lastCancel.get(player.getUniqueId());
            if (latest == null || latest == tick) { // A newer cancel has its own timer
                end(player);
            }
        }, config.swingCancelWindowTicks());
    }

    /** The hit still needs the full charge after this event, so the weapon only recharges normally from the next tick on. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(PrePlayerAttackEntityEvent event) {
        if (event.willAttack() && isReady(event.getPlayer())) {
            Bukkit.getScheduler().runTask(plugin, () -> end(event.getPlayer()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSwing(PlayerArmSwingEvent event) {
        if (event.getHand() == EquipmentSlot.HAND) {
            end(event.getPlayer());
        }
    }

    @EventHandler
    public void onLeaveCombat(CombatModeLeaveEvent event) {
        end(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        end(event.getPlayer());
        lastCancel.remove(event.getPlayer().getUniqueId());
    }

    private static boolean isReady(Player player) {
        AttributeInstance speed = player.getAttribute(Attribute.ATTACK_SPEED);
        return speed != null && speed.getModifier(KEY) != null;
    }

    private static void end(Player player) {
        if (isReady(player)) {
            player.getAttribute(Attribute.ATTACK_SPEED).removeModifier(KEY);
        }
    }
}
