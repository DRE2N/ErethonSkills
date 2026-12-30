package de.erethon.hecate.ui;

import de.erethon.hecate.Hecate;
import de.erethon.hecate.classes.DisciplineChange;
import de.erethon.hecate.classes.HClass;
import de.erethon.hecate.classes.Traitline;
import de.erethon.hecate.data.HCharacter;
import de.erethon.hecate.data.HPlayer;
import de.erethon.hecate.progression.CombatProgress;
import de.erethon.hecate.progression.GearSet;
import de.erethon.hecate.progression.LevelUtil;
import de.erethon.rhea.Rhea;
import de.erethon.rhea.RheaTemplate;
import de.erethon.spellbook.api.SpellData;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.translation.GlobalTranslator;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** The disciplines of a class, and on servers with only combat also those of the others and what is unlocked. */
public final class DisciplineDialog {

    /** The disciplines with a page of their own, in the order of the pictures on it. */
    private static final Map<String, List<String>> PICTURES = Map.of(
            "warrior", List.of("WarriorVanguard", "WarriorSwordstorm", "WarriorBladeweaver"),
            "paladin", List.of("PaladinGuardian", "PaladinInquisitor", "PaladinHierophant"),
            "warlock", List.of("WarlockCutthroat", "WarlockSharpshooter", "WarlockShadow"));
    /** The page for disciplines that have no picture yet. */
    private static final String OTHER = "other";
    /** Before the names of the pages that also show the classes and the equipment. */
    private static final String FREE = "free-";
    /** The classes in the order of their buttons. */
    private static final List<String> CLASS_TABS = List.of("warlock", "paladin", "warrior");
    private static final int ABILITIES = 6;
    private static final TextColor DIM = TextColor.color(0x9CA7A9);
    /** For what the player cannot use yet. */
    private static final TextColor CLOSED = TextColor.color(0xA08A80);

    /** What a player looks at. The confirmation is what they have clicked once to unlock it. */
    private record View(HClass hClass, int index, String confirm) {
    }

    private final Hecate plugin;
    private final Rhea rhea;
    private final Map<String, RheaTemplate> templates = new HashMap<>();
    private final Set<UUID> pendingSelections = ConcurrentHashMap.newKeySet();

    public DisciplineDialog(Hecate plugin) {
        this.plugin = plugin;
        this.rhea = new Rhea(plugin);
        List<String> pages = new ArrayList<>(List.of(OTHER));
        PICTURES.values().forEach(ids -> ids.forEach(id -> pages.add(page(id))));
        for (String page : pages) for (String id : List.of(page, FREE + page)) {
            templates.put(id, RheaTemplate.read(plugin, "rhea/discipline/" + id + ".json"));
        }
    }

    /** WarriorVanguard has the page vanguard. */
    private static String page(String discipline) {
        return discipline.replaceFirst("^(Warrior|Paladin|Warlock)", "").toLowerCase(Locale.ROOT);
    }

    /** @return the page with the pictures of these disciplines, or the plain one if they are not the usual ones */
    private static String page(List<Traitline> paths, int selected) {
        List<String> ids = paths.stream().map(Traitline::getId).toList();
        return PICTURES.containsValue(ids) ? page(ids.get(selected)) : OTHER;
    }

    public void open(Player player) { open(player, new View(null, -1, "")); }

