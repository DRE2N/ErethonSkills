package de.erethon.hecate.hint;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Everything the server explains the first time an account runs into it. The short text goes to chat and has to
 * make sense on its own; the long text is shown on hover and in the hint window, in two short paragraphs.
 * Texts are MiniMessage, so {@code <key:key.swapOffhand>} shows the key the player has actually bound.
 */
public enum Hint {

    // Fighting

    COMBAT_MODE(true,
            "Kampfmodus", "Drücke <gold><key:key.swapOffhand></gold> mit deiner Waffe in der Hand, um zu kämpfen.",
            "Im Kampfmodus liegen deine Fähigkeiten auf den Zahlentasten.\nDrücke <gold><key:key.swapOffhand></gold> noch einmal, um ihn zu verlassen und wieder an deine Gegenstände zu kommen.",
            "Combat mode", "Press <gold><key:key.swapOffhand></gold> with your weapon in hand to fight.",
            "In combat mode your skills are on the number keys.\nPress <gold><key:key.swapOffhand></gold> again to leave it and get back to your items.",
            "Gib mit deiner Waffe in der Hand <gold>/kampf</gold> ein, um zu kämpfen.",
            "Im Kampfmodus liegen deine Fähigkeiten auf der Schnellleiste.\nGib <gold>/kampf</gold> noch einmal ein, um ihn zu verlassen und wieder an deine Gegenstände zu kommen.",
            "Type <gold>/combat</gold> with your weapon in hand to fight.",
            "In combat mode your skills are on the hotbar.\nType <gold>/combat</gold> again to leave it and get back to your items."),
    SKILLS(true,
            "Fähigkeiten", "Deine Fähigkeiten liegen auf den Zahlentasten, ab <gold><key:key.hotbar.1></gold>. Mit Linksklick greifst du an.",
            "Fähigkeiten kosten Energie und brauchen danach etwas Zeit, bis du sie wieder einsetzen kannst.\nMit den ersten Stufen bekommst du weitere dazu. Die letzte ist deine ultimative Fähigkeit: stark, aber selten bereit.",
            "Skills", "Your skills are on the number keys, starting at <gold><key:key.hotbar.1></gold>. Left click attacks.",
            "Skills cost energy and need a moment before you can use them again.\nYou get more of them with your first levels. The last one is your ultimate: strong, but rarely ready."),
    DODGE(true,
            "Ausweichen", "Drücke <gold>WASD</gold> und <gold><key:key.sneak></gold>, um auszuweichen.",
            "Weiche aus, wenn der Gegner ausholt oder der Boden unter dir leuchtet.\nAusweichen kostet Ausdauer, die sich von selbst wieder füllt. Die Taste änderst du mit <gold>/settings</gold>.",
            "Dodging", "Press <gold>WASD</gold> and <gold><key:key.sneak></gold> to dodge.",
            "Dodge when an enemy winds up or the ground below you lights up.\nDodging costs endurance, which refills by itself. Change the key with <gold>/settings</gold>."),
    DEATH(false,
            "Gestorben", "Du wachst an einem Ort auf, den du schon entdeckt hast.",
            "Bis Stufe 10 behältst du deine Gegenstände. Je mehr Rückkehrpunkte du entdeckst, desto kürzer ist der Weg zurück.\nIst ein Kampf zu schwer? Nimm Freunde mit, weiche öfter aus oder komm ein paar Stufen später wieder.",
            "You died", "You wake up at a place you have already discovered.",
            "You keep your items until level 10. The more respawn points you discover, the shorter the way back.\nIs a fight too hard? Bring friends, dodge more, or come back a few levels later."),

    // Getting stronger

