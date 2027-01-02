package de.erethon.spellbook.traits.assassin.cutthroat;

import de.erethon.spellbook.spells.vfx.FlatSign;
import de.erethon.spellbook.combat.Impact;
import org.bukkit.entity.Player;
import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.papyrus.PDamageType;
import de.erethon.papyrus.combat.CombatSource;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellTrait;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.spells.assassin.cutthroat.CutthroatBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.utils.SpellListeners;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.util.Vector;

/**
 * Every third hit on the same enemy is stronger and wounds. Cuts above the enemy count the hits before it. Killing
 * an enemy makes the next Blade Dash free.
 */
public class CutthroatBasicAttack extends SpellTrait implements Listener {

    private final SkillLook look = SkillLook.of(caster, getClass());


    private final int attacksForBonus = data.getInt("attacksForBonus", 3);
    private final int normalEnergy = data.getInt("normalEnergy", 5);
    private final int bonusEnergy = data.getInt("bonusEnergy", 15);
    private final double bonusDamageMultiplier = data.getDouble("bonusDamageMultiplier", 1.35);
    private final int bleedMinDuration = data.getInt("bleedMinDuration", 5);
    private final int bleedMaxDuration = data.getInt("bleedMaxDuration", 10);

    private final int freeDashTicks = data.getInt("freeDashTicks", 80);
    private final int freeDashEnergy = data.getInt("freeDashEnergy", 15);

    /** So long the hits are remembered. */
    private final int memoryTicks = data.getInt("memoryTicks", 100);
    private static final double MARK_HEIGHT = 1.0;
    private static final float MARK_SIZE = 1.1f, STRONG_MARK_SIZE = 1.6f;
    private FlatSign marks;

    private int freeDashUntil;
    private int forgottenAt;
    private boolean primed;
    private int currentAttacks = 0;
    private LivingEntity target;
    private final EffectData bleedEffectData = Spellbook.getEffectData("Bleeding");

    public CutthroatBasicAttack(TraitData data, LivingEntity caster) {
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
        clearMarks();
        super.onRemove();
    }

    /** @return the trait of this caster, or null if they do not have it */
    public static CutthroatBasicAttack of(LivingEntity caster) {
        for (SpellTrait trait : caster.getActiveTraits()) {
            if (trait instanceof CutthroatBasicAttack found) return found;
        }
        return null;
    }

    public boolean isDashFree() {
        return Bukkit.getCurrentTick() < freeDashUntil;
    }

    public void useFreeDash() {
        freeDashUntil = 0;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKill(EntityDeathEvent event) {
        if (event.getDamageSource().getCausingEntity() != caster || event.getEntity() == caster) return;
        freeDashUntil = Bukkit.getCurrentTick() + freeDashTicks;
        // The key only works with enough energy, even if the dash then costs none.
        caster.setEnergy(Math.max(caster.getEnergy(), Math.min(caster.getMaxEnergy(), freeDashEnergy)));
        SkillSound.playTo(caster, "cutthroat/ready", 0.7f, 1.2f);
        SkillModel.ring(look, caster.getLocation().add(0, 0.2, 0), new Vector(0, 1, 0), CutthroatBaseSpell.THEME, 2.4f, 0.8f, 8);
    }

    /** Makes the next hit the strong one, whoever it meets. */
    public void prime() {
        primed = true;
        if (marks != null) showMarks(true);
        forgottenAt = Bukkit.getCurrentTick() + memoryTicks;
        SkillSound.playTo(caster, "cutthroat/ready", 0.6f, 1.4f);
    }

    @Override
    protected void onTick() {
        if (currentAttacks == 0 && !primed) return;
        boolean gone = target != null && (!target.isValid() || target.isDead() || target.getWorld() != caster.getWorld());
        if (Bukkit.getCurrentTick() >= forgottenAt || gone && !primed) {
            currentAttacks = 0;
            primed = false;
            clearMarks();
            return;
        }
        if (gone) clearMarks();
        if (marks != null) marks.follow();
    }

    /** One cut after the first hit. Two glowing ones tell that the next hit is the strong one. */
    private void addMark() {
        showMarks(currentAttacks + 1 >= attacksForBonus);
    }

    private void showMarks(boolean strong) {
        if (!(caster instanceof Player player)) return;
        clearMarks();
        marks = FlatSign.over(look, target, CutthroatBaseSpell.THEME, strong ? "hunt_2" : "hunt_1",
                strong ? STRONG_MARK_SIZE : MARK_SIZE, MARK_HEIGHT).onlyTo(player);
    }

    private void clearMarks() {
        if (marks != null) marks.remove();
        marks = null;
    }

    private boolean isWeaponHit(EntityDamageByEntityEvent event) {
        CombatSource source = event.getCombatSource();
        return event.getDamager() == caster && event.getEntity() instanceof LivingEntity
                && event.getDamageType() == PDamageType.PHYSICAL
                && source != null && source.type() == CombatSource.Type.BASIC_ATTACK;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void empowerThirdHit(EntityDamageByEntityEvent event) {
        if (!isWeaponHit(event) || event.getDamage() <= 0) {
            return;
        }
        int count = event.getEntity() == target ? currentAttacks : 0;
        if (primed || count + 1 >= attacksForBonus) {
            event.setDamage(event.getDamage() * bonusDamageMultiplier);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void confirmHit(EntityDamageByEntityEvent event) {
        if (!isWeaponHit(event) || event.getDamage() <= 0) {
            return;
        }
        LivingEntity hit = (LivingEntity) event.getEntity();
        if (hit != target) {
            target = hit;
            currentAttacks = 0;
            clearMarks();
        }
        caster.addEnergy(normalEnergy);
        forgottenAt = Bukkit.getCurrentTick() + memoryTicks;
        Vector flat = hit.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
        Vector way = flat.lengthSquared() < 0.01 ? new Vector(1, 0, 0) : flat;
        Location at = hit.getLocation().add(0, hit.getHeight() * 0.6, 0);
        if (++currentAttacks < attacksForBonus && !primed) {
            addMark();
            SkillModel.cut(look, at, way, CutthroatBaseSpell.THEME, "crescent", 1.1f, currentAttacks % 2 == 0 ? 0.6f : -0.6f, 4);
            SkillSound.play(at, "cutthroat/hit", 0.4f, 1.1f + 0.15f * currentAttacks);
            return;
        }
        currentAttacks = 0;
        primed = false;
        clearMarks();
        caster.addEnergy(bonusEnergy);
        // Everybody sees the two cuts.
        SkillModel.cut(look, at, way, CutthroatBaseSpell.THEME, "slash", 2.4f, 0.8f, 6);
        SkillModel.cut(look, at, way, CutthroatBaseSpell.THEME, "slash", 2.4f, -0.8f, 6);
        SkillModel.scatter(look, at, way, CutthroatBaseSpell.THEME, "shard", 7, 1.7, 0.6, 0.45f, 8);
        SkillSound.play(at, "cutthroat/deep", 0.9f, 1.15f);
        // The damage is only dealt after the event.
        Bukkit.getScheduler().runTask(Spellbook.getInstance().getImplementer(), () -> Impact.MEDIUM.land(caster, hit, way, null));
        hit.addEffect(caster, bleedEffectData, (int) Spellbook.getGrowingValue(data, caster, hit,
                Attribute.ADVANTAGE_MAGICAL, bleedMinDuration, bleedMaxDuration, "bleed") * 20, 1);
    }
}
