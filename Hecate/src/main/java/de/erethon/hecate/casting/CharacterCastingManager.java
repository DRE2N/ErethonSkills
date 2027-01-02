package de.erethon.hecate.casting;

import de.erethon.hecate.combat.DodgeState;
import de.erethon.hecate.combat.InputBuffer;
import de.erethon.hecate.combat.UltimateConfig;
import de.erethon.hecate.combat.UltimateWindup;
import de.erethon.hecate.Hecate;
import de.erethon.hecate.classes.HClass;
import de.erethon.hecate.classes.Traitline;
import de.erethon.hecate.data.HCharacter;
import de.erethon.hecate.events.CombatModeEnterEvent;
import de.erethon.hecate.events.CombatModeLeaveEvent;
import de.erethon.hecate.events.CombatModeReason;
import de.erethon.hecate.events.PlayerCastSkillEvent;
import de.erethon.hecate.ui.CombatActionBar;
import de.erethon.hecate.ui.CombatHud;
import de.erethon.hecate.ui.EffectCards;
import de.erethon.hecate.ui.SkillTooltip;
import de.erethon.hecate.ui.SpellTooltip;
import de.erethon.papyrus.telemetry.CastOutcome;
import de.erethon.papyrus.telemetry.Telemetry;
import de.erethon.spellbook.combat.WeaponPace;
import de.erethon.spellbook.utils.SpellbookCommonMessages;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellbookSpell;
import de.erethon.spellbook.api.SpellTrait;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.spells.EnergyUser;
import de.erethon.spellbook.spells.MovementSkill;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.SpellbookBaseSpell;
import de.erethon.spellbook.spells.warrior.swordstorm.Blocking;
import de.erethon.spellbook.traits.assassin.sharpshooter.SharpshooterBasicAttack;
import de.erethon.spellbook.utils.SpellbookFeedback;
import de.erethon.spellbook.utils.SpellListeners;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.TooltipDisplay;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.translation.GlobalTranslator;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.event.Listener;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Material;
import org.bukkit.Registry;
import org.bukkit.attribute.Attributable;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;

// This class manages the casting mode of a character. It exists per character and is responsible for setting up the player's UI, updating it, and handling the player's attributes.
public class CharacterCastingManager implements Listener {

    /** An ultimate without a target gave its windup away, but not the whole cooldown. */
    private static final long FAILED_ULTIMATE_MILLIS = 5000;

    private final Hecate plugin = Hecate.getInstance();
    private final HCharacter character;
    private final Player player;
    private final NamespacedKey PERSISTENT_CASTING_KEY = new NamespacedKey("spellbook", "cast_mode");
    private static final NamespacedKey SNEAK_SPEED_KEY = new NamespacedKey("hecate", "combat_sneak_speed");
    /** The attribute ends at 1, which is normal walking speed. */
    private static final AttributeModifier SNEAK_SPEED = new AttributeModifier(SNEAK_SPEED_KEY, 1, AttributeModifier.Operation.ADD_NUMBER);
    private boolean isInCastMode = false;
    private ItemStack castingItem;
    private ItemStack originalCastingItem; // Store the original weapon
    private ItemStack combatOffhand;
    private int previousSlot;
    private boolean scaledLevelMode = false;
    private static final int LEVEL_FOR_SCALED_PVP = 20;
    private int scaledLevel = LEVEL_FOR_SCALED_PVP;

    private BukkitRunnable updateTask;
    private int periodicUiTicks;
    /** Unfold stage of the painted console; it opens one stage per tick after entering combat mode. */
    private int hudFrame;
    private final CombatHud.Live hudLive = new CombatHud.Live();
    private final CombatActionBar actionBar;
    private final EffectCards effectCards;
    private BukkitRunnable closeHudTask;
    /** Innate and chosen traits this manager put on the player, so exactly those come off again. */
    private final List<TraitData> appliedTraits = new ArrayList<>();
    private boolean scaledPvP;
    private final SpellData[] slotSpells = new SpellData[8];
    private final SpellbookSpell[] cachedActiveSpells = new SpellbookSpell[8];
    /** Only tells what the skill on right-click needs, it is never cast. */
    private SpellbookSpell cachedRightClick;
    /** Slots whose icon asks for a second press. */
    private final boolean[] highlighted = new boolean[8];
    private final HashMap<Attribute, Double> cachedAttributes = new HashMap<>();
    private final DodgeState dodgeState;
    private final InputBuffer inputBuffer = new InputBuffer();
    private UltimateWindup ultimateWindup;
    private long ultimateReadyAtMillis;
    private boolean ultimateLocked;
    private boolean hudHidden;

    private final NamespacedKey castingMarker = new NamespacedKey(plugin, "casting_marker");
    private long castingItemNameSetTick = -1;

    // Global caches to prevent recreation on first entry
    private static final Component DARK_GRAY_OPEN_BRACKET = Component.text("[", NamedTextColor.DARK_GRAY);
    private static final int CAST_NAME_TICKS = 100;
    private static final TextColor CAST_COST_COLOR = TextColor.color(0xB9B2A3);
    private static final Component DARK_GRAY_CLOSE_BRACKET = Component.text("]", NamedTextColor.DARK_GRAY);
    private static final Component SPACE = Component.space();
    private static final Component EMPTY_COMPONENT = Component.empty();
    private static final Key AIR_MODEL_KEY = Key.key("minecraft:air");
    private static final TooltipDisplay HIDDEN_TOOLTIP = TooltipDisplay.tooltipDisplay().hideTooltip(true).build();

    private static final Map<String, Map<String, Component>> SPELL_NAME_CACHE = new HashMap<>();

    private static final ItemStack[] EMPTY_STACK_CACHE = new ItemStack[9];

