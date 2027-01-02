package de.erethon.spellbook.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FootingTest {

    @Test
    void pushesInARowGetWeakerForAWhile() {
        Footing.Tossed tossed = new Footing.Tossed();
        // A pull in every tick
        for (int tick = 100; tick <= 132; tick++) assertEquals(1, tossed.share(tick));
        assertEquals(Footing.Tossed.WEAKENED, tossed.share(133));
        assertEquals(Footing.Tossed.WEAKENED, tossed.share(191));
        assertEquals(1, tossed.share(192));
    }

    @Test
    void rarePushesStayStrong() {
        Footing.Tossed tossed = new Footing.Tossed();
        for (int tick = 0; tick < 2000; tick += 60) assertEquals(1, tossed.share(tick));
    }

    @Test
    void slowWeaponsHitHarder() {
        assertEquals(1, WeaponPace.weight(0));
        assertEquals(2 / 1.1, WeaponPace.weight(-0.9), 1e-9);
        assertEquals(2 / 2.4, WeaponPace.weight(0.4), 1e-9);
        assertEquals(2.5, WeaponPace.weight(-10), 1e-9);
    }
}
