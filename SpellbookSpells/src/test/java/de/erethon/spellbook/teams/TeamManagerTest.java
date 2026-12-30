package de.erethon.spellbook.teams;

import org.bukkit.Color;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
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

    @Test
    void teamsOfDeadCreaturesAreForgottenAfterAWhile() {
        UUID id = UUID.randomUUID();
        LivingEntity mob = (LivingEntity) Proxy.newProxyInstance(LivingEntity.class.getClassLoader(), new Class<?>[]{LivingEntity.class},
                (proxy, method, args) -> method.getName().equals("getUniqueId") ? id : null);
        TeamManager manager = new TeamManager();
        manager.createTeam("bandits", "Bandits", Color.RED);
        manager.addEntityToTeam(mob, manager.getTeam("bandits"), false);
        manager.forgetGone();
        manager.forgetGone();
        assertNotNull(manager.getTeam(mob));
        manager.markGone(id);
        manager.forgetGone();
        assertNotNull(manager.getTeam(mob));
        manager.forgetGone();
        assertNull(manager.getTeam(mob));
    }
}
