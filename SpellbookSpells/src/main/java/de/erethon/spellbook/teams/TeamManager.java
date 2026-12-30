package de.erethon.spellbook.teams;

import de.erethon.bedrock.chat.MessageUtil;
import de.erethon.spellbook.Spellbook;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;

public class TeamManager {

    public static NamespacedKey teamKey = new NamespacedKey("spellbook", "team");

    private final Set<SpellbookTeam> existingTeams = new HashSet<>();
    private final HashMap<UUID, SpellbookTeam> teams = new HashMap<>();
    /** Creatures that died or despawned since the last cleanup, and before it. */
    private Set<UUID> gone = new HashSet<>();
    private Set<UUID> longGone = new HashSet<>();
    private final List<BiPredicate<Player, Player>> groupChecks = new ArrayList<>();

    public void createTeam(String id, String name, Color color) {
        existingTeams.add(new SpellbookTeam(id, name, color));
    }

    public void removeTeam(String id) {
        existingTeams.removeIf(team -> team.id().equals(id));
        Iterator<Map.Entry<UUID, SpellbookTeam>> iterator = teams.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, SpellbookTeam> entry = iterator.next();
            Entity entity = Bukkit.getEntity(entry.getKey());
            if (entry.getValue().id().equals(id)) {
                iterator.remove();
                if (entity != null) {
                    entity.getPersistentDataContainer().remove(teamKey);
                }
            }
        }
    }

    public SpellbookTeam getTeam(String id) {
        for (SpellbookTeam team : existingTeams) {
            if (team.id().equals(id)) {
                return team;
            }
        }
        return null;
    }

    public void loadEntity(LivingEntity entity) {
        if (entity.getPersistentDataContainer().has(teamKey, PersistentDataType.STRING)) {
            String id = entity.getPersistentDataContainer().get(teamKey, PersistentDataType.STRING);
            SpellbookTeam team = getTeam(id);
            if (team == null) {
                createTeam(id, id, Color.WHITE);
                team = getTeam(id);
            }
            teams.put(entity.getUniqueId(), team);
        }
    }

    public void addEntityToTeam(LivingEntity entity, SpellbookTeam team) {
        addEntityToTeam(entity, team, true);
    }

    public void addEntityToTeam(LivingEntity entity, SpellbookTeam team, boolean persistent) {
        teams.put(entity.getUniqueId(), team);
        if (persistent) {
            entity.getPersistentDataContainer().set(teamKey, PersistentDataType.STRING, team.id());
        }
    }

    public void removeEntityFromTeam(LivingEntity entity) {
        teams.remove(entity.getUniqueId());
        entity.getPersistentDataContainer().remove(teamKey);
    }

    /** The creature will never come back. Its team stays for a while, for areas and projectiles it left behind. */
    public void markGone(UUID entity) {
        if (teams.containsKey(entity)) {
            gone.add(entity);
        }
    }

    /** Forgets the teams of everyone who was already gone at the last call. To be called every few minutes. */
    public void forgetGone() {
        longGone.forEach(teams::remove);
        longGone = gone;
        gone = new HashSet<>();
    }

    public SpellbookTeam getTeam(LivingEntity entity) {
        return teams.get(entity.getUniqueId());
    }

    public void setTeam(LivingEntity entity, SpellbookTeam team) {
        if (team == null) {
            removeEntityFromTeam(entity);
            return;
        }
        addEntityToTeam(entity, team);
    }

    public boolean isInSameTeam(LivingEntity entity1, LivingEntity entity2) {
        return teams.get(entity1.getUniqueId()) == teams.get(entity2.getUniqueId());
    }

    /** @param groupCheck whether two players are in the same group. Groups can have members of different teams. */
    public void addGroupCheck(BiPredicate<Player, Player> groupCheck) {
        groupChecks.add(groupCheck);
    }

    public boolean isInSameGroup(LivingEntity entity1, LivingEntity entity2) {
        return entity1 instanceof Player first && entity2 instanceof Player second
                && groupChecks.stream().anyMatch(check -> check.test(first, second));
    }

    /** Members of a group fight side by side, whatever their teams are. */
    public boolean isOnSameSide(LivingEntity entity1, LivingEntity entity2) {
        return isInSameTeam(entity1, entity2) || isInSameGroup(entity1, entity2);
    }

}
