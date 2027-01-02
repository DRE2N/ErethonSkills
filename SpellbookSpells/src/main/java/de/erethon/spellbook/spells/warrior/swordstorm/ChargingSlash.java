package de.erethon.spellbook.spells.warrior.swordstorm;

import org.joml.Quaternionf;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.spells.warrior.HeldBlade;
import de.erethon.spellbook.spells.vfx.DashLine;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.Combo;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.vfx.HeldWeapon;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.traits.DisciplineTrait;
import de.erethon.spellbook.traits.warrior.swordstorm.EchoingSlash;
import de.erethon.spellbook.traits.warrior.swordstorm.Slipstream;
import de.erethon.spellbook.traits.warrior.swordstorm.StormRun;
import de.erethon.spellbook.traits.warrior.swordstorm.WideSweep;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Runs through everyone in line with the sword ahead and ends behind them. Out of a sprint it goes further and cuts much
 * deeper, and a single enemy is not passed: it ends in front of them with its full weight. Every enemy on the way brings the skill back sooner.
 */
public class ChargingSlash extends SwordstormBaseSpell implements Recastable {

    private static final int MAX_TARGETS = 5;
    private static final int LONGEST_RUN = 9;
    private static final int DRAG_LINES = 4;
    private static final double LINE_HEIGHT = 1;
    private static final double BLADE_SIZE = 1.1;
    /** Where the bright edge of the cut at the end is. */
    private static final double SWEEP_HEAD = -1.1;

    private final double range = data.getDouble("range", 4.5);
    private final double laneHalfWidth = data.getDouble("laneHalfWidth", 0.8);
    private final double runSpeed = Math.max(0.4, data.getDouble("runSpeed", 1.35));
    private final double sprintReach = data.getDouble("sprintReach", 2);
    private final double cooldownPerHit = data.getDouble("cooldownPerHit", 1);
    private final double haltDistance = data.getDouble("haltDistance", 1);

    private final Set<UUID> struck = new HashSet<>();
    private ItemStack weapon;
    private boolean sprinting;
    private boolean strong;
    private boolean running;
    private int since;
    private int hits;
    private Location origin;
    private Vector last;
    private Vector way;
    private double length;
    /** Where a run that stops in front of a single enemy would end otherwise. */
    private double passing;
    private boolean halting;
    private double factor = 1;
    private DashLine line;
    /** The sword in front during a run, or null if the caster holds none. */
    private HeldBlade blade;
    /** The cut at the end of a run comes from the other side each time. */
    private boolean fromLeft;
    private EchoingSlash echo;
    private StormRun storm;
    /** Runs that can still be pressed. */
    private int runsLeft;

    public ChargingSlash(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        tickInterval = 0;
        keepAliveTicks = 200;
    }

    @Override
    public boolean isActing() {
        return running;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        weapon = HeldWeapon.of(caster);
        sprinting = caster instanceof Player player && player.isSprinting();
        Slipstream slipstream = sprinting ? DisciplineTrait.find(caster, Slipstream.class) : null;
        // The wind of the sprint goes to the allies instead of the blade.
        strong = sprinting && slipstream == null;
        if (slipstream != null) slipstream.open(caster.getLocation(), facing());
        SkillSound.play(caster, strong ? "swordstorm/storm" : "swordstorm/slash", 1f, strong ? 1.1f : 1.15f);

        WideSweep sweep = DisciplineTrait.find(caster, WideSweep.class);
        if (sweep != null) {
            sweep(sweep);
            return true;
        }
        echo = DisciplineTrait.find(caster, EchoingSlash.class);
        storm = DisciplineTrait.find(caster, StormRun.class);
        if (echo != null) factor = echo.firstHit();
        if (storm != null) {
            factor = storm.factor();
            runsLeft = storm.runs();
        }
        run();
        return true;
    }

    /* The run */

    private void run() {
        running = true;
        since = 0;
        struck.clear();
        origin = caster.getLocation();
        last = origin.toVector();
        double reach = range + (sprinting ? sprintReach : 0);
        way = helped(facing(), reach);
        // It ends behind the last enemy, if there is one near the end.
        List<LivingEntity> ahead = inLane(origin, way, reach);
        length = ahead.stream()
                .mapToDouble(enemy -> enemy.getLocation().toVector().subtract(last).setY(0).length() + enemy.getWidth() / 2 + 1.3)
                .max().stream().map(end -> Math.max(end, reach * 0.75)).findFirst().orElse(reach);
        passing = length;
        // With Storm Run the next run starts behind them.
        halting = strong && storm == null && ahead.size() == 1;
        if (halting) {
            LivingEntity only = ahead.getFirst();
            length = Math.max(0, only.getLocation().toVector().subtract(last).setY(0).length() - only.getWidth() / 2 - haltDistance);
        }
        caster.swingMainHand();
        SkillModel.ring(look, origin.clone().add(0, 1, 0).add(way), way, THEME, 0.4f, strong ? 3.4f : 2.2f, 8);
        if (echo != null) echo.leave(origin, weapon);

        // Whoever sneaks or hangs on something lets the cut go alone.
        if (caster instanceof Player player && (player.isSneaking() || player.isInsideVehicle())) {
            strikeLane(origin, way, reach, factor);
            SkillModel.cut(look, origin.clone().add(0, 1.1, 0).add(way.clone().multiply(reach * 0.5)), way, THEME, "crescent", (float) reach, 1.2f, 7);
            stop();
            return;
        }
        line = new DashLine(look, caster.getWorld(), last.clone().add(new Vector(0, LINE_HEIGHT, 0)), way, THEME, strong ? 1.5f : 0.9f);
        if (weapon != null) blade = trackVfx(new HeldBlade(look, grip(), weapon, THEME, "shard", BLADE_SIZE, way, 0));
        move();
        strikeAlong(last);
    }

