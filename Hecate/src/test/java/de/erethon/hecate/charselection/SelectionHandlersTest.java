package de.erethon.hecate.charselection;

import org.bukkit.event.EventHandler;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertTrue;

class SelectionHandlersTest {

    /** Bukkit skips private handlers of a superclass without a warning, and then no click arrives. */
    @Test
    void inheritedHandlersAreFound() {
        long found = Arrays.stream(ClassSelection.class.getMethods()).filter(method -> method.isAnnotationPresent(EventHandler.class)).count();
        long declared = Arrays.stream(BaseSelection.class.getDeclaredMethods()).filter(method -> method.isAnnotationPresent(EventHandler.class)).count();
        assertTrue(declared > 0 && found >= declared);
    }
}
