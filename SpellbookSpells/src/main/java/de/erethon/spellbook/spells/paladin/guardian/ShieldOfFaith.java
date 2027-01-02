package de.erethon.spellbook.spells.paladin.guardian;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellbookSpell;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.paladin.OwnWeapon;
import de.erethon.spellbook.spells.vfx.DashLine;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillProp;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.traits.DisciplineTrait;
import de.erethon.spellbook.traits.paladin.guardian.Retribution;
import de.erethon.spellbook.traits.paladin.guardian.ShieldWave;
import de.erethon.spellbook.utils.SpellListeners;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.BlocksAttacks;
import io.papermc.paper.event.player.PlayerStopUsingItemEvent;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.Set;

/**
 * Raises the shield against everything from the front. A hit right after raising it is blocked perfectly: nothing gets
 * through, the attacker is off balance, shots fly back, all three studs light up and the shield is ready again. Letting
 * go charges ahead and carries everyone along, and with three lit studs it is a finisher.
 */
@Controls(Control.KNOCKBACK)
public class ShieldOfFaith extends GuardianBaseSpell implements Listener {

    private enum State {RAISED, CHARGING, DONE}

    private static final int HELD_TICKS = 10;
    private static final int CHARGE_TICKS = 5;
    private static final int SETTLE_TICKS = 4;
    private static final double WAVE_SPEED = 1.6;
    private static final double PLOUGH_WIDTH = 2.2;
    private static final double SHIELD_SIZE = 0.9;
    private static final double RETURN_RANGE = 28;
    /** Attackers farther away than this get their shot back instead. */
    private static final double MELEE = 6;

    private final int perfectTicks = data.getInt("perfectTicks", 7);
    private final int perfectDevotion = data.getInt("perfectDevotion", 15);
    private final double returnSpeed = Math.max(0.5, data.getDouble("returnSpeed", 2.5));
    private final double steadyRange = data.getDouble("steadyRange", 5);
    private final int steadyTicks = data.getInt("steadyTicks", 80);
    private final double blockDamageMultiplier = data.getDouble("blockDamageMultiplier", 0.35);
    private final double healAmount = data.getDouble("healAmount", 8.0);
    private final double healRange = data.getDouble("healRange", 12.0);
    private final double counterRange = data.getDouble("counterRange", 3.2);
    private final double charge = data.getDouble("charge", 3);
    private final double damagePerStud = data.getDouble("damagePerStud", 0.2);
    private final int maximumHoldTicks = data.getInt("maximumHoldTicks", 40);
    private final AttributeModifier slowness = new AttributeModifier(NamespacedKey.fromString("spellbook:shield_faith"),
            data.getDouble("movementSpeedReduction", -0.1), AttributeModifier.Operation.ADD_NUMBER);
    private final ShieldWave wave = DisciplineTrait.find(caster, ShieldWave.class);
    private final Retribution retribution = DisciplineTrait.find(caster, Retribution.class);

    private State state = State.DONE;
    private SkillProp shield;
    private ItemStack blockingItem;
    private boolean blockedBefore;
    private boolean rewarded;
    private boolean cleaned;
    private int shownStuds;
    /* The charge */
    private int since;
    private Vector way;
    private Location front;
    private int studs;
    private double returned;
    private boolean moving;
    private DashLine line;
    private final Set<LivingEntity> struck = new HashSet<>();
    private final Set<LivingEntity> carried = new HashSet<>();

    public ShieldOfFaith(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = maximumHoldTicks + 40;
    }

    @Override
    public boolean isActing() {
        return state == State.RAISED || state == State.CHARGING && currentTicks - since < CHARGE_TICKS;
    }

    @Override
    protected boolean onPrecast() {
        for (SpellbookSpell spell : caster.getActiveSpells()) {
            // A rejected cast stays in the list, so it must not count as a running block.
            if (spell instanceof ShieldOfFaith other && other.isActing() && !other.shouldRemove()) return false;
        }
        return super.onPrecast() && hasEnergy(caster, data);
    }

