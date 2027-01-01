package de.erethon.spellbook.spells.mob;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.spells.SpellbookBaseSpell;
import de.erethon.spellbook.spells.vfx.BlockBurst;
import de.erethon.spellbook.spells.vfx.PaintedParticles;
import de.erethon.spellbook.spells.vfx.PlainParticles;
import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.spellbook.spells.vfx.SkillModel;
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
import org.bukkit.entity.Player;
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
        tickInterval = 0; // Every tick. Otherwise whatever is set for an odd tick never happens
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

    /** One line of particles from the file. */
    private record Puff(Particle particle, int count, double speed, Material block, Color color) {

        private static Puff parse(String line, Location place) {
            String[] parts = line.split(";"), kind = parts[0].toLowerCase(Locale.ROOT).split("/");
            Material block = switch (kind[0]) {
                case "ground" -> ground(place);
                case "block" -> Material.valueOf(kind[1].toUpperCase(Locale.ROOT));
                default -> null;
            };
            return new Puff(block != null ? Particle.BLOCK : Particle.valueOf(kind[0].toUpperCase(Locale.ROOT)), (int) number(parts, 1, 10),
                    number(parts, 2, 0), block, kind[0].equals("dust") ? Color.fromRGB(Integer.parseInt(kind[1], 16)) : null);
        }

        private void send(Player viewer, Location place, double wide, double high) {
            Object extra = block != null ? block.createBlockData() : color != null ? new Particle.DustOptions(color, 1.2f) : null;
            viewer.spawnParticle(particle, place, count, wide / 2, high, wide / 2, speed, extra);
        }
    }

    /**
     * Those with the resource pack see models that come close to the particles.
     *
     * @param wide      how far they are from the middle at most
     * @param particles as {@code particle;count;speed}. {@code ground} is what lies there, {@code block/stone} are crumbs
     *                  of that block and {@code dust/ff0000} is dust in that colour.
     */
    protected void burst(Location place, double wide, double high, List<String> particles) {
        for (String line : particles) {
            Puff puff = Puff.parse(line, place);
            if (puff.block() != null) {
                BlockBurst.show(caster, place, puff.block(), puff.count(), wide / 2, high);
                continue;
            }
            PlainParticles.show(caster, place, viewer -> puff.send(viewer, place, wide, high));
            PaintedParticles.show(caster, place, puff.particle(), puff.color(), puff.count(), wide / 2);
        }
    }

    /** The same particles along a line. Those with the resource pack see one ray in the colours of the first of them. */
    protected void ray(Location from, Location to, List<String> particles) {
        if (particles.isEmpty()) return;
        List<Puff> puffs = particles.stream().map(line -> Puff.parse(line, from)).toList();
        Vector way = to.toVector().subtract(from.toVector());
        int steps = Math.max(1, (int) Math.ceil(way.length() * 2));
        PlainParticles.show(caster, from, viewer -> {
            for (int i = 0; i <= steps; i++) {
                Location place = from.clone().add(way.clone().multiply((double) i / steps));
                for (Puff puff : puffs) puff.send(viewer, place, 0.1, 0.05);
            }
        });
        String theme = PaintedParticles.theme(puffs.getFirst().particle());
        SkillModel.flash(SkillLook.painted(caster), from, to.toVector(), theme == null ? "guardian" : theme, "beam_glow", 0.45f, 9);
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
