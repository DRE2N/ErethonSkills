package de.erethon.spellbook;

import de.erethon.bedrock.chat.MessageUtil;
import de.erethon.spellbook.aoe.telegraph.TelegraphManager;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.Hostility;
import de.erethon.spellbook.api.SpellCaster;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellbookAPI;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.combat.CombatBasics;
import de.erethon.spellbook.combat.ControlImmunity;
import de.erethon.spellbook.combat.Footing;
import de.erethon.spellbook.combat.HitStop;
import de.erethon.spellbook.combat.PositionHistory;
import de.erethon.spellbook.combat.Openings;
import de.erethon.spellbook.combat.Reactions;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.teams.TeamManager;
import de.erethon.spellbook.spells.vfx.SkillDisplays;
import de.erethon.spellbook.utils.PacketRiders;
import de.erethon.spellbook.utils.PetLookup;
import de.erethon.spellbook.utils.SpellListeners;
import de.erethon.spellbook.utils.SpellbookCommonMessages;
import de.erethon.spellbook.utils.SpellbookTranslator;
import de.slikey.effectlib.EffectManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextReplacementConfig;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Vector;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Random;
import java.util.Set;

public class Spellbook {

    private static Spellbook instance;
    private final SpellbookTranslator reg = new SpellbookTranslator();
    private final SpellbookAPI api;
    private final Plugin implementer;
    private final SpellListeners spellListeners;
    private final EffectManager effectManager;
    private final TeamManager teamManager;
    private final AoEManager aoeManager;
    private final PacketRiders packetRiders;
    private final TelegraphManager telegraphManager;
    private final SkillDisplays skillDisplays;
    private final CombatBasics combatBasics;

    private final PetLookup petLookup;

    private boolean DEBUG = false;

    private static final Random random = new Random();

    private final Set<EffectData> ccEffects = new HashSet<>();
    private final Set<MissingAttribute> missingAttributes = new LinkedHashSet<>();

    public record MissingAttribute(String contentID, String attributeName, String id) {
    }

    private final EffectData stability = Bukkit.getServer().getSpellbookAPI().getLibrary().getEffectByID("Stability");
    private final EffectData resistance = Bukkit.getServer().getSpellbookAPI().getLibrary().getEffectByID("Resistance");
    private final EffectData silence = Bukkit.getServer().getSpellbookAPI().getLibrary().getEffectByID("Silence");

    public static final HashMap<SpellData, Map<String, String>> PLACEHOLDER_CACHE = new HashMap<>();

    public static final NamespacedKey PERSISTENT_CASTING_KEY = new NamespacedKey("spellbook", "cast_mode");

    /**
     * Damage is divided by this value, and the result is the maximum variance.
     * Used to make damage values slightly less predictable.
     */
    private static final int VARIANCE = 10;

    public Spellbook(Plugin implementer) {
        instance = this;
        new SpellbookCommonMessages();
        this.implementer = implementer;
        this.api = Bukkit.getServer().getSpellbookAPI();
        spellListeners = new SpellListeners(implementer);
        effectManager = new EffectManager(implementer);
        teamManager = new TeamManager();
        petLookup = new PetLookup();
        packetRiders = new PacketRiders(implementer);
        telegraphManager = new TelegraphManager(implementer);
        skillDisplays = new SkillDisplays(implementer);
        aoeManager = new AoEManager();
        combatBasics = new CombatBasics(implementer);
        Bukkit.getPluginManager().registerEvents(new HealingContext(), implementer);
        Bukkit.getPluginManager().registerEvents(new ControlImmunity(), implementer);
        ccEffects.add(api.getLibrary().getEffectByID("Stun"));
        ccEffects.add(api.getLibrary().getEffectByID("Fear"));
        ccEffects.add(api.getLibrary().getEffectByID("Slow"));
    }

    public Plugin getImplementer() {
        return implementer;
    }

