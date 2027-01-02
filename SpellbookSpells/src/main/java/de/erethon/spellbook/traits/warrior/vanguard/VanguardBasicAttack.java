package de.erethon.spellbook.traits.warrior.vanguard;

import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.api.EffectData;
import java.util.concurrent.ThreadLocalRandom;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import org.joml.Vector3f;
import org.joml.Quaternionf;
import org.bukkit.entity.ItemDisplay;
import de.erethon.papyrus.combat.CombatContext;
import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.papyrus.PDamageType;
import de.erethon.papyrus.combat.CombatSource;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellTrait;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.warrior.vanguard.VanguardBaseSpell;
import de.erethon.spellbook.utils.Facing;
import de.erethon.spellbook.utils.SpellListeners;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Weapon;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.combat.Impact;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.util.Vector;

import java.util.UUID;

/**
 * Slow, heavy axe hits: only a full one earns Momentum quickly. With a lot of Momentum the edge burns and full hits also go
 * through everyone beside the target. The shield in the other hand blocks the front. Raised right before a hit it takes
 * nearly all of it, throws the attacker off balance and gives Stability. Many blocked hits in a row wear it out for a moment.
 */
public class VanguardBasicAttack extends SpellTrait implements Listener {

    private final SkillLook look = SkillLook.of(caster, getClass());

    private final int momentumPerAttack = data.getInt("momentumPerAttack", 15);
    private final int momentumForChargedAttack = data.getInt("momentumForChargedAttack", 30);
    private final double perfectHitDamageMultiplier = data.getDouble("perfectHitDamageMultiplier", 1.05);
    private final double shieldDamageMultiplier = data.getDouble("shieldDamageMultiplier", 0.4);
    private final int shieldDownTicks = data.getInt("shieldDownTicks", 100);
    private final int perfectTicks = data.getInt("perfectTicks", 6);
    private final double perfectShieldMultiplier = data.getDouble("perfectShieldMultiplier", 0.1);
    private final int perfectMomentum = data.getInt("perfectMomentum", 20);
    private final int steadyTicks = data.getInt("steadyTicks", 60);
    private final int steadyStacks = data.getInt("steadyStacks", 1);
    private final int wearAfterHits = data.getInt("wearAfterHits", 3);
    private final double wearPerHit = data.getDouble("wearPerHit", 0.05);
    private final double wearMost = data.getDouble("wearMost", 0.25);
    private final int wearRecovery = data.getInt("wearRecovery", 40);
    private final EffectData stability = Spellbook.getEffectData("Stability");
    private final int burningMomentum = data.getInt("burningMomentum", 50);
    private final double burningShare = data.getDouble("burningShare", 0.5);
    private final double burningRadius = data.getDouble("burningRadius", 2.5);
    /** Whoever taps the key again and again never gets a perfect block. */
    private static final int SHIELD_REST_TICKS = 10;
    private static final double MELEE_REACH = 6;
    private static final int EMBER_INTERVAL = 6;
    private boolean raised;
    private boolean rested;
    private boolean burning;
    /** Blocked hits in a row, without the perfect ones. */
    private int blocked;
    private int blockedAt;
    private int loweredAt = -SHIELD_REST_TICKS;
    private UUID pendingTarget;
    private int pendingTick = -1;
    private float pendingCharge;
    private boolean wasReady = true;