    /** At the right hand, so that the view stays free. */
    private Location grip() {
        Location at = caster.getLocation().add(way.clone().multiply(0.5)).add(-way.getZ() * 0.45, LINE_HEIGHT * 0.9, way.getX() * 0.45);
        at.setRotation(0, 0);
        return at;
    }

    private void move() {
        double left = length - caster.getLocation().toVector().subtract(origin.toVector()).setY(0).length();
        caster.setVelocity(way.clone().multiply(Math.min(runSpeed, left + 0.3)).setY(Math.max(climb(way), Math.min(0.06, caster.getVelocity().getY()))));
    }

    @Override
    protected void onTick() {
        super.onTick();
        since++;
        if (!running) {
            if (storm == null || runsLeft <= 0 || since > storm.window()) endSpell();
            return;
        }
        if (halting && caster instanceof Player player && player.isSneaking()) {
            halting = false;
            length = passing;
        }
        Vector position = caster.getLocation().toVector();
        boolean blocked = since > 3 && position.distanceSquared(last) < 0.01;
        line.draw(position.clone().add(new Vector(0, LINE_HEIGHT, 0)));
        if (blade != null) blade.move(grip());
        strikeAlong(position);
        last = position;
        if (blocked || since >= LONGEST_RUN || position.clone().subtract(origin.toVector()).setY(0).length() >= length) {
            stop();
            return;
        }
        move();
    }

    /** The run ends with a level cut ahead. */
    private void cutThrough() {
        Location at = caster.getLocation().add(way.clone().multiply(0.4)).add(0, LINE_HEIGHT, 0);
        SkillModel.cut(look, at, way, THEME, "sweep", strong ? 4.6f : 3.4f, fromLeft ? 0 : (float) Math.PI, 7);
        if (weapon != null) {
            at.setRotation(0, 0);
            Quaternionf cut = SkillVfx.projectileRotation(way).rotateX(fromLeft ? 0 : (float) Math.PI);
            HeldBlade sword = new HeldBlade(look, at, weapon, THEME, "shard", 0.01, way, 0);
            sword.ride(new Quaternionf(cut).rotateY(0.7f), SWEEP_HEAD, 0.6, BLADE_SIZE, 0);
            after(1, () -> sword.ride(new Quaternionf(cut).rotateY(-0.7f), SWEEP_HEAD, 0.6, BLADE_SIZE, 4));
            sword.removeAfter(7);
        }
        fromLeft = !fromLeft;
    }

    private void endLine() {
        if (line != null) line.fade(6);
        line = null;
        if (blade != null) blade.remove();
        blade = null;
    }

    private void stop() {
        running = false;
        since = 0;
        if (line != null) cutThrough();
        endLine();
        // A sprint goes on, everybody else stands.
        if (!(caster instanceof Player player) || !player.isSneaking()) {
            caster.setVelocity(way.clone().multiply(sprinting && !halting ? 0.45 : 0.15).setY(caster.getVelocity().getY()));
            if (sprinting && caster instanceof Player player) player.setSprinting(true);
        }
        if (echo != null) {
            echo.echo(origin, this::strikeLane);
        }
        if (storm != null && runsLeft > 0) SkillSound.playTo(caster, "swordstorm/ready", 0.5f, 1.2f);
    }

    /* Storm Run */

    @Override
    public boolean recast() {
        if (storm == null || runsLeft <= 0) return false;
        if (running) return true;
        runsLeft--;
        Combo.note(caster, getClass());
        SkillSound.play(caster, "swordstorm/slash", 1f, 1.5f - 0.15f * runsLeft);
        run();
        return true;
    }

    @Override
    public Recast recastState() {
        if (storm == null || runsLeft <= 0) return Recast.OVER;
        return running ? Recast.SOON : Recast.READY;
    }

    /* Wide Sweep */

