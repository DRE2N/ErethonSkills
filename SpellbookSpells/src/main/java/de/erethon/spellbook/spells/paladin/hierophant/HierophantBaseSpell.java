package de.erethon.spellbook.spells.paladin.hierophant;

import de.erethon.spellbook.combat.Impact;
import java.util.List;
import java.util.function.Supplier;
import org.bukkit.Color;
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
    /** Fire is deeper than the gold of everything else. */
    protected static final Color FIRE = Color.fromRGB(0xF08218), FIRE_CORE = Color.fromRGB(0xFFE39A);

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

    /** Whether a running skill can still catch fire when its caster kindles now. */
    protected boolean catchesFire() {
        return false;
    }

    /** The caster kindled while this was already running. */
    protected void ignite() {
        kindled = true;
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
        SkillModel.scatter(look, middle(target), new Vector(0, 1, 0), THEME, "tongue", 3, 1, 0.6, 0.7f, 9);
    }

    /** Shots of allies that pass the fire at these places set alight whoever they hit. */
    protected SkillField lightsShots(Supplier<List<Location>> flames) {
        return SkillField.open(SkillField.Kind.FIRE, caster, THEME, 1.4, flames,
                target -> CombatSourceContext.runSpell(this, () -> burn(target)));
    }

    protected void showHit(LivingEntity target, Vector way, float size) {
        showHit(target, way, size, Impact.ofSize(size));
    }

    protected void showHit(LivingEntity target, Vector way, float size, Impact impact) {
        impact(target, way, impact);
        SkillModel.cut(look, middle(target), way, THEME, "flare", size * 1.3f, 0, 6);
        SkillModel.scatter(look, middle(target), way, THEME, "shard", 3, 1.3 * size, 0.6, 0.35f * size, 8);
    }

    protected void showHeal(LivingEntity target) {
        SkillModel.scatter(look.shared(), target.getLocation().add(0, 0.4, 0), new Vector(0, 1, 0), THEME, "star", 4, target.getHeight(), 0.4, 0.3f, 12);
    }

    protected static Location level(Location at) {
        Location ground = floor(at);
        Location level = ground == null || at.getY() - ground.getY() > 3 ? at.clone() : ground.clone();
        level.setRotation(0, 0);
        return level;
    }
}