    ITEM_LOSS(false,
            "Gegenstände verlieren", "Ab <gold>Stufe 10</gold> lässt du deine Gegenstände fallen, wenn du stirbst.",
            "Sie bleiben eine Weile an der Stelle liegen, an der du gestorben bist. Hol sie dir schnell zurück.\nBring Wertvolles auf die Bank, bevor du losziehst. In Schlachten und Arenen behältst du weiterhin alles.",
            "Losing items", "From <gold>level 10</gold> on, you drop your items when you die.",
            "They stay where you died for a while, so get them back quickly.\nTake valuables to the bank before you head out. In war battles and arenas you still keep everything."),
    LEVEL_UP(false,
            "Stufenaufstieg", "Du bist stärker geworden! Schau nach, ob bessere Ausrüstung jetzt passt.",
            "Auf den ersten Stufen bekommst du neue Fähigkeiten. Sie liegen sofort auf deiner Leiste.\nErfahrung gibt es für Aufträge, Ereignisse, Gegner und neue Orte. Was sich gerade lohnt, zeigt <gold>/chronicle</gold>.",
            "Level up", "You got stronger! Check whether better gear fits you now.",
            "During your first levels you get new skills. They go straight onto your bar.\nYou earn experience from quests, events, enemies and new places. <gold>/chronicle</gold> shows what is worth doing right now."),
    TRAITS(false,
            "Traits", "Du kannst deine Spielweise anpassen: <gold>/traits</gold>",
            "Traits verändern, wie deine Disziplin kämpft. Neue bekommst du durch Prüfungen in der Welt.\nAußerhalb des Kampfes kannst du sie jederzeit kostenlos wechseln.",
            "Traits", "You can change how you play: <gold>/traits</gold>",
            "Traits change how your discipline fights. You get new ones from trials out in the world.\nYou can switch them for free at any time outside of combat."),
    MASTERY(false,
            "Meisterschaft", "Du hast einen Meisterschaftspunkt bekommen. Hier gibst du ihn aus: <gold>/mastery</gold>",
            "Meisterschaften bringen dich schneller und weiter durch die Welt, zum Beispiel mit einem Reittier.\nSie gelten für alle deine Charaktere.",
            "Mastery", "You earned a mastery point. Spend it here: <gold>/mastery</gold>",
            "Masteries get you around the world faster and further, for example with a mount.\nThey count for all your characters."),
    ITEM_REQUIREMENT(false,
            "Passt noch nicht", "Dieser Gegenstand passt nicht zu deiner Stufe oder deiner Disziplin.",
            "In der Beschreibung des Gegenstands steht, was er braucht.\nDu kannst ihn für später oder für einen anderen Charakter auf die Bank legen.",
            "Not for you yet", "This item does not fit your level or your discipline.",
            "The item description says what it needs.\nYou can put it in the bank for later or for another character."),
    JOB(false,
            "Beruf", "Du hast Berufserfahrung bekommen. Alles zu deinem Beruf: <gold>/job</gold>",
            "Mit höherer Berufsstufe kannst du mehr herstellen.\nWas du herstellst, brauchen auch andere. Biete es deiner Fraktion oder anderen Spielern an.",
            "Profession", "You earned profession experience. All about your profession: <gold>/job</gold>",
            "With a higher profession level you can make more things.\nOthers need what you make, so offer it to your faction or to other players."),
    BANK(false,
            "Bank", "Was hier liegt, erreichen alle deine Charaktere.",
            "Jede Bank öffnet dasselbe Fach, egal wo sie steht.\nPraktisch für Ausrüstung, die zu einem anderen Charakter passt.",
            "Bank", "All your characters can reach what you store here.",
            "Every bank opens the same storage, no matter where it is.\nHandy for gear that fits one of your other characters."),

    // The world

