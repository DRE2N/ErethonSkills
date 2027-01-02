package de.erethon.spellbook.spells;

import de.erethon.spellbook.utils.SpellListeners;
import org.bukkit.event.Listener;
import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.spellbook.spells.vfx.SkillProp;
import de.erethon.spellbook.utils.SpellbookFeedback;
import de.erethon.spellbook.spells.vfx.SkillSignatureVfx;
import de.erethon.spellbook.spells.assassin.shadow.ShadowCloak;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.combat.AimHelp;
import de.erethon.spellbook.combat.CombatFeel;
import de.erethon.spellbook.combat.Combo;
import de.erethon.spellbook.combat.Openings;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.combat.Footing;
import de.erethon.spellbook.combat.Impact;
import org.bukkit.FluidCollisionMode;
import org.bukkit.entity.Mob;
import org.bukkit.util.BoundingBox;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.animation.Animation;
import de.erethon.spellbook.aoe.AoE;
import de.erethon.spellbook.aoe.AoEParameters;
import de.erethon.spellbook.aoe.AoEShape;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphStyle;
import de.erethon.spellbook.api.SpellCaster;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellbookSpell;
import de.erethon.spellbook.events.MovementSkillEvent;
import de.erethon.spellbook.utils.SpellbookCommonMessages;
import de.erethon.spellbook.utils.Targeted;
import de.erethon.spellbook.utils.Facing;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Location;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

public abstract class SpellbookBaseSpell extends SpellbookSpell implements Targeted {

    /** How allies see what this skill shows. */
    protected SkillLook look = SkillLook.of(caster, getClass());

    private static final int LONG_WINDUP = 8;

    private final List<SkillProp> models = new ArrayList<>();

    private boolean ticking;
    /** Ticks for which the skill and its models stand still. */
    private int paused;

    public static final int CD_PLACEHOLDER = 0;
    public static TextColor VALUE_COLOR = TextColor.fromCSSHexString("#F1ECDD");
    public static TextColor ATTR_PHYSICAL_COLOR = TextColor.fromCSSHexString("#F58A4B");
    public static TextColor ATTR_MAGIC_COLOR = TextColor.fromCSSHexString("#B99AF5");
    public static TextColor ATTR_HEALING_POWER_COLOR = TextColor.fromCSSHexString("#6FD07C");
    public static TextColor ATTR_AIR_COLOR = TextColor.fromCSSHexString("#f0f0f0");

    private static final List<String> ATTRIBUTE_NAMES = new ArrayList<>(List.of(
            "minecraft:advantage_physical",
            "minecraft:advantage_magical",
            "minecraft:resistance_physical",
            "minecraft:resistance_magical",
            "minecraft:penetration_physical",
            "minecraft:penetration_magical",
            "minecraft:stat_healingpower",
            "minecraft:stat_crit_chance",
            "minecraft:stat_crit_damage"

    ));

    private static final List<String> IGNORED_KEYS = new ArrayList<>(List.of(
            "class",
            "name",
            "description",
            "tooltip",
            "availablePlaceholders",
            "icon",
            "keepsCloak"
    ));

    protected List<Component> spellAddedPlaceholders = new ArrayList<>();
    protected List<String> placeholderNames = new ArrayList<>();

    protected Set<Animation> activeAnimations = new HashSet<>();

    public int range = data.getInt("range", 32);
    public double targetRaytraceSize = data.getDouble("targetRaySize", 1);
    public LivingEntity target;

    public SpellbookBaseSpell(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
    }

    @Override
    public LivingEntity getTarget() {
        return target;
    }

    @Override
    public void setTarget(LivingEntity target) {
        this.target = target;
    }

    @Override
    protected void onTick() {
        // Tick all active animations
        activeAnimations.removeIf(animation -> {
            if (animation.isFinished()) {
                animation.stop(); // Ensure cleanup is called
                return true; // Remove finished animations
            }
            animation.tick();
            return false;
        });
        models.removeIf(model -> !model.tick());
    }

    /** Shows a model of Daedalus until it is ended, or until this skill is over. */
    protected SkillProp model(String id, Location place, double size) {
        return model(id, place, size, null);
    }

    /** @param hiddenFrom somebody whose view it would block, usually the caster */
    protected SkillProp model(String id, Location place, double size, @Nullable LivingEntity hiddenFrom) {
        SkillProp model = SkillProp.show(look, id, place, size, hiddenFrom);
        models.add(model);
        return model;
    }

