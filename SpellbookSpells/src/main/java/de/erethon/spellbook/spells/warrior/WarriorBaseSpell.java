package de.erethon.spellbook.spells.warrior;

import de.erethon.spellbook.spells.EnergyUser;
import de.erethon.spellbook.utils.SpellbookFeedback;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellCaster;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.spells.SpellbookBaseSpell;
import de.erethon.spellbook.utils.SpellbookCommonMessages;
import de.erethon.spellbook.utils.Targeted;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Display;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class WarriorBaseSpell extends SpellbookBaseSpell implements Targeted, EnergyUser {

    protected final int duration = data.getInt("duration", 0);
    public int rageCost = data.getInt("energyCost", data.getInt("rageCost", 0));
    private final Set<Display> trackedVfxDisplays = new HashSet<>();
    private final Set<BukkitTask> trackedVfxTasks = new HashSet<>();

    public WarriorBaseSpell(LivingEntity caster, SpellData spellData) {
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

    protected HeldBlade trackVfx(HeldBlade blade) {
        trackVfx(blade.display());
        return blade;
    }

    /** For effects that outlive the skill. */
    protected static void after(int ticks, Runnable action) {
        Bukkit.getScheduler().runTaskLater(Spellbook.getInstance().getImplementer(), action, ticks);
    }

    /**
     * Lets the body go along with a blow on the ground. Players who sneak stay where they are, and nobody steps over an edge.
     */
    protected void stride(Vector way, double speed) {
        if (!(caster instanceof Player player) || player.isSneaking() || !player.isOnGround() || player.isInsideVehicle()) return;
        Vector flat = way.clone().setY(0);
        if (flat.lengthSquared() < 1.0E-4) return;
        flat.normalize();
        Location ahead = player.getLocation().add(flat.clone().multiply(speed * 2.2));
        if (floor(ahead).getY() > ahead.getY() - 0.01 && ahead.clone().subtract(0, 0.2, 0).getBlock().isPassable()) return;
        player.setVelocity(flat.multiply(player.isSprinting() ? speed + 0.15 : speed).setY(0.02));
    }

    /** How fast a charge has to rise to get over a single step right ahead, or 0. */
    protected double climb(Vector way) {
        Vector ahead = way.clone().setY(0);
        if (ahead.lengthSquared() < 1.0E-4) return 0;
        BoundingBox body = caster.getBoundingBox().expand(-0.05);
        BoundingBox next = body.clone().shift(ahead.normalize().multiply(0.9));
        if (!caster.getWorld().hasCollisionsIn(next) || caster.getWorld().hasCollisionsIn(next.clone().shift(0, 1.05, 0))
                || caster.getWorld().hasCollisionsIn(body.clone().shift(0, 1.05, 0))) return 0;
        return 0.45;
    }

    /** Whether the caster holds jump, which takes them up together with an enemy. */
    protected boolean wantsUp() {
        return caster instanceof Player player && player.getCurrentInput().isJump();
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
        super.cleanup();
    }


    @Override
    protected boolean onPrecast() {
        return super.onPrecast() && hasEnergy(caster, data);
    }

    @Override
    public boolean onCast() {
        caster.setEnergy(Math.max(0, caster.getEnergy() - rageCost));
        return super.onCast();
    }

    @Override
    public int energyNeeded() {
        return rageCost;
    }

    public boolean hasEnergy(LivingEntity caster, SpellData data) {
        boolean canCast = rageCost <= caster.getEnergy();
        if (Spellbook.getInstance().isDebug()) {
            return true;
        }
        if (!canCast) {
            SpellbookFeedback.send(caster, SpellbookCommonMessages.NO_ENERGY);
        }
        return canCast;
    }

    protected boolean lookForTarget() {
        return super.lookForTarget(data.getInt("range", 32));
    }

    protected boolean lookForTarget(int range) {
        return super.lookForTarget(range);
    }

    protected boolean lookForTarget(boolean friendly) {
        return lookForTarget(friendly, 32);
    }

    protected boolean lookForTarget(boolean friendly, int range) {
        Entity target = caster.getTargetEntity(range);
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
        if (!friendly && !Spellbook.canAttack(caster, (LivingEntity) target)) {
            SpellbookFeedback.send(caster, SpellbookCommonMessages.NO_TARGET);
            return false;
        }
        this.target = (LivingEntity) target;
        return true;
    }

}
