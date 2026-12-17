package de.erethon.hecate.mastery;

import de.erethon.hecate.Hecate;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Grapple anchors and no-fly areas. The team sets them up in the world with /h places. */
public final class TravelPlaces {

    /** A block that players can hook onto. */
    public record Anchor(@NotNull String world, int x, int y, int z) {
        public @NotNull Location center(@NotNull World in) {
            return new Location(in, x + 0.5, y + 0.5, z + 0.5);
        }

        public boolean isAt(@NotNull Block block) {
            return block.getX() == x && block.getY() == y && block.getZ() == z && block.getWorld().getName().equals(world);
        }
    }

    /** A sphere in which nobody can glide or use the wind step. */
    public record NoFlyArea(@NotNull String name, @NotNull String world, double x, double y, double z, double radius) {
        public boolean contains(@NotNull String in, double px, double py, double pz) {
            double dx = px - x, dy = py - y, dz = pz - z;
            return in.equals(world) && dx * dx + dy * dy + dz * dz <= radius * radius;
        }
    }

    private final File file;
    private final List<Anchor> anchors = new ArrayList<>();
    private final List<NoFlyArea> noFly = new ArrayList<>();

    public TravelPlaces(@NotNull File file) {
        this.file = file;
        load();
    }

    public void load() {
        anchors.clear();
        noFly.clear();
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        for (String entry : yaml.getStringList("anchors")) {
            String[] parts = entry.split(",");
            try {
                anchors.add(new Anchor(parts[0], Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3])));
            } catch (RuntimeException e) {
                Hecate.log("travelPlaces.yml: cannot read anchor '" + entry + "'.");
            }
        }
        ConfigurationSection areas = yaml.getConfigurationSection("noFly");
        if (areas == null) {
            return;
        }
        for (String name : areas.getKeys(false)) {
            ConfigurationSection area = areas.getConfigurationSection(name);
            if (area != null) {
                noFly.add(new NoFlyArea(name, area.getString("world", ""), area.getDouble("x"), area.getDouble("y"),
                        area.getDouble("z"), area.getDouble("radius")));
            }
        }
    }

    private void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("anchors", anchors.stream().map(a -> a.world() + "," + a.x() + "," + a.y() + "," + a.z()).toList());
        for (NoFlyArea area : noFly) {
            ConfigurationSection section = yaml.createSection("noFly." + area.name());
            section.set("world", area.world());
            section.set("x", area.x());
            section.set("y", area.y());
            section.set("z", area.z());
            section.set("radius", area.radius());
        }
        try {
            yaml.save(file);
        } catch (IOException e) {
            Hecate.log("Could not save travelPlaces.yml: " + e.getMessage());
        }
    }

    public @NotNull List<Anchor> anchors() {
        return anchors;
    }

    public @NotNull List<NoFlyArea> noFly() {
        return noFly;
    }

    /** @return false if the block already is an anchor */
    public boolean addAnchor(@NotNull Block block) {
        if (anchors.stream().anyMatch(anchor -> anchor.isAt(block))) {
            return false;
        }
        anchors.add(new Anchor(block.getWorld().getName(), block.getX(), block.getY(), block.getZ()));
        save();
        return true;
    }

    public boolean removeAnchor(@NotNull Block block) {
        boolean removed = anchors.removeIf(anchor -> anchor.isAt(block));
        if (removed) {
            save();
        }
        return removed;
    }

    /** Adds an area, or moves the one with the same name. */
    public void setNoFly(@NotNull String name, @NotNull Location center, double radius) {
        noFly.removeIf(area -> area.name().equals(name));
        noFly.add(new NoFlyArea(name, center.getWorld().getName(), center.getX(), center.getY(), center.getZ(), radius));
        save();
    }

    public boolean removeNoFly(@NotNull String name) {
        boolean removed = noFly.removeIf(area -> area.name().equals(name));
        if (removed) {
            save();
        }
        return removed;
    }

    public @Nullable NoFlyArea noFlyAt(@NotNull Location location) {
        for (NoFlyArea area : noFly) {
            if (area.contains(location.getWorld().getName(), location.getX(), location.getY(), location.getZ())) {
                return area;
            }
        }
        return null;
    }
}
