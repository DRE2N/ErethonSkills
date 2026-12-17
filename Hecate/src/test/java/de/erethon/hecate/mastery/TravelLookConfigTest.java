package de.erethon.hecate.mastery;

import org.bukkit.Particle;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class TravelLookConfigTest {

    /** A trail is spawned without data, which the server refuses for particles that need some. */
    @Test
    void everyTrailParticleWorksWithoutData() {
        for (String name : TravelLookConfig.PARTICLES) {
            Particle particle = Particle.valueOf(name);
            if (particle != Particle.DUST) {
                assertEquals(Void.class, particle.getDataType(), name);
            }
        }
    }

    @Test
    void rejectsUnknownLooks() throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString("looks: { a: { kind: TRAIL, name: { en: A }, particle: BLOCK }, b: { kind: CAT, name: { en: B } } }");
        assertEquals(2, TravelLookConfig.validate(yaml).size());
        assertFalse(TravelLookConfig.load(yaml).looks().containsKey("a"));
    }
}
