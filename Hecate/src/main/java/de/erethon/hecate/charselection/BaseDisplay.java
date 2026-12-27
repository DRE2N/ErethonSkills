package de.erethon.hecate.charselection;

import com.destroystokyo.paper.profile.CraftPlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import com.mojang.datafixers.util.Pair;
import de.erethon.hecate.Hecate;
import de.erethon.hecate.classes.Traitline;
import de.erethon.hecate.ui.CombatHud;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** A figure with the player's skin in the gear of a discipline. Only that player sees it. */
public class BaseDisplay {

    private final @Nullable Traitline discipline;
    private int entityId = -1;
    private Mannequin mannequin;

    /** @param discipline whose gear the figure wears, or null for none */
    public BaseDisplay(@Nullable Traitline discipline) {
        this.discipline = discipline;
    }

    public int getEntityId() {
        return entityId;
    }

    public void display(Player player, Location location) {
        UUID uuid = UUID.randomUUID();
        entityId = Bukkit.getUnsafe().nextEntityId(location.getWorld());
        try { // Futures swallow exceptions otherwise
            float yaw = location.getYaw();
            CraftPlayer craftPlayer = (CraftPlayer) player;
            ServerGamePacketListenerImpl connection = craftPlayer.getHandle().connection;
            // A profile with the properties of the player's profile, so the client can render the skin
            Set<ProfileProperty> properties = player.getPlayerProfile().getProperties();
            CraftPlayerProfile profile = new CraftPlayerProfile(uuid, "CharSel");
            profile.getProperties().addAll(properties);
            mannequin = new Mannequin(EntityTypes.MANNEQUIN, craftPlayer.getHandle().level());
            mannequin.setProfile(profile.buildResolvableProfile());

            connection.send(new ClientboundAddEntityPacket(entityId, uuid, location.getX(), location.getY(), location.getZ(),
                    location.getPitch(), yaw, EntityTypes.MANNEQUIN, 0, Vec3.ZERO, yaw));
            sendData(player);
            sendEquipment(player);
        } catch (Exception e) {
            Hecate.log("Could not show a figure in the character lobby: " + e);
            e.printStackTrace();
        }
    }

    public void remove(Player player) {
        if (entityId == -1) return;
        ((CraftPlayer) player).getHandle().connection.send(new ClientboundRemoveEntitiesPacket(entityId));
        entityId = -1;
        mannequin = null;
    }

    public void setGlowing(Player player, boolean glowing) {
        if (mannequin == null) return;
        mannequin.setGlowingTag(glowing);
        sendData(player);
    }

    private void sendData(Player player) {
        ((CraftPlayer) player).getHandle().connection.send(new ClientboundSetEntityDataPacket(entityId, mannequin.getEntityData().packAll()));
    }

    /** Also needed again once the resource pack has loaded, because the weapons have models of their own there. */
    public void sendEquipment(Player player) {
        if (discipline == null || entityId == -1) return;
        List<Pair<EquipmentSlot, ItemStack>> slots = new ArrayList<>();
        String weapon = SelectionText.tag(discipline.getWeaponTags(), "weapon.");
        if (weapon != null) slots.add(Pair.of(EquipmentSlot.MAINHAND, weapon(weapon, CombatHud.painted(player))));
        String armor = SelectionText.tag(discipline.getArmorTags(), "armor.");
        if (armor != null) {
            // The face stays visible, so players recognize themselves
            boolean light = armor.equals("light"), medium = armor.equals("medium");
            slots.add(armor(EquipmentSlot.CHEST, light ? Items.LEATHER_CHESTPLATE : medium ? Items.CHAINMAIL_CHESTPLATE : Items.IRON_CHESTPLATE));
            slots.add(armor(EquipmentSlot.LEGS, light ? Items.LEATHER_LEGGINGS : medium ? Items.CHAINMAIL_LEGGINGS : Items.IRON_LEGGINGS));
            slots.add(armor(EquipmentSlot.FEET, light ? Items.LEATHER_BOOTS : medium ? Items.CHAINMAIL_BOOTS : Items.IRON_BOOTS));
        }
        if (slots.isEmpty()) return;
        ((CraftPlayer) player).getHandle().connection.send(new ClientboundSetEquipmentPacket(entityId, slots, true));
    }

    private static Pair<EquipmentSlot, ItemStack> armor(EquipmentSlot slot, Item item) {
        return Pair.of(slot, new ItemStack(item));
    }

    private static ItemStack weapon(String type, boolean seesPackModels) {
        ItemStack stack = new ItemStack(switch (type) {
            case "axe" -> Items.STONE_AXE;
            case "shield" -> Items.SHIELD;
            case "spear", "glaive" -> Items.TRIDENT;
            case "bow" -> Items.BOW;
            case "seeker", "crossbow" -> Items.CROSSBOW;
            default -> Items.STONE_SWORD;
        });
        // The basic weapons of Hephaestus use these models. The seeker has none.
        if (seesPackModels && Set.of("axe", "dagger", "glaive", "greatsword", "shield", "shortsword", "spear", "sword").contains(type)) {
            stack.set(DataComponents.ITEM_MODEL, Identifier.fromNamespaceAndPath("erethon", type));
        }
        return stack;
    }
}
