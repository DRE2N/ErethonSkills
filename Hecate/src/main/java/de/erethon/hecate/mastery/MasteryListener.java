package de.erethon.hecate.mastery;

import com.destroystokyo.paper.event.player.PlayerElytraBoostEvent;
import de.erethon.hecate.Hecate;
import de.erethon.hecate.data.HCharacter;
import de.erethon.hecate.combat.DodgeState;
import de.erethon.hecate.mastery.MasteryConfig.Effect;
import de.erethon.spellbook.spells.vfx.PaintedParticles;
import de.erethon.spellbook.spells.vfx.PlainParticles;
import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.spellbook.spells.vfx.SkillModel;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Campfire;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Entity;
import org.bukkit.entity.AbstractHorse;
import org.bukkit.entity.Camel;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.boat.BambooRaft;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInputEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.ToDoubleFunction;

/**
 * Movement effects of unlocked masteries. None of them work in combat mode.
 * <ul>
 *     <li>Wind step: pressing jump again while airborne gives a short gust forward and up.</li>
 *     <li>Glider: jumping in mid-air with enough air below opens a glide without an elytra; firework
 *     rockets never boost a glide.</li>
 *     <li>Grapple: jumping in mid-air while aiming at a marked anchor pulls the player there.</li>
 *     <li>Mount: a summoned companion that vanishes when the rider gets off and slows down when the rider is hit.</li>
 * </ul>
 */
public class MasteryListener implements Listener {

    /** Share of its speed that a mount loses after a hit. */
    private static final double HIT_SLOW = -.45;
    private static final int SWIFT_TICKS = 160;
    /** Blocks per tick, as fast as somebody gets with the grace of a dolphin. */
    private static final double SWIFT_SPEED = .48;

    private final Hecate plugin;
    private final MasteryManager manager;
    private final NamespacedKey mountKey;
    private record Motion(Vector horizontal, int tick) {}
    private final Map<UUID, Motion> approach = new HashMap<>();
    private final Set<UUID> wallUsed = new HashSet<>();
    private final Map<UUID, RidingChallenge> challenges = new HashMap<>();
    private final Map<UUID, Integer> bounds = new HashMap<>();
    private final Map<UUID, Integer> stamina = new HashMap<>();
    private final Set<UUID> exhausted = new HashSet<>();
    private final Set<UUID> jumpHeld = new HashSet<>();
    private final Set<UUID> windStepUsed = new HashSet<>();
    private final Map<UUID, Long> windStepReady = new HashMap<>();
    private final Map<UUID, UUID> mounts = new HashMap<>();
    /** Mounts that were hit, and the players who just left a ray. Both with the tick until which it lasts. */
    private final Map<UUID, Integer> slowed = new HashMap<>();
    private final Map<UUID, Integer> swiftSwimmers = new HashMap<>();
    private final NamespacedKey slowKey;
    /** Players gliding through the mastery without an elytra. */
    private final Set<UUID> virtualGliders = new HashSet<>();
    private final TravelPlaces places;
    private final Grapple grapple;
    private final GlideCobwebs cobwebs = new GlideCobwebs();
    private ToDoubleFunction<Player> recovery = player -> 1;
    private ToDoubleFunction<Player> gallop = player -> 1;

    public MasteryListener(@NotNull Hecate plugin, @NotNull MasteryManager manager) {
        this.plugin = plugin;
        this.manager = manager;
        this.places = plugin.getTravelPlaces();
        this.grapple = new Grapple(manager, places);
        manager.registerMovementBlocker((player, effect) ->
                (effect == Effect.GLIDER || effect == Effect.WIND_STEP) && places.noFlyAt(player.getLocation()) != null
                        ? Component.text(player.locale().getLanguage().equals("de") ? "Hier trägt dich der Wind nicht." : "The wind does not carry you here.")
                        : null);
        this.mountKey = new NamespacedKey(plugin, "mastery_mount");
        this.slowKey = new NamespacedKey(plugin, "mastery_mount_slow");
        plugin.getServer().getPluginManager().registerEvents(cobwebs, plugin);
    }

