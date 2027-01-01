package de.erethon.hecate.classes;

import de.erethon.hecate.Hecate;
import de.erethon.hecate.casting.SpecialActionKey;
import de.erethon.hecate.progression.LevelBonus;
import de.erethon.hecate.progression.LevelInfo;
import de.erethon.hecate.progression.LevelUtil;
import de.erethon.hecate.trait.TraitSlot;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellLibrary;
import de.erethon.spellbook.api.SpellbookAPI;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.utils.SpellbookTranslator;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class Traitline extends YamlConfiguration {

    SpellbookAPI spellbookAPI = SpellbookAPI.getInstance();
    MiniMessage mm = MiniMessage.miniMessage();
    private String id;
    private File sourceFile;
    private long loadedModified; // When the file was last changed as of loading it
    /** What the ids in the file led to, including those without a match. */
    private final Map<String, SpellData> resolvedSpells = new HashMap<>();
    private final Map<String, TraitData> resolvedTraits = new HashMap<>();
    private Component displayName;
    private final List<Component> description = new ArrayList<>();
    private int initialLevelRequirement = 0;
    private final HashMap<Integer, List<TraitLineEntry>> traitMap = new HashMap<>();
    private final Set<SpellData> spells = new HashSet<>();
    /** Hotbar slots 0 to 7 hold spells; slot 8 is the casting weapon. */
    public static final int SPELL_SLOTS = 8;
    public List<SpellData> defaultSpellSlots = new ArrayList<>();
    private SpellData ultimate;
    private final Map<SpecialActionKey, SpellData> specialActionMap = new HashMap<>();
    private final Set<TraitData> innateTraits = new HashSet<>();
    private final Map<TraitSlot, SlotOptions> traitSlots = new EnumMap<>(TraitSlot.class);
    private TextColor energyColor = TextColor.fromHexString("#00FF00");
    private @Nullable String energySymbol = "\u26A1"; // Symbol for energy in the UI
    private final List<Component> attackModifierDescription = new ArrayList<>();
    private final HashSet<String> armorTags = new HashSet<>();
    private final HashSet<String> accessoryTags = new HashSet<>();
    private final HashSet<String> weaponTags = new HashSet<>();
    private Map<Integer, LevelInfo> levelInfo = new HashMap<>();
    private final Map<Attribute, LevelBonus> levelBonuses = new HashMap<>();
    private double healthMultiplier = 1;
    private double playerDamageMultiplier = 1;
    private final Set<Integer> levelsWithMessage = new HashSet<>();

    public Traitline(File file) throws IOException, InvalidConfigurationException {
        load(file);
    }

    public String getId() {
        return id;
    }

    public Component getDisplayName() {
        return displayName;
    }

    public List<Component> getDescription() {
        return description;
    }

    public int getInitialLevelRequirement() {
        return initialLevelRequirement;
    }

    public int getSpellUnlockLevel(SpellData spell) {
        return Math.max(1, getInt("spellUnlockLevels." + spell.getId(), 1));
    }

    public HashMap<Integer, List<TraitLineEntry>> getTraitMap() {
        return traitMap;
    }

    public List<TraitLineEntry> getTraitLineEntries(int level) {
        return traitMap.get(level);
    }

    public Set<SpellData> getSpells() {
        return spells;
    }

    /** The discipline's ultimate, kept out of the regular skill slots; null if it has none. */
    public SpellData getUltimate() {
        return ultimate;
    }

    /**
     * The combat hotbar from slot 0: the regular skills in order, then the ultimate on the first
     * slot the skills leave free, so it stays within easy reach. Missing entries are null.
     */
    public List<SpellData> getHotbarLayout() {
        List<SpellData> layout = new ArrayList<>(defaultSpellSlots.subList(0, Math.min(defaultSpellSlots.size(), SPELL_SLOTS)));
        int slot = getUltimateSlot();
        if (slot < 0) {
            return layout;
        }
        if (slot == layout.size()) {
            layout.add(ultimate);
        } else {
            layout.set(slot, ultimate);
        }
        return layout;
    }

    /** The hotbar slot of the ultimate, or -1 if there is none or every spell slot is taken. */
    public int getUltimateSlot() {
        if (ultimate == null) {
            return -1;
        }
        int regular = Math.min(defaultSpellSlots.size(), SPELL_SLOTS);
        for (int i = 0; i < regular; i++) {
            if (defaultSpellSlots.get(i) == null) {
                return i;
            }
        }
        return regular < SPELL_SLOTS ? regular : -1;
    }

    public SpellData getSpecialAction(SpecialActionKey key) {
        return specialActionMap.get(key);
    }

    public Set<TraitData> getInnateTraits() {
        return innateTraits;
    }

    /** The options of a trait slot. The first one is free, and the level is never below that of the discipline. */
    public record SlotOptions(int level, List<TraitData> traits) {
        public List<String> ids() {
            return traits.stream().map(TraitData::getId).toList();
        }
    }

    /** Checks the {@code traitSlots} of a traitline file. A file without any has no trait choices and is fine. */
    public static List<String> validateTraitSlots(ConfigurationSection config) {
        List<String> problems = new ArrayList<>();
        if (!config.contains("traitSlots")) return problems;
        ConfigurationSection slots = config.getConfigurationSection("traitSlots");
        if (slots == null) {
            problems.add("traitSlots must be a section.");
            return problems;
        }
        HashSet<String> seen = new HashSet<>();
        for (String key : slots.getKeys(false)) {
            if (java.util.Arrays.stream(TraitSlot.values()).noneMatch(slot -> slot.key().equals(key))) {
                problems.add("traitSlots." + key + ": the slots are style, footwork and bond.");
                continue;
            }
            List<String> traits = slots.getStringList(key + ".traits");
            if (traits.size() != 3) {
                problems.add("traitSlots." + key + ": needs exactly three traits; the first one is free.");
            }
            for (String trait : traits) {
                if (!seen.add(trait)) problems.add("traitSlots." + key + ": '" + trait + "' is used twice.");
            }
            Object level = slots.get(key + ".level");
            if (level != null && (!(level instanceof Integer number) || number < 1 || number > 100)) {
                problems.add("traitSlots." + key + ": level must be a whole number from 1 to 100.");
            }
        }
        return problems;
    }

    /** Trait slots players choose from; empty for disciplines without traits. */
    public Map<TraitSlot, SlotOptions> getTraitSlots() {
        return traitSlots;
    }

    public TextColor getEnergyColor() {
        return energyColor;
    }

    public String getEnergySymbol() {
        return energySymbol;
    }

    public Set<String> getWeaponTags() {
        return weaponTags;
    }

    public Set<String> getArmorTags() {
        return armorTags;
    }

    public Set<String> getAccessoryTags() {
        return accessoryTags;
    }

    public Map<Integer, LevelInfo> getLevelInfo() {
        return levelInfo;
    }

    public List<Component> getAttackModifierDescription() {
        return attackModifierDescription;
    }

    @SuppressWarnings("removal")
    @Override
    public void load(File file) throws IOException, InvalidConfigurationException {
        long modified = file.lastModified();
        super.load(file);
        sourceFile = file;
        loadedModified = -1; // Stays that way if the rest fails, so the next refresh tries again
        resolvedSpells.clear();
        resolvedTraits.clear();
        description.clear();
        traitMap.clear();
        spells.clear();
        defaultSpellSlots.clear();
        ultimate = null;
        specialActionMap.clear();
        innateTraits.clear();
        traitSlots.clear();
        attackModifierDescription.clear();
        armorTags.clear();
        accessoryTags.clear();
        weaponTags.clear();
        levelInfo.clear();
        final SpellbookTranslator translator = Hecate.getInstance().getTranslator();
        id = file.getName().replace(".yml", "");

        if (contains("displayName")) {
            ConfigurationSection nameSection = getConfigurationSection("displayName");
            if (nameSection != null) {
                for (String key : nameSection.getKeys(false)) {
                    String value = nameSection.getString(key, "<no translation>");
                    Locale locale;
                    if (key.contains("de")) {
                        locale = Locale.GERMANY;
                    } else {
                        locale = Locale.US;
                    }
                    translator.registerTranslation("hecate.traitline." + id + ".name", value, locale);
                }
                displayName = Component.translatable("hecate.traitline." + id + ".name");
            } else {
                displayName = mm.deserialize(getString("displayName", "<red>ERROR"));
            }
        } else {
            displayName = mm.deserialize("<red>ERROR");
        }

        description.clear();
        if (contains("description")) {
            ConfigurationSection descriptionSection = getConfigurationSection("description");
            if (descriptionSection != null) {
                int maxLineCount = 0;
                for (String key : descriptionSection.getKeys(false)) {
                    List<String> lines = descriptionSection.getStringList(key);
                    Locale locale;
                    if (key.contains("de")) {
                        locale = Locale.GERMANY;
                    } else {
                        locale = Locale.US;
                    }
                    int i = 0;
                    for (String line : lines) {
                        translator.registerTranslation("hecate.traitline." + id + ".description." + i, line, locale);
                        i++;
                    }
                    maxLineCount = Math.max(maxLineCount, i);
                }
                // Add translatable components for each line
                for (int i = 0; i < maxLineCount; i++) {
                    description.add(Component.translatable("hecate.traitline." + id + ".description." + i));
                }
            } else {
                // Old format - fallback to direct string (for backwards compatibility)
                description.add(mm.deserialize(getString("description", "")));
            }
        }

        initialLevelRequirement = getInt("initialLevelRequirement", 0);
        String configuredEnergyColor = getString("energyColor", "#00FF00");
        // Older traitline files used this malformed green value.
        if ("#0xFF00".equalsIgnoreCase(configuredEnergyColor)) configuredEnergyColor = "#00FF00";
        energyColor = TextColor.fromCSSHexString(configuredEnergyColor);
        if (energyColor == null) energyColor = TextColor.fromHexString("#00FF00");
        energySymbol = getString("energySymbol", "\u26A1");
        if (contains("attackModifierDescription")) {
            ConfigurationSection attackModifierSection = getConfigurationSection("attackModifierDescription");
            if (attackModifierSection != null) {
                int maxLineCount = 0;
                for (String key : attackModifierSection.getKeys(false)) {
                    List<String> lines = attackModifierSection.getStringList(key);
                    Locale locale;
                    if (key.contains("de")) {
                        locale = Locale.GERMANY;
                    } else {
                        locale = Locale.US;
                    }
                    int i = 0;
                    for (String line : lines) {
                        String translationKey = "hecate.traitline." + id + ".attackmodifier." + i;
                        translator.registerTranslation(translationKey, line, locale);
                        i++;
                    }
                    maxLineCount = Math.max(maxLineCount, i);
                }
                // Add translatable components for each line
                for (int i = 0; i < maxLineCount; i++) {
                    Component comp = Component.translatable("hecate.traitline." + id + ".attackmodifier." + i);
                    attackModifierDescription.add(comp);
                }
            }
        }
        if (contains("weaponTags")) {
            weaponTags.addAll(getStringList("weaponTags"));
        }
        if (contains("armorTags")) {
            armorTags.addAll(getStringList("armorTags"));
        }
        if (contains("accessoryTags")) {
            accessoryTags.addAll(getStringList("accessoryTags"));
        }
        for (String id : getStringList("spells")) {
            SpellData spell = resolveSpell(id);
            if (spell == null) {
                Hecate.log("Unknown spell '" + id + "' found for 'spells' in traitline file " + id);
                continue;
            }
            spells.add(spell);
        }
        for (String id : getStringList("defaultSpellSlots")) {
            SpellData spell = resolveSpell(id);
            if (spell == null) {
                Hecate.log("Unknown spell '" + id + "' found for 'defaultSpellSlots' in traitline file " + id);
                continue;
            }
            defaultSpellSlots.add(spell);
        }
        String ultimateId = getString("ultimate");
        if (ultimateId != null && !ultimateId.isBlank()) {
            ultimate = resolveSpell(ultimateId);
            if (ultimate == null) {
                Hecate.log("Unknown spell '" + ultimateId + "' found for 'ultimate' in traitline file " + id);
            } else {
                defaultSpellSlots.remove(ultimate);
                spells.add(ultimate);
            }
        }
        ConfigurationSection specialActionSection = getConfigurationSection("specialActionKeys");
        if (specialActionSection != null) {
            for (String key : specialActionSection.getKeys(false)) {
                ConfigurationSection actionSection = specialActionSection.getConfigurationSection(key);
                if (actionSection == null) {
                    Hecate.log("Invalid special action key '" + key + "' found in class file " + getId());
                    continue;
                }
                SpecialActionKey actionKey = SpecialActionKey.valueOf(key.toUpperCase());
                String spellId = actionSection.getString("spell");
                if (spellId == null) {
                    Hecate.log("Invalid special action key '" + key + "' found in class file " + getId());
                    continue;
                }
                SpellData spellData = resolveSpell(spellId);
                if (spellData == null) {
                    Hecate.log("Unknown spell '" + spellId + "' found under 'spells' in class file " + getId());
                    continue;
                }
                specialActionMap.put(actionKey, spellData);
            }
        }
        for (String id : getStringList("innateTraits")) {
            TraitData trait = resolveTrait(id);
            if (trait == null) {
                Hecate.log("Unknown trait '" + id + "' found for 'innateTraits' in traitline file " + getId());
                continue;
            }
            innateTraits.add(trait);
        }
        for (TraitSlot slot : TraitSlot.values()) {
            ConfigurationSection slotSection = getConfigurationSection("traitSlots." + slot.key());
            if (slotSection == null) continue;
            List<TraitData> options = new ArrayList<>();
            for (String traitId : slotSection.getStringList("traits")) {
                TraitData trait = resolveTrait(traitId);
                if (trait == null) {
                    Hecate.log("Unknown trait '" + traitId + "' found for 'traitSlots." + slot.key() + "' in traitline file " + getId());
                    continue;
                }
                options.add(trait);
            }
            if (options.isEmpty()) continue;
            int level = Math.max(slotSection.getInt("level", slot.defaultLevel()), initialLevelRequirement);
            traitSlots.put(slot, new SlotOptions(level, List.copyOf(options)));
        }
        if (getConfigurationSection("traitLine") != null) {
            for (String key : getConfigurationSection("traitLine").getKeys(false)) {
                int level = Integer.parseInt(key);
                List<TraitLineEntry> traits = new ArrayList<>();
                for (String traitId : getConfigurationSection("traitLine." + level).getKeys(false)) {
                    ConfigurationSection traitSection = getConfigurationSection("traitLine." + level + "." + traitId);
                    TraitData traitData = resolveTrait(traitId);
                    if (traitData == null) {
                        Hecate.log("Unknown trait '" + traitId + "' found in traitline file " + id);
                        continue;
                    }
                    int levelRequirement = traitSection.getInt("levelRequirement", 0);
                    int cost = traitSection.getInt("cost", 0);
                    boolean combatOnly = traitSection.getBoolean("combatOnly", false);
                    int activeModelData = traitSection.getInt("activeModelData", 0);
                    int inactiveModelData = traitSection.getInt("inactiveModelData", 0);
                    TraitLineEntry traitLineEntry = new TraitLineEntry(traitData, levelRequirement, cost, combatOnly, activeModelData, inactiveModelData);
                    traits.add(traitLineEntry);
                }
                traitMap.put(level, traits);
            }
        }
        loadLevels(translator);
        loadedModified = modified;
    }

    private @Nullable SpellData resolveSpell(String id) {
        SpellData spell = SpellbookLookup.spell(id);
        resolvedSpells.put(id, spell);
        return spell;
    }

    private @Nullable TraitData resolveTrait(String id) {
        TraitData trait = SpellbookLookup.trait(id);
        resolvedTraits.put(id, trait);
        return trait;
    }

    private void loadLevels(SpellbookTranslator translator) {
        levelInfo.clear();
        levelBonuses.clear();
        healthMultiplier = getDouble("healthMultiplier", 1);
        if (!Double.isFinite(healthMultiplier) || healthMultiplier <= 0) {
            Hecate.log("Discipline " + id + ": healthMultiplier must be greater than 0");
            healthMultiplier = 1;
        }
        playerDamageMultiplier = getDouble("playerDamageMultiplier", 1);
        if (!Double.isFinite(playerDamageMultiplier) || playerDamageMultiplier <= 0) {
            Hecate.log("Discipline " + id + ": playerDamageMultiplier must be greater than 0");
            playerDamageMultiplier = 1;
        }
        levelsWithMessage.clear();
        // Older files have a table with one entry per level.
        ConfigurationSection table = getConfigurationSection("characterLevels");
        if (table != null) {
            for (String key : table.getKeys(false)) {
                int level = Integer.parseInt(key);
                Map<Attribute, Double> attributes = new HashMap<>();
                ConfigurationSection attributeSection = table.getConfigurationSection(key + ".attributes");
                if (attributeSection != null) {
                    for (String name : attributeSection.getKeys(false)) {
                        Attribute attribute = levelAttribute(name);
                        if (attribute != null) attributes.put(attribute, attributeSection.getDouble(name));
                    }
                }
                registerLevelMessage(translator, level, table.getConfigurationSection(key + ".message"));
                levelInfo.put(level, new LevelInfo(level, levelMessageKey(level), attributes));
            }
        }
        List<String> problems = new ArrayList<>();
        LevelBonus.read(this, problems).forEach((name, bonus) -> {
            Attribute attribute = levelAttribute(name);
            if (attribute != null) levelBonuses.put(attribute, bonus);
        });
        problems.forEach(problem -> Hecate.log("Discipline " + id + ": " + problem));
        for (int level = 1; level <= LevelUtil.MAX_CHARACTER_LEVEL; level++) {
            registerLevelMessage(translator, level, getConfigurationSection("levelUpMessage"));
            registerLevelMessage(translator, level, getConfigurationSection("levelMessages." + level));
        }
    }

    private @Nullable Attribute levelAttribute(String name) {
        NamespacedKey key = NamespacedKey.fromString(name.toLowerCase(Locale.ROOT));
        Attribute attribute = key == null ? null : Registry.ATTRIBUTE.get(key);
        if (attribute == null) Hecate.log("Unknown attribute '" + name + "' in the level bonuses of discipline " + id);
        return attribute;
    }

    private void registerLevelMessage(SpellbookTranslator translator, int level, @Nullable ConfigurationSection message) {
        if (message == null) return;
        String german = message.getString("de", "");
        String english = message.getString("en", german);
        if (english.isBlank() && german.isBlank()) return;
        translator.registerTranslation(levelMessageKey(level), withLevel(english.isBlank() ? german : english, level), Locale.US);
        translator.registerTranslation(levelMessageKey(level), withLevel(german.isBlank() ? english : german, level), Locale.GERMANY);
        levelsWithMessage.add(level);
    }

    private static String withLevel(String text, int level) {
        return text.replace("<level>", String.valueOf(level));
    }

    private String levelMessageKey(int level) {
        return "characterlevel." + id + "." + level;
    }

    /** @return the translation key of the text for reaching this level, null if there is none */
    public @Nullable String getLevelMessage(int level) {
        return levelsWithMessage.contains(level) ? levelMessageKey(level) : null;
    }

    /** @return what the discipline adds to the attributes of a character of this level */
    public Map<Attribute, Double> getBonuses(int level) {
        Map<Attribute, Double> bonuses = new HashMap<>();
        levelInfo.forEach((from, info) -> {
            if (from >= 1 && from <= level) info.getBaseAttributeBonus().forEach((attribute, bonus) -> bonuses.merge(attribute, bonus, Double::sum));
        });
        levelBonuses.forEach((attribute, bonus) -> bonuses.put(attribute, bonus.valueAt(level)));
        return bonuses;
    }

    public boolean hasBonuses() {
        return !levelInfo.isEmpty() || !levelBonuses.isEmpty() || healthMultiplier != 1;
    }

    /** @return what the maximum health of the class is multiplied with */
    public double getHealthMultiplier() {
        return healthMultiplier;
    }

    /** @return what all damage to other players is multiplied with, on top of the factor for everyone in combat.yml */
    public double getPlayerDamageMultiplier() {
        return playerDamageMultiplier;
    }

    /** Loads the file again if it was edited or Spellbook replaced one of its entries. */
    public void refreshSpellbookReferences() {
        if (sourceFile == null || isUpToDate()) {
            return;
        }
        try {
            load(sourceFile);
        } catch (IOException | InvalidConfigurationException e) {
            Hecate.log("Failed to refresh Spellbook references for discipline " + id + ": " + e.getMessage());
        }
    }

    private boolean isUpToDate() {
        SpellLibrary library = SpellbookAPI.getInstance().getLibrary();
        return sourceFile.lastModified() == loadedModified
                && resolvedSpells.entrySet().stream().allMatch(entry -> library.getSpellByID(entry.getKey()) == entry.getValue())
                && resolvedTraits.entrySet().stream().allMatch(entry -> library.getTraitByID(entry.getKey()) == entry.getValue());
    }
}
