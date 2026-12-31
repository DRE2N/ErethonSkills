package de.erethon.spellbook.spells.mob;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.spells.vfx.ModelProp;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Something breaks out of the ground, hits everybody there and holds them. They are free once they are out of it, and
 * once the mob is thrown out of what it does.
 *
 * <p>{@code hold} has the {@code model}, the {@code effect}, its {@code ticks} and the {@code radius} that it reaches.
 */
public class HoldingStrike extends Strike {

    private final int holdTicks = data.getInt("hold.ticks", 20);
    private final double holdRadius = data.getDouble("hold.radius", 2);
    private final EffectData effect = Spellbook.getEffectData(data.getString("hold.effect", "Slow"));
    private final Set<LivingEntity> held = new HashSet<>();
    private ModelProp model;

    public HoldingStrike(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = castTicks + holdTicks;
    }

    @Override
    public boolean isActing() {
        return !interrupted && !shouldRemove();
    }

    @Override
    protected void act() {
        Location ground = place.clone();
        ground.setRotation(ThreadLocalRandom.current().nextInt(360), 0);
        model = ModelProp.show(data.getString("hold.model", ""), ground, size);
        if (model != null) model.begin("rise");
        super.act();
    }

    @Override
    protected void onHit(LivingEntity victim) {
        super.onHit(victim);
        if (effect == null) return;
        victim.addEffect(caster, effect, holdTicks, 1);
        held.add(victim);
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (model != null) model.tick();
        held.removeIf(victim -> {
            if (victim.isValid() && victim.getWorld() == place.getWorld() && victim.getLocation().distance(place) <= holdRadius) return false;
            victim.removeEffect(effect);
            return true;
        });
    }

    @Override
    protected void cleanup() {
        held.forEach(victim -> victim.removeEffect(effect));
        held.clear();
        if (model != null) {
            model.end();
            playAt(place, data.getStringList("hold.endSounds"));
        }
        super.cleanup();
    }
}
