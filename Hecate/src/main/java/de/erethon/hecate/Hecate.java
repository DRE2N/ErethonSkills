package de.erethon.hecate;

import de.erethon.aergia.Aergia;
import de.erethon.aergia.group.Group;
import de.erethon.hecate.ui.ControlLine;
import de.erethon.hecate.combat.CombatConfig;
import de.erethon.hecate.combat.CombatPreferences;
import de.erethon.hecate.combat.DodgeConfig;
import de.erethon.hecate.combat.UltimateConfig;
import de.erethon.hecate.combat.DodgeListener;
import de.erethon.hecate.combat.FlowConfig;
import de.erethon.hecate.combat.SwingCancelListener;
import de.erethon.bedrock.compatibility.Internals;
import de.erethon.bedrock.database.BedrockDBConnection;
import de.erethon.bedrock.plugin.EPlugin;
import de.erethon.bedrock.plugin.EPluginSettings;
import de.erethon.hecate.charselection.CharacterLobby;
import de.erethon.hecate.arenas.ArenaManager;
import de.erethon.hecate.data.DatabaseManager;
import de.erethon.hecate.data.HCharacter;
import de.erethon.hecate.classes.HClass;
import de.erethon.hecate.classes.SpellbookLookup;
import de.erethon.hecate.classes.Traitline;
import de.erethon.hecate.commands.HecateCommandCache;
import de.erethon.hecate.combatlog.CombatLogManager;
import de.erethon.hecate.listeners.EntityListener;
import de.erethon.hecate.listeners.HPlayerListener;
import de.erethon.hecate.progression.LevelMessages;
import de.erethon.hecate.progression.CombatProgression;
import de.erethon.hecate.progression.LevelUtil;
import de.erethon.hecate.translations.TranslationManager;
import de.erethon.hecate.ui.BankInventory;
import de.erethon.hecate.ui.EntityStatusDisplayManager;
import de.erethon.hecate.ui.ClassDialog;
import de.erethon.hecate.ui.DamageNumbers;
import de.erethon.hecate.ui.DisciplineDialog;
import de.erethon.hecate.util.ResourcePackServer;
import de.erethon.hecate.web.WebAccountService;
import de.erethon.hecate.web.WebInventoryService;
import de.erethon.spellbook.utils.SpellbookFeedback;
import de.erethon.spellbook.utils.SpellbookTranslator;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellbookAPI;
import de.erethon.spellbook.api.SpellbookSpell;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.spells.SpellbookBaseSpell;
import net.kyori.adventure.translation.GlobalTranslator;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pig;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.UUID;
import java.util.Map;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class Hecate extends EPlugin {

    private CombatConfig combatConfig = CombatConfig.defaults();
    private final Map<UUID, CombatPreferences> combatPreferences = new HashMap<>();
    private de.erethon.hecate.hint.HintManager hintManager;
    private de.erethon.hecate.hint.HintDialog hintDialog;
    private de.erethon.hecate.mastery.MasteryManager masteryManager;
    private de.erethon.hecate.mastery.TravelLooks travelLooks;
    private de.erethon.hecate.mastery.MasteryListener masteryListener;
    private de.erethon.hecate.mastery.MasteryDialog masteryDialog;
    private de.erethon.hecate.trait.TraitManager traitManager;
    private de.erethon.hecate.ui.TraitDialog traitDialog;

    private static Hecate instance;

    public static File PLAYERS;
    public static File INVENTORIES;
    public static File CLASSES;
    public static File TRAITLINES;

    private Spellbook spellbook;
    private HecateCommandCache commands;
    private ArenaManager arenaManager;
    private DatabaseManager databaseManager;
    private WebAccountService webAccountService;
    private WebInventoryService webInventoryService;
    private String webLoginUrl = "";
    private EntityStatusDisplayManager statusDisplayManager;
    private DamageNumbers damageNumbers;
    private DisciplineDialog disciplineDialog;
    private ClassDialog classDialog;
    private TranslationManager translationManager;
    private CombatLogManager combatLogManager;
    private ResourcePackServer resourcePackServer;
    private final Set<Traitline> traitlines = new HashSet<>();
    private final Set<HClass> hClasses = new HashSet<>();
    private CharacterLobby lobby;

    private CombatAlpha combatAlpha = CombatAlpha.OFF;
    private CombatProgression combatProgression;
    public volatile boolean ready = false;
    private final GlobalTranslator translator = GlobalTranslator.translator();
    private SpellbookTranslator reg;

    public Hecate() {
        settings = EPluginSettings.builder()
                .internals(Internals.v1_18_R2)
                .forcePaper(true)
                .economy(true)
                .build();
    }

    @Override
    public void onEnable() {
        super.onEnable();
        instance = this;
        loadCore();
    }

    public void loadCore() {
        spellbook = new Spellbook(this);
        spellbook.getTeamManager().addGroupCheck(Hecate::isInSameGroup);
        reg = spellbook.getTranslator();

        // Initialize translation manager early
        translationManager = new TranslationManager(this);

        File environmentFile = environmentFile();
        YamlConfiguration config = YamlConfiguration.loadConfiguration(environmentFile);
        combatAlpha = CombatAlpha.read(config, getLogger()::warning);
        combatProgression = new CombatProgression(this, combatAlpha.path());
        if (combatAlpha.enabled()) getLogger().info("This server only has combat: " + combatAlpha);
        try {
            BedrockDBConnection connection = new BedrockDBConnection(config.getString("dbUrl"),
                    config.getString("dbUser"),
                    config.getString("dbPassword"),
                    "org.postgresql.ds.PGSimpleDataSource");
            databaseManager = new DatabaseManager(connection);
            webAccountService = new WebAccountService(databaseManager, config.getString("webSessionSecret"),
                    config.getBoolean("webSetupIpCheck", true));
            webInventoryService = new WebInventoryService(databaseManager);
            webLoginUrl = config.getString("webLoginUrl", "");
        }
        catch (Exception e) {
            Hecate.log("Failed to connect to database. Hecate will not work.");
            e.printStackTrace();
            return;
        }
        try {
            resourcePackServer = new ResourcePackServer(this, config);
        } catch (IOException e) {
            getLogger().severe("Could not start resource pack server: " + e.getMessage());
        }
        initFolders();
        instantiate();
        registerCommands();
        getServer().getPluginManager().registerEvents(combatLogManager, this);
        getServer().getPluginManager().registerEvents(new HPlayerListener(), this);
        // In combat mode the HUD shows the spell messages, nothing else gets into the action bar.
        SpellbookFeedback.setHudOwner(entity -> {
            if (!(entity instanceof org.bukkit.entity.Player player)) return false;
            var character = databaseManager.getCurrentCharacter(player);
            return character != null && character.isInCastMode();
        });
        getServer().getPluginManager().registerEvents(new EntityListener(), this);
        loadCombatConfig();
        getServer().getPluginManager().registerEvents(new DodgeListener(this), this);
        getServer().getPluginManager().registerEvents(new SwingCancelListener(this), this);
        getServer().getPluginManager().registerEvents(new de.erethon.hecate.combat.WeaponWearListener(this), this);
        hintManager = new de.erethon.hecate.hint.HintManager(this);
        hintDialog = new de.erethon.hecate.hint.HintDialog(hintManager);
        getServer().getPluginManager().registerEvents(new de.erethon.hecate.hint.HintListener(this, hintManager), this);
        getServer().getPluginManager().registerEvents(new de.erethon.hecate.progression.ItemLossListener(this), this);
        masteryManager = new de.erethon.hecate.mastery.MasteryManager(this);
        travelLooks = new de.erethon.hecate.mastery.TravelLooks(masteryManager);
        travelPlaces = new de.erethon.hecate.mastery.TravelPlaces(new File(getDataFolder(), "travelPlaces.yml"));
        masteryListener = new de.erethon.hecate.mastery.MasteryListener(this, masteryManager);
        masteryDialog = new de.erethon.hecate.mastery.MasteryDialog(masteryManager, masteryListener);
        getServer().getPluginManager().registerEvents(masteryListener, this);
        getServer().getScheduler().runTaskTimer(this, masteryListener::checkMovement, 40, 1);
        loadMasteryConfig();
        loadTravelLooks();
        traitManager = new de.erethon.hecate.trait.TraitManager(this);
        getServer().getPluginManager().registerEvents(traitManager, this);
        loadTrialConfig();
        loadTraitlines();
        loadClasses();
        disciplineDialog = new DisciplineDialog(this);
        classDialog = new ClassDialog(this);
        traitDialog = new de.erethon.hecate.ui.TraitDialog(this, traitManager);
        registerTranslations();
        translator.addSource(reg);
        createPlaceholderDefinitions(Bukkit.getWorlds().get(0));
        ready = true;
        // Tyche enables after Hecate, so initialize its currencies once plugins have loaded.
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (Bukkit.getPluginManager().isPluginEnabled("Tyche")) {
                LevelUtil.createCurrencies();
                getServer().getPluginManager().registerEvents(new de.erethon.hecate.progression.ExperienceListener(), this);
                File levelMessagesFile = new File(getDataFolder(), "levelMessages.yml");
                if (!levelMessagesFile.exists()) {
                    return;
                }
                try {
                    new LevelMessages().load(levelMessagesFile);
                } catch (IOException | InvalidConfigurationException e) {
                    Hecate.log("Failed to load level messages from " + levelMessagesFile.getName() + ". Please check the file for errors.");
                    e.printStackTrace();
                }
            }
        }, 30);
    }

    private void registerTranslations() {
        for (SpellData data : spellbook.getAPI().getLibrary().getLoaded().values()) {
            if (data.contains("name")) {
                ConfigurationSection nameSection = data.getConfigurationSection("name");
                if (nameSection == null) {
                    Hecate.log("Spell " + data.getId() + " has no name.");
                    continue;
                }
                for (String key : nameSection.getKeys(false)) {
                    String value = nameSection.getString(key, "<no translation>");
                    Locale locale = contentLocale(key, "the name of spell " + data.getId());
                    if (locale == null) continue;
                    reg.registerTranslation("hecate.spellbook.spell.name." + data.getId(), value, locale);
                }
            }
            if (data.contains("description")) {
                ConfigurationSection descriptionSection = data.getConfigurationSection("description");
                if (descriptionSection == null) {
                    Hecate.log("Spell " + data.getId() + " has no description.");
                    continue;
                }
                int maxLineCount = 0;  // We need to know this for lore rendering
                for (String key : descriptionSection.getKeys(false)) {
                    List<String> value = descriptionSection.getStringList(key);
                    Locale locale = contentLocale(key, "the description of spell " + data.getId());
                    if (locale == null) continue;
                    int i = 0;
                    for (String line : ControlLine.add(value, ControlLine.of("spells", data.getString("class")), locale == Locale.GERMANY)) {
                        reg.registerTranslation("hecate.spellbook.spell.description." + data.getId() + "." + i, line, locale);
                        i++;
                    }
                    maxLineCount = Math.max(maxLineCount, i);
                }
                data.setDescriptionLineCount(maxLineCount);
            }
        }
        for (TraitData data : spellbook.getAPI().getLibrary().getLoadedTraits().values()) {
            if (data.contains("name")) {
                ConfigurationSection nameSection = data.getConfigurationSection("name");
                if (nameSection == null) {
                    Hecate.log("Trait " + data.getId() + " has no name.");
                    continue;
                }
                for (String key : nameSection.getKeys(false)) {
                    String value = nameSection.getString(key, "<no translation>");
                    Locale locale = contentLocale(key, "the name of trait " + data.getId());
                    if (locale == null) continue;
                    reg.registerTranslation("hecate.spellbook.trait.name." + data.getId(), value, locale);
                }
            }
            if (data.contains("description")) {
                ConfigurationSection descriptionSection = data.getConfigurationSection("description");
                if (descriptionSection == null) {
                    Hecate.log("Trait " + data.getId() + " has no description.");
                    continue;
                }
                int maxLineCount = 0;
                for (String key : descriptionSection.getKeys(false)) {
                    List<String> value = descriptionSection.getStringList(key);
                    Locale locale = contentLocale(key, "the description of trait " + data.getId());
                    if (locale == null) continue;
                    int i = 0;
                    for (String line : ControlLine.add(value, ControlLine.of("traits", data.getString("class")), locale == Locale.GERMANY)) {
                        reg.registerTranslation("hecate.spellbook.trait.description." + data.getId() + "." + i, line, locale);
                        i++;
                    }
                    maxLineCount = Math.max(maxLineCount, i);
                }
                data.setDescriptionLineCount(maxLineCount);
            }
        }
    }

    private String ensureWebSessionSecret(YamlConfiguration config, File environmentFile) throws IOException {
        String configured = config.getString("webSessionSecret");
        if (configured != null && !configured.isBlank()) {
            return configured;
        }
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        String generated = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        config.set("webSessionSecret", generated);
        config.save(environmentFile);
        Hecate.log("Generated webSessionSecret in " + environmentFile.getName() + ". Existing web sessions will need to log in once.");
        return generated;
    }

    private File environmentFile() {
        return new File(Bukkit.getWorldContainer(), "environment.yml");
    }

    private void createPlaceholderDefinitions(World world ) {
        Hecate.log("Creating placeholder definitions...");
        Pig pig = world.spawn(world.getSpawnLocation(), Pig.class);
        pig.setPersistent(false);
        pig.setInvisible(true);
        for (SpellData data : spellbook.getAPI().getLibrary().getLoaded().values()) {
            // We need some entity
            SpellbookSpell spell = data.getActiveSpell(pig);
            if (spell != null) {
                spell.getPlaceholders(pig);
                if (spell instanceof SpellbookBaseSpell baseSpell) {
                    List<String> placeholders = new ArrayList<>(baseSpell.getPlaceholderNames());
                    int num = 0;
                    for (String placeholder : placeholders) {
                        data.set("availablePlaceholders." + num, placeholder);
                        num++;
                    }
                    data.setComments("availablePlaceholders", List.of("This list contains all placeholders that can be used in this spell.",
                            "You can use those placeholders in the description with",
                            "<arg:(index of placeholder)>. Example: <arg:1> for the first placeholder."));
                }
                try {
                    data.save(data.getFile());
                } catch (IOException e) {
                    Hecate.log("Failed to save spell data for " + data.getId() + " after creating placeholder definitions.");
                    throw new RuntimeException(e);
                }
            }
        }
        pig.remove();
        Hecate.log("Done. Created placeholder definitions for " + spellbook.getAPI().getLibrary().getLoaded().size() + " spells.");
    }

    @Override
    public void onDisable() {
        try {
            stopFeatures();
        } finally { // Whatever goes wrong before, the players still have to be saved
            if (databaseManager != null) databaseManager.close();
        }
    }

    private void stopFeatures() {
        BankInventory.closeAll(); // While their listeners are still there, and before the inventories are saved
        if (statusDisplayManager != null) statusDisplayManager.close();
        if (damageNumbers != null) damageNumbers.close();
        if (masteryListener != null) masteryListener.dismissAll();
        if (masteryManager != null) masteryManager.shutdown();
        if (traitManager != null) traitManager.shutdown();
        if (combatLogManager != null) {
            combatLogManager.shutdown();
        }
        if (arenaManager != null) {
            arenaManager.shutdown();
        }
        if (resourcePackServer != null) {
            resourcePackServer.close();
        }
        if (spellbook != null) spellbook.getTelegraphManager().shutdown();
        Bukkit.getScheduler().cancelTasks(this);
        HandlerList.unregisterAll(this);
    }

    public ResourcePackServer getResourcePackServer() {
        return resourcePackServer;
    }

    public void reloadContent() {
        File environmentFile = environmentFile();
        YamlConfiguration config = YamlConfiguration.loadConfiguration(environmentFile);
        try {
            ensureWebSessionSecret(config, environmentFile);
        } catch (IOException e) {
            Hecate.log("Failed to save webSessionSecret to " + environmentFile.getName() + ".");
            e.printStackTrace();
        }
        loadCombatConfig();
        loadMasteryConfig();
        loadTravelLooks();
        travelPlaces.load();
        loadTrialConfig();
        reloadLobby();
        traitlines.clear();
        hClasses.clear();
        SpellbookLookup.reloadLibrary();
        loadTraitlines();
        loadClasses();
        registerTranslations();
    }

    private void loadClasses() {
        File[] files = CLASSES.listFiles();
        if (files == null) {
            Hecate.log("Loaded 0 classes.");
            return;
        }
        for (File file : files) {
            if (file.getName().endsWith(".yml")) {
                try {
                    hClasses.add(new HClass(file));
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
        }
        Hecate.log("Loaded " + hClasses.size() + " classes.");
    }

    private void loadTraitlines() {
        File[] files = TRAITLINES.listFiles();
        if (files == null) {
            Hecate.log("Loaded 0 traitlines.");
            return;
        }
        for (File file : files) {
            if (file.getName().endsWith(".yml")) {
                try {
                    traitlines.add(new Traitline(file));
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
        }
        Hecate.log("Loaded " + traitlines.size() + " traitlines.");
    }

    /** plugins/Hecate/combat.yml, created from the bundled defaults if missing. */
    public void loadCombatConfig() {
        File file = new File(getDataFolder(), "combat.yml");
        if (!file.exists()) {
            saveResource("combat.yml", false);
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        for (String problem : CombatConfig.validate(yaml)) {
            Hecate.log("combat.yml: " + problem);
        }
        combatConfig = CombatConfig.load(yaml);
        HealingContext.setPlayerDamageMultiplier(combatConfig.pvp().damageMultiplier());
        HealingContext.setDisciplineMultiplier(player -> {
            HCharacter character = databaseManager == null ? null : databaseManager.getCurrentCharacter(player);
            return character == null || character.getTraitline() == null ? 1 : character.getTraitline().getPlayerDamageMultiplier();
        });
        de.erethon.spellbook.combat.CombatFeel.use(combatConfig.feel());
    }

    /** plugins/Hecate/masteries.yml, created from the bundled defaults if missing. */
    public void loadMasteryConfig() {
        File file = new File(getDataFolder(), "masteries.yml");
        if (!file.exists()) {
            saveResource("masteries.yml", false);
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        for (String problem : de.erethon.hecate.mastery.MasteryConfig.validate(yaml)) {
            Hecate.log("masteries.yml: " + problem);
        }
        if (masteryManager != null) {
            masteryManager.apply(de.erethon.hecate.mastery.MasteryConfig.load(yaml));
        }
    }

    /** plugins/Hecate/travelLooks.yml, created from the bundled defaults if missing. */
    public void loadTravelLooks() {
        File file = new File(getDataFolder(), "travelLooks.yml");
        if (!file.exists()) {
            saveResource("travelLooks.yml", false);
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        for (String problem : de.erethon.hecate.mastery.TravelLookConfig.validate(yaml)) {
            Hecate.log("travelLooks.yml: " + problem);
        }
        if (travelLooks != null) {
            travelLooks.apply(de.erethon.hecate.mastery.TravelLookConfig.load(yaml));
        }
    }

    private de.erethon.hecate.mastery.TravelPlaces travelPlaces;

    public de.erethon.hecate.mastery.TravelPlaces getTravelPlaces() {
        return travelPlaces;
    }

    public de.erethon.hecate.mastery.MasteryListener getMasteryListener() {
        return masteryListener;
    }

    public de.erethon.hecate.mastery.TravelLooks getTravelLooks() {
        return travelLooks;
    }

    /** plugins/Hecate/trials.yml, created from the bundled defaults if missing. */
    public void loadTrialConfig() {
        File file = new File(getDataFolder(), "trials.yml");
        if (!file.exists()) {
            saveResource("trials.yml", false);
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        for (String problem : de.erethon.hecate.trait.TrialConfig.validate(yaml)) {
            Hecate.log("trials.yml: " + problem);
        }
        if (traitManager != null) {
            traitManager.apply(de.erethon.hecate.trait.TrialConfig.load(yaml));
        }
    }

    public de.erethon.hecate.trait.TraitManager getTraitManager() {
        return traitManager;
    }

    public de.erethon.hecate.ui.TraitDialog getTraitDialog() {
        return traitDialog;
    }

    public de.erethon.hecate.hint.HintManager getHintManager() {
        return hintManager;
    }

    public de.erethon.hecate.hint.HintDialog getHintDialog() {
        return hintDialog;
    }

    public de.erethon.hecate.mastery.MasteryManager getMasteryManager() {
        return masteryManager;
    }

    public de.erethon.hecate.mastery.MasteryDialog getMasteryDialog() {
        return masteryDialog;
    }

    public DodgeConfig getDodgeConfig() {
        return combatConfig.dodge();
    }

    /** With the controls the player chose. */
    public DodgeConfig getDodgeConfig(Player player) {
        return combatConfig.dodge().with(getCombatPreferences(player));
    }

    public CombatPreferences getCombatPreferences(Player player) {
        return combatPreferences.getOrDefault(player.getUniqueId(), CombatPreferences.DEFAULT);
    }

    /** Lasts until the player leaves, so whoever stores the choice has to set it on every join. */
    public void setCombatPreferences(Player player, CombatPreferences preferences) {
        combatPreferences.put(player.getUniqueId(), preferences);
    }

    public void forgetCombatPreferences(Player player) {
        combatPreferences.remove(player.getUniqueId());
    }

    public UltimateConfig getUltimateConfig() {
        return combatConfig.ultimate();
    }

    public FlowConfig getFlowConfig() {
        return combatConfig.flow();
    }

    public void initFolders() {
        initFolder(getDataFolder());
        initFolder(PLAYERS = new File(getDataFolder(), "players"));
        initFolder(INVENTORIES = new File(getDataFolder(), "inventories"));
        initFolder(CLASSES = new File(getDataFolder(), "classes"));
        initFolder(TRAITLINES = new File(getDataFolder(), "traitlines"));
    }

    public void initFolder(File folder) {
        if (!folder.exists()) {
            folder.mkdir();
        }
    }

    public void instantiate() {
        statusDisplayManager = new EntityStatusDisplayManager();
        damageNumbers = new DamageNumbers(this);
        arenaManager = new ArenaManager(this);
        combatLogManager = new CombatLogManager(this);
    }

    public void registerCommands() {
        setCommandCache(commands = new HecateCommandCache(this));
        commands.register(this);
    }

    /* getter */

    private static boolean isInSameGroup(Player first, Player second) {
        // In an arena only its teams count, because a group can be split between them.
        ArenaManager arenas = getInstance().getArenaManager();
        if (arenas != null && (arenas.isInMatch(first.getUniqueId()) || arenas.isInMatch(second.getUniqueId()))) {
            return false;
        }
        if (!Bukkit.getPluginManager().isPluginEnabled("Aergia")) {
            return false;
        }
        Group group = Aergia.inst().getGroupManager().getGroup(first);
        return group != null && group.contains(second);
    }

    public Spellbook getSpellbook() {
        return spellbook;
    }

    public SpellbookAPI getAPI() {
        return spellbook.getAPI();
    }

    /** @return the rules of a server that only has combat, all off on a usual one */
    public CombatAlpha getCombatAlpha() {
        return combatAlpha;
    }

    /** @return what players have unlocked there. On a usual server, everything is open. */
    public CombatProgression getCombatProgression() {
        return combatProgression;
    }

    public DatabaseManager getDatabaseManager() {
        return databaseManager;
    }

    public WebAccountService getWebAccountService() {
        return webAccountService;
    }

    /** @return where the website logs players in, like https://erethon.de/_auth, or an empty text if there is none */
    public String getWebLoginUrl() {
        return webLoginUrl;
    }

    public WebInventoryService getWebInventoryService() {
        return webInventoryService;
    }

    public CharacterLobby getLobbyInUse() {
        // Kept, as creating one reads its file. One that cannot be used is read again: it may just have been set up.
        if (lobby == null || !lobby.isUsable()) {
            lobby = new CharacterLobby("default");
        }
        return lobby;
    }

    /** Has the lobby read from its file again the next time it is needed. */
    public void reloadLobby() {
        lobby = null;
    }

    public HecateCommandCache getCommands() {
        return commands;
    }

    public ArenaManager getArenaManager() {
        return arenaManager;
    }

    public static Hecate getInstance() {
        return instance;
    }

    public Set<Traitline> getTraitlines() {
        return traitlines;
    }

    public Set<HClass> getHClasses() {
        return hClasses;
    }

    public DamageNumbers getDamageNumbers() {
        return damageNumbers;
    }

    public EntityStatusDisplayManager getStatusDisplayManager() {
        return statusDisplayManager;
    }

    public ClassDialog getClassDialog() {
        return classDialog;
    }

    public DisciplineDialog getDisciplineDialog() {
        return disciplineDialog;
    }

    public CombatLogManager getCombatLogManager() {
        return combatLogManager;
    }

    public SpellbookTranslator getTranslator() {
        return reg;
    }

    public TranslationManager getTranslationManager() {
        return translationManager;
    }

    public Traitline getTraitline(String id) {
        for (Traitline traitline : traitlines) {
            if (traitline.getId().equalsIgnoreCase(id)) {
                return traitline;
            }
        }
        Hecate.log("Traitline " + id + " not found.");
        return null;
    }

    public HClass getHClass(String id) {
        for (HClass hClass : hClasses) {
            if (hClass.getId().equalsIgnoreCase(id)) {
                return hClass;
            }
        }
        if (id.equalsIgnoreCase("default")) {
            return hClasses.stream().findFirst().orElse(null);
        }
        return null;
    }

    public static void log(String message) {
        Hecate.getInstance().getLogger().info(message);
    }

    /**
     * @param key the language of a text in a content file, such as "de" or "en_US"
     * @param where what the text belongs to, for the log
     * @return the locale its texts are registered for, or null for a language there are no texts in
     */
    public static @Nullable Locale contentLocale(String key, String where) {
        return switch (Locale.forLanguageTag(key.replace('_', '-')).getLanguage()) {
            case "de" -> Locale.GERMANY;
            case "en" -> Locale.US;
            default -> {
                log("Unknown language '" + key + "' in " + where + ". Texts are read from 'de' and 'en'.");
                yield null;
            }
        };
    }

}