    @Override
    public boolean onCast() {
        if (caster.getEquipment() == null) return false;
        ItemStack hand = caster.getEquipment().getItemInMainHand();
        if (hand.getType().isAir() || !super.onCast()) return false;
        ItemStack own = OwnWeapon.shieldOf(caster);
        blockingItem = hand;
        blockedBefore = hand.hasData(DataComponentTypes.BLOCKS_ATTACKS);
        hand.setData(DataComponentTypes.BLOCKS_ATTACKS, BlocksAttacks.blocksAttacks().build());
        if (caster instanceof Player player) player.getInventory().setItemInMainHand(hand);
        SpellListeners.register(this);

        state = State.RAISED;
        if (retribution != null) retribution.raise();
        slow(true);
        shield = model("shield_of_faith", place(), SHIELD_SIZE);
        shield.wield("shield", own, 1.35);
        shield.turn(ahead());
        for (int i = 1; i <= ShieldStuds.MOST; i++) shield.hide("stud_" + i);
        showStuds();
        SkillSound.play(caster, "guardian/raise", 0.8f, 1f);
        return true;
    }

    private void slow(boolean on) {
        var speed = caster.getAttribute(Attribute.MOVEMENT_SPEED);
        if (speed == null) return;
        speed.removeModifier(slowness);
        if (on) speed.addTransientModifier(slowness);
    }

    /** Low enough that the caster can look over the shield. */
    private Location place() {
        return caster.getLocation().add(ahead().multiply(1.15));
    }

    private Location middleOfShield() {
        return place().add(0, 0.9, 0);
    }

    private void showStuds() {
        int lit = state == State.CHARGING ? studs : ShieldStuds.count(caster);
        while (shownStuds < lit) shield.show("stud_" + ++shownStuds);
    }

    private boolean isPerfect() {
        return caster instanceof Player && state != State.DONE && currentTicks <= perfectTicks;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (state == State.DONE) return;
        if (!caster.isValid() || caster.isDead()) {
            endSpell();
            return;
        }
        if (isPerfect()) catchShots();
        if (state == State.CHARGING) {
            charge(currentTicks - since);
            return;
        }
        shield.move(place());
        shield.turn(ahead());
        showStuds();
        // The event for letting go does not come for every client.
        boolean lowered = caster instanceof Player player && currentTicks > 5 && !player.isHandRaised();
        if (lowered || currentTicks >= maximumHoldTicks) bash();
    }

    /* Block */

    @Override
    public double onDamage(LivingEntity attacker, double damage, PDamageType type) {
        // A shield does not stop what already burns or bleeds.
        if (CombatSourceContext.isOverTime() || !isActing() && !isPerfect() || !isInFront(attacker)) return super.onDamage(attacker, damage, type);
        if (isPerfect()) {
            if (retribution != null) retribution.block(damage);
            perfect(attacker);
            return 0;
        }
        if (retribution != null) retribution.block(damage * (1 - blockDamageMultiplier));
        Location at = middleOfShield();
        shield.play("block", 6, "idle");
        SkillModel.ring(look, at, ahead(), THEME, 0.4f, 1.6f, 6);
        SkillModel.scatter(look, at, ahead(), THEME, "shard", 3, 1.3, 0.9, 0.35f, 7);
        SkillSound.play(caster, "guardian/block", 1f, 1f);
        ShieldStuds.light(caster, 1);
        BastionOfResolve.charge(caster, damage * (1 - blockDamageMultiplier));
        return super.onDamage(attacker, damage * blockDamageMultiplier, type);
    }

    private boolean isInFront(LivingEntity attacker) {
        if (attacker == null || attacker.getWorld() != caster.getWorld()) return false;
        Vector toward = attacker.getLocation().subtract(caster.getLocation()).toVector().setY(0);
        return toward.lengthSquared() < 0.01 || toward.angle(ahead()) <= Math.PI / 2;
    }

    private void perfect(LivingEntity attacker) {
        boolean close = attacker.getLocation().distance(caster.getLocation()) <= MELEE;
        reward();
        if (!close) {
            sendBack(middle(attacker));
            return;
        }
        openings().throwOff(caster, attacker);
        Vector back = attacker.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
        if (BossControl.apply(caster, attacker, 45)) return;
        // Creatures freeze in the middle of their blow. Players are only thrown back a step.
        if (attacker instanceof Player) {
            if (back.lengthSquared() > 0.01) Spellbook.push(caster, attacker, back.normalize().multiply(0.55).setY(0.15));
        } else {
            Spellbook.getInstance().getHitStop().hold(attacker, HELD_TICKS);
        }
        SkillModel.scatter(look, middle(attacker), back, THEME, "shard", 4, 1.4, 0.8, 0.4f, 9);
    }