    /** Shows the own class if there is none in the view, and its active discipline if there is no index. */
    private void open(Player player, View view) {
        HCharacter character = selectedCharacter(player);
        if (character == null || character.getHClass() == null) {
            player.sendMessage(Component.text("Select a character before opening disciplines.", NamedTextColor.RED));
            return;
        }
        HClass shown = view.hClass == null ? character.getHClass() : view.hClass;
        List<Traitline> paths = orderedPaths(shown);
        if (paths.isEmpty() || paths.size() > 3) {
            player.sendMessage(Component.text("This archetype needs one to three configured disciplines.", NamedTextColor.RED));
            return;
        }
        int selected = view.index >= 0 && view.index < paths.size() ? view.index : Math.max(0, paths.indexOf(character.getTraitline()));
        LevelUtil.getCharacterLevel(character).whenComplete((level, failure) ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline() || selectedCharacter(player) != character) return;
                    if (failure != null) {
                        player.sendMessage(Component.text("Could not load your character level.", NamedTextColor.RED));
                        return;
                    }
                    show(player, character, paths, new View(shown, selected, view.confirm), Math.max(1, level));
                }));
    }

    private void show(Player player, HCharacter character, List<Traitline> paths, View view, int level) {
        boolean german = player.locale().getLanguage().equals("de");
        String language = german ? "de" : "en";
        boolean free = plugin.getCombatAlpha().freeSwitching();
        CombatProgress progress = plugin.getCombatProgression().of(player.getUniqueId());
        Traitline preview = paths.get(view.index);
        Traitline equipped = character.getTraitline();
        HClass shown = view.hClass;
        Rhea.DialogBuilder dialog = rhea.dialog(templates.get((free ? FREE : "") + page(paths, view.index)),
                Component.text(german ? "Disziplinen" : "Disciplines"),
                Component.text(german ? "Schließen" : "Close"));
        put(dialog, "title", german ? "Disziplinen" : "Disciplines", NamedTextColor.WHITE);
        put(dialog, "abilities", german ? "Fähigkeiten" : "Abilities", DisciplineText.LIGHT);
        if (free) {
            classes(dialog, shown, language);
            path(dialog, german);
            gear(player, dialog, preview, progress, view, german);
        } else {
            put(dialog, "player-state", name(shown.getString("displayName." + language), shown.getId()) + " · " + (german ? "Stufe " : "Level ") + level, DisciplineText.GOLD);
        }

        for (int index = 0; index < 3; index++) {
            if (index >= paths.size()) {
                dialog.slot("name:" + index, Component.empty()).slot("status:" + index, Component.empty());
                continue;
            }
            Traitline path = paths.get(index);
            boolean open = level >= required(path) && progress.owns(path);
            String status = path == equipped ? (german ? "Ausgerüstet" : "Equipped")
                    : level < required(path) ? (german ? "Ab Stufe " : "From level ") + required(path)
                    : !progress.owns(path) ? (german ? "Gesperrt" : "Locked")
                    : (german ? "Verfügbar" : "Available");
            put(dialog, "name:" + index, name(path.getString("displayName." + language), path.getId()),
                    index == view.index ? NamedTextColor.WHITE : DisciplineText.LIGHT);
            put(dialog, "status:" + index, status, path == equipped ? DisciplineText.GOLD : open ? DisciplineText.LIGHT : CLOSED);
            View target = new View(shown, index, "");
            dialog.action("discipline:" + index, clicked -> open(clicked, target));
        }
        put(dialog, "detail-title", name(preview.getString("displayName." + language), preview.getId()), NamedTextColor.WHITE);
        put(dialog, "detail-description", String.join(" ", preview.getStringList("description." + language)), DisciplineText.LIGHT);
        abilities(player, dialog, preview, view, level, german);
        buttons(dialog, preview, equipped, progress, view, level, german);
        dialog.route("disciplines", clicked -> open(clicked, new View(shown, view.index, ""))).show(player);
    }

    /** The buttons for the other classes. */
    private void classes(Rhea.DialogBuilder dialog, HClass shown, String language) {
        List<HClass> classes = playableClasses();
        for (int index = 0; index < CLASS_TABS.size(); index++) {
            if (index >= classes.size()) {
                dialog.slot("class-name:" + index, Component.empty());
                continue;
            }
            HClass tab = classes.get(index);
            put(dialog, "class-name:" + index, name(tab.getString("displayName." + language), tab.getId()),
                    tab == shown ? NamedTextColor.WHITE : DIM);
            dialog.action("class:" + index, clicked -> open(clicked, new View(tab, -1, "")));
        }
    }

    /** Leads to the order of the dungeons, which Ariadne knows. */
    private void path(Rhea.DialogBuilder dialog, boolean german) {
        boolean known = plugin.getCombatProgression().path().enabled() && Bukkit.getPluginManager().isPluginEnabled("Ariadne");
        put(dialog, "path-label", !known ? "" : german ? "Dein Weg" : "Your path", DisciplineText.GOLD);
        if (known) dialog.action("path", clicked -> clicked.performCommand("dungeon path"));
    }

    /** The equipment for the discipline. A click on a locked set asks once more before it is unlocked. */
    private void gear(Player player, Rhea.DialogBuilder dialog, Traitline preview, CombatProgress progress, View view, boolean german) {
        put(dialog, "gear-label", german ? "Ausrüstung" : "Equipment", DisciplineText.LIGHT);
        GearSet chosen = progress.gear(preview);
        for (GearSet set : GearSet.values()) {
            boolean fits = progress.fits(set, preview);
            boolean owned = progress.owns(set);
            boolean choice = fits && !owned && progress.gearChoices() > 0;
            boolean confirm = choice && view.confirm.equals(set.key());
            String id = String.valueOf(set.ordinal());
            put(dialog, "gear-name:" + id, confirm ? (german ? "Freischalten?" : "Unlock?") : gearName(set, german),
                    fits && set == chosen ? DisciplineText.GOLD : confirm ? NamedTextColor.WHITE : fits && owned ? DisciplineText.LIGHT : choice ? DIM : CLOSED);
            String state = !fits ? (german ? "Nur für Disziplinen, die andere heilen" : "Only for disciplines that heal others")
                    : set == chosen ? (german ? "Ausgewählt" : "Selected")
                    : owned ? (german ? "Klicken zum Auswählen" : "Click to select")
                    : choice ? (german ? "Klicken zum Freischalten" : "Click to unlock")
                    : (german ? "Gesperrt. Neue Ausrüstung gibt es auf deinem Weg." : "Locked. Your path leads to more equipment.");
            dialog.hover("gear:" + id, Component.text(gearName(set, german), DisciplineText.GOLD)
                    .append(Component.newline()).append(Component.text(gearAbout(set, german), DisciplineText.LIGHT))
                    .append(Component.newline()).append(Component.text(state, DIM)));
            if (!fits || !owned && !choice || owned && set == chosen) continue;
            dialog.action("gear:" + id, clicked -> {
                if (choice && !confirm) open(clicked, new View(view.hClass, view.index, set.key()));
                else chooseGear(clicked, preview, set, view);
            });
        }
    }

    private void chooseGear(Player player, Traitline discipline, GearSet set, View view) {
        HCharacter character = selectedCharacter(player);
        if (character == null) return;
        // Only the equipment for the active discipline changes right away
        Component refusal = character.getTraitline() == discipline ? DisciplineChange.refusal(player, character, discipline) : null;
        if (refusal != null) {
            player.closeDialog();
            player.sendMessage(refusal);
            return;
        }
        plugin.getCombatProgression().unlock(player, set);
        plugin.getCombatProgression().choose(player, discipline, set);
        open(player, new View(view.hClass, view.index, ""));
    }

    private static String gearName(GearSet set, boolean german) {
        return switch (set) {
            case BALANCED -> german ? "Ausgewogen" : "Balanced";
            case TANK -> german ? "Schutz" : "Tank";
            case DAMAGE -> german ? "Schaden" : "Damage";
            case HEALER -> german ? "Heilung" : "Healer";
        };
    }

    private static String gearAbout(GearSet set, boolean german) {
        return switch (set) {
            case BALANCED -> german ? "Schaden, Leben und Widerstand" : "Damage, health and resistance";
            case TANK -> german ? "Viel Leben und Widerstand, weniger Schaden" : "High health and resistance, less damage";
            case DAMAGE -> german ? "Viel Schaden und kritische Treffer, weniger Leben" : "High damage and critical hits, less health";
            case HEALER -> german ? "Stärkere Heilung und viel Leben, weniger Schaden" : "Stronger healing and high health, less damage";
        };
    }

    private void abilities(Player player, Rhea.DialogBuilder dialog, Traitline preview, View view, int level, boolean german) {
        List<SpellData> abilities = abilities(preview);
        for (int index = 0; index < ABILITIES; index++) {
            if (index >= abilities.size()) {
                put(dialog, "ability-name:" + index, "—", CLOSED);
                continue;
            }
            SpellData spell = abilities.get(index);
            int unlock = Math.max(required(preview), preview.getSpellUnlockLevel(spell));
            put(dialog, "ability-name:" + index, name(spell.getString("name." + (german ? "de" : "en")), spell.getId()),
                    level >= unlock ? DisciplineText.LIGHT : CLOSED);
            String icon = spell.getId().toLowerCase(Locale.ROOT);
            if (templates.get(OTHER).hasGlyph(icon)) dialog.icon("ability-icon:" + index, icon, NamedTextColor.WHITE);
            dialog.hover("ability:" + index, abilityLore(player, preview, spell, unlock, german));
            dialog.action("ability:" + index, clicked -> {
                HPlayer viewer = plugin.getDatabaseManager().getHPlayer(clicked);
                if (viewer != null) viewer.setShowsSkillDetails(!viewer.showsSkillDetails());
                open(clicked, new View(view.hClass, view.index, ""));
            });
        }
    }

    private void buttons(Rhea.DialogBuilder dialog, Traitline preview, Traitline equipped, CombatProgress progress, View view, int level, boolean german) {
        boolean active = preview == equipped;
        boolean traits = active && !preview.getTraitSlots().isEmpty();
        put(dialog, "traits-label", "Traits", traits ? NamedTextColor.WHITE : CLOSED);
        dialog.hover("traits", Component.text(traits
                ? (german ? "Wähle aus, wie du mit dieser Disziplin kämpfst" : "Choose how you fight with this discipline")
                : (german ? "Nur für deine aktive Disziplin" : "Only for your active discipline"), DisciplineText.GOLD));
        if (traits) dialog.action("traits", clicked -> plugin.getTraitDialog().open(clicked));

        String label;
        String status;
        if (active) {
            label = german ? "Ausgerüstet" : "Equipped";
            status = german ? "Deine aktive Disziplin" : "Your active discipline";
        } else if (level < required(preview)) {
            label = german ? "Gesperrt" : "Locked";
            status = (german ? "Ab Stufe " : "From level ") + required(preview);
        } else if (progress.owns(preview)) {
            label = german ? "Auswählen" : "Equip";
            status = german ? "Bereit zum Ausrüsten" : "Ready to equip";
            dialog.action("equip", clicked -> equip(clicked, view.hClass, preview.getId()));
        } else if (progress.disciplineChoices() == 0) {
            label = german ? "Gesperrt" : "Locked";
            status = german ? "Neue Disziplinen gibt es auf deinem Weg" : "Your path leads to more disciplines";
        } else if (!view.confirm.equals(preview.getId())) {
            label = german ? "Freischalten" : "Unlock";
            status = (german ? "Freie Auswahl: " : "Choices left: ") + progress.disciplineChoices();
            dialog.action("equip", clicked -> open(clicked, new View(view.hClass, view.index, preview.getId())));
        } else {
            label = german ? "Bestätigen" : "Confirm";
            status = german ? "Lässt sich nicht rückgängig machen" : "This cannot be undone";
            dialog.action("equip", clicked -> {
                plugin.getCombatProgression().unlock(clicked, preview);
                open(clicked, new View(view.hClass, view.index, ""));
            });
        }
        boolean usable = !active && level >= required(preview) && (progress.owns(preview) || progress.disciplineChoices() > 0);
        put(dialog, "equip-label", label, usable ? NamedTextColor.WHITE : DIM);
        put(dialog, "equip-status", status, usable || active ? DisciplineText.LIGHT : DIM);
    }

    private void equip(Player player, HClass hClass, String disciplineId) {
        HCharacter character = selectedCharacter(player);
        if (character == null || character.getHClass() == null
                || character.getHClass() != hClass && !plugin.getCombatAlpha().freeSwitching() || !pendingSelections.add(character.getCharacterID())) return;
        Traitline requested = hClass.getTraitlines().stream()
                .filter(path -> path.getId().equalsIgnoreCase(disciplineId)).findFirst().orElse(null);
        if (requested == null) {
            pendingSelections.remove(character.getCharacterID());
            return;
        }
        LevelUtil.getCharacterLevel(character).whenComplete((level, failure) ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (failure != null || level == null || level < required(requested) ||
                            selectedCharacter(player) != character) {
                        pendingSelections.remove(character.getCharacterID());
                        if (player.isOnline()) open(player);
                        return;
                    }
                    Component refusal = DisciplineChange.refusal(player, character, requested);
                    if (refusal != null) {
                        pendingSelections.remove(character.getCharacterID());
                        player.closeDialog();
                        player.sendMessage(refusal);
                        return;
                    }
                    Integer[] traits = plugin.getCombatProgression().of(player.getUniqueId()).traits(requested);
                    DisciplineChange.apply(character, hClass, requested, traits).thenAccept(saved -> {
                        pendingSelections.remove(character.getCharacterID());
                        if (!player.isOnline()) return;
                        if (!saved) {
                            player.sendMessage(Component.text("Could not save your discipline selection.", NamedTextColor.RED));
                        } else if (selectedCharacter(player) == character) {
                            open(player, new View(hClass, orderedPaths(hClass).indexOf(requested), ""));
                        }
                    });
                }));
    }

    private Component abilityLore(Player player, Traitline discipline, SpellData spell, int unlock, boolean german) {
        Component title = GlobalTranslator.render(Component.translatable("hecate.spellbook.spell.name." + spell.getId()), player.locale())
                .color(DisciplineText.GOLD);
        Component lore = Component.empty().append(title).append(Component.newline())
                .append(Component.text((german ? "Ab Stufe " : "Available at level ") + unlock, DisciplineText.MUTED));
        HPlayer viewer = plugin.getDatabaseManager().getHPlayer(player);
        boolean painted = CombatHud.painted(player);
        SkillTooltip.Look look = new SkillTooltip.Look(viewer != null && viewer.showsSkillDetails(), false, painted, SkillTooltip.Hint.CLICK);
        try {
            for (Component line : SkillTooltip.lines(player, spell.getActiveSpell(player), discipline, look)) {
                lore = lore.append(Component.newline()).append(line);
            }
        } catch (RuntimeException ex) {
            plugin.getLogger().fine("No active preview instance for " + spell.getId() + ": " + ex.getMessage());
        }
        return painted ? SpellTooltip.body(lore) : lore;
    }

    private static void put(Rhea.DialogBuilder dialog, String id, String value, TextColor color) {
        dialog.slot(id, Component.text(DisciplineText.plain(value), color));
    }

    private HCharacter selectedCharacter(Player player) {
        HPlayer hPlayer = plugin.getDatabaseManager().getHPlayer(player);
        return hPlayer == null ? null : hPlayer.getSelectedCharacter();
    }

    /** The classes with disciplines, in the order of the buttons for them. */
    private List<HClass> playableClasses() {
        return plugin.getHClasses().stream().filter(hClass -> !hClass.getTraitlines().isEmpty() && hClass.getStarterTraitline() != null)
                .sorted(Comparator.comparingInt((HClass hClass) -> {
                    int place = CLASS_TABS.indexOf(hClass.getId().toLowerCase(Locale.ROOT));
                    return place < 0 ? CLASS_TABS.size() : place;
                }).thenComparing(HClass::getId)).limit(CLASS_TABS.size()).toList();
    }

    private static List<Traitline> orderedPaths(HClass hClass) {
        List<Traitline> result = new ArrayList<>(hClass.getTraitlines());
        result.sort(Comparator.comparingInt(DisciplineDialog::required));
        return result;
    }

    private static List<SpellData> abilities(Traitline path) {
        List<SpellData> result = new ArrayList<>();
        for (String id : path.getStringList("spells")) {
            SpellData spell = Hecate.getInstance().getAPI().getLibrary().getSpellByID(id);
            if (spell != null && !result.contains(spell)) result.add(spell);
        }
        return result;
    }

    private static int required(Traitline path) { return Math.max(1, path.getInitialLevelRequirement()); }

    private static String name(String configured, String fallback) {
        String plain = DisciplineText.plain(configured);
        return plain.isEmpty() ? fallback : plain;
    }
}
