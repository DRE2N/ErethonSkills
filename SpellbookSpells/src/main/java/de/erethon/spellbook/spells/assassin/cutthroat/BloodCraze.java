package de.erethon.spellbook.spells.assassin.cutthroat;

import de.erethon.papyrus.PDamageType;
import de.erethon.papyrus.combat.CombatSource;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.traits.DisciplineTrait;
import de.erethon.spellbook.traits.assassin.cutthroat.PackFrenzy;
import de.erethon.spellbook.utils.SpellListeners;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.util.Vector;
import org.joml.Vector3f;

/**
 * A heart that beats with each hit, and the caster gets faster with it. Hits heal, and those with the weapon cut enemies
 * beside the target. When the caster presses again it bursts: all Wounds around open at once, and each one heals. After the
 * last beat the heart stays full for a moment, loud enough for everybody, and then bursts on its own. If the time runs out
 * before that, the burst is only half as strong.
 */
public class BloodCraze extends CutthroatBaseSpell implements Listener, Recastable {

    private static final String TAG = "assassin.blood_craze";
    private static final NamespacedKey PULSE = new NamespacedKey("spellbook", "blood_craze");
    /** The picture has this many marks, one for each beat. */
    private static final int MARKS = 8;
    private static final float MARKS_SIZE = 2.9f, FULL_MARKS_SIZE = 3.6f;
    private static final int THROB_TICKS = 6;
    private static final int SLOWEST_BEAT = 20;
    private static final int FASTEST_BEAT = 5;

    private final double cleavingRange = data.getDouble("cleavingRange", 3.0);
    private final double cleavingDamageMultiplier = data.getDouble("cleavingDamageMultiplier", 0.8);
    private final double castHealBase = data.getDouble("castHealBase", 8.0);
    private final double hitHealBase = data.getDouble("hitHealBase", 1.5);
    private final double playerHealingMultiplier = data.getDouble("playerHealingMultiplier", 0.55);
    private final double radius = data.getDouble("bloodAuraRadius", 4.0);
    private final double speedDurationMin = data.getDouble("speedDurationMin", 5.0) * 20;
    private final double speedDurationMax = data.getDouble("speedDurationMax", 8.0) * 20;
    private final int mostBeats = Math.max(1, data.getInt("maximumBeats", 8));
    private final double speedPerBeat = data.getDouble("speedPerBeat", 0.02);
    private final double attackSpeedPerBeat = data.getDouble("attackSpeedPerBeat", 0.05);
    private final double burstDamagePerBeat = data.getDouble("burstDamagePerBeat", 0.14);
    private final double burstHealPerWound = data.getDouble("burstHealPerWound", 2);
    private final double bleedingShare = data.getDouble("bleedingShare", 1);
    private final double playerBleedingShare = data.getDouble("playerBleedingShare", 1);
    private final int fullHeartTicks = data.getInt("fullHeartTicks", 40);
    private final int burstWindup = Math.max(1, data.getInt("burstWindup", 4));

    private final EffectData speedBoost = Spellbook.getEffectData("Speed");
    private final PackFrenzy pack = DisciplineTrait.find(caster, PackFrenzy.class);
    /** Marks around the hips that count the beats. The first one is in front. */
    private ItemDisplay marks;
    private int throbbed;
    private double remainingHitHealing;
    private Telegraph aura;
    private int beats;
    private int lastBeat = -1;
    private int nextPulse;
    private boolean dealing;
    private boolean started;
    private boolean asked;
    private boolean over;
    private int fullUntil;
    private int burstAt = -1;
    private double burstStrength;
    private Telegraph warning;

    public BloodCraze(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = (int) Spellbook.getGrowingValue(data, caster, null, Attribute.ADVANTAGE_MAGICAL, speedDurationMin, speedDurationMax, "speedDuration");
    }

    @Override
    protected boolean onPrecast() {
        return !caster.getTags().contains(TAG) && super.onPrecast();
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        started = true;
        caster.addEffect(caster, speedBoost, keepAliveTicks, 1);
        double healingPower = healingPower();
        if (pack == null) {
            heal(Math.min(caster.getMaxHealth() * 0.2, Spellbook.byHealth(caster, castHealBase + 0.3 * healingPower)));
        } else {
            pack.rouse(keepAliveTicks);
        }
        remainingHitHealing = Math.min(caster.getMaxHealth() * 0.25, Spellbook.byHealth(caster, 12 + 0.5 * healingPower));
        caster.swingMainHand();
        SkillModel.pop(look, middle(caster), THEME, "shell", 2.6f, 0.4f, 7);
        SkillModel.scatter(look, middle(caster), new Vector(0, 1, 0), THEME, "shard", 9, 2, 1.1, 0.5f, 10);
        SkillSound.play(caster, "cutthroat/craze", 1f, 1f);
        marks = trackVfx(SkillModel.spawn(look, hips(), THEME, "beats_0", 0.1f));
        aura = telegraphCircle(caster.getLocation(), radius).follow(caster).show();
        caster.getTags().add(TAG);
        SpellListeners.register(this);
        return true;
    }

