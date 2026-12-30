package de.erethon.hecate.progression;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CombatPathTest {

    private final List<String> problems = new ArrayList<>();
    private final CombatPath path = CombatPath.read(null, "", problems::add);

    private static List<String> ids(List<CombatPath.Step> steps) {
        return steps.stream().map(CombatPath.Step::id).toList();
    }

    @Test
    void dungeonsOpenInOrder() {
        assertNull(path.missing(Set.of(), "buried_halls"));
        assertEquals("buried_halls", path.missing(Set.of(), "rotterswall_crypt"));
        assertNull(path.missing(Set.of("buried_halls:0"), "brood_nest"));
        assertNull(path.missing(Set.of(), "not_on_the_path"));
        assertNull(CombatPath.OPEN.missing(Set.of(), "twice_born"));
    }

    @Test
    void helpingOthersDoesNotSkipSteps() {
        assertEquals(List.of(), ids(path.completed(Set.of(), "brood_nest", 3)));
        assertEquals(List.of("buried_halls:0", "buried_halls:1"), ids(path.completed(Set.of(), "buried_halls", 2)));
        assertEquals(List.of("buried_halls:1"), ids(path.completed(Set.of("buried_halls:0"), "buried_halls", 1)));
        assertEquals(List.of(), ids(path.completed(Set.of("buried_halls:0", "buried_halls:1"), "buried_halls", 1)));
    }

    /** The whole path must open everything, or a discipline would stay locked forever. */
    @Test
    void thePathIsEnoughForEverything() {
        CombatProgress progress = new CombatProgress(path);
        assertEquals(0, progress.disciplineChoices());
        assertTrue(progress.owns("PaladinGuardian"));
        assertFalse(progress.owns("WarriorSwordstorm"));
        path.steps().forEach(step -> progress.put(CombatProgress.Kind.STEP, step.id(), ""));
        assertEquals(6, progress.disciplineChoices());
        assertEquals(3, progress.gearChoices());
        progress.put(CombatProgress.Kind.DISCIPLINE, "WarriorSwordstorm", "");
        progress.put(CombatProgress.Kind.GEAR, "tank", "");
        assertEquals(5, progress.disciplineChoices());
        assertEquals(2, progress.gearChoices());
        assertEquals(List.of(), problems);
    }
}
