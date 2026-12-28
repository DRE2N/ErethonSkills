package de.erethon.spellbook.spells.paladin.inquisitor;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import net.kyori.adventure.text.Component;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.Set;

/**
 * A pillar of light that spends all Judgement in it for damage and healing. It falls on the aimed enemy, on the thrown
 * spear if nobody is aimed at, or else on the ground in view.
 */
public class HolySmite extends InquisitorBaseSpell {

    private static final int AFTERGLOW = 10;

    private final double range = data.getDouble("range", 16);
    private final double impactRadius = data.getDouble("impactRadius", 2.5);
    private final double bonusPerStack = data.getDouble("bonusPerStack", 0.35);
    private final double healPerJudgement = data.getDouble("healPerJudgement", 5);
    private final double healingPowerCoefficient = data.getDouble("healingPowerCoefficient", 0.08);
    private final int mostHealedStacks = data.getInt("mostHealedStacks", 6);
    private final double playerCombatMultiplier = data.getDouble("playerCombatMultiplier", 0.65);
    private final int delay = Math.max(3, data.getInt("delayTicks", 8));
    private Location point;
    private ItemDisplay spear;
    private ItemDisplay pillar;

    public HolySmite(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = delay + AFTERGLOW + 2;
    }

    @Override
    protected int castTicks() {
        return delay;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        point = goal();
        point.setRotation(0, 0);
        telegraphCircle(point, impactRadius).charge(delay).show();
        spear = trackVfx(SkillModel.spawn(look, point.clone().add(0, 11, 0), THEME, "spear", new Vector3f(4.5f), down()));
        pillar = trackVfx(SkillModel.spawn(look, point.clone().add(0, 7, 0), THEME, "pillar", new Vector3f(14, 0.3f, 0.3f), up()));
        caster.swingMainHand();
        SkillSound.play(point, "inquisitor/call", 1.1f, 1f);
        return true;
    }

    private static Quaternionf up() {
        return SkillVfx.projectileRotation(new Vector(0, 1, 0));
    }

    private static Quaternionf down() {
        return SkillVfx.projectileRotation(new Vector(0, -1, 0));
    }

    private Location goal() {
        LivingEntity enemy = aimed(range, 10);
        if (enemy != null) return ground(enemy.getLocation());
        Location spear = Condemn.spearOf(caster);
        if (spear != null) return ground(spear);
        Location eye = caster.getEyeLocation();
        RayTraceResult block = eye.getWorld().rayTraceBlocks(eye, eye.getDirection(), range, FluidCollisionMode.NEVER, true);
        return ground(block == null ? eye.clone().add(eye.getDirection().multiply(range)) : block.getHitPosition().toLocation(eye.getWorld()));
    }

    private static Location ground(Location at) {
        Location ground = floor(at);
        return ground == null ? at.clone() : ground.clone();
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (point == null) return;
        if (currentTicks < delay) {
            float done = currentTicks / (float) delay;
            // Slow at first, then it drops.
            SkillVfx.move(spear, point.clone().add(0, 11 - 9.4 * done * done * done, 0));
            float wide = 0.3f + 0.8f * done;
            SkillModel.pose(pillar, new Vector3f(), new Vector3f(14, wide, wide), up(), 1);
        } else if (currentTicks == delay) {
            strike();
        } else if (currentTicks == delay + 1) {
            SkillModel.pose(pillar, new Vector3f(), new Vector3f(15, 0.02f, 0.02f), up().rotateX(2), AFTERGLOW);
            SkillModel.pose(spear, new Vector3f(0, -1.5f, 0), new Vector3f(4.5f, 0.02f, 0.02f), down(), AFTERGLOW);
        }
    }

    private void strike() {
        SkillVfx.move(spear, point.clone().add(0, 1.6, 0));
        float wide = (float) impactRadius * 1.3f;
        SkillModel.pose(pillar, new Vector3f(), new Vector3f(14, wide, wide), up(), 1);
        Set<LivingEntity> struck = new HashSet<>();
        int spent = 0;
        int most = 0;
        for (LivingEntity enemy : enemies(point, impactRadius, 3)) {
            int stacks = Math.min(MOST_JUDGEMENT, judgement(enemy));
            if (!lightHit(enemy, 1 + bonusPerStack * stacks)) continue;
            spendJudgement(enemy);
            spent += stacks;
            most = Math.max(most, stacks);
            struck.add(enemy);
            showHit(enemy, new Vector(0, 1, 0), 1 + 0.3f * stacks);
            if (stacks == MOST_JUDGEMENT) enemy.addEffect(caster, Spellbook.getEffectData("Burning"), 60, 1);
            BossControl.apply(caster, enemy, 5 + 10 * stacks);
        }
        SkillModel.ring(look, point.clone().add(0, 0.25, 0), new Vector(0, 1, 0), THEME, 0.6f, (float) impactRadius * (2f + 0.4f * most), 10);
        if (most == MOST_JUDGEMENT) {
            SkillModel.pop(look, point.clone().add(0, 0.8, 0), THEME, "shell", 0.8f, (float) impactRadius * 2, 8);
            SkillModel.scatter(look, point.clone().add(0, 0.5, 0), new Vector(0, 1, 0), THEME, "shard", 14, 3.5, 0.8, 0.8f, 12);
            telegraphCircle(point, impactRadius).volume(TelegraphVolume.PILLAR).strike(14).show();
        }
        SkillSound.play(point, most == MOST_JUDGEMENT ? "inquisitor/verdict" : "inquisitor/smite", 1.3f, 1f);
        if (spent > 0) heal(Math.min(mostHealedStacks, spent));
        if (!struck.isEmpty()) triggerTraits(struck);
    }

    private double healPerStack() {
        return Spellbook.byHealth(caster, healPerJudgement + healingPowerCoefficient * Math.clamp(caster.getAttribute(Attribute.STAT_HEALINGPOWER).getValue(), 0, 100));
    }

    private void heal(int stacks) {
        double healing = Math.min(caster.getMaxHealth() * 0.3, healPerStack() * stacks);
        caster.heal(HealingContext.isPlayerCombat(caster, caster) ? healing * playerCombatMultiplier : healing);
        SkillModel.flash(look, point.clone().add(0, 1, 0), middle(caster).toVector(), THEME, "beam_twist", 0.5f, 10);
        SkillModel.scatter(look, middle(caster), new Vector(0, 1, 0), THEME, "star", 6, 1.4, 0.7, 0.35f, 12);
        SkillSound.play(caster, "inquisitor/heal", 0.7f, 1f);
    }

    @Override
    protected void addSpellPlaceholders() {
        spellAddedPlaceholders.add(Component.text(Math.round(healPerStack() * 10) / 10.0, ATTR_HEALING_POWER_COLOR));
        placeholderNames.add("healPerStack");
    }
}