    private void sweep(WideSweep sweep) {
        Vector forward = facing();
        Location at = caster.getLocation();
        caster.swingMainHand();
        stride(forward, 0.3);
        telegraphCone(at, sweep.range(), sweep.angle(), forward).strike(8).show();
        showSweep(at.clone().add(0, 0.9, 0), forward, sweep.range(), sweep.angle());
        int left = sweep.targets();
        for (LivingEntity enemy : inCone(at, forward, sweep.range(), sweep.angle())) {
            if (left-- == 0) break;
            if (!strike(enemy, forward, sweep.factor())) continue;
            sweep.gather(enemy, at, forward);
        }
    }

    /** A wide cut from right to left, and wind from its edge to where everybody is dragged. */
    private void showSweep(Location middle, Vector forward, double reach, double angle) {
        SkillModel.cut(look, middle, forward, THEME, "sweep", (float) reach * 2, (float) Math.PI, 8);
        Vector goal = forward.clone().multiply(1.9);
        for (int i = 0; i < DRAG_LINES; i++) {
            Vector edge = forward.clone().rotateAroundY(Math.toRadians(angle * (i / (DRAG_LINES - 1.0) - 0.5))).multiply(reach);
            SkillModel.fly(look, middle.clone().add(edge), goal.clone().subtract(edge).multiply(0.8), THEME, "shard", 1.3f, 0.3f, 7);
        }
    }

    @Override
    protected void cleanup() {
        endLine();
        super.cleanup();
    }

    /* Hits */

    private void strikeAlong(Vector position) {
        BoundingBox lane = BoundingBox.of(last, position.clone().add(way.clone().multiply(1.2))).expand(laneHalfWidth, 0, laneHalfWidth)
                .expand(0, 0.4, 0, 0, 2, 0);
        for (LivingEntity enemy : caster.getWorld().getNearbyLivingEntities(caster.getLocation(), runSpeed + 3)) {
            if (struck.size() >= MAX_TARGETS) return;
            if (!Spellbook.canAttack(caster, enemy) || !enemy.getBoundingBox().overlaps(lane) || !struck.add(enemy.getUniqueId())) continue;
            strike(enemy, way, factor);
        }
    }

    private void strikeLane(Location from, Vector direction, double reach, double share) {
        if (!caster.isValid() || caster.isDead() || caster.getWorld() != from.getWorld()) return;
        inLane(from, direction, reach).stream().limit(MAX_TARGETS).forEach(enemy -> strike(enemy, direction, share));
    }

    private boolean strike(LivingEntity enemy, Vector direction, double share) {
        double damage = share * Spellbook.getVariedAttributeBasedDamage(data, caster, enemy, true,
                Attribute.ADVANTAGE_PHYSICAL, strong ? "sprintingDamage" : "normalDamage");
        double before = enemy.getHealth() + enemy.getAbsorptionAmount();
        CombatSourceContext.runSpell(this, () -> enemy.damage(damage, caster, PDamageType.PHYSICAL));
        if (enemy.getHealth() + enemy.getAbsorptionAmount() >= before) return false;
        BossControl.apply(caster, enemy, strong ? 35 : 25);
        // A body that is already past them would only feel a stop as a hitch.
        showHit(enemy, direction, halting ? 1.6f : strong ? 1.4f : 1, halting ? Impact.HEAVY : strong ? Impact.MEDIUM : Impact.LIGHT);
        SkillSound.play(enemy, "swordstorm/hit", 0.9f, strong ? 0.9f : 1.1f);
        if (hits++ < MAX_TARGETS) {
            hasten(caster, data, Math.round(cooldownPerHit * 1000));
            SkillSound.playTo(caster, "swordstorm/ready", 0.4f, 1 + 0.15f * hits);
        }
        return true;
    }

    private List<LivingEntity> inLane(Location from, Vector direction, double reach) {
        return enemies(from, reach, 2.5).stream().filter(enemy -> {
            Vector offset = enemy.getLocation().toVector().subtract(from.toVector()).setY(0);
            double forward = offset.dot(direction);
            double side = offset.clone().subtract(direction.clone().multiply(forward)).length();
            return forward > 0 && forward <= reach + enemy.getWidth() / 2 && side <= laneHalfWidth + enemy.getWidth() / 2 && caster.hasLineOfSight(enemy);
        }).sorted(Comparator.comparingDouble(enemy -> enemy.getLocation().distanceSquared(from))).toList();
    }

    private List<LivingEntity> inCone(Location from, Vector direction, double reach, double angle) {
        double least = Math.cos(Math.toRadians(angle / 2));
        return enemies(from, reach, 2.5).stream().filter(enemy -> {
            Vector offset = enemy.getLocation().toVector().subtract(from.toVector()).setY(0);
            double distance = offset.length();
            return (distance < 0.8 || offset.dot(direction) / distance >= least) && caster.hasLineOfSight(enemy);
        }).sorted(Comparator.comparingDouble(enemy -> enemy.getLocation().distanceSquared(from))).toList();
    }
}
