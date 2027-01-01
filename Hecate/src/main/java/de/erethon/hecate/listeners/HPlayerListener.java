package de.erethon.hecate.listeners;

import com.destroystokyo.paper.event.player.PlayerPickupExperienceEvent;
import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import com.destroystokyo.paper.event.server.ServerTickStartEvent;
import de.erethon.bedrock.chat.MessageUtil;
import de.erethon.hecate.Hecate;
import de.erethon.hecate.casting.SpecialActionKey;
import de.erethon.hecate.data.DatabaseManager;
import de.erethon.hecate.data.HCharacter;
import de.erethon.hecate.data.HPlayer;
import de.erethon.hecate.events.CombatModeEnterEvent;
import de.erethon.hecate.events.CombatModeReason;
import de.erethon.hecate.progression.LevelUtil;
import de.erethon.hecate.translations.TranslationManager;
import de.erethon.hecate.ui.BankInventory;
import de.erethon.papyrus.combat.CombatDamageBreakdown;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellEffect;
import io.papermc.paper.event.player.AsyncChatEvent;
import io.papermc.paper.event.player.PlayerItemFrameChangeEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.BlockState;
import org.bukkit.block.ChiseledBookshelf;
import org.bukkit.block.DecoratedPot;
import org.bukkit.block.Shelf;
import org.bukkit.entity.Allay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntitySpawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerAttemptPickupItemEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class HPlayerListener implements Listener {

    private static final double BASIC_ATTACK_RAY_SIZE = 1.0;
    private static final double DEFAULT_BASIC_ATTACK_RANGE = 3.0;
    private static final int RESISTED_HIT_SOUND_COOLDOWN_TICKS = 4;

    private final Hecate plugin = Hecate.getInstance();
    private final Map<UUID, Integer> lastResistedHitSound = new HashMap<>();
    private final DatabaseManager cache =  Hecate.getInstance().getDatabaseManager();

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof LivingEntity target)) {
            return;
        }
        double damage = event.getDamage();
        CombatDamageBreakdown breakdown = event.getCombatBreakdown();
        if (damage <= 0 && breakdown != null && breakdown.damageAfterCritical() > 0
                && Double.isFinite(breakdown.damageAfterCritical())
                && breakdown.damageAfterResistance() <= 0) {
            Entity attacker = event.getDamageSource().getCausingEntity();
            if (attacker == null) {
                attacker = event.getDamager();
            }
            Location impact = target.getLocation();
            if (attacker instanceof Player player) {
                playResistedHit(player, impact);
            }
            if (target instanceof Player player && !player.equals(attacker)) {
                playResistedHit(player, impact);
            }
            return;
        }
        if (event.getDamager() instanceof Player player && plugin.getCombatPreferences(player).damageNumbers()) {
            plugin.getDamageNumbers().show(player, target, damage, event.getDamageType(), breakdown != null && breakdown.critical());
        }
    }

    private void playResistedHit(Player viewer, Location impact) {
        UUID viewerId = viewer.getUniqueId();
        int tick = Bukkit.getCurrentTick();
        Integer lastTick = lastResistedHitSound.get(viewerId);
        if (lastTick != null && tick - lastTick < RESISTED_HIT_SOUND_COOLDOWN_TICKS) {
            return;
        }
        lastResistedHitSound.put(viewerId, tick);
        viewer.playSound(impact, Sound.ITEM_SHIELD_BLOCK, SoundCategory.PLAYERS, 0.2f, 1.6f);
    }

    @EventHandler
    public void onItemSwitch(PlayerItemHeldEvent event) {
        HCharacter hCharacter = cache.getCurrentCharacter(event.getPlayer());
        if (hCharacter == null || !hCharacter.isInCastMode()) {
            return;
        }
        event.setCancelled(true);
        hCharacter.getCastingManager().castSlot(event.getNewSlot());
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        HCharacter hCharacter = cache.getCurrentCharacter((Player) event.getWhoClicked());
        if (hCharacter == null) {
            return;
        }
        if (hCharacter.isInCastMode()) {
            event.setCancelled(true);
            // The swap key above a slot. Without an open inventory it reaches the server as another event and ends the combat mode.
            if (event.getClick() == ClickType.SWAP_OFFHAND && event.getClickedInventory() == event.getWhoClicked().getInventory()) {
                hCharacter.getCastingManager().toggleSkillDetails();
            }
        }
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        HCharacter hCharacter = cache.getCurrentCharacter(event.getPlayer());
        if (hCharacter != null && hCharacter.isInCastMode()) {
            event.setCancelled(true);
            if (hCharacter.getTraitline() != null && hCharacter.getTraitline().getSpecialAction(SpecialActionKey.Q) != null) {
                hCharacter.getTraitline().getSpecialAction(SpecialActionKey.Q).queue(event.getPlayer());
            }
        }
    }

    @EventHandler
    public void onRightclick(PlayerInteractEvent event) {
        if (event.getHand() == EquipmentSlot.HAND
                && (event.getAction() == Action.RIGHT_CLICK_AIR || event.getAction() == Action.RIGHT_CLICK_BLOCK)) {
            castRightclickAction(event.getPlayer());
        }
        if (event.getAction() == Action.LEFT_CLICK_AIR || event.getAction() == Action.LEFT_CLICK_BLOCK) {
            if (!tryBasicAttack(event.getPlayer())) {
                castLeftclickAction(event.getPlayer());
            }
        }
        // Handle bank access
        if (event.getAction().isRightClick() && event.hasBlock() && event.getClickedBlock() != null && event.getClickedBlock().getType() == Material.ENDER_CHEST) {
            BankInventory.open(event.getPlayer());
            event.setUseInteractedBlock(Event.Result.DENY);
            event.setCancelled(true);
        } else if (event.getAction() == Action.RIGHT_CLICK_BLOCK && isInCastMode(event.getPlayer()) && takesHeldItem(event.getClickedBlock().getState(false))) {
            event.setUseInteractedBlock(Event.Result.DENY);
        }
    }

    // The weapon and skills in the hand are copies during combat. Whatever takes one would keep it after the player got the items back.

    private boolean isInCastMode(Player player) {
        HCharacter hCharacter = cache.getCurrentCharacter(player);
        return hCharacter != null && hCharacter.isInCastMode();
    }

    private static boolean takesHeldItem(BlockState block) {
        return block instanceof Shelf || block instanceof DecoratedPot || block instanceof ChiseledBookshelf;
    }

    @EventHandler
    public void onItemFrame(PlayerItemFrameChangeEvent event) {
        if (event.getAction() == PlayerItemFrameChangeEvent.ItemFrameChangeAction.PLACE && isInCastMode(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onArmorStand(PlayerArmorStandManipulateEvent event) {
        if (isInCastMode(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onRightClickOnEntity(PlayerInteractEntityEvent event) {
        castRightclickAction(event.getPlayer());
        if (event.getRightClicked() instanceof Allay && isInCastMode(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityDamage(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player player
                && event.getEntity() instanceof LivingEntity target
                && Spellbook.canAttack(player, target)) {
            castLeftclickAction(player);
        }
    }

    @EventHandler
    public void onConnect(AsyncPlayerPreLoginEvent event) {
        if (!Hecate.getInstance().ready) { // Don't allow players to join before Hecate finishes initializing
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, TranslationManager.inBothLanguages("hecate.data.server_starting"));
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        // Fixes for spell effects after server crash
        Player player = event.getPlayer();
        player.setInvisible(false);
        player.setWalkSpeed(0.2f);
        player.setHealthScaled(true);
        player.setHealthScale(20.0);
    }

    @EventHandler
    public void onDisconnect(PlayerQuitEvent event) {
        lastResistedHitSound.remove(event.getPlayer().getUniqueId());
        plugin.forgetCombatPreferences(event.getPlayer());
        HCharacter character = cache.getCurrentCharacter(event.getPlayer());
        if (character != null && character.isInCastMode()) {
            character.switchCastMode(CombatModeReason.PLUGIN, false);
        }
        clearEffects(event.getPlayer());
    }

    /** The skills fill the hotbar during combat mode, but the real one behind them may still have room. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPickupWithoutRoom(PlayerAttemptPickupItemEvent event) {
        Player player = event.getPlayer();
        Item item = event.getItem();
        ItemStack stack = item.getItemStack();
        HCharacter character = cache.getCurrentCharacter(player);
        // Whatever still fits into the rest of the inventory goes there first. What is left comes here with the next try.
        if (event.getRemaining() < stack.getAmount() || character == null || !character.isInCastMode()
                || item.getOwner() != null && !item.getOwner().equals(player.getUniqueId())) {
            return;
        }
        int room = character.getStoredHotbarRoom(stack);
        if (room <= 0) {
            return;
        }
        int left = stack.getAmount() - room;
        item.setItemStack(stack.asQuantity(room)); // As the server does it for this event
        EntityPickupItemEvent pickup = new EntityPickupItemEvent(player, item, left);
        pickup.setCancelled(!player.getCanPickupItems());
        event.setFlyAtPlayer(false);
        event.setCancelled(true);
        if (!pickup.callEvent()) {
            item.setItemStack(stack);
            return;
        }
        character.addToStoredHotbar(item.getItemStack());
        player.playPickupItemAnimation(item, room);
        if (left > 0) {
            item.setItemStack(stack.asQuantity(left));
        } else {
            item.remove();
        }
    }

    /** The server resets what it sent about experience with the world. */
    @EventHandler
    private void onWorldChange(PlayerChangedWorldEvent event) {
        LevelUtil.displayCharLevel(event.getPlayer());
    }

    @EventHandler
    private void onXpReceive(PlayerPickupExperienceEvent event) {
        event.setCancelled(true);
    }

    @EventHandler
    private void onXpDrop(EntitySpawnEvent event) {
        if (event.getEntity() instanceof ExperienceOrb orb) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    private void onRespawn(PlayerPostRespawnEvent event) {
        clearEffects(event.getPlayer()); // The killing spell may have applied more effects after the death
        LevelUtil.displayCharLevel(event.getPlayer());
        HCharacter character = cache.getCurrentCharacter(event.getPlayer());
        if (character != null && character.isInCastMode()) character.getCastingManager().onRespawn();
    }

    @EventHandler(ignoreCancelled = true)
    private void onDeath(PlayerDeathEvent event) {
        Component deathMessage = event.deathMessage();
        event.deathMessage(null);
        if (deathMessage != null) {
            event.getPlayer().sendMessage(deathMessage);
        }

        clearEffects(event.getPlayer());
    }

    /** Ends all spell effects. They would keep running on the player after a respawn otherwise. */
    private void clearEffects(Player player) {
        for (SpellEffect effect : new ArrayList<>(player.getEffects())) {
            player.getEffects().remove(effect);
            effect.onRemove();
        }
    }

    private void castRightclickAction(Player player) {
        HCharacter hCharacter = cache.getCurrentCharacter(player);
        if (hCharacter == null || !hCharacter.isInCastMode()) return;
        hCharacter.getCastingManager().castRightClick();
    }

    private void castLeftclickAction(Player player) {
        HCharacter hCharacter = cache.getCurrentCharacter(player);
        if (hCharacter == null || !hCharacter.isInCastMode()) return;
        if (hCharacter.getTraitline() != null && hCharacter.getTraitline().getSpecialAction(SpecialActionKey.LEFT_CLICK) != null) {
            hCharacter.getTraitline().getSpecialAction(SpecialActionKey.LEFT_CLICK).queue(player);
        }
    }

    private boolean tryBasicAttack(Player player) {
        if (cache.getCurrentCharacter(player) == null) {
            return false;
        }

        AttributeInstance interactionRange = player.getAttribute(Attribute.ENTITY_INTERACTION_RANGE);
        double range = interactionRange == null ? DEFAULT_BASIC_ATTACK_RANGE : interactionRange.getValue();
        RayTraceResult result = player.getWorld().rayTrace(
                player.getEyeLocation(),
                player.getEyeLocation().getDirection(),
                range,
                FluidCollisionMode.NEVER,
                true,
                BASIC_ATTACK_RAY_SIZE,
                entity -> entity instanceof LivingEntity living
                        && entity != player
                        && Spellbook.canAttack(player, living)
        );

        if (result != null && result.getHitEntity() instanceof LivingEntity target) {
            player.attack(target);
            return true;
        }
        return false;
    }

    // Lets handle resourcepacks on the proxy in the config phase instead.
    /*private void finishResourcepack(Player player, HPlayer hPlayer) {
        if (hPlayer.isAutoJoinWithLastCharacter() && hPlayer.getSelectedCharacterID() != 0) {
            CraftPlayer craftPlayer = (CraftPlayer) player;
            ServerPlayer serverPlayer = craftPlayer.getHandle();
            serverPlayer.server.getPlayerList().switchProfile(serverPlayer, hPlayer.getSelectedCharacterID());
            serverPlayer.setGameMode(serverPlayer.gameMode.getGameModeForPlayer());
            player.removePotionEffect(PotionEffectType.BLINDNESS);
            MessageUtil.sendMessage(player, "<gray>Automatically selected the last character. <br><i>If you want to select a different character, use /h character.");
            return;
        }
        BukkitRunnable runnable = new BukkitRunnable() {
            @Override
            public void run() {
                new CharacterSelection(hPlayer);
            }
        };
        runnable.runTaskLater(Hecate.getInstance(), 5);
    }*/
}
