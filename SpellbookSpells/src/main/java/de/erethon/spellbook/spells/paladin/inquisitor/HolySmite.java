package de.erethon.spellbook.spells.paladin.inquisitor;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillProp;
import de.erethon.spellbook.spells.vfx.SkillSound;
import net.kyori.adventure.text.Component;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.Set;

/**
 * A hammer of light that spends all Judgement below it for damage and healing. Full Judgement weakens the enemy and gives
 * Power to allies nearby. Without Judgement it is small and falls
 * at once. The more there is, the larger, heavier and slower it gets. On the planted spear it drives the spear deeper, and
 * everyone around is dragged to it first.
 */
@Controls(Control.PULL)
public class HolySmite extends InquisitorBaseSpell {

    private static final int AFTERGLOW = 12;
    private static final double HEIGHT = 8;

    private final double impactRadius = data.getDouble("impactRadius", 2.5);
    private final double bonusPerStack = data.getDouble("bonusPerStack", 0.35);
    private final double healPerJudgement = data.getDouble("healPerJudgement", 5);
    private final double healingPowerCoefficient = data.getDouble("healingPowerCoefficient", 0.08);
    private final int mostHealedStacks = data.getInt("mostHealedStacks", 6);
    private final double playerCombatMultiplier = data.getDouble("playerCombatMultiplier", 0.65);
    private final double spearPull = data.getDouble("spearPull", 0.6);
    private final double spearPullRadius = data.getDouble("spearPullRadius", 5);
    private final int quickest = Math.max(2, data.getInt("quickTicks", 4));
    private final int longest = Math.max(quickest, data.getInt("delayTicks", 12));
    /** It follows the enemy until this many ticks before it lands. A quick one cannot wait that long. */
    private final int lockedTicks = data.getInt("lockedTicks", 6);
    private final int weaknessTicks = data.getInt("weaknessTicks", 80);
    private final int powerStacks = data.getInt("powerStacks", 3);
    private final int powerTicks = data.getInt("powerTicks", 80);
    private final double powerRadius = data.getDouble("powerRadius", 6);
    private int delay = longest;
    private int locked;
    private Location point;
    private LivingEntity followed;
    private Condemn planted;
    private Telegraph circle;
    private SkillProp hammer;
    private Vector side;

    public HolySmite(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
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
        int stacks = followed == null ? 0 : Math.min(MOST_JUDGEMENT, judgement(followed));
        // Most of the time is for the heaviest one, which everybody has to see coming.
        double heavy = stacks / (double) MOST_JUDGEMENT;
        delay = quickest + (int) Math.round((longest - quickest) * heavy * heavy);
        locked = Math.min(lockedTicks, delay / 2 + 1);
        keepAliveTicks = delay + AFTERGLOW + 2;
        circle = telegraphCircle(point, impactRadius).charge(delay).show();
        side = ahead();
        hammer = model("holy_smite_hammer", point.clone().add(0, HEIGHT, 0), 1 + 0.3 * stacks);
        hammer.turn(side);
        caster.swingMainHand();
        SkillSound.play(point, "inquisitor/call", 1.1f, 1.3f - 0.13f * stacks);
        if (planted != null) gather();
        return true;
    }

    private Location goal() {
        planted = Condemn.planted(caster);
        LivingEntity enemy = aimed(range, 10);
        Location spear = Condemn.spearOf(caster);
        if (enemy != null) {
            followed = enemy;
            if (planted != null && spear.getWorld() == enemy.getWorld() && spear.distance(enemy.getLocation()) > impactRadius + 1) planted = null;
            return ground(planted == null ? enemy.getLocation() : spear);
        }
        if (spear != null) return ground(spear);
        Location eye = caster.getEyeLocation();
        RayTraceResult block = eye.getWorld().rayTraceBlocks(eye, eye.getDirection(), range, FluidCollisionMode.NEVER, true);
        return ground(block == null ? eye.clone().add(eye.getDirection().multiply(range)) : block.getHitPosition().toLocation(eye.getWorld()));
    }

    private static Location ground(Location at) {
        Location ground = floor(at);
        return ground == null ? at.clone() : ground.clone();
    }

    /** The spear drags everyone below the hammer. */
    private void gather() {
        SkillModel.ring(look, point.clone().add(0, 0.4, 0), new Vector(0, 1, 0), THEME, (float) spearPullRadius * 2, 1f, delay);
        for (LivingEntity enemy : enemies(point, spearPullRadius, 3)) {
            Vector way = point.toVector().subtract(enemy.getLocation().toVector()).setY(0);
            double distance = way.length();
            if (distance < 1 || BossControl.apply(caster, enemy, 10)) continue;
            double most = spearPull * (enemy instanceof Player ? 0.6 : 1);
            Spellbook.push(caster, enemy, way.multiply(1 / distance).multiply(Math.min(most, distance * 0.3)).setY(0.15));
            SkillModel.flash(look, middle(enemy), point.toVector().add(new Vector(0, 1, 0)), THEME, "chain", 0.4f, 7);
        }
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (point == null) return;
        if (currentTicks < delay) {
            if (planted == null && followed != null && currentTicks <= delay - locked) follow();
            // It hangs for a moment, then it drops.
            double done = currentTicks / (double) delay;
            hammer.move(point.clone().add(0, HEIGHT * (1 - done * done * done) + 0.4 * done, 0));
        } else if (currentTicks == delay) {
            strike();
        } else if (currentTicks == delay + 8) {
            hammer.end();
        }
    }

