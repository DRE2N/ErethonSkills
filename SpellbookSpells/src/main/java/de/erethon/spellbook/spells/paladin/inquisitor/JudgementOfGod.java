package de.erethon.spellbook.spells.paladin.inquisitor;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.vfx.SkillChain;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillProp;
import de.erethon.spellbook.spells.vfx.SkillSound;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A trial: marks of light close a circle and chain everyone inside. Judgement they gather until the great spear falls makes the
 * verdict heavier. Pressing the key again calls it down early. A dash that gets far enough tears the chain.
 */
@Controls({Control.PULL, Control.LAUNCH})
public class JudgementOfGod extends InquisitorBaseSpell implements Recastable {

    private static final int MARKS = 8;
    /** Darker than the light of the other skills, for everybody. */
    private static final Color BLOOD = Color.fromRGB(0xB0101C), GOLD = Color.fromRGB(0xFFC24A);
    private static final int RISE = 6;
    /** Before that the great spear is still being put together. */
    private static final int EARLIEST = 16;
    /** From the start of its fall until the great spear hits the ground. */
    private static final int FALL = 15;
    /** The threads of the shader end at the tip of the spear at this size. */
    private static final double MODEL_SIZE = 1.7;
    /** The chains come out of the ground, where the shader draws the marks. */
    private static final double RING_HEIGHT = 0.15;

    private final double range = data.getDouble("range", 18);
    public double radius = data.getDouble("radius", 6);
    public double markBonusPerStack = data.getDouble("markBonusPerStack", 0.3);
    private final int warmupTicks = Math.max(20, data.getInt("warmupTicks", 50));
    private final int maxTargets = data.getInt("maxTargets", 8);
    private final double breakDistance = data.getDouble("breakDistance", 3);
    private final Set<LivingEntity> bosses = new HashSet<>();
    private final Map<LivingEntity, SkillChain> chained = new HashMap<>();

    private final List<Location> rings = new ArrayList<>();
    private Location center;
    private SkillProp verdict;
    private Telegraph area;
    private int strikeAt = warmupTicks;
    private boolean resolved;

    public JudgementOfGod(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = warmupTicks + 25;
    }

    @Override
    protected int castTicks() {
        return strikeAt;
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
        area = telegraphCircle(center, radius).volume(TelegraphVolume.VERDICT).color(BLOOD, GOLD).charge(warmupTicks).show();
        for (int i = 0; i < MARKS; i++) {
            double angle = Math.PI * 2 * i / MARKS;
            rings.add(floor(center.clone().add(Math.cos(angle) * radius, 0, Math.sin(angle) * radius)).add(0, RING_HEIGHT, 0));
        }
        verdict = model("judgement_spear", center, MODEL_SIZE);
        SkillSound.play(center, "inquisitor/trial", 1.8f, 1f);
        caster.swingMainHand();
        return true;
    }

    @Override
    public boolean recast() {
        if (resolved || area == null) return false;
        if (currentTicks < EARLIEST || strikeAt - currentTicks <= FALL) return true;
        strikeAt = currentTicks + FALL;
        verdict.play("fall", 11, "stuck");
        area.close();
        area = telegraphCircle(center, radius).volume(TelegraphVolume.VERDICT).color(BLOOD, GOLD).charge(FALL).show();
        SkillSound.play(center, "inquisitor/trial", 1.8f, 1.4f);
        caster.swingMainHand();
        return true;
    }

    @Override
    public Recast recastState() {
        if (resolved || area == null || strikeAt - currentTicks <= FALL) return Recast.OVER;
        return currentTicks >= EARLIEST ? Recast.READY : Recast.SOON;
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
        if (currentTicks == RISE) chain();
        if (currentTicks == strikeAt - FALL) verdict.play("fall", 11, "stuck");

        float done = Math.min(1, currentTicks / (float) strikeAt);
        hold();
        if (currentTicks == warmupTicks / 2) {
            chained.keySet().forEach(enemy -> judge(enemy, 1));

            SkillModel.ring(look, center.clone().add(0, 0.4, 0), new Vector(0, 1, 0), THEME, (float) radius * 2, 1f, 12);
        }
        if (currentTicks % 10 == 0) SkillSound.play(center, "inquisitor/toll", 0.8f, 0.8f + 0.4f * done);
        if (currentTicks >= strikeAt) strike();
    }

    private void chain() {
        for (LivingEntity enemy : enemies(center, radius, 4)) {
            if (chained.size() >= maxTargets) break;
            chained.put(enemy, new SkillChain(look, center.getWorld(), THEME, 1.8f, this::trackVfx));
            judge(enemy, 1);
            if (BossControl.apply(caster, enemy, 10)) bosses.add(enemy);
        }
        if (!chained.isEmpty()) SkillSound.play(center, "inquisitor/chains", 1.3f, 1f);
        SkillModel.ring(look, center.clone().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, (float) radius * 2.2f, (float) radius * 1.8f, 8);
    }

    private void hold() {
        chained.entrySet().removeIf(entry -> {
            LivingEntity enemy = entry.getKey();
            Vector out = enemy.getLocation().toVector().subtract(center.toVector());
            double distance = out.clone().setY(0).length();
            if (!enemy.isValid() || enemy.isDead() || enemy.getWorld() != center.getWorld() || distance > radius + breakDistance) {
                entry.getValue().remove();
                if (enemy.isValid()) {
                    SkillModel.scatter(look, middle(enemy), null, THEME, "shard", 5, 1.4, 1, 0.35f, 8);
                    SkillSound.play(enemy, "inquisitor/hit", 0.9f, 1.4f);
                }
                return true;
            }
            entry.getValue().span(nearestRing(enemy).toVector(), middle(enemy).toVector());
            if (distance > radius - 0.8 && !bosses.contains(enemy)) {
                double pull = Math.min(0.5, (distance - radius + 1) * 0.35) * (enemy instanceof Player ? 0.6 : 1);
                Spellbook.push(caster, enemy, enemy.getVelocity().add(out.setY(0).normalize().multiply(-pull)));
            }
            return false;
        });
    }

    private Location nearestRing(LivingEntity enemy) {
        Location best = rings.getFirst();
        for (Location ring : rings) {
            if (ring.distanceSquared(enemy.getLocation()) < best.distanceSquared(enemy.getLocation())) best = ring;
        }
        return best;
    }

    private void strike() {
        resolved = true;
        keepAliveTicks = currentTicks + 25;
        chained.values().forEach(SkillChain::remove);
        Location middle = center.clone().add(0, 1, 0);
        float size = (float) radius * 2;
        SkillModel.ring(look, center.clone().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, 1f, size * 1.15f, 11);
        SkillModel.scatter(look, middle, new Vector(0, 1, 0), THEME, "shard", 10, radius * 0.7, 1.2, 0.8f, 13);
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
        if (currentTicks - strikeAt != 10) return;
        verdict.end();
    }

    @Override
    protected void cleanup() {
        // After the blow the area ends on its own.
        if (area != null && !resolved) area.close();
        super.cleanup();
    }
}
