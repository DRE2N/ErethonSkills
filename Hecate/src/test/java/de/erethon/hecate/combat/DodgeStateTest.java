package de.erethon.hecate.combat;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;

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

    private static void rest(DodgeState state, DodgeConfig config) {
        for (int tick = 0; tick < 2000; tick++) state.tick(config);
    }

    @Test
    void aLimitLeavesFewerDodgesUntilItIsLifted() {
        DodgeConfig config = DodgeConfig.defaults();
        DodgeState state = new DodgeState();
        state.reset(config);
        assertEquals(2, state.getDodges(config));
        state.limit(1, () -> true);
        assertEquals(1, state.getMaxDodges(config));
        assertEquals(1, state.getDodges(config));
        state.dodge(100, config);
        assertEquals(false, state.canDodge(200, config));
        rest(state, config);
        assertEquals(1, state.getDodges(config));
        state.liftLimit();
        assertEquals(1, state.getDodges(config));
        rest(state, config);
        assertEquals(2, state.getDodges(config));
    }

    @Test
    void aLimitEndsWithItsCondition() {
        DodgeConfig config = DodgeConfig.defaults();
        DodgeState state = new DodgeState();
        state.reset(config);
        AtomicBoolean fighting = new AtomicBoolean(true);
        state.limit(0, fighting::get);
        assertEquals(false, state.canDodge(100, config));
        fighting.set(false);
        assertEquals(2, state.getMaxDodges(config));
        fighting.set(true);
        assertEquals(2, state.getMaxDodges(config));
    }

    @Test
    void aSkillAvoidsHitsWithoutEndurance() {
        DodgeConfig config = DodgeConfig.defaults();
        DodgeState state = new DodgeState();
        state.reset(config);
        state.evadeBySkill(100, false, config);
        assertEquals(true, state.isEvading(100 + config.getSkillEvadeTicks() - 1));
        assertEquals(false, state.isEvading(100 + config.getSkillEvadeTicks()));
        state.evadeBySkill(110, false, config);
        assertEquals(false, state.isEvading(110));
        state.evadeBySkill(112, true, config);
        assertEquals(true, state.isEvading(112));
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
