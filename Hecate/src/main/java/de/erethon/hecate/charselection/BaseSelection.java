package de.erethon.hecate.charselection;

import com.destroystokyo.paper.event.player.PlayerUseUnknownEntityEvent;
import de.erethon.hecate.Hecate;
import de.erethon.hecate.data.DatabaseManager;
import de.erethon.hecate.ui.CombatHud;
import de.erethon.rhea.Rhea;
import de.erethon.rhea.RheaPrompt;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A row of pedestals the player chooses from. Looking at one brings it forward, and any click takes it, from
 * wherever the player stands. What the click does is always in the action bar.
 */
public abstract class BaseSelection implements Listener {

    private static final NamespacedKey REACH = new NamespacedKey("hecate", "character_lobby");
    /** Enough to click every pedestal without walking. */
    private static final double EXTRA_REACH = 21;
    private static final double MAX_DISTANCE = 18;
    private static final double MAX_FALL = 6;
    private static final int CLICK_COOLDOWN = 6;
    private static final int CONFIRM_TICKS = 160;

    private static final double HEADING_BEHIND = 6;
    private static final double HEADING_HEIGHT = 7.2;
    private static final float HEADING_SCALE = 3;

    private static RheaPrompt prompt;

    protected final Hecate plugin = Hecate.getInstance();
    protected final DatabaseManager databaseManager = plugin.getDatabaseManager();
    protected final Player player;
    protected final CharacterLobby lobby;
    protected boolean playerIsDone = false;

    private final List<SelectionSlot> slots = new ArrayList<>();
    private Component headingText;
    private TextDisplay heading;
    private SelectionSlot focused;
    private BukkitTask task;
    private int ticks;
    private int lastClick;
    private boolean painted;
    private Locale locale;
    // For players who cannot see painted windows: the choice a second click confirms
    private Object pendingChoice;
    private Component pendingControls;
    private int pendingUntil;

    public BaseSelection(Player player, CharacterLobby lobby) {
        this.player = player;
        this.lobby = lobby;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    /** Fills the pedestals with {@link #addSlot}. */
    protected abstract void fillSlots(List<Location> pedestals);

    protected void addSlot(SelectionSlot slot) {
        slots.add(slot);
    }

    /** Shows the row from scratch. */
    protected void open(Component headingText) {
        clear();
        this.headingText = headingText;
        painted = CombatHud.painted(player);
        locale = player.locale();
        fillSlots(lobby.getPedestalLocations());
        for (SelectionSlot slot : slots) {
            if (slot.figure != null) slot.figure.display(player, slot.location);
            slot.spawn();
            showPrivateEntity(slot.plate);
            showPrivateEntity(slot.hitbox);
        }
        heading = SelectionSlot.text(headingLocation(), HEADING_SCALE);
        heading.text(renderedHeading());
        showPrivateEntity(heading);
        lastClick = Bukkit.getCurrentTick() + CLICK_COOLDOWN;
        if (task == null) task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1, 2);
    }

    /** Above and behind the middle of the row, as seen from where players arrive. */
    private Location headingLocation() {
        List<Location> pedestals = lobby.getPedestalLocations();
        Vector middle = new Vector();
        pedestals.forEach(pedestal -> middle.add(pedestal.toVector()));
        middle.multiply(1.0 / pedestals.size());
        Vector away = middle.clone().subtract(lobby.getOrigin().toVector()).setY(0);
        if (away.lengthSquared() > 1e-3) middle.add(away.normalize().multiply(HEADING_BEHIND));
        return middle.add(new Vector(0, HEADING_HEIGHT, 0)).toLocation(lobby.getOrigin().getWorld());
    }

    private Component renderedHeading() {
        return SelectionText.name(player, SelectionText.translated(player, headingText), SelectionText.GOLD);
    }

    private void tick() {
        if (playerIsDone || !player.isOnline()) return;
        ticks++;
        extendReach();
        Location origin = lobby.getOrigin();
        Location at = player.getLocation();
        if (at.getWorld() != origin.getWorld() || Math.hypot(at.getX() - origin.getX(), at.getZ() - origin.getZ()) > MAX_DISTANCE
                || at.getY() < origin.getY() - MAX_FALL) {
            player.setFallDistance(0);
            player.teleport(origin, PlayerTeleportEvent.TeleportCause.PLUGIN);
            return;
        }
        if (painted != CombatHud.painted(player) || !player.locale().equals(locale)) refreshTexts();

        SelectionSlot target = lookedAt();
        boolean changed = target != focused;
        if (changed) focus(target);
        if (pendingChoice != null && Bukkit.getCurrentTick() > pendingUntil) {
            pendingChoice = null;
            changed = true;
        }
        if (changed || ticks % 10 == 0) sendControls();
    }

    /** The resource pack often finishes loading while the player already stands here. */
    private void refreshTexts() {
        painted = CombatHud.painted(player);
        locale = player.locale();
        heading.text(renderedHeading());
        for (SelectionSlot slot : slots) {
            slot.update(slot == focused);
            if (slot.figure != null) slot.figure.sendEquipment(player);
        }
    }

    private SelectionSlot lookedAt() {
        Location eye = player.getEyeLocation();
        int index = Gaze.target(eye.toVector(), eye.getDirection(), slots.stream().map(slot -> slot.location.toVector()).toList());
        return index < 0 ? null : slots.get(index);
    }

    private void focus(SelectionSlot target) {
        if (focused != null) highlight(focused, false);
        focused = target;
        pendingChoice = null;
        if (target == null) return;
        highlight(target, true);
        player.playSound(player, Sound.UI_BUTTON_CLICK, 0.15f, 1.8f);
    }