    @Override
    protected void cleanup() {
        models.forEach(SkillProp::end);
        models.clear();
        super.cleanup();
    }

    @Override
    protected boolean onPrecast() {
        return isOffCooldown();
    }

    /** Skills that are ready by other rules, such as charges, leave this out of their own precast. */
    protected boolean isOffCooldown() {
        if (Spellbook.hasNoCooldowns(caster)) return true;
        if (onCooldown(caster.getUsedSpells().get(data), System.currentTimeMillis(), caster.getCooldownMillis(data))) {
            SpellbookFeedback.send(caster, SpellbookCommonMessages.ON_COOLDOWN);
            return false;
        }
        return true;
    }

    /** @param lastCast when the skill was last used, or null if it never was */
    static boolean onCooldown(Long lastCast, long now, long cooldownMillis) {
        return lastCast != null && now - lastCast < cooldownMillis;
    }

    @Override
    public boolean onCast() {
        // The use is noted here for every skill, so that no discipline can leave its cooldowns out.
        caster.getUsedSpells().put(data, System.currentTimeMillis());
        boolean cast = super.onCast();
        if (cast) Combo.note(caster, getClass());
        if (cast) SkillSignatureVfx.cast(look, caster, target, getClass());
        if (cast && this instanceof MovementSkill && caster instanceof Player player) {
            new MovementSkillEvent(player, this).callEvent();
        }
        return cast;
    }

    /**
     * Adds an animation to be ticked by this spell
     */
    protected void addAnimation(Animation animation) {
        activeAnimations.add(animation);
    }

    /**
     * Removes and stops an animation
     */
    protected void removeAnimation(Animation animation) {
        if (activeAnimations.remove(animation)) {
            animation.stop();
        }
    }

    /**
     * Cleans up all active animations
     */
    /**
     * Ends the spell. Unlike a plain change of keepAliveTicks this also works in events and recasts: the queue drops a
     * spell that is over before its own tick without cleaning it up.
     */
    protected final void endSpell() {
        keepAliveTicks = ticking ? currentTicks : currentTicks + 1;
    }

    /**
     * Called right before the skill starts. Skills that need events before their cast start to listen here. The
     * constructor is too early, because tooltips create skills that never start and so never end.
     */
    public void onReady() {
    }

    @Override
    public void ready() {
        onReady();
        super.ready();
        // After the cast, so that the skill can still use the echo the cloak left behind
        if (!failed && !keepsCloak()) ShadowCloak.reveal(caster);
        if (failed && this instanceof Listener listener) {
            SpellListeners.unregister(listener); // It never runs, so nothing would clean it up
        }
    }

    /** Whether a caster hidden by Shadow Cloak stays hidden when they use this skill. */
    protected boolean keepsCloak() {
        return data.getBoolean("keepsCloak", false);
    }

    @Override
    public void tick() {
        boolean stopped = interrupted;
        if (paused > 0 && !stopped) {
            paused--;
            return;
        }
        ticking = true;
        try {
            super.tick();
        } finally {
            ticking = false;
        }
        if (!stopped) return;
        if (this instanceof Listener listener) SpellListeners.unregisterLater(listener, lingerTicks()); // Some only do it when they end on their own
        // An interrupted spell is cleaned up now, but the queue would keep it forever.
        cancel();
        caster.getActiveSpells().remove(this);
    }

    /** Holds the skill and its models for a moment. {@link Impact} does this when a strong hit lands. */
    public final void pause(int ticks) {
        paused = Math.max(paused, ticks);
    }

    /**
     * Shows how hard a hit was, see {@link Impact}. Call it once for each target that lost health.
     *
     * @param way the direction of the blow
     */
    protected void impact(LivingEntity target, Vector way, Impact impact) {
        impact.land(caster, target, way, this);
    }

    /**
     * Whether this comes right after another skill, which makes it a combo. Uses the link up, and the caster hears it.
     * For a mere question without the sound use {@link Combo#follows}.
     */
    protected boolean linked(Class<? extends SpellbookBaseSpell> skill, int ticks) {
        return Combo.link(caster, skill, ticks);
    }

    protected Openings openings() {
        return Spellbook.getInstance().getOpenings();
    }

    /** For blows that end a combo: what their damage is multiplied with, see {@link Openings#finish}. */
    protected double finisher(LivingEntity target) {
        return openings().finish(caster, target);
    }

