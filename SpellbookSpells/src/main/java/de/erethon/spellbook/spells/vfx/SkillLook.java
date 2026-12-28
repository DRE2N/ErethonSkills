package de.erethon.spellbook.spells.vfx;

import de.erethon.spellbook.AllySupport;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

/**
 * Whose effect it is and whether allies see it. The caster and enemies always see everything.
 *
 * @param caster    null if it belongs to nobody
 * @param forAllies whether allies of the caster see it in full
 */
public record SkillLook(@Nullable LivingEntity caster, boolean forAllies) {

    /** For effects everyone should see. */
    public static final SkillLook EVERYONE = new SkillLook(null, true);

    private static final String SKILLS = "de.erethon.spellbook.spells.";
    private static final double SIGHT = 128;

    /** @param type the skill, trait or effect. Allies only see it in full if it is an {@link AllySupport} */
    public static SkillLook of(@Nullable LivingEntity caster, Class<?> type) {
        return new SkillLook(caster, isSupport(type));
    }

    public static boolean isSupport(Class<?> type) {
        return type.isAnnotationPresent(AllySupport.class);
    }

    public static boolean isSupport(SpellData skill) {
        try {
            return isSupport(Class.forName(SKILLS + skill.getString("class"), false, SkillLook.class.getClassLoader()));
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    /** For the parts of other skills that allies need to see, such as heals and fields they can use. */
    public SkillLook shared() {
        return forAllies ? this : new SkillLook(caster, true);
    }

    /** Best called before the entity is in the world, then nothing about it is sent to them. */
    void apply(Entity effect, Location at) {
        if (forAllies || caster == null) return;
        for (Player viewer : at.getWorld().getPlayers()) {
            if (Spellbook.isAlly(caster, viewer) && viewer.getLocation().distanceSquared(at) <= SIGHT * SIGHT) {
                viewer.hideEntity(Spellbook.getInstance().getImplementer(), effect);
            }
        }
    }
}