    public SpellbookAPI getAPI() {
        return api;
    }

    public static Spellbook getInstance() {
        return instance;
    }

    public SpellListeners getSpellListeners() {
        return spellListeners;
    }

    public EffectManager getEffectManager() {
        return effectManager;
    }

    public TelegraphManager getTelegraphManager() {
        return telegraphManager;
    }

    public PacketRiders getPacketRiders() {
        return packetRiders;
    }

    public SkillDisplays getSkillDisplays() {
        return skillDisplays;
    }

    /** Where players were in the last ticks. */
    public PositionHistory getPositionHistory() {
        return combatBasics.history();
    }

    public HitStop getHitStop() {
        return combatBasics.hitStop();
    }

    public Openings getOpenings() {
        return combatBasics.openings();
    }

    public Reactions getReactions() {
        return combatBasics.reactions();
    }

    public AoEManager getAoEManager() {
        return aoeManager;
    }

    public TeamManager getTeamManager() {
        return teamManager;
    }

    public PetLookup getPetLookup() {
        return petLookup;
    }

    /**
     * @return a Set of all EffectData for effects that are considered crowd control effects
     */
    public Set<EffectData> getCCEffects() {
        return ccEffects;
    }

    public boolean isCCImmune(SpellCaster caster) {
        if (caster == null) {
            return false;
        }
        return caster.hasEffect(stability);
    }

    public boolean isSilenced(SpellCaster caster) {
        if (caster == null) {
            return false;
        }
        return caster.hasEffect(silence);
    }

    public boolean isResistant(SpellCaster caster) {
        if (caster == null) {
            return false;
        }
        return caster.hasEffect(resistance);
    }

    /** Toggles debug mode. In debug mode, teams are ignored, players need no energy and have no cooldowns, and additional debug messages are printed to the console.
     * @param debug whether to enable debug mode
     */
    public void setDebug(boolean debug) {
        this.DEBUG = debug;
    }

    public boolean isDebug() {
        return DEBUG;
    }

    /** Creatures keep theirs in debug mode, or they would cast all the time. */
    public static boolean hasNoCooldowns(LivingEntity caster) {
        return getInstance().DEBUG && caster instanceof Player;
    }

    public void recordMissingAttribute(String contentID, String attributeName, String id) {
        // Said once per entry. The full value of the attribute is used instead, which nobody notices in play.
        if (missingAttributes.add(new MissingAttribute(contentID, attributeName, id))) {
            implementer.getLogger().warning("[Spellbook] " + contentID + " has no coefficient for " + attributeName
                    + " (" + id + "). The full value of the attribute is used.");
        }
    }

    public Set<MissingAttribute> getMissingAttributes() {
        return Collections.unmodifiableSet(missingAttributes);
    }


    /**
     * A value, limited to a range, based on the attribute of the caster.
     */
    public static double getRangedValue(YamlConfiguration data, LivingEntity caster, LivingEntity target, Attribute attribute, double min, double max) {
        double value = getScaledValue(data, caster, target, attribute);
        if (value < min) {
            value = min;
        }
        if (value > max) {
            value = max;
        }
        return value;
    }

    public static double getRangedValue(YamlConfiguration data, LivingEntity caster, LivingEntity target, Attribute attribute, double min, double max, String id) {
        double value = getScaledValue(data, caster, target, attribute, id);
        if (value < min) {
            value = min;
        }
        if (value > max) {
            value = max;
        }
        return value;
    }

    public static double getRangedValue(YamlConfiguration data, LivingEntity caster,Attribute attribute, double min, double max) {
        double value = getScaledValue(data, caster, attribute);
        if (value < min) {
            value = min;
        }
        if (value > max) {
            value = max;
        }
        return value;
    }

    public static double getRangedValue(YamlConfiguration data, LivingEntity caster,Attribute attribute, double min, double max, String id) {
        double value = getScaledValue(data, caster, attribute, id);
        if (value < min) {
            value = min;
        }
        if (value > max) {
            value = max;
        }
        return value;
    }

