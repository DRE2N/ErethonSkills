package de.erethon.spellbook.spells.assassin.cutthroat;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.MovementSkill;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.traits.DisciplineTrait;
import de.erethon.spellbook.traits.assassin.cutthroat.CutthroatBasicAttack;
import de.erethon.spellbook.traits.assassin.cutthroat.OpenCut;
import de.erethon.spellbook.traits.assassin.cutthroat.ShadowReturn;
import net.kyori.adventure.text.Component;
import org.bukkit.Input;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.Set;

/** Cuts through everyone in a short lane the way the caster walks and wounds them. A kill makes the next one free. */
public class BladeDash extends CutthroatBaseSpell implements MovementSkill {

    private final double distance = data.getDouble("distance", 6);
    private final double speed = Math.max(0.3, data.getDouble("speedMultiplier", 1.4));
    private final double width = data.getDouble("damageWidth", 1.4);
    private final double energyPerTarget = data.getDouble("energyPerTarget", 5);
    private final int maximumEnergyReturn = data.getInt("maximumEnergyReturn", 20);
    private final int woundDurationMin = data.getInt("woundDurationMin", 5) * 20;
    private final int woundDurationMax = data.getInt("woundDurationMax", 10) * 20;
    private final int longest = (int) Math.ceil(distance / speed) + 2;
    private final Set<LivingEntity> struck = new HashSet<>();
    private final Set<LivingEntity> passed = new HashSet<>();
    private final OpenCut openCut = DisciplineTrait.find(caster, OpenCut.class);
    private final ShadowReturn shadowReturn = DisciplineTrait.find(caster, ShadowReturn.class);
    private Vector way;
    private Location start;
    private Vector last;
    private boolean dashing;
    private boolean free;

    public BladeDash(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = longest + 1;
    }

    @Override
    public boolean isActing() {
        return dashing;
    }

    @Override
    protected boolean onPrecast() {
        CutthroatBasicAttack hunter = CutthroatBasicAttack.of(caster);
        free = hunter != null && hunter.isDashFree();
        if (free) energyCost = 0;
        return super.onPrecast();
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        if (free) CutthroatBasicAttack.of(caster).useFreeDash();
        start = caster.getLocation();
        last = start.toVector();
        way = direction();
        dashing = true;
        caster.setVelocity(way.clone().multiply(speed).setY(0.1));
        caster.swingMainHand();
        SkillModel.ring(look, start.clone().add(0, 1, 0), way, THEME, 0.4f, free ? 3f : 2f, 8);
        SkillSound.play(caster, "cutthroat/dash", 1f, free ? 1.2f : 1f);
        return true;
    }

    @Override
    public boolean isDodge() {
        return true;
    }

    private Vector direction() {
        double yaw = Math.toRadians(caster.getLocation().getYaw());
        Vector forward = new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
        if (!(caster instanceof Player player)) return forward;
        Input input = player.getCurrentInput();
        Vector right = new Vector(-forward.getZ(), 0, forward.getX());
        Vector result = forward.clone().multiply((input.isForward() ? 1 : 0) - (input.isBackward() ? 1 : 0))
                .add(right.multiply((input.isRight() ? 1 : 0) - (input.isLeft() ? 1 : 0)));
        return result.lengthSquared() < 0.01 ? forward : result.normalize();
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (!dashing) return;
        Vector now = caster.getLocation().toVector();
        double gone = now.clone().subtract(start.toVector()).setY(0).length();
        boolean blocked = currentTicks > 2 && now.distanceSquared(last) < 0.01;
        Vector chest = new Vector(0, 1, 0);
        SkillModel.flash(look, last.toLocation(caster.getWorld()).add(chest), now.clone().add(chest), THEME, "beam", 0.45f, 9);
        SkillModel.flash(look, last.toLocation(caster.getWorld()).add(chest), now.clone().add(chest), THEME, "beam_glow", 1.2f, 6);
        strikeAlong(now);
        last = now;
        if (gone >= distance || blocked || currentTicks >= longest) {
            finish();
            return;
        }
        caster.setVelocity(way.clone().multiply(Math.min(speed, distance - gone + 0.3)).setY(Math.min(0.1, caster.getVelocity().getY())));
    }

    /** The whole way since the last tick counts, or fast dashes would jump over enemies. */
    private void strikeAlong(Vector now) {
        BoundingBox lane = BoundingBox.of(last, now.clone().add(way.clone().multiply(0.8)))
                .expand(width / 2, 0.3, width / 2, width / 2, 2, width / 2);
        for (LivingEntity enemy : caster.getWorld().getNearbyLivingEntities(caster.getLocation(), speed + 3)) {
            if (enemy == caster || !Spellbook.canAttack(caster, enemy)) continue;
            // Nobody stands in the way of the dash.
            if (passed.add(enemy)) enemy.getCollidableExemptions().add(caster.getUniqueId());
            if (!enemy.getBoundingBox().overlaps(lane) || struck.contains(enemy)
                    || !hit(enemy, 1, Attribute.ADVANTAGE_PHYSICAL, PDamageType.PHYSICAL)) continue;
            struck.add(enemy);
            BossControl.apply(caster, enemy, 15);
            if (openCut == null) {
                wound(enemy, (int) Spellbook.getGrowingValue(data, caster, enemy, Attribute.ADVANTAGE_MAGICAL,
                        woundDurationMin, woundDurationMax, "woundDuration"), 1);
            }
            SkillModel.cut(look, middle(enemy), way, THEME, "crescent", 2.6f, struck.size() % 2 == 0 ? 0.7f : -0.7f, 6);
            showHit(enemy, way, 1);
        }
    }

    private void finish() {
        dashing = false;
        caster.setVelocity(way.clone().multiply(0.3).setY(Math.min(0.1, caster.getVelocity().getY())));
        if (shadowReturn == null) {
            caster.addEnergy(Math.min(maximumEnergyReturn, (int) (struck.size() * energyPerTarget)));
        } else {
            shadowReturn.dashed(start);
        }
        if (openCut != null) openCut.dashed(start.clone().add(0, 0.5, 0), caster.getLocation().add(0, 0.5, 0));
        triggerTraits(struck);
    }

    @Override
    protected void cleanup() {
        for (LivingEntity enemy : passed) {
            enemy.getCollidableExemptions().remove(caster.getUniqueId());
        }
        super.cleanup();
    }

    @Override
    protected void addSpellPlaceholders() {
        spellAddedPlaceholders.add(Component.text(Spellbook.getGrowingValue(data, caster, null, Attribute.ADVANTAGE_MAGICAL,
                woundDurationMin, woundDurationMax, "woundDuration") / 20, VALUE_COLOR));
        placeholderNames.add("woundDuration");
    }
}
