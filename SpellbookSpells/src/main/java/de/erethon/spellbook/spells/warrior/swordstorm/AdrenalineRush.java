package de.erethon.spellbook.spells.warrior.swordstorm;

import org.bukkit.inventory.ItemStack;
import de.erethon.spellbook.spells.vfx.HeldWeapon;
import de.erethon.spellbook.spells.warrior.HeldBlade;
import java.util.Arrays;
import org.joml.Vector3f;
import org.joml.Quaternionf;
import org.bukkit.entity.ItemDisplay;
import de.erethon.papyrus.PDamageType;
import de.erethon.papyrus.combat.CombatSource;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.traits.DisciplineTrait;
import de.erethon.spellbook.traits.warrior.swordstorm.SharedRush;
import de.erethon.spellbook.utils.SpellListeners;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.util.Vector;

/**
 * A rush that heals at once and with every sword hit. Each hit also cuts everyone around its target. Six cuts of wind
 * circle around the caster, faster and faster. Every hit lights one of them up, and when all are lit, the next hit sends
 * all of them out at once.
 */
@Controls(Control.KNOCKBACK)
public class AdrenalineRush extends SwordstormBaseSpell implements Listener {

    private static final int CUTS = 6;
    private static final int LIGHT_TICKS = 4;
    private static final double ORBIT = 1.05;
    /** From the hit until all six cuts go out. */
    private static final int BURST_DELAY = 3;

    private final int activeTicks = data.getInt("activeTicks", 100);
    private final double castHealBase = data.getDouble("castHealBase", 12);
    private final double hitHealBase = data.getDouble("hitHealBase", 2);
    private final double playerCombatMultiplier = data.getDouble("playerCombatMultiplier", 0.6);
    private final double playerDamageMultiplier = data.getDouble("playerDamageMultiplier", 1.2);
    private final double entityDamageMultiplier = data.getDouble("entityDamageMultiplier", 1.4);
    private final double waveRadius = data.getDouble("waveRadius", 3.5);
    private final double waveDamage = data.getDouble("waveDamage", 0.45);
    private final double burstRadius = data.getDouble("burstRadius", 5.5);
    private final double burstDamage = data.getDouble("burstDamage", 1.2);
    private final AttributeModifier haste = new AttributeModifier(new NamespacedKey("spellbook", "adrenaline_rush"),
            data.getDouble("speedBonus", 0.15), AttributeModifier.Operation.ADD_SCALAR);
    private double remainingHitHealing;
    private Telegraph rushArea;
    private ItemDisplay[] cuts;
    private World world;
    private double roll;
    private ItemStack weapon;
    /** The own sword on every cut that is lit. */
    private final HeldBlade[] swords = new HeldBlade[CUTS];
    private final boolean[] lit = new boolean[CUTS];
    private final int[] litAt = new int[CUTS];
    private int litCount;
    private int burstAt = -1;
    private double burstHit;
    private Location burstPlace;

