package de.erethon.spellbook.spells.warrior.bladeweaver;

import java.util.HashMap;
import de.erethon.spellbook.spells.vfx.Portal;
import de.erethon.papyrus.combat.CombatSource;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellbookSpell;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.Combo;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.vfx.HeldWeapon;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.warrior.HeldBlade;
import de.erethon.spellbook.utils.SpellListeners;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Two gates open ahead on both sides and strike at once. From then on a greatsword comes out of them with every hit and stays
 * stuck in the enemy. Pressing again makes them shake, and a moment later all that are near and in sight are torn out: they hurt again and drag
 * their enemies along, and a full set throws them up. If the time runs out, the gates do it themselves, but weaker. In demon form two come with each hit.
 */
@Controls({Control.PULL, Control.LAUNCH})
public class BladeGate extends BladeweaverBaseSpell implements Recastable, Listener {

    private static final int CLOSE_TICKS = 6;
    private static final int TEAR_TICKS = 5;
    /** Sooner than this the key was pressed twice by accident. */
    private static final int EARLIEST_TEAR = 8;
    private static final float GATE_SIZE = 1.9f;
    private static final double BLADE_SIZE = 0.8;
    /** A blade starts this far from the body. The client still sees it fly, but it arrives with the hit. */
    private static final double RUN_UP = 1.8;
    private static final double LEAP_RANGE = 6;

    private final int activeTicks = Math.max(20, data.getInt("activeTicks", 140));
    private final int blades = Math.max(1, data.getInt("blades", 6));
    private final int bladeInterval = Math.max(1, data.getInt("bladeInterval", 5));
    private final double bladePressure = data.getDouble("bladePressure", 8);
    private final double openReach = data.getDouble("openReach", 4);
    private final double tearRange = data.getDouble("tearRange", 16);
    private final int tearWarnTicks = Math.max(0, data.getInt("tearWarnTicks", 5));
    private final double stickShare = data.getDouble("stickShare", 0.5);
    private final double tearShare = data.getDouble("tearShare", 0.7);
    private final double fullTear = data.getDouble("fullTear", 1.35);
    private final double lateTear = data.getDouble("lateTear", 0.6);
    private final double dragSpeed = data.getDouble("dragSpeed", 1.1);
    private final double tearLaunch = data.getDouble("tearLaunch", 0.7);

    private final Portal[] gates = new Portal[2];
    private final List<Blade> stuck = new ArrayList<>();
    /** Every cast of another skill puts one blade into each enemy, however often it hits. */
    private final Set<String> struckBy = new HashSet<>();
    private ItemStack weapon;
    private World world;
    private int limit;
    private int side;
    private int lastBlade = -100;
    private int tornAt = -1;
    /** When the shaking blades are torn out. */
    private int tearsAt = -1;
    private boolean late;
    private boolean over;

    public BladeGate(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = activeTicks + tearWarnTicks + TEAR_TICKS + CLOSE_TICKS + 2;
    }

    /** @return the open gates of somebody, or null */
    static BladeGate of(LivingEntity caster) {
        for (SpellbookSpell spell : caster.getActiveSpells()) {
            if (spell instanceof BladeGate gate && !gate.over && gate.tornAt < 0) return gate;
        }
        return null;
    }

    boolean marks(LivingEntity enemy) {
        return stuck.stream().anyMatch(blade -> blade.bearer == enemy);
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        weapon = HeldWeapon.of(caster);
        world = caster.getWorld();
        limit = blades * perHit();
        for (int i = 0; i < gates.length; i++) {
            gates[i] = new Portal(look, gate(i), gateWay(i), theme(), GATE_SIZE);
            trackVfx(gates[i].display());
            gates[i].flare();
        }
        SpellListeners.register(this);
        caster.swingMainHand();
        SkillSound.play(caster, "bladeweaver/call", 0.8f, 1.25f);
        openingCross();
        return true;
    }

    private int perHit() {
        return isInDemonForm() ? 2 : 1;
    }

