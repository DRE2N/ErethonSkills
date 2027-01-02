package de.erethon.spellbook.combat;

import com.destroystokyo.paper.event.server.ServerTickEndEvent;
import de.erethon.papyrus.PDamageType;
import de.erethon.papyrus.combat.CombatSource;
import org.bukkit.Bukkit;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Vector;

/** Runs what all hits share, once at the end of every tick, when the skills of this tick are through. */
public final class CombatBasics implements Listener {

    private final Plugin plugin;
    private final PositionHistory history = new PositionHistory();
    private final HitStop hitStop = new HitStop(history);
    private final Openings openings = new Openings();
    private final Reactions reactions = new Reactions(hitStop, openings);

    public CombatBasics(Plugin plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public PositionHistory history() {
        return history;
    }

    public HitStop hitStop() {
        return hitStop;
    }

    public Reactions reactions() {
        return reactions;
    }

    public Openings openings() {
        return openings;
    }

    @EventHandler
    public void onTickEnd(ServerTickEndEvent event) {
        for (Player player : Bukkit.getOnlinePlayers()) history.record(player);
        hitStop.tick();
        reactions.tick();
        openings.tick();
    }

    /** Before the disciplines add their own bonuses. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onWeaponDamage(EntityDamageByEntityEvent event) {
        CombatSource source = event.getCombatSource();
        if (source == null || source.type() != CombatSource.Type.BASIC_ATTACK || event.getDamageType() != PDamageType.PHYSICAL
                || !(event.getDamager() instanceof Player caster)) return;
        double weight = WeaponPace.weight(caster);
        if (weight != 1) event.setDamage(event.getDamage() * weight);
    }

    /** Skills call {@link Impact} on their own, plain hits with the weapon come from here. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onWeaponHit(EntityDamageByEntityEvent event) {
        CombatSource source = event.getCombatSource();
        if (source == null || source.type() != CombatSource.Type.BASIC_ATTACK || event.getDamageType() != PDamageType.PHYSICAL
                || event.getFinalDamage() <= 0 || !(event.getDamager() instanceof Player caster) || !(event.getEntity() instanceof LivingEntity target)) return;
        Vector way = target.getLocation().toVector().subtract(caster.getLocation().toVector());
        // The damage is only dealt after the event.
        Bukkit.getScheduler().runTask(plugin, () -> Impact.LIGHT.land(caster, target, way, null));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        history.forget(player.getUniqueId());
        hitStop.forget(player);
        reactions.forget(player);
        openings.forget(player);
        Combo.forget(player.getUniqueId());
        Impact.forget(player.getUniqueId());
    }

    @EventHandler
    public void onDisable(PluginDisableEvent event) {
        if (event.getPlugin() == plugin) hitStop.close();
    }
}
