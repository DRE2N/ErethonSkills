package de.erethon.spellbook.utils;

import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventException;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredListener;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SpellListenersTest {

    public static class HitEvent extends Event implements Cancellable {
        private static final HandlerList HANDLERS = new HandlerList();
        private boolean cancelled;

        @Override public HandlerList getHandlers() { return HANDLERS; }
        public static HandlerList getHandlerList() { return HANDLERS; }
        @Override public boolean isCancelled() { return cancelled; }
        @Override public void setCancelled(boolean cancel) { cancelled = cancel; }
    }

    public static class SkillHitEvent extends HitEvent { }

    private final List<String> calls = new ArrayList<>();
    private Runnable during = () -> { };

    public class Skill implements Listener {
        private final String name;

        Skill(String name) { this.name = name; }

        @EventHandler
        private void onHit(HitEvent event) {
            calls.add(name + " hit");
            during.run();
        }

        @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
        public void onSkillHit(SkillHitEvent event) { calls.add(name + " skill hit"); }
    }

    public class Broken implements Listener {
        @EventHandler
        public void onHit(HitEvent event) { throw new IllegalStateException("expected by the test"); }
    }

    private final Logger logger = Logger.getLogger("SpellListenersTest");
    private final Plugin plugin = (Plugin) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Plugin.class},
            (proxy, method, arguments) -> switch (method.getName()) {
                case "isEnabled" -> true;
                case "getLogger" -> logger;
                case "hashCode" -> 1;
                case "equals" -> proxy == arguments[0];
                default -> null;
            });
    private final SpellListeners listeners = new SpellListeners(plugin);

    @AfterEach
    void clear() {
        HitEvent.HANDLERS.unregister(plugin);
    }

    private static void call(Event event) throws EventException {
        for (RegisteredListener listener : event.getHandlers().getRegisteredListeners()) listener.callEvent(event);
    }

    @Test
    void everyoneIsCalledInOrderAndOnlyForTheirEvents() throws EventException {
        listeners.add(new Skill("a"));
        listeners.add(new Skill("b"));
        assertEquals(2, HitEvent.HANDLERS.getRegisteredListeners().length);
        call(new HitEvent());
        assertEquals(List.of("a hit", "b hit"), calls);
        calls.clear();
        call(new SkillHitEvent());
        assertEquals(List.of("a hit", "b hit", "a skill hit", "b skill hit"), calls);
    }

    @Test
    void cancelledEventsAreSkippedByThoseWhoIgnoreThem() throws EventException {
        listeners.add(new Skill("a"));
        SkillHitEvent event = new SkillHitEvent();
        event.setCancelled(true);
        call(event);
        assertEquals(List.of("a hit"), calls);
    }

    @Test
    void theServerForgetsAnEventNobodyListensTo() throws EventException {
        Skill first = new Skill("a");
        Skill second = new Skill("b");
        listeners.add(first);
        listeners.add(second);
        listeners.remove(first);
        call(new HitEvent());
        assertEquals(List.of("b hit"), calls);
        listeners.remove(second);
        listeners.remove(second);
        assertEquals(0, HitEvent.HANDLERS.getRegisteredListeners().length);
        listeners.add(first);
        call(new HitEvent());
        assertEquals(List.of("b hit", "a hit"), calls);
    }

    @Test
    void skillsCanEndAndStartDuringAnEvent() throws EventException {
        Skill first = new Skill("a");
        Skill second = new Skill("b");
        listeners.add(first);
        listeners.add(second);
        during = () -> {
            during = () -> { };
            listeners.remove(first);
            listeners.add(new Skill("c"));
        };
        call(new HitEvent());
        assertEquals(List.of("a hit", "b hit"), calls);
        calls.clear();
        call(new HitEvent());
        assertEquals(List.of("b hit", "c hit"), calls);
    }

    @Test
    void anErrorDoesNotStopTheOthers() throws EventException {
        logger.setLevel(Level.OFF);
        listeners.add(new Broken());
        listeners.add(new Skill("a"));
        call(new HitEvent());
        assertEquals(List.of("a hit"), calls);
    }
}
