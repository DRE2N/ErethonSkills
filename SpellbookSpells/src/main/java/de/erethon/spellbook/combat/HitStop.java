package de.erethon.spellbook.combat;

import net.minecraft.network.protocol.game.ClientboundTickingStatePacket;
import org.bukkit.Bukkit;
import org.bukkit.ServerTickManager;
import org.bukkit.craftbukkit.entity.CraftLivingEntity;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/** Holds creatures in place for a few ticks. Afterwards they move on with the speed they had, or got in the meantime. */
public final class HitStop {

    /** Gravity and steps of a held creature. Anything faster was given to it by a skill. */
    private static final double OWN_SPEED = 0.15;
    private static final Vector STILL = new Vector();
    private static final float SLOW_SHARE = 0.35f;

    private static final class Hold {
        private Vector speed;
        /** What the server knew before. It only changes for players when somebody gives them another speed. */
        private Vector known;
        private int left;
    }

    private final PositionHistory history;
    private final Map<LivingEntity, Hold> held = new HashMap<>();
    private final Map<Player, Integer> slowed = new HashMap<>();

    HitStop(PositionHistory history) {
        this.history = history;
    }

    /** A hold that already runs gets longer if this one is, but they do not add up. */
    public void hold(LivingEntity entity, int ticks) {
        if (ticks <= 0 || !CombatFeel.current().hitStop() || entity.isInsideVehicle()) return;
        Hold hold = held.get(entity);
        if (hold == null) {
            hold = new Hold();
            hold.speed = speedOf(entity);
            hold.known = entity.getVelocity();
            held.put(entity, hold);
        }
        hold.left = Math.max(hold.left, ticks);
    }

    public boolean isHeld(LivingEntity entity) {
        return held.containsKey(entity);
    }

    /** Lets the client of a player run slower for a moment, with everything it shows. */
    public void slow(Player player, int ticks) {
        // Clients of Bedrock know nothing of this.
        if (!CombatFeel.current().slowMotion() || player.getUniqueId().getMostSignificantBits() == 0) return;
        ServerTickManager ticking = Bukkit.getServerTickManager();
        if (ticking.isFrozen()) return;
        if (slowed.put(player, ticks) == null) sendRate(player, ticking.getTickRate() * SLOW_SHARE);
    }

    private static void sendRate(Player player, float rate) {
        ((CraftPlayer) player).getHandle().connection.send(new ClientboundTickingStatePacket(rate, Bukkit.getServerTickManager().isFrozen()));
    }

    /** The server does not know how fast a player moves, unless it just told them. */
    private Vector speedOf(LivingEntity entity) {
        if (!(entity instanceof Player player) || ((CraftLivingEntity) entity).getHandle().syncVelocity) return entity.getVelocity();
        return history.speed(player);
    }

    void tick() {
        for (Iterator<Map.Entry<LivingEntity, Hold>> all = held.entrySet().iterator(); all.hasNext(); ) {
            Map.Entry<LivingEntity, Hold> entry = all.next();
            LivingEntity entity = entry.getKey();
            Hold hold = entry.getValue();
            if (!entity.isValid() || entity.isDead()) {
                all.remove();
                continue;
            }
            Vector given = entity.getVelocity();
            if (!given.equals(hold.known) && given.lengthSquared() > OWN_SPEED * OWN_SPEED) hold.speed = given;
            if (hold.left-- > 0) {
                entity.setVelocity(STILL);
                hold.known = entity.getVelocity();
            } else {
                entity.setVelocity(hold.speed);
                all.remove();
            }
        }
        slowed.entrySet().removeIf(entry -> {
            if (entry.getKey().isOnline() && entry.getValue() > 0) {
                entry.setValue(entry.getValue() - 1);
                return false;
            }
            if (entry.getKey().isOnline()) sendRate(entry.getKey(), Bukkit.getServerTickManager().getTickRate());
            return true;
        });
    }

    void forget(Player player) {
        held.remove(player);
        slowed.remove(player);
    }

    void close() {
        held.forEach((entity, hold) -> entity.setVelocity(hold.speed));
        slowed.keySet().forEach(player -> sendRate(player, Bukkit.getServerTickManager().getTickRate()));
        held.clear();
        slowed.clear();
    }
}
