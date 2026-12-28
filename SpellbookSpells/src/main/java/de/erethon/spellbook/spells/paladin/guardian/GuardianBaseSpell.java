package de.erethon.spellbook.spells.paladin.guardian;

import de.erethon.spellbook.Spellbook;
import java.util.function.Supplier;
import java.util.List;
import org.bukkit.attribute.Attribute;
import org.bukkit.Location;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.combat.SkillField;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.spells.paladin.PaladinBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

public class GuardianBaseSpell extends PaladinBaseSpell {

    public static final String THEME = "guardian";
    private static final double WHIRL_REACH = 4.5;

    public GuardianBaseSpell(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        tickInterval = 0;
    }

    /** Whirls of allies in here carry the light to everyone friendly around them. */
    protected SkillField carriesLight(double radius, Supplier<Location> center) {
        double power = Math.clamp(caster.getAttribute(Attribute.STAT_HEALINGPOWER).getValue(), 0, 100);
        double healing = Spellbook.byHealth(caster, data.getDouble("whirlHealing", 2.5) + data.getDouble("whirlHealingPowerCoefficient", 0.05) * power);
        return SkillField.open(SkillField.Kind.LIGHT, caster, THEME, radius, () -> List.of(center.get()), whirler -> {
            for (LivingEntity ally : whirler.getLocation().getNearbyLivingEntities(WHIRL_REACH, 3, WHIRL_REACH, this::isAlly)) {
                double amount = Math.min(ally.getMaxHealth() * 0.05, healing);
                CombatSourceContext.runSpell(this, () -> ally.heal(HealingContext.isPlayerCombat(caster, ally) ? amount * 0.65 : amount));
                showHeal(ally);
            }
            SkillModel.ring(look, whirler.getLocation().add(0, 0.8, 0), new Vector(0, 1, 0), THEME, 0.8f, (float) WHIRL_REACH * 2, 10);
        });
    }

    protected void showHeal(LivingEntity target) {
        SkillModel.scatter(look.shared(), target.getLocation().add(0, 0.4, 0), new Vector(0, 1, 0), THEME, "star", 5, target.getHeight(), 0.4, 0.35f, 14);
        SkillSound.play(target, "guardian/heal", 0.7f, 1f);
    }
}
