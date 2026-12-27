package de.erethon.hecate.data.dao;

import org.jdbi.v3.sqlobject.customizer.Bind;
import org.jdbi.v3.sqlobject.statement.SqlQuery;
import org.jdbi.v3.sqlobject.statement.SqlUpdate;

import java.sql.Timestamp;
import java.util.Optional;
import java.util.UUID;

public interface PlayerDao {

    @SqlQuery("SELECT last_character FROM Players WHERE player_id = :playerId")
    Optional<UUID> findLastCharacterId(@Bind("playerId") UUID playerId);

    @SqlQuery("SELECT EXISTS (SELECT 1 FROM Players WHERE player_id = :playerId)")
    boolean playerExists(@Bind("playerId") UUID playerId);

    @SqlQuery("SELECT CAST(hint_state AS TEXT) FROM Players WHERE player_id = :playerId")
    Optional<String> findHintState(@Bind("playerId") UUID playerId);

    @SqlQuery("SELECT skill_details FROM Players WHERE player_id = :playerId")
    boolean showsSkillDetails(@Bind("playerId") UUID playerId);

    @SqlUpdate("UPDATE Players SET skill_details = :shown WHERE player_id = :playerId")
    int updateSkillDetails(@Bind("playerId") UUID playerId, @Bind("shown") boolean shown);

    @SqlUpdate("INSERT INTO Players (player_id, last_online, last_character, hint_state) " +
            "VALUES (:playerId, :lastOnline, :lastCharacter, CAST(:hintState AS JSONB)) " +
            "ON CONFLICT (player_id) DO UPDATE SET " +
            "last_online = EXCLUDED.last_online, last_character = EXCLUDED.last_character, " +
            "hint_state = COALESCE(EXCLUDED.hint_state, Players.hint_state)")
    int upsertPlayer(@Bind("playerId") UUID playerId,
                     @Bind("lastOnline") Timestamp lastOnline,
                     @Bind("lastCharacter") UUID lastCharacter,
                     @Bind("hintState") String hintState);

    @SqlUpdate("INSERT INTO Players (player_id, last_online, last_known_name) " +
               "VALUES (:playerId, NOW(), :lastKnownName) " +
               "ON CONFLICT (player_id) DO UPDATE SET last_online = EXCLUDED.last_online, last_known_name = EXCLUDED.last_known_name")
    int updateLastKnownName(@Bind("playerId") UUID playerId, @Bind("lastKnownName") String lastKnownName);

    @SqlUpdate("INSERT INTO Players (player_id, last_online) VALUES (:playerId, NOW()) " +
               "ON CONFLICT (player_id) DO UPDATE SET last_online = EXCLUDED.last_online")
    int updateLastOnline(@Bind("playerId") UUID playerId);

    @SqlUpdate("UPDATE Players SET last_character = :lastCharacter WHERE player_id = :playerId")
    int updateLastCharacter(@Bind("playerId") UUID playerId, @Bind("lastCharacter") UUID lastCharacter);

    @SqlQuery("SELECT last_online FROM Players WHERE player_id = :playerId")
    Timestamp getLastOnline(@Bind("playerId") UUID playerId);
}
