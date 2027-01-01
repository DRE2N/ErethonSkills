package de.erethon.spellbook.spells.warrior.swordstorm;

import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.traits.DisciplineTrait;
import de.erethon.spellbook.traits.warrior.swordstorm.DragChain;
import de.erethon.spellbook.traits.warrior.swordstorm.HookedPull;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.joml.Vector3f;

/** Short fishing-rod tap that wins spacing without a long forced pull. */
@Controls(Control.STUN)
public class Harpoon extends SwordstormBaseSpell {

    private static final int MOB_HALT_TICKS = 20;
    private static final double HIT_SIZE = 0.35;

    private final double range = data.getDouble("range", 8);
    private final double projectileSpeed = data.getDouble("projectileSpeed", 1.5);
    private Location hook;
    private Vector direction;
    private double gone;
    private ItemDisplay line;
    private ItemDisplay barb;

    public Harpoon(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = 20;
        tickInterval = 0;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        hook = caster.getEyeLocation();
        direction = hook.getDirection();
        hook.setRotation(0, 0);
        line = trackVfx(SkillModel.beam(look, hand(), hook.toVector(), THEME, "beam", 0.12f));
        barb = trackVfx(SkillModel.spawn(look, hook, THEME, "shard", new Vector3f(0.7f), SkillVfx.projectileRotation(direction)));
        caster.swingMainHand();
        SkillSound.play(caster, "swordstorm/cast", 0.9f, 1f);
        return true;
    }

    @Override
    protected void onTick() {
        super.onTick();
        // Traced by hand: a thrown entity misses a large mob whose hitbox it starts in, and allies would stop it.
        RayTraceResult hit = hook.getWorld().rayTrace(hook, direction, projectileSpeed, FluidCollisionMode.NEVER, true, HIT_SIZE,
                entity -> entity instanceof LivingEntity living && Spellbook.canAttack(caster, living));
        if (hit != null) {
            if (hit.getHitEntity() instanceof LivingEntity target) catchTarget(target);
            endSpell();
            return;
        }
        hook.add(direction.clone().multiply(projectileSpeed));
        gone += projectileSpeed;
        if (gone >= range) {
            endSpell();
            return;
        }
        SkillModel.stretch(line, hand().toVector(), hook.toVector(), 0.12f);
        SkillVfx.move(barb, hook);
    }

    private Location hand() {
        return caster.getLocation().add(0, caster.getHeight() * 0.65, 0);
    }

    private void catchTarget(LivingEntity target) {
        HookedPull pull = DisciplineTrait.find(caster, HookedPull.class);
        DragChain chain = DisciplineTrait.find(caster, DragChain.class);
        if (!hurt(target, pull, chain)) return;
        if (chain != null) chain.mark(target);
        if (pull != null) pull.pull(target);
        if (!BossControl.apply(caster, target, 15) && pull == null) {
            if (target instanceof Player player) {
                player.setSprinting(false);
                Vector velocity = player.getVelocity();
                player.setVelocity(velocity.multiply(0.8));
            } else {
                Spellbook.push(caster, target, new Vector(0, Math.min(0, target.getVelocity().getY()), 0));
                target.addEffect(caster, Spellbook.getEffectData("Stun"), MOB_HALT_TICKS, 1);
            }
        }
        Vector back = caster.getLocation().toVector().subtract(target.getLocation().toVector());
        SkillModel.flash(look, hand(), middle(target).toVector(), THEME, "beam", 0.3f, 7);
        SkillModel.ring(look, middle(target), back, THEME, 0.3f, 1.8f, 7);
        showHit(target, back, 0.9f);
        SkillSound.play(target, "swordstorm/hook", 1f, 1f);
    }

    /** @return true if the hook got hold of the target */
    private boolean hurt(LivingEntity target, HookedPull pull, DragChain chain) {
        if (chain != null) return true;
        double damage = Spellbook.getVariedAttributeBasedDamage(data, caster, target,
                true, Attribute.ADVANTAGE_PHYSICAL) * (pull == null ? 1 : pull.factor());
        double before = target.getHealth() + target.getAbsorptionAmount();
        CombatSourceContext.runSpell(this, () -> target.damage(damage, caster, PDamageType.PHYSICAL));
        return target.getHealth() + target.getAbsorptionAmount() < before;
    }
}
