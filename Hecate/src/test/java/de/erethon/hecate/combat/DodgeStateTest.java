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
    void nobodyDodgesWhileItIsLocked() {
        DodgeConfig config = DodgeConfig.defaults();
        DodgeState state = new DodgeState();
        state.reset(config);
        state.setLocked(true);
        assertEquals(false, state.canDodge(100, config));
        state.setLocked(false);
        assertEquals(true, state.canDodge(100, config));
    }

    @Test
    void aSkillAvoidsHitsWithoutEndurance() {
        DodgeConfig config = DodgeConfig.defaults();
        DodgeState state = new DodgeState();
        state.reset(config);
        state.evadeBySkill(100, config);
        assertEquals(true, state.isEvading(100 + config.getEvadeTicks() - 1));
        assertEquals(false, state.isEvading(100 + config.getEvadeTicks()));
        assertEquals(config.getMaxEndurance(), state.getEndurance(), 1e-6);
        assertEquals(true, state.canDodge(101, config));
    }

    @Test
    void enduranceComesBackAtTheChosenSpeed() {
        double normal = DodgeConfig.defaults().getRegenPerSecond();
        assertEquals(normal, recoveredInASecond(1), 1e-6);
        assertEquals(normal * 2, recoveredInASecond(2), 1e-6);
        assertEquals(0, recoveredInASecond(-1), 1e-6);
    }
}
