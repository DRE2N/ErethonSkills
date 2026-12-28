package de.erethon.spellbook.traits.warrior.swordstorm;

import de.erethon.spellbook.AllySupport;
import de.erethon.spellbook.spells.warrior.swordstorm.SwordstormBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

/** A Charging Slash out of a sprint leaves a lane that makes allies faster. It loses the extra damage of the sprint. */
@AllySupport
public class Slipstream extends DisciplineTrait {

    public Slipstream(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public void open(Location origin, Vector direction) {
        double length = data.getDouble("length", 10);
        double width = data.getDouble("width", 2.5);
        Location end = origin.clone().add(direction.clone().multiply(length));
        Location middle = origin.clone().add(direction.clone().multiply(length / 2));
        SkillSound.play(origin, "swordstorm/wave", 1f, 0.8f);
        int[] gust = {0};
        repeat(1, 4, data.getInt("duration", 80) / 4, () -> {
            Location at = origin.clone().add(direction.clone().multiply((gust[0]++ * 1.7) % length)).add(0, 0.9, 0);
            SkillModel.ring(look, at, direction, SwordstormBaseSpell.THEME, (float) width * 0.5f, (float) width, 9);
            SkillModel.thrust(look, at, direction, SwordstormBaseSpell.THEME, "shard", 0.9f, 8);
        });
        zone(Telegraph.lane(origin, direction, length, width).aura().color(Color.fromRGB(0xFF8A3C)), middle, length / 2 + 1,
                entity -> isAlly(entity) && distanceToLine(entity.getLocation(), origin, end) <= width / 2 + 0.3,
                data.getInt("duration", 80), 10,
                ally -> effect(ally, "Speed", data.getInt("speedTicks", 50), 1));
    }
}
