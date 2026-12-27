package de.erethon.hecate.combat;

import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Lets a sneaking player dodge over edges. The client holds sneaking players back while the ground is within
 * their step height, even in the air. Without any step height it only does so while they stand on the ground.
 */
final class EdgeRelease {

    private static final NamespacedKey KEY = new NamespacedKey("hecate", "dodge_edges");
    private static final AttributeModifier NO_STEP = new AttributeModifier(KEY, -1, AttributeModifier.Operation.MULTIPLY_SCALAR_1);
    /** Nobody is held back while moving up, and the first moments of a dodge can still climb a stair. */
    private static final int RISING_TICKS = 2;
    /** Someone who has not left the ground by then, for example below a low ceiling, will not anymore. */
    private static final int TAKEOFF_TICKS = 10;
    private static final int MAX_TICKS = 40;

    private final Plugin plugin;
    private final Map<UUID, Flight> flights = new HashMap<>();

    EdgeRelease(Plugin plugin) {
        this.plugin = plugin;
    }

    /** Call this when the dodge starts. It ends by itself when the player lands. */
    void start(Player player) {
        Flight previous = flights.remove(player.getUniqueId());
        if (previous != null) previous.end();
        Flight flight = new Flight(player);
        flights.put(player.getUniqueId(), flight);
        if (flight.airborne) flight.release();
        flight.runTaskTimer(plugin, 1, 1);
    }

    private final class Flight extends BukkitRunnable {

        private final Player player;
        private boolean airborne;
        private int ticks;

        private Flight(Player player) {
            this.player = player;
            airborne = !player.isOnGround();
        }

        @Override
        public void run() {
            ticks++;
            boolean grounded = player.isOnGround();
            if (!player.isOnline() || player.isDead() || ticks >= MAX_TICKS
                    || grounded && (airborne || ticks >= TAKEOFF_TICKS)) {
                flights.remove(player.getUniqueId(), this);
                end();
                return;
            }
            airborne |= !grounded;
            if (ticks == RISING_TICKS) release();
        }

        private void release() {
            AttributeInstance step = player.getAttribute(Attribute.STEP_HEIGHT);
            if (step == null) return;
            step.removeModifier(KEY);
            step.addTransientModifier(NO_STEP);
        }

        private void end() {
            cancel();
            AttributeInstance step = player.getAttribute(Attribute.STEP_HEIGHT);
            if (step != null) step.removeModifier(KEY);
        }
    }
}
