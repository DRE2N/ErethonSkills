package de.erethon.spellbook.spells.paladin.inquisitor;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.vfx.SkillChain;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A trial: spears close a circle and chain everyone inside. Judgement they gather until the great spear falls makes the
 * verdict heavier. A dash that gets far enough tears the chain.
 */
@Controls({Control.PULL, Control.LAUNCH})
public class JudgementOfGod extends InquisitorBaseSpell {

    private static final int SPEARS = 8;
    private static final int RISE = 6;

    private final double range = data.getDouble("range", 18);
    public double radius = data.getDouble("radius", 6);
    public double markBonusPerStack = data.getDouble("markBonusPerStack", 0.3);
    private final int warmupTicks = Math.max(20, data.getInt("warmupTicks", 50));
    private final int maxTargets = data.getInt("maxTargets", 8);
    private final double breakDistance = data.getDouble("breakDistance", 3);
    private final Set<LivingEntity> bosses = new HashSet<>();
    private final Map<LivingEntity, SkillChain> chained = new HashMap<>();
    private final List<ItemDisplay> spears = new ArrayList<>();
    private Location center;
    private ItemDisplay verdict;
    private Telegraph area;
    private boolean resolved;

    public JudgementOfGod(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = warmupTicks + 25;
    }

    @Override
    protected int castTicks() {
        return warmupTicks;
    }

    @Override
    protected boolean onPrecast() {
        if (!super.onPrecast()) return false;
        LivingEntity enemy = aimed(range, 12);
        if (enemy != null) {
            center = enemy.getLocation();
        } else {
            Location eye = caster.getEyeLocation();
            RayTraceResult block = eye.getWorld().rayTraceBlocks(eye, eye.getDirection(), range, FluidCollisionMode.NEVER, true);
            center = block == null ? eye.clone().add(eye.getDirection().multiply(range)) : block.getHitPosition().toLocation(eye.getWorld());
        }
        Location ground = floor(center);
        if (ground != null) center = ground.clone();
        center.setRotation(0, 0);
        return true;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        area = telegraphCircle(center, radius).volume(TelegraphVolume.SWORD).charge(warmupTicks).show();
        for (int i = 0; i < SPEARS; i++) {
            spears.add(trackVfx(SkillModel.spawn(look, post(i).add(0, 6, 0), THEME, "spear", new Vector3f(3.4f), down())));
        }
        verdict = trackVfx(SkillModel.spawn(look, center.clone().add(0, 13, 0), THEME, "spear", new Vector3f(0.5f), down()));
        SkillSound.play(center, "inquisitor/trial", 1.8f, 1f);
        caster.swingMainHand();
        return true;
    }

    private static Quaternionf down() {
        return SkillVfx.projectileRotation(new Vector(0, -1, 0));
    }

    private Location post(int index) {
        double angle = Math.PI * 2 * index / SPEARS;
        return center.clone().add(Math.cos(angle) * radius, 1.3, Math.sin(angle) * radius);
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (area == null) return;
        if (resolved) {
            fade();
            return;
        }
        if (!caster.isValid() || caster.isDead() || caster.getWorld() != center.getWorld()) {
            endSpell();
            return;
        }
        if (currentTicks <= RISE) {
            double high = 6 * (1 - currentTicks / (double) RISE);
            for (int i = 0; i < SPEARS; i++) SkillVfx.move(spears.get(i), post(i).add(0, high, 0));
            if (currentTicks == RISE) chain();
        }
        float done = currentTicks / (float) warmupTicks;
        // The great spear hangs over the trial, trembles and drops in the last moment.
        double drop = Math.max(0, (done - 0.88) / 0.12);
        double tremble = done > 0.6 ? Math.sin(currentTicks * 2.1) * 0.08 : 0;
        SkillVfx.move(verdict, center.clone().add(tremble, 13 - 8.5 * drop * drop, tremble));
        float size = Math.min(1, currentTicks / 14f) * 9f;
        SkillModel.pose(verdict, new Vector3f(), new Vector3f(Math.max(0.5f, size)), down().rotateX(currentTicks * 0.04f), 1);
        hold();
        if (currentTicks == warmupTicks / 2) {
            chained.keySet().forEach(enemy -> judge(enemy, 1));
            SkillModel.ring(look, center.clone().add(0, 0.4, 0), new Vector(0, 1, 0), THEME, (float) radius * 2, 1f, 12);
        }
        if (currentTicks % 10 == 0) SkillSound.play(center, "inquisitor/toll", 0.8f, 0.8f + 0.4f * done);
        if (currentTicks >= warmupTicks) strike();
    }

