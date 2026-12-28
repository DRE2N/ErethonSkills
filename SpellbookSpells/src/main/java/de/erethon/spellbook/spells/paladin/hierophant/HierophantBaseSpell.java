package de.erethon.spellbook.spells.paladin.hierophant;

import java.util.List;
import org.bukkit.entity.ItemDisplay;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.combat.SkillField;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.spells.paladin.PaladinBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;

public class HierophantBaseSpell extends PaladinBaseSpell {

    public static final String THEME = "hierophant";

    protected final EffectData burning = Spellbook.getEffectData("Burning");
    /** Whether this skill was cast with kindled Wrath and does more. */
    protected boolean kindled;

    public HierophantBaseSpell(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        tickInterval = 0;
    }

    /** Call it when the skill is really cast. */
    protected void useKindled() {
        kindled = Kindle.use(caster);
    }

    protected static Quaternionf up() {
        return SkillVfx.projectileRotation(new Vector(0, 1, 0));
    }

    /** The level direction the caster looks in. Mobs look at whoever they fight. */
    protected Vector facing() {
        LivingEntity enemy = caster instanceof Player ? null : aimed(24, 90);
        Vector way = enemy == null ? caster.getLocation().getDirection() : enemy.getLocation().toVector().subtract(caster.getLocation().toVector());
        way.setY(0);
        return way.lengthSquared() < 1.0E-4 ? new Vector(0, 0, 1) : way.normalize();
    }

    protected boolean lightHit(LivingEntity target, double factor) {
        return hit(target, factor, Attribute.ADVANTAGE_MAGICAL, PDamageType.MAGIC);
    }

    protected void burn(LivingEntity target) {
        target.addEffect(caster, burning, 60, 1);
        SkillModel.scatter(look, middle(target), new Vector(0, 1, 0), THEME, "flame", 4, 1.3, 0.6, 0.9f, 10);
    }

    /** Shots of allies that pass these flames set alight whoever they hit. */
    protected SkillField lightsShots(List<ItemDisplay> flames) {
        return SkillField.open(SkillField.Kind.FIRE, caster, THEME, 1.4,
                () -> flames.stream().filter(ItemDisplay::isValid).map(ItemDisplay::getLocation).toList(),
                target -> CombatSourceContext.runSpell(this, () -> burn(target)));
    }

    protected void showHit(LivingEntity target, Vector way, float size) {
        SkillModel.cut(look, middle(target), way, THEME, "flare", size * 1.6f, 0, 6);
        SkillModel.scatter(look, middle(target), way, THEME, "shard", 5, 1.5 * size, 0.6, 0.4f * size, 8);
    }

    protected void showHeal(LivingEntity target) {
        SkillModel.scatter(look.shared(), target.getLocation().add(0, 0.4, 0), new Vector(0, 1, 0), THEME, "star", 5, target.getHeight(), 0.4, 0.35f, 14);
    }

    protected static Location level(Location at) {
        Location ground = floor(at);
        Location level = ground == null || at.getY() - ground.getY() > 3 ? at.clone() : ground.clone();
        level.setRotation(0, 0);
        return level;
    }
}
