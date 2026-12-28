package de.erethon.spellbook.traits.warrior.vanguard;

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
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.util.Vector;

import java.util.UUID;

/** Normal modern charge timing: a full axe hit earns impact, Momentum, and boss stagger. The shield in the other hand blocks the front. */
public class VanguardBasicAttack extends SpellTrait implements Listener {

    private final SkillLook look = SkillLook.of(caster, getClass());

    private final int momentumPerAttack = data.getInt("momentumPerAttack", 10);
    private final int momentumForChargedAttack = data.getInt("momentumForChargedAttack", 20);
    private final double perfectHitDamageMultiplier = data.getDouble("perfectHitDamageMultiplier", 1.2);
    private final double shieldDamageMultiplier = data.getDouble("shieldDamageMultiplier", 0.4);
    private final int shieldDownTicks = data.getInt("shieldDownTicks", 100);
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
        Bukkit.getPluginManager().registerEvents(this, Spellbook.getInstance().getImplementer());
    }

    @Override
    protected void onRemove() {
        HandlerList.unregisterAll(this);
        super.onRemove();
    }

    /** Tells only the player that the next hit is a full one, the vanilla indicator is easy to miss in a fight. */
    @Override
    protected void onTick() {
        if (!(caster instanceof Player player)) return;
        boolean ready = player.getAttackCooldown() >= 0.99f;
        if (ready && !wasReady && caster.getPersistentDataContainer().has(Spellbook.PERSISTENT_CASTING_KEY)) {
            player.playSound(player, Sound.ITEM_ARMOR_EQUIP_CHAIN, SoundCategory.PLAYERS, 0.7f, 1.7f);
        }
        wasReady = ready;
    }

    /** Papyrus replaces the vanilla damage code, so a raised shield has no effect of its own. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void blockWithShield(EntityDamageByEntityEvent event) {
        if (event.getEntity() != caster || !(caster instanceof Player player) || !player.isBlocking()
                || player.getActiveItem().getType() != Material.SHIELD) return;
        CombatSource source = event.getCombatSource();
        // Bleeding and the like are already past the shield.
        if (source != null && source.type() == CombatSource.Type.EFFECT) return;
        Location from = event.getDamager().getLocation();
        if (Facing.isBehind(from, player, 90)) return;
        event.setDamage(event.getDamage() * shieldDamageMultiplier);

        Vector way = player.getLocation().getDirection().setY(0);
        way = way.lengthSquared() < 1.0E-4 ? new Vector(0, 0, 1) : way.normalize();
        Location edge = player.getEyeLocation().add(way.clone().multiply(0.9)).add(0, -0.5, 0);
        boolean down = source != null && source.type() == CombatSource.Type.BASIC_ATTACK
                && event.getDamager() instanceof LivingEntity attacker && knocksShieldsDown(attacker);
        SkillModel.scatter(look, edge, way, VanguardBaseSpell.THEME, "shard", down ? 9 : 4, 1.3, 0.8, 0.35f, 8);
        SkillSound.play(player, down ? "vanguard/shatter" : "vanguard/block", 1f, 1f);
        if (down) VanguardBaseSpell.lowerGuard(player, shieldDownTicks);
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
        } else if (charge >= 0.9f) {
            caster.addEnergy(momentumPerAttack);
        }
    }
}
