package de.erethon.hecate.ui;

import io.papermc.paper.adventure.PaperAdventure;
import net.kyori.adventure.text.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.entity.TextDisplay;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * A text display that only exists for the players it is sent to. It gets an entity ID but never enters a world, so the
 * server does not tick, track or save it. The text is not part of the template: an entity compares a new text with the
 * last one, which takes far longer than sending it.
 */
final class PacketText {

    private static int textId = -1;

    private final TextDisplay template;
    private final Entity handle;

    PacketText(TextDisplay template) {
        this.template = template;
        this.handle = ((CraftEntity) template).getHandle();
        if (textId < 0) {
            // The name of an entity is optional and has another type, so this only finds the text
            textId = handle.getEntityData().packAll().stream()
                    .filter(value -> value.serializer() == EntityDataSerializers.COMPONENT).findFirst().orElseThrow().id();
        }
    }

    /** For everything except the text. Changes have to be sent with {@link #data} or {@link #changes}. */
    TextDisplay template() {
        return template;
    }

    int id() {
        return handle.getId();
    }

    Packet<ClientGamePacketListener> spawn(Vec3 at) {
        return new ClientboundAddEntityPacket(handle.getId(), handle.getUUID(), at.x, at.y, at.z, 0, 0, handle.getType(), 0, Vec3.ZERO, 0);
    }

    /** Everything a client has to know about the display. */
    Packet<ClientGamePacketListener> data(Component text) {
        List<SynchedEntityData.DataValue<?>> values = new ArrayList<>(handle.getEntityData().packAll());
        SynchedEntityData.DataValue<?> value = value(text);
        values.replaceAll(old -> old.id() == textId ? value : old);
        handle.getEntityData().packDirty(); // Nothing of it has to be sent again
        return new ClientboundSetEntityDataPacket(handle.getId(), values);
    }

    /** Only another text, for clients that know the display. */
    Packet<ClientGamePacketListener> text(Component text) {
        return new ClientboundSetEntityDataPacket(handle.getId(), List.of(value(text)));
    }

    /** What was changed on the template since the last time, or null. */
    @Nullable Packet<ClientGamePacketListener> changes() {
        List<SynchedEntityData.DataValue<?>> changed = handle.getEntityData().packDirty();
        return changed == null || changed.isEmpty() ? null : new ClientboundSetEntityDataPacket(handle.getId(), changed);
    }

    private static SynchedEntityData.DataValue<?> value(Component text) {
        return new SynchedEntityData.DataValue<>(textId, EntityDataSerializers.COMPONENT, PaperAdventure.asVanilla(text));
    }
}
