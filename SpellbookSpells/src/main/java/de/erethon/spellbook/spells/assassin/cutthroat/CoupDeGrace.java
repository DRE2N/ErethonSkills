package de.erethon.spellbook.spells.assassin.cutthroat;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.utils.SafeLanding;
import de.erethon.spellbook.utils.SpellbookCommonMessages;
import de.erethon.spellbook.utils.SpellbookFeedback;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/** Leaps at an enemy for a finishing cut. A kill allows another leap for a moment, several times in a row. */
public class CoupDeGrace extends CutthroatBaseSpell implements Recastable {

    private static final double STRIKE_REACH = 2.6;

    private final int reach = data.getInt("range", 12);
    private final int longestLeap = Math.max(4, data.getInt("leapTicks", 12));
    private final double executionThreshold = data.getDouble("executionThreshold", 0.25);
    private final double executionMultiplier = data.getDouble("executionMultiplier", 1.5);
    private final double woundBonus = data.getDouble("woundBonus", 0.4);
    private final double playerWoundBonus = data.getDouble("playerWoundBonus", 0.2);
    private final int maximumWounds = data.getInt("maximumWounds", 3);
    private final int again = data.getInt("againTicks", 80);
    private int leapsLeft = data.getInt("leaps", 3);
    private int leapEnd;
    private int waitUntil;
    private boolean leaping;
    private Telegraph mark;

    public CoupDeGrace(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = longestLeap + 2;
    }

    @Override
    public boolean isActing() {
        return leaping;
    }

    @Override
    protected boolean onPrecast() {
        target = aimed(reach, 14);
        if (target == null) {
            SpellbookFeedback.send(caster, SpellbookCommonMessages.NO_TARGET);
            return false;
        }
        return super.onPrecast();
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        leap();
        return true;
    }

    @Override
    public boolean recast() {
        if (leaping) return true;
        if (currentTicks >= waitUntil) return false;
        LivingEntity next = aimed(reach, 18);
        if (next == null) {
            SpellbookFeedback.send(caster, SpellbookCommonMessages.NO_TARGET);
            return true;
        }
        target = next;
        leap();
        return true;
    }

    @Override
    public Recast recastState() {
        if (leaping) return Recast.SOON;
        return currentTicks < waitUntil ? Recast.READY : Recast.OVER;
    }

    private void leap() {
        leaping = true;
        leapsLeft--;
        leapEnd = currentTicks + longestLeap;
        keepAliveTicks = leapEnd + 2;
        if (mark != null) mark.close();
        mark = telegraphCircle(target.getLocation(), target.getWidth() / 2 + 1).volume(TelegraphVolume.MAW).gather()
                .charge(longestLeap).follow(target).show();
        SkillModel.ring(look, caster.getLocation().add(0, 0.2, 0), new Vector(0, 1, 0), THEME, 0.4f, 3f, 8);
        SkillSound.play(caster, "cutthroat/leap", 1.1f, 1f);
        SafeLanding.grant(caster);
        steer(0);
    }

    /** Flies in a low arc and follows the enemy, so that only distance, walls and dodges save them. */
    private void steer(int age) {
        Vector way = target.getLocation().toVector().subtract(caster.getLocation().toVector());
        double left = Math.max(0.1, way.length() - target.getWidth() / 2 - 1);
        double pace = Math.min(1.7, left / Math.max(1, Math.min(4, longestLeap - age)));
        double lift = age < 3 && way.length() > 4 ? 0.28 : 0;
        caster.setVelocity(way.normalize().multiply(pace).add(new Vector(0, lift, 0)));
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (!leaping) return;
        if (!caster.isValid() || !target.isValid() || target.isDead() || target.getWorld() != caster.getWorld()) {
            finish();
            return;
        }
        Location chest = middle(caster);
        SkillModel.flash(look, chest.clone().subtract(caster.getVelocity()), chest.toVector(), THEME, "beam_glow", 1.3f, 7);
        double distance = caster.getLocation().distance(target.getLocation()) - target.getWidth() / 2;
        if (distance <= STRIKE_REACH) {
            finish();
            if (caster.hasLineOfSight(target)) execute();
        } else if (currentTicks >= leapEnd) {
            finish();
        } else {
            steer(longestLeap - (leapEnd - currentTicks));
        }
    }

    private void finish() {
        leaping = false;
        if (mark != null) mark.close();
        caster.setVelocity(caster.getVelocity().multiply(0.2));
        endSpell();
    }

    private void execute() {
        int wounds = wounds(target);
        double bonus = wounds * Spellbook.getScaledValue(data, caster, target, Attribute.ADVANTAGE_MAGICAL, "bleedingBonus");
        double damage = Spellbook.getVariedAttributeBasedDamage(data, caster, target, true, Attribute.ADVANTAGE_PHYSICAL)
                * (1 + Math.min(maximumWounds, wounds) * (target instanceof Player ? playerWoundBonus : woundBonus)) + bonus;
        if (!(target instanceof Player) && target.getHealth() < target.getMaxHealth() * executionThreshold) damage *= executionMultiplier;
        double before = target.getHealth() + target.getAbsorptionAmount();
        double whole = damage;
        caster.swingMainHand();
        Location at = middle(target);
        Vector way = at.toVector().subtract(caster.getEyeLocation().toVector());
        if (way.lengthSquared() < 0.01) way = caster.getLocation().getDirection();
        SkillModel.cut(look, at, way, THEME, "crescent", 5f, 0.8f, 8);
        SkillModel.cut(look, at, way, THEME, "crescent", 5f, -0.8f, 8);
        CombatSourceContext.runSpell(this, () -> target.damage(whole, caster, PDamageType.PHYSICAL));
        if (!target.isDead() && target.getHealth() + target.getAbsorptionAmount() >= before) return;
        showHit(target, way, 2);
        SkillSound.play(at, "cutthroat/execute", 1.3f, 1f);
        triggerTraits(target, 0);
        if (!target.isDead()) {
            BossControl.apply(caster, target, 30);
            return;
        }
        SkillModel.pop(look, at, THEME, "shell", 0.6f, 5f, 9);
        SkillModel.ring(look, at, new Vector(0, 1, 0), THEME, 0.5f, 7f, 11);
        SkillModel.scatter(look, at, new Vector(0, 1, 0), THEME, "shard", 22, 3.4, 1.2, 0.8f, 13);
        if (leapsLeft <= 0) return;
        waitUntil = currentTicks + again;
        keepAliveTicks = waitUntil;
        SkillSound.playTo(caster, "cutthroat/ready", 0.9f, 1f);
        mark = telegraphCircle(caster.getLocation(), 1.1).aura().follow(caster).lasting(again).timer().show();
    }

    @Override
    protected void cleanup() {
        if (mark != null) mark.close();
        super.cleanup();
    }

    @Override
    protected void addSpellPlaceholders() {
        spellAddedPlaceholders.add(Component.text(Spellbook.getScaledValue(data, caster, Attribute.ADVANTAGE_MAGICAL, "bleedingBonus"), VALUE_COLOR));
        placeholderNames.add("bleedingBonus");
        spellAddedPlaceholders.add(Component.text(again / 20.0, VALUE_COLOR));
        placeholderNames.add("againSeconds");
    }
}
