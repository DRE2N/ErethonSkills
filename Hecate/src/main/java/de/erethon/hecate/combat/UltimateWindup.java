package de.erethon.hecate.combat;

import de.erethon.hecate.Hecate;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphStyle;
import de.erethon.spellbook.spells.vfx.FlatSign;
import de.erethon.spellbook.spells.vfx.PlainParticles;
import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.utils.SpellbookFeedback;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * The windup every ultimate goes through: a sound everyone nearby hears and a ring that closes in
 * around the caster with sparks rising from it. Hard crowd control during the windup cancels the ultimate.
 */
public final class UltimateWindup extends BukkitRunnable {

    /** What others recognize the ultimate of a discipline by, before it strikes. */
    private record Omen(String shape, String sound) {
    }

    private static final Map<String, Omen> OMENS = Map.of(
            "bladeweaver", new Omen("demon", "call"),
            "vanguard", new Omen("axe", "roar"),
            "swordstorm", new Omen("fan", "draw"),
            "guardian", new Omen("shield", "raise"),
            "inquisitor", new Omen("judgement_3", "toll"),
            "hierophant", new Omen("flame", "gather"),
            "cutthroat", new Omen("prey_3", "windup"),
            "shadow", new Omen("souls_6", "fade"),
            "sharpshooter", new Omen("reticle_full", "ready"));

    private final Player player;
    /** Whether allies see the windup as clearly as enemies do. */
    private final boolean forAllies;
    private final UltimateConfig config;
    private final BooleanSupplier stillInCombat;
    private final Runnable onFire;
    private final Runnable onEnd;
    private int tick;
    private Telegraph ring;
    private FlatSign sign;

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
            Class<?> type = SkillLook.typeOf(skill);
            String discipline = type == null ? "" : type.getPackageName().substring(type.getPackageName().lastIndexOf('.') + 1);
            Omen omen = OMENS.get(discipline);
            if (omen != null) {
                windup.sign = FlatSign.carry(new SkillLook(player, windup.forAllies, true), player, discipline, omen.shape(), 1.1f, 0.9,
                        config.getWindupTicks() + 2, () -> true);
                SkillSound.play(player, discipline + "/" + omen.sound(), 1.4f, 0.9f);
            }
            TelegraphStyle style = type == null ? TelegraphStyle.HOLY : TelegraphStyle.of(type);
            windup.ring = Telegraph.circle(location, 1.6).by(player).style(style)
                    .color(Color.fromRGB(style.primary()), Color.fromRGB(style.secondary())).gather().shared(windup.forAllies)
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
            SpellbookFeedback.send(player, "<lang:hecate.combat.ultimate_interrupted>");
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
        // All others see the ring.
        PlainParticles.show(player, center, viewer -> {
            if (!forAllies && Spellbook.isAlly(player, viewer)) return;
            for (int i = 0; i < 4; i++) {
                double angle = (Math.PI * 2 / 4) * i + tick * 0.3;
                viewer.spawnParticle(Particle.ELECTRIC_SPARK, center.clone().add(Math.cos(angle) * radius, 0.1 + progress * 1.8, Math.sin(angle) * radius), 1, 0, 0, 0, 0);
            }
        });
        tick++;
    }

    private void finish() {
        cancel();
        if (ring != null) ring.close();
        if (sign != null) sign.end();
        onEnd.run();
    }
}