    /** At the edge of the view on both sides, so that the blades cross where the caster looks. */
    private Location gate(int side) {
        Vector forward = facing();
        Vector right = new Vector(-forward.getZ(), 0, forward.getX());
        Location at = caster.getLocation().add(forward.multiply(2.3)).add(right.multiply(side == 0 ? -2.3 : 2.3))
                .add(0, caster.getHeight() * 0.75, 0);
        at.setRotation(0, 0);
        return at;
    }

    /** Both gates look at the place in front of the caster where the blades meet. */
    private Vector gateWay(int side) {
        Vector forward = facing();
        Vector right = new Vector(-forward.getZ(), 0, forward.getX());
        return forward.multiply(0.8).add(right.multiply(side == 0 ? 1 : -1));
    }

    /** The press itself is a blow: both gates strike at whoever stands in front. */
    private void openingCross() {
        LivingEntity first = aimedStep(openReach, 40);
        List<LivingEntity> targets = new ArrayList<>();
        if (first != null) {
            targets.add(first);
            Vector forward = facing();
            enemies(caster.getLocation(), openReach, 2.5).stream()
                    .filter(enemy -> enemy != first && middle(enemy).toVector().subtract(caster.getLocation().toVector()).setY(0).angle(forward) < Math.PI / 4)
                    .min(Comparator.comparingDouble(enemy -> enemy.getLocation().distanceSquared(caster.getLocation()))).ifPresent(targets::add);
        }
        for (int i = 0; i < gates.length; i++) {
            if (targets.isEmpty()) {
                crossAir(i);
                continue;
            }
            LivingEntity target = targets.get(i % targets.size());
            Vector way = middle(target).subtract(gate(i)).toVector();
            if (stick(target, i) && (i == 0 || targets.size() > 1)) impact(target, way, Impact.MEDIUM);
        }
        lastBlade = currentTicks;
    }

    /** Nobody is there, but the blades cut through the air all the same. */
    private void crossAir(int side) {
        Location from = gate(side);
        Vector way = caster.getLocation().add(facing().multiply(3.4)).add(0, caster.getHeight() * 0.5, 0).subtract(from).toVector();
        HeldBlade blade = trackVfx(new HeldBlade(look, from, weapon, theme(), "greatsword", way.clone().normalize().multiply(-1.2), 1, way, 0));
        after(1, () -> blade.pose(way.clone().multiply(0.6), 1.15, way, 0, 3));
        after(6, () -> blade.pose(way.clone().normalize().multiply(-1), 0.1, way, 0, 4));
        blade.removeAfter(11);
    }

