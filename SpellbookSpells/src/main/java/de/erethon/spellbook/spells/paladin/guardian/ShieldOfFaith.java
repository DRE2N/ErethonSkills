package de.erethon.spellbook.spells.paladin.guardian;

import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellbookSpell;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.traits.DisciplineTrait;
import de.erethon.spellbook.traits.paladin.guardian.Retribution;
import de.erethon.spellbook.traits.paladin.guardian.ShieldWave;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.BlocksAttacks;
import io.papermc.paper.event.player.PlayerStopUsingItemEvent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;
import org.joml.Vector3f;

/** Raises the shield against everything from the front. Letting go strikes back, much harder right after a blocked hit. */
@Controls(Control.KNOCKBACK)
public class ShieldOfFaith extends GuardianBaseSpell implements Listener {

    private static final int PERFECT_TICKS = 12;

    private final double blockDamageMultiplier = data.getDouble("blockDamageMultiplier", 0.3);
    private final double movementSpeedReduction = data.getDouble("movementSpeedReduction", -0.1);
    private final double healAmount = data.getDouble("healAmount", 8.0);
    private final double healRange = data.getDouble("healRange", 12.0);
    private final double counterRange = data.getDouble("counterRange", 3.2);
    private final double counterDamage = data.getDouble("counterDamage", 12);
    private final int maximumHoldTicks = data.getInt("maximumHoldTicks", 40);
    private final AttributeModifier movementSpeedModifier = new AttributeModifier(
            NamespacedKey.fromString("spellbook:shield_faith"),
            movementSpeedReduction,
            AttributeModifier.Operation.ADD_NUMBER
    );

    private boolean currentlyBlocking = false;
    private int blockingStartedTick;
    private ItemDisplay shield;
    private float flare;
    private int lastBlockedTick = -100;
    private ItemStack blockingItem;
    private boolean blockingItemHadBlocksAttacks;
    private boolean ended;

    public ShieldOfFaith(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = -1;
        tickInterval = 0;
    }

    @Override
    public boolean isActing() {
        return currentlyBlocking;
    }

    @Override
    protected boolean onPrecast() {
        for (SpellbookSpell spell : caster.getActiveSpells()) {
            // A rejected cast stays in the list, so it must not count as a running block.
            if (spell instanceof ShieldOfFaith shield && !shield.ended && !shield.shouldRemove()) {
                return false;
            }
        }
        return super.onPrecast() && hasEnergy(caster, data);
    }

    @Override
    public boolean onCast() {
        if (caster.getEquipment() == null) {
            return false;
        }
        ItemStack mainHand = caster.getEquipment().getItemInMainHand();
        if (mainHand.getType().isAir()) {
            return false;
        }

        if (!super.onCast()) return false;
        blockingItem = mainHand;
        blockingItemHadBlocksAttacks = mainHand.hasData(DataComponentTypes.BLOCKS_ATTACKS);
        BlocksAttacks blocksAttacks = BlocksAttacks.blocksAttacks().build();
        mainHand.setData(DataComponentTypes.BLOCKS_ATTACKS, blocksAttacks);
        if (caster instanceof Player player) {
            player.getInventory().setItemInMainHand(mainHand);
        }

        Bukkit.getPluginManager().registerEvents(this, Spellbook.getInstance().getImplementer());
        startBlocking();
        Bukkit.getScheduler().runTaskLater(Spellbook.getInstance().getImplementer(), () -> {
            if (!ended) endNow(true);
        }, maximumHoldTicks + 1L);
        return true;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (currentlyBlocking) {
            showShield();
            if (Bukkit.getCurrentTick() - blockingStartedTick >= maximumHoldTicks) {
                releaseCounter();
                stopBlocking();
                endSpell();
                return;
            }
            if (caster instanceof Player player && Bukkit.getCurrentTick() - blockingStartedTick > 5
                    && (!player.isOnline() || player.isDead() || !player.isHandRaised())) {
                if (player.isOnline() && !player.isDead()) releaseCounter();
                stopBlocking();
                endSpell();
                return;
            }
        }
    }

