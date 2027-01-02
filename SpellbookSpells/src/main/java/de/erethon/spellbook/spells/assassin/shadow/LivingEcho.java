package de.erethon.spellbook.spells.assassin.shadow;

import de.erethon.spellbook.spells.vfx.LooseProp;
import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.utils.SpellListeners;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.entity.Projectile;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.util.Vector;

import java.util.Comparator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** The body of a Shadow's echo: a copy of the caster that turns to enemies and strikes along. Two hits destroy it. */
public final class LivingEcho implements Listener {

    private static final Map<UUID, LivingEcho> BY_OWNER = new ConcurrentHashMap<>();
    private static final int HITS = 2;
    private static final int SHATTER_TICKS = 11;

    private final LivingEntity owner;
    private final Mannequin body;
    private final SkillLook look;
    private int hits;

    private LivingEcho(LivingEntity owner, Location at) {
        this.owner = owner;
        look = SkillLook.of(owner, getClass());
        body = at.getWorld().spawn(at, Mannequin.class, echo -> {
            if (owner instanceof Player player) {
                echo.setProfile(ResolvableProfile.resolvableProfile(player.getPlayerProfile()));
            }
            echo.setDescription(null);
            echo.setPersistent(false);
            echo.setSilent(true);
            echo.setCollidable(false);
            echo.setImmovable(true);
            echo.setGravity(true);
            var worn = owner.getEquipment();
            if (worn != null) {
                for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
                        EquipmentSlot.FEET, EquipmentSlot.HAND}) {
                    echo.getEquipment().setItem(slot, worn.getItem(slot).clone());
                }
            }
        });
        SpellListeners.register(this);
    }

    /** @return the echo of this caster, or null if there is none */
    public static LivingEcho of(LivingEntity owner) {
        LivingEcho echo = BY_OWNER.get(owner.getUniqueId());
        if (echo != null && !echo.isAlive()) {
            echo.vanish();
            return null;
        }
        return echo;
    }

    public static LivingEcho summon(LivingEntity owner, Location at) {
        LivingEcho old = BY_OWNER.get(owner.getUniqueId());
        if (old != null) old.vanish();
        LivingEcho echo = new LivingEcho(owner, at);
        BY_OWNER.put(owner.getUniqueId(), echo);
        smoke(echo.look, at, 1.6f);
        return echo;
    }

    static void smoke(SkillLook look, Location feet, float size) {
        Location middle = feet.clone().add(0, 1, 0);
        SkillModel.pop(look, middle, ShadowBaseSpell.THEME, "shell", size, 0.1f, 7);
        SkillModel.scatter(look, middle, new Vector(0, 1, 0), ShadowBaseSpell.THEME, "shard", 9, 1.7, 1.2, 0.5f, 11);
    }

    public boolean isAlive() {
        return body.isValid() && !body.isDead() && body.getWorld() == owner.getWorld();
    }

    public Location location() {
        return body.getLocation();
    }

    public Location eye() {
        return body.getEyeLocation();
    }

    LivingEntity body() {
        return body;
    }

    public void moveTo(Location at) {
        smoke(look, body.getLocation(), 1.2f);
        body.teleport(at);
        smoke(look, at, 1.2f);
    }

    public void face(Vector point) {
        Vector way = point.clone().subtract(eye().toVector());
        if (way.lengthSquared() < 0.01) return;
        Location turned = body.getLocation().setDirection(way);
        body.setRotation(turned.getYaw(), turned.getPitch());
    }

    /** The enemy the echo would strike, or null. */
    public LivingEntity nearestEnemy(double reach) {
        return location().getNearbyLivingEntities(reach, entity -> entity != owner && entity != body
                        && Spellbook.canAttack(owner, entity) && body.hasLineOfSight(entity))
                .stream().min(Comparator.comparingDouble(entity -> entity.getLocation().distanceSquared(location()))).orElse(null);
    }

    public void swing(LivingEntity target) {
        if (target != null) face(target.getBoundingBox().getCenter());
        body.swingMainHand();
    }

    public void vanish() {
        BY_OWNER.remove(owner.getUniqueId(), this);
        SpellListeners.unregister(this);
        if (!body.isValid()) return;
        LooseProp.show(look, "echo_shatter", body.getLocation(), 1, SHATTER_TICKS, null);
        SkillSound.play(body.getLocation(), "shadow/fade", 0.8f, 1f);
        body.remove();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onHurt(EntityDamageEvent event) {
        if (event.getEntity() != body) return;
        event.setCancelled(true);
        if (!(event instanceof EntityDamageByEntityEvent hit)) return;
        LivingEntity attacker = hit.getDamager() instanceof LivingEntity living ? living
                : hit.getDamager() instanceof Projectile shot && shot.getShooter() instanceof LivingEntity shooter ? shooter : null;
        if (attacker == null || attacker == owner || !Spellbook.canAttack(attacker, owner)) return;
        body.playHurtAnimation(0);
        SkillSound.play(body.getLocation(), "shadow/hit", 0.8f, 0.7f);
        SkillModel.scatter(look, eye(), null, ShadowBaseSpell.THEME, "shard", 5, 1.1, 1, 0.4f, 8);
        // The body is gone only after the event, or other listeners would work with a removed creature.
        if (++hits >= HITS) Bukkit.getScheduler().runTask(Spellbook.getInstance().getImplementer(), this::vanish);
    }
}