    private void reward() {
        Location at = middleOfShield();
        Vector facing = ahead();
        shield.play("perfect", 10, "idle");
        SkillModel.ring(look, at, facing, THEME, 0.5f, 3.4f, 9);
        SkillModel.scatter(look, at, facing, THEME, "star", 5, 2, 1, 0.45f, 10);
        SkillSound.play(caster, "guardian/perfect", 1.2f, 1f);
        SkillSound.playTo(caster, "impact/strong", 0.8f, 1.2f);
        ShieldStuds.light(caster, ShieldStuds.MOST);
        if (!rewarded) { // Once, however many strike together
            caster.addEnergy(perfectDevotion);
            steady();
        }
        rewarded = true;
        caster.getUsedSpells().remove(data);
        BastionOfResolve.charge(caster, byHealth(perfectDevotion));
    }

    /** Whoever stands close to a perfect block stands firm as well. */
    private void steady() {
        for (LivingEntity ally : caster.getLocation().getNearbyLivingEntities(steadyRange, 3, steadyRange, this::isAlly)) {
            give(ally, "Stability", steadyTicks, 1);
            if (ally != caster) SkillModel.ring(look.shared(), ally.getLocation().add(0, 0.2, 0), new Vector(0, 1, 0), THEME, 1.8f, 0.8f, 7);
        }
    }

    /** A shot that came from afar goes where the caster looks. */
    private void sendBack(Location from) {
        Location at = middleOfShield();
        LivingEntity enemy = aimed(RETURN_RANGE, 12);
        Vector way = (enemy == null ? caster.getEyeLocation().getDirection() : middle(enemy).subtract(at).toVector()).normalize();
        SkillModel.flash(look, from, at.toVector(), THEME, "beam_glow", 0.4f, 5);
        // It outlives the skill, which may end with the same press.
        ItemDisplay bolt = SkillModel.spawn(look, at, THEME, "bolt", new Vector3f(1.2f), SkillVfx.projectileRotation(way));
        new BukkitRunnable() {
            private double flown;

            @Override
            public void run() {
                if (!bolt.isValid() || !caster.isValid() || caster.getWorld() != at.getWorld() || flown >= RETURN_RANGE) {
                    bolt.remove();
                    cancel();
                    return;
                }
                Location before = at.clone();
                RayTraceResult hit = at.getWorld().rayTrace(at, way, returnSpeed, FluidCollisionMode.NEVER, true, 0.5,
                        one -> one instanceof LivingEntity living && Spellbook.canAttack(caster, living));
                flown += returnSpeed;
                at.add(way.clone().multiply(returnSpeed));
                Vector end = hit == null ? at.toVector() : hit.getHitPosition();
                SkillModel.flash(look, before, end, THEME, "beam_glow", 0.6f, 5);
                SkillVfx.move(bolt, end.toLocation(at.getWorld()));
                if (hit == null) return;
                bolt.remove();
                cancel();
                if (!(hit.getHitEntity() instanceof LivingEntity struck) || !bash(struck, 1)) return;
                impact(struck, way, Impact.MEDIUM);
                openings().throwOff(caster, struck);
            }
        }.runTaskTimer(Spellbook.getInstance().getImplementer(), 1, 1);
    }

    private void catchShots() {
        Location at = middleOfShield();
        for (Projectile shot : at.getNearbyEntitiesByType(Projectile.class, 2.6)) {
            if (!(shot.getShooter() instanceof LivingEntity shooter) || shot.isOnGround() || !Spellbook.canAttack(caster, shooter)) continue;
            Vector speed = shot.getVelocity();
            if (speed.dot(ahead()) >= 0) continue;
            shot.setShooter(caster);
            shot.setVelocity(caster.getEyeLocation().getDirection().multiply(Math.max(1.5, speed.length() * 1.2)));
            SkillModel.flash(look, at, at.toVector().add(caster.getEyeLocation().getDirection().multiply(5)), THEME, "beam_glow", 0.5f, 7);
            reward();
        }
    }

    /* Bash */

