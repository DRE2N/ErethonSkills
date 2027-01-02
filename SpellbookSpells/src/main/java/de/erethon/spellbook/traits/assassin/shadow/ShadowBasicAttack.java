package de.erethon.spellbook.traits.assassin.shadow;

import de.erethon.spellbook.spells.vfx.FlatSign;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.assassin.shadow.Unseen;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.papyrus.PDamageType;
import de.erethon.papyrus.combat.CombatSource;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellTrait;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.assassin.shadow.ShadowMark;
import de.erethon.spellbook.spells.assassin.shadow.ShadowBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.utils.Facing;
import de.erethon.spellbook.utils.SpellListeners;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInputEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.util.Vector;

/**
 * Weapon hits from behind deal more damage and give more energy. A dagger on the back of an enemy shows the caster when they
 * stand right. They can also jump once more in the air.
 */
public class ShadowBasicAttack extends SpellTrait implements Listener {

    private final SkillLook look = SkillLook.of(caster, getClass());

    private final double rearConeDegrees = data.getDouble("backAngleForBonus", 40);
    private final int normalEnergy = data.getInt("normalEnergy", 8);
    private final int bonusEnergy = data.getInt("bonusEnergy", 7);
    private final double bonusDamageMultiplier = data.getDouble("bonusDamageMultiplier", 1.2);
    private final double doubleJumpMultiplier = data.getDouble("doubleJumpMultiplier", 0.25);
    private final double doubleJumpVelocity = data.getDouble("doubleJumpVelocity", 0.6);
    private final AttributeModifier noFallDamageModifier = new AttributeModifier(
            new NamespacedKey("spellbook", "shadow_basic_attack"), 16,
            AttributeModifier.Operation.ADD_NUMBER);
    private static final double SIGN_REACH = 4;
    private static final int SIGN_INTERVAL = 2;
    /** So long the sign is gone after a blow that broke it. */
    private static final int SIGN_BROKEN = 10;
    private boolean usedAirJump;
    private FlatSign sign;
    private int signAt;
    private LivingEntity signOn;

