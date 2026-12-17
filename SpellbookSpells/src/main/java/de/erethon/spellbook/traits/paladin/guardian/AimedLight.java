package de.erethon.spellbook.traits.paladin.guardian;

import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;

/** Light of Purification lands where you look instead of around you, and it takes longer. */
public class AimedLight extends DisciplineTrait {

    public AimedLight(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public int charge() {
        return data.getInt("charge", 14);
    }

    public Location center() {
        int range = data.getInt("range", 12);
        Entity aimed = caster.getTargetEntity(range, false);
        if (aimed instanceof LivingEntity) return aimed.getLocation();
        Block block = caster.getTargetBlockExact(range);
        if (block != null) return block.getLocation().add(0.5, 1, 0.5);
        return caster.getLocation().add(caster.getLocation().getDirection().setY(0).multiply(range * 0.6));
    }
}