    /**
     * A value, limited to a range, based on the attribute of the caster.
     */
    public static double getRangedValue(YamlConfiguration data, LivingEntity caster, LivingEntity target, Attribute attribute, double min, double max, double attributeMultiplier) {
        double value = getScaledValue(data, caster, target, attribute, attributeMultiplier);
        if (value < min) {
            value = min;
        }
        if (value > max) {
            value = max;
        }
        return value;
    }

    /**
     * A side effect that grows from min to max, for example a duration. The coefficient is the share of the way per
     * point of the attribute, so 0.002 reaches the maximum at 500 points.
     *
     * @param target the target, or null if there is none
     */
    public static double getGrowingValue(YamlConfiguration data, LivingEntity caster, LivingEntity target, Attribute attribute, double min, double max, String id) {
        return grow(getScaledValue(data, caster, target, attribute, id), min, max);
    }

    static double grow(double share, double min, double max) {
        return min + (max - min) * Math.clamp(share, 0, 1);
    }

    /**
     * Get the scaled value of an attribute.
     * <b>Only use this method if the spell can not have a target.</b>
     * @param data the SpellData file
     * @param caster the entity that cast the spell
     * @param attribute the attribute
     * @return the value of the attribute after applying the coefficients defined in the SpellData file
     *
     */
    public static double getScaledValue(YamlConfiguration data, LivingEntity caster, Attribute attribute) {
        return getScaledValue(data, caster, null, attribute, 1.0);
    }

    public static double getScaledValue(YamlConfiguration data, LivingEntity caster, Attribute attribute, String id) {
        return getScaledValue(data, caster, null, attribute, id);
    }

    /**
     * Get the scaled value of an attribute.
     * @param data the SpellData file
     * @param caster the entity that cast the spell
     * @param target the entity that is the target of the spell
     * @param attribute the attribute
     * @return the value of the attribute after applying the coefficients defined in the SpellData file
     */
    public static double getScaledValue(YamlConfiguration data, LivingEntity caster, LivingEntity target, Attribute attribute) {
        return getScaledValue(data, caster, target, attribute, 1.0);
    }

    /**
     * Get the scaled value of an attribute.
     * @param data the SpellData file
     * @param caster the entity that cast the spell
     * @param target the entity that is the target of the spell
     * @param attribute the attribute
     * @param multiplier an optional multiplier of the result
     * @return the value of the attribute after applying the coefficients defined in the SpellData file and the multiplier
     */
    public static double getScaledValue(YamlConfiguration data, LivingEntity caster, LivingEntity target, Attribute attribute, double multiplier) {
        if (target instanceof Player) {
            return getScaledValue(data, caster, true, attribute, multiplier);
        }
        return getScaledValue(data, caster, false, attribute, multiplier);
    }

    public static double getScaledValue(YamlConfiguration data, LivingEntity caster, LivingEntity target, Attribute attribute, String id) {
        if (target instanceof Player) {
            return getScaledValue(data, caster, true, attribute, id);
        }
        return getScaledValue(data, caster, false, attribute, id);
    }

    private static double getScaledValue(YamlConfiguration data, LivingEntity caster, boolean pvp, Attribute attribute, double multiplier) {
        String coefficientPath = defaultCoefficientPath(data, pvp, attribute.getKey().toString());
        if (coefficientPath == null) {
            recordMissingAttribute(data, attribute, pvp ? "players.default" : "entities.default");
            return caster.getAttribute(attribute).getValue() * multiplier;
        }
        return (caster.getAttribute(attribute).getValue() * data.getDouble(coefficientPath, 1.0)) * multiplier;
    }

