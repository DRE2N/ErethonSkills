package de.erethon.hecate.ui;

import de.erethon.spellbook.combat.Control;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ControlLineTest {

    @Test
    void standsBelowTheHeading() {
        List<Control> controls = List.of(Control.PULL, Control.SLOW);
        assertEquals(List.of("Name", "<!i>" + ControlLine.COLOR + "\u25c6 Control: Pull, Slow", " ", "Text"), ControlLine.add(List.of("Name", " ", "Text"), controls, false));
        assertEquals("Text", ControlLine.add(List.of("Text"), controls, true).get(1));
        assertEquals(List.of("Text"), ControlLine.add(List.of("Text"), List.of(), true));
    }

    @Test
    void isReadFromTheSkill() {
        assertEquals(List.of(Control.PULL, Control.SLOW), ControlLine.of("spells", "warrior.swordstorm.Harpoon"));
        assertEquals(List.of(), ControlLine.of("spells", "warrior.swordstorm.Blocking"));
        assertEquals(List.of(), ControlLine.of("spells", "no.such.Spell"));
    }
}
