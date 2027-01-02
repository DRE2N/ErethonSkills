package de.erethon.hecate.combat;

import de.erethon.spellbook.combat.Footing;
import de.erethon.spellbook.spells.MovementSkill;
import de.erethon.spellbook.spells.SpellbookBaseSpell;
import de.erethon.spellbook.events.MovementSkillEvent;
import de.erethon.hecate.events.PlayerDodgeEvent;
import de.erethon.hecate.Hecate;
import de.erethon.hecate.classes.Traitline;
import de.erethon.hecate.data.HCharacter;
import de.erethon.spellbook.api.SpellEffectAddEvent;
import de.erethon.spellbook.api.SpellTrait;
import de.erethon.spellbook.traits.DisciplineTrait;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Input;
import de.erethon.hecate.combat.DodgeState.Tap;
import de.erethon.spellbook.spells.vfx.PlainParticles;
import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.spellbook.spells.vfx.SkillModel;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInputEvent;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Dodge in combat mode: double-tap left, right or backwards to roll that way. Players choose the key themselves. Sprint and sneak bindings
 * use the held direction, or backwards if none is held. Sneak plus a direction needs only one press. The evade window cancels incoming entity
 * damage and negative effects, so it works against every skill without the skill knowing about it.
 */
public final class DodgeListener implements Listener {

    private final Hecate plugin;
    private final EdgeRelease edges;

    public DodgeListener(Hecate plugin) {
        this.plugin = plugin;
        edges = new EdgeRelease(plugin);
        // Pulls, pushes and launches are no damage and no effect, so they ask on their own.
        Footing.dodgedBy((target, avoided) -> {
            if (!isEvading(target)) return false;
            if (avoided) showEvade((Player) target);
            return true;
        });
    }

    private @Nullable HCharacter combatCharacter(Player player) {
        HCharacter character = plugin.getDatabaseManager().getCurrentCharacter(player);
        return character != null && character.isInCastMode() ? character : null;
    }

