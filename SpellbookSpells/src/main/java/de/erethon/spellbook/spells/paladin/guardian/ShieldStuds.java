package de.erethon.spellbook.spells.paladin.guardian;

import de.erethon.spellbook.api.SpellbookSpell;
import de.erethon.spellbook.spells.vfx.LooseProp;
import de.erethon.spellbook.spells.vfx.SkillProp;
import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;

import java.util.Map;
import java.util.WeakHashMap;

/** The three lights on the shield of a Guardian. Blocks and cleansed effects light them, the next bash uses them up. */
public final class ShieldStuds {

    public static final int MOST = 3;
    private static final int LASTING_TICKS = 300;
    private static final int SHOWN_TICKS = 14;

    private record Lit(int count, int at) {
    }

    private static final Map<LivingEntity, Lit> LIT = new WeakHashMap<>();

    private ShieldStuds() {
    }

    public static int count(LivingEntity caster) {
        Lit lit = LIT.get(caster);
        return lit == null || Bukkit.getCurrentTick() - lit.at > LASTING_TICKS ? 0 : lit.count;
    }

    public static void light(LivingEntity caster, int more) {
        int before = count(caster);
        int now = Math.min(MOST, before + more);
        LIT.put(caster, new Lit(now, Bukkit.getCurrentTick()));
        if (now == before) return;
        SkillLook look = new SkillLook(caster, false);
        if (!isRaised(caster)) show(caster, look, now);
        // Each one sounds a step higher.
        SkillSound.playTo(caster, "guardian/purify", 0.45f, 1 + 0.25f * now);
        if (now == MOST) {
            SkillModel.ring(look, place(caster).add(0, 0.1, 0), caster.getLocation().getDirection(), GuardianBaseSpell.THEME, 0.3f, 1.3f, 7);
            SkillSound.playTo(caster, "impact/opening", 0.6f, 1.4f);
        }
    }

    /** The raised shield shows them itself. */
    private static boolean isRaised(LivingEntity caster) {
        for (SpellbookSpell spell : caster.getActiveSpells()) {
            if (spell instanceof ShieldOfFaith shield && shield.isActing()) return true;
        }
        return false;
    }

    private static void show(LivingEntity caster, SkillLook look, int count) {
        Lit mine = LIT.get(caster);
        Location start = place(caster);
        SkillProp stars = LooseProp.show(look, "ward_stars", start, 0.6, SHOWN_TICKS, prop -> {
            if (LIT.get(caster) != mine || !LooseProp.carries(caster, start)) return false;
            prop.move(place(caster));
            return true;
        });
        for (int i = count + 1; i <= MOST; i++) stars.hide("star_" + i);
    }

    /** In front of the hips, where it does not cover anything. */
    private static Location place(LivingEntity caster) {
        Location at = caster.getLocation();
        at.setPitch(0);
        return at.add(at.getDirection().multiply(1.3)).add(0, 0.9, 0);
    }

    /** @return how many were lit */
    static int spend(LivingEntity caster) {
        int count = count(caster);
        LIT.remove(caster);
        return count;
    }
}