    QUEST(false,
            "Auftrag", "Du hast einen neuen Auftrag. Dein nächstes Ziel steht am Bildschirmrand.",
            "Du kannst mehrere Aufträge gleichzeitig haben.\n<gold>/chronicle</gold> zeigt dir, was sonst noch zu tun ist.",
            "Quest", "You have a new quest. Your next goal is at the edge of the screen.",
            "You can have several quests at once.\n<gold>/chronicle</gold> shows what else there is to do."),
    EVENT(true,
            "Ereignis", "Hier passiert gerade etwas. Mach einfach mit, du musst nichts annehmen!",
            "Wer mithilft, bekommt eine Belohnung. Niemand kann sie dir wegnehmen.\nManche Ereignisse gehen danach weiter. Bleib ruhig kurz da.",
            "Event", "Something is happening here. Just join in, there is nothing to accept!",
            "Everyone who helps gets a reward. Nobody can take it from you.\nSome events lead to another one, so stick around for a moment."),
    RESPAWN_POINT(false,
            "Rückkehrpunkt", "Ab jetzt kannst du hier aufwachen, wenn du stirbst.",
            "Je mehr Rückkehrpunkte du kennst, desto kürzer ist der Weg zurück.\nEs lohnt sich, unterwegs jeden mitzunehmen.",
            "Respawn point", "From now on you can wake up here when you die.",
            "The more respawn points you know, the shorter the way back.\nIt is worth picking up every one you pass."),
    DISCOVERY(false,
            "Entdeckung", "Neue Orte geben Erfahrung. Schau dich um!",
            "Was du schon gefunden hast und was noch fehlt, zeigt <gold>/exploration</gold>.\nManchmal liegt etwas gleich hinter dem nächsten Hügel.",
            "Discovery", "New places give you experience. Look around!",
            "<gold>/exploration</gold> shows what you have found and what is still missing.\nSometimes there is something right behind the next hill."),
    GROUP(false,
            "Gruppe", "Ihr seid jetzt zusammen unterwegs. Alles zur Gruppe: <gold>/group</gold>",
            "Zusammen schafft ihr Ereignisse und Gegner, die allein zu schwer sind.\nEine Gruppe ist nur für jetzt. Wollt ihr dauerhaft zusammen spielen, gründet eine Fraktion.",
            "Group", "You are travelling together now. Everything about your group: <gold>/group</gold>",
            "Together you can beat events and enemies that are too hard alone.\nA group is just for now. If you want to keep playing together, start a faction."),
    DEAD_LANDS(true,
            "Tote Lande", "Die Kälte zehrt an dir. Bleib nah am Feuer!",
            "Im Nebel verlierst du nach und nach Wärme. Ist sie weg, brichst du zusammen.\nEntzünde Feuerschalen, um dich aufzuwärmen und den Nebel zurückzudrängen. Brennen genug davon, könnt ihr die Quelle angreifen.",
            "Dead lands", "The cold is wearing you down. Stay close to the fire!",
            "You slowly lose warmth in the fog. Once it is gone, you collapse.\nLight braziers to warm up and push the fog back. When enough of them burn, you can attack the source."),
    RESTED(false,
            "Ausgeruht", "Am Feuer hast du dich ausgeruht. Das hilft dir eine Weile unterwegs.",
            "Je schöner das Zuhause rund um das Feuer eingerichtet ist, desto länger hält es an.\nMehr dazu zeigt <gold>/hearth</gold>.",
            "Rested", "You rested by the fire. It will help you on the road for a while.",
            "The better the home around the fire is furnished, the longer it lasts.\n<gold>/hearth</gold> tells you more."),

    // Alliances, factions and war

    PROTECTED_LAND(false,
            "Geschütztes Land", "Hier kannst du nicht bauen. Das Land ist geschützt.",
            "Wem das Land unter dir gehört, zeigt <gold>/region</gold>.\nBauen kannst du auf dem Land deiner Fraktion. Schließ dich einer an oder gründe mit Freunden eine eigene: <gold>/f</gold>",
            "Protected land", "You cannot build here. This land is protected.",
            "<gold>/region</gold> shows who owns the land below you.\nYou can build on your faction's land. Join one or start your own with friends: <gold>/f</gold>"),
    ALLIANCE(false,
            "Allianz", "Du gehörst jetzt zu einer Allianz. Alle darin sind auf deiner Seite.",
            "Bis du einer Fraktion den Eid schwörst, kannst du frei wechseln, falls deine Freunde woanders sind.\nIn der Hauptstadt deiner Allianz findest du Händler und andere Spieler.",
            "Alliance", "You are part of an alliance now. Everyone in it is on your side.",
            "Until you swear an oath to a faction you can switch freely, in case your friends are somewhere else.\nYour alliance's capital has merchants and other players."),
    FACTION(false,
            "Fraktion", "Willkommen! Alles über deine Fraktion findest du unter <gold>/f</gold>.",
            "Auf dem Land deiner Fraktion könnt ihr wohnen und Gebäude errichten, die allen etwas bringen.\nFrag einfach im Chat, wo du wohnen kannst und was gerade gebraucht wird.",
            "Faction", "Welcome! Everything about your faction is in <gold>/f</gold>.",
            "On your faction's land you can live and put up buildings that help everyone.\nJust ask in chat where you can live and what is needed right now."),
    BUILD_SITE(false,
            "Baustelle", "In der Mitte steht, welche Blöcke noch fehlen. Setz sie innerhalb der Fläche.",
            "Wie das Gebäude aussieht, entscheidet ihr selbst.\nNur die angezeigten Blöcke müssen irgendwo verbaut sein.",
            "Build site", "The center shows which blocks are still missing. Place them inside the area.",
            "What the building looks like is up to you.\nThe listed blocks just have to be in there somewhere."),
    BUILDING_FINISHED(false,
            "Gebäude fertig", "Jetzt schaut es sich noch jemand vom Team an. Danach wirkt es.",
            "Du musst dafür nichts weiter tun.\nSobald es freigegeben ist, bekommt deine Fraktion die Vorteile.",
            "Building finished", "Someone from the team will take a look. After that it starts working.",
            "There is nothing else you need to do.\nOnce it is approved, your faction gets its benefits."),
    WAR(true,
            "Krieg", "Hier wird gekämpft. Andere Allianzen dürfen dich angreifen!",
            "Wann gekämpft wird und wo du helfen kannst, zeigt <gold>/war</gold>.\nKeine Lust, gegen andere Spieler zu kämpfen? Dann verlass einfach das Kriegsgebiet.",
            "War", "There is fighting here. Other alliances may attack you!",
            "<gold>/war</gold> shows when there is fighting and where you can help.\nNot in the mood to fight other players? Just leave the war zone.");

