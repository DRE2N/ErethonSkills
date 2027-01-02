package de.erethon.spellbook.traits.warrior.swordstorm;

import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.papyrus.PDamageType;
import de.erethon.papyrus.combat.CombatSource;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellTrait;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.warrior.swordstorm.SwordstormBaseSpell;
import de.erethon.spellbook.traits.DisciplineTrait;
import de.erethon.spellbook.utils.SpellListeners;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.util.Vector;

/**
 * Quick sword hits in a rhythm of three: each one sounds higher, the third is a storm cut, two cuts at once that hit harder.
 * A perfect block makes the next hits storm cuts right away.
 */
public class SwordstormBasicAttack extends SpellTrait implements Listener {

    private final SkillLook look = SkillLook.of(caster, getClass());

    private static final String RAPID_MELEE_TAG = "papyrus:rapid_melee";
    private final int ragePerAttack = data.getInt("ragePerAttack", 10);
    private final int consecutiveAttacksForBonus = data.getInt("consecutiveAttacksForBonus", 3);
    private final int maxTicksBetweenAttacks = data.getInt("maxTicksBetweenAttacks", 20);
    private final double thirdHitMultiplier = data.getDouble("thirdHitMultiplier", 1.15);
    private final double fallingHitMultiplier = data.getDouble("fallingHitMultiplier", 1.1);
    private final int stormTicks = data.getInt("stormTicks", 60);
    private int stormHits;
    /** They cut from the other side each time. */
    private float tilt = 0.5f;
    private int stormUntil;
    private int consecutiveHits;
    private int lastHitTick;
    private int lastJumpControlTick = Integer.MIN_VALUE / 2;

    public SwordstormBasicAttack(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    @Override
    protected void onAdd() {
        super.onAdd();
        caster.setMaxEnergy(100);
        caster.getTags().add(RAPID_MELEE_TAG);
        SpellListeners.register(this);
    }

    @Override
    protected void onRemove() {
        SpellListeners.unregister(this);
        caster.getTags().remove(RAPID_MELEE_TAG);
        super.onRemove();
    }

    public static SwordstormBasicAttack of(LivingEntity caster) {
        for (SpellTrait trait : caster.getActiveTraits()) {
            if (trait instanceof SwordstormBasicAttack attack) return attack;
        }
        return null;
    }

    /** The next hits are storm cuts. */
    public void openStorm(int hits) {
        stormHits = hits;
        stormUntil = Bukkit.getCurrentTick() + stormTicks;
    }

    private boolean inStorm() {
        return stormHits > 0 && Bukkit.getCurrentTick() <= stormUntil;
    }

    private boolean swordHit(EntityDamageByEntityEvent event) {
        CombatSource source = event.getCombatSource();
        return event.getDamager() == caster && event.getEntity() instanceof LivingEntity target
                && Spellbook.canAttack(caster, target)
                && event.getDamageType() == PDamageType.PHYSICAL
                && source != null && source.type() == CombatSource.Type.BASIC_ATTACK;
    }

    private boolean readyForThird() {
        return consecutiveHits == consecutiveAttacksForBonus - 1
                && Bukkit.getCurrentTick() - lastHitTick <= maxTicksBetweenAttacks;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void resetOnMiss(PlayerInteractEvent event) {
        if (event.getPlayer() != caster || event.getHand() != EquipmentSlot.HAND
                || (event.getAction() != Action.LEFT_CLICK_AIR
                && event.getAction() != Action.LEFT_CLICK_BLOCK)) return;
        // Hecate resolves a ray-traced contact synchronously at NORMAL priority.
        if (lastHitTick != Bukkit.getCurrentTick()) consecutiveHits = 0;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void prepareHit(EntityDamageByEntityEvent event) {
        if (!swordHit(event) || event.getDamage() <= 0) return;
        double multiplier = inStorm() || readyForThird() ? thirdHitMultiplier : 1.0;
        if (caster instanceof Player player && !player.isOnGround()
                && player.getVelocity().getY() < -0.08) multiplier *= fallingHitMultiplier;
        event.setDamage(event.getDamage() * multiplier);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void confirmHit(EntityDamageByEntityEvent event) {
        if (!swordHit(event) || event.getFinalDamage() <= 0) return;
        int tick = Bukkit.getCurrentTick();
        if (tick - lastHitTick > maxTicksBetweenAttacks) consecutiveHits = 0;
        consecutiveHits++;
        lastHitTick = tick;
        caster.addEnergy(ragePerAttack);
        if (caster instanceof Player player && !player.isOnGround()
                && player.getVelocity().getY() < -0.08
                && tick - lastJumpControlTick >= 40
                && BossControl.apply(caster, (LivingEntity) event.getEntity(), 25)) {
            lastJumpControlTick = tick;
        }
        boolean storm = inStorm();
        LivingEntity target = (LivingEntity) event.getEntity();
        if (storm || consecutiveHits >= consecutiveAttacksForBonus) {
            if (storm) stormHits--;
            consecutiveHits = 0;
            caster.addEnergy(10);
            BossControl.apply(caster, (LivingEntity) event.getEntity(), 20);
            Location at = event.getEntity().getLocation().add(0, event.getEntity().getHeight() / 2, 0);
            Vector way = at.toVector().subtract(caster.getEyeLocation().toVector());
            tilt = -tilt;
            SkillModel.cut(look, at, way, SwordstormBaseSpell.THEME, "slash", 2.6f, tilt, 5);
            SkillModel.cut(look, at, way, SwordstormBaseSpell.THEME, "slash", 2.6f, (float) Math.PI - tilt, 5);
            SkillModel.scatter(look, at, way, SwordstormBaseSpell.THEME, "shard", 5, 1.5, 0.7, 0.35f, 7);
            SkillSound.play(at, "swordstorm/third", 0.65f, storm ? 1.1f + 0.12f * stormHits : 1f);
            // After the damage, which the event comes before.
            Bukkit.getScheduler().runTask(Spellbook.getInstance().getImplementer(), () -> {
                if (caster.isValid() && target.getWorld() == caster.getWorld()) Impact.MEDIUM.land(caster, target, way, null);
            });
            SharedRush shared = DisciplineTrait.find(caster, SharedRush.class);
            if (shared != null) shared.thirdHit();
        } else {
            Location at = target.getLocation().add(0, target.getHeight() * 0.6, 0);
            Vector way = at.toVector().subtract(caster.getEyeLocation().toVector());
            SkillModel.cut(look, at, way, SwordstormBaseSpell.THEME, "flare", 1.3f, consecutiveHits % 2 == 0 ? 0.7f : -0.7f, 4);
            SkillSound.playTo(caster, "swordstorm/hit", 0.35f, 0.9f + 0.2f * consecutiveHits);
            BossControl.apply(caster, (LivingEntity) event.getEntity(), 5);
        }
    }
}
