package de.erethon.spellbook.spells.paladin;

import de.erethon.spellbook.spells.EnergyUser;
import de.erethon.spellbook.utils.SpellbookFeedback;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellCaster;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellEffect;
import de.erethon.spellbook.events.MovementSkillEvent;
import de.erethon.spellbook.spells.SpellbookBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.utils.SpellbookCommonMessages;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class PaladinBaseSpell extends SpellbookBaseSpell implements EnergyUser {

    private final Set<Display> trackedVfxDisplays = new HashSet<>();
    private final Set<BukkitTask> trackedVfxTasks = new HashSet<>();

    protected final int duration = data.getInt("duration", 10);
    protected final int energyCost = data.getInt("energyCost", 0);

    public PaladinBaseSpell(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
    }

    protected <T extends Display> T trackVfx(T display) {
        trackedVfxDisplays.add(display);
        return display;
    }

    protected void trackVfx(Iterable<? extends Display> displays) {
        displays.forEach(trackedVfxDisplays::add);
    }

    protected BukkitTask trackVfxTask(BukkitTask task) {
        trackedVfxTasks.add(task);
        return task;
    }

    /** The next hit with the weapon is a full one at once, like after a dodge. */
    protected void readyWeapon(LivingEntity who) {
        if (who instanceof Player player) new MovementSkillEvent(player, this).callEvent();
    }

    /**
     * Fills somebody up to this many stacks. Used for boons that come again and again, so that they do not pile up.
     * A stack that lasts longer already keeps its time.
     */
    protected void give(LivingEntity ally, String effect, int ticks, int stacks) {
        EffectData boon = ticks <= 0 || stacks <= 0 ? null : Spellbook.getEffectData(effect);
        if (boon == null) return;
        SpellEffect active = active(ally, boon);
        if (active != null && active.getTicksLeft() < ticks) active.setTicksLeft(ticks);
        int present = active == null ? 0 : active.getStacks();
        if (present < stacks) ally.addEffect(caster, boon, ticks, stacks - present);
    }

    protected static boolean has(LivingEntity one, String effect) {
        EffectData data = Spellbook.getEffectData(effect);
        return data != null && active(one, data) != null;
    }

    private static @Nullable SpellEffect active(LivingEntity one, EffectData effect) {
        for (SpellEffect active : one.getEffects()) {
            if (active.data == effect && active.getStacks() > 0) return active;
        }
        return null;
    }

    /** Tells the caster that somebody was helped. Each one in a row sounds a step higher. */
    protected void tell(String sound, int count) {
        SkillSound.playTo(caster, sound, 0.5f, Math.min(1.9f, 0.9f + 0.12f * count));
    }

    /** The level direction the caster looks in. */
    protected Vector ahead() {
        Vector way = caster.getLocation().getDirection().setY(0);
        return way.lengthSquared() < 1.0E-4 ? new Vector(0, 0, 1) : way.normalize();
    }

    /** Whether there is ground to step on within a few blocks below. */
    protected static boolean hasGround(Location at) {
        for (double down = 0.1; down <= 2.6; down += 0.5) {
            if (!at.clone().subtract(0, down, 0).getBlock().isPassable()) return true;
        }
        return false;
    }

    @Override
    protected void cleanup() {
        trackedVfxTasks.forEach(BukkitTask::cancel);
        trackedVfxTasks.clear();
        trackedVfxDisplays.forEach(display -> {
            if (display != null && display.isValid()) {
                display.remove();
            }
        });
        trackedVfxDisplays.clear();
        cleanupAnimations();
        super.cleanup();
    }

    @Override
    public boolean onCast() {
        caster.setEnergy(Math.max(0, caster.getEnergy() - energyCost));
        return super.onCast();
    }

    protected boolean lookForTarget() {
        return super.lookForTarget(32);
    }

    protected boolean lookForTarget(int range) {
        return super.lookForTarget(range);
    }

    protected boolean lookForTarget(boolean friendly) {
        return lookForTarget(friendly, 32);
    }

    protected boolean lookForTarget(boolean friendly, int range) {
        Entity target = caster.getTargetEntity(range, true);
        if (target == null) {
            SpellbookFeedback.send(caster, SpellbookCommonMessages.NO_TARGET);
            return false;
        }
        if (!(target instanceof LivingEntity)) {
            SpellbookFeedback.send(caster, SpellbookCommonMessages.NO_TARGET);
            return false;
        }
        if (friendly && Spellbook.canAttack(caster, (LivingEntity) target)) {
            SpellbookFeedback.send(caster, SpellbookCommonMessages.NOT_FRIENDLY);
            return false;
        }
        if (!caster.hasLineOfSight(target)) {
            SpellbookFeedback.send(caster, SpellbookCommonMessages.NO_TARGET);
            return false;
        }
        this.target = (LivingEntity) target;
        return true;
    }

    /**
     * The most a burst may do that gives back what a shield took: a share of the health of the caster. Mobs have far more
     * health than players, so that for them the health of whoever they hit counts.
     */
    protected double burstLimit(LivingEntity target, double share) {
        return (caster instanceof Player ? caster : target).getMaxHealth() * share;
    }

    @Override
    public int energyNeeded() {
        return energyCost;
    }

    public boolean hasEnergy(LivingEntity caster, SpellData data) {
        if (Spellbook.getInstance().isDebug()) {
            return true;
        }
        boolean canCast = energyCost <= caster.getEnergy();
        if (!canCast) {
            SpellbookFeedback.send(caster, SpellbookCommonMessages.NO_ENERGY);
        }
        return canCast;
    }

    @Override
    public List<Component> getPlaceholders(SpellCaster c) {
        spellAddedPlaceholders.add(Component.text(duration, VALUE_COLOR));
        placeholderNames.add("duration");
        spellAddedPlaceholders.add(Component.text(data.getInt("range", 0), VALUE_COLOR));
        placeholderNames.add("range");
        return super.getPlaceholders(c);
    }
}