    private final boolean combat;
    private final String[] german;
    private final String[] english;
    private final String[] germanBedrock;
    private final String[] englishBedrock;

    Hint(boolean combat, String titleDe, String shortDe, String longDe, String titleEn, String shortEn, String longEn) {
        this(combat, titleDe, shortDe, longDe, titleEn, shortEn, longEn, null, null, null, null);
    }

    /** With texts of their own for Bedrock Edition, which has no key for swapping hands. Hephaestus has the command they name. */
    Hint(boolean combat, String titleDe, String shortDe, String longDe, String titleEn, String shortEn, String longEn,
         String bedrockShortDe, String bedrockLongDe, String bedrockShortEn, String bedrockLongEn) {
        this.combat = combat;
        german = new String[]{titleDe, shortDe, longDe};
        english = new String[]{titleEn, shortEn, longEn};
        germanBedrock = bedrockShortDe == null ? null : new String[]{titleDe, bedrockShortDe, bedrockLongDe};
        englishBedrock = bedrockShortEn == null ? null : new String[]{titleEn, bedrockShortEn, bedrockLongEn};
    }

    /** Whether this may pop up in the middle of a fight. Everything else waits until the player has a free moment. */
    public boolean isCombat() {
        return combat;
    }

    public @NotNull String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public @NotNull Component title(@NotNull Locale locale) {
        return parse(text(locale)[0]);
    }

    public @NotNull Component summary(@NotNull Locale locale) {
        return parse(text(locale)[1]);
    }

    public @NotNull List<Component> details(@NotNull Locale locale) {
        return lines(text(locale)[2]);
    }

    /** The short text as this player needs it: Bedrock players read about what they can press. */
    public @NotNull Component summary(@NotNull Player player) {
        return parse(text(player)[1]);
    }

    public @NotNull List<Component> details(@NotNull Player player) {
        return lines(text(player)[2]);
    }

    private static List<Component> lines(String text) {
        List<Component> lines = new ArrayList<>();
        for (String line : text.split("\n")) {
            lines.add(parse(line));
        }
        return lines;
    }

    private String[] text(Locale locale) {
        return locale.getLanguage().equals("de") ? german : english;
    }

    private String[] text(Player player) {
        boolean de = player.locale().getLanguage().equals("de");
        // Floodgate gives Bedrock players IDs that start with zeros
        if (germanBedrock != null && player.getUniqueId().getMostSignificantBits() == 0) {
            return de ? germanBedrock : englishBedrock;
        }
        return de ? german : english;
    }

    private static Component parse(String text) {
        return MiniMessage.miniMessage().deserialize(text);
    }

    public static @Nullable Hint byId(@NotNull String id) {
        for (Hint hint : values()) {
            if (hint.id().equalsIgnoreCase(id)) {
                return hint;
            }
        }
        return null;
    }
}
