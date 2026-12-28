package de.erethon.spellbook.spells.paladin.guardian;

import de.erethon.spellbook.AllySupport;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.traits.DisciplineTrait;
import de.erethon.spellbook.traits.paladin.guardian.HealingGround;
import de.erethon.spellbook.traits.paladin.guardian.OathBond;
import net.kyori.adventure.text.Component;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.Set;

/**
 * A wave of light that runs out along the aim and comes back. It heals every ally it passes, on both ways, and the
 * caster when it leaves and when they catch it again. All spare Devotion makes it stronger.
 */
@AllySupport
public class WaveOfHealing extends GuardianBaseSpell {

    private final double range = data.getDouble("range", 14);
    private final double speed = Math.max(0.3, data.getDouble("speed", 1.1));
    private final double width = data.getDouble("width", 3);
    private final double returnShare = data.getDouble("returnShare", 0.5);
    private final double baseHealing = data.getDouble("baseHealing", 18);
    private final double healingPowerCoefficient = data.getDouble("healingPowerCoefficient", 0.35);
    private final double healingPerDevotion = data.getDouble("healingPerDevotion", 0.15);
    private final int maximumDevotionSpend = data.getInt("maximumDevotionSpend", 40);
    private final double playerCombatMultiplier = data.getDouble("playerCombatMultiplier", 0.65);
    private final double maximumHealthFraction = data.getDouble("maximumHealthFraction", 0.3);
    private final Set<LivingEntity> passed = new HashSet<>();
    private final Set<LivingEntity> healed = new HashSet<>();
    private final OathBond bond = DisciplineTrait.find(caster, OathBond.class);
    private double healing;
    private Location wave;
    private Vector way;
    private double left;
    private boolean returning;
    private ItemDisplay display;

    public WaveOfHealing(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = (int) (range / speed) * 2 + 60;
    }

    @Override
    protected boolean onPrecast() {
        return super.onPrecast() && hasEnergy(caster, data);
    }

    @Override
    public boolean onCast() {
        int spent = Math.min(maximumDevotionSpend, Math.max(0, (int) caster.getEnergy() - energyCost));
        if (!super.onCast()) return false;
        caster.setEnergy(Math.max(0, caster.getEnergy() - spent));
        double healingPower = Math.clamp(caster.getAttribute(Attribute.STAT_HEALINGPOWER).getValue(), 0, 100);
        double whole = Spellbook.byHealth(caster, baseHealing + healingPowerCoefficient * healingPower + spent * healingPerDevotion);
        HealingGround ground = DisciplineTrait.find(caster, HealingGround.class);
        healing = ground == null ? whole : whole * ground.instant();
        if (ground != null) ground.spread(caster.getLocation(), whole);
        heal(caster, healing);

        way = caster.getEyeLocation().getDirection();
        wave = middle(caster).add(way.clone().multiply(0.8));
        RayTraceResult wall = wave.getWorld().rayTraceBlocks(wave, way, range, FluidCollisionMode.NEVER, true);
        left = wall == null ? range : Math.max(0.5, wall.getHitPosition().distance(wave.toVector()) - 0.6);
        display = trackVfx(SkillModel.spawn(look, wave, THEME, "crescent", new Vector3f(0.5f), SkillVfx.projectileRotation(way)));
        caster.swingMainHand();
        SkillSound.play(caster, "guardian/wave", 1f, 1f);
        SkillModel.ring(look, wave, way, THEME, 0.5f, 3f, 9);
        return true;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (display == null) return;
        if (!caster.isValid() || caster.getWorld() != wave.getWorld()) {
            endSpell();
            return;
        }
        double step = speed;
        if (returning) {
            // It hurries home, so that running away from it does not cost the heal.
            Vector home = middle(caster).subtract(wave).toVector();
            left = home.length();
            step = speed * 1.25;
            if (left <= step + 0.8) {
                arrive();
                return;
            }
            way = home.multiply(1 / left);
        }
        Vector before = wave.toVector();
        wave.add(way.clone().multiply(Math.min(step, left)));
        SkillModel.flash(look, before.toLocation(wave.getWorld()), wave.toVector(), THEME, "beam_glow", 1.6f, 10);
        SkillVfx.move(display, wave);
        float size = (float) width * 1.25f;
        SkillModel.pose(display, new Vector3f(), new Vector3f(size, size * 0.8f, size), SkillVfx.projectileRotation(way), 1);
        if (currentTicks % 3 == 0) SkillModel.scatter(look, wave, way.clone().multiply(-1), THEME, "star", 2, 1.2, 0.8, 0.3f, 12);
        for (LivingEntity ally : wave.getNearbyLivingEntities(width / 2 + 1, 2, width / 2 + 1, this::isAlly)) {
            if (ally == caster || !passed.add(ally)) continue;
            heal(ally, returning ? healing * returnShare : healing);
            if (!returning && bond != null && healed.size() == 2) bond.bind(ally);
        }
        if (returning) return;
        left -= step;
        if (left <= 0) {
            returning = true;
            passed.clear();
            SkillModel.ring(look, wave, way, THEME, 0.6f, (float) width * 1.4f, 9);
            SkillSound.play(wave, "guardian/turn", 0.8f, 1f);
        }
    }

    private void arrive() {
        heal(caster, healing * returnShare);
        SkillModel.pop(look, middle(caster), THEME, "shell", 2.6f, 0.6f, 7);
        triggerTraits(healed);
        display.remove();
        display = null;
        endSpell();
    }

    private void heal(LivingEntity target, double amount) {
        healed.add(target);
        double whole = HealingContext.isPlayerCombat(caster, target) ? amount * playerCombatMultiplier : amount;
        CombatSourceContext.heal(this, target, Math.min(whole, target.getMaxHealth() * maximumHealthFraction));
        showHeal(target);
    }

    @Override
    protected void addSpellPlaceholders() {
        spellAddedPlaceholders.add(Component.text(Spellbook.byHealth(caster, baseHealing + healingPowerCoefficient * Math.min(100,
                Math.max(0, caster.getAttribute(Attribute.STAT_HEALINGPOWER).getValue()))), ATTR_HEALING_POWER_COLOR));
        placeholderNames.add("baseHeal");
        spellAddedPlaceholders.add(Component.text((int) Math.round(returnShare * 100), VALUE_COLOR));
        placeholderNames.add("returnPercent");
    }
}