    private Location hips() {
        return caster.getLocation().add(0, caster.getHeight() * 0.42, 0);
    }

    private double healingPower() {
        return Math.min(80, Math.max(0, caster.getAttribute(Attribute.STAT_HEALINGPOWER).getValue()));
    }

    private void heal(double amount) {
        if (amount > 0) caster.heal(HealingContext.isPlayerCombat(caster) ? amount * playerHealingMultiplier : amount);
    }

    @Override
    public boolean recast() {
        if (!started || over) return false;
        if (burstAt >= 0) return true;
        // Without a beat there is nothing to burst, and the press was an accident.
        if (beats > 0) asked = true;
        return true;
    }

    @Override
    public Recast recastState() {
        if (!started || over || burstAt >= 0) return Recast.OVER;
        return beats > 0 ? Recast.READY : Recast.SOON;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (burstAt >= 0 && currentTicks >= burstAt) {
            burst(burstStrength);
            return;
        }
        boolean full = beats >= mostBeats;
        if (burstAt < 0) {
            if (asked || full && currentTicks >= fullUntil) windUp(1);
            else if (!full && beats > 0 && currentTicks >= keepAliveTicks - burstWindup - 1) windUp(0.5);
        }
        SkillVfx.move(marks, hips());
        float size = (full ? FULL_MARKS_SIZE : MARKS_SIZE) * (1 + 0.3f * Math.max(0, 1 - (currentTicks - throbbed) / (float) THROB_TICKS));
        SkillModel.pose(marks, new Vector3f(), new Vector3f(size, size * 0.42f, size), SkillVfx.projectileRotation(forward()), 1);
        if (currentTicks < nextPulse) return;
        pulse();
        if (full) SkillSound.play(caster, "cutthroat/heart", 1.3f, 1.1f);
        else SkillSound.playTo(caster, "cutthroat/heart", 0.5f + 0.06f * beats, 0.9f + 0.05f * beats);
    }

    private void windUp(double strength) {
        burstAt = currentTicks + burstWindup;
        burstStrength = strength;
        keepAliveTicks = burstAt + 2;
        aura.close();
        warning = telegraphCircle(caster.getLocation(), reach()).gather().charge(burstWindup).follow(caster).show();
        SkillSound.play(caster, "cutthroat/windup", 1f, 1.3f);
    }

    private double reach() {
        return radius * (beats >= mostBeats ? 1 : 0.8);
    }

    private void pulse() {
        throbbed = currentTicks;
        nextPulse = currentTicks + Math.max(FASTEST_BEAT, SLOWEST_BEAT - beats * 2);
        SkillModel.ring(look, caster.getLocation().add(0, 0.15, 0), new Vector(0, 1, 0), THEME, 0.6f, 1.6f + 0.2f * beats, 7);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        CombatSource source = event.getCombatSource();
        if (dealing || over || source == null || event.getFinalDamage() <= 0 || !(event.getEntity() instanceof LivingEntity target)
                || !Spellbook.canAttack(caster, target)) return;
        boolean weapon = source.type() == CombatSource.Type.BASIC_ATTACK;
        if (event.getDamager() != caster) {
            if (weapon && pack != null && pack.runsWith(event.getDamager())) beat(target);
            return;
        }
        if (!weapon && source.type() != CombatSource.Type.SPELL) return;
        beat(target);
        if (weapon) cleave(target, caster.withoutDealtFactor(HealingContext.withoutPlayerFactor(event, event.getDamage())) * cleavingDamageMultiplier);
    }

    /** One blow that hits several enemies is one beat. */
    private void beat(LivingEntity target) {
        if (lastBeat == currentTicks || beats >= mostBeats || burstAt >= 0) return;
        lastBeat = currentTicks;
        beats++;
        if (beats >= mostBeats) {
            fullUntil = currentTicks + fullHeartTicks;
            keepAliveTicks = Math.max(keepAliveTicks, fullUntil + burstWindup + 2);
            SkillSound.playTo(caster, "cutthroat/ready", 1f, 1.1f);
        }
        quicken();
        marks.setItemStack(SkillModel.item(THEME, "beats_" + Math.min(MARKS, MARKS * beats / mostBeats)));
        SkillModel.flash(look, middle(target), middle(caster).toVector(), THEME, "beam_twist", 0.3f, 6);
        pulse();
        SkillSound.playTo(caster, "cutthroat/heart", 0.9f, 0.9f + 0.08f * beats);
        double healing = Math.min(remainingHitHealing, Spellbook.byHealth(caster, hitHealBase + 0.1 * healingPower()));
        remainingHitHealing -= healing;
        heal(healing);
    }

