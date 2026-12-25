package de.erethon.hecate.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DodgeStateTest {

    private static double recoveredInASecond(double recovery) {
        DodgeConfig config = DodgeConfig.defaults();
        DodgeState state = new DodgeState();
        state.reset(config);
        state.adjust(-config.getMaxEndurance(), config);
        state.setRecovery(recovery);
        for (int tick = 0; tick < 20; tick++) state.tick(config);
        return state.getEndurance();
    }

    @Test
    void enduranceComesBackAtTheChosenSpeed() {
        double normal = DodgeConfig.defaults().getRegenPerSecond();
        assertEquals(normal, recoveredInASecond(1), 1e-6);
        assertEquals(normal * 2, recoveredInASecond(2), 1e-6);
        assertEquals(0, recoveredInASecond(-1), 1e-6);
    }
}
