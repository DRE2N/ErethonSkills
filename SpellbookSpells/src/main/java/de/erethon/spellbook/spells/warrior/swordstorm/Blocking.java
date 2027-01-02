package de.erethon.spellbook.spells.warrior.swordstorm;

import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import org.joml.Vector3f;
import org.joml.Quaternionf;
import org.bukkit.entity.ItemDisplay;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellbookSpell;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.traits.DisciplineTrait;
import de.erethon.spellbook.traits.warrior.swordstorm.PlantedBlade;
import de.erethon.spellbook.traits.warrior.swordstorm.SwordstormBasicAttack;
import de.erethon.spellbook.utils.SpellListeners;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.BlocksAttacks;
import io.papermc.paper.datacomponent.item.blocksattacks.DamageReduction;
import io.papermc.paper.event.player.PlayerStopUsingItemEvent;
import java.util.Map;
import java.util.WeakHashMap;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import java.util.List;

/**
 * Right click holds the sword in front and takes part of the damage. A block right before the hit takes nearly all of it,
 * throws the attacker off balance and makes the next hits storm cuts.
 */
public class Blocking extends SwordstormBaseSpell implements Listener {

    private Vector horizontalDirection() {
        Vector direction = caster.getLocation().getDirection().setY(0);
        return direction.lengthSquared() < 0.000001 ? new Vector(0, 0, 1) : direction.normalize();
    }

    private static final int RAISE_GRACE_TICKS = 5;
    /** Whoever taps the key again and again never gets a perfect block. */
    private static final int REST_TICKS = 10;
    private static final double MELEE_REACH = 6;
    private static final int FAN_TICKS = 8;
    private static final float FAN_SIZE = 1.7f;
    private static final Map<LivingEntity, Integer> LOWERED_AT = new WeakHashMap<>();
    /** Until when somebody whose guard was broken cannot raise it. */
    private static final Map<LivingEntity, Integer> BROKEN_UNTIL = new WeakHashMap<>();

    private final double blockDamageMultiplier = data.getDouble("blockDamageMultiplier", 0.5);
    private final int perfectTicks = data.getInt("perfectTicks", 5);
    private final double perfectMultiplier = data.getDouble("perfectMultiplier", 0.15);
    private final int perfectHits = data.getInt("perfectHits", 3);
    private final double movementSpeedReduction = data.getDouble("movementSpeedReduction", -0.05);

    /** The client needs this component on the sword before its first right-click. */
    public static BlocksAttacks nativeSwordBlock() {
        return BlocksAttacks.blocksAttacks()
                .damageReductions(List.of(DamageReduction.damageReduction()
                        .horizontalBlockingAngle(65.0f)
                        .factor(0.5f)
                        .build()))
                .build();
    }

    private final AttributeModifier movementSpeedModifier = new AttributeModifier(NamespacedKey.fromString("spellbook:blocking"), movementSpeedReduction, AttributeModifier.Operation.ADD_NUMBER);
    private boolean currentlyBlocking = false;
    private Vector blockDirection = new Vector(0, 0, 1);
    private ItemStack blockingItem;
    private boolean blockingItemHadBlocksAttacks;
    private int blockingSlot = -1;
    private int blockingSince;
    private boolean rested;
    private boolean ended;

    public Blocking(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        tickInterval = 0;
        keepAliveTicks = -1; // Keep the spell alive until manually stopped
    }

    private static Blocking of(LivingEntity caster) {
        for (SpellbookSpell spell : caster.getActiveSpells()) {
            if (spell instanceof Blocking blocking && blocking.currentlyBlocking && !blocking.ended) return blocking;
        }
        return null;
    }

    public static boolean isRaised(LivingEntity caster) {
        return of(caster) != null;
    }

    /** Knocks the sword down at once, so that the blow that did it is not blocked any more. It stays down for some ticks. */
    public static void breakGuard(LivingEntity caster, int ticks) {
        Blocking blocking = of(caster);
        if (blocking == null) return;
        BROKEN_UNTIL.put(caster, Bukkit.getCurrentTick() + ticks);
        if (caster instanceof Player player && blocking.blockingItem != null) player.setCooldown(blocking.blockingItem, ticks);
        // Without the wave of Planted Blade, as nobody let go.
        blocking.cleanup();
        blocking.endSpell();
    }

    @Override
    public boolean isActing() {
        return currentlyBlocking;
    }

