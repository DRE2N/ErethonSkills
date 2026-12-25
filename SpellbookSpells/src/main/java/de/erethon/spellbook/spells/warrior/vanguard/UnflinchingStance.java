package de.erethon.spellbook.spells.warrior.vanguard;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

public class UnflinchingStance extends VanguardBaseSpell {

    private static final int PLATES = 3;

    private final int guardTicks = data.getInt("guardTicks", 40);
    private final double baseHealing = data.getDouble("baseHealing", 16);
    private final double healingPowerCoefficient = data.getDouble("healingPowerCoefficient", 0.3);
    private final double baseGuard = data.getDouble("baseGuard", 10);
    private final double resistanceCoefficient = data.getDouble("resistanceCoefficient", 0.18);
    private final List<ItemDisplay> plates = new ArrayList<>();
    private double remainingGuard;
    private Telegraph guardRing;

    public UnflinchingStance(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = guardTicks;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        double healingPower = Math.min(100, Math.max(0,
                caster.getAttribute(Attribute.STAT_HEALINGPOWER).getValue()));
        double healing = Math.min(caster.getMaxHealth() * 0.25,
                baseHealing + healingPower * healingPowerCoefficient);
        caster.heal(HealingContext.isPlayerCombat(caster) ? healing * 0.65 : healing);
        double resistance = Math.max(0, caster.getAttribute(Attribute.RESISTANCE_PHYSICAL).getValue())
                + Math.max(0, caster.getAttribute(Attribute.RESISTANCE_MAGICAL).getValue());
        remainingGuard = Math.min(caster.getMaxHealth() * 0.2,
                baseGuard + Math.min(100, resistance) * resistanceCoefficient);

        guardRing = telegraphCircle(caster.getLocation(), 1.15).aura().follow(caster)
                .lasting(keepAliveTicks).timer().show();
        for (int i = 0; i < PLATES; i++) plates.add(trackVfx(SkillModel.spawn(plate(i), THEME, "shield", new Vector3f(0.2f), outwards(i))));
        SkillModel.ring(caster.getLocation().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, 0.5f, 3f, 8);
        SkillSound.play(caster, "vanguard/stance", 1f, 1f);
        return true;
    }

    @Override
    public double onDamage(LivingEntity attacker, double damage, PDamageType type) {
        double prevented = Math.min(remainingGuard, Math.max(0, damage) * 0.3);
        remainingGuard -= prevented;
        if (prevented > 0) playFacingHit(attacker);
        return super.onDamage(attacker, damage - prevented, type);
    }

    private Vector out(int plate) {
        double angle = Math.PI * 2 * plate / PLATES + currentTicks * 0.09;
        return new Vector(Math.cos(angle), 0, Math.sin(angle));
    }

    /** Low enough to look over them. */
    private Location plate(int index) {
        Location at = caster.getLocation().add(out(index).multiply(0.95)).add(0, 0.75, 0);
        at.setRotation(0, 0);
        return at;
    }

    private Quaternionf outwards(int plate) {
        return SkillVfx.projectileRotation(out(plate));
    }

    @Override
    protected void onTick() {
        super.onTick();
        float grown = Math.min(1, (currentTicks + 1) / 5f);
        for (int i = 0; i < plates.size(); i++) {
            SkillVfx.move(plates.get(i), plate(i));
            SkillModel.pose(plates.get(i), new Vector3f(), new Vector3f(1.05f * grown), outwards(i), 1);
        }
        if (remainingGuard > 0 || plates.isEmpty()) return;
        // Everything it could take is gone, so the plates break.
        plates.forEach(plate -> {
            SkillModel.scatter(plate.getLocation(), null, THEME, "shard", 3, 1.2, 1, 0.4f, 8);
            plate.remove();
        });
        plates.clear();
        SkillSound.play(caster, "vanguard/shatter", 0.8f, 1.2f);
    }

    private void playFacingHit(LivingEntity attacker) {
        Vector incoming = attacker == null ? caster.getLocation().getDirection().setY(0)
                : attacker.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
        if (incoming.lengthSquared() < 0.001) incoming = new Vector(0, 0, 1);
        Location at = caster.getLocation().add(incoming.normalize().multiply(0.95)).add(0, 1, 0);
        SkillModel.ring(at, incoming, THEME, 0.3f, 2f, 7);
        SkillModel.scatter(at, incoming, THEME, "shard", 5, 1.3, 0.8, 0.4f, 8);
        SkillSound.play(caster, "vanguard/block", 0.9f, 1f);
    }

    @Override
    protected void cleanup() {
        if (guardRing != null) guardRing.close();
        guardRing = null;
        super.cleanup();
    }
}
