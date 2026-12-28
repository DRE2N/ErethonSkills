package de.erethon.spellbook.aoe.telegraph;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.VisualSettings;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import io.papermc.paper.entity.PlayerPostEffects;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.TextColor;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.world.phys.Vec3;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * The areas one player sees. Each one is a text display only this player knows about, whose glyphs the
 * resource pack turns into data for the shader that paints the ground.
 */
final class TelegraphView {

    private static final Key EFFECT = Key.key("hecate", "telegraphs");
    private static final Key FONT = Key.key("hecate", "shader_data");
    private static final int EFFECT_LINGER_TICKS = 40;
    private static final int GLIDE_TICKS = 2;
    private static final double MAX_SEAT_OFFSET = 0.05;

    private static final class Shown {
        private TextDisplay display;
        private int block;
        private int version;
        private boolean danger;
        private boolean faint;
        private double x, y, z;
        private @Nullable TextDisplay rider;
        private @Nullable LivingEntity vehicle;
    }

    private final Player player;
    private final VisualSettings settings;
    private final Map<Telegraph, Shown> shown = new IdentityHashMap<>();
    private final boolean[] blocks = new boolean[TelegraphData.MAX_TELEGRAPHS];
    private World world;
    private int idleTicks;

    TelegraphView(Player player, VisualSettings settings) {
        this.player = player;
        this.settings = settings;
        this.world = player.getWorld();
    }

    static boolean isSupported(Player player, VisualSettings settings) {
        return settings.painted() && SkillVfx.availableTo(player);
    }

    VisualSettings settings() {
        return settings;
    }

    /** Switches the effect on without an area. It goes off again like after the last one. */
    void prepare() {
        addEffect();
    }

    /** @return false when nothing is left to do for this player */
    boolean update(List<Telegraph> visible) {
        if (player.getWorld() != world) {
            forget();
            world = player.getWorld();
        }
        for (Iterator<Map.Entry<Telegraph, Shown>> iterator = shown.entrySet().iterator(); iterator.hasNext(); ) {
            Map.Entry<Telegraph, Shown> entry = iterator.next();
            if (!visible.contains(entry.getKey())) {
                Shown gone = entry.getValue();
                iterator.remove();
                remove(gone);
            }
        }
        for (Telegraph telegraph : visible) {
            Shown current = shown.get(telegraph);
            if (current == null) {
                spawn(telegraph);
            } else {
                refresh(telegraph, current);
            }
        }
        if (shown.isEmpty()) {
            // Switching the effect off and on between two blows would be wasted work for the client.
            if (++idleTicks < EFFECT_LINGER_TICKS) {
                return true;
            }
            removeEffect();
            return false;
        }
        idleTicks = 0;
        addEffect();
        return true;
    }

    void hide() {
        shown.values().forEach(this::remove);
        forget();
    }

    /** For when the client already lost its entities. */
    void forget() {
        shown.values().forEach(this::forgetRider);
        shown.clear();
        Arrays.fill(blocks, false);
        removeEffect();
    }

    private void spawn(Telegraph telegraph) {
        boolean danger = telegraph.isDangerTo(player);
        boolean faint = !danger && telegraph.isFaintFor(player);
        int block = freeBlock(danger);
        if (block < 0) {
            return;
        }
        blocks[block] = true;
        Location center = telegraph.center();
        Location location = center.clone().add(0, TelegraphData.ANCHOR_HEIGHT, 0);
        TextDisplay display = createDisplay(location, new Vector3f(), encode(telegraph, block, danger, faint));
        display.setTeleportDuration(GLIDE_TICKS);

        Shown created = new Shown();
        created.display = display;
        created.block = block;
        created.danger = danger;
        created.faint = faint;
        created.version = telegraph.version();
        created.x = center.getX();
        created.y = center.getY();
        created.z = center.getZ();
        shown.put(telegraph, created);
        send(display, location);
        updateRider(telegraph, created);
    }

    private int[] encode(Telegraph telegraph, int block, boolean danger, boolean faint) {
        return faint ? telegraph.encodeFaint(block, settings.warning()) : telegraph.encode(block, danger, settings.warning());
    }

    private TextDisplay createDisplay(Location location, Vector3f translation, int[] payload) {
        TextDisplay display = world.createEntity(location, TextDisplay.class);
        display.setSeeThrough(true);
        display.setShadowed(false);
        display.setBackgroundColor(Color.fromARGB(0));
        display.setTextOpacity((byte) -1);
        display.setLineWidth(1_000_000);
        display.setViewRange(1000);
        display.setDisplayWidth(0);
        display.setDisplayHeight(0);
        display.setTransformation(new Transformation(translation, new AxisAngle4f(), new Vector3f(0.001f), new AxisAngle4f()));
        display.text(glyphs(payload));
        return display;
    }