    private boolean bash(LivingEntity enemy, double factor) {
        return hit(enemy, factor, Attribute.ADVANTAGE_PHYSICAL, PDamageType.PHYSICAL, "bash");
    }

    private void bash() {
        if (state != State.RAISED) return;
        state = State.CHARGING;
        since = currentTicks;
        keepAliveTicks = currentTicks + 40;
        way = ahead();
        studs = ShieldStuds.spend(caster);
        returned = retribution == null ? 0 : retribution.release();
        moving = wave == null && !caster.isSneaking() && !caster.isInsideVehicle();
        front = caster.getLocation();
        lower();
        caster.swingMainHand();
        if (moving) {
            line = new DashLine(look, caster.getWorld(), middle(caster).toVector(), way, THEME, 1.1f);
            trackVfx(line.display());
        }
        if (wave != null) {
            // The shield becomes a plough that runs on alone.
            shield.remove();
            shield = model("shield_plough", front, wave.halfWidth() * 2 / PLOUGH_WIDTH);
            for (int i = 1; i <= ShieldStuds.MOST; i++) shield.hide("stud_" + i);
            shownStuds = 0;
            showStuds();
        } else {
            shield.play("bash", 8, "idle");
        }
        shield.turn(way);
        SkillSound.play(caster, "guardian/bash", 1f, 0.9f + 0.08f * studs);
        if (studs == ShieldStuds.MOST) SkillSound.play(caster, "guardian/turn", 0.8f, 0.8f);
        if (wave != null) wave.release(front, way, reachOfWave());
        charge(0);
    }

    private double reachOfWave() {
        return wave.range() * (0.55 + 0.15 * studs);
    }

    private int ticks() {
        return wave == null ? CHARGE_TICKS : (int) Math.ceil(reachOfWave() / WAVE_SPEED);
    }

    private void charge(int age) {
        int length = ticks();
        // Blocks during the charge still count for it.
        if (ShieldStuds.count(caster) > 0) studs = Math.max(studs, ShieldStuds.spend(caster));
        showStuds();
        if (age >= length + SETTLE_TICKS) {
            endSpell();
            return;
        }
        if (age >= length) {
            if (age == length) settle();
            return;
        }
        double speed = wave == null ? charge / CHARGE_TICKS : WAVE_SPEED;
        if (wave != null) {
            front.add(way.clone().multiply(WAVE_SPEED));
        } else {
            front = caster.getLocation();
            if (line != null) line.draw(middle(caster).toVector());
            if (moving) rush(speed);
        }
        shield.move(wave == null ? place() : front);
        double reach = wave != null ? wave.halfWidth() + 0.6 : age == 0 ? counterRange : 2.3;
        for (LivingEntity enemy : enemies(front, reach, 2.2)) {
            Vector toward = enemy.getLocation().toVector().subtract(front.toVector()).setY(0);
            boolean ahead = wave != null || toward.lengthSquared() < 0.4 || toward.normalize().dot(way) >= 0.35;
            if (!ahead || wave != null && struck.size() >= wave.targets() || !struck.add(enemy)) continue;
            strike(enemy);
        }
        carry(speed);
    }

    private void rush(double speed) {
        boolean edge = caster.isOnGround() && !hasGround(caster.getLocation().add(way.clone().multiply(speed + 0.4)));
        Vector present = caster.getVelocity();
        caster.setVelocity(edge ? new Vector(0, present.getY(), 0) : way.clone().multiply(speed).setY(Math.min(0.05, present.getY())));
        if (edge) moving = false;
    }

    private void strike(LivingEntity enemy) {
        boolean all = studs == ShieldStuds.MOST;
        if (!bash(enemy, (1 + damagePerStud * studs) * (all ? finisher(enemy) : 1))) return;
        if (returned > 0) explode(enemy);
        impact(enemy, way, all ? Impact.HUGE : Impact.HEAVY);
        Location at = middle(enemy);
        SkillModel.ring(look, at, way, THEME, 0.3f, all ? 2.4f : 1.5f, 7);
        SkillModel.scatter(look, at, way, THEME, "shard", 2 + studs, 1.5, 0.6, 0.4f, 8);
        SkillSound.play(enemy, "guardian/block", 0.8f, 0.8f);
        if (!BossControl.apply(caster, enemy, 30 + 8 * studs)) carried.add(enemy);
    }