    public AdrenalineRush(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = activeTicks;
        tickInterval = 0;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void strengthenSwordHit(EntityDamageByEntityEvent event) {
        CombatSource source = event.getCombatSource();
        if (event.getDamager() != caster || !(event.getEntity() instanceof LivingEntity target)
                || source == null || source.type() != CombatSource.Type.BASIC_ATTACK
                || event.getDamage() <= 0 || !Spellbook.canAttack(caster, target)) return;
        double multiplier = HealingContext.isPlayerCombat(caster, target)
                ? playerDamageMultiplier : entityDamageMultiplier;
        event.setDamage(event.getDamage() * multiplier);
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        double healingPower = Math.min(100, Math.max(0,
                caster.getAttribute(Attribute.STAT_HEALINGPOWER).getValue()));
        double castHeal = Math.min(caster.getMaxHealth() * 0.2,
                Spellbook.byHealth(caster, castHealBase + 0.3 * healingPower));
        caster.heal(HealingContext.isPlayerCombat(caster)
                ? castHeal * playerCombatMultiplier : castHeal);
        remainingHitHealing = Math.min(caster.getMaxHealth() * 0.25,
                Spellbook.byHealth(caster, 12 + 0.4 * healingPower));
        SpellListeners.register(this);
        caster.getAttribute(Attribute.MOVEMENT_SPEED).removeModifier(haste);
        caster.getAttribute(Attribute.MOVEMENT_SPEED).addTransientModifier(haste);
        SkillModel.ring(look, caster.getLocation().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, 0.5f, 5f, 11);
        SkillModel.scatter(look, caster.getLocation().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, "crescent", 4, 1.8, 1.2, 0.8f, 11);
        SkillSound.play(caster, "swordstorm/rush", 1.4f, 1f);
        rushArea = telegraphCircle(caster.getLocation(), 1.15).volume(TelegraphVolume.TEMPEST).aura().follow(caster)
                .lasting(activeTicks).timer().show();
        world = caster.getWorld();
        weapon = HeldWeapon.of(caster);
        cuts = new ItemDisplay[CUTS];
        for (int i = 0; i < CUTS; i++) {
            cuts[i] = trackVfx(SkillModel.spawn(look, hips(), THEME, "crescent", new Vector3f(0.05f), new Quaternionf()));
        }
        unlight();
        return true;
    }

    private Location hips() {
        return caster.getLocation().add(0, caster.getHeight() * 0.48, 0);
    }

    /** They circle at the hips, lower in front than in the back, so that the view stays free. */
    private void circle() {
        Location center = hips();
        Vector front = facing();
        boolean drawn = burstAt >= currentTicks;
        for (int i = 0; i < CUTS; i++) {
            double angle = roll + Math.PI * 2 * i / CUTS;
            Vector out = front.clone().rotateAroundY(angle);
            int age = currentTicks - litAt[i];
            float size = !lit[i] ? 0.5f : age < LIGHT_TICKS ? 1.5f : 0.95f;
            // All six are drawn in before they go out.
            Vector offset = out.clone().multiply(drawn ? ORBIT * 0.65 : ORBIT).setY(-0.22 * Math.cos(angle));
            SkillVfx.move(cuts[i], center);
            SkillModel.pose(cuts[i], offset.toVector3f(), new Vector3f(size * 0.8f, size * (lit[i] ? 1 : 0.5f), size * 1.15f),
                    SkillVfx.projectileRotation(out), 1);
            if (swords[i] == null) continue;
            swords[i].move(center);
            swords[i].pose(offset.multiply(0.75), age < LIGHT_TICKS ? 1.05 : 0.75, out, 0, 1);
        }
    }

    @Override
    protected void onTick() {
        if (caster.getWorld() != world) {
            endSpell();
            return;
        }
        roll += 0.06 + 0.14 * currentTicks / activeTicks + 0.025 * litCount;
        circle();
        super.onTick();
        if (currentTicks == burstAt) burst();
    }

    private void unlight() {
        litCount = 0;
        Arrays.fill(lit, false);
        for (ItemDisplay cut : cuts) cut.setItemStack(SkillModel.item(THEME, "crescent"));
        for (HeldBlade sword : swords) if (sword != null) sword.remove();
        Arrays.fill(swords, null);
    }

    /** The cut that is not lit yet and nearest to the front. */
    private int nextCut() {
        int next = 0;
        double best = -2;
        for (int i = 0; i < CUTS; i++) {
            double ahead = Math.cos(roll + Math.PI * 2 * i / CUTS);
            if (lit[i] || ahead <= best) continue;
            best = ahead;
            next = i;
        }
        return next;
    }

    /** Wind behind a sword. See {@link TelegraphVolume#SWING} for the angle. */
    private void trail(double tilt, double reach) {
        telegraphCone(caster.getLocation(), reach, tilt, caster.getLocation().getDirection()).inner(1.5)
                .volume(TelegraphVolume.SWING).aura().follow(caster).onlyFor(SkillVfx::availableTo).strike(9).show();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onConfirmedSwordHit(EntityDamageByEntityEvent event) {
        CombatSource source = event.getCombatSource();
        if (event.getDamager() != caster || !(event.getEntity() instanceof LivingEntity target)
                || source == null || source.type() != CombatSource.Type.BASIC_ATTACK
                || event.getFinalDamage() <= 0 || remainingHitHealing <= 0
                || !Spellbook.canAttack(caster, target)) return;
        double healingPower = Math.min(100, Math.max(0,
                caster.getAttribute(Attribute.STAT_HEALINGPOWER).getValue()));
        double amount = Math.min(remainingHitHealing, Spellbook.byHealth(caster, hitHealBase + 0.1 * healingPower));
        remainingHitHealing -= amount;
        if (HealingContext.isPlayerCombat(caster) || HealingContext.isPlayerCombat(target)) {
            amount *= playerCombatMultiplier;
        }
        SharedRush shared = DisciplineTrait.find(caster, SharedRush.class);
        if (shared == null) {
            caster.heal(amount);
        } else {
            LivingEntity receiver = shared.receiver();
            CombatSourceContext.heal(this, receiver, amount * shared.factor(receiver));
            if (receiver != caster) shared.shared(receiver);
        }
        showHit(target, target.getLocation().toVector().subtract(caster.getLocation().toVector()), 0.9f);
    }

    /** Every sword hit goes on to everyone who stands near the target. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void spreadSwordHit(EntityDamageByEntityEvent event) {
        CombatSource source = event.getCombatSource();
        if (event.getDamager() != caster || !(event.getEntity() instanceof LivingEntity target)
                || source == null || source.type() != CombatSource.Type.BASIC_ATTACK
                || event.getFinalDamage() <= 0 || !Spellbook.canAttack(caster, target)) return;
        double damage = caster.withoutDealtFactor(HealingContext.withoutPlayerFactor(event, event.getDamage())) * waveDamage;
        // A tick later: this is still inside the hit.
        Bukkit.getScheduler().runTask(Spellbook.getInstance().getImplementer(), () -> wave(target, damage));
    }

    private void wave(LivingEntity target, double damage) {
        if (!caster.isValid() || caster.isDead() || caster.getWorld() != target.getWorld()) return;
        Vector way = target.getLocation().toVector().subtract(caster.getLocation().toVector());
        if (way.lengthSquared() < 0.01) way = caster.getLocation().getDirection();
        // The hit may have been the last thing before the end, or fall together with the big one.
        if (cuts == null || burstAt >= currentTicks) return;
        if (litCount == CUTS) {
            burstAt = currentTicks + BURST_DELAY;
            keepAliveTicks = Math.max(keepAliveTicks, burstAt + 1);
            burstHit = damage / waveDamage * burstDamage;
            burstPlace = target.getLocation();
            trail(40, 4.5);
            trail(140, 4.5);
            SkillSound.play(caster, "swordstorm/rush", 1.2f, 1.5f);
            return;
        }
        int next = nextCut();
        lit[next] = true;
        litAt[next] = currentTicks;
        litCount++;
        cuts[next].setItemStack(SkillModel.item(THEME, "slash"));
        if (weapon != null) swords[next] = trackVfx(new HeldBlade(look, hips(), weapon, THEME, "shard", 0.2, facing().rotateAroundY(roll + Math.PI * 2 * next / CUTS), 0));
        trail(litCount % 2 == 0 ? 65 : 115, 3.3);
        if (litCount == CUTS) SkillSound.playTo(caster, "swordstorm/rush", 0.7f, 1.8f);
        // At the feet, because this comes with every hit and must not stand in the view.
        SkillModel.ring(look, target.getLocation().add(0, 0.15, 0), new Vector(0, 1, 0), THEME, 0.5f, (float) waveRadius * 1.5f, 7);
        for (LivingEntity enemy : enemies(target.getLocation(), waveRadius, 2.5)) {
            if (enemy == target) continue;
            CombatSourceContext.runSpell(this, () -> enemy.damage(damage, caster, PDamageType.PHYSICAL));
            showHit(enemy, enemy.getLocation().toVector().subtract(target.getLocation().toVector()).add(new Vector(0, 0.1, 0)), 0.8f);
        }
    }

    private void burst() {
        unlight();
        SkillModel.ring(look, burstPlace.clone().add(0, 0.2, 0), new Vector(0, 1, 0), THEME, 0.8f, (float) burstRadius * 2, 9);
        Location middle = burstPlace.clone().add(0, 0.9, 0);
        SkillModel.pop(look, middle, THEME, "star", 0.8f, 2.6f, 5);
        for (int i = 0; i < CUTS; i++) {
            Vector out = facing().rotateAroundY(Math.PI * 2 * i / CUTS);
            if (weapon != null) {
                HeldBlade sword = new HeldBlade(look, middle, weapon, THEME, "shard", out.clone().multiply(0.5), 0.9, out, 0);
                Vector end = out.clone().multiply(burstRadius - 1.5);
                after(1, () -> sword.pose(end, 1.2, end, 0, 5));
                sword.removeAfter(8);
            }
            SkillModel.fly(look, middle.clone().add(out), out.multiply(burstRadius - 1.5), THEME, "slash", 2f, 2.6f, 7);
        }
        for (LivingEntity enemy : enemies(burstPlace, burstRadius, 3)) {
            CombatSourceContext.runSpell(this, () -> enemy.damage(burstHit, caster, PDamageType.PHYSICAL));
            Vector away = enemy.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
            if (away.lengthSquared() < 0.01) away = caster.getLocation().getDirection().setY(0);
            showHit(enemy, away, 1.5f, Impact.HUGE);
        }
    }

    @Override
    protected void cleanup() {
        caster.getAttribute(Attribute.MOVEMENT_SPEED).removeModifier(haste);
        SpellListeners.unregister(this);
        if (rushArea != null) rushArea.close();
        super.cleanup();
        cuts = null;
    }
}
