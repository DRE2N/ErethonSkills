package de.erethon.spellbook.spells.vfx;

import io.papermc.paper.entity.TeleportFlag;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.craftbukkit.CraftServer;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.entity.CraftItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * An item display that no world knows about. Skills use it like any other display, and {@link SkillDisplays} tells
 * its viewers at the end of the tick what became of it. Its id comes from the server like that of a real entity.
 */
final class PacketDisplay extends CraftItemDisplay {

    final SkillLook look;
    final List<SkillDisplays.Viewer> viewers = new ArrayList<>();
    boolean decoration;
    boolean removed;
    /** Whether somebody was looked for yet. Until then nothing about it left the server. */
    boolean announced;
    int born;
    /** Where its viewers believe it to be. */
    double sentX, sentY, sentZ;
    float sentYaw, sentPitch;
    @Nullable Player only;
    @Nullable Player except;
    /** Players this close to it do not see it. */
    double hiddenWithin;

    PacketDisplay(SkillLook look, Location at) {
        super((CraftServer) Bukkit.getServer(),
                new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, ((CraftWorld) at.getWorld()).getHandle()));
        this.look = look;
        getHandle().snapTo(at.getX(), at.getY(), at.getZ(), at.getYaw(), at.getPitch());
    }

    // The server only calls an entity valid while a world holds it, and only moves or removes it there.

    @Override
    public boolean isValid() {
        return !removed;
    }

    @Override
    public boolean isDead() {
        return removed;
    }

    @Override
    public void remove() {
        removed = true;
    }

    @Override
    public boolean teleport(Location location, PlayerTeleportEvent.TeleportCause cause, TeleportFlag... flags) {
        if (removed || location.getWorld() != getWorld()) return false;
        getHandle().snapTo(location.getX(), location.getY(), location.getZ(), location.getYaw(), location.getPitch());
        return true;
    }
}
