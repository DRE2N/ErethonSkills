package de.erethon.spellbook.spells.warrior.swordstorm;

import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** An upward cut that stops a cast and throws the target up. Sword hits before it lands are much stronger. */
@Controls({Control.LAUNCH, Control.INTERRUPT})
public class RisingCut extends SwordstormBaseSpell {

    private final double range = data.getDouble("range", 4.5);
    private final int ticksForFollowUp = data.getInt("ticksForFollowUp", 24);
    private final double launchMin = data.getDouble("upwardLaunchVelocityMin", 0.5);
    private final double launchMax = data.getDouble("upwardLaunchVelocityMax", 0.8);
    private final double followUpMin = data.getDouble("followUpDamageMultiplierMin", 1.5);
    private final double followUpMax = data.getDouble("followUpDamageMultiplierMax", 2);
    private boolean launched;
    private ItemDisplay mark;

    public RisingCut(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        tickInterval = 0;
        keepAliveTicks = ticksForFollowUp;
    }

    @Override
    protected boolean onPrecast() {
        if (!super.onPrecast()) return false;
        target = aimed(range, 30);
        return target != null || lookForTarget((int) Math.ceil(range)) && Spellbook.canAttack(caster, target);
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        Vector way = target.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
        if (way.lengthSquared() < 0.01) way = caster.getLocation().getDirection().setY(0.01);
        caster.swingMainHand();
        SkillModel.cut(look, middle(target), way, THEME, "sweep", 4f, 90, 7);
        SkillModel.cut(look, middle(target).add(0, 0.8, 0), new Vector(0, 1, 0).add(way.clone().normalize().multiply(0.25)), THEME, "crescent", 3f, 0, 8);
        SkillSound.play(caster, "swordstorm/rise", 1f, 1f);
        if (!hit(target, 1, Attribute.ADVANTAGE_PHYSICAL, PDamageType.PHYSICAL) || target.isDead()) return true;
        showHit(target, new Vector(0, 1, 0), 1.3f);
        breakCasts(target);
        if (BossControl.apply(caster, target, 40)) return true;
        launched = true;
        double speed = Spellbook.getGrowingValue(data, caster, target, Attribute.ADVANTAGE_MAGICAL, launchMin, launchMax, "upwardLaunchVelocity");
        Spellbook.push(caster, target, new Vector(target.getVelocity().getX() * 0.3, target instanceof Player ? speed * 0.8 : speed, target.getVelocity().getZ() * 0.3));
        mark = trackVfx(SkillModel.spawn(look, under(), THEME, "ring_0", new Vector3f(0.5f), flat()));
        return true;
    }

    private static Quaternionf flat() {
        return SkillVfx.projectileRotation(new Vector(0, 1, 0));
    }

    private Location under() {
        Location at = target.getLocation().add(0, -0.1, 0);
        at.setRotation(0, 0);
        return at;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (!launched || mark == null) return;
        if (!target.isValid() || target.isDead() || currentTicks > 6 && target.isOnGround()) {
            drop();
            return;
        }
        float left = 1 - currentTicks / (float) ticksForFollowUp;
        SkillVfx.move(mark, under());
        SkillModel.pose(mark, new Vector3f(), new Vector3f(0.6f + 1.8f * left), flat().rotateX(currentTicks * 0.2f), 1);
    }

    private void drop() {
        launched = false;
        if (mark != null) mark.remove();
        mark = null;
        endSpell();
    }

    @Override
    public double onAttack(LivingEntity attacked, double damage, PDamageType type) {
        if (launched && attacked == target && type == PDamageType.PHYSICAL && currentTicks > 0) {
            damage *= Spellbook.getGrowingValue(data, caster, target, Attribute.ADVANTAGE_PHYSICAL, followUpMin, followUpMax, "followUpDamageMultiplier");
            Vector way = target.getLocation().toVector().subtract(caster.getLocation().toVector()).add(new Vector(0, 0.01, 0));
            SkillModel.ring(look, middle(target), way, THEME, 0.4f, 3.2f, 8);
            showHit(target, way, 1.6f);
            SkillSound.play(target, "swordstorm/third", 1f, 0.85f);
            // Keeps the target in the air for the next hit.
            if (!(target instanceof Player)) Spellbook.push(caster, target, target.getVelocity().setY(0.28));
        }
        return super.onAttack(attacked, damage, type);
    }

    @Override
    protected void addSpellPlaceholders() {
        spellAddedPlaceholders.add(Component.text(Math.round(100 * Spellbook.getGrowingValue(data, caster, null, Attribute.ADVANTAGE_PHYSICAL,
                followUpMin, followUpMax, "followUpDamageMultiplier")) / 100.0, ATTR_PHYSICAL_COLOR));
        placeholderNames.add("followUpDamageMultiplier");
    }
}