    @Override
    protected boolean onPrecast() {
        if (Bukkit.getCurrentTick() < BROKEN_UNTIL.getOrDefault(caster, 0)) return false;
        // Prevent double casts. A rejected cast stays in the list, so it must not count as a running block.
        for (SpellbookSpell spell : caster.getActiveSpells()) {
            if (spell instanceof Blocking blocking && !blocking.ended && !blocking.shouldRemove()) {
                return false;
            }
        }
        return super.onPrecast();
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
        if (caster instanceof Player player) {
            blockingSlot = player.getInventory().getHeldItemSlot();
        }
        blockingItemHadBlocksAttacks = mainHand.hasData(DataComponentTypes.BLOCKS_ATTACKS);
        // Papyrus custom damage uses onDamage below; vanilla damage uses this item component.
        // Both paths must produce the same directional, partial sword block.
        BlocksAttacks blocksAttacks = nativeSwordBlock();
        mainHand.setData(DataComponentTypes.BLOCKS_ATTACKS, blocksAttacks);
        if (caster instanceof Player player) {
            player.getInventory().setItemInMainHand(mainHand);
        }
        SpellListeners.register(this);
        startBlocking();
        return true;
    }

    @Override
    public double onDamage(LivingEntity attacker, double damage, PDamageType type) {
        // Bleeding and the like are already past the sword.
        if (currentlyBlocking && attacker != null && !CombatSourceContext.isOverTime()) {
            Vector incoming = attacker.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
            if (incoming.lengthSquared() < 0.001 ||
                    blockDirection.dot(incoming.normalize()) < 0.45) return super.onDamage(attacker, damage, type);
            PlantedBlade planted = DisciplineTrait.find(caster, PlantedBlade.class);
            int held = Bukkit.getCurrentTick() - blockingSince;
            boolean perfect = rested && held <= (planted == null ? perfectTicks : planted.window());
            if (perfect) {
                damage *= perfectMultiplier;
                parry(attacker);
            } else {
                damage *= planted == null ? blockDamageMultiplier : planted.lateFactor();
            }
            if (planted != null) planted.store(perfect ? 2 : 1);
            if (perfect) return super.onDamage(attacker, damage, type);
            Location edge = caster.getEyeLocation().add(blockDirection.clone().multiply(0.9)).add(0, -0.4, 0);
            SkillModel.ring(look, edge, blockDirection, THEME, 0.2f, 1.6f, 6);
            SkillModel.scatter(look, edge, blockDirection, THEME, "shard", 5, 1.2, 0.9, 0.3f, 7);
            SkillSound.play(caster, "swordstorm/parry", 0.9f, 1f);
        }
        return super.onDamage(attacker, damage, type);
    }

    private Location guard(Vector way) {
        Location at = caster.getLocation().add(way.clone().multiply(0.9)).add(0, caster.getHeight() * 0.35, 0);
        at.setRotation(0, 0);
        return at;
    }

    /** Cuts that open in front of the guard like a fan. */
    private void openFan(Vector way) {
        Quaternionf rotation = SkillVfx.projectileRotation(way);
        ItemDisplay fan = SkillModel.spawn(look, guard(way), THEME, "fan", new Vector3f(FAN_SIZE, FAN_SIZE, FAN_SIZE * 0.2f), rotation);
        for (int i = 1; i <= FAN_TICKS; i++) after(i, () -> SkillVfx.move(fan, guard(way)));
        after(1, () -> SkillModel.pose(fan, new Vector3f(), new Vector3f(FAN_SIZE), rotation, 2));
        after(FAN_TICKS - 3, () -> SkillModel.pose(fan, new Vector3f(), new Vector3f(FAN_SIZE, 0.01f, FAN_SIZE * 1.2f), rotation, 3));
        SkillVfx.removeAfter(fan, FAN_TICKS + 1);
    }

