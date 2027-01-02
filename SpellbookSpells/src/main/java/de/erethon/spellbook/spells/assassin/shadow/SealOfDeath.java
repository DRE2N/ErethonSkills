package de.erethon.spellbook.spells.assassin.shadow;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillProp;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.utils.SpellListeners;
import de.erethon.spellbook.utils.SpellbookCommonMessages;
import de.erethon.spellbook.utils.SpellbookFeedback;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.util.Vector;
import org.joml.Vector3f;

/**
 * Seals an enemy. Souls gather at their back, and for a few seconds the seal remembers a share of all the damage the caster
 * deals to them: one soul after the other lights up. Then a reaper rises behind them, strikes together with all of the souls
 * and deals it again. Pressing the key again lets it strike early.
 */
public class SealOfDeath extends ShadowBaseSpell implements Listener, Recastable {

    private static final int EARLIEST = 15;
    private static final int STRIKE_TICKS = 9;
    /** The picture has this many souls in a half circle, and this is where they are in it. */
    private static final int SOULS = 6;
    private static final double FIRST_ANGLE = -10, ANGLE_STEP = 40, SOUL_RADIUS = 0.41;
    private static final float SOULS_SIZE = 2.7f;
    /** The blade of the scythe is built to reach a victim at this distance. */
    private static final double BEHIND = 1.17;
    private static final double FLOATING = 0.35;
    private static final double MODEL_SIZE = 0.85;
    /** The reaper only shows itself for the end. */
    private static final int REAPER_TICKS = 20;
    private static final double TURN = Math.toRadians(7);

    private final int reach = data.getInt("range", 16);
    private final int sealTicks = data.getInt("sealTicks", 80);
    private final double storedShare = data.getDouble("storedShare", 0.4);
    private final double storedLimit = data.getDouble("storedLimit", 1.5);
    private final double splashRadius = data.getDouble("splashRadius", 4);
    private final double splashMultiplier = data.getDouble("splashMultiplier", 0.5);

    private SkillProp reaper;
    private ItemDisplay souls;
    /** From the victim to the reaper. */
    private Vector behind;
    private double size;
    private int burning;
    private boolean ripe;
    private Telegraph seal;
    private double stored;
    private int strikeAt;
    private boolean striking;

    public SealOfDeath(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        strikeAt = sealTicks;
        keepAliveTicks = sealTicks + STRIKE_TICKS + 12;
    }

    @Override
    protected boolean onPrecast() {
        target = aimed(reach, 12);
        if (target == null) {
            SpellbookFeedback.send(caster, SpellbookCommonMessages.NO_TARGET);
            return false;
        }
        return super.onPrecast();
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        seal = telegraphCircle(target.getLocation(), 1.2).volume(TelegraphVolume.SOULS).follow(target).lasting(sealTicks).timer().show();
        SkillSound.play(target, "shadow/seal", 1.6f, 1f);
        size = Math.clamp(target.getHeight() / 1.8, 0.9, 1.8);
        behind = awayFromCaster();
        souls = trackVfx(SkillModel.spawn(look, soulsPlace(), THEME, "souls_0", new Vector3f(SOULS_SIZE * (float) size), SkillVfx.projectileRotation(behind)));
        SpellListeners.register(this);
        return true;
    }

    @Override
    public boolean recast() {
        if (seal == null || striking) return seal != null && currentTicks < keepAliveTicks;
        if (currentTicks >= EARLIEST) strikeAt = currentTicks;
        return true;
    }

    @Override
    public Recast recastState() {
        if (seal == null || striking) return Recast.OVER;
        return currentTicks >= EARLIEST ? Recast.READY : Recast.SOON;
    }

    private Location middle() {
        return target.getLocation().add(0, target.getHeight() * 0.55, 0);
    }

    private Vector awayFromCaster() {
        Vector way = target.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
        if (way.lengthSquared() < 0.01) way = caster.getLocation().getDirection().setY(0);
        return way.lengthSquared() < 0.01 ? new Vector(0, 0, 1) : way.normalize();
    }

    /** Behind the victim as the caster sees it, so that both stay in view and the face looks at the caster. */
    private Location place() {
        return target.getLocation().add(behind.clone().multiply(BEHIND * size).setY(FLOATING * size)).setDirection(behind.clone().multiply(-1));
    }

    /** Close behind the victim, so that they stand out around it. */
    private Location soulsPlace() {
        return middle().add(behind.clone().multiply(0.45 * size));
    }

    private void follow() {
        if (!striking) {
            Vector way = awayFromCaster();
            double angle = Math.atan2(behind.getZ() * way.getX() - behind.getX() * way.getZ(), behind.dot(way));
            behind.rotateAroundY(Math.clamp(angle, -TURN, TURN));
        }
        if (reaper != null) reaper.move(place());
        if (!souls.isValid()) return;
        SkillVfx.move(souls, soulsPlace());
        SkillModel.pose(souls, new Vector3f(), new Vector3f(SOULS_SIZE * (float) size), SkillVfx.projectileRotation(behind), 1);
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (souls == null) return;
        if (!target.isValid() || target.isDead() || target.getWorld() != caster.getWorld() || !caster.isValid()) {
            endSpell();
            return;
        }
        follow();
        if (!striking) {
            // Full, or nearly over: this is the moment to press.
            if (!ripe && currentTicks >= EARLIEST && (stored >= limit() || currentTicks >= strikeAt - REAPER_TICKS)) {
                ripe = true;
                SkillSound.playTo(caster, "shadow/ready", 1f, 0.6f);
            }
            if (reaper == null && currentTicks >= strikeAt - REAPER_TICKS && currentTicks < strikeAt) {
                reaper = model("soul_reaper", place(), MODEL_SIZE * size);
                reaper.play("spawn", 14, "hunger");
            }
            if (currentTicks >= strikeAt) strike();
            return;
        }
        int age = currentTicks - strikeAt;
        if (age >= STRIKE_TICKS) {
            burst();
            endSpell();
        }
    }

