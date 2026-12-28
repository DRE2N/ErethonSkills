package de.erethon.spellbook.spells.paladin.inquisitor;

import de.erethon.spellbook.AllySupport;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.Spellbook;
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
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A ring of fire that burns and judges enemies and heals allies. It goes with the caster, but as soon as the spear is
 * thrown it follows the spear, and it comes back with it.
 */
@AllySupport
public class HolyFire extends InquisitorBaseSpell {

    private static final int FLAMES = 11;
    private static final int PULSE = 10;

    private final double radius = data.getDouble("radius", 3.5);
    private final double pulseDamage = data.getDouble("pulseDamage", 0.2);
    private final double finalDamage = data.getDouble("finalDamage", 1.0);
    private final double followSpeed = data.getDouble("followSpeed", 1.4);
    private final double baseHealing = data.getDouble("baseHealing", 4);
    private final double healingPowerCoefficient = data.getDouble("healingPowerCoefficient", 0.1);
    private final double playerCombatMultiplier = data.getDouble("playerCombatMultiplier", 0.65);
    private final List<ItemDisplay> flames = new ArrayList<>();
    private Location center;
    private Telegraph ground;
    private boolean out;

    public HolyFire(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = duration * 20;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        Location spear = Condemn.spearOf(caster);
        center = feet(spear == null ? caster.getLocation() : spear);
        for (int i = 0; i < FLAMES; i++) {
            flames.add(trackVfx(SkillModel.spawn(look, flame(i), THEME, "flame", new Vector3f(0.2f), SkillVfx.projectileRotation(new Vector(0, 1, 0)))));
        }
        ground = telegraphCircle(center, radius).aura().lasting(keepAliveTicks).show();
        SkillModel.ring(look, center.clone().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, 0.6f, (float) radius * 2.3f, 9);
        SkillSound.play(center, "inquisitor/fire", 1.2f, 1f);
        return true;
    }

    private static Location feet(Location at) {
        Location ground = floor(at);
        Location feet = ground == null || at.getY() - ground.getY() > 3 ? at.clone() : ground.clone();
        feet.setRotation(0, 0);
        return feet;
    }

    private Location flame(int index) {
        double angle = Math.PI * 2 * index / FLAMES + currentTicks * 0.05;
        double height = 0.75 + 0.12 * Math.sin(currentTicks * 0.45 + index * 2.4);
        return center.clone().add(Math.cos(angle) * radius * 0.92, height, Math.sin(angle) * radius * 0.92);
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (center == null || out) return;
        if (!caster.isValid() || caster.isDead() || caster.getWorld() != center.getWorld()) {
            endSpell();
            return;
        }
        follow();
        float grown = Math.min(1, (currentTicks + 1) / 7f);
        for (int i = 0; i < flames.size(); i++) {
            float flicker = 1 + 0.18f * (float) Math.sin(currentTicks * 0.8 + i * 1.9);
            SkillVfx.move(flames.get(i), flame(i));
            SkillModel.pose(flames.get(i), new Vector3f(), new Vector3f(1.9f * grown * flicker, 1.7f * grown, 1.7f * grown),
                    SkillVfx.projectileRotation(new Vector(0, 1, 0)).rotateX(i + currentTicks * 0.06f), 1);
        }
        if (currentTicks >= keepAliveTicks - 1) {
            finish();
            return;
        }
        if (currentTicks % PULSE == 0) burn(pulseDamage);
        if (currentTicks % 20 == 0) heal(1);
    }

    private void follow() {
        Location spear = Condemn.spearOf(caster);
        Location goal = feet(spear == null ? caster.getLocation() : spear);
        Vector way = goal.toVector().subtract(center.toVector());
        double distance = way.length();
        if (distance > 0.05) center.add(way.multiply(Math.min(1, followSpeed / distance)));
        if (ground != null) ground.move(center);
    }

    private void burn(double factor) {
        boolean judges = currentTicks % 40 == 0;
        for (LivingEntity enemy : enemies(center, radius, 2.5)) {
            if (!lightHit(enemy, factor)) continue;
            if (judges) judge(enemy, 1);
            SkillModel.scatter(look, middle(enemy), new Vector(0, 1, 0), THEME, "flame", 2, 1, 0.5, 0.7f, 8);
        }
    }

    private void heal(double share) {
        double healing = Spellbook.byHealth(caster, baseHealing + healingPowerCoefficient
                * Math.clamp(caster.getAttribute(Attribute.STAT_HEALINGPOWER).getValue(), 0, 100)) * share;
        for (LivingEntity ally : center.getNearbyLivingEntities(radius, 2.5, radius, this::isAlly)) {
            double capped = Math.min(ally.getMaxHealth() * 0.1 * share, healing);
            CombatSourceContext.heal(this, ally, HealingContext.isPlayerCombat(caster, ally) ? capped * playerCombatMultiplier : capped);
            SkillModel.scatter(look, ally.getLocation().add(0, 0.4, 0), new Vector(0, 1, 0), THEME, "star", 3, 1.6, 0.4, 0.3f, 12);
        }
    }

    private void finish() {
        out = true;
        flames.forEach(ItemDisplay::remove);
        SkillModel.ring(look, center.clone().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, 1f, (float) radius * 2.6f, 10);
        SkillModel.scatter(look, center.clone().add(0, 0.4, 0), new Vector(0, 1, 0), THEME, "flame", 14, 3, 1, 1.8f, 11);
        SkillModel.pop(look, center.clone().add(0, 0.6, 0), THEME, "shell", 1f, (float) radius * 2, 8);
        SkillSound.play(center, "inquisitor/burst", 1.2f, 1f);
        Set<LivingEntity> burnt = new HashSet<>(enemies(center, radius, 2.5));
        burn(finalDamage);
        for (LivingEntity enemy : burnt) enemy.addEffect(caster, Spellbook.getEffectData("Weakness"), 60, 1);
        heal(2);
        triggerTraits(burnt, 1);
    }

    @Override
    protected void cleanup() {
        if (ground != null) ground.close();
        super.cleanup();
    }
}