    /** What the shield kept breaks out at the first enemy it meets and hits everyone around. */
    private void explode(LivingEntity first) {
        double damage = returned;
        returned = 0;
        for (LivingEntity enemy : enemies(first.getLocation(), retribution.radius(), 2.5)) {
            CombatSourceContext.runSpell(this, () -> enemy.damage(enemy instanceof Player ? damage * 0.6 : damage, caster, PDamageType.PHYSICAL));
        }
        retribution.breakOut(first.getLocation());
    }

    private void carry(double speed) {
        carried.removeIf(enemy -> {
            if (!enemy.isValid() || enemy.isDead() || enemy.getWorld() != caster.getWorld()) return true;
            if (isAtWall(enemy)) {
                openings().throwOff(caster, enemy);
                SkillSound.play(enemy, "guardian/collapse", 0.7f, 1.3f);
                return true;
            }
            return !Spellbook.push(caster, enemy, way.clone().multiply(Math.min(0.85, speed * 1.1)).setY(0.06));
        });
    }

    private boolean isAtWall(LivingEntity enemy) {
        return !enemy.getLocation().add(0, 0.9, 0).add(way.clone().multiply(enemy.getWidth() / 2 + 0.45)).getBlock().isPassable();
    }

    private void settle() {
        if (line != null) line.fade(SETTLE_TICKS);
        boolean all = studs == ShieldStuds.MOST;
        for (LivingEntity enemy : carried) {
            if (enemy.isValid()) Spellbook.push(caster, enemy, way.clone().multiply(all ? 0.95 : 0.5).setY(all ? 0.3 : 0.15));
        }
        if (moving) caster.setVelocity(caster.getVelocity().multiply(0.3));
        if (all && retribution == null) healAround();
        if (!struck.isEmpty()) triggerTraits(struck);
        shield.end();
    }

    private void healAround() {
        double power = Math.clamp(caster.getAttribute(Attribute.STAT_HEALINGPOWER).getValue(), 0, 100);
        double amount = Math.min(caster.getMaxHealth() * 0.2, byHealth(healAmount + power * 0.12));
        int count = 0;
        SkillModel.ring(look.shared(), caster.getLocation().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, 1, (float) healRange * 2, 10);
        for (LivingEntity ally : caster.getLocation().getNearbyLivingEntities(healRange, healRange, healRange, this::isAlly)) {
            CombatSourceContext.heal(this, ally, HealingContext.isPlayerCombat(caster, ally) ? amount * 0.65 : amount);
            showHeal(ally);
            if (ally != caster) tell("guardian/heal", ++count);
        }
    }

    /* End */

    @EventHandler
    private void onStopUse(PlayerStopUsingItemEvent event) {
        if (event.getPlayer() == caster) bash();
    }

    @EventHandler
    private void onItemHeld(PlayerItemHeldEvent event) {
        if (event.getPlayer() != caster) return;
        drop();
        lower(); // Right now, while the weapon is still in the hand
    }

    @EventHandler
    private void onSwapHands(PlayerSwapHandItemsEvent event) {
        if (event.getPlayer() == caster && state == State.RAISED) event.setCancelled(true);
    }

    @EventHandler
    private void onQuit(PlayerQuitEvent event) {
        if (event.getPlayer() != caster) return;
        drop();
        lower(); // Nothing of this may be saved with the player
    }

    private void drop() {
        if (state != State.RAISED) return;
        state = State.DONE;
        endSpell();
    }

    /** The hand is free again, and the weapon no longer blocks by itself. */
    private void lower() {
        slow(false);
        if (blockingItem == null) return;
        if (!blockedBefore) {
            blockingItem.unsetData(DataComponentTypes.BLOCKS_ATTACKS);
            if (caster instanceof Player player) {
                ItemStack held = player.getInventory().getItemInMainHand();
                if (held.getType() == blockingItem.getType() && held.hasData(DataComponentTypes.BLOCKS_ATTACKS)) {
                    held.unsetData(DataComponentTypes.BLOCKS_ATTACKS);
                    player.getInventory().setItemInMainHand(held);
                }
            }
        }
        blockingItem = null;
    }

    @Override
    protected void cleanup() {
        if (cleaned) return;
        cleaned = true;
        state = State.DONE;
        lower();
        SpellListeners.unregister(this);
        super.cleanup();
    }
}