    /** Takes time off the cooldown of a skill. */
    protected static void hasten(LivingEntity caster, SpellData skill, long millis) {
        caster.getUsedSpells().computeIfPresent(skill, (data, used) -> used - millis);
    }

    /** How long an interrupted skill still needs its events, for whatever it already threw. */
    protected int lingerTicks() {
        return 0;
    }

    protected void cleanupAnimations() {
        for (Animation animation : activeAnimations) {
            animation.stop();
        }
        activeAnimations.clear();
    }

    protected void addSpellPlaceholders() {

    }

    @Override
    public List<Component> getPlaceholders(SpellCaster caster) {
        spellAddedPlaceholders.clear();
        placeholderNames.clear();
        addBaseDataPlaceholdersOrdered();
        int calculated = spellAddedPlaceholders.size(); // Everything before was typed into the spell file and stays as it is.
        getCoefficientValuePlaceholders(caster);
        addSpellPlaceholders();
        TooltipNumbers.round(spellAddedPlaceholders.subList(calculated, spellAddedPlaceholders.size()));
        addPlayerCoefficientPlaceholders(caster);
        addTooltipValuePlaceholders(caster);
        return spellAddedPlaceholders;
    }

    private void addPlayerCoefficientPlaceholders(SpellCaster caster) {
        ConfigurationSection players = data.getConfigurationSection("coefficients.players");
        if (players == null) return;
        for (String key : players.getKeys(false)) {
            if (ATTRIBUTE_NAMES.contains(key)) {
                addPlayerCoefficient(caster, key, null);
                continue;
            }
            ConfigurationSection section = players.getConfigurationSection(key);
            if (section == null) continue;
            for (String attributeKey : section.getKeys(false)) {
                if (ATTRIBUTE_NAMES.contains(attributeKey)) {
                    addPlayerCoefficient(caster, attributeKey, key);
                }
            }
        }
    }

    private void addPlayerCoefficient(SpellCaster caster, String attributeKey, String section) {
        Attribute attribute = Registry.ATTRIBUTE.get(Key.key(attributeKey));
        if (attribute == null) return;
        String path = "coefficients.players." + (section == null ? "" : section + ".") + attributeKey;
        double value = ((LivingEntity) caster).getAttribute(attribute).getValue() * data.getDouble(path, 1.0);
        TextColor color = attribute == Attribute.ADVANTAGE_PHYSICAL ? ATTR_PHYSICAL_COLOR
                : attribute == Attribute.ADVANTAGE_MAGICAL ? ATTR_MAGIC_COLOR
                : attribute == Attribute.STAT_HEALINGPOWER ? ATTR_HEALING_POWER_COLOR : VALUE_COLOR;
        addTooltipValue(path, value, color);
    }

    /** Heals and shields of this skill. {@code gearShare} in its config says how much of the health from gear counts. */
    protected double byHealth(double amount) {
        return byHealth(caster, amount);
    }

    private double byHealth(LivingEntity whose, double amount) {
        return Spellbook.byHealth(whose, amount, data.getDouble("gearShare", 0));
    }

