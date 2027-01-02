package de.erethon.spellbook.traits;

import de.erethon.spellbook.spells.SpellbookBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillLook;
import java.util.function.IntConsumer;
import java.util.function.BooleanSupplier;
import org.joml.Vector3f;
import org.joml.Quaternionf;
import org.bukkit.entity.ItemDisplay;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.papyrus.PDamageType;
import de.erethon.papyrus.combat.CombatContext;
import de.erethon.papyrus.combat.CombatSource;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphStyle;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellTrait;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.utils.SpellListeners;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** A trait the player picked for their discipline. It changes how a skill or the dodge works and always asks for something in return. */
public abstract class DisciplineTrait extends SpellTrait {

    /** How allies see what this trait shows. */
    protected final SkillLook look = SkillLook.of(caster, getClass());
    private final Set<BukkitRunnable> tasks = new HashSet<>();
    private final Set<Telegraph> shown = new HashSet<>();
    private final Set<ItemDisplay> models = new HashSet<>();
    private boolean attached;

    protected DisciplineTrait(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    /** The trait of that class the creature currently uses. Skills ask this to see whether they work differently. */
    public static <T extends DisciplineTrait> @Nullable T find(LivingEntity caster, Class<T> type) {
        for (SpellTrait trait : caster.getActiveTraits()) {
            if (trait.isActive() && type.isInstance(trait)) return type.cast(trait);
        }
        return null;
    }

    /* Dodging */

    /** Called when the caster dodges, with the flat direction they went. */
    public void onDodge(Vector direction) {
    }

    /** Called when a skill of the caster counts as a dodge. */
    public void onDodgeSkill(Vector direction) {
        onDodge(direction);
    }

    /** Called when a hit went through the caster because of a dodge. */
    public void onEvade(Entity attacker) {
    }

    /** Factor on the distance of the dodge. */
    public double dodgeDistance() {
        return data.getDouble("dodgeDistance", 1);
    }

    /* Life of the trait */

    @Override
    protected void onAdd() {
        super.onAdd();
        attached = true;
        if (this instanceof Listener listener) {
            SpellListeners.register(listener);
        }
    }

    @Override
    protected void onRemove() {
        attached = false;
        if (this instanceof Listener listener) SpellListeners.unregister(listener);
        for (BukkitRunnable task : List.copyOf(tasks)) task.cancel();
        tasks.clear();
        shown.forEach(Telegraph::close);
        shown.clear();
        models.forEach(ItemDisplay::remove);
        models.clear();
        super.onRemove();
    }

    protected boolean usable() {
        return attached && caster.isValid() && !caster.isDead();
    }

    /** Runs once after a delay, unless the trait is gone by then. */
    protected void later(int ticks, Runnable action) {
        repeat(ticks, 1, 1, action);
    }

    /** Runs several times, the first time after the delay. */
    protected void repeat(int delay, int interval, int times, Runnable action) {
        BukkitRunnable task = new BukkitRunnable() {
            private int left = times;

            @Override
            public void run() {
                if (left-- > 0 && usable()) action.run();
                if (left <= 0 || !usable()) {
                    cancel();
                    tasks.remove(this);
                }
            }
        };
        tasks.add(task);
        task.runTaskTimer(Spellbook.getInstance().getImplementer(), delay, interval);
    }

    /** An area on the ground that stays for a while and does something to whoever stands in it. */
    protected void zone(Telegraph area, Location center, double reach, Predicate<LivingEntity> inside,
                        int duration, int interval, Consumer<LivingEntity> effect) {
        show(area.lasting(duration).timer());
        repeat(1, interval, Math.max(1, duration / interval), () -> {
            for (LivingEntity entity : center.getNearbyLivingEntities(reach, 3)) {
                if (entity.isValid() && !entity.isDead() && inside.test(entity)) effect.accept(entity);
            }
        });
    }

    /* Looks */

    /** Shows an area that goes away together with the trait. */
    protected Telegraph show(Telegraph telegraph) {
        shown.removeIf(Telegraph::isOver);
        shown.add(telegraph);
        return telegraph.by(caster).style(TelegraphStyle.of(getClass())).shared(look.forAllies()).show();
    }

    /** A ring around a creature that tells everyone something is up with it. */
    protected Telegraph sign(LivingEntity entity, double radius, int ticks) {
        return show(Telegraph.circle(entity.getLocation(), radius).aura().follow(entity).lasting(ticks).timer());
    }

    /** A model that turns above a creature for as long as the condition holds. */
    protected void carry(LivingEntity bearer, String theme, String shape, float size, int ticks, BooleanSupplier holds) {
        ItemDisplay model = keep(SkillModel.spawn(look, above(bearer), theme, shape, 0.05f), ticks);
        during(model, ticks, holds, age -> {
            if (!bearer.isValid() || bearer.isDead() || bearer.getWorld() != model.getWorld()) {
                model.remove();
                return;
            }
            SkillVfx.move(model, above(bearer));
            float grown = size * Math.min(1, age / 5f);
            SkillModel.pose(model, new Vector3f(), new Vector3f(grown), new Quaternionf().rotateY(age * 0.12f), 1);
        });
    }

    private static Location above(LivingEntity bearer) {
        return bearer.getLocation().add(0, bearer.getHeight() + 0.7, 0);
    }

    /** Light between the caster and someone else, seen while the condition holds. */
    protected void link(LivingEntity other, String theme, float width, int ticks, BooleanSupplier holds) {
        ItemDisplay beam = keep(SkillModel.beam(look, chest(caster), chest(other).toVector(), theme, "beam_twist", width), ticks);
        during(beam, ticks, () -> true, age -> {
            boolean seen = other.isValid() && other.getWorld() == beam.getWorld() && caster.getWorld() == beam.getWorld() && holds.getAsBoolean();
            if (seen) SkillModel.stretch(beam, chest(caster).toVector(), chest(other).toVector(), width);
            else SkillModel.pose(beam, new Vector3f(), new Vector3f(0.01f), new Quaternionf(), 1);
        });
    }

    protected static Location chest(LivingEntity entity) {
        return entity.getLocation().add(0, entity.getHeight() * 0.6, 0);
    }

    /** Removes the model after that time, or together with the trait. */
    protected ItemDisplay keep(ItemDisplay model, int ticks) {
        models.removeIf(old -> !old.isValid());
        models.add(model);
        Bukkit.getScheduler().runTaskLater(Spellbook.getInstance().getImplementer(), model::remove, ticks);
        return model;
    }

    /** Does something with a display in every tick while the condition holds, and removes it then. */
    protected void during(ItemDisplay model, int ticks, BooleanSupplier holds, IntConsumer frame) {
        new BukkitRunnable() {
            private int age;

            @Override
            public void run() {
                if (!model.isValid() || ++age > ticks || !usable() || !holds.getAsBoolean()) {
                    model.remove();
                    cancel();
                    return;
                }
                frame.accept(age);
            }
        }.runTaskTimer(Spellbook.getInstance().getImplementer(), 1, 1);
    }

    /* Fighting */

    /** A configured amount that grows with an attribute. */
    protected double power(String key, double fallback, Attribute attribute) {
        double value = caster.getAttribute(attribute) == null ? 0 : caster.getAttribute(attribute).getValue();
        return Math.max(0, value) * data.getDouble(key, fallback);
    }

    /** @return true if the hit got through */
    protected boolean hurt(LivingEntity target, double amount, PDamageType type) {
        if (!Spellbook.canAttack(caster, target)) return false;
        double dealt = target instanceof Player ? amount * data.getDouble("playerMultiplier", 0.6) : amount;
        double before = target.getHealth() + target.getAbsorptionAmount();
        try (CombatContext.Scope ignored = CombatContext.enter(CombatSource.trait(this))) {
            target.damage(dealt, caster, type);
        }
        return target.getHealth() + target.getAbsorptionAmount() < before;
    }

    protected void effect(LivingEntity target, String id, int ticks, int stacks) {
        EffectData effect = Spellbook.getEffectData(id);
        if (effect != null) target.addEffect(caster, effect, ticks, stacks);
    }

    protected Collection<LivingEntity> enemies(Location center, double radius) {
        return center.getNearbyLivingEntities(radius, entity -> entity != caster && !entity.isDead()
                && Spellbook.canAttack(caster, entity) && (!(caster instanceof Player) || SpellbookBaseSpell.reaches(center, entity)));
    }

    protected boolean isAlly(Entity entity) {
        return entity instanceof Player player && player != caster && !player.isDead()
                && !Spellbook.canAttack(caster, player);
    }

    protected Collection<Player> allies(Location center, double radius) {
        return center.getNearbyPlayers(radius, this::isAlly);
    }

    protected @Nullable Player nearestAlly(double radius) {
        return allies(caster.getLocation(), radius).stream()
                .min(Comparator.comparingDouble(ally -> ally.getLocation().distanceSquared(caster.getLocation())))
                .orElse(null);
    }

    protected static boolean isWeaponHit(EntityDamageByEntityEvent event) {
        CombatSource source = event.getCombatSource();
        return source != null && source.type() == CombatSource.Type.BASIC_ATTACK && event.getDamage() > 0;
    }

    /** Flat distance of a place to the line between two others. */
    protected static double distanceToLine(Location place, Location from, Location to) {
        Vector line = to.toVector().subtract(from.toVector()).setY(0);
        Vector offset = place.toVector().subtract(from.toVector()).setY(0);
        double length = line.lengthSquared();
        double along = length < 0.0001 ? 0 : Math.clamp(offset.dot(line) / length, 0, 1);
        return offset.subtract(line.multiply(along)).length();
    }

    protected static int now() {
        return Bukkit.getCurrentTick();
    }
}
