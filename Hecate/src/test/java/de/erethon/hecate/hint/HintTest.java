package de.erethon.hecate.hint;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

class HintTest {

    @Test
    void everyHintHasShortTextsInBothLanguages() {
        for (Hint hint : Hint.values()) {
            for (Locale locale : List.of(Locale.GERMAN, Locale.ENGLISH)) {
                String summary = PlainTextComponentSerializer.plainText().serialize(hint.summary(locale));
                assertFalse(summary.isBlank(), hint.id());
                assertTrue(summary.length() <= 110, hint.id() + " is too long for a chat line: " + summary.length());
                assertFalse(summary.contains("<"), hint.id() + " has a broken tag: " + summary);
                assertEquals(2, hint.details(locale).size(), hint.id());
            }
            assertSame(hint, Hint.byId(hint.id()));
        }
    }

    @Test
    void spacesHintsOutAndShowsEachOnce() {
        HintQueue queue = new HintQueue();
        queue.offer(Hint.QUEST, 0);
        queue.offer(Hint.QUEST, 0);
        queue.offer(Hint.BANK, 0);
        assertEquals(Hint.QUEST, queue.poll(0, false));
        assertNull(queue.poll(HintQueue.PAUSE - 1, false));
        assertEquals(Hint.BANK, queue.poll(HintQueue.PAUSE, false));
        assertFalse(queue.isFinished(HintQueue.PAUSE));
        assertTrue(queue.isFinished(HintQueue.PAUSE * 2));
    }

    @Test
    void onlyFightHintsInterruptFights() {
        HintQueue queue = new HintQueue();
        queue.offer(Hint.LEVEL_UP, 0);
        assertNull(queue.poll(0, true));
        queue.offer(Hint.DODGE, 1);
        assertEquals(Hint.DODGE, queue.poll(1, true));
        assertEquals(Hint.LEVEL_UP, queue.poll(1 + HintQueue.PAUSE, false));
    }

    @Test
    void dropsHintsThatWaitedTooLong() {
        HintQueue queue = new HintQueue();
        queue.offer(Hint.BANK, 0);
        assertNull(queue.poll(HintQueue.EXPIRY + 1, false));
        assertTrue(queue.isFinished(HintQueue.EXPIRY + 1));
    }

    @Test
    void ignoresRemovedHints() {
        HintProfile profile = new HintProfile();
        profile.read("""
                {"enabled":true,"tutorialDone":false,"seen":["removed_hint","%s"]}
                """.formatted(Hint.DODGE.id()));
        assertEquals(List.of(Hint.DODGE), profile.seen());
        assertTrue(profile.isEnabled());
        assertFalse(profile.isTutorialDone());
    }

    @Test
    void profileSurvivesStorage() {
        HintProfile profile = new HintProfile();
        profile.markSeen(Hint.DODGE);
        profile.setEnabled(false);
        profile.setTutorialDone(true);
        HintProfile loaded = new HintProfile();
        loaded.read(profile.write());
        assertEquals(List.of(Hint.DODGE), loaded.seen());
        assertFalse(loaded.isEnabled());
        assertTrue(loaded.isTutorialDone());
    }
}