    @EventHandler(ignoreCancelled = true)
    public void onInput(PlayerInputEvent event) {
        Player player = event.getPlayer();
        DodgeConfig config = plugin.getDodgeConfig(player);
        if (!config.isEnabled()) {
            return;
        }
        boolean chord = config.getKey() == DodgeConfig.Key.SNEAK_DIRECTION;
        Tap tap = pressed(config.getKey(), config.isBack(), player.getCurrentInput(), event.getInput());
        if (tap == null && !chord) {
            return;
        }
        HCharacter character = combatCharacter(player);
        if (character == null) {
            return;
        }
        DodgeState state = character.getCastingManager().getDodgeState();
        long now = System.nanoTime() / 1_000_000L;
        if (chord ? !state.chord(player.getCurrentInput(), event.getInput(), now) : !state.press(tap, now, config)) {
            return;
        }
        long tick = Bukkit.getCurrentTick();
        if (!state.canDodge(tick, config) || !canMove(player)) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.4f, 0.6f);
            return;
        }
        state.dodge(tick, config);
        // Ultimates are too much to lose for a dodge.
        Traitline traitline = character.getTraitline();
        SpellbookBaseSpell.leaveWindups(player, traitline == null ? null : traitline.getUltimate());
        new PlayerDodgeEvent(player, false).callEvent();
        Vector direction = direction(player.getLocation().getYaw(), event.getInput(), tap);
        List<DisciplineTrait> traits = traits(player);
        double strength = config.getStrength();
        for (DisciplineTrait trait : traits) {
            strength *= Math.max(0, trait.dodgeDistance());
        }
        player.setVelocity(direction.clone().multiply(strength)
                .setY(player.isOnGround() ? config.getLift() : Math.max(0, player.getVelocity().getY())));
        if (event.getInput().isSneak()) edges.start(player);
        for (DisciplineTrait trait : traits) {
            trait.onDodge(direction.clone());
        }
        Location feet = player.getLocation().add(0, 0.1, 0);
        PlainParticles.show(player, feet, viewer -> viewer.spawnParticle(Particle.CLOUD, feet, 6, 0.25, 0.05, 0.25, 0.02));
        SkillModel.scatter(SkillLook.painted(player), feet, direction.clone().multiply(-1), "swordstorm", "shard", 3, 1, 0.5, 0.5f, 7);
        player.getWorld().playSound(feet, Sound.ENTITY_PHANTOM_FLAP, 0.6f, 1.6f);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        DodgeLimits.lift(event.getEntity());
    }

    /** Some dashes are dodges too. */
    @EventHandler
    public void onMovementSkill(MovementSkillEvent event) {
        DodgeConfig config = plugin.getDodgeConfig();
        Player player = event.getPlayer();
        if (!config.isEnabled() || !(event.getSpell() instanceof MovementSkill skill) || !skill.isDodge()) return;
        HCharacter character = combatCharacter(player);
        if (character == null) return;
        character.getCastingManager().getDodgeState().evadeBySkill(Bukkit.getCurrentTick(), skill.isEarned(), config);
        new PlayerDodgeEvent(player, true).callEvent();
        Vector direction = player.getVelocity().setY(0);
        direction = direction.lengthSquared() < 0.01 ? player.getLocation().getDirection().setY(0) : direction;
        if (direction.lengthSquared() > 0) direction.normalize();
        for (DisciplineTrait trait : traits(player)) {
            trait.onDodgeSkill(direction.clone());
        }
    }

    /** A copy, as reacting to a dodge may change the traits. */
    private static List<DisciplineTrait> traits(Player player) {
        List<DisciplineTrait> result = new ArrayList<>();
        for (SpellTrait trait : player.getActiveTraits()) {
            if (trait.isActive() && trait instanceof DisciplineTrait disciplineTrait) {
                result.add(disciplineTrait);
            }
        }
        return result;
    }

    static @Nullable Tap pressed(DodgeConfig.Key key, boolean back, Input previous, Input current) {
        return switch (key) {
            case STRAFE -> {
                if (current.isLeft() != current.isRight()) {
                    if (current.isLeft() && !previous.isLeft()) yield Tap.LEFT;
                    if (current.isRight() && !previous.isRight()) yield Tap.RIGHT;
                }
                yield back && current.isBackward() && !previous.isBackward() && !current.isForward() ? Tap.BACK : null;
            }
            case SPRINT -> current.isSprint() && !previous.isSprint() ? Tap.SPRINT : null;
            case SNEAK -> current.isSneak() && !previous.isSneak() ? Tap.SNEAK : null;
            case SNEAK_DIRECTION, NONE -> null;
        };
    }

    static Vector direction(float yaw, Input input, @Nullable Tap tap) {
        if (tap != Tap.LEFT && tap != Tap.RIGHT && tap != Tap.BACK) return direction(yaw, input);
        double angle = Math.toRadians(yaw);
        if (tap == Tap.BACK) return new Vector(Math.sin(angle), 0, -Math.cos(angle));
        return new Vector(Math.cos(angle), 0, Math.sin(angle)).multiply(tap == Tap.LEFT ? 1 : -1);
    }

    private boolean canMove(Player player) {
        if (player.isInsideVehicle() || player.isGliding() || player.isFlying() || player.getGameMode() == GameMode.SPECTATOR) {
            return false;
        }
        return !HardCC.isAffected(player);
    }

    /** Forward runners can sidestep without releasing W. Keep backward diagonals available. */
    static Vector direction(float yaw, Input input) {
        double angle = Math.toRadians(yaw);
        int left = (input.isLeft() ? 1 : 0) - (input.isRight() ? 1 : 0);
        int forward = (input.isForward() ? 1 : 0) - (input.isBackward() ? 1 : 0);
        if (left != 0 && forward > 0) forward = 0;
        if (left == 0 && forward == 0) forward = -1;
        return new Vector(left * Math.cos(angle) - forward * Math.sin(angle), 0,
                forward * Math.cos(angle) + left * Math.sin(angle)).normalize();
    }

    private boolean isEvading(Object entity) {
        if (!(entity instanceof Player player)) {
            return false;
        }
        HCharacter character = combatCharacter(player);
        return character != null && character.getCastingManager().getDodgeState().isEvading(Bukkit.getCurrentTick());
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!isEvading(event.getEntity())) {
            return;
        }
        event.setCancelled(true);
        Player player = (Player) event.getEntity();
        showEvade(player);
        for (DisciplineTrait trait : traits(player)) {
            trait.onEvade(event.getDamager());
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onEffect(SpellEffectAddEvent event) {
        if (event.getData() != null && !event.getData().isPositive() && isEvading(event.getTarget())) {
            event.setCancelled(true);
            // Drawbacks of the player's own skills are not something they dodged.
            if (event.getEffect().getCaster() != event.getTarget()) {
                showEvade((Player) event.getTarget());
            }
        }
    }

    /** Once per dodge, as many skills hit several times or add an effect to their damage. */
    private void showEvade(Player player) {
        HCharacter character = combatCharacter(player);
        if (character == null || !character.getCastingManager().getDodgeState().evade()) {
            return;
        }
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Location location = player.getLocation();
        Sound whoosh = switch (random.nextInt(3)) {
            case 0 -> Sound.ENTITY_BREEZE_DEFLECT;
            case 1 -> Sound.ENTITY_BREEZE_SLIDE;
            default -> Sound.ENTITY_PLAYER_ATTACK_SWEEP;
        };
        player.getWorld().playSound(location, whoosh, SoundCategory.PLAYERS,
                0.5f, random.nextFloat(1.3f, 1.6f));
        // Only the dodging player hears that it worked.
        player.playSound(player, Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.PLAYERS, 0.6f, random.nextFloat(1.4f, 1.8f));
        location.add(0, 1, 0);
        PlainParticles.show(player, location, viewer -> viewer.spawnParticle(Particle.SWEEP_ATTACK, location, 1, 0, 0, 0, 0));
        SkillModel.pop(SkillLook.painted(player), location, "swordstorm", "star", 0.4f, 1.3f, 6);
    }
}
