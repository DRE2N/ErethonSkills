package de.erethon.hecate.trait;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TraitProfileTest {

    private static final String DISCIPLINE = "WarriorSwordstorm";
    private static final List<String> OPTIONS = List.of("EchoingSlash", "WideSweep", "StormRun");
    private final UUID character = UUID.randomUUID();

    @Test
    void firstOptionIsFreeAndUsedByDefault() {
        TraitProfile profile = new TraitProfile();
        assertTrue(profile.isUnlocked(DISCIPLINE, OPTIONS, "EchoingSlash"));
        assertFalse(profile.isUnlocked(DISCIPLINE, OPTIONS, "WideSweep"));
        assertFalse(profile.isUnlocked(DISCIPLINE, OPTIONS, "SomethingElse"));
        assertEquals("EchoingSlash", profile.chosen(character, DISCIPLINE, TraitSlot.STYLE, OPTIONS, false));
    }

    @Test
    void eachTrialPaysForOneTraitOfItsDiscipline() {
        TraitProfile profile = new TraitProfile();
        assertFalse(profile.unlock(DISCIPLINE, OPTIONS, "WideSweep"));
        assertTrue(profile.complete(DISCIPLINE, "old_master"));
        assertFalse(profile.complete(DISCIPLINE, "old_master"));
        assertEquals(0, profile.available("PaladinGuardian"));
        assertFalse(profile.unlock(DISCIPLINE, OPTIONS, "EchoingSlash"), "the free option must not cost a trial");
        assertTrue(profile.unlock(DISCIPLINE, OPTIONS, "WideSweep"));
        assertEquals(0, profile.available(DISCIPLINE));
        assertFalse(profile.unlock(DISCIPLINE, OPTIONS, "StormRun"));
    }

    @Test
    void scaledFightsHaveTheirOwnPick() {
        TraitProfile profile = new TraitProfile();
        profile.choose(character, DISCIPLINE, TraitSlot.STYLE, "StormRun", true);
        assertEquals("StormRun", profile.chosen(character, DISCIPLINE, TraitSlot.STYLE, OPTIONS, true));
        assertEquals("EchoingSlash", profile.chosen(character, DISCIPLINE, TraitSlot.STYLE, OPTIONS, false));
    }

    @Test
    void picksOfRemovedOptionsFallBackToTheFreeOne() {
        TraitProfile profile = new TraitProfile();
        profile.complete(DISCIPLINE, "old_master");
        profile.unlock(DISCIPLINE, OPTIONS, "StormRun");
        profile.choose(character, DISCIPLINE, TraitSlot.STYLE, "StormRun", false);
        assertEquals("EchoingSlash", profile.chosen(character, DISCIPLINE, TraitSlot.STYLE, OPTIONS.subList(0, 2), false));
    }

    @Test
    void survivesSaving() throws Exception {
        TraitProfile profile = new TraitProfile();
        profile.complete(DISCIPLINE, "old_master");
        profile.complete(DISCIPLINE, "last_light");
        profile.unlock(DISCIPLINE, OPTIONS, "WideSweep");
        profile.choose(character, DISCIPLINE, TraitSlot.STYLE, "WideSweep", false);
        profile.choose(character, DISCIPLINE, TraitSlot.STYLE, "StormRun", true);
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(profile.save().saveToString());
        TraitProfile loaded = TraitProfile.load(yaml);
        assertEquals(1, loaded.available(DISCIPLINE));
        assertEquals("WideSweep", loaded.chosen(character, DISCIPLINE, TraitSlot.STYLE, OPTIONS, false));
        assertEquals("StormRun", loaded.chosen(character, DISCIPLINE, TraitSlot.STYLE, OPTIONS, true));
    }

    @Test
    void bundledTrialsAreValidAndFillTheWindow() {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(new InputStreamReader(
                getClass().getResourceAsStream("/trials.yml"), StandardCharsets.UTF_8));
        assertEquals(List.of(), TrialConfig.validate(yaml));
        assertEquals(TrialConfig.MAX_TRIALS, TrialConfig.load(yaml).trials().size());
        yaml.set("trials.Bad Id.name.en", "x");
        assertFalse(TrialConfig.validate(yaml).isEmpty());
    }

    @org.junit.jupiter.api.Test
    void traitSlotsNeedThreeDifferentTraits() throws Exception {
        var yaml = new org.bukkit.configuration.file.YamlConfiguration();
        yaml.loadFromString("traitSlots:\n  style: { level: 10, traits: [A, B, C] }\n");
        org.junit.jupiter.api.Assertions.assertEquals(java.util.List.of(), de.erethon.hecate.classes.Traitline.validateTraitSlots(yaml));
        yaml.loadFromString("traitSlots:\n  style: { level: 10, traits: [A, B] }\n  hat: { traits: [D] }\n  bond: { level: 0, traits: [A, E, F] }\n");
        org.junit.jupiter.api.Assertions.assertEquals(4, de.erethon.hecate.classes.Traitline.validateTraitSlots(yaml).size());
    }

    @org.junit.jupiter.api.Test
    void theShippedTrialsAreValid() throws Exception {
        var yaml = new org.bukkit.configuration.file.YamlConfiguration();
        try (var in = TrialConfig.class.getResourceAsStream("/trials.yml")) {
            yaml.loadFromString(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
        }
        org.junit.jupiter.api.Assertions.assertEquals(java.util.List.of(), TrialConfig.validate(yaml));
        org.junit.jupiter.api.Assertions.assertEquals(6, TrialConfig.load(yaml).trials().size());
    }
}