    private void addTooltipValuePlaceholders(SpellCaster caster) {
        LivingEntity living = (LivingEntity) caster;
        double physical = living.getAttribute(Attribute.ADVANTAGE_PHYSICAL).getValue();
        double magical = living.getAttribute(Attribute.ADVANTAGE_MAGICAL).getValue();
        double healingPower = Math.max(0, Math.min(
                data.getString("class", "").startsWith("assassin.") ? 80 : 100,
                living.getAttribute(Attribute.STAT_HEALINGPOWER).getValue()));
        double resistance = Spellbook.toughness(living);
        addTooltipValue("tooltip.physical", physical, ATTR_PHYSICAL_COLOR);
        addTooltipValue("tooltip.magical", magical, ATTR_MAGIC_COLOR);
        addTooltipValue("tooltip.heal", byHealth(living, data.getDouble("baseHealing")
                + data.getDouble("healingPowerCoefficient") * healingPower), ATTR_HEALING_POWER_COLOR);
        addTooltipValue("tooltip.castHeal", byHealth(living, data.getDouble("castHealBase") + 0.3 * healingPower),
                ATTR_HEALING_POWER_COLOR);
        addTooltipValue("tooltip.hitHeal", byHealth(living, data.getDouble("hitHealBase") + 0.1 * healingPower),
                ATTR_HEALING_POWER_COLOR);
        addTooltipValue("tooltip.shieldHeal", byHealth(living, data.getDouble("healAmount") + 0.12 * healingPower),
                ATTR_HEALING_POWER_COLOR);
        addTooltipValue("tooltip.holyFireImmediate", byHealth(living, 8 + 0.2 * healingPower),
                ATTR_HEALING_POWER_COLOR);
        addTooltipValue("tooltip.holyFireFinish", byHealth(living, data.getDouble("baseFinishHeal") + 0.25 * healingPower),
                ATTR_HEALING_POWER_COLOR);
        addTooltipValue("tooltip.absorb", byHealth(living, data.getDouble("baseAbsorb")
                + data.getDouble("resistanceCoefficient") * resistance), VALUE_COLOR);
        addTooltipValue("tooltip.guard", byHealth(living, data.getDouble("baseGuard")
                + data.getDouble("resistanceCoefficient") * resistance), VALUE_COLOR);
        addTooltipValue("tooltip.prevented", byHealth(living, data.getDouble("basePrevented")
                + data.getDouble("resistanceCoefficient") * resistance), VALUE_COLOR);
        addTooltipValue("tooltip.flankBonus", Math.min(data.getDouble("flankBonusMax"),
                data.getDouble("flankBonusMin") + Math.max(0, magical)
                        * data.getDouble("flankBonusMagicalCoefficient")), ATTR_MAGIC_COLOR);
        addTooltipValue("tooltip.shadowBuffer", Math.min(0.25,
                data.getDouble("baseBufferReduction")
                        + Math.min(100, Math.max(0, Math.max(
                                living.getAttribute(Attribute.RESISTANCE_PHYSICAL).getValue(),
                                living.getAttribute(Attribute.RESISTANCE_MAGICAL).getValue())) / 10)
                        * data.getDouble("resistanceCoefficient")), 2, VALUE_COLOR); // A share from 0.10 to 0.25
        addTooltipValue("tooltip.shieldBash", Math.max(0, physical)
                * data.getDouble("coefficients.players.bash.minecraft:advantage_physical"), ATTR_PHYSICAL_COLOR);
        double physicalResistance = Math.max(0, living.getAttribute(Attribute.RESISTANCE_PHYSICAL).getValue());
        double magicalResistance = Math.max(0, living.getAttribute(Attribute.RESISTANCE_MAGICAL).getValue());
        addTooltipValue("tooltip.echoPhysicalGuard", Math.min(10, 2 + physicalResistance * 0.08), VALUE_COLOR);
        addTooltipValue("tooltip.echoMagicalGuard", Math.min(10, 2 + magicalResistance * 0.08), VALUE_COLOR);
        addTooltipValue("tooltip.launchPhysicalGuard", Math.min(8, 1.5 + physicalResistance * 0.06), VALUE_COLOR);
        addTooltipValue("tooltip.launchMagicalGuard", Math.min(8, 1.5 + magicalResistance * 0.06), VALUE_COLOR);
        addTooltipValue("tooltip.celestialMagicBonus", Math.min(20, Math.max(0, magical)) * 0.2,
                ATTR_MAGIC_COLOR);
    }

    private void addTooltipValue(String name, double value, TextColor color) {
        addTooltipValue(name, value, 1, color);
    }

    private void addTooltipValue(String name, double value, int places, TextColor color) {
        spellAddedPlaceholders.add(Component.text(TooltipNumbers.format(value, places), color));
        placeholderNames.add(name);
    }

    protected void addBaseDataPlaceholdersOrdered() {
        Map<String, String> toCache = null;
        boolean cacheMiss = !Spellbook.PLACEHOLDER_CACHE.containsKey(data);
        if (cacheMiss) {
            toCache = new HashMap<>();
        }
        for (String key : data.getKeys(false)) {
            if (IGNORED_KEYS.contains(key) || key.equals("coefficients")) {
                continue;
            }
            placeholderNames.add(key);
            String value;
            if (!cacheMiss) {
                Map<String, String> cached = Spellbook.PLACEHOLDER_CACHE.get(data);
                value = cached.get(key);

                if (value == null) {
                    Object rawValue = data.get(key);
                    value = (rawValue != null) ? String.valueOf(rawValue) : "N/A";
                }
            } else {
                Object rawValue = data.get(key);
                value = (rawValue != null) ? String.valueOf(rawValue) : "N/A";
                toCache.put(key, value);
            }

            if (key.equals("cooldown") && caster != null) {
                value = TooltipNumbers.format(caster.getCooldownMillis(data) / 1000.0, 1);
            }
            spellAddedPlaceholders.add(Component.text(value, VALUE_COLOR));
        }
        if (cacheMiss) {
            Spellbook.PLACEHOLDER_CACHE.put(data, toCache);
        }
    }

