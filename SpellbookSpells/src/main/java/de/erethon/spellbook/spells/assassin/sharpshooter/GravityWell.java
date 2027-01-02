package de.erethon.spellbook.spells.assassin.sharpshooter;

import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.spellbook.combat.SkillField;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.combat.ShotCatcher;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.traits.assassin.sharpshooter.SharpshooterBasicAttack;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;
import java.util.function.ObjDoubleConsumer;

/** The body of a gravity field: a dark ball with turning discs that draws enemies in and can be shot. */
final class GravityWell implements ShotCatcher {

    private static final int TURN_TICKS = 5;

    private final SkillLook look;
    private final LivingEntity owner;
    private final Location center;
    private final double reach;
    private final float size;
    private final ObjDoubleConsumer<LivingEntity> onShot;
    private final ItemDisplay ball;
    private final ItemDisplay halo;
    private final ItemDisplay disc;
    private final ItemDisplay outerDisc;
    private final SkillField field;
    private int age;
    private boolean crushed;

    GravityWell(SkillLook look, LivingEntity owner, Location center, double reach, float size, ObjDoubleConsumer<LivingEntity> onShot) {
        this.look = look;
        this.owner = owner;
        this.center = center.clone();
        this.reach = reach;
        this.size = size;
        this.onShot = onShot;
        // Allies can shoot the ball, so they have to see it.
        halo = SkillModel.spawn(look, center, SharpshooterBasicAttack.THEME, "halo", 0.1f);
        halo.setBillboard(Display.Billboard.CENTER);
        ball = SkillModel.spawn(look.shared(), center, SharpshooterBasicAttack.THEME, "void", 0.1f);
        disc = SkillModel.spawn(look, center, SharpshooterBasicAttack.THEME, "disc", 0.1f);
        outerDisc = SkillModel.spawn(look, center, SharpshooterBasicAttack.THEME, "disc", 0.1f);
        ACTIVE.add(this);
        field = SkillField.open(SkillField.Kind.GRAVITY, owner, SharpshooterBasicAttack.THEME, reach,
                () -> List.of(this.center), target -> { });
    }

    /** Leaves only the ball, for skills that bring a body of their own. */
    void bare() {
        for (ItemDisplay display : List.of(halo, disc, outerDisc)) display.remove();
    }

    /** Leaves the ball and the inner disc, for a field that has a body of its own but should still look like one that pulls. */
    void slim() {
        for (ItemDisplay display : List.of(halo, outerDisc)) display.remove();
    }

    /** Lets the ball vanish into its own middle. */
    void crush(int ticks) {
        crushed = true;
        SkillModel.pose(ball, new Vector3f(), new Vector3f(0.05f), new Quaternionf(), ticks);
    }

    void tick() {
        age++;
        if (!crushed && age % TURN_TICKS == 1) {
            float open = Math.min(1f, (age + TURN_TICKS) / 10f);
            float beat = age / TURN_TICKS % 2 == 0 ? 1 : 1.08f;
            // Always less than half a turn, or the client would take the shorter way back.
            float turn = age * -0.32f;
            SkillModel.pose(ball, new Vector3f(), new Vector3f(size * open * beat), new Quaternionf(), TURN_TICKS);
            SkillModel.pose(halo, new Vector3f(), new Vector3f(size * 3.4f * open * beat), new Quaternionf(), TURN_TICKS);
            SkillModel.pose(disc, new Vector3f(), new Vector3f(size * 3.2f * open),
                    new Quaternionf().rotateX(0.35f).rotateY(turn), TURN_TICKS);
            SkillModel.pose(outerDisc, new Vector3f(), new Vector3f(size * 4.6f * open),
                    new Quaternionf().rotateZ(-0.3f).rotateY(turn * 0.6f), TURN_TICKS);
        }
        if (age % 4 == 0) streak();
    }

    /** Light that falls in from the edge. */
    private void streak() {
        double angle = Math.random() * Math.PI * 2;
        Vector out = new Vector(Math.cos(angle), Math.random() * 0.8 - 0.2, Math.sin(angle)).normalize();
        Quaternionf rotation = SkillVfx.projectileRotation(out.clone().multiply(-1));
        ItemDisplay shard = SkillModel.spawn(look, center.clone().add(out.clone().multiply(reach * 0.9)),
                SharpshooterBasicAttack.THEME, "shard", new Vector3f(0.9f), rotation);
        var plugin = Spellbook.getInstance().getImplementer();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> SkillModel.pose(shard,
                out.clone().multiply(-reach * 0.85).toVector3f(), new Vector3f(0.3f), rotation, 8), 1);
        plugin.getServer().getScheduler().runTaskLater(plugin, shard::remove, 9);
    }

    /** Draws enemies on and above the ground to the middle, faster the further out they are. */
    void pull(double strength, java.util.function.Predicate<LivingEntity> movable) {
        for (LivingEntity target : targets()) {
            if (!movable.test(target)) continue;
            Vector way = center.toVector().subtract(target.getLocation().toVector()).setY(0);
            double distance = way.length();
            if (distance < 0.6) continue;
            double share = Math.min(1, 0.35 + distance / reach);
            Vector current = target.getVelocity();
            Vector next = way.multiply(strength * share / distance);
            Spellbook.push(owner, target, new Vector(current.getX() * 0.5 + next.getX(), current.getY(), current.getZ() * 0.5 + next.getZ()));
        }
    }

    List<LivingEntity> targets() {
        return center.getNearbyLivingEntities(reach, 3, reach).stream()
                .filter(entity -> Spellbook.canAttack(owner, entity)
                        && entity.getLocation().toVector().setY(0).distance(center.toVector().setY(0)) <= reach).toList();
    }

    void close() {
        ACTIVE.remove(this);
        field.close();
        for (ItemDisplay display : List.of(ball, halo, disc, outerDisc)) display.remove();
    }

    double reach() {
        return reach;
    }

    @Override
    public LivingEntity owner() {
        return owner;
    }

    @Override
    public Location center() {
        return center;
    }

    @Override
    public double radius() {
        return Math.max(0.8, size * 0.8);
    }

    @Override
    public void caught(LivingEntity shooter, double charge) {
        onShot.accept(shooter, charge);
    }
}
