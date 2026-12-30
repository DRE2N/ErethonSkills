package de.erethon.spellbook.utils;

import de.erethon.spellbook.Spellbook;
import org.bukkit.Bukkit;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.EventExecutor;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredListener;
import org.jetbrains.annotations.NotNull;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;

/**
 * The events of running skills, traits and effects. They come and go all the time, and with the plugin manager each of
 * them would search its class for handlers when it starts and all events of the server for itself when it ends. Here a
 * class is only searched once, and the server has one listener per event and priority for all of them.
 * <p>
 * Handlers behave as if they were registered with the plugin manager. Main thread only.
 */
public final class SpellListeners {

    private record Channel(Class<? extends Event> event, EventPriority priority) { }

    private record Handler(Channel channel, boolean ignoreCancelled, EventExecutor executor) { }

    private record Active(Listener listener, Handler handler) { }

    /** Everyone who listens to an event with the same priority, in the order they started. */
    private static final class Receiver implements Listener {
        private final HandlerList list;
        private RegisteredListener registered;
        /** Replaced and never changed, so that listeners can come and go during an event. */
        private Active[] active = {};

        private Receiver(HandlerList list) {
            this.list = list;
        }
    }

    private final Plugin plugin;
    private final Map<Class<?>, List<Handler>> handlers = new HashMap<>();
    private final Map<Channel, Receiver> receivers = new HashMap<>();

    public SpellListeners(@NotNull Plugin plugin) {
        this.plugin = plugin;
    }

    public static void register(@NotNull Listener listener) {
        Spellbook.getInstance().getSpellListeners().add(listener);
    }

    /** Does nothing for a listener that was not registered. */
    public static void unregister(@NotNull Listener listener) {
        Spellbook.getInstance().getSpellListeners().remove(listener);
    }

    /** For skills whose projectiles are still in the air when they end. With 0 ticks right now. */
    public static void unregisterLater(@NotNull Listener listener, int ticks) {
        SpellListeners listeners = Spellbook.getInstance().getSpellListeners();
        if (ticks > 0 && listeners.plugin.isEnabled()) {
            Bukkit.getScheduler().runTaskLater(listeners.plugin, () -> listeners.remove(listener), ticks);
        } else {
            listeners.remove(listener);
        }
    }

    void add(Listener listener) {
        for (Handler handler : handlers.computeIfAbsent(listener.getClass(), this::find)) {
            Receiver receiver = receivers.computeIfAbsent(handler.channel(), this::open);
            Active[] active = Arrays.copyOf(receiver.active, receiver.active.length + 1);
            active[active.length - 1] = new Active(listener, handler);
            receiver.active = active;
        }
    }

    void remove(Listener listener) {
        for (Handler handler : handlers.getOrDefault(listener.getClass(), List.of())) {
            Receiver receiver = receivers.get(handler.channel());
            if (receiver == null) {
                continue;
            }
            receiver.active = Arrays.stream(receiver.active).filter(active -> active.listener() != listener).toArray(Active[]::new);
            if (receiver.active.length == 0) { // The server does not create some events while nobody listens
                receiver.list.unregister(receiver.registered);
                receivers.remove(handler.channel());
            }
        }
    }

    private Receiver open(Channel channel) {
        Receiver receiver = new Receiver(handlerList(channel.event()));
        receiver.registered = new RegisteredListener(receiver, (listener, event) -> {
            if (channel.event().isInstance(event)) {
                call(receiver.active, event);
            }
        }, channel.priority(), plugin, false);
        receiver.list.register(receiver.registered);
        return receiver;
    }

    private void call(Active[] all, Event event) {
        for (Active active : all) {
            if (active.handler().ignoreCancelled() && event instanceof Cancellable cancellable && cancellable.isCancelled()) {
                continue;
            }
            try {
                active.handler().executor().execute(active.listener(), event);
            } catch (Throwable throwable) {
                plugin.getLogger().log(Level.SEVERE, "Could not pass event " + event.getEventName() + " to "
                        + active.listener().getClass().getName(), throwable);
            }
        }
    }

    /** The same methods the plugin manager would use. */
    private List<Handler> find(Class<?> type) {
        Set<Method> methods = new LinkedHashSet<>(List.of(type.getMethods()));
        methods.addAll(List.of(type.getDeclaredMethods()));
        List<Handler> found = new ArrayList<>();
        for (Method method : methods) {
            EventHandler annotation = method.getAnnotation(EventHandler.class);
            if (annotation == null || method.isBridge() || method.isSynthetic()) {
                continue;
            }
            if (method.getParameterCount() != 1 || !Event.class.isAssignableFrom(method.getParameterTypes()[0])) {
                plugin.getLogger().severe("Not an event handler: " + method);
                continue;
            }
            Class<? extends Event> event = method.getParameterTypes()[0].asSubclass(Event.class);
            found.add(new Handler(new Channel(event, annotation.priority()), annotation.ignoreCancelled(), EventExecutor.create(method, event)));
        }
        return List.copyOf(found);
    }

    private static HandlerList handlerList(Class<? extends Event> event) {
        for (Class<?> type = event; type != null && type != Event.class; type = type.getSuperclass()) {
            try {
                Method method = type.getDeclaredMethod("getHandlerList");
                method.setAccessible(true);
                return (HandlerList) method.invoke(null);
            } catch (NoSuchMethodException inherited) {
                // It uses the list of the event it extends
            } catch (ReflectiveOperationException exception) {
                throw new IllegalArgumentException("Cannot listen to " + event.getName(), exception);
            }
        }
        throw new IllegalArgumentException("No handler list for " + event.getName());
    }
}
