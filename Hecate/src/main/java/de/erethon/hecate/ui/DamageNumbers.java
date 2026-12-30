package de.erethon.hecate.ui;

import de.erethon.hecate.Hecate;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.format.TextColor;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.world.phys.Vec3;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Display;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The numbers next to whatever a player hits. Only that player sees them, so they are packets and never enter the
 * world. Main thread only.
 */
public final class DamageNumbers implements Listener {

    private static final Key DAMAGE_FONT = Key.key("hecate:combat_damage");
    private static final TextColor CRITICAL_COLOR = TextColor.color(0xFFC83D);
    private static final Color DAMAGE_BACKGROUND = Color.fromARGB(130, 18, 17, 23);
    private static final int SHOWN_MILLIS = 1500;
    private static final int CLEANUP_TICKS = 5;

    private record Number(PacketText text, long shownAt) { }

    private record StackKey(UUID viewer, int target) { }

    /** Everything one player currently sees on one target, newest first. */
    private static final class Stack {
        private final Player viewer;
        private final LivingEntity target;
        private final Deque<Number> numbers = new ArrayDeque<>();

        private Stack(Player viewer, LivingEntity target) {
            this.viewer = viewer;
            this.target = target;
        }
    }

    private final Map<StackKey, Stack> stacks = new HashMap<>();

    public DamageNumbers(Hecate plugin) {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, this::removeOld, 0, CLEANUP_TICKS);
    }

    public void show(Player viewer, LivingEntity target, double damage, PDamageType type, boolean critical) {
        Location at = target.getLocation();
        PacketText text = new PacketText(target.getWorld().createEntity(at, TextDisplay.class));
        TextDisplay display = text.template();
        display.setBillboard(Display.Billboard.CENTER);
        display.setDefaultBackground(false);
        display.setBackgroundColor(DAMAGE_BACKGROUND);
        display.setInterpolationDuration(4);
        display.setInterpolationDelay(0);

        Stack stack = stacks.computeIfAbsent(new StackKey(viewer.getUniqueId(), target.getEntityId()), key -> new Stack(viewer, target));
        stack.numbers.addFirst(new Number(text, System.currentTimeMillis()));
        arrange(stack);
        send(viewer, text.spawn(new Vec3(at.getX(), at.getY(), at.getZ())));
        send(viewer, text.data(text(viewer, damage, type, critical)));
        mount(stack);
        for (Number number : stack.numbers) {
            if (number.text == text) continue;
            Packet<?> moved = number.text.changes();
            if (moved != null) send(viewer, moved);
        }
    }

    private static Component text(Player viewer, double damage, PDamageType type, boolean critical) {
        String rounded = BigDecimal.valueOf(Math.round(damage * 100.0), 2).stripTrailingZeros().toPlainString();
        // Without a mark a critical hit looks like unexplained double damage
        Component number = Component.text(rounded, critical ? CRITICAL_COLOR
                : TextColor.lerp(0.35f, DamageColor.getColorForDamageType(type), NamedTextColor.WHITE));
        if (viewer.hasMetadata(SkillVfx.LOADED_METADATA)) {
            number = number.font(DAMAGE_FONT);
        }
        if (critical) { // The damage font only has digits
            number = number.append(Component.text("!").font(Style.DEFAULT_FONT));
        }
        return number;
    }

    private static void arrange(Stack stack) {
        float sideOffset = (float) (stack.target.getWidth() / 2 + 0.4);
        int index = 0;
        for (Number number : stack.numbers) {
            float scale = index == 0 ? 0.50f : 0.40f;
            number.text.template().setTransformation(new Transformation(new Vector3f(sideOffset, 0.18f + index * 0.12f, 0),
                    new AxisAngle4f(), new Vector3f(scale), new AxisAngle4f()));
            index++;
        }
    }

    private void mount(Stack stack) {
        // The client does not know the mob behind a model. There the numbers stay where the hit was.
        if (!stack.viewer.canSee(stack.target)) return;
        Spellbook.getInstance().getPacketRiders().mount(stack.viewer, stack.target, stack,
                stack.numbers.stream().mapToInt(number -> number.text.id()).toArray());
    }

    private void removeOld() {
        long now = System.currentTimeMillis();
        stacks.values().removeIf(stack -> {
            int[] old = stack.numbers.stream().filter(number -> number.shownAt + SHOWN_MILLIS < now)
                    .mapToInt(number -> number.text.id()).toArray();
            if (old.length == 0) return false;
            for (int ignored : old) stack.numbers.removeLast();
            send(stack.viewer, new ClientboundRemoveEntitiesPacket(old));
            if (stack.numbers.isEmpty()) {
                Spellbook.getInstance().getPacketRiders().forget(stack.viewer, stack.target, stack);
                return true;
            }
            mount(stack);
            return false;
        });
    }

    @EventHandler
    private void onQuit(PlayerQuitEvent event) {
        UUID viewer = event.getPlayer().getUniqueId();
        stacks.keySet().removeIf(key -> key.viewer.equals(viewer));
    }

    public void close() {
        for (Stack stack : stacks.values()) {
            Spellbook.getInstance().getPacketRiders().forget(stack.viewer, stack.target, stack);
            send(stack.viewer, new ClientboundRemoveEntitiesPacket(stack.numbers.stream().mapToInt(number -> number.text.id()).toArray()));
        }
        stacks.clear();
    }

    private static void send(Player viewer, Packet<?> packet) {
        ((CraftPlayer) viewer).getHandle().connection.send(packet);
    }
}