    /** The reaper winds up, and everything lands together after the same time. */
    private void strike() {
        striking = true;
        strikeAt = currentTicks;
        seal.close();
        boolean waiting = reaper != null;
        if (!waiting) reaper = model("soul_reaper", place(), MODEL_SIZE * size);
        reaper.play(waiting ? "reap" : "rush", STRIKE_TICKS + 1, "idle");
        shootSouls();
        seal = telegraphCircle(target.getLocation(), 1.1 * size).volume(TelegraphVolume.REAP).gather().charge(STRIKE_TICKS).follow(target);
        seal.face(behind.clone().multiply(-1));
        seal.show();
        SkillSound.play(target, "shadow/burst", 2f, 1f);
    }

    /** All of them fly into the victim and arrive with the blow. */
    private void shootSouls() {
        Location from = soulsPlace();
        // The pictures are painted across their way.
        Vector right = Vector.fromJOML(SkillVfx.projectileRotation(behind).transform(new Vector3f(0, 0, -1)));
        souls.remove();
        for (int i = 0; i < SOULS; i++) {
            double angle = Math.toRadians(FIRST_ANGLE + ANGLE_STEP * i), out = SOUL_RADIUS * SOULS_SIZE * size;
            Location place = from.clone().add(right.clone().multiply(Math.cos(angle) * out)).add(0, Math.sin(angle) * out, 0);
            float length = (i < burning ? 1.1f : 0.5f) * (float) size;
            SkillModel.fly(look, place, middle().subtract(place).toVector(), THEME, "soul", length, length * 0.7f, STRIKE_TICKS);
        }
    }

    private double limit() {
        return Math.max(1, Spellbook.getScaledValue(data, caster, target, Attribute.ADVANTAGE_MAGICAL) * storedLimit);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (striking || event.getEntity() != target || event.getDamager() != caster || event.getFinalDamage() <= 0) return;
        double before = stored;
        stored = Math.min(limit(), stored + caster.withoutDealtFactor(HealingContext.withoutPlayerFactor(event, event.getFinalDamage())) * storedShare);
        int burns = (int) Math.round(SOULS * stored / limit());
        if (burns > burning) souls.setItemStack(SkillModel.item(THEME, "souls_" + burns));
        burning = Math.max(burning, burns);
        if (stored > before) SkillSound.playTo(caster, "shadow/ready", 0.5f, 0.8f + 0.7f * (float) (stored / limit()));
    }

    private void burst() {
        Location center = middle();
        double base = Spellbook.getVariedAttributeBasedDamage(data, caster, target, true, Attribute.ADVANTAGE_MAGICAL);
        boolean confirmed = deal(target, base + stored);
        // A thin line shows how far the blow reaches.
        SkillModel.ring(look, center, new Vector(0, 1, 0), THEME, 0.6f, (float) splashRadius * 2.2f, 11);
        SkillModel.scatter(look, center, null, THEME, "shard", 12, 1.8, 1, 0.6f, 11);
        LivingEcho echo = LivingEcho.of(caster);
        if (echo != null) echo.swing(target);
        if (!confirmed) return;
        BossControl.apply(caster, target, 30);
        // The hook of the scythe drags them along to the caster.
        impact(target, behind.clone().multiply(-1), Impact.HUGE);
        for (LivingEntity other : center.getNearbyLivingEntities(splashRadius)) {
            if (other == caster || other == target || !Spellbook.canAttack(caster, other) || !reaches(center, other)) continue;
            if (deal(other, (base + stored) * splashMultiplier)) {
                impact(other, other.getLocation().toVector().subtract(center.toVector()), Impact.MEDIUM);
            }
        }
    }

    private boolean deal(LivingEntity enemy, double damage) {
        double before = enemy.getHealth() + enemy.getAbsorptionAmount();
        CombatSourceContext.runSpell(this, () -> enemy.damage(damage, caster, PDamageType.MAGIC));
        return enemy.getHealth() + enemy.getAbsorptionAmount() < before;
    }

    @Override
    protected void addSpellPlaceholders() {
        spellAddedPlaceholders.add(Component.text(sealTicks / 20.0, VALUE_COLOR));
        placeholderNames.add("sealSeconds");
        spellAddedPlaceholders.add(Component.text((int) Math.round(storedShare * 100), VALUE_COLOR));
        placeholderNames.add("storedPercent");
    }

    @Override
    protected void cleanup() {
        if (seal != null) seal.close();
        SpellListeners.unregister(this);
        super.cleanup();
    }
}
