package de.erethon.hecate.mastery;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.*;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.boat.BambooRaft;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import static de.erethon.hecate.mastery.MasteryConfig.Effect;

/** Native horse steering keeps the local rider authoritative over charged jumps. */
enum Steed {
    WYRM("Lantern Wyrm", "Laternenwyrm", Effect.MOUNT, 1, 1, 1.55,
            "Two seats • Faster on roads. Hold sprint after Gallop.",
            "Zwei Plätze • Schneller auf Straßen. Ab Galopp Sprint halten."),
    RAY("Tidewing", "Gezeitenflügel", Effect.MOUNT, 1, 1, 1,
            "Two seats • Call in open water. A friend can board by right-clicking.",
            "Zwei Plätze • Im offenen Wasser rufen. Freunde steigen per Rechtsklick zu."),
    STRIDER("Veilstrider", "Schleierläufer", Effect.GALLOP, .94, 1.08, 2.05,
            "Ravines • Charge a jump, tap sprint and release jump at the edge.",
            "Schluchten • Sprung laden, Sprint antippen und am Rand abspringen."),
    GEODE("Shardback", "Splitterpanzer", Effect.HIGH_LEAP, .85, 1.68, 1.2,
            "Cliffs • Walk up ledges. Hold jump until full, then release to vault cliffs.",
            "Klippen • Stufen hochlaufen. Sprung voll laden und über Klippen springen.");

    static final NamespacedKey MODEL = new NamespacedKey("hecate", "steed");
    final String en, de, hintEn, hintDe;
    final Effect unlock;
    final double pace, lift, sprint;

    Steed(String en, String de, Effect unlock, double pace, double lift, double sprint,
          String hintEn, String hintDe) {
        this.en = en;
        this.de = de;
        this.unlock = unlock;
        this.pace = pace;
        this.lift = lift;
        this.sprint = sprint;
        this.hintEn = hintEn;
        this.hintDe = hintDe;
    }

    double jumpStrength(MasteryConfig.Mount config, boolean leap, int rank) {
        return config.jump() * lift * (this == GEODE && rank == 2 ? 1.12 : 1) * (leap ? 1.45 : 1);
    }

    // The player can sink while using the dialog. Only surface through open water.
    private static boolean surface(org.bukkit.Location pos, int rank) {
        var world = pos.getWorld();
        int y = pos.getBlockY();
        int start = y;
        int x = pos.getBlockX(), z = pos.getBlockZ();
        while (y < world.getMaxHeight() - 3 && world.getBlockAt(x, y, z).getType() == Material.WATER) {
            if (++y - start > (rank >= 1 ? 24 : 16)) return false;
        }
        if (y == start || y >= world.getMaxHeight() - 3) return false;
        for (int bx = (int)Math.floor(pos.getX() - .7); bx <= Math.floor(pos.getX() + .7); bx++) {
            for (int bz = (int)Math.floor(pos.getZ() - .7); bz <= Math.floor(pos.getZ() + .7); bz++) {
                if (!world.isChunkLoaded(bx >> 4, bz >> 4)
                        || world.getBlockAt(bx, y-1, bz).getType() != Material.WATER) return false;
                for (int by = y; by <= y + 2; by++) {
                    if (!world.getBlockAt(bx, by, bz).isPassable()) return false;
                }
            }
        }
        pos.setY(y - .1);
        return true;
    }

    @org.jetbrains.annotations.Nullable Entity spawn(Player player, MasteryConfig.Mount config, boolean leap, String coat, NamespacedKey owner, int rank) {
        var location = player.getLocation();
        location.setPitch(0);
        if (this == RAY) {
            if (!surface(location, rank)) return null;
            return player.getWorld().spawn(location, BambooRaft.class, raft -> {
                tag(raft, player, coat, owner);
                raft.setInvulnerable(true);
            });
        }
        Class<? extends AbstractHorse> type = this == WYRM ? Camel.class : Horse.class;
        return player.getWorld().spawn(location, type, horse -> {
            tag(horse, player, coat, owner);
            horse.setAdult();
            horse.setTamed(true);
            horse.setOwner(player);
            horse.setBreed(false);
            horse.setSilent(true);
            ItemStack saddle = new ItemStack(Material.SADDLE);
            saddle.editMeta(meta -> {
                var equipment = meta.getEquippable();
                equipment.setSlot(org.bukkit.inventory.EquipmentSlot.SADDLE);
                equipment.setModel(null);
                meta.setEquippable(equipment);
            });
            horse.getInventory().setSaddle(saddle);
            horse.getAttribute(Attribute.MOVEMENT_SPEED).setBaseValue(config.speed() * pace);
            if (this == GEODE) horse.getAttribute(Attribute.STEP_HEIGHT).setBaseValue(2.05);
            horse.getAttribute(Attribute.JUMP_STRENGTH).setBaseValue(jumpStrength(config, leap, rank));
        });
    }

    private void tag(Entity entity, Player player, String coat, NamespacedKey owner) {
        entity.setPersistent(false);
        var data = entity.getPersistentDataContainer();
        data.set(new NamespacedKey("erethon", "no_nametag"), PersistentDataType.BOOLEAN, true);
        data.set(owner, PersistentDataType.STRING, player.getUniqueId().toString());
        data.set(MODEL, PersistentDataType.STRING, name());
        data.set(new NamespacedKey("hecate", "steed_coat"), PersistentDataType.STRING, coat);
    }

    static Steed of(Entity horse) {
        String model = horse.getPersistentDataContainer().get(MODEL, PersistentDataType.STRING);
        return model == null ? WYRM : valueOf(model);
    }
}