    /** Sets how fast endurance comes back outside combat, as a factor for each player. */
    public void setRecovery(@NotNull ToDoubleFunction<Player> recovery) {
        this.recovery = recovery;
    }

    /** Sets how long horses can gallop, as a factor for each rider. */
    public void setGallop(@NotNull ToDoubleFunction<Player> gallop) {
        this.gallop = gallop;
    }

    private boolean inCombat(@NotNull Player player) {
        HCharacter character = plugin.getDatabaseManager().getCurrentCharacter(player);
        return character != null && character.isInCastMode();
    }

    private static boolean survival(@NotNull Player player) {
        return player.getGameMode() == GameMode.SURVIVAL || player.getGameMode() == GameMode.ADVENTURE;
    }

    // Wind step

    @EventHandler
    public void onInput(PlayerInputEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        if (isMount(player.getVehicle()) && (!mounts.containsKey(id) || player.getVehicle() instanceof BambooRaft)) return;
        if (player.getVehicle() instanceof AbstractHorse horse && isMount(horse)) {
            int rank = manager.training.rank(manager.profile(id), Steed.STRIDER);
            int cost = rank >= 1 ? 60 : 70;
            if (Steed.of(horse) == Steed.STRIDER && event.getInput().isSprint()
                    && !player.getCurrentInput().isSprint() && event.getInput().isForward()
                    && horse.isOnGround() && !bounds.containsKey(id)
                    && stamina.getOrDefault(id, 200) >= cost && manager.hasEffect(player, Effect.GALLOP)) {
                bounds.put(id, rank == 2 ? 18 : 14);
                stamina.put(id, stamina.getOrDefault(id, 200) - cost);
                horse.getWorld().playSound(horse.getLocation(), Sound.ENTITY_PHANTOM_FLAP, .8f, .8f);
                Location body = horse.getLocation().add(0, .7, 0);
                PlainParticles.show(player, body, viewer -> viewer.spawnParticle(Particle.CHERRY_LEAVES, body, 9, .45, .2, .45, .02));
                PaintedParticles.show(player, body, Particle.CHERRY_LEAVES, null, 50, .45);
            }
            return;
        }
        if (virtualGliders.contains(id) && event.getInput().isSneak() && !player.getCurrentInput().isSneak()
                && player.isGliding() && manager.hasEffect(player, Effect.GUST)
                && manager.blockReason(player, Effect.GLIDER) == null && !inCombat(player)) {
            HCharacter character = plugin.getDatabaseManager().getCurrentCharacter(player);
            double cost = plugin.getDodgeConfig().getMaxEndurance() / 4.0;
            if (character != null && character.getEnduranceState().getEndurance() >= cost) {
                character.getEnduranceState().adjust(-cost, plugin.getDodgeConfig());
                player.setVelocity(player.getVelocity().multiply(0.6).add(player.getLocation().getDirection().multiply(1.2)));
            }
        }
        boolean jump = event.getInput().isJump();
        boolean pressed = jump && !jumpHeld.contains(id);
        if (jump) {
            jumpHeld.add(id);
        } else {
            jumpHeld.remove(id);
        }
        if (grapple.isPulling(id)) {
            if (pressed) {
                grapple.release(player);
            }
            return;
        }
        if (player.isOnGround()) {
            windStepUsed.remove(id);
            return;
        }
        if (pressed && survival(player) && !player.isFlying() && !player.isInsideVehicle() && !player.isInWater()
                && !inCombat(player) && grapple.tryStart(player)) {
            return;
        }
        if (!pressed || !survival(player) || player.isFlying() || player.isGliding() || player.isInsideVehicle()
                || player.isInWater() || inCombat(player)) {
            return;
        }
        if (!tryWindStep(player) && !tryWallLeap(player, event.getInput())) {
            tryGlide(player);
        }
    }

