package de.erethon.spellbook.spells.vfx;

import de.erethon.spellbook.Spellbook;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.level.ServerPlayer;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Creatures that a skill takes away from the eyes of others, with everything they wear and hold. What their skills
 * leave in the world stays visible, unlike for somebody in another instance.
 */
public final class Hidden {

    private static final Map<UUID, Set<UUID>> VIEWERS = new HashMap<>();

    private Hidden() {
    }

    /** Hides the creature from everybody but its allies. Has to be called again and again, as others come closer. */
    public static void fromOthers(@NotNull LivingEntity creature) {
        Set<UUID> viewers = VIEWERS.computeIfAbsent(creature.getUniqueId(), id -> new HashSet<>());
        for (Player viewer : creature.getWorld().getPlayers()) {
            if (viewer == creature) continue;
            boolean hidden = viewers.contains(viewer.getUniqueId());
            if (Spellbook.isAlly(creature, viewer)) {
                if (hidden) {
                    viewers.remove(viewer.getUniqueId());
                    viewer.showEntity(Spellbook.getInstance().getImplementer(), creature);
                }
                continue;
            }
            // Somebody who came back or is hidden for another reason is asked as well.
            if (!viewer.canSee(creature)) continue;
            viewers.add(viewer.getUniqueId());
            viewer.hideEntity(Spellbook.getInstance().getImplementer(), creature);
            keepInList(creature, viewer);
        }
    }

    public static void end(@NotNull LivingEntity creature) {
        Set<UUID> viewers = VIEWERS.remove(creature.getUniqueId());
        if (viewers == null) return;
        for (UUID id : viewers) {
            Player viewer = Bukkit.getPlayer(id);
            if (viewer != null) viewer.showEntity(Spellbook.getInstance().getImplementer(), creature);
        }
    }

    public static boolean isHidden(@NotNull LivingEntity creature) {
        return VIEWERS.containsKey(creature.getUniqueId());
    }

    /** Whether the viewer may see what the skills of that caster leave in the world. */
    static boolean seesSkillsOf(@NotNull Entity caster, @NotNull Player viewer) {
        if (viewer.canSee(caster)) return true;
        Set<UUID> viewers = VIEWERS.get(caster.getUniqueId());
        return viewers != null && viewers.contains(viewer.getUniqueId());
    }

    /** Hiding a player also takes them off the player list, which would tell everybody. */
    private static void keepInList(LivingEntity creature, Player viewer) {
        if (!(creature instanceof Player player)) return;
        ServerPlayer hidden = ((CraftPlayer) player).getHandle();
        ServerPlayer receiver = ((CraftPlayer) viewer).getHandle();
        receiver.connection.send(ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(hidden), receiver));
    }
}
