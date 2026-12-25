package de.erethon.spellbook.spells.warrior.bladeweaver;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class StepChargesTest {

    private final StepCharges charges = new StepCharges(2, 8000);

    @Test
    void bothChargesCanBeSpentAtOnce() {
        long fullAt = charges.spend(0, 100_000);
        assertEquals(1, charges.available(fullAt, 100_000));
        assertEquals(0, charges.untilNext(fullAt, 100_000));
        fullAt = charges.spend(fullAt, 100_000);
        assertEquals(0, charges.available(fullAt, 100_000));
        assertEquals(8000, charges.untilNext(fullAt, 100_000));
    }

    @Test
    void chargesComeBackOneAfterTheOther() {
        long fullAt = charges.spend(charges.spend(0, 100_000), 100_000);
        assertEquals(0, charges.available(fullAt, 107_999));
        assertEquals(1, charges.available(fullAt, 108_000));
        assertEquals(1, charges.available(fullAt, 115_999));
        assertEquals(2, charges.available(fullAt, 116_000));
        assertEquals(2, charges.available(fullAt, 999_000));
    }

    @Test
    void thereIsAChargeExactlyWhenNothingIsLeftToWaitFor() {
        long fullAt = charges.spend(charges.spend(0, 100_000), 103_000);
        for (long now = 103_000; now < 120_000; now += 250) {
            assertEquals(charges.available(fullAt, now) > 0, charges.untilNext(fullAt, now) == 0);
        }
    }
}