    private void highlight(SelectionSlot slot, boolean on) {
        slot.update(on);
        if (slot.figure != null) slot.figure.setGlowing(player, on);
    }

    private void sendControls() {
        Component controls = pendingChoice != null ? pendingControls
                : focused != null ? focused.controls.get() : SelectionText.tr("aim", SelectionText.MUTED);
        player.sendActionBar(SelectionText.body(player, controls));
    }

    private void extendReach() {
        AttributeInstance reach = player.getAttribute(Attribute.ENTITY_INTERACTION_RANGE);
        if (reach != null && reach.getModifier(REACH) == null) {
            reach.addTransientModifier(new AttributeModifier(REACH, EXTRA_REACH, AttributeModifier.Operation.ADD_NUMBER));
        }
    }

    private void click(SelectionSlot slot) {
        if (playerIsDone || slot == null) return;
        // One click can arrive as several packets
        int now = Bukkit.getCurrentTick();
        if (now - lastClick < CLICK_COOLDOWN) return;
        lastClick = now;
        if (slot != focused) focus(slot);
        slot.action.accept(player.isSneaking());
    }

    protected void playClick() {
        player.playSound(player, Sound.UI_BUTTON_CLICK, 0.5f, 1);
    }

    protected void playDenied() {
        player.playSound(player, Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.7f);
    }

    /** Whether painted windows work. Bedrock players get a form instead, everybody else needs the resource pack. */
    protected boolean seesWindows() {
        return CombatHud.painted(player) || player.getUniqueId().getMostSignificantBits() == 0;
    }

    /** Asks for a second click on the same pedestal, for players without windows. */
    protected void confirmByClick(Object choice, Component controls, Runnable action) {
        if (choice.equals(pendingChoice)) {
            pendingChoice = null;
            action.run();
            return;
        }
        pendingChoice = choice;
        pendingControls = controls;
        pendingUntil = Bukkit.getCurrentTick() + CONFIRM_TICKS;
        sendControls();
    }

    protected RheaPrompt prompt() {
        if (prompt == null) prompt = new RheaPrompt(plugin, new Rhea(plugin), "rhea/discipline");
        return prompt;
    }

    private void clear() {
        for (SelectionSlot slot : slots) {
            if (slot.figure != null && player.isOnline()) slot.figure.remove(player);
            slot.remove();
        }
        slots.clear();
        focused = null;
        pendingChoice = null;
        if (heading != null) heading.remove();
        heading = null;
    }

    public void done() {
        playerIsDone = true;
        if (task != null) {
            task.cancel();
            player.sendActionBar(Component.empty());
        }
        clear();
        AttributeInstance reach = player.getAttribute(Attribute.ENTITY_INTERACTION_RANGE);
        if (reach != null) reach.removeModifier(REACH);
        HandlerList.unregisterAll(this);
    }

    // Handlers have to be public here. Bukkit does not find private ones of a superclass.
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        if (event.getPlayer() == player) done();
    }

    private void showPrivateEntity(Entity entity) {
        for (long delay : new long[]{2, 10}) {
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline() && entity.isValid()) player.showEntity(plugin, entity);
            }, delay);
        }
    }

    @EventHandler
    public void onSwing(PlayerAnimationEvent event) {
        if (event.getPlayer() == player) click(lookedAt());
    }

    @EventHandler
    public void onUseFigure(PlayerUseUnknownEntityEvent event) {
        if (event.getPlayer() != player || event.getHand() != EquipmentSlot.HAND) return;
        slots.stream().filter(slot -> slot.figure != null && slot.figure.getEntityId() == event.getEntityId()).findFirst().ifPresent(this::click);
    }

    @EventHandler
    public void onInteractWithEntity(PlayerInteractEntityEvent event) {
        if (event.getPlayer() != player) return;
        event.setCancelled(true);
        if (event.getHand() == EquipmentSlot.HAND) clickHitbox(event.getRightClicked());
    }

    private void clickHitbox(Entity entity) {
        slots.stream().filter(slot -> entity.equals(slot.hitbox)).findFirst().ifPresent(this::click);
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        if (event.getPlayer() == player) event.setCancelled(true);
    }

    @EventHandler
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getEntity() == player) event.setCancelled(true);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getWhoClicked() == player) event.setCancelled(true);
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getWhoClicked() == player) event.setCancelled(true);
    }

    @EventHandler
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        if (event.getPlayer() == player) event.setCancelled(true);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getPlayer() == player) event.setCancelled(true);
    }

    @EventHandler
    public void onDamage(EntityDamageEvent event) {
        boolean attacks = event instanceof EntityDamageByEntityEvent attack && attack.getDamager() == player;
        if (event.getEntity() == player || attacks) event.setCancelled(true);
        if (attacks) clickHitbox(event.getEntity());
    }

    @EventHandler
    public void onBreak(BlockBreakEvent event) {
        if (event.getPlayer() == player) event.setCancelled(true);
    }

    @EventHandler
    public void onPlace(BlockPlaceEvent event) {
        if (event.getPlayer() == player) event.setCancelled(true);
    }

    // Clicks in painted windows do not go through here, Rhea uses callbacks for them
    @EventHandler
    public void onPreCommand(PlayerCommandPreprocessEvent event) {
        if (event.getPlayer() != player) return;
        event.setCancelled(true);
        player.sendMessage(Component.translatable("hecate.combat.no_commands_in_selection"));
    }
}