    private static double getScaledValue(YamlConfiguration data, LivingEntity caster, boolean pvp, Attribute attribute, String id) {
        String coefficientPath = coefficientPath(pvp, id, attribute.getKey().toString());
        if (pvp) {
            if (!data.contains(coefficientPath)) {
                recordMissingAttribute(data, attribute, "players." + id);
                return getScaledValue(data, caster, true, attribute, 1.0);
            }
        }
        else {
            if (!data.contains(coefficientPath)) {
                recordMissingAttribute(data, attribute, "entities." + id);
                return getScaledValue(data, caster, false, attribute, 1.0);
            }
        }
        return (caster.getAttribute(attribute).getValue() * data.getDouble(coefficientPath, 1.0));
    }

    /**
     * The usual coefficient of a skill stands directly below the target group or in its "damage" section.
     *
     * @return the path, or null if there is none
     */
    static String defaultCoefficientPath(ConfigurationSection data, boolean pvp, String attributeKey) {
        String direct = coefficientPath(pvp, null, attributeKey);
        if (data.contains(direct)) return direct;
        String damage = coefficientPath(pvp, "damage", attributeKey);
        return data.contains(damage) ? damage : null;
    }

    static String coefficientPath(boolean pvp, String id, String attributeKey) {
        String targetGroup = pvp ? "players" : "entities";
        String metric = id == null || id.isBlank() ? "" : id + ".";
        return "coefficients." + targetGroup + "." + metric + attributeKey;
    }

    /**
     * Heals and shields are written for a caster with 100 health and grow with the health the caster's level gives.
     *
     * @return the amount for this caster
     */
    public static double byHealth(LivingEntity caster, double amount) {
        AttributeInstance health = caster.getAttribute(Attribute.MAX_HEALTH);
        return health == null ? Math.max(0, amount) : byHealth(health.getBaseValue(), amount);
    }

    /**
     * @param gearShare how much of the health from gear counts as well, for heals and shields that protect others
     * @see #byHealth(LivingEntity, double)
     */
    public static double byHealth(LivingEntity caster, double amount, double gearShare) {
        AttributeInstance health = caster.getAttribute(Attribute.MAX_HEALTH);
        if (health == null) return Math.max(0, amount);
        double base = health.getBaseValue();
        return byHealth(base + Math.max(0, health.getValue() - base) * Math.clamp(gearShare, 0, 1), amount);
    }

    static double byHealth(double baseHealth, double amount) {
        return Math.max(0, amount) * Math.max(1, baseHealth) / 100;
    }

    /** @return 0 to 100 points for both resistances, used by shields. 1000 resistance in total are worth 100 points. */
    public static double toughness(LivingEntity caster) {
        AttributeInstance physical = caster.getAttribute(Attribute.RESISTANCE_PHYSICAL);
        AttributeInstance magical = caster.getAttribute(Attribute.RESISTANCE_MAGICAL);
        return toughness(physical == null ? 0 : physical.getValue(), magical == null ? 0 : magical.getValue());
    }

    static double toughness(double physical, double magical) {
        return Math.min(100, (Math.max(0, physical) + Math.max(0, magical)) / 10);
    }

    /**
     * @param damage initial damage value
     * @param entity the entity that dealt the damage
     * @param canCrit if this damage can crit
     * @return the damage value after applying crit chance & damage, as well as random variation.
     */
    public static double getVariedDamage(double damage, LivingEntity entity, boolean canCrit) {
        if (!Double.isFinite(damage) || damage <= 0) {
            return 0;
        }
        double maxVariance = damage / VARIANCE;
        maxVariance = Math.max(1, maxVariance);
        double variance = -maxVariance + random.nextDouble(maxVariance * 2);
        damage = Math.max(0, damage + variance);
        if (canCrit) {
            double chance = Math.max(0, Math.min(100, entity.getAttribute(Attribute.STAT_CRIT_CHANCE).getValue()));
            if (random.nextDouble(100) < chance) {
                double bonus = Math.max(0, Math.min(250, entity.getAttribute(Attribute.STAT_CRIT_DAMAGE).getValue()));
                damage *= 1.5 + bonus / 100.0;
            }
        }
        return damage;
    }