    public VanguardBasicAttack(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    @Override
    protected void onAdd() {
        super.onAdd();
        caster.setMaxEnergy(100);
        SpellListeners.register(this);
    }

    @Override
    protected void onRemove() {
        SpellListeners.unregister(this);
        burning = false;
        super.onRemove();
    }

    /** Tells only the player that the next hit is a full one, the vanilla indicator is easy to miss in a fight. */
    @Override
    protected void onTick() {
        if (!(caster instanceof Player player)) return;
        watchShield(player);
        boolean burns = caster.getEnergy() >= burningMomentum;
        if (burns && !burning) {
            SkillSound.playTo(caster, "vanguard/stance", 0.5f, 1.3f);
            Vector way = caster.getLocation().getDirection();
            SkillModel.ring(look, caster.getLocation().add(0, 1, 0).add(way), way, VanguardBaseSpell.THEME, 0.4f, 1.8f, 8);
        }
        burning = burns;
        if (burns && Bukkit.getCurrentTick() % EMBER_INTERVAL == 0 && caster.isValid() && !caster.isDead()) glimmer();
        boolean ready = player.getAttackCooldown() >= 0.99f;
        if (ready && !wasReady && caster.getPersistentDataContainer().has(Spellbook.PERSISTENT_CASTING_KEY)) {
            player.playSound(player, Sound.ITEM_ARMOR_EQUIP_CHAIN, SoundCategory.PLAYERS, 0.7f, 1.7f);
        }
        wasReady = ready;
    }

    /** Embers rise from the axe, so that everyone else sees that its edge burns. */
    private void glimmer() {
        double yaw = Math.toRadians(caster.getLocation().getYaw());
        Location axe = caster.getLocation().add(-0.5 * Math.cos(yaw), caster.getHeight() * 0.4, -0.5 * Math.sin(yaw));
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Vector3f rise = new Vector3f((float) random.nextGaussian() * 0.15f, 0.8f, (float) random.nextGaussian() * 0.15f);
        Quaternionf rotation = SkillVfx.projectileRotation(new Vector(rise.x, rise.y, rise.z));
        ItemDisplay ember = SkillModel.spawn(look, axe, VanguardBaseSpell.THEME, "shard", new Vector3f(0.3f), rotation);
        if (caster instanceof Player player) SkillVfx.hideFrom(ember, player);
        Bukkit.getScheduler().runTaskLater(Spellbook.getInstance().getImplementer(), () -> SkillModel.pose(ember, rise, new Vector3f(0.01f), rotation, 12), 1);
        SkillVfx.removeAfter(ember, 14);
    }

    private void watchShield(Player player) {
        boolean raises = player.isHandRaised() && player.getActiveItem().getType() == Material.SHIELD;
        if (raises && !raised) rested = Bukkit.getCurrentTick() - loweredAt >= SHIELD_REST_TICKS;
        if (!raises && raised) loweredAt = Bukkit.getCurrentTick();
        raised = raises;
    }

    /** Vanilla only lets a shield block after a few ticks. These are the ones that count here. */
    private boolean isPerfect(Player player) {
        watchShield(player);
        return raised && rested && player.getActiveItemUsedTime() <= perfectTicks;
    }

    private static Location shield(Player player, Vector way) {
        Location at = player.getLocation().add(way.clone().multiply(0.85)).add(0, player.getHeight() * 0.42, 0);
        at.setRotation(0, 0);
        return at;
    }

    private void parry(Player player, LivingEntity attacker, Location edge, Vector way) {
        caster.addEnergy(perfectMomentum);
        if (stability != null && steadyStacks > 0) caster.addEffect(caster, stability, steadyTicks, steadyStacks);
        // A blunt wedge of light butts out of the shield, below the eyes.
        Quaternionf rotation = SkillVfx.projectileRotation(way);
        ItemDisplay wedge = SkillModel.spawn(look, shield(player, way), VanguardBaseSpell.THEME, "cone", new Vector3f(0.4f), rotation);
        Bukkit.getScheduler().runTaskLater(Spellbook.getInstance().getImplementer(), () -> SkillModel.pose(wedge, way.clone().multiply(0.9).toVector3f(),
                new Vector3f(1, 0.8f, 1.5f), rotation, 3), 1);
        Bukkit.getScheduler().runTaskLater(Spellbook.getInstance().getImplementer(), () -> SkillModel.pose(wedge, way.clone().multiply(1.2).toVector3f(),
                new Vector3f(0.6f, 0.01f, 1.8f), rotation, 3), 5);
        SkillVfx.removeAfter(wedge, 9);
        SkillModel.ring(look, edge, way, VanguardBaseSpell.THEME, 0.4f, 3.2f, 8);
        SkillModel.scatter(look, edge, way, VanguardBaseSpell.THEME, "shard", 9, 2, 0.8, 0.5f, 9);
        SkillSound.play(player, "guardian/perfect", 1.1f, 0.85f);
        // This is still inside the hit.
        Bukkit.getScheduler().runTask(Spellbook.getInstance().getImplementer(), () -> {
            if (attacker == null || !attacker.isValid() || attacker.isDead() || attacker.getWorld() != player.getWorld()
                    || attacker.getLocation().distanceSquared(player.getLocation()) > MELEE_REACH * MELEE_REACH) return;
            if (BossControl.apply(caster, attacker, 35)) return;
            Spellbook.getInstance().getOpenings().throwOff(caster, attacker);
            Impact.HEAVY.land(caster, attacker, way, null);
        });
    }

    /** Papyrus replaces the vanilla damage code, so a raised shield has no effect of its own. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void blockWithShield(EntityDamageByEntityEvent event) {
        if (event.getEntity() != caster || !(caster instanceof Player player)
                || player.getActiveItem().getType() != Material.SHIELD) return;
        CombatSource source = event.getCombatSource();
        // Bleeding and the like are already past the shield.
        if (source != null && source.type() == CombatSource.Type.EFFECT || CombatSourceContext.isOverTime()) return;
        Location from = event.getDamager().getLocation();
        if (Facing.isBehind(from, player, 90)) return;
        boolean perfect = isPerfect(player);
        if (!perfect && !player.isBlocking()) return;
        event.setDamage(event.getDamage() * (perfect ? perfectShieldMultiplier : Math.min(1, shieldDamageMultiplier + wear())));

        Vector way = player.getLocation().getDirection().setY(0);
        way = way.lengthSquared() < 1.0E-4 ? new Vector(0, 0, 1) : way.normalize();
        Location edge = player.getEyeLocation().add(way.clone().multiply(0.9)).add(0, -0.5, 0);
        if (perfect) {
            parry(player, event.getDamager() instanceof LivingEntity attacker ? attacker : null, edge, way);
            return;
        }
        boolean down = source != null && source.type() == CombatSource.Type.BASIC_ATTACK
                && event.getDamager() instanceof LivingEntity attacker && knocksShieldsDown(attacker);
        SkillModel.scatter(look, edge, way, VanguardBaseSpell.THEME, "shard", down ? 9 : 4, 1.3, 0.8, 0.35f, 8);
        SkillSound.play(player, down ? "vanguard/shatter" : "vanguard/block", 1f, 1f);
        if (down) VanguardBaseSpell.lowerGuard(player, shieldDownTicks);
    }

    /** How much more gets through, because the shield caught many hits without a rest. */
    private double wear() {
        int now = Bukkit.getCurrentTick();
        if (now - blockedAt >= wearRecovery) blocked = 0;
        blockedAt = now;
        return Math.min(wearMost, Math.max(0, ++blocked - wearAfterHits) * wearPerHit);
    }

    private static boolean knocksShieldsDown(LivingEntity attacker) {
        if (attacker.getEquipment() == null) return false;
        Weapon weapon = attacker.getEquipment().getItemInMainHand().getData(DataComponentTypes.WEAPON);
        return weapon != null && weapon.disableBlockingForSeconds() > 0;
    }

    private boolean weaponHit(EntityDamageByEntityEvent event) {
        CombatSource source = event.getCombatSource();
        return event.getDamager() == caster && event.getEntity() instanceof LivingEntity target
                && Spellbook.canAttack(caster, target)
                && event.getDamageType() == PDamageType.PHYSICAL
                && source != null && source.type() == CombatSource.Type.BASIC_ATTACK;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void captureCharge(PrePlayerAttackEntityEvent event) {
        if (event.getPlayer() != caster || !event.willAttack()) return;
        pendingTarget = event.getAttacked().getUniqueId();
        pendingTick = Bukkit.getCurrentTick();
        pendingCharge = event.getPlayer().getAttackCooldown();
    }

    private boolean isCapturedAttack(EntityDamageByEntityEvent event) {
        return pendingTick == Bukkit.getCurrentTick() && pendingTarget != null
                && pendingTarget.equals(event.getEntity().getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void strengthenFullCharge(EntityDamageByEntityEvent event) {
        if (!weaponHit(event) || !isCapturedAttack(event) || event.getDamage() <= 0
                || pendingCharge < 0.99f) return;
        event.setDamage(event.getDamage() * perfectHitDamageMultiplier);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void confirmHit(EntityDamageByEntityEvent event) {
        if (!weaponHit(event) || !isCapturedAttack(event) || event.getFinalDamage() <= 0) return;
        float charge = pendingCharge;
        if (charge >= 0.99f) {
            caster.addEnergy(momentumForChargedAttack);
            BossControl.apply(caster, (LivingEntity) event.getEntity(), 30);
            var point = event.getEntity().getLocation().add(0, 1, 0);
            Vector way = point.toVector().subtract(caster.getEyeLocation().toVector());
            SkillModel.cut(look, point, way, VanguardBaseSpell.THEME, "flare", 1.7f, 0, 6);
            SkillModel.scatter(look, point, way, VanguardBaseSpell.THEME, "shard", 5, 1.4, 0.7, 0.45f, 8);
            SkillSound.play(point, "vanguard/full", 0.45f, 1f);
            LivingEntity target = (LivingEntity) event.getEntity();
            if (caster.getEnergy() >= burningMomentum) burn(target, way, caster.withoutDealtFactor(HealingContext.withoutPlayerFactor(event, event.getDamage())) * burningShare);
            Bukkit.getScheduler().runTask(Spellbook.getInstance().getImplementer(), () -> Impact.MEDIUM.land(caster, target, way, null));
        } else if (charge >= 0.9f) {
            caster.addEnergy(momentumPerAttack);
        }
    }

    /** The burning edge goes on through everyone beside the target. */
    private void burn(LivingEntity target, Vector way, double damage) {
        Location at = target.getLocation().add(0, target.getHeight() * 0.5, 0);
        // Two halves make a level cut all around.
        Vector ahead = way.clone().setY(0);
        if (ahead.lengthSquared() < 1.0E-4) ahead = new Vector(0, 0, 1);
        for (int side : new int[]{1, -1}) {
            SkillModel.cut(look, at, ahead.clone().multiply(side), VanguardBaseSpell.THEME, "sweep", (float) burningRadius * 2, 0, 5);
        }
        // A tick later, as this is still inside the hit.
        Bukkit.getScheduler().runTask(Spellbook.getInstance().getImplementer(), () -> {
            if (!caster.isValid() || caster.isDead() || caster.getWorld() != at.getWorld()) return;
            for (LivingEntity enemy : at.getNearbyLivingEntities(burningRadius, 2)) {
                if (enemy == target || enemy == caster || !Spellbook.canAttack(caster, enemy)) continue;
                double before = enemy.getHealth() + enemy.getAbsorptionAmount();
                try (CombatContext.Scope ignored = CombatContext.enter(CombatSource.trait(this))) {
                    enemy.damage(damage, caster, PDamageType.PHYSICAL);
                }
                if (enemy.getHealth() + enemy.getAbsorptionAmount() < before) Impact.LIGHT.land(caster, enemy, way, null);
            }
        });
    }
}
