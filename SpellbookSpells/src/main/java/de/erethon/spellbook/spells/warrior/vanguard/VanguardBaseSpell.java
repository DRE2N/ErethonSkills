package de.erethon.spellbook.spells.warrior.vanguard;

import de.erethon.spellbook.spells.warrior.swordstorm.Blocking;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.combat.Impact;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.spells.vfx.HeldWeapon;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.warrior.HeldBlade;
import de.erethon.spellbook.spells.warrior.WarriorBaseSpell;
import java.util.Map;
import java.util.WeakHashMap;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

public class VanguardBaseSpell extends WarriorBaseSpell {

    public static final String THEME = "vanguard";

    /** Axes that sit in the ground after a blow that hit nobody. The next skill pulls them out and is quicker. */
    private static final Map<LivingEntity, StuckAxe> STUCK = new WeakHashMap<>();

    private record StuckAxe(HeldBlade axe, int until) {}

    public VanguardBaseSpell(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        tickInterval = 0;
    }

    @Override
    public boolean onCast() {
        boolean cast = super.onCast();
        if (cast) {
            caster.addEnergy(data.getInt("energyBuildUpFromUse", 0));
        }
        return cast;
    }

    /** The level direction of the blow. Mobs strike at whoever they fight. */
    protected Vector facing() {
        LivingEntity enemy = caster instanceof Player ? null : aimed(24, 90);
        Vector way = enemy == null ? caster.getLocation().getDirection() : enemy.getLocation().toVector().subtract(caster.getLocation().toVector());
        way.setY(0);
        return way.lengthSquared() < 1.0E-4 ? new Vector(0, 0, 1) : way.normalize();
    }

    protected void stickAxe(Location ground, Vector way, int ticks) {
        pullAxe();
        Location at = ground.clone();
        at.setRotation(0, 0);
        Vector down = new Vector(0, -1, 0).add(way.clone().multiply(0.45));
        HeldBlade axe = new HeldBlade(look, at, HeldWeapon.of(caster), THEME, "axe", down.clone().normalize().multiply(-HeldBlade.TIP * 1.2), 1.5, down, Math.PI / 2);
        axe.removeAfter(ticks);
        STUCK.put(caster, new StuckAxe(axe, Bukkit.getCurrentTick() + ticks));
    }

    /** @return whether an axe was in the ground */
    protected boolean pullAxe() {
        StuckAxe stuck = STUCK.remove(caster);
        if (stuck == null || stuck.until < Bukkit.getCurrentTick() || !stuck.axe.isShown()) return false;
        Location at = stuck.axe.display().getLocation();
        stuck.axe.remove();
        if (at.getWorld() != caster.getWorld()) return false;
        breakGround(at, 3, 0.7f);
        SkillSound.play(caster, "vanguard/rock", 0.8f, 1.3f);
        return true;
    }

    protected boolean axeHit(LivingEntity target, double factor) {
        return hit(target, factor, Attribute.ADVANTAGE_PHYSICAL, PDamageType.PHYSICAL);
    }

    /** Whether somebody holds up a shield or a sword. Unlike {@link Player#isBlocking} this also counts the first ticks. */
    protected static boolean hasGuardUp(Player player) {
        return player.isBlocking() || player.isHandRaised() && player.getActiveItem().getType() == Material.SHIELD || Blocking.isRaised(player);
    }

    /** Knocks a raised guard down. The shield or sword cannot be raised again for the given time. */
    public static void lowerGuard(Player player, int shieldDownTicks) {
        if (player.getActiveItem().getType() == Material.SHIELD) {
            player.setCooldown(Material.SHIELD, shieldDownTicks);
        }
        Blocking.breakGuard(player, shieldDownTicks);
        player.clearActiveItem();
    }

    protected void showHit(LivingEntity target, Vector way, float size) {
        showHit(target, way, size, Impact.ofSize(size));
    }

    protected void showHit(LivingEntity target, Vector way, float size, Impact impact) {
        impact(target, way, impact);
        SkillModel.cut(look, middle(target), way, THEME, "flare", size * 1.6f, 0, 6);
        SkillModel.scatter(look, middle(target), way, THEME, "shard", 6, 1.5 * size, 0.7, 0.45f * size, 8);
    }

    /** Splits the ground from a place on along a direction. It glows first and cools down even after the skill is over. */
    protected void splitGround(Location from, Vector way, double length, double width, int runTicks, int coolTicks) {
        inStyle(Telegraph.crack(from, way, length, width, runTicks, coolTicks)).show();
    }

    /** Keeps the skill, and with it its effects, for some more ticks. */
    protected void stay(int ticks) {
        keepAliveTicks = Math.max(keepAliveTicks, currentTicks + ticks);
    }

    /** Broken ground that is thrown up. */
    protected void breakGround(Location at, int pieces, float size) {
        for (int i = 0; i < 3; i++) {
            SkillModel.scatter(look, at.clone().add(0, 0.15, 0), new Vector(0, 1, 0), THEME, "rock_" + i, Math.max(1, pieces / 3), 1.6 * size, 0.8, 0.5f * size, 10);
        }
    }
}
