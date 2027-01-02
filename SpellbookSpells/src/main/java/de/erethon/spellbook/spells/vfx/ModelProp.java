package de.erethon.spellbook.spells.vfx;

import com.magmaguy.freeminecraftmodels.customentity.ModeledEntity;
import com.magmaguy.freeminecraftmodels.dataconverter.FileModelConverter;
import de.erethon.spellbook.Spellbook;
import org.bukkit.Location;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionfc;

import java.util.function.Supplier;

/** A model of Daedalus that moves but has no body, so that nobody can touch it. Somebody has to tick it. */
public final class ModelProp {

    private static final int FADE_TICKS = 2;

    private final ModeledEntity model;
    private String pose = "idle";
    private int poseIn;

    private ModelProp(ModeledEntity model) {
        this.model = model;
    }

    /** @return null if there is no such model */
    public static @Nullable ModelProp show(@NotNull String id, @NotNull Location place, double size) {
        return show(id, place, size, () -> new ModeledEntity(id, place.clone()));
    }

    static @Nullable ModelProp show(String id, Location place, double size, Supplier<ModeledEntity> maker) {
        if (!FileModelConverter.getConvertedFileModels().containsKey(id)) {
            Spellbook.log("There is no model " + id + ", so it is missing from a fight.");
            return null;
        }
        ModeledEntity model = maker.get();
        model.setTickedByOwner(true);
        model.setIntangible(true);
        model.setScaleModifier(size);
        model.spawn(place.clone());
        model.getSkeleton().getSkeletonWatchers().refresh();
        return new ModelProp(model);
    }

    /** It stays like this from now on, for example "open" or "left". */
    public void pose(@NotNull String animation) {
        pose = animation;
        poseIn = 0;
        if (model.hasAnimation(animation)) model.getAnimationComponent().playAnimation(animation, true, FADE_TICKS);
    }

    /**
     * Moves once.
     *
     * @param ticks length of the animation
     * @param then  the pose in which it stays afterwards
     */
    public void play(@NotNull String animation, int ticks, @NotNull String then) {
        pose = then;
        poseIn = ticks;
        if (model.hasAnimation(animation)) model.getAnimationComponent().playAnimation(animation, false, FADE_TICKS);
    }

    /** Moves once as soon as it is there, without anything it could fade from. */
    public void begin(@NotNull String animation) {
        if (model.hasAnimation(animation)) model.getAnimationComponent().playAnimation(animation, false, 0);
    }

    public void resize(double size) {
        model.setScaleModifier(size);
    }

    /** Takes a part of it away, together with everything that hangs on it. */
    public void hide(@NotNull String bone) {
        model.hideBones(bone::equals);
    }

    public void show(@NotNull String bone) {
        model.showBones(bone::equals);
    }

    /** Leaves nothing of it but this part. */
    public void showOnly(@NotNull String bone) {
        model.showOnly(bone::equals);
    }

    public void move(@NotNull Location place) {
        model.setSpawnLocation(place.clone());
    }

    void showItem(String bone, @Nullable ItemStack item, double size) {
        model.showItem(bone::equals, item, size);
    }

    /** Turns it freely from now on, in place of the yaw of its place. */
    void turn(Quaternionfc rotation) {
        model.setRotation(rotation);
    }

    public @NotNull Location place() {
        return model.getSpawnLocation();
    }

    /** @return whether it is still there */
    public boolean tick() {
        if (model.isRemoved()) return false;
        model.tick();
        if (poseIn > 0 && --poseIn == 0) pose(pose);
        return true;
    }

    public void remove() {
        model.removeModel();
    }

    /** Goes away with its animation for that, if it has one. Nobody has to tick it any longer. */
    public void end() {
        if (model.isRemoved()) return;
        if (!model.hasAnimation("death")) {
            remove();
            return;
        }
        model.setTickedByOwner(false);
        model.removeWithDeathAnimation();
    }
}
