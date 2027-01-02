package de.erethon.spellbook.spells.paladin.hierophant;

import de.erethon.spellbook.aoe.telegraph.TelegraphStyle;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import org.bukkit.entity.ItemDisplay;
import org.joml.Vector3f;
import java.util.ArrayList;
import java.util.List;
import de.erethon.spellbook.traits.paladin.hierophant.HierophantBasicAttack;
import de.erethon.spellbook.spells.MovementSkill;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellbookSpell;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;


/**
 * Sets the caster's Wrath on fire. The next skill takes the fire and becomes something else, and so does one that is
 * already running. Right after a hit with the glaive the fire also jumps to whoever was hit.
 *
 * <p>It counts as movement, because such skills never wait for the windup of another one.
 */
public class Kindle extends HierophantBaseSpell implements MovementSkill {

    private static final int FLAMES = 4;

    private final int kindleTicks = data.getInt("kindleTicks", 120);
    private final int flashTicks = data.getInt("flashTicks", 7);
    private final int flashWrath = data.getInt("flashWrath", 15);
    private final double refund = data.getDouble("refund", 0.5);
    private final List<ItemDisplay> flames = new ArrayList<>();
    private boolean used;

    public Kindle(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = kindleTicks;
    }

    private static Kindle of(LivingEntity caster) {
        for (SpellbookSpell spell : caster.getActiveSpells()) {
            if (spell instanceof Kindle kindle && !kindle.used) return kindle;
        }
        return null;
    }

    /** Takes the fire. In the wings of the Avatar every skill has it for free. */
    static boolean use(LivingEntity caster) {
        if (AvatarOfWrath.isIn(caster)) return true;
        Kindle kindle = of(caster);
        if (kindle == null) return false;
        kindle.burnOut();
        SkillModel.scatter(kindle.look, middle(caster), caster.getLocation().getDirection(), THEME, "tongue", 4, 1.6, 0.7, 0.7f, 8);
        SkillSound.play(caster, "hierophant/release", 0.8f, 1f);
        return true;
    }

    private void burnOut() {
        used = true;
        endSpell();
    }

    @Override
    protected boolean onPrecast() {
        return of(caster) == null && !AvatarOfWrath.isIn(caster) && super.onPrecast() && hasEnergy(caster, data);
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        for (int i = 0; i < FLAMES; i++) flames.add(trackVfx(SkillModel.spawn(look, hip(i), THEME, "tongue", new Vector3f(0.1f), up())));
        SkillModel.ring(look, caster.getLocation().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, 0.5f, 2.6f, 8);
        SkillSound.play(caster, "hierophant/kindle", 1f, 1f);
        flash();
        for (SpellbookSpell spell : caster.getActiveSpells()) {
            if (!(spell instanceof HierophantBaseSpell skill) || skill.kindled || !skill.catchesFire()) continue;
            skill.ignite();
            SkillSound.play(caster, "hierophant/release", 0.8f, 1.1f);
            SkillSound.playTo(caster, "impact/link", 0.6f, 1.2f);
            burnOut();
            break;
        }
        return true;
    }

    /** They hang around the hips, where the caster only sees them when looking down. */
    private Location hip(int index) {
        double angle = Math.PI * 2 * index / FLAMES + currentTicks * 0.06;
        Location hip = caster.getLocation().add(Math.cos(angle) * 0.6, caster.getHeight() * 0.5, Math.sin(angle) * 0.6);
        hip.setRotation(0, 0);
        return hip;
    }

    /** With the glaive still in the enemy the fire runs along it. */
    private void flash() {
        LivingEntity enemy = HierophantBasicAttack.lastHit(caster, flashTicks);
        if (enemy == null || !Spellbook.canAttack(caster, enemy)) return;
        caster.addEnergy(flashWrath);
        SkillModel.flash(look, middle(caster), middle(enemy).toVector(), THEME, "beam_glow", 0.7f, 6);
        telegraphCircle(level(enemy.getLocation()), 2.5).style(TelegraphStyle.PYRE).color(FIRE, FIRE_CORE).strike(10).show();
        Vector way = middle(enemy).subtract(middle(caster)).toVector();
        if (way.lengthSquared() > 0.01) SkillModel.cut(look, middle(enemy), way, THEME, "flare", 1.5f, 0, 6);
        SkillSound.play(enemy, "hierophant/hit", 1f, 1.2f);
        for (LivingEntity near : enemies(enemy.getLocation(), 2.5, 2.5)) {
            burn(near);
            Impact.MEDIUM.land(caster, near, middle(near).subtract(middle(caster)).toVector(), null);
        }
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (used) return;
        if (!caster.isValid() || caster.isDead()) {
            endSpell();
            return;
        }
        for (int i = 0; i < FLAMES; i++) {
            ItemDisplay flame = flames.get(i);
            if (!flame.isValid()) continue;
            // One after the other burns out, so that the remaining time can be seen.
            int left = kindleTicks * (i + 1) / FLAMES - currentTicks;
            if (left <= 0) {
                flame.remove();
                continue;
            }
            float size = 0.55f * Math.min(1, Math.min((currentTicks + 1) / 4f, left / 6f)) * (1 + 0.15f * (float) Math.sin(currentTicks * 0.9 + i * 2));
            SkillVfx.move(flame, hip(i));
            SkillModel.pose(flame, new Vector3f(), new Vector3f(size), up(), 1);
        }
        if (currentTicks < keepAliveTicks - 1) return;
        used = true;
        caster.addEnergy((int) Math.round(energyCost * refund));
        SkillSound.playTo(caster, "hierophant/fade", 0.6f, 1f);
    }
}
