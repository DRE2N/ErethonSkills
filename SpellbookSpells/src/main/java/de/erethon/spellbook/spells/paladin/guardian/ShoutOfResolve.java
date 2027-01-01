package de.erethon.spellbook.spells.paladin.guardian;

import de.erethon.spellbook.AllySupport;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.MovementSkill;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.utils.SafeLanding;
import de.erethon.spellbook.utils.SpellListeners;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

/**
 * Leaps to the aimed ally and shouts there. Everyone around takes much less from hits until their guard is used up, and
 * monsters turn to the caster. Without an ally in view the caster shouts where they stand.
 */
@Controls(Control.TAUNT)
@AllySupport
public class ShoutOfResolve extends GuardianBaseSpell implements Listener, MovementSkill {

    private static final int LONGEST_LEAP = 16;

    private final double range = data.getDouble("range", 6);
    private final double leapRange = data.getDouble("leapRange", 16);
    private final int activeTicks = data.getInt("activeTicks", 60);
    private final double basePrevented = data.getDouble("basePrevented", 10);
    private final double resistanceCoefficient = data.getDouble("resistanceCoefficient", 0.2);
    private final double preventedShare = data.getDouble("preventedShare", 0.7);
    private final double playerCombatMultiplier = data.getDouble("playerCombatMultiplier", 1);
    private final double maximumHealthFraction = data.getDouble("maximumHealthFraction", 0.35);
    private final Map<LivingEntity, ItemDisplay> guarded = new HashMap<>();
    /** What the guard of each can still take. */
    private final Map<LivingEntity, Double> left = new HashMap<>();
    private LivingEntity ally;
    private boolean leaping;

    public ShoutOfResolve(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = activeTicks;
    }

    @Override
    public boolean isActing() {
        return leaping;
    }

    @Override
    protected boolean onPrecast() {
        return super.onPrecast() && hasEnergy(caster, data);
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        SpellListeners.register(this);
        ally = aimedAlly(leapRange, 14);
        if (ally == null || ally.getLocation().distance(caster.getLocation()) < 3) {
            shout();
            return true;
        }
        leaping = true;
        keepAliveTicks = LONGEST_LEAP + activeTicks;
        SafeLanding.grant(caster);
        SkillModel.ring(look, caster.getLocation().add(0, 0.2, 0), new Vector(0, 1, 0), THEME, 0.5f, 3f, 8);
        SkillSound.play(caster, "guardian/leap", 1f, 1f);
        return true;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (leaping) fly();
        guarded.forEach((entity, dome) -> {
            if (dome.isValid()) SkillVfx.move(dome, entity.getLocation());
        });
    }

    private void fly() {
        if (!ally.isValid() || ally.isDead() || ally.getWorld() != caster.getWorld() || currentTicks >= LONGEST_LEAP) {
            land();
            return;
        }
        Vector way = ally.getLocation().toVector().subtract(caster.getLocation().toVector());
        double distance = way.length();
        if (distance < 2.2) {
            land();
            return;
        }
        Location chest = middle(caster);
        SkillModel.flash(look, chest.clone().subtract(caster.getVelocity()), chest.toVector(), THEME, "beam_glow", 1.6f, 8);
        double lift = currentTicks < 3 && distance > 5 ? 0.3 : 0;
        caster.setVelocity(way.normalize().multiply(Math.min(1.6, distance * 0.35)).add(new Vector(0, lift, 0)));
    }

    private void land() {
        leaping = false;
        caster.setVelocity(caster.getVelocity().multiply(0.15));
        shout();
    }

    private void shout() {
        keepAliveTicks = currentTicks + activeTicks;
        Location center = caster.getLocation();
        telegraphCircle(center, range).volume(TelegraphVolume.WAVE).aura().strike(16).show();
        SkillModel.ring(look, center.clone().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, 1f, (float) range * 2, 11);
        SkillModel.ring(look, center.clone().add(0, 1.2, 0), new Vector(0, 1, 0), THEME, 0.6f, (float) range * 1.3f, 9);
        SkillSound.play(caster, "guardian/shout", 1.3f, 1f);
        for (LivingEntity entity : center.getNearbyLivingEntities(range)) {
            if (isAlly(entity)) {
                guard(entity);
            } else if (entity instanceof Mob mob && Spellbook.canAttack(caster, mob) && caster.hasLineOfSight(mob)
                    && !BossControl.apply(caster, mob, 10)) {
                mob.setTarget(caster);
            }
        }
        triggerTraits(guarded.keySet());
    }

    private void guard(LivingEntity entity) {
        ItemDisplay dome = trackVfx(SkillModel.spawn(look, entity.getLocation(), THEME, "dome", new Vector3f(0.4f), new Quaternionf()));
        guarded.put(entity, dome);
        double resistance = Spellbook.toughness(caster);
        left.put(entity, Math.min(entity.getMaxHealth() * maximumHealthFraction,
                Spellbook.byHealth(caster, basePrevented + resistance * resistanceCoefficient)));
        float width = entity.getWidth() > 1 ? (float) entity.getWidth() * 1.9f : 1.9f;
        var plugin = Spellbook.getInstance().getImplementer();
        trackVfxTask(Bukkit.getScheduler().runTaskLater(plugin, () -> SkillModel.pose(dome, new Vector3f(),
                new Vector3f(width, (float) entity.getHeight() * 2.4f, width), new Quaternionf().rotateY(1), 5), 1));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onIncomingHit(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof LivingEntity entity) || event.getDamage() <= 0) return;
        ItemDisplay dome = guarded.get(entity);
        if (dome == null) return;
        double guard = left.get(entity);
        double strength = HealingContext.shieldStrength(event, playerCombatMultiplier);
        double prevented = HealingContext.absorb(event, guard * strength, preventedShare) / strength;
        SkillSound.play(entity, "guardian/block", 1f, 1.2f);
        if (guard - prevented > 0.01) {
            left.put(entity, guard - prevented);
            return;
        }
        guarded.remove(entity);
        left.remove(entity);
        dome.remove();
        SkillModel.scatter(look, middle(entity), null, THEME, "shard", 10, 1.8, 1, 0.5f, 9);
        SkillModel.pop(look, middle(entity), THEME, "shell", 1.8f, 2.8f, 6);
    }

    @Override
    protected void cleanup() {
        SpellListeners.unregister(this);
        super.cleanup();
    }
}
