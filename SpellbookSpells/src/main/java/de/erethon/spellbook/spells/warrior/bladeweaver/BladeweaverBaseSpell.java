package de.erethon.spellbook.spells.warrior.bladeweaver;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.warrior.WarriorBaseSpell;
import de.erethon.spellbook.traits.warrior.bladeweaver.BladeweaverBasicAttack;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

public class BladeweaverBaseSpell extends WarriorBaseSpell {

    protected static final String DEMON_FORM_TAG = "bladeweaver.demon_form";
    protected static final String THEME = "bladeweaver";

    protected int energyBuildUpFromUse = data.getInt("energyBuildUpFromUse", 5);
    protected double bonusHealthPerHit = data.getDouble("bonusHealthPerHit", 1.5);
    private boolean gaveEnergy;

    public BladeweaverBaseSpell(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        tickInterval = 0;
        // Bladeweaver abilities use energy for ult charge, not as a cost
        rageCost = 0;
    }

    protected boolean isInDemonForm() {
        return caster.getTags().contains(DEMON_FORM_TAG);
    }

    /** @return whether the target lost health */
    protected boolean hit(LivingEntity target, double factor, String coefficients) {
        double damage = factor * (coefficients == null
                ? Spellbook.getVariedAttributeBasedDamage(data, caster, target, true, Attribute.ADVANTAGE_PHYSICAL)
                : Spellbook.getVariedAttributeBasedDamage(data, caster, target, true, Attribute.ADVANTAGE_PHYSICAL, coefficients));
        double before = target.getHealth() + target.getAbsorptionAmount();
        CombatSourceContext.runSpell(this, () -> target.damage(damage, caster, PDamageType.PHYSICAL));
        if (target.getHealth() + target.getAbsorptionAmount() >= before) return false;
        giveEnergy();
        BladeweaverBasicAttack trait = BladeweaverBasicAttack.of(caster);
        if (trait != null) trait.addBonusHealth(Spellbook.byHealth(caster, bonusHealthPerHit));
        return true;
    }

    /** Throws a target up. Bosses only lose stability and players fly lower, so that they can answer. */
    protected void launch(LivingEntity target, Vector push, double height, double pressure) {
        if (BossControl.apply(caster, target, pressure)) return;
        Spellbook.push(caster, target, push.clone().setY(target instanceof Player ? Math.min(0.45, height * 0.6) : height));
    }

    protected void showHit(LivingEntity target, Vector direction, float scale) {
        Location at = target.getLocation().add(0, target.getHeight() * 0.55, 0);
        SkillModel.ring(look, at, direction, THEME, 0.3f, 1.5f * scale, 7);
        SkillModel.scatter(look, at, direction, THEME, "shard", (int) (5 * scale), 1.8 * scale, 0.6, 0.5f, 8);
        SkillSound.play(at, "bladeweaver/hit", 0.9f, 1.05f - 0.1f * scale);
    }

    /** Energy only comes from abilities that hit someone, once per cast, no matter how many targets or hits. */
    private void giveEnergy() {
        if (gaveEnergy || energyBuildUpFromUse <= 0 || isInDemonForm()) return;
        gaveEnergy = true;
        caster.addEnergy(energyBuildUpFromUse);
    }

    @Override
    protected boolean onPrecast() {
        // Bladeweaver abilities don't consume rage, so skip the parent check
        return isOffCooldown();
    }
}
