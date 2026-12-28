package de.erethon.spellbook.spells.paladin.hierophant;

import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellbookSpell;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import org.bukkit.Location;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** Sets the caster's Wrath on fire. The next skill takes the fire and becomes something else. */
public class Kindle extends HierophantBaseSpell {

    private static final int FLAMES = 4;

    private final int kindleTicks = data.getInt("kindleTicks", 120);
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
        kindle.used = true;
        kindle.endSpell();
        SkillModel.scatter(kindle.look, middle(caster), caster.getLocation().getDirection(), THEME, "flame", 7, 2, 0.7, 0.9f, 8);
        SkillSound.play(caster, "hierophant/release", 0.8f, 1f);
        return true;
    }

    @Override
    protected boolean onPrecast() {
        return of(caster) == null && !AvatarOfWrath.isIn(caster) && super.onPrecast() && hasEnergy(caster, data);
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        for (int i = 0; i < FLAMES; i++) {
            flames.add(trackVfx(SkillModel.spawn(look, flame(i), THEME, "flame", new Vector3f(0.2f), up())));
        }
        SkillModel.ring(look, caster.getLocation().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, 0.5f, 3.4f, 9);
        SkillModel.scatter(look, caster.getLocation().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, "flame", 8, 2, 0.5, 1.1f, 11);
        SkillSound.play(caster, "hierophant/kindle", 1f, 1f);
        return true;
    }

    /** Around the hips, so that the caster sees the fire at the lower edge without losing the view. */
    private Location flame(int index) {
        double angle = Math.PI * 2 * index / FLAMES + currentTicks * 0.16;
        return caster.getLocation().add(Math.cos(angle) * 0.85, 0.75 + 0.15 * Math.sin(currentTicks * 0.2 + index), Math.sin(angle) * 0.85);
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (used) return;
        if (!caster.isValid() || caster.isDead()) {
            endSpell();
            return;
        }
        // It burns down, so that the remaining time can be seen.
        float left = Math.max(0.35f, 1 - currentTicks / (float) kindleTicks);
        for (int i = 0; i < flames.size(); i++) {
            float flicker = 1 + 0.2f * (float) Math.sin(currentTicks * 0.9 + i * 2);
            SkillVfx.move(flames.get(i), flame(i));
            SkillModel.pose(flames.get(i), new Vector3f(), new Vector3f(1.1f * left * flicker, 0.8f * left, 0.8f * left), up(), 1);
        }
        if (currentTicks < keepAliveTicks - 1) return;
        used = true;
        caster.addEnergy((int) Math.round(energyCost * refund));
        SkillSound.playTo(caster, "hierophant/fade", 0.6f, 1f);
    }
}