    protected void getCoefficientValuePlaceholders(SpellCaster caster) {
        ConfigurationSection topSection = data.getConfigurationSection("coefficients");
        if (topSection == null) {
            return;
        }
        ConfigurationSection coefficients = topSection.getConfigurationSection("entities"); // TODO: default to entities for now
        if (coefficients == null) {
            return;
        }
        for (String key : coefficients.getKeys(false)) {
            if (ATTRIBUTE_NAMES.contains(key)) { // We have a direct attribute key, not a named section
                Attribute attribute = Registry.ATTRIBUTE.get(Key.key(key));
                if (attribute == null) {
                    continue;
                }
                double value = Spellbook.getScaledValue(data, (LivingEntity) caster, attribute);
                TextColor color = VALUE_COLOR;
                if (attribute == Attribute.ADVANTAGE_PHYSICAL) {
                    color = ATTR_PHYSICAL_COLOR;
                } else if (attribute == Attribute.ADVANTAGE_MAGICAL) {
                    color = ATTR_MAGIC_COLOR;
                } else if (attribute == Attribute.STAT_HEALINGPOWER) {
                    color = ATTR_HEALING_POWER_COLOR;
                }
                spellAddedPlaceholders.add(Component.text(value, color));
                placeholderNames.add("coefficients.entities." + key);
                continue;
            }
            ConfigurationSection section = coefficients.getConfigurationSection(key); // We got a named section
            if (section == null) {
                continue;
            }
            for (String subKey : section.getKeys(false)) {
                if (ATTRIBUTE_NAMES.contains(subKey)) {
                    Attribute attribute = Registry.ATTRIBUTE.get(Key.key(subKey));
                    if (attribute == null) {
                        continue;
                    }
                    TextColor color = VALUE_COLOR;
                    if (attribute == Attribute.ADVANTAGE_PHYSICAL) {
                        color = ATTR_PHYSICAL_COLOR;
                    } else if (attribute == Attribute.ADVANTAGE_MAGICAL) {
                        color = ATTR_MAGIC_COLOR;
                    } else if (attribute == Attribute.STAT_HEALINGPOWER) {
                        color = ATTR_HEALING_POWER_COLOR;
                    }
                    double value = Spellbook.getScaledValue(data, (LivingEntity) caster, attribute, key); // Get the value from the section, not the overall attribute
                    spellAddedPlaceholders.add(Component.text(value, color));
                    placeholderNames.add("coefficients.entities." + key + "." + subKey);
                }
            }
        }
    }

    public List<String> getPlaceholderNames() {
        return placeholderNames;
    }

    /**
     * Creates an AoE with the specified parameters
     * @param center The center location of the AoE
     * @param shape The shape of the AoE
     * @param parameters The parameters defining the AoE's dimensions
     * @param rotation Optional rotation vector for oriented shapes
     * @param duration Duration in ticks (-1 for permanent)
     * @return The created AoE
     */
    protected AoE createAoE(Location center, AoEShape shape, AoEParameters parameters, Vector rotation, long duration) {
        return new AoE(this, caster, center, shape, parameters, rotation, duration);
    }

    /**
     * Creates a circular AoE
     * @param center The center location
     * @param radius The radius of the circle
     * @param height The height of the AoE
     * @param duration Duration in ticks (-1 for permanent)
     * @return The created AoE
     */
    protected AoE createCircularAoE(Location center, double radius, double height, long duration) {
        return createAoE(center, AoEShape.CIRCLE, AoEParameters.circle(radius, height), null, duration);
    }

    /**
     * Creates a rectangular AoE
     * @param center The center location
     * @param width The width of the rectangle
     * @param length The length of the rectangle
     * @param height The height of the AoE
     * @param rotation Optional rotation vector
     * @param duration Duration in ticks (-1 for permanent)
     * @return The created AoE
     */
    protected AoE createRectangularAoE(Location center, double width, double length, double height, Vector rotation, long duration) {
        return createAoE(center, AoEShape.RECTANGLE, AoEParameters.rectangle(width, length, height), rotation, duration);
    }

