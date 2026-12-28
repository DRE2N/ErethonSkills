package de.erethon.spellbook.spells.warrior.bladeweaver;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import org.bukkit.Location;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Two gates open behind the shoulders of the caster. Every hit calls a blade out of them that flies at the same enemy.
 * In demon form a hit calls a blade out of each gate.
 */
public class BladeGate extends BladeweaverBaseSpell {

    private static final int FLIGHT_TICKS = 4;
    private static final int OPEN_TICKS = 6;
    private static final float GATE_SIZE = 1.3f;

    private final int activeTicks = Math.max(20, data.getInt("activeTicks", 140));
    private final int blades = Math.max(1, data.getInt("blades", 6));
    private final int bladeInterval = Math.max(1, data.getInt("bladeInterval", 5));
    private final double bladePressure = data.getDouble("bladePressure", 8);

    private final ItemDisplay[] gates = new ItemDisplay[2];
    private int left;
    private int lastBlade = -100;
    private int flying;
    private boolean closed;

    public BladeGate(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = activeTicks + OPEN_TICKS;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        left = blades * (isInDemonForm() ? 2 : 1);
        for (int side = 0; side < gates.length; side++) {
            gates[side] = trackVfx(SkillModel.spawn(look, gate(side), THEME, "portal", new Vector3f(0.05f), facingRotation()));
        }
        SkillSound.play(caster, "bladeweaver/call", 0.8f, 1.15f);
        return true;
    }

    /** Behind and above the shoulders, so that the caster never looks through a gate. */
    private Location gate(int side) {
        Vector forward = facing();
        Vector right = new Vector(-forward.getZ(), 0, forward.getX());
        Location at = caster.getLocation().add(forward.multiply(-0.9)).add(right.multiply(side == 0 ? -1.05 : 1.05))
                .add(0, caster.getHeight() + 0.35, 0);
        at.setRotation(0, 0);
        return at;
    }

    /** Where the caster looks, without looking up or down. */
    private Vector facing() {
        double yaw = Math.toRadians(caster.getLocation().getYaw());
        return new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
    }

    private Quaternionf facingRotation() {
        return SkillVfx.projectileRotation(facing());
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (closed) return;
        if (!caster.isValid() || caster.isDead()) {
            endSpell();
            return;
        }
        if (currentTicks >= activeTicks || left <= 0 && flying == 0) {
            close();
            return;
        }
        float grown = Math.min(1, (currentTicks + 1) / (float) OPEN_TICKS);
        for (int side = 0; side < gates.length; side++) {
            SkillVfx.move(gates[side], gate(side));
            SkillModel.pose(gates[side], new Vector3f(), new Vector3f(GATE_SIZE * 0.8f, GATE_SIZE, GATE_SIZE).mul(grown),
                    facingRotation().rotateX(currentTicks * 0.12f), 1);
        }
    }

    @Override
    public double onAttack(LivingEntity target, double damage, PDamageType type) {
        // The blades are hits as well, but they do not call new ones.
        if (!closed && left > 0 && target != caster && currentTicks - lastBlade >= bladeInterval) {
            lastBlade = currentTicks;
            int count = isInDemonForm() ? 2 : 1;
            for (int i = 0; i < count && left > 0; i++) {
                send(target, count == 2 ? i : left % 2);
            }
        }
        return super.onAttack(target, damage, type);
    }

    private void send(LivingEntity target, int side) {
        left--;
        flying++;
        Location from = gate(side);
        Vector way = target.getBoundingBox().getCenter().subtract(from.toVector());
        Quaternionf rotation = SkillVfx.projectileRotation(way);
        ItemDisplay blade = trackVfx(SkillModel.spawn(look, from, THEME, "greatsword", new Vector3f(1.1f), rotation));
        SkillSound.play(from, "bladeweaver/gate_blade", 0.4f, 1f);
        var plugin = Spellbook.getInstance().getImplementer();
        var scheduler = plugin.getServer().getScheduler();
        trackVfxTask(scheduler.runTaskLater(plugin, () ->
                SkillModel.pose(blade, way.toVector3f(), new Vector3f(1.7f), rotation, FLIGHT_TICKS - 1), 1));
        trackVfxTask(scheduler.runTaskLater(plugin, () -> {
            blade.remove();
            flying--;
            arrive(target, way);
        }, FLIGHT_TICKS));
    }

    private void arrive(LivingEntity target, Vector way) {
        if (!target.isValid() || target.isDead() || target.getWorld() != caster.getWorld()
                || !Spellbook.canAttack(caster, target)) return;
        lastBlade = currentTicks;
        if (!hit(target, 1, null)) return;
        BossControl.apply(caster, target, bladePressure);
        Location at = target.getLocation().add(0, target.getHeight() * 0.55, 0);
        SkillModel.scatter(look, at, way, THEME, "shard", 4, 1.4, 0.6, 0.45f, 7);
    }

    private void close() {
        closed = true;
        for (ItemDisplay gate : gates) {
            SkillModel.pose(gate, new Vector3f(), new Vector3f(0.01f), facingRotation().rotateX(2.5f), OPEN_TICKS - 1);
        }
        var plugin = Spellbook.getInstance().getImplementer();
        trackVfxTask(plugin.getServer().getScheduler().runTaskLater(plugin, this::endSpell, OPEN_TICKS));
    }
}
