package de.erethon.hecate.mastery;

import de.erethon.spellbook.spells.vfx.PaintedParticles;
import de.erethon.spellbook.spells.vfx.PlainParticles;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** One outing per summon. Only completed discoveries are persisted by MasteryManager. */
final class RidingChallenge {
    private final Steed steed;
    private final Set<Long> visited = new HashSet<>();
    private Location previous;
    private Location takeoff;
    private int airTicks;

    RidingChallenge(Steed steed) {
        this.steed = steed;
    }

    static String key(Steed type) {
        return "riding:" + type.name().toLowerCase(Locale.ROOT);
    }

    static String goal(Steed type, boolean de) {
        return switch (type) {
            case WYRM -> de ? "24 Straßenabschnitte" : "Explore 24 road sections";
            case RAY -> de ? "16 Wasserabschnitte" : "Explore 16 water sections";
            case STRIDER -> de ? "12 Blöcke weit springen" : "Leap 12 blocks across";
            case GEODE -> de ? "7 Blöcke höher landen" : "Land 7 blocks higher";
        };
    }

    static boolean road(Location pos) {
        return pos.getWorld().getBiome(pos.getBlockX(), (int) Math.floor(pos.getY() - .2),
                pos.getBlockZ()).key().asString().equals("erethon:road");
    }

    boolean tick(Player player, Entity mount, MasteryManager manager) {
        Location here = mount.getLocation();
        Location last = previous;
        previous = here;
        if (last == null || last.getWorld() != here.getWorld() || last.distanceSquared(here) > 25) {
            takeoff = null;
            visited.clear();
            return false;
        }
        boolean de = player.locale().getLanguage().equals("de");
        if (steed == Steed.WYRM || steed == Steed.RAY) {
            if (steed == Steed.WYRM ? !mount.isOnGround() || !road(here)
                    : here.clone().subtract(0, .35, 0).getBlock().getType() != Material.WATER) return false;
            // Each eight-block square counts once, so circling in place cannot fill the route.
            long cell = ((long) (here.getBlockX() >> 3) << 32) | ((here.getBlockZ() >> 3) & 0xffffffffL);
            if (!visited.add(cell)) return false;
            int target = steed == Steed.WYRM ? 24 : 16;
            if (visited.size() < target) {
                if (visited.size() == 1 || visited.size() % 4 == 0) {
                    player.sendActionBar(Component.text((de ? steed.de : steed.en) + " · "
                            + visited.size() + "/" + target, NamedTextColor.AQUA));
                }
                return false;
            }
        } else {
            if (!mount.isOnGround()) {
                if (takeoff != null) airTicks++;
                return false;
            }
            Location start = takeoff;
            takeoff = here;
            int duration = airTicks;
            airTicks = 0;
            if (start == null || duration < 4 || duration > 60 || mount.isInWater()) return false;
            double rise = here.getY() - start.getY();
            double across = Math.hypot(here.getX() - start.getX(), here.getZ() - start.getZ());
            if (steed == Steed.GEODE ? rise < 7 : across < 12 || rise < -3) return false;
        }
        if (manager.awardPoint(player, key(steed))) {
            player.playSound(here, Sound.UI_TOAST_CHALLENGE_COMPLETE, .55f, 1.2f);
            Location above = here.clone().add(0, 1.5, 0);
            if (PlainParticles.wantedBy(player)) player.spawnParticle(Particle.END_ROD, above, 22, .7, .35, .7, .025);
            else PaintedParticles.show(player, above, Particle.END_ROD, null, 40, .7);
            player.sendMessage(Component.text("✓ " + (de ? steed.de : steed.en) + " · "
                    + goal(steed, de), NamedTextColor.AQUA));
        }
        return true;
    }
}
