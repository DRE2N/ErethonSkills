package de.erethon.hecate.ui;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.utils.PacketRiders;
import net.kyori.adventure.text.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.phys.Vec3;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;

import java.util.*;

/** Detached metadata templates allocate vanilla IDs, but never enter a world or its entity tracker. */
final class PacketNameplates {
    private final EntityStatusDisplay owner;
    private final TextDisplay[] lines = new TextDisplay[EntityStatusDisplay.ROWS];
    private final Map<Player, Integer> masks = new HashMap<>();
    private Vec3 lastPosition;

    PacketNameplates(EntityStatusDisplay owner) { this.owner = owner; }

    private Vec3 position() {
        var holder = ((CraftEntity) owner.holder).getHandle();
        return owner.detached() ? holder.position().add(0, owner.anchorHeight(), 0) : holder.position();
    }

    void track(Set<Player> tracking) {
        for (var it = masks.entrySet().iterator(); it.hasNext();) {
            var entry = it.next();
            if (!tracking.contains(entry.getKey()) || !entry.getKey().isOnline()) {
                drop(entry.getKey(), entry.getValue());
                it.remove();
            }
        }
        for (Player viewer : tracking) {
            if (viewer.equals(owner.holder) || masks.containsKey(viewer)) continue;
            int mask = 0;
            for (int row = 0; row < lines.length; row++) {
                if (owner.text(row).equals(Component.empty())) continue;
                spawn(viewer, row);
                mask |= 1 << row;
            }
            masks.put(viewer, mask);
            mount(viewer, mask);
        }
    }

    private void spawn(Player viewer, int row) {
        if (lines[row] == null) {
            lines[row] = owner.createLine(row);
            owner.layout(lines[row], row);
        }
        lines[row].text(owner.text(row));
        var entity = ((CraftEntity) lines[row]).getHandle();
        var pos = position();
        entity.setPos(pos.x, pos.y, pos.z);
        send(viewer, new ClientboundAddEntityPacket(entity.getId(), entity.getUUID(), pos.x, pos.y, pos.z,
                0, 0, entity.getType(), 0, Vec3.ZERO, 0));
        metadata(viewer, row);
    }

    private void metadata(Player viewer, int row) {
        lines[row].text(owner.text(row, viewer));
        var entity = ((CraftEntity) lines[row]).getHandle();
        send(viewer, new ClientboundSetEntityDataPacket(entity.getId(), entity.getEntityData().packAll()));
    }

    void changed(int row) {
        int bit = 1 << row;
        boolean visible = !owner.text(row).equals(Component.empty());
        if (lines[row] != null) lines[row].text(owner.text(row));
        for (var entry : masks.entrySet()) {
            Player viewer = entry.getKey();
            int mask = entry.getValue();
            if ((mask & bit) != 0 && visible) {
                metadata(viewer, row);
            } else if (((mask & bit) != 0) != visible) {
                if (visible) spawn(viewer, row);
                else destroy(viewer, bit);
                entry.setValue(mask ^ bit);
                mount(viewer, mask ^ bit);
            }
        }
    }

    void refresh(Player viewer) {
        int mask = masks.getOrDefault(viewer, 0);
        for (int row = 0; row < lines.length; row++)
            if ((mask & (1 << row)) != 0) metadata(viewer, row);
    }

    void layoutChanged() {
        for (int row = 0; row < lines.length; row++)
            if (lines[row] != null) owner.layout(lines[row], row);
        masks.keySet().forEach(this::refresh);
    }

    void viewRange(float range) {
        for (TextDisplay line : lines) if (line != null) line.setViewRange(range);
        masks.keySet().forEach(this::refresh);
    }

    void move() {
        if (!owner.detached() || masks.isEmpty()) return;
        var pos = position();
        if (pos.equals(lastPosition)) return;
        lastPosition = pos;
        for (int row = 0; row < lines.length; row++) {
            if (lines[row] == null) continue;
            var entity = ((CraftEntity) lines[row]).getHandle();
            entity.setPos(pos.x, pos.y, pos.z);
            var packet = ClientboundEntityPositionSyncPacket.of(entity);
            for (var entry : masks.entrySet())
                if ((entry.getValue() & (1 << row)) != 0) send(entry.getKey(), packet);
        }
    }

    private void mount(Player viewer, int mask) {
        PacketRiders riders = Spellbook.getInstance().getPacketRiders();
        if (owner.detached()) {
            riders.forget(viewer, owner.holder, this);
            return;
        }
        riders.mount(viewer, owner.holder, this, ids(mask));
    }

    private int[] ids(int mask) {
        int[] ids = new int[Integer.bitCount(mask)];
        int i = 0;
        for (int row = 0; row < lines.length; row++)
            if ((mask & (1 << row)) != 0) ids[i++] = lines[row].getEntityId();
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
        Integer mask = masks.remove(viewer);
        if (mask != null) drop(viewer, mask);
    }

    void close() {
        masks.forEach(this::drop);
        masks.clear();
    }

    private static void send(Player player, Packet<?> packet) {
        ((CraftPlayer) player).getHandle().connection.send(packet);
    }
}
