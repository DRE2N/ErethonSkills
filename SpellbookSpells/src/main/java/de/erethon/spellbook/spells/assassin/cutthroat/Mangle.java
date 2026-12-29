package de.erethon.spellbook.spells.assassin.cutthroat;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.traits.DisciplineTrait;
import de.erethon.spellbook.traits.assassin.cutthroat.SharedHunt;
import de.erethon.spellbook.utils.SpellbookCommonMessages;
import de.erethon.spellbook.utils.SpellbookFeedback;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/** Tears Wounds of an enemy open: what they would still bleed comes at once. Any of them interrupts what the enemy casts. */
@Controls(Control.INTERRUPT)
public class Mangle extends CutthroatBaseSpell {

    private final int reach = data.getInt("range", 4);
    private final int delay = Math.max(1, data.getInt("strikeDelay", 8));
    private final int maximumWounds = data.getInt("maximumWounds", 4);
    private final double bonusDamagePerStack = data.getDouble("bonusDamagePerStack", 0.2);
    private final double bleedingShare = data.getDouble("bleedingShare", 1);
    private final double playerBleedingShare = data.getDouble("playerBleedingShare", 0.5);
    private Telegraph warning;

    public Mangle(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = delay + 1;
    }

    @Override
    protected int castTicks() {
        return delay;
    }

    @Override
    protected boolean onPrecast() {
        target = aimed(reach, 25);
        if (target == null) {
            SpellbookFeedback.send(caster, SpellbookCommonMessages.NO_TARGET);
            return false;
        }
        return super.onPrecast();
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        warning = telegraphCircle(target.getLocation(), target.getWidth() / 2 + 1).gather().charge(delay).follow(target).show();
        SkillSound.play(caster, "cutthroat/windup", 0.9f, 1f);
        return true;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (currentTicks == delay) tear();
    }

    private void tear() {
        caster.swingMainHand();
        if (!target.isValid() || target.isDead() || !caster.isValid() || caster.getWorld() != target.getWorld()) return;
        Vector way = middle(target).subtract(caster.getEyeLocation()).toVector();
        if (way.length() > reach + 1 + target.getWidth() / 2 || way.lengthSquared() < 0.01 || !caster.hasLineOfSight(target)) return;
        int wounds = Math.min(maximumWounds, wounds(target));
        float size = 2.6f + 0.5f * wounds;
        SkillModel.cut(look, middle(target), way, THEME, "rake", size, 0.9f, 7);
        if (!strike(wounds)) return;
        showHit(target, way, 1 + 0.25f * wounds);
        if (wounds == 0) {
            BossControl.apply(caster, target, 25);
            return;
        }
        SkillModel.cut(look, middle(target), way, THEME, "rake", size, -0.9f, 9);
        SkillModel.pop(look, middle(target), THEME, "shell", 0.4f, size, 7);
        SkillModel.scatter(look, middle(target), null, THEME, "shard", 6 * wounds, 2.6, 1, 0.6f, 11);
        SkillSound.play(target, "cutthroat/deep", 1.1f, 1.1f - 0.08f * wounds);
        closeWounds(target, wounds);
        if (!BossControl.apply(caster, target, 40 + 10 * wounds)) breakCasts(target);
        SharedHunt hunt = DisciplineTrait.find(caster, SharedHunt.class);
        if (hunt != null) hunt.share(target);
    }

    /** One hit for everything, because a second one right after it would not count. */
    private boolean strike(int wounds) {
        double damage = Spellbook.getVariedAttributeBasedDamage(data, caster, target, true, Attribute.ADVANTAGE_PHYSICAL) * (1 + wounds * bonusDamagePerStack)
                + woundDamage(target, wounds) * (target instanceof Player ? playerBleedingShare : bleedingShare);
        double before = target.getHealth() + target.getAbsorptionAmount();
        CombatSourceContext.runSpell(this, () -> target.damage(damage, caster, PDamageType.PHYSICAL));
        return target.getHealth() + target.getAbsorptionAmount() < before;
    }

    @Override
    protected void cleanup() {
        if (warning != null) warning.close();
        super.cleanup();
    }
}
