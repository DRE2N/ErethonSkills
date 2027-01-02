package de.erethon.spellbook.spells.assassin.shadow;

import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.Combo;
import de.erethon.spellbook.spells.MovementSkill;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.utils.SpellListeners;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.util.Vector;

/**
 * A short, hard dash the way the caster walks, also right through enemies. The next blow on an enemy they went through
 * counts as from behind, and blows on the caster are softer for a moment.
 */
public class ShadowJump extends ShadowBaseSpell implements Listener, MovementSkill {

    private static final int DASH_TICKS = 3;
    /** The speed in the file was made for a longer dash. */
    private static final double PACE = 1.3;
    private static final double BURST = 1.25;

    private final double dashSpeed = data.getDouble("dashMultiplier", 1.25);
    private final int bufferTicks = data.getInt("bufferTicks", 20);
    private final int unseenTicks = data.getInt("unseenTicks", 20);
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
        way = walkDirection();
        Location start = caster.getLocation();
        last = start.toVector();
        highSteps(true);
        dash(way, dashSpeed * PACE * BURST);
        Silhouette.stretch(look, start, way, 6);
        SkillModel.ring(look, start.clone().add(0, 1, 0), way, THEME, 2f, 0.3f, 6);
        SkillSound.play(caster, "shadow/jump", 0.9f, 1.1f);
        SpellListeners.register(this);
        triggerTraits(0);
        return true;
    }

    @Override
    public boolean isDodge() {
        return true;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (currentTicks > DASH_TICKS + 2) return;
        Vector now = caster.getLocation().toVector();
        for (LivingEntity enemy : swept(last, now.clone().add(way.clone().multiply(0.5)), 1)) {
            passThrough(enemy);
            if (bufferUntil == 0) slip(enemy);
        }
        last = now;
        if (currentTicks < DASH_TICKS) {
            dash(way, dashSpeed * PACE);
        } else if (currentTicks == DASH_TICKS) {
            highSteps(false);
            dash(way, 0.35);
            Combo.note(caster, ShadowJump.class);
        }
    }

    private void slip(LivingEntity enemy) {
        bufferUntil = currentTicks + bufferTicks;
        Unseen.grant(caster, enemy, unseenTicks);
        SkillModel.scatter(look, middle(enemy), way, THEME, "shard", 6, 1.6, 0.6, 0.45f, 8);
        SkillModel.ring(look, middle(enemy), way, THEME, 0.4f, 2f, 7);
        SkillSound.playTo(caster, "shadow/ready", 0.9f, 1.2f);
        triggerTraits(1);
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
        SpellListeners.unregister(this);
        super.cleanup();
    }
}
