package de.erethon.spellbook.spells.assassin.shadow;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.spells.MovementSkill;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import org.bukkit.Bukkit;
import org.bukkit.Input;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.util.Vector;

/** A quick dash the way the caster walks. Going through an enemy softens blows for a moment. */
public class ShadowJump extends ShadowBaseSpell implements Listener, MovementSkill {

    private static final int DASH_TICKS = 4;

    private final double dashSpeed = data.getDouble("dashMultiplier", 1.25);
    private final int bufferTicks = data.getInt("bufferTicks", 20);
    private final double baseBufferReduction = data.getDouble("baseBufferReduction", 0.1);
    private final double resistanceCoefficient = data.getDouble("resistanceCoefficient", 0.0015);
    private Vector way;
    private Vector last;
    private int bufferUntil;

    public ShadowJump(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = DASH_TICKS + 4 + bufferTicks;
    }

    @Override
    public boolean isActing() {
        return currentTicks <= DASH_TICKS;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        way = direction();
        last = caster.getLocation().toVector();
        caster.setVelocity(way.clone().multiply(dashSpeed).setY(caster.isOnGround() ? 0.12 : Math.max(0.05, caster.getVelocity().getY())));
        LivingEcho.smoke(look, caster.getLocation(), 1.4f);
        SkillSound.play(caster, "shadow/jump", 0.9f, 1f);
        Bukkit.getPluginManager().registerEvents(this, Spellbook.getInstance().getImplementer());
        triggerTraits(0);
        return true;
    }

    @Override
    public boolean isDodge() {
        return true;
    }

    private Vector direction() {
        double yaw = Math.toRadians(caster.getLocation().getYaw());
        Vector forward = new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
        if (!(caster instanceof Player player)) return forward;
        Input input = player.getCurrentInput();
        Vector right = new Vector(-forward.getZ(), 0, forward.getX());
        Vector result = forward.clone().multiply((input.isForward() ? 1 : 0) - (input.isBackward() ? 1 : 0))
                .add(right.multiply((input.isRight() ? 1 : 0) - (input.isLeft() ? 1 : 0)));
        return result.lengthSquared() < 0.01 ? forward : result.normalize();
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (currentTicks > DASH_TICKS + 4) return;
        Location now = caster.getLocation();
        SkillModel.flash(look, last.toLocation(now.getWorld()).add(0, 1, 0), now.toVector().add(new Vector(0, 1, 0)), THEME, "beam_glow", 1.5f, 8);
        last = now.toVector();
        if (currentTicks < DASH_TICKS) {
            caster.setVelocity(way.clone().multiply(dashSpeed).setY(caster.getVelocity().getY()));
        } else if (currentTicks == DASH_TICKS) {
            caster.setVelocity(way.clone().multiply(0.35).setY(caster.getVelocity().getY()));
        }
        if (bufferUntil > 0) return;
        for (LivingEntity entity : now.getNearbyLivingEntities(1.6)) {
            if (entity == caster || !Spellbook.canAttack(caster, entity)
                    || !caster.getBoundingBox().expand(0.25).overlaps(entity.getBoundingBox())) continue;
            bufferUntil = currentTicks + bufferTicks;
            SkillModel.pop(look, now.clone().add(0, 1, 0), THEME, "shell", 0.8f, 2.6f, 7);
            SkillSound.playTo(caster, "shadow/ready", 0.8f, 1.2f);
            triggerTraits(1);
            break;
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() != caster || currentTicks >= bufferUntil) return;
        double physical = caster.getAttribute(Attribute.RESISTANCE_PHYSICAL) == null ? 0
                : caster.getAttribute(Attribute.RESISTANCE_PHYSICAL).getValue();
        double magical = caster.getAttribute(Attribute.RESISTANCE_MAGICAL) == null ? 0
                : caster.getAttribute(Attribute.RESISTANCE_MAGICAL).getValue();
        double reduction = Math.min(0.25, baseBufferReduction
                + Math.min(100, Math.max(0, Math.max(physical, magical)) / 10) * resistanceCoefficient);
        event.setDamage(event.getDamage() * (1.0 - reduction));
    }

    @Override
    protected void cleanup() {
        HandlerList.unregisterAll(this);
        super.cleanup();
    }
}
