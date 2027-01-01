package de.erethon.spellbook.utils;

import com.destroystokyo.paper.ParticleBuilder;
import de.erethon.spellbook.spells.vfx.PlainParticles;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.LivingEntity;

/** Particles attached to an entity, for those without the resource pack. That entity itself does not see them. */
public final class TargetedParticles {

    private TargetedParticles() {
    }

    public static void spawnForOthers(Particle particle, LivingEntity subject, Location location,
                                      int count, double offsetX, double offsetY, double offsetZ) {
        spawnForOthers(particle, subject, location, count, offsetX, offsetY, offsetZ, 0);
    }

    public static void spawnForOthers(Particle particle, LivingEntity subject, Location location,
                                      int count, double offsetX, double offsetY, double offsetZ, double extra) {
        spawnForOthers(particle, subject, location, count, offsetX, offsetY, offsetZ, extra, null);
    }

    public static void spawnForOthers(Particle particle, LivingEntity subject, Location location,
                                      int count, double offsetX, double offsetY, double offsetZ, double extra, Object data) {
        ParticleBuilder builder = new ParticleBuilder(particle)
                .location(location)
                .count(count)
                .offset(offsetX, offsetY, offsetZ)
                .extra(extra);
        if (data != null) {
            builder.data(data);
        }
        builder.receivers(location.getWorld().getNearbyPlayers(location, 48,
                player -> player != subject && PlainParticles.wantedBy(player) && player.canSee(subject)));
        builder.spawn();
    }
}
