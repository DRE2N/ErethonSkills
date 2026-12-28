package de.erethon.spellbook.traits.assassin.shadow;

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
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInputEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.util.Vector;

/** Confirmed weapon-hit rewards, real rear-angle check, and one manual air jump. */
public class ShadowBasicAttack extends SpellTrait implements Listener {

    private final SkillLook look = SkillLook.of(caster, getClass());

    private final double rearConeDegrees = data.getDouble("backAngleForBonus", 40);
    private final int normalEnergy = data.getInt("normalEnergy", 10);
    private final int bonusEnergy = data.getInt("bonusEnergy", 10);
    private final double bonusDamageMultiplier = data.getDouble("bonusDamageMultiplier", 1.2);
    private final double doubleJumpMultiplier = data.getDouble("doubleJumpMultiplier", 0.25);
    private final double doubleJumpVelocity = data.getDouble("doubleJumpVelocity", 0.6);
    private final AttributeModifier noFallDamageModifier = new AttributeModifier(
            new NamespacedKey("spellbook", "shadow_basic_attack"), 16,
            AttributeModifier.Operation.ADD_NUMBER);
    private boolean usedAirJump;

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
        Bukkit.getPluginManager().registerEvents(this, Spellbook.getInstance().getImplementer());
    }

    @Override
    protected void onRemove() {
        HandlerList.unregisterAll(this);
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
        return Facing.isExposed(caster, target, rearConeDegrees);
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
            SkillSound.play(target, "shadow/hit", 0.5f, 1.3f);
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
        SkillModel.ring(look, caster.getLocation(), new Vector(0, 1, 0), ShadowBaseSpell.THEME, 0.4f, 2.2f, 8);
    }
}