    private void send(TextDisplay display, Location location) {
        var entity = ((CraftEntity) display).getHandle();
        send(new ClientboundAddEntityPacket(entity.getId(), entity.getUUID(), location.getX(), location.getY(), location.getZ(),
                0, 0, entity.getType(), 0, Vec3.ZERO, 0));
        sendData(display);
    }

    /**
     * Positions from the server always arrive a little late. A second display rides on the creature instead, so the
     * client itself keeps the area under its feet.
     */
    private void updateRider(Telegraph telegraph, Shown current) {
        LivingEntity followed = telegraph.followed();
        if (followed != null && followed != player && !followed.isTrackedBy(player)) {
            followed = null;
        }
        if (followed == current.vehicle) {
            return;
        }
        removeRider(current);
        if (followed == null) {
            return;
        }
        current.vehicle = followed;
        Location location = followed.getLocation();
        location.setRotation(0, 0);
        TextDisplay rider = createDisplay(location, telegraph.offset().toVector3f().mul(1, 0, 1),
                TelegraphData.encodeRider(current.block));
        Vec3 seat = ((CraftEntity) followed).getHandle().getPassengerRidingPosition(((CraftEntity) rider).getHandle());
        if (Math.abs(seat.x - location.getX()) + Math.abs(seat.z - location.getZ()) > MAX_SEAT_OFFSET) {
            // Its seat is not above the middle and turns with it.
            return;
        }
        current.rider = rider;
        send(rider, location);
        Spellbook.getInstance().getPacketRiders().mount(player, followed, current, rider.getEntityId());
    }

    private void removeRider(Shown current) {
        if (current.rider != null) {
            send(new ClientboundRemoveEntitiesPacket(current.rider.getEntityId()));
        }
        forgetRider(current);
    }

    private void forgetRider(Shown current) {
        if (current.rider != null) {
            Spellbook.getInstance().getPacketRiders().forget(player, current.vehicle, current);
        }
        current.rider = null;
        current.vehicle = null;
    }

    private void refresh(Telegraph telegraph, Shown current) {
        if (current.version != telegraph.version()) {
            current.version = telegraph.version();
            current.display.text(glyphs(encode(telegraph, current.block, current.danger, current.faint)));
            sendData(current.display);
        }
        Location center = telegraph.center();
        if (Math.abs(center.getX() - current.x) + Math.abs(center.getY() - current.y) + Math.abs(center.getZ() - current.z) > 0.005) {
            current.x = center.getX();
            current.y = center.getY();
            current.z = center.getZ();
            var entity = ((CraftEntity) current.display).getHandle();
            entity.setPos(current.x, current.y + TelegraphData.ANCHOR_HEIGHT, current.z);
            send(ClientboundEntityPositionSyncPacket.of(entity));
        }
        updateRider(telegraph, current);
    }

    /** When everything is in use, a warning takes the place of something harmless. */
    private int freeBlock(boolean danger) {
        for (int i = 0; i < blocks.length; i++) {
            if (!blocks[i]) {
                return i;
            }
        }
        if (danger) {
            for (Map.Entry<Telegraph, Shown> entry : shown.entrySet()) {
                Shown harmless = entry.getValue();
                if (!harmless.danger) {
                    shown.remove(entry.getKey());
                    remove(harmless);
                    return harmless.block;
                }
            }
        }
        return -1;
    }

    private void remove(Shown gone) {
        blocks[gone.block] = false;
        removeRider(gone);
        send(new ClientboundRemoveEntitiesPacket(gone.display.getEntityId()));
    }

    /** Has to run before other effects that keep data in the frame, because they clean it up. */
    private void addEffect() {
        PlayerPostEffects effects = player.postEffects();
        List<Key> active = effects.values();
        if (!active.isEmpty() && active.getFirst().equals(EFFECT)) {
            return;
        }
        List<Key> ordered = new ArrayList<>(active);
        ordered.remove(EFFECT);
        ordered.addFirst(EFFECT);
        effects.set(ordered);
    }

    private void removeEffect() {
        if (player.postEffects().values().contains(EFFECT)) {
            player.postEffects().remove(EFFECT);
        }
    }

    /** Takes pairs of slot and value. Neighbours with the same value share one component. */
    private static Component glyphs(int[] payload) {
        TextComponent.Builder text = Component.text().font(FONT);
        StringBuilder run = new StringBuilder();
        for (int i = 0; i < payload.length; i += 2) {
            run.append((char) (0xE000 + payload[i]));
            if (i + 2 >= payload.length || payload[i + 3] != payload[i + 1]) {
                text.append(Component.text(run.toString(), TextColor.color(payload[i + 1])));
                run.setLength(0);
            }
        }
        return text.build();
    }

    private void sendData(TextDisplay display) {
        var entity = ((CraftEntity) display).getHandle();
        send(new ClientboundSetEntityDataPacket(entity.getId(), entity.getEntityData().packAll()));
    }

    private void send(Packet<?> packet) {
        ((CraftPlayer) player).getHandle().connection.send(packet);
    }
}
