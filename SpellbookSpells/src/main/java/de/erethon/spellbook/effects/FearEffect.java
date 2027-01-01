package de.erethon.spellbook.effects;

import de.erethon.bedrock.chat.MessageUtil;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.HardControlEffect;
import de.erethon.spellbook.api.SpellEffect;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

public class FearEffect extends SpellEffect implements HardControlEffect {

    Vector awayVector;

    public FearEffect(EffectData data, LivingEntity caster, LivingEntity target, int duration, int stacks) {
        super(data, caster, target, duration, stacks);
        // Only the direction counts, or the speed would depend on how far away the caster stands.
        awayVector = target.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
        if (awayVector.lengthSquared() > 1.0E-6) awayVector.normalize();
    }

    @Override
    public void onApply() {
        if (awayVector.lengthSquared() == 0) return;
        target.setRotation(target.getLocation().setDirection(awayVector).getYaw(), target.getLocation().getPitch());
    }

    @Override
    public void onTick() {
        // A copy, so that the speed stays the same in every tick. The target keeps falling on its own.
        target.setVelocity(awayVector.clone().multiply(data.getDouble("speed", 1.1)).setY(target.getVelocity().getY()));
    }
}
