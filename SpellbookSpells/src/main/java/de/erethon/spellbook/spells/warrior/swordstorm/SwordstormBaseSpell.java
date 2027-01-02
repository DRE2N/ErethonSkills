package de.erethon.spellbook.spells.warrior.swordstorm;

import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.warrior.WarriorBaseSpell;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

public class SwordstormBaseSpell extends WarriorBaseSpell {

    public static final String THEME = "swordstorm";
    public SwordstormBaseSpell(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
    }

    /** Where the caster looks, without looking up or down. */
    protected Vector facing() {
        double yaw = Math.toRadians(caster.getLocation().getYaw());
        return new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
    }

    protected void showHit(LivingEntity target, Vector way, float size) {
        showHit(target, way, size, Impact.ofSize(size));
    }

    protected void showHit(LivingEntity target, Vector way, float size, Impact impact) {
        impact(target, way, impact);
        SkillModel.cut(look, middle(target), way, THEME, "flare", size * 1.5f, 0, 5);
        SkillModel.scatter(look, middle(target), way, THEME, "shard", 4, 1.5 * size, 0.6, 0.35f * size, 7);
    }
}