    private void parry(LivingEntity attacker) {
        Vector way = blockDirection.clone();
        Location edge = caster.getEyeLocation().add(way.clone().multiply(0.9)).add(0, -0.45, 0);
        // Low enough that the caster looks over it.
        openFan(way);
        SkillModel.ring(look, edge, way, THEME, 0.3f, 3, 8);
        SkillModel.scatter(look, edge, way, THEME, "shard", 9, 2.2, 0.7, 0.45f, 8);
        SkillSound.play(caster, "swordstorm/parry", 1.3f, 0.8f);
        SkillSound.playTo(caster, "swordstorm/ready", 0.9f, 1.3f);
        SwordstormBasicAttack attack = SwordstormBasicAttack.of(caster);
        if (attack != null) attack.openStorm(perfectHits);
        // This is still inside the hit.
        after(1, () -> {
            if (!attacker.isValid() || attacker.isDead() || attacker.getWorld() != caster.getWorld()
                    || attacker.getLocation().distanceSquared(caster.getLocation()) > MELEE_REACH * MELEE_REACH) return;
            if (BossControl.apply(caster, attacker, 30)) return;
            openings().throwOff(caster, attacker);
            impact(attacker, way, Impact.MEDIUM);
        });
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (!(caster instanceof Player player) || !player.isOnline() || player.isDead()
                || player.getInventory().getHeldItemSlot() != blockingSlot
                || !player.getInventory().getItemInMainHand().hasData(DataComponentTypes.BLOCKS_ATTACKS)
                // A short tap can be released before the queued cast starts, then no release event follows.
                || currentlyBlocking && Bukkit.getCurrentTick() - blockingSince > RAISE_GRACE_TICKS && !player.isHandRaised()) {
            endSpell();
            return;
        }
        if (currentlyBlocking) {
            blockDirection = horizontalDirection();
        }
    }

    // TODO: This might need some Papyrus changes for blocks that have interactions (e.g. our note blocks)
    @EventHandler
    private void onUse(PlayerInteractEvent event) {
        if (event.getPlayer() != caster || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        ItemStack item = event.getPlayer().getEquipment().getItemInMainHand();
        if (event.getPlayer().getInventory().getHeldItemSlot() == blockingSlot
                && item.hasData(DataComponentTypes.BLOCKS_ATTACKS) && event.getAction() == Action.RIGHT_CLICK_BLOCK) {
            startBlocking();
            event.setUseInteractedBlock(Event.Result.DENY);
            return;
        }
        if (event.getPlayer().getInventory().getHeldItemSlot() == blockingSlot
                && item.hasData(DataComponentTypes.BLOCKS_ATTACKS) && event.getAction() == Action.RIGHT_CLICK_AIR) {
            startBlocking();
            return;
        }
    }

    @EventHandler
    private void onStopUse(PlayerStopUsingItemEvent event) {
        if (event.getPlayer() != caster || !currentlyBlocking) {
            return;
        }
        endNow();
    }

    @EventHandler
    private void onItemHeld(PlayerItemHeldEvent event) {
        if (event.getPlayer() == caster) {
            endNow();
        }
    }

    @EventHandler
    private void onSwapHands(PlayerSwapHandItemsEvent event) {
        if (event.getPlayer() == caster) {
            endNow();
        }
    }

    @EventHandler
    private void onQuit(PlayerQuitEvent event) {
        if (event.getPlayer() == caster) {
            endNow();
        }
    }

    @EventHandler(ignoreCancelled = true)
    private void onDeath(PlayerDeathEvent event) {
        if (event.getPlayer() == caster) {
            endNow();
        }
    }

    private void startBlocking() {
        if (currentlyBlocking) {
            return;
        }
        currentlyBlocking = true;
        blockingSince = Bukkit.getCurrentTick();
        rested = blockingSince - LOWERED_AT.getOrDefault(caster, -REST_TICKS) >= REST_TICKS;
        blockDirection = horizontalDirection();
        caster.getAttribute(Attribute.MOVEMENT_SPEED).removeModifier(movementSpeedModifier);
        caster.getAttribute(Attribute.MOVEMENT_SPEED).addTransientModifier(movementSpeedModifier);
    }

    private void stopBlocking() {
        if (currentlyBlocking) LOWERED_AT.put(caster, Bukkit.getCurrentTick());
        currentlyBlocking = false;
        caster.getAttribute(Attribute.MOVEMENT_SPEED).removeModifier(movementSpeedModifier);
    }

    private void endNow() {
        if (ended) return;
        PlantedBlade planted = DisciplineTrait.find(caster, PlantedBlade.class);
        if (planted != null && !caster.isDead() && caster.isValid()) planted.release();
        cleanup();
        endSpell();
    }

    @Override
    protected void cleanup() {
        if (ended) return;
        ended = true;
        stopBlocking();
        if (caster instanceof Player player && blockingSlot >= 0 && !blockingItemHadBlocksAttacks) {
            ItemStack item = player.getInventory().getItem(blockingSlot);
            if (item != null && blockingItem != null && item.getType() == blockingItem.getType()
                    && item.hasData(DataComponentTypes.BLOCKS_ATTACKS)) {
                item.unsetData(DataComponentTypes.BLOCKS_ATTACKS);
                player.getInventory().setItem(blockingSlot, item);
            }
        }
        SpellListeners.unregister(this);
        super.cleanup();
    }
}