    /**
     * Creates a cone AoE
     * @param center The center location
     * @param radius The radius of the cone
     * @param angle The angle of the cone in degrees
     * @param height The height of the AoE
     * @param direction The direction the cone faces
     * @param duration Duration in ticks (-1 for permanent)
     * @return The created AoE
     */
    protected AoE createConeAoE(Location center, double radius, double angle, double height, Vector direction, long duration) {
        return createAoE(center, AoEShape.CONE, AoEParameters.cone(radius, angle, height), direction, duration);
    }

    /**
     * Prepares an area on the ground in the look of this spell's discipline. Call show() on it when it is set up.
     */
    protected Telegraph telegraphCircle(Location center, double radius) {
        return inStyle(Telegraph.circle(center, radius));
    }

    /**
     * @param angle The full angle of the cone in degrees
     */
    protected Telegraph telegraphCone(Location origin, double radius, double angle, Vector direction) {
        return inStyle(Telegraph.cone(origin, radius, angle, direction));
    }

    protected Telegraph telegraphLane(Location from, Vector direction, double length, double width) {
        return inStyle(Telegraph.lane(from, direction, length, width));
    }

    /** Gives an area the look of the discipline. */
    protected Telegraph inStyle(Telegraph telegraph) {
        return telegraph.by(caster).style(TelegraphStyle.of(getClass())).shared(look.forAllies());
    }

    protected boolean lookForTarget() {
        return lookForTarget(false, range);
    }

    protected boolean lookForTarget(int range) {
        return lookForTarget(false, range);
    }

    protected boolean lookForTarget(boolean friendly) {
        return lookForTarget(friendly, range);
    }

    protected boolean lookForTarget(boolean friendly, int range) {
        RayTraceResult result = caster.getWorld().rayTraceEntities(
            caster.getEyeLocation(),
            caster.getEyeLocation().getDirection(),
            range,
            targetRaytraceSize,
            entity -> {
                if (!(entity instanceof LivingEntity)) {
                    return false;
                }
                if (entity.equals(caster)) {
                    return false;
                }
                LivingEntity living = (LivingEntity) entity;
                // For friendly targeting, we want allies (cannot attack)
                // For hostile targeting, we want enemies (can attack)
                if (friendly) {
                    return !Spellbook.canAttack(caster, living);
                } else {
                    return Spellbook.canAttack(caster, living);
                }
            }
        );

        if (result == null || result.getHitEntity() == null) {
            SpellbookFeedback.send(caster, SpellbookCommonMessages.NO_TARGET);
            return false;
        }
        if (!(result.getHitEntity() instanceof LivingEntity)) {
            SpellbookFeedback.send(caster, SpellbookCommonMessages.NO_TARGET);
            return false;
        }
        this.target = (LivingEntity) result.getHitEntity();
        return true;
    }

    /** @return whether the target lost health */
    protected boolean hit(LivingEntity target, double factor, Attribute attribute, PDamageType type) {
        return hit(target, factor, attribute, type, null);
    }

    /**
     * @param coefficients the name of the coefficients in the config, or null for the usual ones
     * @return whether the target lost health
     */
    protected boolean hit(LivingEntity target, double factor, Attribute attribute, PDamageType type, String coefficients) {
        double damage = factor * (coefficients == null
                ? Spellbook.getVariedAttributeBasedDamage(data, caster, target, true, attribute)
                : Spellbook.getVariedAttributeBasedDamage(data, caster, target, true, attribute, coefficients));
        double before = target.getHealth() + target.getAbsorptionAmount();
        CombatSourceContext.runSpell(this, () -> target.damage(damage, caster, type));
        return target.getHealth() + target.getAbsorptionAmount() < before;
    }

    /** The visible enemy closest to the crosshair. Mobs take the one they fight. */
    protected LivingEntity aimed(double reach, double degrees) {
        if (caster instanceof Mob mob && mob.getTarget() != null
                && mob.getTarget().getLocation().distanceSquared(mob.getLocation()) <= reach * reach) return mob.getTarget();
        return closestToCrosshair(reach, degrees, entity -> Spellbook.canAttack(caster, entity));
    }

