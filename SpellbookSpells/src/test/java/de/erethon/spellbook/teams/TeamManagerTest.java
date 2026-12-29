package de.erethon.spellbook.teams;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TeamManagerTest {

    private static <T extends LivingEntity> T entity(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> null));
    }

    @Test
    void onlyPlayersOfOneGroupAreInTheSameGroup() {
        Player first = entity(Player.class), friend = entity(Player.class), stranger = entity(Player.class);
        TeamManager manager = new TeamManager();
        assertFalse(manager.isInSameGroup(first, friend));
        manager.addGroupCheck((one, other) -> false);
        manager.addGroupCheck((one, other) -> one == first && other == friend);
        assertTrue(manager.isInSameGroup(first, friend));
        assertFalse(manager.isInSameGroup(first, stranger));
        assertFalse(manager.isInSameGroup(first, entity(LivingEntity.class)));
    }
}
