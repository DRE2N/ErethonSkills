package de.erethon.spellbook.traits.assassin.cutthroat;

import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.util.Vector;

/** Sneaking shortly after a Blade Dash takes you back to where it began. The dash returns no energy. */
public class ShadowReturn extends DisciplineTrait implements Listener {

    private Location start;
    private int until;
    private Telegraph sign;

    public ShadowReturn(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public void dashed(Location from) {
        int window = data.getInt("window", 30);
        if (sign != null) sign.close();
        start = from.clone();
        until = now() + window;
        sign = show(Telegraph.circle(from, 0.9).aura().lasting(window).timer());
    }

    @EventHandler(ignoreCancelled = true)
    public void onSneak(PlayerToggleSneakEvent event) {
        if (event.getPlayer() != caster || !event.isSneaking() || start == null || until <= now()
                || start.getWorld() != caster.getWorld() || caster.isInsideVehicle()) return;
        Location back = start;
        start = null;
        if (sign != null) sign.close();
        back.setYaw(caster.getYaw());
        back.setPitch(caster.getPitch());
        caster.getWorld().spawnParticle(Particle.LARGE_SMOKE, caster.getLocation().add(0, 1, 0), 14, 0.3, 0.6, 0.3, 0.02);
        caster.teleport(back);
        caster.setVelocity(new Vector());
        caster.setFallDistance(0);
        back.getWorld().spawnParticle(Particle.LARGE_SMOKE, back.clone().add(0, 1, 0), 14, 0.3, 0.6, 0.3, 0.02);
        back.getWorld().playSound(back, Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.6f);
    }
}