    private void follow() {
        if (!followed.isValid() || followed.isDead() || followed.getWorld() != point.getWorld()) {
            followed = null;
            return;
        }
        Location under = ground(followed.getLocation());
        // Nobody drags the hammer across the whole field.
        if (under.distanceSquared(point) > 4) return;
        under.setRotation(0, 0);
        point = under;
        circle.move(point);
    }

    private void strike() {
        hammer.move(point);
        hammer.play("hit", 10, "rest");
        Set<LivingEntity> struck = new HashSet<>();
        int spent = 0;
        int most = 0;
        for (LivingEntity enemy : enemies(point, impactRadius, 3)) {
            int stacks = Math.min(MOST_JUDGEMENT, judgement(enemy));
            double factor = (1 + bonusPerStack * stacks) * (stacks == MOST_JUDGEMENT ? finisher(enemy) : 1);
            if (!lightHit(enemy, factor)) continue;
            spendJudgement(enemy);
            spent += stacks;
            most = Math.max(most, stacks);
            struck.add(enemy);
            Vector out = enemy.getLocation().toVector().subtract(point.toVector()).setY(0);
            showHit(enemy, planted != null ? new Vector(0, -1, 0) : out.lengthSquared() < 0.05 ? side : out.normalize(), 1 + 0.3f * stacks,
                    stacks == MOST_JUDGEMENT ? Impact.HUGE : stacks > 0 ? Impact.HEAVY : Impact.MEDIUM);
            if (stacks == MOST_JUDGEMENT) {
                enemy.addEffect(caster, Spellbook.getEffectData("Burning"), 60, 1);
                if (weaknessTicks > 0) enemy.addEffect(caster, Spellbook.getEffectData("Weakness"), weaknessTicks, 1);
            }
            BossControl.apply(caster, enemy, 5 + 10 * stacks);
        }
        if (planted != null) planted.drive();
        SkillModel.ring(look, point.clone().add(0, 0.25, 0), new Vector(0, 1, 0), THEME, 0.6f, (float) impactRadius * (1.8f + 0.2f * most), 9);
        if (most == MOST_JUDGEMENT) {
            SkillModel.scatter(look, point.clone().add(0, 0.5, 0), new Vector(0, 1, 0), THEME, "shard", 6, 2.6, 0.8, 0.6f, 11);
            telegraphCircle(point, impactRadius).volume(TelegraphVolume.PILLAR).strike(14).show();
            empower();
        }
        SkillSound.play(point, most == MOST_JUDGEMENT ? "inquisitor/verdict" : "inquisitor/smite", 1.3f, 1.15f - 0.05f * most);
        if (spent > 0) heal(Math.min(mostHealedStacks, spent));
        if (!struck.isEmpty()) triggerTraits(struck);
    }

    /** A full verdict is a sign to attack. */
    private void empower() {
        for (LivingEntity ally : point.getNearbyLivingEntities(powerRadius, 4, powerRadius, this::isAlly)) {
            give(ally, "Power", powerTicks, powerStacks);
            SkillModel.ring(look.shared(), ally.getLocation().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, 0.4f, 1.8f, 8);
        }
    }

    private double healPerStack() {
        return byHealth(healPerJudgement + healingPowerCoefficient * Math.clamp(caster.getAttribute(Attribute.STAT_HEALINGPOWER).getValue(), 0, 100));
    }

    private void heal(int stacks) {
        double healing = Math.min(caster.getMaxHealth() * 0.3, healPerStack() * stacks);
        CombatSourceContext.heal(this, caster, HealingContext.isPlayerCombat(caster, caster) ? healing * playerCombatMultiplier : healing);
        SkillModel.flash(look, point.clone().add(0, 1, 0), middle(caster).toVector(), THEME, "beam_twist", 0.35f, 8);
        SkillModel.scatter(look, middle(caster), new Vector(0, 1, 0), THEME, "star", 3, 1.2, 0.7, 0.3f, 10);
        SkillSound.play(caster, "inquisitor/heal", 0.7f, 1f);
    }

    @Override
    protected void addSpellPlaceholders() {
        spellAddedPlaceholders.add(Component.text(Math.round(healPerStack() * 10) / 10.0, ATTR_HEALING_POWER_COLOR));
        placeholderNames.add("healPerStack");
    }
}
