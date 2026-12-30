package de.erethon.hecate.ui;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.utils.PacketRiders;
import net.kyori.adventure.text.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.entity.PositionPath;
import net.minecraft.world.phys.Vec3;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;

import java.util.*;

/**
 * The rows of a nameplate for everyone who sees its holder. They ride on the holder, or on each other if the holder is
 * a model: then only the lowest one has to be moved.
 */
final class PacketNameplates {

    /** Which rows someone sees, and whether they still have to be told where the holder went. */
    private static final class View {
        private int mask;
        private boolean behind;
    }

    private final EntityStatusDisplay owner;
    private final PacketText[] lines = new PacketText[EntityStatusDisplay.ROWS];
    private final Map<Player, View> views = new HashMap<>();
    private Vec3 lastPosition;
    // Most viewers get the same text, so they share the packet
    private Component sharedText;
    private Packet<?> sharedPacket;
    private int sharedRow = -1;

    PacketNameplates(EntityStatusDisplay owner) { this.owner = owner; }

    private Vec3 position() {
        var holder = ((CraftEntity) owner.holder).getHandle();
        return owner.detached() ? holder.position().add(0, owner.anchorHeight(), 0) : holder.position();
    }

    void track(Set<Player> tracking) {
        for (var it = views.entrySet().iterator(); it.hasNext();) {
            var entry = it.next();
            if (!tracking.contains(entry.getKey()) || !entry.getKey().isOnline()) {
                drop(entry.getKey(), entry.getValue().mask);
                it.remove();
            }
        }
        for (Player viewer : tracking) {
            if (viewer.equals(owner.holder) || views.containsKey(viewer)) continue;
            View view = new View();
            for (int row = 0; row < lines.length; row++) {
                if (owner.text(row).equals(Component.empty())) continue;
                spawn(viewer, row);
                view.mask |= 1 << row;
            }
            views.put(viewer, view);
            mount(viewer, view.mask);
        }
    }

    private void spawn(Player viewer, int row) {
        if (lines[row] == null) {
            lines[row] = new PacketText(owner.createLine(row));
            owner.layout(lines[row].template(), row);
        }
        send(viewer, lines[row].spawn(position()));
        send(viewer, lines[row].data(owner.text(row, viewer)));
    }

    private Packet<?> textFor(Player viewer, int row) {
        Component text = owner.text(row, viewer);
        if (text != sharedText || row != sharedRow) {
            sharedText = text;
            sharedRow = row;
            sharedPacket = lines[row].text(text);
        }
        return sharedPacket;
    }

    void changed(int row) {
        int bit = 1 << row;
        boolean visible = !owner.text(row).equals(Component.empty());
        for (var entry : views.entrySet()) {
            Player viewer = entry.getKey();
            View view = entry.getValue();
            if ((view.mask & bit) != 0 && visible) {
                send(viewer, textFor(viewer, row));
            } else if (((view.mask & bit) != 0) != visible) {
                if (visible) spawn(viewer, row);
                else destroy(viewer, bit);
                view.mask ^= bit;
                mount(viewer, view.mask);
            }
        }
    }

    void refresh(Player viewer) {
        View view = views.get(viewer);
        if (view == null) return;
        for (int row = 0; row < lines.length; row++)
            if ((view.mask & (1 << row)) != 0) send(viewer, lines[row].data(owner.text(row, viewer)));
    }

    void layoutChanged() {
        for (int row = 0; row < lines.length; row++)
            if (lines[row] != null) owner.layout(lines[row].template(), row);
        views.keySet().forEach(this::refresh);
    }

    void viewRange(float range) {
        for (PacketText line : lines) if (line != null) line.template().setViewRange(range);
        views.keySet().forEach(this::refresh);
    }

    /** @param everyone also those who are too far away to read it. They only need to be right from time to time. */
    void move(boolean everyone) {
        if (!owner.detached() || views.isEmpty()) return;
        Vec3 pos = position();
        boolean moved = !pos.equals(lastPosition);
        if (!moved && !everyone) return;
        lastPosition = pos;
        Packet<?> packet = null;
        int packetRow = -1;
        for (var entry : views.entrySet()) {
            View view = entry.getValue();
            if (moved) view.behind = true;
            if (!view.behind || view.mask == 0) continue;
            if (!everyone && !canRead(entry.getKey(), view.mask, pos)) continue;
            view.behind = false;
            int row = Integer.numberOfTrailingZeros(view.mask);
            if (row != packetRow) {
                packetRow = row;
                packet = new ClientboundEntityPositionSyncPacket(lines[row].id(), PositionPath.of(pos), 0, 0, 0, false);
            }
            send(entry.getKey(), packet);
        }
    }

    private boolean canRead(Player viewer, int mask, Vec3 pos) {
        double reach = owner.reach(mask);
        return ((CraftPlayer) viewer).getHandle().position().distanceToSqr(pos) <= reach * reach;
    }

    private void mount(Player viewer, int mask) {
        PacketRiders riders = Spellbook.getInstance().getPacketRiders();
        if (!owner.detached()) {
            riders.mount(viewer, owner.holder, this, ids(mask));
            return;
        }
        riders.forget(viewer, owner.holder, this);
        int others = mask & (mask - 1);
        if (others != 0) send(viewer, PacketRiders.passengers(lines[Integer.numberOfTrailingZeros(mask)].id(), ids(others)));
    }

    private int[] ids(int mask) {
        int[] ids = new int[Integer.bitCount(mask)];
        int i = 0;
        for (int row = 0; row < lines.length; row++)
            if ((mask & (1 << row)) != 0) ids[i++] = lines[row].id();
        return ids;
    }

    private void drop(Player viewer, int mask) {
        Spellbook.getInstance().getPacketRiders().forget(viewer, owner.holder, this);
        destroy(viewer, mask);
    }

    private void destroy(Player viewer, int mask) {
        if (mask == 0 || !viewer.isOnline()) return;
        send(viewer, new ClientboundRemoveEntitiesPacket(ids(mask)));
    }

    void hide(Player viewer) {
        View view = views.remove(viewer);
        if (view != null) drop(viewer, view.mask);
    }

    void close() {
        views.forEach((viewer, view) -> drop(viewer, view.mask));
        views.clear();
    }

    private static void send(Player player, Packet<?> packet) {
        ((CraftPlayer) player).getHandle().connection.send(packet);
    }
}