    /** First jump in mid-air: a gust forward and up. */
    private boolean tryWindStep(@NotNull Player player) {
        UUID id = player.getUniqueId();
        long now = player.getWorld().getGameTime();
        if (windStepUsed.contains(id) || windStepReady.getOrDefault(id, 0L) > now
                || !manager.hasEffect(player, MasteryConfig.Effect.WIND_STEP)) {
            return false;
        }
        Component blocked = manager.blockReason(player, MasteryConfig.Effect.WIND_STEP);
        if (blocked != null) {
            player.sendActionBar(blocked.color(NamedTextColor.RED));
            return false;
        }
        MasteryConfig.WindStep config = manager.getConfig().windStep();
        Vector direction = player.getLocation().getDirection().setY(0);
        if (direction.lengthSquared() > 0) {
            direction.normalize().multiply(config.forward());
        }
        player.setVelocity(direction.setY(config.lift()));
        if (manager.hasEffect(player, Effect.SOFT_LANDING) && player.getWorld().rayTraceBlocks(
                player.getLocation(), new Vector(0, -1, 0), 3) != null) {
            player.setFallDistance(0);
        }
        windStepUsed.add(id);
        windStepReady.put(id, now + config.cooldownTicks());
        PlainParticles.show(player, player.getLocation(), viewer -> viewer.spawnParticle(Particle.GUST, player.getLocation(), 1));
        wave(player, player.getLocation());
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_BREEZE_JUMP, 0.6f, 1.2f);
        return true;
    }

    // Client movement can outlive the last velocity sent by the server.
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void rememberApproach(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        if (!windStepUsed.contains(id) || wallUsed.contains(id) || !event.hasChangedPosition()
                || player.isGliding() || player.isOnGround() || event instanceof org.bukkit.event.player.PlayerTeleportEvent) return;
        Vector delta = event.getTo().toVector().subtract(event.getFrom().toVector()).setY(0);
        if (delta.lengthSquared() > 0.0001 && delta.lengthSquared() <= 2.25) {
            approach.put(id, new Motion(delta, player.getTicksLived()));
        }
    }

    static Vector movementWish(float yaw, org.bukkit.Input input) {
        double angle = Math.toRadians(yaw);
        int forward = (input.isForward() ? 1 : 0) - (input.isBackward() ? 1 : 0);
        int left = (input.isLeft() ? 1 : 0) - (input.isRight() ? 1 : 0);
        return new Vector(left * Math.cos(angle) - forward * Math.sin(angle), 0,
                forward * Math.cos(angle) + left * Math.sin(angle));
    }

    static Vector wallImpulse(Vector incoming, Vector normal, Vector movement) {
        // Keep tangential speed. Only replace inward motion and add a small steering impulse.
        Vector velocity = incoming.clone().setY(0);
        double outward = velocity.dot(normal);
        velocity.subtract(normal.clone().multiply(outward));
        Vector wish = movement.clone().setY(0);
        wish.subtract(normal.clone().multiply(wish.dot(normal)));
        if (wish.lengthSquared() > 0.01) {
            wish.normalize();
            double acceleration = Math.clamp(0.75 - velocity.dot(wish), 0.0, 0.16);
            velocity.add(wish.multiply(acceleration));
        }
        double push = Math.max(outward, 0.29 + Math.clamp(-outward * 0.35, 0.0, 0.32));
        return velocity.add(normal.clone().multiply(push)).setY(Math.max(0.8, incoming.getY()));
    }

    private boolean tryWallLeap(Player player, org.bukkit.Input input) {
        UUID id = player.getUniqueId();
        if (!windStepUsed.contains(id) || wallUsed.contains(id) || !manager.hasEffect(player, Effect.WALL_LEAP)
                || manager.blockReason(player, Effect.WIND_STEP) != null) return false;
        for (BlockFace face : new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST}) {
            if (player.getLocation().getBlock().getRelative(face).getType().isSolid()) {
                wallUsed.add(id);
                Vector incoming = player.getVelocity();
                Motion motion = approach.remove(id);
                if (motion != null && player.getTicksLived() - motion.tick() <= 3) {
                    incoming = motion.horizontal().clone().setY(incoming.getY());
                }
                // During PlayerInputEvent the new WASD state can be one packet ahead of getCurrentInput().
                Vector wish = movementWish(player.getLocation().getYaw(), input);
                player.setVelocity(wallImpulse(incoming, face.getDirection().multiply(-1), wish));
                return true;
            }
        }
        return false;
    }

    // Glider

    /** Jump in mid-air (after the wind step, if any) opens a glide without an elytra. */
    private void tryGlide(@NotNull Player player) {
        if (!manager.hasEffect(player, MasteryConfig.Effect.GLIDER)) {
            return;
        }
        if (!canGlide(player)) return;
        HCharacter character = plugin.getDatabaseManager().getCurrentCharacter(player);
        if (character == null || (!manager.hasEffect(player, Effect.FREE_FLIGHT)
                && character.getEnduranceState().getEndurance() < plugin.getDodgeConfig().getMaxEndurance() / 20.0)) return;
        virtualGliders.add(player.getUniqueId());
        player.setGliding(true);
        player.getWorld().playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_ELYTRA, 0.6f, 1.2f);
    }

    /** Whether a player with the glider mastery can glide here. Never says why not: players jump all the time. */
    private boolean canGlide(@NotNull Player player) {
        if (inCombat(player) || manager.blockReason(player, MasteryConfig.Effect.GLIDER) != null) return false;
        double minHeight = manager.getConfig().glider().minHeight();
        return minHeight <= 0 || player.getWorld().rayTraceBlocks(player.getLocation(), new Vector(0, -1, 0), minHeight) == null;
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGH)
    public void onGlide(EntityToggleGlideEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        UUID id = player.getUniqueId();
        if (!event.isGliding()) {
            // Without an elytra the server ends the glide every tick, so a mastery glide is kept open until landing.
            if (virtualGliders.contains(id)) {
                if (player.isOnGround() || player.isInWater() || player.isInsideVehicle() || !survival(player)
                        || !manager.hasEffect(player, MasteryConfig.Effect.GLIDER)) {
                    virtualGliders.remove(id);
                } else {
                    event.setCancelled(true);
                }
            }
            return;
        }
    }

    private void endGlide(@NotNull Player player) {
        virtualGliders.remove(player.getUniqueId());
        if (player.isGliding()) {
            player.setGliding(false);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBoost(PlayerElytraBoostEvent event) {
        event.setCancelled(true);
        event.setShouldConsume(false);
    }

    // Mount

    /** @return null on success, otherwise the reason the mount was refused */
    public @Nullable Component summonMount(@NotNull Player player, Steed steed) {
        boolean german = player.locale().getLanguage().equals("de");
        if (!manager.hasEffect(player, Effect.MOUNT) || !manager.hasEffect(player, steed.unlock)) {
            return Component.text(german ? "Du hast kein Reittier gemeistert." : "You have not mastered a mount.");
        }
        if (inCombat(player)) {
            return Component.text(german ? "Nicht im Kampfmodus." : "Not in combat mode.");
        }

        if (player.isInsideVehicle() || player.isGliding() || (steed != Steed.RAY && !player.isOnGround()
                && !(player.getVelocity().getY() < 0 && !player.isFlying() && !player.isInWater()
                && survival(player) && manager.hasEffect(player, Effect.SAVED_BY_THE_SADDLE)))) {
            return Component.text(german ? "Du musst auf festem Boden stehen." : "You need to stand on solid ground.");
        }
        MasteryConfig.Mount config = manager.getConfig().mount();
        if (config.blockedWorlds().contains(player.getWorld().getName())) {
            return Component.text(german ? "Hier sind keine Reittiere erlaubt." : "Mounts are not allowed here.");
        }
        Component blocked = manager.mountBlockReason(player);
        if (blocked != null) {
            return blocked;
        }
        dismissMount(player);
        Location location = player.getLocation();
        if (!plugin.getServer().getPluginManager().isPluginEnabled("Daedalus")) {
            return Component.text(german ? "Der Stall ist geschlossen." : "The stable is unavailable.");
        }
        Entity horse = steed.spawn(player, config, manager.hasEffect(player, Effect.HIGH_LEAP),
                plugin.getTravelLooks().coat(player), mountKey, manager.training.rank(manager.profile(player.getUniqueId()), steed));
        if (horse == null) {
            return Component.text(german ? "Suche offenes Wasser mit freier Oberfläche." : "Find open water with a clear surface.");
        }
        if (!horse.addPassenger(player)) {
            horse.remove();
            return Component.text(german ? "Aufsteigen fehlgeschlagen." : "Could not mount.");
        }
        player.setFallDistance(0);
        mounts.put(player.getUniqueId(), horse.getUniqueId());
        if (!manager.profile(player.getUniqueId()).claims.contains(RidingChallenge.key(steed))) {
            challenges.put(player.getUniqueId(), new RidingChallenge(steed));
        }
        player.getWorld().playSound(location, switch (steed) {
            case RAY -> Sound.ENTITY_DOLPHIN_PLAY;
            case GEODE -> Sound.BLOCK_DEEPSLATE_BREAK;
            case STRIDER -> Sound.ENTITY_ALLAY_AMBIENT_WITH_ITEM;
            default -> Sound.BLOCK_AMETHYST_BLOCK_CHIME;
        }, 0.8f, 1f);
        return null;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void launch(org.bukkit.event.entity.HorseJumpEvent event) {
        AbstractHorse mount = event.getEntity();
        if (!isMount(mount) || Steed.of(mount) != Steed.GEODE || event.getPower() < .75f) return;
        Location feet = mount.getLocation();
        mount.getWorld().playSound(feet, Sound.BLOCK_AMETHYST_CLUSTER_BREAK, .9f, .65f);
        PlainParticles.show(mount, feet, viewer -> {
            for (int i = 0; i < 16; i++) {
                double angle = i * Math.PI / 8;
                viewer.spawnParticle(Particle.END_ROD, feet.getX() + Math.cos(angle) * .8,
                        feet.getY() + .12, feet.getZ() + Math.sin(angle) * .8, 0,
                        Math.cos(angle), .35, Math.sin(angle), .08);
            }
        });
        wave(mount, feet);
    }

    private static void wave(LivingEntity source, Location feet) {
        SkillModel.ring(SkillLook.painted(source), feet.clone().add(0, .15, 0), new Vector(0, 1, 0), "swordstorm", .8f, 4, 9);
    }

    @EventHandler(ignoreCancelled = true)
    public void preventRest(io.papermc.paper.event.entity.EntityToggleSitEvent event) {
        if (event.getSittingState() && isMount(event.getEntity())) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void board(EntityMountEvent event) {
        Entity ride = event.getMount();
        if (!isMount(ride)) return;
        if (!(event.getEntity() instanceof Player guest)) {
            event.setCancelled(true);
            return;
        }
        String owner = ride.getPersistentDataContainer().get(mountKey, PersistentDataType.STRING);
        if (guest.getUniqueId().toString().equals(owner)) return;
        if (!(ride instanceof Camel || ride instanceof BambooRaft) || ride.getPassengers().size() != 1
                || !ride.getPassengers().getFirst().getUniqueId().toString().equals(owner)
                || inCombat(guest) || manager.mountBlockReason(guest) != null) event.setCancelled(true);
    }

    @EventHandler
    public void preventRaftDrop(VehicleDestroyEvent event) {
        if (isMount(event.getVehicle())) event.setCancelled(true);
    }

    public void dismissMount(@NotNull Player player) {
        challenges.remove(player.getUniqueId());
        bounds.remove(player.getUniqueId());
        UUID horseId = mounts.remove(player.getUniqueId());
        if (horseId == null) {
            return;
        }
        Entity horse = plugin.getServer().getEntity(horseId);
        if (horse != null) {
            horse.eject();
            horse.remove();
        }
    }

    public void dismissAll() {
        for (UUID horseId : mounts.values()) {
            Entity horse = plugin.getServer().getEntity(horseId);
            if (horse != null) {
                horse.remove();
            }
        }
        mounts.clear();
        challenges.clear();
        bounds.clear();
    }

    private void travel(Player player, HCharacter character, boolean gliding) {
        UUID id = player.getUniqueId();
        var config = plugin.getDodgeConfig();
        DodgeState state = character.getEnduranceState();
        double max = config.getMaxEndurance();
        if (gliding && manager.hasEffect(player, Effect.UPDRAFTS) && aboveFire(player)) {
            state.adjust(max / 60, config);
            player.setVelocity(player.getVelocity().setY(0.65));
            PlainParticles.show(player, player.getLocation(), viewer -> viewer.spawnParticle(Particle.CLOUD, player.getLocation(), 3));
            if (player.getTicksLived() % 4 == 0) PaintedParticles.show(player, player.getLocation(), Particle.CLOUD, null, 10, .4);
        } else if (gliding && !manager.hasEffect(player, Effect.FREE_FLIGHT)) {
            state.adjust(-max / (manager.hasEffect(player, Effect.LONG_BREATH) ? 700 : 400), config);
            if (state.getEndurance() < 1e-8) endGlide(player);
        } else {
            state.adjust(config.getRegenPerSecond() / 20.0 * recovery.applyAsDouble(player), config);
        }
        if (gliding || mounts.containsKey(id)) plugin.getTravelLooks().trail(player, gliding);
        if (mounts.containsKey(id) && player.getVehicle() instanceof AbstractHorse horse && isMount(horse)) {
            int energy = stamina.getOrDefault(id, 200);
            Steed steed = Steed.of(horse);
            int rank = manager.training.rank(manager.profile(id), steed);
            int burst = bounds.getOrDefault(id, 0);
            boolean fast = steed == Steed.STRIDER ? burst > 0
                    : manager.hasEffect(player, Effect.GALLOP) && player.getCurrentInput().isSprint() && player.getCurrentInput().isForward()
                    && !exhausted.contains(id);
            boolean road = RidingChallenge.road(horse.getLocation());
            if (burst > 0) {
                if (burst == 1) bounds.remove(id);
                else bounds.put(id, burst - 1);
            } else if (fast) {
                if (ThreadLocalRandom.current().nextDouble() * gallop.applyAsDouble(player) < (steed == Steed.WYRM && rank == 2 ? .75 : 1) && --energy <= 0) exhausted.add(id);
            } else {
                energy = Math.min(200, energy + (road ? 3 : 1));
                if (energy >= 50) exhausted.remove(id);
            }
            stamina.put(id, energy);
            double speed = manager.getConfig().mount().speed() * steed.pace * (fast ? steed.sprint : 1)
                    * (road && steed == Steed.WYRM ? (rank >= 1 ? 1.4 : 1.25) : 1)
                    * (steed == Steed.GEODE && rank >= 1 ? 1.12 : 1);
            if (steed == Steed.GEODE) {
                var jump = horse.getAttribute(Attribute.JUMP_STRENGTH);
                double strength = steed.jumpStrength(manager.getConfig().mount(), true, rank);
                if (jump != null && jump.getBaseValue() != strength) jump.setBaseValue(strength);
            }
            AttributeInstance attribute = horse.getAttribute(Attribute.MOVEMENT_SPEED);
            if (attribute != null && attribute.getBaseValue() != speed) attribute.setBaseValue(speed);
            if (player.getTicksLived() % 5 == 0 && (fast || energy < 200 || road)) {
                boolean german = player.locale().getLanguage().equals("de");
                String name = german ? steed.de : steed.en;
                if (road) name += german ? " · Straße" : " · Road";
                if (steed == Steed.STRIDER) name += " · " + energy / (rank >= 1 ? 60 : 70) + (rank >= 1 ? "/3" : "/2");
                bar(player, name, energy / 200.0);
            }
        }
    }

    private void bar(Player player, String label, double fraction) {
        int filled = Math.clamp((int) Math.round(fraction * 20), 0, 20);
        player.sendActionBar(Component.text(label + "  " + "▌".repeat(filled), NamedTextColor.GOLD)
                .append(Component.text("▌".repeat(20 - filled), NamedTextColor.DARK_GRAY)));
    }

    private boolean aboveFire(Player player) {
        var hit = player.getWorld().rayTraceBlocks(player.getLocation(), new Vector(0, -1, 0), 32);
        return hit != null && hit.getHitBlock() != null
                && hit.getHitBlock().getBlockData() instanceof Campfire fire && fire.isLit();
    }

    /** Sends mounts away and ends glides when the player enters combat or a blocked area. */
    public void checkMovement() {
        if (plugin.getServer().getCurrentTick() % Grapple.ANCHOR_GAP == 0) {
            grapple.showAnchors(plugin.getServer().getWorlds());
        }
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            UUID id = player.getUniqueId();
            cobwebs.tick(player);
            if (grapple.isPulling(id)) {
                if (inCombat(player) || !survival(player) || player.isInsideVehicle() || player.isDead()) {
                    grapple.cancel(id);
                } else {
                    grapple.tick(player);
                }
            } else if (player.getTicksLived() % Grapple.AIM_GAP == 0 && survival(player) && !inCombat(player)) {
                grapple.showAim(player);
            }
            if (player.isOnGround()) {
                grapple.landed(id);
                if (windStepUsed.contains(id)) approach.remove(id);
                wallUsed.remove(id);
                windStepUsed.remove(id);
                if (windStepReady.containsKey(id) && (windStepReady.get(id) <= player.getWorld().getGameTime()
                        || manager.hasEffect(player, Effect.QUICK_WIND))) windStepReady.remove(id);
            }
            HCharacter character = plugin.getDatabaseManager().getCurrentCharacter(player);
            boolean gliding = player.isGliding() && virtualGliders.contains(id);
            if (!gliding) virtualGliders.remove(id);
            if (character != null && (!character.isInCastMode() || mounts.containsKey(id)) && !gliding) travel(player, character, false);
            if (!gliding) continue;
            if (character == null || !manager.hasEffect(player, Effect.GLIDER)) {
                endGlide(player);
                continue;
            }
            TravelPlaces.NoFlyArea area = inCombat(player) ? null : places.noFlyAt(player.getLocation());
            if (area != null) {
                pushOut(player, area);
                travel(player, character, true);
                continue;
            }
            if (inCombat(player) || manager.blockReason(player, MasteryConfig.Effect.GLIDER) != null) {
                endGlide(player);
            } else {
                travel(player, character, true);
            }
        }
        if (!mounts.isEmpty()) checkMounts();
        if (!slowed.isEmpty()) endSlows();
        if (!swiftSwimmers.isEmpty()) swimSwiftly();
    }

    private void endSlows() {
        int now = plugin.getServer().getCurrentTick();
        slowed.entrySet().removeIf(entry -> {
            if (!(plugin.getServer().getEntity(entry.getKey()) instanceof AbstractHorse horse)) return true;
            if (now < entry.getValue()) return false;
            AttributeInstance speed = horse.getAttribute(Attribute.MOVEMENT_SPEED);
            if (speed != null) speed.removeModifier(slowKey);
            return true;
        });
    }

    /** No attribute lowers the drag of water for somebody who swims, so they are pushed to that speed instead. */
    private void swimSwiftly() {
        int now = plugin.getServer().getCurrentTick();
        swiftSwimmers.entrySet().removeIf(entry -> {
            Player player = plugin.getServer().getPlayer(entry.getKey());
            if (player == null || now >= entry.getValue() || inCombat(player)) return true;
            if (now % 2 == 0 && player.isSwimming() && player.isInWater() && player.getCurrentInput().isForward()) {
                player.setVelocity(player.getLocation().getDirection().multiply(SWIFT_SPEED));
            }
            return false;
        });
    }

    /** Turns a glide around at the edge of a no-fly area instead of dropping the player into it. */
    private void pushOut(Player player, TravelPlaces.NoFlyArea area) {
        Vector out = player.getLocation().toVector().subtract(new Vector(area.x(), area.y(), area.z()));
        if (out.lengthSquared() < 0.01) {
            out = new Vector(0, 1, 0);
        }
        player.setVelocity(out.normalize().multiply(0.9));
        if (player.getTicksLived() % 10 == 0) {
            player.playSound(player.getLocation(), Sound.ENTITY_BREEZE_SLIDE, 0.6f, 0.8f);
        }
    }

    private void checkMounts() {
        for (UUID playerId : Set.copyOf(mounts.keySet())) {
            Player player = plugin.getServer().getPlayer(playerId);
            if (player == null) {
                continue;
            }
            Entity ride = mountOf(player);
            if (ride != null) {
                for (Entity passenger : ride.getPassengers()) {
                    if (passenger instanceof Player guest && guest != player
                            && (inCombat(guest) || manager.mountBlockReason(guest) != null)) guest.leaveVehicle();
                }
            }
            Component reason = inCombat(player) ? Component.text(player.locale().getLanguage().equals("de") ? "Nicht im Kampfmodus." : "Not in combat mode.")
                    : manager.mountBlockReason(player);
            if (reason == null && manager.getConfig().mount().blockedWorlds().contains(player.getWorld().getName())) {
                reason = Component.text(player.locale().getLanguage().equals("de") ? "Hier sind keine Reittiere erlaubt." : "Mounts are not allowed here.");
            }
            if (reason != null || !manager.hasEffect(player, Effect.MOUNT)
                    || player.getVehicle() == null || !player.getVehicle().getUniqueId().equals(mounts.get(playerId))
                    || !manager.hasEffect(player, Steed.of(player.getVehicle()).unlock)) {
                dismissMount(player);
                if (reason != null) {
                    player.sendActionBar(reason.color(NamedTextColor.RED));
                }
            } else {
                RidingChallenge challenge = challenges.get(playerId);
                if (challenge != null && challenge.tick(player, player.getVehicle(), manager)) challenges.remove(playerId);
            }
        }
    }

    private boolean isMount(@Nullable Entity entity) {
        return entity != null && entity.getPersistentDataContainer().has(mountKey, PersistentDataType.STRING);
    }

    private @Nullable Entity mountOf(@NotNull Player player) {
        UUID horseId = mounts.get(player.getUniqueId());
        return horseId == null ? null : plugin.getServer().getEntity(horseId);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDismount(EntityDismountEvent event) {
        if (isMount(event.getDismounted()) && event.getEntity() instanceof Player player) {
            if (event.getDismounted() instanceof BambooRaft && mounts.containsKey(player.getUniqueId())
                    && manager.training.rank(manager.profile(player.getUniqueId()), Steed.RAY) == 2 && !inCombat(player)) {
                swiftSwimmers.put(player.getUniqueId(), plugin.getServer().getCurrentTick() + SWIFT_TICKS);
            }
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (event.getDismounted().getUniqueId().equals(mounts.get(player.getUniqueId()))) dismissMount(player);
            });
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        Entity entity = event.getEntity();
        Entity horse = null;
        if (isMount(entity)) {
            event.setCancelled(true);
            horse = entity;
        } else if (entity instanceof Player player && event.getCause() != EntityDamageEvent.DamageCause.FALL) {
            horse = mountOf(player);
            if (horse != null && inCombat(player)) {
                dismissMount(player);
                return;
            }
        }
        int seconds = manager.getConfig().mount().slowSecondsOnHit();
        if (horse instanceof AbstractHorse living && seconds > 0) {
            AttributeInstance speed = living.getAttribute(Attribute.MOVEMENT_SPEED);
            if (speed == null) return;
            if (speed.getModifier(slowKey) == null) {
                speed.addTransientModifier(new AttributeModifier(slowKey, HIT_SLOW, AttributeModifier.Operation.MULTIPLY_SCALAR_1));
            }
            slowed.put(living.getUniqueId(), plugin.getServer().getCurrentTick() + seconds * 20);
        }
    }

    @EventHandler
    public void onMountDeath(EntityDeathEvent event) {
        if (isMount(event.getEntity())) {
            event.getDrops().clear();
            event.setDroppedExp(0);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onMountInventory(InventoryOpenEvent event) {
        if (event.getInventory().getHolder() instanceof Entity entity && isMount(entity)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        dismissMount(event.getPlayer());
        virtualGliders.remove(event.getPlayer().getUniqueId());
        grapple.forget(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        manager.refreshPermissions(player);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        dismissMount(player);
        virtualGliders.remove(player.getUniqueId());
        jumpHeld.remove(player.getUniqueId());
        windStepUsed.remove(player.getUniqueId());
        windStepReady.remove(player.getUniqueId());
        approach.remove(player.getUniqueId());
        wallUsed.remove(player.getUniqueId());
        stamina.remove(player.getUniqueId());
        exhausted.remove(player.getUniqueId());
        grapple.forget(player.getUniqueId());
        manager.unload(player);
    }
}