    private void chain() {
        for (LivingEntity enemy : enemies(center, radius, 4)) {
            if (chained.size() >= maxTargets) break;
            chained.put(enemy, new SkillChain(look, center.getWorld(), THEME, 1.8f, this::trackVfx));
            judge(enemy, 1);
            if (BossControl.apply(caster, enemy, 10)) bosses.add(enemy);
        }
        if (!chained.isEmpty()) SkillSound.play(center, "inquisitor/chains", 1.3f, 1f);
        SkillModel.ring(look, center.clone().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, (float) radius * 2.4f, (float) radius * 1.8f, 9);
    }

    private void hold() {
        chained.entrySet().removeIf(entry -> {
            LivingEntity enemy = entry.getKey();
            Vector out = enemy.getLocation().toVector().subtract(center.toVector());
            double distance = out.clone().setY(0).length();
            if (!enemy.isValid() || enemy.isDead() || enemy.getWorld() != center.getWorld() || distance > radius + breakDistance) {
                entry.getValue().remove();
                if (enemy.isValid()) {
                    SkillModel.scatter(look, middle(enemy), null, THEME, "shard", 8, 1.6, 1, 0.4f, 8);
                    SkillSound.play(enemy, "inquisitor/hit", 0.9f, 1.4f);
                }
                return true;
            }
            entry.getValue().span(nearestPost(enemy).toVector(), middle(enemy).toVector());
            if (distance > radius - 0.8 && !bosses.contains(enemy)) {
                double pull = Math.min(0.5, (distance - radius + 1) * 0.35) * (enemy instanceof Player ? 0.6 : 1);
                Spellbook.push(caster, enemy, enemy.getVelocity().add(out.setY(0).normalize().multiply(-pull)));
            }
            return false;
        });
    }

    private Location nearestPost(LivingEntity enemy) {
        Location best = post(0);
        for (int i = 1; i < SPEARS; i++) {
            Location post = post(i);
            if (post.distanceSquared(enemy.getLocation()) < best.distanceSquared(enemy.getLocation())) best = post;
        }
        return best.add(0, 0.6, 0);
    }

    private void strike() {
        resolved = true;
        chained.values().forEach(SkillChain::remove);
        Location middle = center.clone().add(0, 1, 0);
        float size = (float) radius * 2;
        SkillModel.flash(look, center, center.toVector().add(new Vector(0, 24, 0)), THEME, "beam", 5f, 14);
        SkillModel.pop(look, middle, THEME, "shell", 1f, size * 1.15f, 10);
        SkillModel.ring(look, center.clone().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, 1f, size * 1.5f, 13);
        SkillModel.ring(look, center.clone().add(0, 1.8, 0), new Vector(0, 1, 0), THEME, 1f, size, 10);
        SkillModel.scatter(look, middle, new Vector(0, 1, 0), THEME, "shard", 26, radius, 1.2, 1.1f, 15);
        SkillSound.play(center, "inquisitor/god", 2f, 1f);
        HashSet<LivingEntity> struck = new HashSet<>();
        for (LivingEntity enemy : enemies(center, radius, 5)) {
            if (struck.size() >= maxTargets) break;
            int stacks = Math.min(MOST_JUDGEMENT, judgement(enemy));
            if (!lightHit(enemy, 1 + markBonusPerStack * stacks)) continue;
            spendJudgement(enemy);
            struck.add(enemy);
            showHit(enemy, new Vector(0, 1, 0), 1.6f);
            if (!BossControl.apply(caster, enemy, 20 + 15 * stacks)) {
                Spellbook.push(caster, enemy, new Vector(0, enemy instanceof Player ? 0.3 : 0.55, 0));
            }
        }
        if (!struck.isEmpty()) triggerTraits(struck);
    }

    private void fade() {
        int since = currentTicks - warmupTicks;
        if (since != 10) return;
        SkillModel.pose(verdict, new Vector3f(), new Vector3f(9, 0.02f, 0.02f), down(), 12);
        spears.forEach(spear -> SkillModel.pose(spear, new Vector3f(), new Vector3f(3.4f, 0.02f, 0.02f), down(), 12));
    }

    @Override
    protected void cleanup() {
        // After the blow the area ends on its own.
        if (area != null && !resolved) area.close();
        super.cleanup();
    }
}
