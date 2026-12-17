package de.erethon.hecate.combat;

import de.erethon.hecate.Hecate;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.function.BooleanSupplier;

/**
 * The windup every ultimate goes through: a sound everyone nearby hears, a ring that closes in
 * around the caster with sparks rising from it, and a charge bar for the caster. Hard crowd control during the windup cancels the ultimate.
 */
public final class UltimateWindup extends BukkitRunnable {

    private static final Color RING_COLOR = Color.fromRGB(0xFFC24A);

    private final Player player;
    private final UltimateConfig config;
    private final BooleanSupplier stillInCombat;
    private final Runnable onFire;
    private final Runnable onEnd;
    private int tick;
    private Telegraph ring;

    private UltimateWindup(Player player, UltimateConfig config, BooleanSupplier stillInCombat, Runnable onFire, Runnable onEnd) {
        this.player = player;
        this.config = config;
        this.stillInCombat = stillInCombat;
        this.onFire = onFire;
        this.onEnd = onEnd;
    }

    /**
     * Starts the windup. {@code onFire} runs when it completes; {@code onEnd} runs afterwards in every case,
     * also when it is interrupted.
     */
    public static UltimateWindup start(Hecate plugin, Player player, UltimateConfig config, BooleanSupplier stillInCombat,
                                       Runnable onFire, Runnable onEnd) {
        UltimateWindup windup = new UltimateWindup(player, config, stillInCombat, onFire, onEnd);
        Location location = player.getLocation();
        // Sounds carry 16 blocks per point of volume.
        float volume = config.getTelegraphRadius() / 16f;
        player.getWorld().playSound(location, Sound.ENTITY_EVOKER_PREPARE_ATTACK, SoundCategory.PLAYERS, volume, 0.8f);
        player.getWorld().playSound(location, Sound.BLOCK_BEACON_POWER_SELECT, SoundCategory.PLAYERS, volume, 1.6f);
        if (config.getWindupTicks() > 0) {
            windup.ring = Telegraph.circle(location, 1.6).by(player).color(RING_COLOR).gather()
                    .charge(config.getWindupTicks()).follow(player).show();
        }
        windup.runTaskTimer(plugin, 0L, 1L);
        return windup;
    }

    @Override
    public void run() {
        if (!player.isOnline() || player.isDead() || !stillInCombat.getAsBoolean()) {
            finish();
            return;
        }
        if (config.isInterruptOnHardCC() && HardCC.isAffected(player)) {
            player.getWorld().playSound(player.getLocation(), Sound.ITEM_SHIELD_BREAK, SoundCategory.PLAYERS, 1f, 0.7f);
            player.sendActionBar(Component.text("Ultimate interrupted", NamedTextColor.RED));
            finish();
            return;
        }
        int total = Math.max(1, config.getWindupTicks());
        if (tick >= config.getWindupTicks()) {
            onFire.run();
            finish();
            return;
        }
        double progress = (double) tick / total;
        Location center = player.getLocation();
        double radius = 1.4 - progress * 0.6;
        for (int i = 0; i < 4; i++) {
            double angle = (Math.PI * 2 / 4) * i + tick * 0.3;
            Location point = center.clone().add(Math.cos(angle) * radius, 0.1 + progress * 1.8, Math.sin(angle) * radius);
            player.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, point, 1, 0, 0, 0, 0);
        }
        int filled = (int) Math.round(progress * 10);
        player.sendActionBar(Component.text("■".repeat(filled), NamedTextColor.GOLD)
                .append(Component.text("■".repeat(10 - filled), NamedTextColor.DARK_GRAY)));
        tick++;
    }

    private void finish() {
        cancel();
        if (ring != null) ring.close();
        onEnd.run();
    }
}