    private void quicken() {
        set(Attribute.MOVEMENT_SPEED, beats * speedPerBeat);
        set(Attribute.ATTACK_SPEED, beats * attackSpeedPerBeat);
    }

    private void set(Attribute attribute, double share) {
        AttributeInstance instance = caster.getAttribute(attribute);
        if (instance == null) return;
        if (instance.getModifier(PULSE) != null) instance.removeModifier(PULSE);
        if (share > 0) instance.addTransientModifier(new AttributeModifier(PULSE, share, AttributeModifier.Operation.ADD_SCALAR));
    }

    private void cleave(LivingEntity target, double damage) {
        dealing = true;
        try {
            for (LivingEntity enemy : enemies(target.getLocation(), cleavingRange, 2.5)) {
                if (enemy == target || !deal(enemy, damage, PDamageType.PHYSICAL)) continue;
                Vector way = away(enemy.getLocation());
                SkillModel.cut(look, middle(enemy), way, THEME, "crescent", 2f, 0.4f, 6);
                impact(enemy, way, Impact.LIGHT);
            }
        } finally {
            dealing = false;
        }
    }

    private Vector away(Location place) {
        Vector way = place.toVector().subtract(caster.getLocation().toVector()).setY(0);
        return way.lengthSquared() < 0.01 ? forward() : way.normalize();
    }

    private void burst(double strength) {
        over = true;
        boolean full = beats >= mostBeats;
        double reach = reach();
        float size = (float) reach * 2;
        caster.swingMainHand();
        telegraphCircle(caster.getLocation(), reach).volume(TelegraphVolume.WAVE).strike(12).show();
        SkillModel.ring(look, caster.getLocation().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, 0.6f, size, 8);
        if (full) {
            SkillModel.ring(look, middle(caster), new Vector(0, 1, 0), THEME, 0.4f, size * 0.7f, 6);
            SkillModel.scatter(look, middle(caster), null, THEME, "shard", 16, reach, 0.8, 0.7f, 9);
        }
        SkillSound.play(caster, "cutthroat/execute", 0.7f + 0.4f * (float) strength, full ? 0.9f : 1.15f);
        int opened = 0;
        dealing = true;
        try {
            for (LivingEntity enemy : enemies(caster.getLocation(), reach, 2.5)) {
                int wounds = wounds(enemy);
                double damage = Spellbook.getVariedDamage(caster.getAttribute(Attribute.ADVANTAGE_PHYSICAL).getValue() * burstDamagePerBeat * beats, caster, true)
                        + woundDamage(enemy, wounds) * (enemy instanceof Player ? playerBleedingShare : bleedingShare);
                if (!deal(enemy, damage * strength, PDamageType.PHYSICAL)) continue;
                Vector way = away(enemy.getLocation());
                BossControl.apply(caster, enemy, 3 * beats);
                impact(enemy, way, strength < 1 ? Impact.LIGHT : full ? Impact.HEAVY : Impact.MEDIUM);
                if (wounds == 0) continue;
                opened += wounds;
                closeWounds(enemy);
                SkillModel.flash(look, middle(enemy), middle(caster).toVector(), THEME, "beam_twist", 0.5f, 8);
                SkillSound.play(enemy, "cutthroat/deep", 0.8f, 1f);
            }
        } finally {
            dealing = false;
        }
        heal(Math.min(caster.getMaxHealth() * 0.2, Spellbook.byHealth(caster, opened * burstHealPerWound)) * strength);
        endSpell();
    }

    @Override
    protected void onTickFinish() {
        super.onTickFinish();
        if (over) return;
        if (beats > 0) burst(0.5);
        else SkillSound.playTo(caster, "cutthroat/ready", 0.6f, 0.6f);
    }

    @Override
    protected void cleanup() {
        over = true;
        if (aura != null) aura.close();
        if (warning != null) warning.close();
        set(Attribute.MOVEMENT_SPEED, 0);
        set(Attribute.ATTACK_SPEED, 0);
        SpellListeners.unregister(this);
        caster.getTags().remove(TAG);
        super.cleanup();
    }

    @Override
    protected void addSpellPlaceholders() {
        spellAddedPlaceholders.add(Component.text(Spellbook.getGrowingValue(data, caster, null, Attribute.ADVANTAGE_MAGICAL, speedDurationMin, speedDurationMax, "speedDuration") / 20, VALUE_COLOR));
        placeholderNames.add("speedDuration");
    }
}
