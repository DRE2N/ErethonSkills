package de.erethon.spellbook.spells.mob;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.spells.SpellbookBaseSpell;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

import java.util.List;
import java.util.Locale;

/**
 * An attack that any mob can have. Everything about it comes from its file, so that different mobs share it. All
 * distances are in blocks for a mob of the usual size, and grow with it.
 *
 * <p>In the file: {@code castTicks} until it does something, {@code damageType} physical or magical, {@code effects} with
 * their ticks for whoever is hit, {@code sounds} as {@code tick;sound;volume;pitch} and {@code hand} with {@code ahead},
 * {@code right} and {@code up}, from where things leave the mob.
 */
public abstract class MobSpell extends SpellbookBaseSpell {

    protected final int castTicks = data.getInt("castTicks", 10);
    protected final double size = sizeOf(caster);
    private final List<Cue> cues = data.getStringList("sounds").stream().map(Cue::parse).toList();
    private final Vector hand = new Vector(data.getDouble("hand.right"), data.getDouble("hand.up"), data.getDouble("hand.ahead"));

    private record Cue(int tick, String sound, float volume, float pitch) {

        private static Cue parse(String line) {
            String[] parts = line.split(";");
            return new Cue(Integer.parseInt(parts[0]), parts[1], number(parts, 2, 1), number(parts, 3, 1));
        }
    }

    protected MobSpell(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = castTicks;
    }

    private static double sizeOf(LivingEntity caster) {
        AttributeInstance scale = caster.getAttribute(Attribute.SCALE);
        return scale == null ? 1 : scale.getValue();
    }

    private static float number(String[] parts, int index, float usual) {
        return parts.length > index ? Float.parseFloat(parts[index]) : usual;
    }

    @Override
    protected int castTicks() {
        return castTicks;
    }

    @Override
    public boolean onCast() {
        playSounds(0);
        return super.onCast();
    }

    @Override
    protected void onTick() {
        super.onTick();
        playSounds(currentTicks);
    }

    private void playSounds(int tick) {
        for (Cue cue : cues) {
            if (cue.tick() == tick) caster.getWorld().playSound(caster, cue.sound(), SoundCategory.HOSTILE, cue.volume(), cue.pitch());
        }
    }

    /** @param sounds as {@code sound;volume;pitch} */
    protected static void playAt(Location place, List<String> sounds) {
        for (String line : sounds) {
            String[] parts = line.split(";");
            place.getWorld().playSound(place, parts[0], SoundCategory.HOSTILE, number(parts, 1, 1), number(parts, 2, 1));
        }
    }

    /**
     * @param wide      how far they are from the middle at most
     * @param particles as {@code particle;count;speed}. {@code ground} is what lies there, {@code block/stone} are crumbs
     *                  of that block and {@code dust/ff0000} is dust in that colour.
     */
    protected static void burst(Location place, double wide, double high, List<String> particles) {
        for (String line : particles) {
            String[] parts = line.split(";"), kind = parts[0].toLowerCase(Locale.ROOT).split("/");
            Particle particle = switch (kind[0]) {
                case "ground", "block" -> Particle.BLOCK;
                default -> Particle.valueOf(kind[0].toUpperCase(Locale.ROOT));
            };
            Object extra = switch (kind[0]) {
                case "ground" -> ground(place).createBlockData();
                case "block" -> Material.valueOf(kind[1].toUpperCase(Locale.ROOT)).createBlockData();
                case "dust" -> new Particle.DustOptions(Color.fromRGB(Integer.parseInt(kind[1], 16)), 1.2f);
                default -> null;
            };
            place.getWorld().spawnParticle(particle, place, (int) number(parts, 1, 10), wide / 2, high, wide / 2, number(parts, 2, 0), extra);
        }
    }

    private static Material ground(Location place) {
        Block below = place.clone().subtract(0, 0.5, 0).getBlock();
        return below.isSolid() ? below.getType() : Material.DIRT;
    }

    /** Where it looks along the ground. */
    protected Vector facing() {
        double yaw = Math.toRadians(caster.getYaw());
        return new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
    }

    protected Location hand() {
        Vector ahead = facing().multiply(size);
        return caster.getLocation().add(ahead.getX() * hand.getZ() - ahead.getZ() * hand.getX(), hand.getY() * size,
                ahead.getZ() * hand.getZ() + ahead.getX() * hand.getX());
    }

    /** @return whether they lost health */
    protected boolean strike(LivingEntity victim) {
        boolean magical = "magical".equalsIgnoreCase(data.getString("damageType"));
        if (!hit(victim, 1, magical ? Attribute.ADVANTAGE_MAGICAL : Attribute.ADVANTAGE_PHYSICAL, magical ? PDamageType.MAGIC : PDamageType.PHYSICAL)) return false;
        double knockback = data.getDouble("knockback");
        if (knockback > 0) {
            Vector way = caster.getLocation().subtract(victim.getLocation()).toVector();
            victim.knockback(knockback, way.getX(), way.getZ());
        }
        addEffects(victim, data.getConfigurationSection("effects"));
        return true;
    }

    /** @param effects their ids with the ticks they last */
    protected void addEffects(LivingEntity victim, ConfigurationSection effects) {
        if (effects == null) return;
        for (String id : effects.getKeys(false)) {
            EffectData effect = Spellbook.getEffectData(id);
            if (effect != null) victim.addEffect(caster, effect, effects.getInt(id), 1);
        }
    }
}
