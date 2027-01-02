package de.erethon.spellbook.traits.paladin.guardian;

import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;

/** The lantern of Light of Purification is thrown to where the caster looks and stays there for everyone who comes. */
public class AimedLight extends DisciplineTrait {

    public AimedLight(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public int charge() {
        return data.getInt("charge", 14);
    }

    /** How long the lantern stands there and helps whoever comes, in ticks. */
    public int stay() {
        return data.getInt("stay", 80);
    }

    public Location center() {
        int range = data.getInt("range", 12);
        Entity aimed = caster.getTargetEntity(range, false);
        if (aimed instanceof LivingEntity) return aimed.getLocation();
        Block block = caster.getTargetBlockExact(range);
        if (block != null) return block.getLocation().add(0.5, block.getBoundingBox().getHeight(), 0.5);
        return caster.getLocation().add(caster.getLocation().getDirection().setY(0).multiply(range * 0.6));
    }
}
