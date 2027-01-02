package de.erethon.spellbook.traits.warrior.swordstorm;

import de.erethon.spellbook.spells.vfx.SkillVfx;
import org.joml.Vector3f;
import org.joml.Quaternionf;
import org.bukkit.entity.ItemDisplay;
import java.util.List;
import java.util.ArrayList;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.combat.Impact;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Projectile;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.util.Vector;
import de.erethon.spellbook.spells.warrior.swordstorm.SwordstormBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

/**
 * A dodged hit opens a counter: the next swing carries its user back to the attacker and hits them off balance. Dodges are
 * shorter.
 */
@Controls(Control.SLOW)
public class BladeCounter extends DisciplineTrait implements Listener {

    private static final int LUNGE_TICKS = 3;

    private int readyUntil;
    private final List<ItemDisplay> edges = new ArrayList<>();
    private LivingEntity attacker;
    private boolean lunging;
    private Telegraph sign;

    public BladeCounter(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    @Override
    public void onEvade(Entity from) {
        if (readyUntil > now()) return;
        attacker = from instanceof Projectile projectile && projectile.getShooter() instanceof LivingEntity shooter ? shooter
                : from instanceof LivingEntity living ? living : null;
        int window = data.getInt("window", 40);
        readyUntil = now() + window;
        sign = sign(caster, 1.1, window);
        SkillModel.ring(look, chest(caster), new Vector(0, 1, 0), SwordstormBaseSpell.THEME, 2.4f, 0.6f, 7);
        draw(window);
        SkillSound.play(caster, "swordstorm/ready", 0.9f, 1.2f);
    }

    @Override
    protected void onRemove() {
        lunging = false;
        readyUntil = 0;
        super.onRemove();
    }

    /** Two thin edges at the hips that point to the attacker for as long as the counter is open. */
    private void draw(int window) {
        sheathe();
        World world = caster.getWorld();
        for (int side : new int[]{-1, 1}) {
            ItemDisplay edge = keep(SkillModel.spawn(look, hips(), SwordstormBaseSpell.THEME, "slash", new Vector3f(0.1f), new Quaternionf()), window);
            edges.add(edge);
            during(edge, window, () -> caster.getWorld() == world && readyUntil > now(), age -> {
                Vector way = toAttacker();
                SkillVfx.move(edge, hips());
                float size = 1.5f * Math.min(1, age / 4f);
                SkillModel.pose(edge, way.multiply(0.35).toVector3f(), new Vector3f(size, size, size * 0.8f),
                        SkillVfx.projectileRotation(toAttacker()).rotateX(side * 0.45f), 1);
            });
        }
    }

    private void sheathe() {
        edges.forEach(ItemDisplay::remove);
        edges.clear();
    }

    private Location hips() {
        return caster.getLocation().add(0, caster.getHeight() * 0.45, 0);
    }

    /** The level way to whoever struck, or the one the caster looks. */
    private Vector toAttacker() {
        boolean there = attacker != null && attacker.isValid() && attacker.getWorld() == caster.getWorld();
        Vector way = there ? attacker.getLocation().subtract(caster.getLocation()).toVector().setY(0) : caster.getLocation().getDirection().setY(0);
        return way.lengthSquared() < 1.0E-4 ? new Vector(0, 0, 1) : way.normalize();
    }

    /** A swing at nothing becomes a leap to whoever struck. */
    @EventHandler
    public void onSwing(PlayerInteractEvent event) {
        if (event.getPlayer() != caster || !event.getAction().isLeftClick() || readyUntil <= now() || lunging || attacker == null
                || !attacker.isValid() || attacker.isDead() || attacker.getWorld() != caster.getWorld()) return;
        Vector way = attacker.getLocation().toVector().subtract(caster.getLocation().toVector());
        double distance = way.length();
        if (distance > data.getDouble("lungeRange", 7) || distance < 0.5 || way.angle(caster.getLocation().getDirection()) > Math.toRadians(60)
                || !caster.hasLineOfSight(attacker)) return;
        lunging = true;
        LivingEntity target = attacker;
        double speed = Math.max(0, distance - 1.6) / LUNGE_TICKS * 1.15;
        caster.setVelocity(way.normalize().multiply(speed).setY(Math.clamp(way.getY() * speed, 0, 0.5) + 0.08));
        SkillModel.flash(look, chest(caster), chest(target).toVector(), SwordstormBaseSpell.THEME, "beam_glow", 0.8f, 6);
        SkillSound.play(caster, "swordstorm/rush", 0.9f, 1.3f);
        later(LUNGE_TICKS, () -> {
            lunging = false;
            caster.setVelocity(caster.getVelocity().multiply(0.3));
            if (target.isValid() && !target.isDead() && target.getWorld() == caster.getWorld()
                    && target.getLocation().distanceSquared(caster.getLocation()) < 16) caster.attack(target);
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (readyUntil <= now() || event.getDamager() != caster || !isWeaponHit(event)
                || !(event.getEntity() instanceof LivingEntity target) || !Spellbook.canAttack(caster, target)) return;
        readyUntil = 0;
        sheathe();
        if (sign != null) sign.close();
        caster.addEnergy(data.getInt("energy", 10));
        if (!BossControl.apply(caster, target, 35)) effect(target, "Slow", data.getInt("slowTicks", 30), 2);
        Vector way = chest(target).toVector().subtract(chest(caster).toVector());
        SkillModel.thrust(look, chest(target), way, SwordstormBaseSpell.THEME, "streak", 3.4f, 6);
        SkillModel.cut(look, chest(target), way, SwordstormBaseSpell.THEME, "star", 1.9f, 0, 5);
        SkillModel.scatter(look, chest(target), way, SwordstormBaseSpell.THEME, "shard", 9, 2, 0.7, 0.45f, 9);
        SkillSound.play(target, "swordstorm/third", 1f, 0.9f);
        // After the damage, which the event comes before.
        later(1, () -> {
            if (!target.isValid() || target.isDead() || target.getWorld() != caster.getWorld()) return;
            Spellbook.getInstance().getOpenings().throwOff(caster, target);
            Impact.HEAVY.land(caster, target, way, null);
        });
    }
}
