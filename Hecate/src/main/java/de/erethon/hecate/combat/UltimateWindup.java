package de.erethon.hecate.combat;

import com.destroystokyo.paper.ParticleBuilder;
import de.erethon.hecate.Hecate;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.spells.vfx.SkillLook;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.Collection;
import java.util.function.BooleanSupplier;

/**
 * The windup every ultimate goes through: a sound everyone nearby hears, a ring that closes in
 * around the caster with sparks rising from it, and a charge bar for the caster. Hard crowd control during the windup cancels the ultimate.
 */
public final class UltimateWindup extends BukkitRunnable {

    private static final double SPARK_RANGE = 32;
    private static final Color RING_COLOR = Color.fromRGB(0xFFC24A);

    private final Player player;
    /** Whether allies see the windup as clearly as enemies do. */
    private final boolean forAllies;
    private final UltimateConfig config;
    private final BooleanSupplier stillInCombat;
    private final Runnable onFire;
    private final Runnable onEnd;
    private int tick;
    private Telegraph ring;

    private UltimateWindup(Player player, boolean forAllies, UltimateConfig config, BooleanSupplier stillInCombat, Runnable onFire, Runnable onEnd) {
        this.player = player;
        this.forAllies = forAllies;
        this.config = config;
        this.stillInCombat = stillInCombat;
        this.onFire = onFire;
        this.onEnd = onEnd;
    }

    /**
     * Starts the windup. {@code onFire} runs when it completes; {@code onEnd} runs afterwards in every case,
     * also when it is interrupted.
     */
    public static UltimateWindup start(Hecate plugin, Player player, SpellData skill, UltimateConfig config, BooleanSupplier stillInCombat,
                                       Runnable onFire, Runnable onEnd) {
        UltimateWindup windup = new UltimateWindup(player, SkillLook.isSupport(skill), config, stillInCombat, onFire, onEnd);
        Location location = player.getLocation();
        // Sounds carry 16 blocks per point of volume.
        float volume = config.getTelegraphRadius() / 16f;
        player.getWorld().playSound(location, Sound.ENTITY_EVOKER_PREPARE_ATTACK, SoundCategory.PLAYERS, volume, 0.8f);
        player.getWorld().playSound(location, Sound.BLOCK_BEACON_POWER_SELECT, SoundCategory.PLAYERS, volume, 1.6f);
        if (config.getWindupTicks() > 0) {
            windup.ring = Telegraph.circle(location, 1.6).by(player).color(RING_COLOR).gather().shared(windup.forAllies)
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
        Collection<Player> viewers = center.getNearbyPlayers(SPARK_RANGE, viewer -> forAllies || !Spellbook.isAlly(player, viewer));
        for (int i = 0; i < 4; i++) {
            double angle = (Math.PI * 2 / 4) * i + tick * 0.3;
            Location point = center.clone().add(Math.cos(angle) * radius, 0.1 + progress * 1.8, Math.sin(angle) * radius);
            new ParticleBuilder(Particle.ELECTRIC_SPARK).location(point).count(1).extra(0).receivers(viewers).spawn();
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
