package de.erethon.spellbook.spells.vfx;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.erethon.spellbook.Spellbook;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Data-driven, per-skill display effects in the air. Anything on the ground is a
 * {@link de.erethon.spellbook.aoe.telegraph.Telegraph}. A skill without a motion has no
 * cast scene, only art for {@link #accent}.
 */
public final class SkillSignatureVfx {

    private static final String PREFIX = "de.erethon.spellbook.spells.";
    // A signature is the skill's primary visual, not a small accent over legacy VFX.
    private static final float SCENE_SCALE = 2.0f;
    private static final int ART_FRAMES = 8;
    private static final int WHIRL_BLADES = 3;
    private static final int SWING_TICKS = 6;
    private static final int SWING_IMAGES = 3;
    /** The client needs two ticks to move or resize a display, plus one in case a packet is late. */
    private static final int SETTLE_TICKS = 3;
    private static final int ASSEMBLE_TICKS = 8;
    /** Brings an effect at a creature in front of its body. Billboards face the viewer, so this works for everyone. */
    private static final float IN_FRONT = 0.75f;
    /** Effects whose art shows a blade from corner to corner, without their frame. */
    private static final Set<String> BLADES = new HashSet<>();
    private static final Map<String, Signature> SIGNATURES = load();

    private SkillSignatureVfx() {
    }

    public static int count() {
        return SIGNATURES.size();
    }

    static boolean isBlade(String effectId) {
        int frame = effectId.lastIndexOf("_f");
        return BLADES.contains(frame < 0 ? effectId : effectId.substring(0, frame));
    }

    /** Reuses the skill's painted art for a delayed impact or a gameplay cue. */
    public static void accent(SkillLook look, Location location, Class<?> spellClass, String layer,
                              float scale, int ticks) {
        accent(look, location, spellClass, layer, scale, ticks, null);
    }

    /** A moving afterimage can carry its direction without changing stationary impact art. */
    public static void accent(SkillLook look, Location location, Class<?> spellClass, String layer,
                              float scale, int ticks, Vector direction) {
        String name = spellClass.getName();
        if (!name.startsWith(PREFIX) || location.getWorld() == null) return;
        Signature signature = SIGNATURES.get(name.substring(PREFIX.length()));
        if (signature == null) return;
        String suffix = switch (layer) {
            case "main" -> "";
            case "lead" -> "_lead";
            case "wake" -> "_wake";
            default -> throw new IllegalArgumentException("Unknown signature layer " + layer);
        };
        String asset = signature.effectId() + suffix;
        List<ItemDisplay> displays = new ArrayList<>(2);
        List<Quaternionf> rotations = new ArrayList<>(2);
        Vector3f offset = new Vector3f();
        if (direction == null) {
            // The same picture over and over looks like a particle, so every one is turned a little.
            rotations.add(new Quaternionf().rotateZ((float) Math.toRadians(ThreadLocalRandom.current().nextDouble(-20, 20))));
            displays.add(SkillVfx.extra(SkillVfx.billboard(look, location, asset + "_f0", 0.01f)));
            offset.z = IN_FRONT;
        } else {
            for (Quaternionf rotation : List.of(SkillVfx.upright(direction, 0), SkillVfx.lying(direction, 0))) {
                rotations.add(rotation.mul(SkillVfx.artRotation(asset)));
                displays.add(SkillVfx.extra(SkillVfx.plane(look, location, asset + "_f0", 0.01f, Display.Billboard.FIXED, rotations.getLast())));
            }
        }
        int lifetime = Math.max(2, ticks);
        new BukkitRunnable() {
            private int age;
            private int shownFrame;

            @Override
            public void run() {
                if (age >= lifetime || !displays.getFirst().isValid()) {
                    displays.forEach(ItemDisplay::remove);
                    cancel();
                    return;
                }
                int frame = Math.min(ART_FRAMES - 1, age * ART_FRAMES / lifetime);
                float size = Math.max(0.01f, scale * burst(age / (float) lifetime));
                // An item is sent again whenever it is set, even if it is the same
                boolean nextFrame = frame != shownFrame;
                shownFrame = frame;
                for (int i = 0; i < displays.size(); i++) {
                    if (nextFrame) displays.get(i).setItemStack(SkillVfx.item(asset + "_f" + frame));
                    displays.get(i).setTransformation(new Transformation(offset, rotations.get(i),
                            new Vector3f(size), new Quaternionf()));
                }
                age++;
            }
        }.runTaskTimer(Spellbook.getInstance().getImplementer(), 0L, 1L);
    }

    /** Snaps open past its size, settles, and collapses at the very end. */
    static float burst(float progress) {
        if (progress < 0.18f) return 0.45f + 0.75f * (progress / 0.18f);
        if (progress < 0.35f) return 1.2f - 0.2f * ((progress - 0.18f) / 0.17f);
        if (progress < 0.85f) return 1f + 0.1f * ((progress - 0.35f) / 0.5f);
        return 1.1f * (1f - (progress - 0.85f) / 0.15f);
    }

    /**
     * Blades that fly around a creature and stay with it.
     *
     * @param radius how far they reach, in blocks
     */
    public static void whirl(SkillLook look, LivingEntity center, Class<?> spellClass, double radius, int ticks) {
        Signature signature = signature(spellClass);
        if (signature == null) return;
        List<ItemDisplay> blades = new ArrayList<>(WHIRL_BLADES);
        for (int i = 0; i < WHIRL_BLADES; i++) {
            blades.add(SkillVfx.plane(look, center.getLocation().add(0, 1, 0), signature.effectId() + "_f3", 0.01f,
                    Display.Billboard.FIXED, new Quaternionf()));
        }
        new BukkitRunnable() {
            private int age;

            @Override
            public void run() {
                if (age >= ticks || !center.isValid() || center.isDead()) {
                    blades.forEach(ItemDisplay::remove);
                    cancel();
                    return;
                }
                float opened = Math.min(1f, (age + 1) / 4f) * Math.min(1f, (ticks - age) / 3f);
                for (int i = 0; i < blades.size(); i++) {
                    float turn = age * -52f + i * 360f / WHIRL_BLADES;
                    // Every blade has a height and a slope of its own, which gives the whirl depth.
                    Quaternionf rotation = new Quaternionf().rotateY((float) Math.toRadians(turn))
                            .rotateX((float) Math.toRadians(-90 + (i - 1) * 13));
                    ItemDisplay blade = blades.get(i);
                    SkillVfx.move(blade, center.getLocation().add(0, 0.55 + i * 0.42, 0));
                    blade.setTransformation(new Transformation(new Vector3f(), rotation,
                            new Vector3f(Math.max(0.01f, (float) radius * 2.1f * (1f - 0.12f * i) * opened)), new Quaternionf()));
                }
                age++;
            }
        }.runTaskTimer(Spellbook.getInstance().getImplementer(), 0L, 1L);
    }

    /** One sweep of the painted weapon through the air in front of the caster, followed by two afterimages. */
    private static void swing(SkillLook look, LivingEntity caster, Signature signature, Vector forward, Vector right) {
        String asset = signature.effectId() + signature.swing();
        boolean blade = isBlade(asset);
        double hand = ThreadLocalRandom.current().nextBoolean() ? 1 : -1;
        Vector side = signature.upright()
                ? right.clone().multiply(0.55 * hand).add(new Vector(0, 0.85, 0)).normalize()
                : right.clone().multiply(hand).add(new Vector(0, 0.28, 0)).normalize();
        List<ItemDisplay> images = new ArrayList<>(SWING_IMAGES);
        for (int i = 0; i < SWING_IMAGES; i++) {
            ItemDisplay image = SkillVfx.plane(look, caster.getLocation().add(0, 1.1, 0), asset + "_f" + (3 + i), 0.01f,
                    Display.Billboard.FIXED, new Quaternionf());
            images.add(i == 0 ? image : SkillVfx.extra(image));
        }
        new BukkitRunnable() {
            private int age;

            @Override
            public void run() {
                if (age >= SWING_TICKS + SWING_IMAGES + 2 || !caster.isValid()) {
                    images.forEach(ItemDisplay::remove);
                    cancel();
                    return;
                }
                Location middle = caster.getLocation().add(0, 1.1, 0);
                for (int i = 0; i < images.size(); i++) {
                    float progress = Math.clamp((age - i) / (float) SWING_TICKS, 0f, 1f);
                    double angle = Math.toRadians(-110 + 220 * sweep(progress));
                    Vector out = forward.clone().multiply(Math.cos(angle)).add(side.clone().multiply(Math.sin(angle)));
                    Vector along = forward.clone().multiply(-Math.sin(angle)).add(side.clone().multiply(Math.cos(angle)));
                    float size = signature.scale() * (blade ? 1f : 1.25f) * (1f - 0.1f * i);
                    boolean gone = age < i || age > SWING_TICKS + 1 + i;
                    ItemDisplay image = images.get(i);
                    SkillVfx.move(image, blade ? middle.clone().add(out.clone().multiply(0.5 + size * 0.42)) : middle);
                    image.setTransformation(new Transformation(new Vector3f(), facing(out, along).mul(SkillVfx.artRotation(asset)),
                            new Vector3f(gone ? 0.01f : size), new Quaternionf()));
                }
                age++;
            }
        }.runTaskTimer(Spellbook.getInstance().getImplementer(), 0L, 1L);
    }

    /** Slow at the start, fastest in the middle of the blow. */
    static float sweep(float progress) {
        return progress * progress * (3f - 2f * progress);
    }

    /** The rotation that turns +X to the first and +Y to the second of two directions at right angles. */
    static Quaternionf facing(Vector x, Vector y) {
        Vector3f right = x.toVector3f().normalize(), up = y.toVector3f().normalize();
        return new Quaternionf().setFromNormalized(new Matrix3f(right, up, new Vector3f(right).cross(up)));
    }

    private static Signature signature(Class<?> spellClass) {
        String name = spellClass.getName();
        return name.startsWith(PREFIX) ? SIGNATURES.get(name.substring(PREFIX.length())) : null;
    }

    public static void cast(SkillLook look, LivingEntity caster, LivingEntity target, Class<?> spellClass) {
        if (!SkillVfx.availableTo(caster)) return;
        String className = spellClass.getName();
        if (!className.startsWith(PREFIX)) return;
        Signature signature = SIGNATURES.get(className.substring(PREFIX.length()));
        if (signature == null || signature.profile() == null) return;
        Profile profile = signature.profile();
        Vector forward = caster.getLocation().getDirection().setY(0);
        if (forward.lengthSquared() < 0.0001) forward = new Vector(0, 0, 1);
        forward.normalize();
        Vector right = new Vector(-forward.getZ(), 0, forward.getX());
        Location origin = anchor(caster, target, forward, profile.anchor());
        origin.setRotation(0, 0);
        if (signature.swing() != null) {
            swing(look, caster, signature, forward, right);
            // The weapon itself is the scene, emblems keep their place in front of the caster.
            if (signature.swing().isEmpty()) return;
        }
        Location initial = position(origin, right, forward, profile.frames().getFirst());
        ItemDisplay display = sceneLayer(look, initial, signature.effectId() + "_f0", 0.05f, profile, forward);
        ItemDisplay lead = SkillVfx.extra(sceneLayer(look, initial, signature.effectId() + "_lead_f0", 0.01f, profile, forward));
        ItemDisplay twin = profile.directional() ? SkillVfx.plane(look, initial, signature.effectId() + "_f0", 0.01f,
                Display.Billboard.FIXED, SkillVfx.lying(forward, 0)) : null;
        List<ItemDisplay> fragments = new ArrayList<>(signature.assemble() ? 4 : 0);
        if (signature.assemble()) {
            for (int quadrant = 0; quadrant < 4; quadrant++) {
                String asset = signature.effectId() + "_q" + quadrant + "_f0";
                fragments.add(SkillVfx.extra(sceneLayer(look, initial, asset, 0.05f, profile, forward)));
            }
        }
        if (profile.frames().getLast().tick() < 1) {
            display.remove();
            lead.remove();
            if (twin != null) twin.remove();
            fragments.forEach(ItemDisplay::remove);
            return;
        }
        Location base = origin;
        Vector castRight = right;
        Vector castForward = forward;
        new BukkitRunnable() {
            private int age;
            private int shownFrame;
            /** Only there from shortly before the strike on. Until then it would be too small to see. */
            private ItemDisplay wake;

            @Override
            public void run() {
                if (!display.isValid() || age > profile.frames().getLast().tick()) {
                    display.remove();
                    lead.remove();
                    if (wake != null) wake.remove();
                    if (twin != null) twin.remove();
                    fragments.forEach(ItemDisplay::remove);
                    cancel();
                    return;
                }
                Frame frame = interpolate(profile.frames(), age);
                Location next = position(base, castRight, castForward, frame);
                int artFrame = Math.min(ART_FRAMES - 1,
                        age * ART_FRAMES / Math.max(1, profile.frames().getLast().tick()));
                // An item is sent again whenever it is set, even if it is the same
                boolean nextArt = artFrame != shownFrame;
                shownFrame = artFrame;
                float size = age < ASSEMBLE_TICKS && signature.assemble()
                        ? 0.01f : Math.max(0.01f, signature.scale() * frame.size());
                Quaternionf rotation = sceneRotation(profile, castForward, frame.roll(), signature.effectId());
                if (nextArt) {
                    display.setItemStack(SkillVfx.item(signature.effectId() + "_f" + artFrame));
                    if (twin != null) twin.setItemStack(SkillVfx.item(signature.effectId() + "_f" + artFrame));
                }
                if (!signature.assemble() || age >= ASSEMBLE_TICKS - SETTLE_TICKS) {
                    SkillVfx.move(display, next);
                    display.setTransformation(new Transformation(sceneOffset(profile), rotation,
                            new Vector3f(size), new Quaternionf()));
                }
                if (twin != null) {
                    SkillVfx.move(twin, next);
                    twin.setTransformation(new Transformation(new Vector3f(), SkillVfx.lying(castForward, frame.roll() * 0.4f)
                            .mul(SkillVfx.artRotation(signature.effectId())), new Vector3f(size), new Quaternionf()));
                }
                int windupEnd = profile.frames().get(1).tick();
                int lastTick = profile.frames().getLast().tick();
                float windup = Math.min(1f, age / (float) windupEnd);
                Location leadPosition = initial.clone().add(next.toVector()
                        .subtract(initial.toVector()).multiply(windup * 0.3));
                leadPosition.add(castRight.clone().multiply(-signature.scale() * 0.22 * (1f - windup)));
                float leadSize = age >= windupEnd ? 0.01f
                        : signature.scale() * (0.28f + 0.46f * windup) * (1f - windup);
                if (age < windupEnd + SETTLE_TICKS) {
                    if (nextArt) lead.setItemStack(SkillVfx.item(signature.effectId() + "_lead_f" + artFrame));
                    transformLayer(lead, leadPosition, Math.max(0.01f, leadSize),
                            profile, castForward, frame.roll() - 32f + windup * 65f, signature.effectId() + "_lead");
                } else {
                    lead.remove();
                }

                float aftermath = Math.max(0f, (age - windupEnd) / (float) (lastTick - windupEnd));
                Location wakePosition = next.clone().add(castForward.clone().multiply(-0.36));
                wakePosition.add(castRight.clone().multiply(signature.scale() * 0.18 * aftermath));
                float wakeSize = age < windupEnd ? 0.01f
                        : signature.scale() * frame.size()
                        * (0.32f + 0.48f * (float) Math.sin(Math.PI * aftermath));
                if (wake == null && age >= windupEnd - SETTLE_TICKS) {
                    wake = SkillVfx.extra(sceneLayer(look, wakePosition, signature.effectId() + "_wake_f" + artFrame, 0.01f, profile, castForward));
                } else if (wake != null && nextArt) {
                    wake.setItemStack(SkillVfx.item(signature.effectId() + "_wake_f" + artFrame));
                }
                if (wake != null) {
                    transformLayer(wake, wakePosition, Math.max(0.01f, wakeSize),
                            profile, castForward, frame.roll() + 28f - aftermath * 48f, signature.effectId() + "_wake");
                }
                for (int quadrant = 0; quadrant < fragments.size(); quadrant++) {
                    ItemDisplay fragment = fragments.get(quadrant);
                    if (age >= ASSEMBLE_TICKS) {
                        fragment.remove();
                        continue;
                    }
                    if (nextArt) {
                        fragment.setItemStack(SkillVfx.item(signature.effectId() + "_q" + quadrant
                                + "_f" + artFrame));
                    }
                    double offset = signature.scale() * 0.45 * (1.0 - age / 8.0);
                    double side = (quadrant % 2 == 0 ? -offset : offset);
                    double other = (quadrant < 2 ? -offset : offset);
                    Location fragmentPosition = next.clone().add(castRight.clone().multiply(side));
                    fragmentPosition.add(0, other, 0);
                    SkillVfx.move(fragment, fragmentPosition);
                    float fragmentSize = Math.max(0.01f, signature.scale() * frame.size());
                    fragment.setTransformation(new Transformation(sceneOffset(profile), rotation,
                            new Vector3f(fragmentSize), new Quaternionf()));
                }
                age++;
            }
        }.runTaskTimer(Spellbook.getInstance().getImplementer(), 0L, 1L);
    }

    private static ItemDisplay sceneLayer(SkillLook look, Location location, String asset, float scale,
                                          Profile profile, Vector forward) {
        if (profile.directional()) return SkillVfx.projectile(look, location, forward, asset, scale);
        if (profile.flat()) return SkillVfx.plane(look, location, asset, scale, Display.Billboard.FIXED,
                sceneRotation(profile, forward, 0, asset));
        return SkillVfx.billboard(look, location, asset, scale);
    }

    private static Quaternionf sceneRotation(Profile profile, Vector forward, float roll, String asset) {
        if (profile.directional()) return SkillVfx.upright(forward, roll).mul(SkillVfx.artRotation(asset));
        // Around the caster a billboard would stand right in their view, so it lies around them instead.
        if (profile.flat()) return new Quaternionf().rotateX((float) Math.toRadians(-90)).rotateZ((float) Math.toRadians(roll));
        return new Quaternionf().rotateZ((float) Math.toRadians(roll));
    }

    private static Vector3f sceneOffset(Profile profile) {
        return new Vector3f(0, 0, profile.anchor().startsWith("target") ? IN_FRONT : 0);
    }

    private static void transformLayer(ItemDisplay display, Location location, float size,
                                       Profile profile, Vector forward, float roll, String asset) {
        SkillVfx.move(display, location);
        display.setTransformation(new Transformation(sceneOffset(profile), sceneRotation(profile, forward, roll, asset),
                new Vector3f(size), new Quaternionf()));
    }

    private static Location anchor(LivingEntity caster, LivingEntity target, Vector forward,
                                   String kind) {
        Location casterLocation = caster.getLocation();
        return switch (kind) {
            case "target", "target_ground" -> target == null
                    ? casterLocation.add(forward.clone().multiply(4.0)) : target.getLocation();
            case "behind" -> casterLocation.add(forward.clone().multiply(-0.9));
            case "caster", "forward", "ground" -> casterLocation;
            default -> throw new IllegalArgumentException("Unknown VFX anchor " + kind);
        };
    }

    private static Location position(Location anchor, Vector right, Vector forward, Frame frame) {
        return anchor.clone().add(right.clone().multiply(frame.side()))
                .add(forward.clone().multiply(frame.forward()))
                .add(0, frame.up(), 0);
    }

    private static Frame interpolate(List<Frame> frames, int age) {
        for (int i = 1; i < frames.size(); i++) {
            Frame end = frames.get(i);
            if (age > end.tick()) continue;
            Frame start = frames.get(i - 1);
            float linear = (age - start.tick()) / (float) (end.tick() - start.tick());
            boolean first = i == 1, last = i == frames.size() - 1;
            // It gathers slowly, strikes at once and stays at full size until it is gone.
            float fraction = first ? linear * linear : last ? linear : 1f - (1f - linear) * (1f - linear) * (1f - linear);
            float fading = last ? linear * linear * linear * linear : fraction;
            return new Frame(age,
                    mix(start.size(), end.size(), fading),
                    mix(start.side(), end.side(), fraction),
                    mix(start.up(), end.up(), fraction),
                    mix(start.forward(), end.forward(), fraction),
                    mix(start.roll(), end.roll(), fraction));
        }
        return frames.getLast();
    }

    private static float mix(float from, float to, float fraction) {
        return from + (to - from) * fraction;
    }

    private static String suffix(String layer) {
        return "main".equals(layer) ? "" : "_" + layer;
    }

    private static Map<String, Signature> load() {
        InputStream stream = SkillSignatureVfx.class.getClassLoader()
                .getResourceAsStream("skill-vfx-signatures.json");
        if (stream == null) throw new IllegalStateException("Missing skill-vfx-signatures.json");
        try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
            Map<String, Profile> profiles = new HashMap<>();
            for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject("motions").entrySet()) {
                JsonObject definition = entry.getValue().getAsJsonObject();
                List<Frame> frames = new ArrayList<>();
                for (JsonElement element : definition.getAsJsonArray("frames")) {
                    JsonArray values = element.getAsJsonArray();
                    frames.add(new Frame(values.get(0).getAsInt(), values.get(1).getAsFloat(),
                            values.get(2).getAsFloat(), values.get(3).getAsFloat(),
                            values.get(4).getAsFloat(), values.get(5).getAsFloat()));
                }
                if (frames.size() < 2) throw new IllegalStateException("Too few frames: " + entry.getKey());
                boolean directional = definition.has("directional") && definition.get("directional").getAsBoolean();
                profiles.put(entry.getKey(), new Profile(definition.get("anchor").getAsString(),
                        directional,
                        definition.has("flat") && definition.get("flat").getAsBoolean(),
                        definition.has("assemble") && definition.get("assemble").getAsBoolean(),
                        List.copyOf(frames)));
            }
            Map<String, Signature> signatures = new HashMap<>();
            for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject("skills").entrySet()) {
                JsonObject definition = entry.getValue().getAsJsonObject();
                String effectId = "sig_" + entry.getKey().toLowerCase().replace('.', '_');
                if (definition.has("blades")) {
                    for (JsonElement layer : definition.getAsJsonArray("blades")) BLADES.add(effectId + suffix(layer.getAsString()));
                }
                if (!definition.has("motion")) {
                    signatures.put(entry.getKey(), new Signature(effectId, 0f, null, false, null, false));
                    continue;
                }
                Profile profile = profiles.get(definition.get("motion").getAsString());
                if (profile == null) throw new IllegalStateException("Missing VFX motion: " + entry.getKey());
                boolean assemble = definition.has("assemble")
                        ? definition.get("assemble").getAsBoolean() : profile.assemble();
                signatures.put(entry.getKey(), new Signature(effectId,
                        definition.get("scale").getAsFloat() * SCENE_SCALE, profile, assemble,
                        definition.has("swing") ? suffix(definition.get("swing").getAsString()) : null,
                        definition.has("upright") && definition.get("upright").getAsBoolean()));
            }
            return Map.copyOf(signatures);
        } catch (Exception exception) {
            throw new IllegalStateException("Invalid skill VFX signatures", exception);
        }
    }

    private record Frame(int tick, float size, float side, float up, float forward, float roll) {
    }

    private record Profile(String anchor, boolean directional, boolean flat,
                           boolean assemble, List<Frame> frames) {
    }

    /** @param swing the layer that swings around the caster, null for none */
    private record Signature(String effectId, float scale, Profile profile, boolean assemble, String swing, boolean upright) {
    }
}
