package de.erethon.spellbook.spells.warrior.bladeweaver;

import de.erethon.spellbook.aoe.telegraph.Telegraph;
import org.bukkit.Color;
import de.erethon.spellbook.combat.Impact;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.warrior.WarriorBaseSpell;
import de.erethon.spellbook.traits.warrior.bladeweaver.BladeweaverBasicAttack;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

public class BladeweaverBaseSpell extends WarriorBaseSpell {

    protected static final String DEMON_FORM_TAG = "bladeweaver.demon_form";
    private static final String THEME = "bladeweaver";
    /** The same shapes in black and blood red. */
    protected static final String DEMON_THEME = "bladeweaver_demon";
    private static final Color DEMON_RED = Color.fromRGB(0x94060C), DEMON_GLOW = Color.fromRGB(0xF01408);

    protected int energyBuildUpFromUse = data.getInt("energyBuildUpFromUse", 5);
    protected double bonusHealthPerHit = data.getDouble("bonusHealthPerHit", 1.5);
    private boolean gaveEnergy;

    public BladeweaverBaseSpell(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        tickInterval = 0;
        // Bladeweaver abilities use energy for ult charge, not as a cost
        rageCost = 0;
    }

    /** Where the caster looks, without looking up or down. */
    protected Vector facing() {
        double yaw = Math.toRadians(caster.getLocation().getYaw());
        return new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
    }

    protected boolean isInDemonForm() {
        return isInDemonForm(caster);
    }

    private static boolean isInDemonForm(LivingEntity caster) {
        return caster.getTags().contains(DEMON_FORM_TAG);
    }

    /** Everything the caster does in demon form is darker. All effects of the discipline ask here for their colours. */
    protected String theme() {
        return theme(caster);
    }

    public static String theme(LivingEntity caster) {
        return isInDemonForm(caster) ? DEMON_THEME : THEME;
    }

    /** The same for areas on the ground. */
    public static Telegraph paint(Telegraph telegraph, LivingEntity caster) {
        return isInDemonForm(caster) ? telegraph.color(DEMON_RED, DEMON_GLOW) : telegraph;
    }

    @Override
    protected Telegraph inStyle(Telegraph telegraph) {
        return paint(super.inStyle(telegraph), caster);
    }

    /** @return whether the target lost health */
    protected boolean hit(LivingEntity target, double factor, String coefficients) {
        double damage = factor * (coefficients == null
                ? Spellbook.getVariedAttributeBasedDamage(data, caster, target, true, Attribute.ADVANTAGE_PHYSICAL)
                : Spellbook.getVariedAttributeBasedDamage(data, caster, target, true, Attribute.ADVANTAGE_PHYSICAL, coefficients));
        double before = target.getHealth() + target.getAbsorptionAmount();
        CombatSourceContext.runSpell(this, () -> target.damage(damage, caster, PDamageType.PHYSICAL));
        if (target.getHealth() + target.getAbsorptionAmount() >= before) return false;
        giveEnergy();
        BladeweaverBasicAttack trait = BladeweaverBasicAttack.of(caster);
        if (trait != null) trait.addBonusHealth(Spellbook.byHealth(caster, bonusHealthPerHit));
        return true;
    }

    /** Players who are in the air or off balance take the full damage of a skill, everyone else less of it. */
    protected double opening(LivingEntity target, double multiplier) {
        return target instanceof Player && (openings().isAirborne(target) || openings().isOffBalance(target)) ? multiplier : 1;
    }

    /** Throws a target up. Bosses only lose stability and players fly lower, so that they can answer. */
    protected void launch(LivingEntity target, Vector push, double height, double pressure) {
        if (BossControl.apply(caster, target, pressure)) return;
        // A second throw does not start the flight anew, or nobody would ever come down.
        boolean flies = openings().isAirborne(target);
        if (!Spellbook.push(caster, target, push.clone().setY(target instanceof Player ? Math.min(0.45, height * 0.6) : height))) return;
        if (!flies) openings().launched(caster, target);
    }

    protected void showHit(LivingEntity target, Vector direction, float scale) {
        showHit(target, direction, scale, Impact.ofSize(scale));
    }

    protected void showHit(LivingEntity target, Vector direction, float scale, Impact impact) {
        impact(target, direction, impact);
        Location at = target.getLocation().add(0, target.getHeight() * 0.55, 0);
        SkillModel.ring(look, at, direction, theme(), 0.3f, 1.5f * scale, 7);
        SkillModel.scatter(look, at, direction, theme(), "shard", (int) (5 * scale), 1.8 * scale, 0.6, 0.5f, 8);
        SkillSound.play(at, "bladeweaver/hit", 0.9f, 1.05f - 0.1f * scale);
    }

    /** Energy only comes from abilities that hit someone, once per cast, no matter how many targets or hits. */
    private void giveEnergy() {
        if (gaveEnergy || energyBuildUpFromUse <= 0 || isInDemonForm()) return;
        gaveEnergy = true;
        caster.addEnergy(energyBuildUpFromUse);
    }

    @Override
    protected boolean onPrecast() {
        // Bladeweaver abilities don't consume rage, so skip the parent check
        return isOffCooldown();
    }
}
