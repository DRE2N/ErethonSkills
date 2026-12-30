package de.erethon.hecate.data;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class PlayerDataFormatTest {

    private static CompoundTag player() {
        CompoundTag item = new CompoundTag();
        item.putByte("Slot", (byte) 12);
        item.putString("id", "minecraft:paper");
        item.putInt("count", 3);
        ListTag inventory = new ListTag();
        inventory.add(item);
        CompoundTag player = new CompoundTag();
        player.put("Inventory", inventory);
        player.putString("HecateHotbar", "empty;äöü;".repeat(200));
        player.putDouble("Health", 17.5);
        return player;
    }

    @Test
    void dataPackedLaterReadsLikeAPlayerFile() throws Exception {
        byte[] stored = HCharacter.compress(HCharacter.toBytes(player()));
        try (ByteArrayInputStream input = new ByteArrayInputStream(stored)) {
            assertEquals(player(), NbtIo.readCompressed(input, NbtAccounter.create(1024 * 1024)));
        }
    }

    @Test
    void theFormatInTheDatabaseStaysTheSame() throws Exception {
        ByteArrayOutputStream before = new ByteArrayOutputStream();
        NbtIo.writeCompressed(player(), before);
        assertArrayEquals(before.toByteArray(), HCharacter.compress(HCharacter.toBytes(player())));
    }
}