    /**
     * Like {@link #aimed}, for blows with the weapon. It also finds enemies that are just out of reach, and carries the
     * caster towards them.
     */
    protected LivingEntity aimedStep(double reach, double degrees) {
        if (!(caster instanceof Player)) return aimed(reach, degrees);
        LivingEntity enemy = aimed(reach, degrees);
        if (enemy == null) {
            enemy = closestToCrosshair(reach + AimHelp.step(null), degrees, entity -> Spellbook.canAttack(caster, entity)
                    && distance(entity) <= reach + AimHelp.step(entity));
        }
        if (enemy != null) AimHelp.stepTo(caster, enemy, Math.max(1.2, reach * 0.5));
        return enemy;
    }

    /** Between the eyes of the caster and the side of a body that faces them. */
    private double distance(LivingEntity entity) {
        return caster.getEyeLocation().distance(middle(entity)) - entity.getWidth() / 2;
    }

    /** A level blow, turned a little towards the enemy it would just miss. */
    protected Vector helped(Vector blow, double reach) {
        if (!(caster instanceof Player)) return blow;
        LivingEntity enemy = aimed(reach, 35);
        return enemy == null ? blow : AimHelp.turn(caster, blow, enemy);
    }

    /** The feet of somebody where the caster saw them when they pressed the key. */
    protected Location seen(LivingEntity entity) {
        return Spellbook.getInstance().getPositionHistory().seenBy(caster, entity);
    }

    /** The visible ally closest to the crosshair: players, or creatures that fight on their side. */
    protected LivingEntity aimedAlly(double reach, double degrees) {
        return closestToCrosshair(reach, degrees, entity -> isAlly(entity) && entity != caster);
    }

    /** Whether someone counts as an ally of the caster. Animals and villagers do not. */
    protected boolean isAlly(LivingEntity entity) {
        if (entity == caster) return true;
        if (entity.isInvulnerable() || Spellbook.canAttack(caster, entity)) return false;
        return entity instanceof Player || !(caster instanceof Player) || Spellbook.getInstance().getTeamManager().isInSameTeam(caster, entity);
    }

    private LivingEntity closestToCrosshair(double reach, double degrees, Predicate<LivingEntity> filter) {
        Location eye = caster.getEyeLocation();
        Vector direction = eye.getDirection();
        LivingEntity best = null;
        double smallest = Math.toRadians(degrees);
        for (LivingEntity entity : eye.getNearbyLivingEntities(reach + 1)) {
            // The dead stay around while they fall over.
            if (entity == caster || entity.isDead() || !filter.test(entity) || !caster.hasLineOfSight(entity)) continue;
            // Where the caster saw them. Large and close creatures cover more of the view.
            BoundingBox body = entity.getBoundingBox().shift(seen(entity).subtract(entity.getLocation()));
            double angle = Facing.lookingPast(eye.toVector(), direction, body, entity.getWidth());
            if (Facing.distance(eye.toVector(), body) > reach || !(angle < smallest)) continue;
            smallest = angle;
            best = entity;
        }
        return best;
    }

    /** How long the skill winds up before it takes effect. An interrupt can stop it until then. */
    protected int castTicks() {
        return 0;
    }

    /** Whether something stopped the skill before its end. */
    public boolean isInterrupted() {
        return interrupted;
    }

    /** Whether the skill is still winding up or channeled. Buffs, areas and forms it left behind are no cast. */
    public boolean isCasting() {
        return !interrupted && !shouldRemove() && (isChanneling || currentTicks < castTicks());
    }

    /** How many ticks are left until the blow, or 0 if it already fell. */
    public int windupLeft() {
        return interrupted || shouldRemove() ? 0 : Math.max(0, castTicks() - currentTicks);
    }

    /** Whether a dodge ends the windup. Blows that fall within a moment go on, so that a dodge can be part of them. */
    protected boolean endsWithDodge() {
        return castTicks() >= LONG_WINDUP;
    }

    /** Leaves all windups that a dodge ends. They only cost a share of their cooldown. */
    public static void leaveWindups(LivingEntity caster, @Nullable SpellData except) {
        for (SpellbookSpell spell : caster.getActiveSpells().toArray(SpellbookSpell[]::new)) {
            if (!(spell instanceof SpellbookBaseSpell skill) || skill.data == except || skill.windupLeft() == 0 || !skill.endsWithDodge()) continue;
            skill.interrupt();
            long saved = Math.round(caster.getCooldownMillis(skill.data) * (1 - CombatFeel.current().windupDodgeCost()));
            if (caster.getUsedSpells().containsKey(skill.data)) caster.getUsedSpells().merge(skill.data, -saved, Long::sum);
        }
    }