    public static double getVariedAttributeBasedDamage(YamlConfiguration data, LivingEntity caster, LivingEntity target, boolean canCrit, Attribute attribute) {
        double damage = getScaledValue(data, caster, target, attribute);
        return getVariedDamage(damage, caster, canCrit);
    }

    public static double getVariedAttributeBasedDamage(YamlConfiguration data, LivingEntity caster, LivingEntity target, boolean canCrit, Attribute attribute, String id) {
        double damage = getScaledValue(data, caster, target, attribute, id);
        return getVariedDamage(damage, caster, canCrit);
    }

    public static boolean canAttack(LivingEntity attacker, LivingEntity target) {
        if (attacker == null || target == null) {
            return false;
        }
        if (attacker == target) {
            return false;
        }
        if (getInstance().DEBUG) {
            return true;
        }
        if (target.isInvulnerable()) {
            return false;
        }
        return !getInstance().getTeamManager().isOnSameSide(attacker, target);
    }

    /**
     * Whether the caster may move, hold or interrupt the target. Plugins that protect players decide, as they do for
     * harmful effects. Damage is not asked here.
     */
    public static boolean canHinder(LivingEntity caster, LivingEntity target) {
        return Hostility.allows(caster, target) && (caster == target || !Footing.isDodging(target));
    }

    /**
     * Moves another creature, unless it is protected from the caster, dodges or has Stability. Every push, pull and launch
     * of a skill goes through here.
     *
     * @return whether it was moved
     */
    public static boolean push(LivingEntity caster, LivingEntity target, Vector velocity) {
        if (!Hostility.allows(caster, target)) return false;
        Vector arriving = Footing.arriving(caster, target, velocity);
        if (arriving == null) return false;
        target.setVelocity(arriving);
        return true;
    }

    /**
     * Whether the viewer fights on the side of the caster. Unlike {@link #canAttack} this is false for the caster and
     * does not change while someone cannot be hurt. Creatures without a team are nobody's allies.
     */
    public static boolean isAlly(LivingEntity caster, LivingEntity viewer) {
        if (caster == null || viewer == null || caster == viewer || getInstance().DEBUG) {
            return false;
        }
        TeamManager teams = getInstance().getTeamManager();
        return teams.isInSameGroup(caster, viewer)
                || teams.isInSameTeam(caster, viewer) && (caster instanceof Player || teams.getTeam(caster) != null);
    }

    public static Color parseColor(String input) {
        if (input.startsWith("#")) {
            return Color.fromRGB(Integer.parseInt(input.substring(1)));
        } else {
            return Color.fromRGB(Integer.parseInt(input));
        }
    }

    public static SpellData getSpellData(String id) {
        return getInstance().getAPI().getLibrary().getSpellByID(id);
    }

    public static TraitData getTraitData(String id) {
        return getInstance().getAPI().getLibrary().getTraitByID(id);
    }

    public static EffectData getEffectData(String id) {
        EffectData data = getInstance().getAPI().getLibrary().getEffectByID(id);
        if (data == null) {
            log("EffectData with ID " + id + " not found!");
        }
        return data;
    }
    
    public static void log(String message) {
        getInstance().getImplementer().getLogger().info("[Spellbook] " + message);
    }

    private static void recordMissingAttribute(YamlConfiguration data, Attribute attribute, String id) {
        getInstance().recordMissingAttribute(contentID(data), attribute.getKey().toString(), id);
    }

    private static String contentID(YamlConfiguration data) {
        if (data instanceof SpellData spellData) {
            return spellData.getId();
        }
        if (data instanceof EffectData effectData) {
            return effectData.getId();
        }
        if (data instanceof TraitData traitData) {
            return traitData.getId();
        }
        return data.getString("id", "unknown");
    }

    public SpellbookTranslator getTranslator() {
        return reg;
    }
}