    @Override
    public double onDamage(LivingEntity attacker, double damage, PDamageType type) {
        if (currentlyBlocking && isFrontFacing(attacker)) {
            Retribution retribution = DisciplineTrait.find(caster, Retribution.class);
            if (retribution != null) retribution.block(damage * (1 - blockDamageMultiplier));
            damage *= blockDamageMultiplier;

            Location front = front();
            SkillModel.ring(front, facing(), THEME, 0.4f, 2.6f, 7);
            SkillModel.scatter(front, facing(), THEME, "shard", 7, 1.6, 0.9, 0.45f, 9);
            SkillSound.play(caster, "guardian/block", 1f, 1f);
            flare = 1;
            lastBlockedTick = Bukkit.getCurrentTick();
        }
        return super.onDamage(attacker, damage, type);
    }

    private Vector facing() {
        Vector facing = caster.getLocation().getDirection().setY(0);
        return facing.lengthSquared() < 1.0E-4 ? new Vector(0, 0, 1) : facing.normalize();
    }

    /** Low enough that the caster can look over the shield. */
    private Location front() {
        return caster.getEyeLocation().add(facing().multiply(1.15)).add(0, -0.8, 0);
    }

    private void showShield() {
        if (shield == null) {
            shield = trackVfx(SkillModel.spawn(front(), THEME, "shield", new Vector3f(0.2f), SkillVfx.projectileRotation(facing())));
            return;
        }
        // A blocked hit makes it flare up for as long as a perfect counter is possible.
        flare = Math.max(0, flare - 1f / PERFECT_TICKS);
        SkillVfx.move(shield, front());
        SkillModel.pose(shield, new Vector3f(), new Vector3f(1.5f + 0.5f * flare), SkillVfx.projectileRotation(facing()), 1);
    }

    private boolean isFrontFacing(LivingEntity attacker) {
        if (attacker == null) return false;

        double angle = Math.abs(caster.getLocation().getDirection().angle(
            attacker.getLocation().subtract(caster.getLocation()).toVector()));
        return angle <= Math.PI / 2;
    }

    private void healNearbyAllies() {
        double healingPower = Math.min(100, Math.max(0,
                caster.getAttribute(Attribute.STAT_HEALINGPOWER).getValue()));
        double amount = Math.min(caster.getMaxHealth() * 0.2, healAmount + healingPower * 0.12);
        healOne(caster, amount);
        for (Entity entity : caster.getWorld().getNearbyEntities(caster.getLocation(), healRange, healRange, healRange)) {
            if (entity instanceof LivingEntity target && entity != caster && isAlly(target)) {
                healOne(target, amount);
            }
        }

    }

    @EventHandler
    private void onStopUse(PlayerStopUsingItemEvent event) {
        if (event.getPlayer() != caster || !currentlyBlocking) {
            return;
        }
        endNow(true);
    }

    private void healOne(LivingEntity target, double amount) {
        double adjusted = HealingContext.isPlayerCombat(caster, target) ? amount * 0.65 : amount;
        CombatSourceContext.heal(this, target, adjusted);
        showHeal(target);
    }

    private void releaseCounter() {
        if (!currentlyBlocking) return;
        boolean perfect = Bukkit.getCurrentTick() - lastBlockedTick <= PERFECT_TICKS;
        ShieldWave wave = DisciplineTrait.find(caster, ShieldWave.class);
        Retribution retribution = DisciplineTrait.find(caster, Retribution.class);
        double returned = retribution == null ? 0 : retribution.release();
        if (wave == null || perfect) {
            Vector facing = caster.getLocation().getDirection().setY(0).normalize();
            double reach = wave == null ? counterRange : wave.range();
            int most = wave == null ? 3 : wave.targets();
            if (wave != null) wave.release(caster.getLocation(), facing);
            int hits = 0;
            for (Entity entity : caster.getWorld().getNearbyEntities(caster.getLocation(), reach,
                    counterRange, reach)) {
                if (!(entity instanceof LivingEntity target) || !Spellbook.canAttack(caster, target)) continue;
                Vector toward = target.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
                if (!isInCounter(toward, facing, wave) || !caster.hasLineOfSight(target)) continue;
                double physicalAdvantage = Math.min(100, Math.max(0,
                        caster.getAttribute(Attribute.ADVANTAGE_PHYSICAL).getValue()));
                double damage = (counterDamage + physicalAdvantage * 0.2) * (perfect ? 1.6 : 1.0)
                        + (target instanceof Player ? returned * 0.6 : returned);
                CombatSourceContext.runSpell(this, () -> target.damage(damage, caster, PDamageType.PHYSICAL));
                boolean boss = BossControl.apply(caster, target, perfect ? 55 : 30);
                if (perfect && !boss) target.setVelocity(facing.clone().multiply(0.7).setY(0.25));
                Location at = middle(target);
                SkillModel.ring(at, facing, THEME, 0.3f, perfect ? 2.6f : 1.5f, 8);
                SkillModel.scatter(at, facing, THEME, "shard", perfect ? 10 : 5, 1.8, 0.6, 0.5f, 9);
                hits++;
                if (hits >= most) break;
            }
        }
        if (perfect && retribution == null) healNearbyAllies();
        caster.swingMainHand();
        Vector way = facing();
        SkillModel.thrust(front().add(way.clone().multiply(0.8)), way, THEME, "shield", perfect ? 2.6f : 1.6f, 7);
        if (perfect) SkillModel.ring(front(), way, THEME, 0.6f, 5f, 10);
        SkillSound.play(caster, perfect ? "guardian/perfect" : "guardian/bash", 1f, 1f);
    }