    /** Whether the skill needs its caster to act: a cast, a leap, a spin or a raised guard. A stun ends it. */
    public boolean isActing() {
        return isCasting();
    }

    /** Ends everything the caster has running, including what it left behind, and cleans it up. */
    public static void endAll(LivingEntity caster) {
        for (SpellbookSpell spell : caster.getActiveSpells().toArray(SpellbookSpell[]::new)) {
            try {
                spell.interrupt();
                spell.tick(); // An interrupted spell cleans up in its next tick
            } catch (Exception e) {
                Spellbook.log("Failed to end the active spell " + spell.getId() + ": " + e);
            } finally {
                caster.getActiveSpells().remove(spell);
            }
        }
    }

    /** Stops whatever the target is doing itself. Buffs, areas and forms it left behind go on without it. */
    public static void stopActing(LivingEntity target) {
        for (SpellbookSpell spell : target.getActiveSpells().toArray(SpellbookSpell[]::new)) {
            if (spell instanceof SpellbookBaseSpell skill ? skill.isActing() : spell.isChanneling) spell.interrupt();
        }
    }

    /**
     * Stops whatever the target is casting. Players are kept from casting for another moment.
     *
     * @return whether there was anything to stop
     */
    protected boolean breakCasts(LivingEntity target) {
        if (!Spellbook.canHinder(caster, target)) return false;
        boolean stopped = false;
        for (SpellbookSpell spell : target.getActiveSpells().toArray(SpellbookSpell[]::new)) {
            if (!(spell instanceof SpellbookBaseSpell cast ? cast.isCasting() : spell.isChanneling)) continue;
            if (!stopped && Footing.withstands(caster, target)) return false;
            spell.interrupt();
            stopped = true;
        }
        if (!stopped) return false;
        if (target instanceof Player) target.addEffect(caster, Spellbook.getEffectData("Silence"), 10, 1);
        return true;
    }

    /** Whether the caster would fit there. */
    protected boolean fits(Location feet) {
        BoundingBox body = caster.getBoundingBox();
        Vector shift = feet.toVector().subtract(caster.getLocation().toVector());
        return !feet.getWorld().hasCollisionsIn(body.shift(shift).expand(-0.02).shift(0, 0.05, 0));
    }

    /** The floor at or a little below a place, or the place itself. */
    protected static Location floor(Location at) {
        RayTraceResult floor = at.getWorld().rayTraceBlocks(at.clone().add(0, 0.6, 0), new Vector(0, -1, 0), 4,
                FluidCollisionMode.NEVER, true);
        Location result = at.clone();
        if (floor != null) result.setY(floor.getHitPosition().getY());
        return result;
    }

    /** Enemies in a circle around a place, up to a bit above and below it. */
    protected Collection<LivingEntity> enemies(Location center, double radius, double height) {
        return center.getWorld().getNearbyLivingEntities(center, radius + 1, height, radius + 1, entity -> {
            if (entity == caster || !Spellbook.canAttack(caster, entity)) return false;
            Vector way = entity.getLocation().toVector().subtract(center.toVector()).setY(0);
            return way.length() - entity.getWidth() / 2 <= radius && (!(caster instanceof Player) || reaches(center, entity));
        });
    }

    /** Whether no wall is between a place and a body. A place inside of a block, such as the floor, counts from a bit above. */
    public static boolean reaches(Location center, LivingEntity entity) {
        Location from = center.clone().add(0, 1, 0);
        if (!from.getBlock().isPassable()) from = center;
        if (!from.getBlock().isPassable()) return true;
        return isFree(from, middle(entity)) || isFree(from, entity.getEyeLocation());
    }

    private static boolean isFree(Location from, Location to) {
        Vector way = to.toVector().subtract(from.toVector());
        double distance = way.length();
        return distance < 0.1 || from.getWorld().rayTraceBlocks(from, way, distance, FluidCollisionMode.NEVER, true) == null;
    }

    protected static Location middle(LivingEntity entity) {
        return entity.getLocation().add(0, entity.getHeight() * 0.55, 0);
    }
}