    /* Hits */

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (tornAt >= 0 || tearsAt >= 0 || over || event.getDamager() != caster || event.getFinalDamage() <= 0
                || !(event.getEntity() instanceof LivingEntity target) || !Spellbook.canAttack(caster, target)) return;
        CombatSource source = event.getCombatSource();
        if (source == null) return;
        if (source.type() == CombatSource.Type.BASIC_ATTACK) {
            if (currentTicks - lastBlade < bladeInterval) return;
            lastBlade = currentTicks;
        } else if (source.type() != CombatSource.Type.SPELL || source.castId() == null || source.castId().equals(getUuid())
                || !struckBy.add(source.castId() + "/" + target.getUniqueId())) {
            return;
        }
        // The damage of the hit itself is only dealt after the event.
        Bukkit.getScheduler().runTask(Spellbook.getInstance().getImplementer(), () -> {
            for (int i = 0; i < perHit(); i++) stick(target, side++ % 2);
        });
    }

    /** @return whether a blade went in */
    private boolean stick(LivingEntity target, int side) {
        if (tornAt >= 0 || tearsAt >= 0 || over || stuck.size() >= limit || !target.isValid() || target.isDead() || target.getWorld() != caster.getWorld()
                || !hit(target, stickShare, null)) return false;
        BossControl.apply(caster, target, bladePressure);
        Location from = gate(side);
        stuck.add(new Blade(target, from));
        gates[side].flare();
        SkillModel.flash(look, from, middle(target).toVector(), theme(), "beam_glow", 0.9f, 5);
        SkillModel.scatter(look, middle(target), middle(target).subtract(from).toVector(), theme(), "shard", 3, 1.3, 0.6, 0.4f, 6);
        SkillSound.play(target, "bladeweaver/gate_blade", 0.5f, 1);
        // An octave from the first blade to the last, so that the count can be heard.
        SkillSound.playTo(caster, "bladeweaver/gate_blade", 0.7f, 0.8f * (float) Math.pow(2, stuck.size() / (double) limit));
        if (stuck.size() == limit) {
            SkillSound.playTo(caster, "bladeweaver/ready", 1, 1.2f);
            for (Portal gate : gates) gate.heat();
            for (int i = 0; i < gates.length; i++) SkillModel.ring(look, gate(i), facing(), theme(), 0.8f, 3, 8);
        }
        return true;
    }

    /* The second press */

    @Override
    public boolean recast() {
        if (tornAt >= 0 || over) return false;
        if (tearsAt >= 0 || currentTicks < EARLIEST_TEAR || stuck.isEmpty()) return true;
        Combo.note(caster, getClass());
        loosen(false);
        return true;
    }

    @Override
    public Recast recastState() {
        if (tornAt >= 0 || tearsAt >= 0 || over) return Recast.OVER;
        return currentTicks >= EARLIEST_TEAR && !stuck.isEmpty() ? Recast.READY : Recast.SOON;
    }

    /**
     * The blades shake and light up before they are torn out, so that everyone who carries one can get away or dodge.
     *
     * @param late whether nobody pressed in time
     */
    private void loosen(boolean late) {
        this.late = late;
        tearsAt = currentTicks + tearWarnTicks;
        keepAliveTicks = tearsAt + TEAR_TICKS + CLOSE_TICKS + 2;
        for (Portal gate : gates) gate.heat();
        Set<LivingEntity> warned = new HashSet<>();
        for (Blade blade : stuck) {
            if (!blade.isHeld()) continue;
            blade.glow();
            if (!warned.add(blade.bearer)) continue;
            SkillModel.ring(look, middle(blade.bearer), new Vector(0, 1, 0), theme(), 3.2f, 0.8f, tearWarnTicks + 1);
            SkillSound.play(blade.bearer, "bladeweaver/chains", 0.9f, 1.5f);
        }
        if (tearWarnTicks == 0) tear();
    }

    private boolean isInReach(LivingEntity bearer) {
        return bearer.getLocation().distance(caster.getLocation()) <= tearRange + bearer.getWidth() / 2 && caster.hasLineOfSight(bearer);
    }

    private void tear() {
        tornAt = currentTicks;
        keepAliveTicks = tornAt + TEAR_TICKS + CLOSE_TICKS + 1;
        Map<LivingEntity, Integer> bearers = new LinkedHashMap<>();
        Set<LivingEntity> between = new HashSet<>();
        Map<LivingEntity, Boolean> inReach = new HashMap<>();
        int torn = 0;
        for (Blade blade : stuck) {
            if (!blade.isHeld()) continue;
            if (!inReach.computeIfAbsent(blade.bearer, this::isInReach)) {
                blade.fallOut();
                continue;
            }
            torn++;
            bearers.merge(blade.bearer, 1, Integer::sum);
            between.addAll(blade.fly());
        }
        boolean full = !late && torn >= limit;
        between.removeAll(bearers.keySet());
        stuck.clear();
        for (Portal gate : gates) gate.swallow();
        caster.swingMainHand();
        SkillSound.play(caster, "bladeweaver/yank", 1.1f, full ? 0.8f : 1.1f);
        if (!bearers.isEmpty()) SkillSound.play(caster, full ? "bladeweaver/impact" : "bladeweaver/finisher", full ? 1.4f : 0.9f, full ? 1 : 1.15f);

        bearers.forEach((target, count) -> tearFrom(target, count, full));
        for (LivingEntity target : between) {
            if (!hit(target, tearShare, null)) continue;
            showHit(target, toward(target), 0.8f, Impact.LIGHT);
        }
    }

    private void tearFrom(LivingEntity target, int count, boolean full) {
        double factor = count * tearShare * (full ? fullTear : late ? lateTear : 1) * finisher(target);
        if (!hit(target, factor, null)) return;
        Vector way = toward(target);
        Impact impact = full ? Impact.HUGE : late || count < 3 ? Impact.MEDIUM : Impact.HEAVY;
        showHit(target, way.clone().setY(full ? 0.8 : 0.2), full ? 1.9f : 0.9f + 0.1f * count, impact);
        double distance = target.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0).length();
        double speed = Math.clamp((distance - 1.8) * 0.3, 0, dragSpeed) * (target instanceof Player ? 0.6 : 1);
        if (full) {
            SkillModel.scatter(look, middle(target), new Vector(0, 1, 0), theme(), "shard", 10, 2.6, 0.7, 0.7f, 10);
            launch(target, way.multiply(Math.min(speed, 0.45)), tearLaunch, bladePressure * count);
            return;
        }
        if (BossControl.apply(caster, target, bladePressure * count)) return;
        boolean flies = openings().isAirborne(target);
        Spellbook.push(caster, target, way.multiply(speed).setY(flies ? Math.max(0.3, target.getVelocity().getY()) : 0.2));
    }

    /** The level way from an enemy to the caster. */
    private Vector toward(LivingEntity target) {
        Vector way = caster.getLocation().toVector().subtract(target.getLocation().toVector()).setY(0);
        return way.lengthSquared() < 0.01 ? facing().multiply(-1) : way.normalize();
    }

    /* Life */

    @Override
    protected void onTick() {
        super.onTick();
        if (!caster.isValid() || caster.isDead() || caster.getWorld() != world) {
            endSpell();
            return;
        }
        if (tornAt >= 0) {
            for (Portal gate : gates) {
                if (currentTicks < tornAt + TEAR_TICKS) gate.tick();
                else if (currentTicks == tornAt + TEAR_TICKS) gate.close();
            }
            return;
        }
        List.copyOf(stuck).forEach(Blade::tick);
        if (tearsAt >= 0 && currentTicks >= tearsAt) {
            tear();
            return;
        }
        if (tearsAt < 0 && (currentTicks >= activeTicks || !(caster instanceof Player) && stuck.size() >= limit)) loosen(caster instanceof Player);
        if (tornAt >= 0) return;
        for (int i = 0; i < gates.length; i++) {
            gates[i].recolour(theme());
            gates[i].tick(gate(i), gateWay(i));
        }
    }

    @Override
    protected void cleanup() {
        over = true;
        SpellListeners.unregister(this);
        stuck.clear();
        super.cleanup();
    }

    /** A greatsword in the body of an enemy. */
    private class Blade {

        private LivingEntity bearer;
        private HeldBlade model;
        private Vector way;
        private float yaw;

        Blade(LivingEntity bearer, Location from) {
            enter(bearer, from);
        }

        private void enter(LivingEntity into, Location from) {
            ThreadLocalRandom random = ThreadLocalRandom.current();
            bearer = into;
            yaw = into.getLocation().getYaw();
            way = middle(into).subtract(from).toVector().setY(0);
            if (way.lengthSquared() < 0.01) way = facing();
            // Each one sits differently, or six of them would look like one.
            way.normalize().rotateAroundY(random.nextDouble(-0.5, 0.5)).setY(random.nextDouble(-0.75, -0.05)).normalize();
            if (model != null) model.remove();
            HeldBlade next = trackVfx(new HeldBlade(look, middle(into), weapon, theme(), "greatsword", new Vector(), BLADE_SIZE, way, 0));
            next.pose(rest().subtract(way.clone().multiply(RUN_UP)), BLADE_SIZE, way, 0, 0);
            model = next;
            after(1, () -> next.pose(rest(), BLADE_SIZE, way, 0, 2));
        }

        /** The tip is in the body and the hilt looks out of it. */
        private Vector rest() {
            return way.clone().multiply(-HeldBlade.TIP * BLADE_SIZE * 0.85 - Math.max(0, bearer.getWidth() / 2 - 0.3));
        }

        boolean isHeld() {
            return bearer.isValid() && !bearer.isDead() && bearer.getWorld() == caster.getWorld();
        }

        void tick() {
            if (!isHeld()) {
                leap();
                return;
            }
            model.move(middle(bearer));
            if (tearsAt >= 0) {
                shake();
                return;
            }
            float turned = Location.normalizeYaw(bearer.getLocation().getYaw() - yaw);
            if (Math.abs(turned) < 4) return;
            yaw += turned;
            way.rotateAroundY(-Math.toRadians(turned));
            model.pose(rest(), BLADE_SIZE, way, 0, 2);
        }

        /** Light runs along the blade to the hilt. */
        private void glow() {
            Location tip = middle(bearer);
            SkillModel.flash(look, tip, tip.toVector().subtract(way.clone().multiply(HeldBlade.TIP * 1.4)), theme(), "beam_glow", 1.1f, tearWarnTicks + 2);
        }

        private void shake() {
            double out = 0.06 * (currentTicks - tearsAt + tearWarnTicks);
            Vector side = new Vector(-way.getZ(), 0, way.getX()).multiply(currentTicks % 2 == 0 ? 0.09 : -0.09);
            model.pose(rest().subtract(way.clone().multiply(out)).add(side), BLADE_SIZE * 1.1, way, 0, 1);
        }

        /** The gates are too far away, or something is in between. */
        private void fallOut() {
            model.pose(rest().setY(-bearer.getHeight() * 0.5), BLADE_SIZE * 0.8, new Vector(0, -1, 0).add(way.clone().multiply(0.3)), 0, TEAR_TICKS);
            model.removeAfter(TEAR_TICKS + 2);
        }

        /** Out of somebody who fell it goes on into the next one, or back to the gate, which can send it again. */
        private void leap() {
            Location from = bearer.getLocation().add(0, 1, 0);
            LivingEntity next = tearsAt >= 0 || from.getWorld() != caster.getWorld() ? null : enemies(from, LEAP_RANGE, 3).stream()
                    .filter(enemy -> !enemy.isDead() && enemy.hasLineOfSight(from))
                    .min(Comparator.comparingDouble(enemy -> enemy.getLocation().distanceSquared(from))).orElse(null);
            if (next == null) {
                stuck.remove(this);
                model.remove();
                return;
            }
            SkillModel.flash(look, from, middle(next).toVector(), theme(), "beam_glow", 0.7f, 5);
            SkillSound.play(next, "bladeweaver/gate_blade", 0.5f, 1.2f);
            enter(next, from);
        }

        /** Goes back to the nearer gate, hilt first. @return everyone it passes */
        private List<LivingEntity> fly() {
            Location start = middle(bearer);
            Location left = gate(0), right = gate(1);
            Location end = left.distanceSquared(start) < right.distanceSquared(start) ? left : right;
            Vector back = end.toVector().subtract(start.toVector());
            SkillModel.flash(look, start, end.toVector(), theme(), "beam_twist", 0.8f, TEAR_TICKS + 2);
            SkillModel.scatter(look, start, back, theme(), "shard", 3, 1.8, 0.5, 0.5f, 7);
            model.pose(back, BLADE_SIZE * 1.2, back.lengthSquared() < 0.01 ? way : back.clone().multiply(-1), 0, TEAR_TICKS);
            model.removeAfter(TEAR_TICKS + 1);
            double length = back.length();
            if (length < 0.1) return List.of();
            return new ArrayList<>(world.getNearbyLivingEntities(start, length, enemy -> enemy != caster && enemy != bearer && Spellbook.canAttack(caster, enemy)
                    && enemy.getBoundingBox().expand(0.4).rayTrace(start.toVector(), back, length) != null));
        }
    }
}