    private boolean isInCounter(Vector toward, Vector facing, ShieldWave wave) {
        if (wave != null) {
            double forward = toward.dot(facing);
            double side = toward.clone().subtract(facing.clone().multiply(forward)).length();
            return forward > 0 && forward <= wave.range() && side <= wave.halfWidth() + 0.3;
        }
        return toward.lengthSquared() <= counterRange * counterRange && facing.dot(toward.clone().normalize()) >= 0.45;
    }

    @EventHandler
    private void onItemHeld(PlayerItemHeldEvent event) {
        if (event.getPlayer() == caster) {
            stopBlocking();
            endSpell();
        }
    }

    @EventHandler
    private void onSwapHands(PlayerSwapHandItemsEvent event) {
        if (event.getPlayer() == caster) {
            stopBlocking();
            endSpell();
        }
    }

    @EventHandler
    private void onQuit(PlayerQuitEvent event) {
        if (event.getPlayer() == caster) {
            stopBlocking();
            endSpell();
        }
    }

    private void startBlocking() {
        if (currentlyBlocking) {
            return;
        }
        currentlyBlocking = true;
        blockingStartedTick = Bukkit.getCurrentTick();
        Retribution retribution = DisciplineTrait.find(caster, Retribution.class);
        if (retribution != null) retribution.raise();
        lastBlockedTick = -100;
        caster.getAttribute(Attribute.MOVEMENT_SPEED).removeModifier(movementSpeedModifier);
        caster.getAttribute(Attribute.MOVEMENT_SPEED).addTransientModifier(movementSpeedModifier);

        SkillSound.play(caster, "guardian/raise", 0.8f, 1f);
    }

    private void stopBlocking() {
        currentlyBlocking = false;
        if (shield != null) shield.remove();
        caster.getAttribute(Attribute.MOVEMENT_SPEED).removeModifier(movementSpeedModifier);

    }

    private void endNow(boolean counter) {
        if (ended) return;
        if (counter && currentlyBlocking) releaseCounter();
        cleanup();
        endSpell();
    }

    @Override
    protected void cleanup() {
        if (ended) return;
        ended = true;
        if (currentlyBlocking) {
            stopBlocking();
        } else {
            caster.getAttribute(Attribute.MOVEMENT_SPEED).removeModifier(movementSpeedModifier);
        }
        if (blockingItem != null && !blockingItemHadBlocksAttacks) {
            blockingItem.unsetData(DataComponentTypes.BLOCKS_ATTACKS);
            if (caster instanceof Player player) {
                ItemStack held = player.getInventory().getItemInMainHand();
                if (held.getType() == blockingItem.getType()
                        && held.hasData(DataComponentTypes.BLOCKS_ATTACKS)) {
                    held.unsetData(DataComponentTypes.BLOCKS_ATTACKS);
                    player.getInventory().setItemInMainHand(held);
                }
            }
        }
        HandlerList.unregisterAll(this);
        super.cleanup();
    }
}