    public ShadowBasicAttack(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    @Override
    protected void onAdd() {
        super.onAdd();
        caster.setMaxEnergy(100);
        var safeFall = caster.getAttribute(Attribute.SAFE_FALL_DISTANCE);
        if (safeFall != null && safeFall.getModifier(noFallDamageModifier.getKey()) == null) {
            safeFall.addTransientModifier(noFallDamageModifier);
        }
        SpellListeners.register(this);
    }

    @Override
    protected void onRemove() {
        SpellListeners.unregister(this);
        hideSign();
        var safeFall = caster.getAttribute(Attribute.SAFE_FALL_DISTANCE);
        if (safeFall != null && safeFall.getModifier(noFallDamageModifier.getKey()) != null) {
            safeFall.removeModifier(noFallDamageModifier.getKey());
        }
        super.onRemove();
    }

    private boolean weaponHit(EntityDamageByEntityEvent event) {
        CombatSource source = event.getCombatSource();
        return event.getDamager() == caster && event.getEntity() instanceof LivingEntity
                && event.getDamageType() == PDamageType.PHYSICAL && source != null
                && source.type() == CombatSource.Type.BASIC_ATTACK;
    }

    private boolean rearAngle(LivingEntity target) {
        return Unseen.isFrom(caster, target) || Facing.isExposed(caster, target, rearConeDegrees);
    }

    @Override
    protected void onTick() {
        if (!(caster instanceof Player player)) return;
        if (Bukkit.getCurrentTick() % SIGN_INTERVAL == 0) {
            LivingEntity open = openBack(player);
            if (open != signOn) hideSign();
            if (open != null && sign == null && Bukkit.getCurrentTick() >= signAt) {
                signOn = open;
                sign = FlatSign.at(look, spine(open), ShadowBaseSpell.THEME, "rear", 0.55f).onlyTo(player);
            }
        }
        if (sign == null) return;
        sign.move(spine(signOn));
    }

    /** The nearest enemy before the caster whose back they could strike now. */
    private LivingEntity openBack(Player player) {
        if (!player.getPersistentDataContainer().has(Spellbook.PERSISTENT_CASTING_KEY)) return null;
        LivingEntity nearest = null;
        double distance = Double.MAX_VALUE;
        Vector sight = player.getEyeLocation().getDirection();
        for (LivingEntity enemy : player.getLocation().getNearbyLivingEntities(SIGN_REACH)) {
            if (enemy == caster || enemy.isDead() || !Spellbook.canAttack(caster, enemy)) continue;
            Vector way = enemy.getBoundingBox().getCenter().subtract(player.getEyeLocation().toVector());
            double apart = way.lengthSquared();
            if (apart >= distance || way.dot(sight) <= 0) continue;
            if (!Unseen.isFrom(caster, enemy) && !Facing.isBehind(player.getLocation(), enemy, rearConeDegrees)) continue;
            nearest = enemy;
            distance = apart;
        }
        return nearest;
    }

    /** Between the shoulders, on the side of the caster. */
    private Location spine(LivingEntity enemy) {
        Vector out = caster.getLocation().toVector().subtract(enemy.getLocation().toVector()).setY(0);
        if (out.lengthSquared() > 0.01) out.normalize().multiply(enemy.getWidth() / 2 + 0.35);
        return enemy.getLocation().add(out).add(0, enemy.getHeight() * 0.75, 0);
    }

    private void hideSign() {
        if (sign != null) sign.remove();
        sign = null;
        signOn = null;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void amplifyRearHit(EntityDamageByEntityEvent event) {
        if (weaponHit(event) && event.getDamage() > 0 && rearAngle((LivingEntity) event.getEntity())) {
            event.setDamage(event.getDamage() * bonusDamageMultiplier);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void confirmWeaponHit(EntityDamageByEntityEvent event) {
        if (!weaponHit(event) || event.getFinalDamage() <= 0) return;
        LivingEntity target = (LivingEntity) event.getEntity();
        boolean flank = rearAngle(target);
        caster.addEnergy(normalEnergy + (flank ? bonusEnergy : 0));
        boolean marked = target.getTags().contains(ShadowMark.tag(caster));
        BossControl.apply(caster, target, marked ? 20 : flank ? 15 : 10);
        if (flank) {
            Unseen.spend(caster);
            Vector way = target.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
            Vector blow = way.lengthSquared() < 0.01 ? caster.getEyeLocation().getDirection() : way;
            SkillSound.play(target, "shadow/backstab", 0.5f, 1.35f);
            Location wound = target.getLocation().add(0, target.getHeight() * 0.65, 0);
            ShadowBaseSpell.stab(look, caster, wound, blow, 1);
            ShadowBaseSpell.needle(look, wound, blow, 1.8, 0.22f, 5);
            if (sign != null && signOn == target) {
                sign.burst();
                sign = null;
                signOn = null;
                signAt = Bukkit.getCurrentTick() + SIGN_BROKEN;
            }
            // The damage is only dealt after the event.
            Bukkit.getScheduler().runTask(Spellbook.getInstance().getImplementer(), () -> Impact.MEDIUM.land(caster, target, blow, null));
            SkillModel.scatter(look, target.getEyeLocation(), caster.getEyeLocation().getDirection(), ShadowBaseSpell.THEME,
                    "shard", 6, 1.5, 0.6, 0.4f, 8);
        }
    }

    @EventHandler
    public void resetAirJump(PlayerMoveEvent event) {
        if (event.getPlayer() == caster && caster.isOnGround()) usedAirJump = false;
    }

    @EventHandler
    public void onJump(PlayerInputEvent event) {
        if (event.getPlayer() != caster || event.getPlayer().isSneaking()
                || !event.getInput().isJump() || caster.isOnGround() || usedAirJump) return;
        // The event also fires for other keys while jump is still held.
        if (event.getPlayer().getCurrentInput().isJump()) return;
        // Outside of combat, the same key press belongs to the Wind Step mastery.
        if (!caster.getPersistentDataContainer().has(Spellbook.PERSISTENT_CASTING_KEY)) return;
        Vector boost = caster.getEyeLocation().getDirection().setY(0);
        if (boost.lengthSquared() > 0.01) boost.normalize().multiply(doubleJumpMultiplier);
        boost.setY(doubleJumpVelocity);
        Vector velocity = caster.getVelocity();
        // A fall is stopped first, so that the jump is always as high.
        velocity.setY(Math.max(0, velocity.getY()));
        caster.setVelocity(velocity.add(boost));
        usedAirJump = true;
        SkillSound.play(caster, "shadow/jump", 0.3f, 1.5f);
        SkillModel.ring(look, caster.getLocation(), new Vector(0, 1, 0), ShadowBaseSpell.THEME, 0.4f, 2.2f, 8);
    }
}