    public CharacterCastingManager(HCharacter character) {
        this.character = character;
        this.dodgeState = character.getEnduranceState();
        this.player = character.getHPlayer().getPlayer();
        this.actionBar = new CombatActionBar(player);
        this.effectCards = new EffectCards(player);
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public void switchCastMode(CombatModeReason reason, boolean newMode, ItemStack castingItem) {
        if (isInCastMode == newMode) {
            return;
        }
        if (!Bukkit.isPrimaryThread()) {
            Hecate.log("Attempted to switch combat mode on non-primary thread.");
            return;
        }
        isInCastMode = newMode;
        if (isInCastMode) {
            // Store the original and create a copy for cast mode
            this.originalCastingItem = castingItem;
            this.castingItem = castingItem != null ? castingItem.clone() : null;
            ItemStack equippedOffhand = player.getInventory().getItemInOffHand();
            this.combatOffhand = equippedOffhand == null ? null : equippedOffhand.clone();
            int heldSlot = player.getInventory().getHeldItemSlot();
            boolean started = false;
            try {
                startCastMode();
                started = true;
            } finally {
                if (!started) undoStart(heldSlot);
            }
            CombatModeEnterEvent event = new CombatModeEnterEvent(player, character, reason);
            Bukkit.getPluginManager().callEvent(event);
        } else {
            stopCastMode();
            CombatModeLeaveEvent event = new CombatModeLeaveEvent(player, character, reason);
            Bukkit.getPluginManager().callEvent(event);
            // Clear references
            this.castingItem = null;
            this.originalCastingItem = null;
            this.combatOffhand = null;
        }
    }

    /** Fights on with another weapon, without restarting combat mode. */
    public void replaceWeapon(ItemStack weapon) {
        if (!isInCastMode) return;
        originalCastingItem = weapon;
        castingItem = weapon.clone();
        castingItemNameSetTick = -1;
        placeCastingItem();
    }

    /** The casting item is put into the hand again from time to time, which must not undo its wear. */
    public void setWeaponDamage(int damage) {
        if (castingItem != null) castingItem.setData(DataComponentTypes.DAMAGE, damage);
        if (originalCastingItem != null) originalCastingItem.setData(DataComponentTypes.DAMAGE, damage);
    }

    /** Casts the spell on a hotbar slot; the ultimate goes through its windup first. */
    public void castSlot(int slot) {
        SpellData spell = getSpellAtSlot(slot);
        if (spell == null) {
            return;
        }
        Traitline traitline = character.getTraitline();
        if (recast(spell)) {
            return;
        }
        boolean ultimate = traitline != null && slot == traitline.getUltimateSlot() && spell.equals(traitline.getUltimate());
        if (remember(spell, () -> Math.max(remainingCooldownMillis(spell), ultimate ? getUltimateCooldownMillis() : 0),
                () -> castSlot(slot))) {
            return;
        }
        if (ultimate) {
            castUltimate(spell, slot);
            return;
        }
        if (player.canCast(spell)) {
            inputBuffer.clear();
            spell.queue(player);
            updateCastingItemName(spell);
            Bukkit.getPluginManager().callEvent(new PlayerCastSkillEvent(player, spell, slot, false));
        } else {
            Telemetry.cast(player, spell, null, CastOutcome.COOLDOWN);
        }
    }

    /** Casts the discipline's right-click skill, which reports its own cooldown and energy. */
    public void castRightClick() {
        Traitline traitline = character.getTraitline();
        SpellData spell = traitline == null ? null : traitline.getSpecialAction(SpecialActionKey.RIGHT_CLICK);
        if (spell == null || recast(spell) || remember(spell, () -> remainingCooldownMillis(spell), this::castRightClick)) {
            return;
        }
        spell.queue(player);
    }

    /** Some running skills do something else when they are pressed again. */
    private boolean recast(SpellData spell) {
        for (SpellbookSpell active : new ArrayList<>(player.getActiveSpells())) {
            if (active.getData() == spell && active instanceof Recastable recastable && recastable.recast()) {
                Telemetry.cast(player, spell, active.getUuid(), CastOutcome.RECAST);
                inputBuffer.clear();
                return true;
            }
        }
        return false;
    }

    /** The furthest state of all running casts of the skill. */
    private Recastable.Recast recastState(SpellData spell) {
        Recastable.Recast state = Recastable.Recast.OVER;
        for (SpellbookSpell active : player.getActiveSpells()) {
            if (active.getData() == spell && active instanceof Recastable recastable && recastable.recastState().compareTo(state) > 0) {
                state = recastable.recastState();
            }
        }
        return state;
    }

    /** Lights up the icon while the skill waits for its second press. */
    private void showRecast(int slot, ItemStack stack, SpellData spell, boolean ready) {
        if (highlighted[slot] == ready) return;
        highlighted[slot] = ready;
        stack.setData(DataComponentTypes.ITEM_MODEL, iconOf(spell, ready));
    }

    private static Key iconOf(SpellData spell, boolean highlighted) {
        return Key.key("erethon", "spellbook_icon_" + spell.getId().toLowerCase(Locale.ROOT) + (highlighted ? "_recast" : ""));
    }

    /** Keeps a press that came just before the skill is ready, or during the windup of another one. */
    private boolean remember(SpellData spell, LongSupplier remaining, Runnable cast) {
        // A dash is a way out of everything.
        int windup = MovementSkill.is(spell) ? 0 : windupLeftMillis();
        return inputBuffer.offer(System.currentTimeMillis(), Math.max(plugin.getFlowConfig().inputBufferMillis(), windup),
                windup == 0 ? remaining : () -> Math.max(remaining.getAsLong(), windupLeftMillis()), cast);
    }

    /** The blow of the running skill comes first, and the pressed one right after it. Ultimates do not hold others up. */
    private int windupLeftMillis() {
        Traitline traitline = character.getTraitline();
        int ticks = 0;
        for (SpellbookSpell active : player.getActiveSpells()) {
            if (active instanceof SpellbookBaseSpell skill && (traitline == null || skill.getData() != traitline.getUltimate())) {
                ticks = Math.max(ticks, skill.windupLeft());
            }
        }
        return ticks * 50;
    }

    /** 0 exactly when {@link Player#canCast} allows the skill. */
    private long remainingCooldownMillis(SpellData spell) {
        long elapsed = System.currentTimeMillis() - player.getCooldown(spell);
        return Math.max(0, player.getCooldownMillis(spell) - elapsed + 1);
    }

    private void castUltimate(SpellData spell, int slot) {
        if (ultimateWindup != null) {
            return;
        }
        if (getUltimateCooldownMillis() > 0 || !player.canCast(spell)) {
            Telemetry.cast(player, spell, null, CastOutcome.COOLDOWN);
            player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.6f);
            return;
        }
        if (!hasEnergyFor(spell)) {
            Telemetry.cast(player, spell, null, CastOutcome.NO_ENERGY);
            return;
        }
        UltimateConfig config = plugin.getUltimateConfig();
        boolean[] fired = new boolean[1];
        Runnable fire = () -> {
            // The energy can be spent or drained during the windup
            if (ultimateLocked || !player.canCast(spell) || !hasEnergyFor(spell)) {
                return;
            }
            fired[0] = true;
            spell.queue(player);
            updateCastingItemName(spell);
            long firedAt = System.currentTimeMillis();
            ultimateReadyAtMillis = firedAt + config.getCooldownSeconds() * 1000L;
            // Skills are cast in the next tick. One that found no target never notes its use.
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                Long used = player.getUsedSpells().get(spell);
                if (used == null || used < firedAt) ultimateReadyAtMillis = firedAt + FAILED_ULTIMATE_MILLIS;
            }, 3);
            Bukkit.getPluginManager().callEvent(new PlayerCastSkillEvent(player, spell, slot, true));
        };
        if (config.getWindupTicks() <= 0) {
            fire.run();
            return;
        }
        hudLive.startCharge(player.getWorld().getGameTime(), config.getWindupTicks());
        ultimateWindup = UltimateWindup.start(plugin, player, spell, config, () -> isInCastMode && !ultimateLocked, fire, () -> {
            ultimateWindup = null;
            if (!fired[0]) {
                hudLive.breakCharge(player.getWorld().getGameTime());
                Telemetry.cast(player, spell, null, CastOutcome.CANCELLED);
            }
        });
    }

    private boolean hasEnergyFor(SpellData spell) {
        int cost = Math.max(spell.getInt("energyCost", spell.getInt("rageCost", 0)), spell.getInt("energyRequired", 0));
        if (player.getEnergy() >= cost || Spellbook.getInstance().isDebug()) {
            return true;
        }
        SpellbookFeedback.send(player, SpellbookCommonMessages.NO_ENERGY);
        return false;
    }

    /** Remaining shared ultimate cooldown; 0 when ready. */
    public long getUltimateCooldownMillis() {
        return Math.max(0, ultimateReadyAtMillis - System.currentTimeMillis());
    }

    public SpellData getSpellAtSlot(int slot) {
        if (slot < 0 || slot >= slotSpells.length) {
            return null;
        }
        return slotSpells[slot];
    }

    /** Takes the ultimate off the combat bar, or gives it back. For places that forbid it for a while. */
    public void setUltimateLocked(boolean locked) {
        if (ultimateLocked == locked) return;
        ultimateLocked = locked;
        refreshUnlockedSkills(character.getLevel());
    }

    /** Keeps the console out of the action bar. It unfolds again when it comes back. */
    public void setHudHidden(boolean hidden) {
        if (hudHidden == hidden) return;
        hudHidden = hidden;
        actionBar.setShared(hidden);
        hudFrame = 0;
        hudLive.forget();
    }

    private boolean isAvailable(SpellData spell, Traitline traitline, int characterLevel) {
        return characterLevel >= traitline.getSpellUnlockLevel(spell) && !(ultimateLocked && spell.equals(traitline.getUltimate()));
    }

    /** Update the active bar after a character level changes, without rebuilding the hotbar. */
    public void refreshUnlockedSkills(int characterLevel) {
        if (!isInCastMode || !Bukkit.isPrimaryThread()) return;
        // A scripted fight can lend skills the character has not earned yet
        characterLevel = getUnlockLevel(characterLevel);
        Traitline traitline = character.getTraitline();
        if (traitline == null) return;
        List<SpellData> defaults = traitline.getHotbarLayout();
        for (int i = 0; i < slotSpells.length; i++) {
            SpellData equipped = slotSpells[i];
            if (equipped != null && !isAvailable(equipped, traitline, characterLevel)) {
                slotSpells[i] = null;
                cachedActiveSpells[i] = null;
                player.getInventory().setItem(i, emptyStack());
                equipped = null;
            }
            if (equipped != null || i >= defaults.size()) continue;
            SpellData available = defaults.get(i);
            if (available == null || !isAvailable(available, traitline, characterLevel)) continue;
            highlighted[i] = false;
            ItemStack item = getItemStackFromSpellData(i, available);
            item.editPersistentDataContainer(pdc -> pdc.set(castingMarker, PersistentDataType.BYTE, (byte) 1));
            player.getInventory().setItem(i, item);
            slotSpells[i] = available;
            cachedActiveSpells[i] = available.getActiveSpell(player);
        }
        updateSkillUI();
    }

    /** Rebuild the active combat bar after an admin changes class or discipline. */
    public void refreshDiscipline() {
        if (!isInCastMode || !Bukkit.isPrimaryThread()) return;
        int savedPreviousSlot = previousSlot;
        endActiveSpells();
        stopUpdating();
        castingItem = originalCastingItem == null ? null : originalCastingItem.clone();
        for (int i = 0; i < slotSpells.length; i++) {
            slotSpells[i] = null;
            cachedActiveSpells[i] = null;
        }
        cachedAttributes.clear();
        try {
            startCastMode();
        } finally {
            previousSlot = savedPreviousSlot;
        }
    }

    public void updateCastingItemName(SpellData data) {
        if (castingItem == null) return; // not in combat mode
        if (data == null) {
            castingItemNameSetTick = -1;
            hudLive.showCast(player, null, 0);
            castingItem.setData(DataComponentTypes.CUSTOM_NAME, EMPTY_COMPONENT);
            player.getInventory().setItem(8, castingItem);
            return;
        }
        Traitline traitline = character.getTraitline();
        TextColor energyColor = traitline != null ? traitline.getEnergyColor() : null;
        Component spellName = getCachedSpellName(data.getId(), energyColor);
        if (CombatHud.painted(player)) {
            Component name = GlobalTranslator.render(spellName, player.locale());
            if (PlainTextComponentSerializer.plainText().serialize(name).equals("hecate.spellbook.spell.name." + data.getId())) {
                name = Component.text(data.getId(), energyColor != null ? energyColor : NamedTextColor.WHITE);
            }
            int energyCost = data.getInt("energyCost", 0);
            if (energyCost > 0) {
                name = name.append(Component.text("  -" + energyCost, CAST_COST_COLOR));
            }
            hudLive.showCast(player, name, (long) player.getTicksLived() + CAST_NAME_TICKS);
            return;
        }
        Component energyCostText = EMPTY_COMPONENT;
        if (data.get("energyCost") != null) {
            int energyCost = data.getInt("energyCost", 0);
            energyCostText = DARK_GRAY_OPEN_BRACKET
                    .append(Component.text("-" + energyCost, energyColor != null ? energyColor : NamedTextColor.WHITE))
                    .append(DARK_GRAY_CLOSE_BRACKET);
        }
        Component name = spellName.append(SPACE).append(energyCostText);
        castingItem.setData(DataComponentTypes.CUSTOM_NAME, name);

        castingItemNameSetTick = player.getTicksLived();
        player.getInventory().setItem(8, castingItem);
    }

    private void updateCastingItemLore(SpellData rightClickSpell) {
        List<Component> lore = new ArrayList<>();

        // Attack modifier description
        Traitline traitline = character.getTraitline();
        boolean painted = CombatHud.painted(player);
        if (traitline != null && !traitline.getAttackModifierDescription().isEmpty()) {
            lore.add(SkillTooltip.attackHeading(player.locale(), painted));
            lore.addAll(SkillTooltip.wrapTexts(traitline.getAttackModifierDescription(), player.locale(), painted));
        }

        // RMB spell description
        if (rightClickSpell != null) {
            if (!lore.isEmpty()) lore.add(SPACE);
            lore.add(SkillTooltip.rightClickHeading(player.locale(), painted));
            SpellbookSpell activeSpell = rightClickSpell.getActiveSpell(player);
            TextColor energyColor = traitline != null ? traitline.getEnergyColor() : null;
            Component name = getCachedSpellName(rightClickSpell.getId(), energyColor);
            lore.add(name);
            lore.addAll(describe(activeSpell, true));
        }

        SpellTooltip.lore(player, castingItem, lore, false);
        player.getInventory().setItem(8, castingItem);
    }

    private void clearCooldowns() {
        player.getUsedSpells().clear();
        ultimateReadyAtMillis = 0;
    }

    private void startCastMode() {
        int level = character.getLevel();
        character.ensureUnlockedTraitline(level);
        character.getTraitline().refreshSpellbookReferences();
        BukkitRunnable task = new BukkitRunnable() {
            @Override
            public void run() {
                if (Spellbook.hasNoCooldowns(player)) clearCooldowns();
                dodgeState.tick(plugin.getDodgeConfig());
                inputBuffer.tick(System.currentTimeMillis());
                updateHud();
                effectCards.tick();
                periodicUiTicks++;
                if (periodicUiTicks >= 20) {
                    periodicUiTicks = 0;
                    updateUI();
                }
            }
        };
        periodicUiTicks = 19; // Run the periodic UI update on the first tick as well.
        hudFrame = 0;
        if (closeHudTask != null) {
            closeHudTask.cancel();
            closeHudTask = null;
        }
        hudLive.forget();
        actionBar.connect();
        dodgeState.clearInput();
        inputBuffer.clear();
        task.runTaskTimer(plugin, 0, 1);
        updateTask = task;
        int movementSpeedLevel = level;
        if (scaledLevelMode) {
            level = scaledLevel;
        }
        plugin.getLogger().fine("Entering combat mode for " + character.getCharacterID()
                + ": archetype=" + character.getClassId()
                + ", discipline=" + character.getTraitline().getId()
                + ", level=" + level
                + ", configuredDefaultSpells=" + character.getTraitline().getStringList("defaultSpellSlots").size()
                + ", defaultSpells=" + character.getTraitline().defaultSpellSlots.size()
                + ", configuredInnateTraits=" + character.getTraitline().getStringList("innateTraits").size()
                + ", innateTraits=" + character.getTraitline().getInnateTraits().size()
                + ", hasBonuses=" + character.getTraitline().hasBonuses());
        setAttributesForLevel(level, movementSpeedLevel);
        setFullSneakSpeed(true);
        applyTraits(getUnlockLevel(character.getLevel()));
        populateSlots();
        updateSkillUI();
        player.getPersistentDataContainer().set(PERSISTENT_CASTING_KEY, PersistentDataType.BOOLEAN, true);
    }

    private void stopCastMode() {
        hudLive.showCast(player, null, 0);
        hudLive.clearCharge();
        castingItemNameSetTick = -1;
        endActiveSpells();
        stopUpdating();
        actionBar.disconnect();
        effectCards.hide();
        setFullSneakSpeed(false);
        removeTraits();
        player.getInventory().setHeldItemSlot(previousSlot);
        player.getPersistentDataContainer().remove(PERSISTENT_CASTING_KEY);
        closeHud();
    }

    /** A skill or trait failed while combat mode started. Whoever called this puts the real items back into the hands. */
    private void undoStart(int heldSlot) {
        isInCastMode = false;
        stopUpdating(); // It would go on to write cooldowns onto the item in the last slot
        actionBar.disconnect();
        setFullSneakSpeed(false);
        player.getInventory().setHeldItemSlot(heldSlot);
        Arrays.fill(slotSpells, null);
        Arrays.fill(cachedActiveSpells, null);
        castingItem = null;
        originalCastingItem = null;
        combatOffhand = null;
        endActiveSpells();
        for (TraitData trait : appliedTraits) {
            try {
                if (player.hasTrait(trait)) player.removeTrait(trait);
            } catch (RuntimeException e) { // The one that failed may not be able to end either
                Hecate.log("Could not end trait " + trait.getId() + " of " + character.getCharacterID() + ": " + e);
                for (SpellTrait active : new ArrayList<>(player.getActiveTraits())) {
                    if (active.getData() != trait) continue;
                    if (active instanceof Listener listener) SpellListeners.unregister(listener);
                    player.getActiveTraits().remove(active);
                }
            }
        }
        appliedTraits.clear();
    }

    private void stopUpdating() {
        if (updateTask != null) updateTask.cancel();
        updateTask = null;
    }

    /** A respawn drops transient modifiers, but not combat mode. */
    public void onRespawn() {
        if (isInCastMode) setFullSneakSpeed(true);
    }

    /** Sneaking does not slow anyone down in combat mode. */
    private void setFullSneakSpeed(boolean full) {
        AttributeInstance speed = player.getAttribute(Attribute.SNEAKING_SPEED);
        if (speed == null) return;
        speed.removeModifier(SNEAK_SPEED_KEY);
        if (full) speed.addTransientModifier(SNEAK_SPEED);
    }

    /** Folds the painted console back up, from the stage it reached, and then clears the action bar. */
    private void closeHud() {
        if (hudHidden || !CombatHud.painted(player) || !player.isOnline()) {
            return;
        }
        if (!plugin.isEnabled()) { // Nothing can be scheduled during shutdown
            player.sendActionBar(Component.empty());
            return;
        }
        closeHudTask = new BukkitRunnable() {
            private int frame = Math.min(hudFrame, CombatHud.FRAME_FULL) - 1;

            @Override
            public void run() {
                if (!player.isOnline()) {
                    cancel();
                    return;
                }
                if (frame < 0) {
                    player.sendActionBar(Component.empty());
                    cancel();
                    closeHudTask = null;
                    return;
                }
                player.sendActionBar(CombatHud.plate(frame--, hudLive));
            }
        };
        closeHudTask.runTaskTimer(plugin, 0, 1);
    }

    private void applyTraits(int level) {
        removeTraits();
        List<TraitData> wanted = new ArrayList<>(character.getTraitline().getInnateTraits());
        wanted.addAll(plugin.getTraitManager().active(player.getUniqueId(), character, level));
        for (TraitData trait : wanted) {
            if (player.hasTrait(trait)) continue;
            appliedTraits.add(trait); // First, as it stays on the player when it fails
            player.addTrait(trait);
        }
    }

    private void removeTraits() {
        for (TraitData trait : appliedTraits) {
            if (player.hasTrait(trait)) player.removeTrait(trait);
        }
        appliedTraits.clear();
    }

    /** Whether the player currently fights others on equal terms, with every trait open. */
    public boolean isScaledPvP() {
        return scaledPvP;
    }

    /** The level the character fights at, which differs from their own while they are scaled. */
    public int getFightingLevel(int characterLevel) {
        return scaledLevelMode ? scaledLevel : characterLevel;
    }

    /** The level that opens skills and traits. Scaling can lend some, but never takes away what is already unlocked. */
    public int getUnlockLevel(int characterLevel) {
        return Math.max(characterLevel, getFightingLevel(characterLevel));
    }

    private void updateUI() {
        // Only do the expensive skill UI update if any attributes have changed.
        boolean changed = false;
        for (Attribute attribute : Registry.ATTRIBUTE) {
            AttributeInstance instance = player.getAttribute(attribute);
            if (instance == null) {
                continue;
            }
            Double value = instance.getValue();
            boolean differs = !value.equals(cachedAttributes.put(attribute, value));
            // Changes with every sprint, and no skill shows a number that depends on it.
            changed |= differs && attribute != Attribute.MOVEMENT_SPEED;
        }
        if (changed) {
            updateSkillUI();
        }
        // The unpacked HUD uses the held item name. Reset it only once per cast.
        if (castingItemNameSetTick >= 0 && player.getTicksLived() - castingItemNameSetTick >= CAST_NAME_TICKS) {
            updateCastingItemName(null);
        }
        // Always update cooldowns. The painted console sweeps its sockets instead of the vanilla overlay.
        boolean painted = CombatHud.painted(player);
        for (int i = 0; i < slotSpells.length; i++) {
            SpellbookSpell activeSpell = cachedActiveSpells[i];
            if (activeSpell == null || slotSpells[i] == null) {
                continue;
            }
            ItemStack stack = player.getInventory().getItem(i);
            if (stack == null || !stack.getPersistentDataContainer().has(castingMarker)) {
                continue; // Skip if the item is not a casting item
            }
            SpellData spellData = activeSpell.getData();
            int cooldown = cooldownSeconds(spellData);
            Recastable.Recast recast = recastState(spellData);
            showRecast(i, stack, spellData, recast == Recastable.Recast.READY);
            if (recast != Recastable.Recast.OVER) {
                clearCooldown(stack);
                continue;
            }

            if (i == character.getTraitline().getUltimateSlot()) {
                long ownRemainingMillis = player.getUsedSpells().containsKey(spellData)
                        ? (cooldown - getCooldownFromTimeStamp(player.getUsedSpells().get(spellData))) * 1000L : 0;
                long sharedRemainingMillis = getUltimateCooldownMillis();
                if (sharedRemainingMillis > ownRemainingMillis) {
                    stack.setAmount((int) Math.clamp((sharedRemainingMillis + 999) / 1000, 1, 99));
                    if (!painted && !player.hasCooldown(stack.getType())) {
                        player.setCooldown(stack, (int) (sharedRemainingMillis / 50));
                    }
                    continue;
                }
            }
            if (player.getUsedSpells().containsKey(spellData)) {
                int current = getCooldownFromTimeStamp(player.getUsedSpells().get(spellData));
                int remaining = cooldown - current;
                stack.setAmount(Math.max(1, remaining));

                if (painted) {
                    if (player.hasCooldown(stack.getType())) player.setCooldown(stack, 0);
                } else if (!player.hasCooldown(stack.getType())) {
                    player.setCooldown(stack, getRemainingCooldownTicks(current, cooldown));
                }
            } else {
                clearCooldown(stack);
            }
        }

        // Update cooldown for casting item (RIGHT_CLICK spell)
        SpellData rightClickSpell = character.getTraitline().getSpecialAction(SpecialActionKey.RIGHT_CLICK);
        if (rightClickSpell != null && castingItem != null) {
            ItemStack stack = player.getInventory().getItem(8);
            if (stack == null) {
                return; // Casting item is not in the inventory
            }
            if (recastState(rightClickSpell) != Recastable.Recast.OVER) {
                clearCooldown(stack);
                return;
            }
            int cooldown = cooldownSeconds(rightClickSpell);
            if (player.getUsedSpells().containsKey(rightClickSpell)) {
                int current = getCooldownFromTimeStamp(player.getUsedSpells().get(rightClickSpell));
                int remaining = cooldown - current;
                stack.setAmount(Math.max(1, remaining));

                if (painted) {
                    if (player.hasCooldown(stack.getType())) player.setCooldown(stack, 0);
                } else if (!player.hasCooldown(stack.getType())) {
                    player.setCooldown(stack, getRemainingCooldownTicks(current, cooldown));
                }
            } else {
                clearCooldown(stack);
            }
        }

    }

    private void clearCooldown(ItemStack stack) {
        if (stack.getAmount() != 1) stack.setAmount(1);
        if (player.hasCooldown(stack.getType())) player.setCooldown(stack, 0);
    }

    private void endActiveSpells() {
        SpellbookBaseSpell.endAll(player);
    }

    public boolean isInCastMode() {
        return isInCastMode;
    }

    public DodgeState getDodgeState() {
        return dodgeState;
    }

    private void updateHud() {
        if (hudHidden) return;
        Traitline traitline = character.getTraitline();
        if (traitline == null) {
            actionBar.send(Component.text("Internal error: No traitline found.", NamedTextColor.RED));
            return;
        }
        Component notice = SpellbookFeedback.notice(player);
        if (notice != null && !CombatHud.painted(player)) {
            if (hudLive.shouldSend(notice, Bukkit.getCurrentTick())) {
                actionBar.send(notice); // The plain bars have no room for it
            }
        } else if (!SpellbookFeedback.isVisible(player)) {
            int slots = 0;
            for (int i = 0; i < 8; i++) {
                if (slotSpells[i] != null) slots |= 1 << i;
            }
            int planned = 0;
            List<SpellData> layout = traitline.getHotbarLayout();
            for (int i = 0; i < Math.min(8, layout.size()); i++) {
                if (layout.get(i) != null) planned |= 1 << i;
            }
            int ultimateSlot = traitline.getUltimateSlot();
            if (ultimateLocked && ultimateSlot >= 0) {
                planned &= ~(1 << ultimateSlot);
                ultimateSlot = -1;
            }
            if (CombatHud.painted(player)) {
                reportCooldowns(traitline);
            }
            Component line = CombatHud.render(player, traitline, dodgeState, plugin.getDodgeConfig(),
                    hudFrame, slots, slots | planned, ultimateSlot, notice, hudLive);
            // The painted bars animate on the client, so the line only goes out when it changes.
            if (hudLive.shouldSend(line, Bukkit.getCurrentTick())) {
                actionBar.send(line);
            }
        } else {
            hudLive.forget();
        }
        if (hudFrame < CombatHud.FRAME_FULL) {
            hudFrame++;
        }
    }

    /** Hands the remaining cooldown of every socket and the casting item to the painted console. */
    private void reportCooldowns(Traitline traitline) {
        long now = player.getWorld().getGameTime();
        long millis = System.currentTimeMillis();
        int ultimateSlot = traitline.getUltimateSlot();
        for (int i = 0; i < slotSpells.length; i++) {
            SpellData spell = cachedActiveSpells[i] != null ? cachedActiveSpells[i].getData() : slotSpells[i];
            long remaining = spell == null ? 0 : remainingMillis(spell, millis);
            long total = spell == null ? 0 : player.getCooldownMillis(spell);
            if (i == ultimateSlot) {
                long shared = getUltimateCooldownMillis();
                if (shared > remaining) {
                    remaining = shared;
                    total = plugin.getUltimateConfig().getCooldownSeconds() * 1000L;
                }
            }
            if (spell != null && recastState(spell) != Recastable.Recast.OVER) remaining = 0;
            hudLive.cooldown(i, now, remaining / 50, total / 50);
            hudLive.lacksEnergy(i, lacksEnergy(spell, cachedActiveSpells[i]));
        }
        SpellData rightClick = traitline.getSpecialAction(SpecialActionKey.RIGHT_CLICK);
        long remaining = rightClick == null || recastState(rightClick) != Recastable.Recast.OVER ? 0 : remainingMillis(rightClick, millis);
        hudLive.cooldown(8, now, remaining / 50, rightClick == null ? 0 : player.getCooldownMillis(rightClick) / 50);
        if (rightClick == null) cachedRightClick = null;
        else if (cachedRightClick == null || cachedRightClick.getData() != rightClick) cachedRightClick = rightClick.getActiveSpell(player);
        hudLive.lacksEnergy(8, lacksEnergy(rightClick, cachedRightClick));
    }

    /** Pressing a running skill again costs nothing that it would have to wait for. */
    private boolean lacksEnergy(SpellData spell, SpellbookSpell instance) {
        return instance instanceof EnergyUser user && player.getEnergy() < user.energyNeeded()
                && recastState(spell) == Recastable.Recast.OVER;
    }

    private long remainingMillis(SpellData spell, long now) {
        Long used = player.getUsedSpells().get(spell);
        if (used == null || used <= 0 || spell.getCooldown() <= 0) return 0;
        return Math.max(0, player.getCooldownMillis(spell) - (now - used));
    }

    private void updateSkillUI() {
        for (int i = 0; i < slotSpells.length; i++) {
            if (cachedActiveSpells[i] == null || slotSpells[i] == null) {
                continue;
            }
            if (slotSpells[i] != cachedActiveSpells[i].getData()) {
                // The active spell has changed, update the cache. Might happen with spells that can be re-triggered.
                cachedActiveSpells[i] = slotSpells[i].getActiveSpell(player);
                continue;
            }
            // Update lore
            SpellbookSpell activeSpell = cachedActiveSpells[i];
            ItemStack stack = player.getInventory().getItem(i);
            if (stack == null) {
                continue;
            }
            updateLoreFromActiveSpell(stack, activeSpell);
        }
    }

    private void populateSlots() {
        // Fully clear the hotbar. It's saved with the player's character data, so we don't need to worry about removing items that were there before.
        for (int i = 0; i < 9; i++) {
            player.getInventory().setItem(i, null);
        }
        // Vanguard has no skill on right-click, so that it raises this shield.
        if ("WarriorVanguard".equals(character.getTraitline().getId())) {
            player.getInventory().setItemInOffHand(combatOffhand != null
                    && combatOffhand.getType() == Material.SHIELD
                    ? combatOffhand.clone() : new ItemStack(Material.SHIELD));
        } else {
            player.getInventory().setItemInOffHand(null);
        }

        // Add the weapon to its place
        previousSlot = player.getInventory().getHeldItemSlot();
        player.getInventory().setHeldItemSlot(8);
        placeCastingItem();
        List<SpellData> traitlineSpells = character.getTraitline().getHotbarLayout();
        int characterLevel = getUnlockLevel(character.getLevel());
        // Populate the player's slots
        for (int i = 0; i < 8; i++) {
            if (i >= traitlineSpells.size()) {
                // If there are not enough spells, fill the rest with empty items.
                player.getInventory().setItem(i, emptyStack());
                slotSpells[i] = null;
                cachedActiveSpells[i] = null;
                continue;
            }
            SpellData spellData = traitlineSpells.get(i);
            if (spellData != null && !isAvailable(spellData, character.getTraitline(), characterLevel)) {
                player.getInventory().setItem(i, emptyStack());
                slotSpells[i] = null;
                cachedActiveSpells[i] = null;
                continue;
            }
            if (spellData == null) {
                // Add an empty, invisible item so pickups don't go into the hotbar.
                player.getInventory().setItem(i, emptyStack());
                continue;
            }
            ItemStack item = getItemStackFromSpellData(i, spellData);
            item.editPersistentDataContainer(pdc -> pdc.set(castingMarker, PersistentDataType.BYTE, (byte) 1)); // To be 100% sure that we only modify our own items
            player.getInventory().setItem(i, item);
            highlighted[i] = false;
            slotSpells[i] = spellData;
            cachedActiveSpells[i] = spellData.getActiveSpell(player);
        }
    }

    private void placeCastingItem() {
        if (castingItem != null) {
            switch (character.getTraitline().getId()) {
                case "WarriorSwordstorm" -> castingItem.setData(DataComponentTypes.BLOCKS_ATTACKS, Blocking.nativeSwordBlock()); // Lives from quick hits
                case "WarlockSharpshooter" -> SharpshooterBasicAttack.makeAimable(castingItem);
                default -> WeaponPace.slowSwings(castingItem);
            }
        }
        player.getInventory().setItem(8, castingItem);
        if (castingItem != null) {
            updateCastingItemLore(character.getTraitline().getSpecialAction(SpecialActionKey.RIGHT_CLICK));
        }
    }

    private ItemStack emptyStack() {
        int emptySlot = 8; // Use slot 8 for the cache since it's for empty items
        if (EMPTY_STACK_CACHE[emptySlot] != null) {
            return EMPTY_STACK_CACHE[emptySlot].clone();
        }

        ItemStack emptyItem = new ItemStack(CastingStatics.SLOT_DYES[8]);
        emptyItem.setData(DataComponentTypes.ITEM_MODEL, AIR_MODEL_KEY);
        emptyItem.setData(DataComponentTypes.TOOLTIP_DISPLAY, HIDDEN_TOOLTIP);
        EMPTY_STACK_CACHE[emptySlot] = emptyItem.clone();
        return emptyItem;
    }

    private ItemStack getItemStackFromSpellData(int slot, SpellData spellData) {
        ItemStack item = new ItemStack(CastingStatics.SLOT_DYES[slot]);
        Traitline traitline = character.getTraitline();
        TextColor energyColor = traitline != null ? traitline.getEnergyColor() : null;
        Component name = getCachedSpellName(spellData.getId(), energyColor);
        SpellTooltip.name(player, item, name, isUltimate(spellData));
        item.setData(DataComponentTypes.ITEM_MODEL, iconOf(spellData, false));
        SpellTooltip.lore(player, item, describe(spellData.getActiveSpell(player)), isUltimate(spellData));
        return item;
    }

    private void updateLoreFromActiveSpell(ItemStack stack, SpellbookSpell spell) {
        if (stack == null || spell == null || !stack.getPersistentDataContainer().has(castingMarker)) {
            return;
        }
        SpellTooltip.lore(player, stack, describe(spell), isUltimate(spell.getData()));
    }

    private boolean isUltimate(SpellData spell) {
        return character.getTraitline() != null && spell.equals(character.getTraitline().getUltimate());
    }

    private List<Component> describe(SpellbookSpell spell) {
        return describe(spell, false);
    }

    private List<Component> describe(SpellbookSpell spell, boolean weapon) {
        return SkillTooltip.lines(player, spell, character.getTraitline(), new SkillTooltip.Look(
                character.getHPlayer().showsSkillDetails(), scaledPvP, CombatHud.painted(player), SkillTooltip.Hint.KEY, weapon));
    }

    /** Shows or hides the details of all skills. */
    public void toggleSkillDetails() {
        character.getHPlayer().setShowsSkillDetails(!character.getHPlayer().showsSkillDetails());
        updateSkillUI();
        if (character.getTraitline() != null) {
            updateCastingItemLore(character.getTraitline().getSpecialAction(SpecialActionKey.RIGHT_CLICK));
        }
    }

    private int getRemainingCooldownTicks(int current, int cooldown) {
        if (current <= 0 || cooldown <= 0) {
            return 0;
        }
        int remainingSeconds = cooldown - current;
        if (remainingSeconds <= 0) {
            return 0;
        }
        return remainingSeconds * 20;
    }

    /** Rounded up, so a skill never looks ready too early. */
    private int cooldownSeconds(SpellData spell) {
        return (int) ((player.getCooldownMillis(spell) + 999) / 1000);
    }

    private int getCooldownFromTimeStamp(long timestamp) {
        if (timestamp <= 0) {
            return 0;
        }
        long currentTime = System.currentTimeMillis();
        return (int) ((currentTime - timestamp) / 1000);
    }

    @SuppressWarnings("removal")
    public void setAttributesForLevel(int characterLevel) {
        setAttributesForLevel(characterLevel, characterLevel);
    }

    @SuppressWarnings("removal")
    private void setAttributesForLevel(int characterLevel, int movementSpeedLevel) {
        HCharacter hCharacter = character;
        Traitline traitline = hCharacter.getTraitline();
        if (traitline == null) {
            return;
        }

        HClass characterClass = hCharacter.getHClass();
        Map<Attribute, HClass.AttributeCurve> attributeCurves = characterClass == null ? Map.of() : characterClass.getAttributeCurves();

        if (!traitline.hasBonuses() && attributeCurves.isEmpty()) {
            applyMovementSpeed(movementSpeedLevel, null, null);
            return;
        }

        double previousMaxHealth = player.getMaxHealth();
        double healthPercentage = previousMaxHealth > 0 ? player.getHealth() / previousMaxHealth : 1.0;

        // First, reset all attributes to their default values to prevent stacking
        Attributable defaultAttributeInstance = player.getType().getDefaultAttributes();
        for (Attribute attribute : Registry.ATTRIBUTE) {
            if (!Attribute.MOVEMENT_SPEED.equals(attribute) && player.getAttribute(attribute) != null) {
                double defaultBase = getPlayerDefaultBaseValue(defaultAttributeInstance, attribute);
                player.getAttribute(attribute).setBaseValue(defaultBase);
            }
        }

        Map<Attribute, Double> bonuses = traitline.getBonuses(characterLevel);

        // A configured curve replaces the default base plus the discipline's level bonuses.
        attributeCurves.keySet().forEach(attribute -> bonuses.putIfAbsent(attribute, 0.0));
        if (traitline.getHealthMultiplier() != 1) bonuses.putIfAbsent(Attribute.MAX_HEALTH, 0.0);
        applyMovementSpeed(movementSpeedLevel, traitline.getBonuses(movementSpeedLevel).get(Attribute.MOVEMENT_SPEED),
                attributeCurves.get(Attribute.MOVEMENT_SPEED));
        bonuses.remove(Attribute.MOVEMENT_SPEED);
        for (Map.Entry<Attribute, Double> entry : bonuses.entrySet()) {
            Attribute attribute = entry.getKey();
            if (player.getAttribute(attribute) != null) {
                HClass.AttributeCurve curve = attributeCurves.get(attribute);
                double finalBaseValue = curve == null
                        ? getPlayerDefaultBaseValue(defaultAttributeInstance, attribute) + entry.getValue()
                        : curve.valueAt(characterLevel);
                if (attribute == Attribute.MAX_HEALTH) finalBaseValue *= traitline.getHealthMultiplier();
                player.getAttribute(attribute).setBaseValue(finalBaseValue);
                if (attribute == Attribute.STAT_ENERGY) {
                    int maxEnergy = Math.max(0, (int) Math.round(finalBaseValue));
                    player.setMaxEnergy(maxEnergy);
                    player.setEnergy(Math.clamp(player.getEnergy(), 0, maxEnergy));
                }
            }
        }
        // Health first: the scale is sent right away, and a lower share of the new maximum looks like a hit to the client
        player.setHealth(Math.min(player.getMaxHealth(), Math.max(0.0, player.getMaxHealth() * healthPercentage)));
        player.setHealthScaled(true);
        player.setHealthScale(20.0);
    }

    private void applyMovementSpeed(int level, Double bonus, HClass.AttributeCurve curve) {
        var movement = player.getAttribute(Attribute.MOVEMENT_SPEED);
        if (movement != null) {
            // Bukkit exposes double the player's walking-speed base. Leave sprint and effect modifiers intact.
            double speedBonus = bonus == null ? 0.0 : bonus;
            movement.setBaseValue(curve == null ? player.getWalkSpeed() / 2.0 + speedBonus : curve.valueAt(level));
        }
    }

    private double getPlayerDefaultBaseValue(Attributable defaultAttributes, Attribute attribute) {
        if (defaultAttributes.getAttribute(attribute) != null) {
            return defaultAttributes.getAttribute(attribute).getBaseValue();
        }
        return player.getAttribute(attribute).getDefaultValue();
    }

    public void setScaledPvPMode(boolean scaledPvPMode) {
        setScaledPvPMode(scaledPvPMode, LEVEL_FOR_SCALED_PVP);
    }

    public void setScaledPvPMode(boolean scaledPvPMode, int scaledPvPLevel) {
        setScaledLevelMode(scaledPvPMode, scaledPvPLevel, scaledPvPMode);
    }

    public void setScaledLevelMode(boolean scaledLevelMode, int scaledLevel) {
        setScaledLevelMode(scaledLevelMode, scaledLevel, false);
    }

    private void setScaledLevelMode(boolean scaledLevelMode, int scaledLevel, boolean scaledPvP) {
        int newLevel = Math.max(1, scaledLevel);
        boolean changed = this.scaledLevelMode != scaledLevelMode || this.scaledPvP != scaledPvP
                || scaledLevelMode && this.scaledLevel != newLevel;
        this.scaledLevelMode = scaledLevelMode;
        this.scaledLevel = newLevel;
        this.scaledPvP = scaledPvP;
        if (isInCastMode) {
            keepHealthShare(player, () -> {
                // Crossing a border must not restart the traits when nothing about them can differ.
                if (changed) {
                    applyTraits(getUnlockLevel(character.getLevel()));
                }
                setAttributesForLevel(scaledLevelMode ? this.scaledLevel : character.getLevel(), character.getLevel());
            });
            refreshUnlockedSkills(character.getLevel());
            updateUI();
        }
    }

    /** Does something that changes how much health a player can have, and leaves them with the same share of it. */
    public static void keepHealthShare(Player player, Runnable change) {
        double before = player.getAttribute(Attribute.MAX_HEALTH).getValue();
        double share = before > 0 ? player.getHealth() / before : 1;
        change.run();
        if (player.isDead()) return;
        double max = player.getAttribute(Attribute.MAX_HEALTH).getValue();
        player.setHealth(Math.clamp(max * share, 0, max));
    }

    private static Component getCachedSpellName(String spellId, TextColor energyColor) {
        if (energyColor == null) {
            energyColor = NamedTextColor.WHITE;
        }

        String colorKey = energyColor.asHexString();

        Map<String, Component> colorMap = SPELL_NAME_CACHE.computeIfAbsent(colorKey, k -> new HashMap<>());

        TextColor finalEnergyColor = energyColor;
        return colorMap.computeIfAbsent(spellId, id -> {
            Component name = Component.translatable("hecate.spellbook.spell.name." + id);
            return name.decoration(TextDecoration.ITALIC, false).color(finalEnergyColor);
        });
    }



}
