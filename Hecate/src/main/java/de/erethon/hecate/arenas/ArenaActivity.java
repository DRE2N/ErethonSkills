package de.erethon.hecate.arenas;

import de.erethon.aergia.Aergia;
import de.erethon.aergia.group.board.BoardPicture;
import de.erethon.aergia.group.board.GroupActivity;
import de.erethon.hecate.Hecate;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Arena teams that look for players on Aergia's group board. Only use it while Aergia is enabled. */
final class ArenaActivity implements GroupActivity {

    private final ArenaManager arenas;

    private ArenaActivity(ArenaManager arenas) {
        this.arenas = arenas;
    }

    static void register(ArenaManager arenas) {
        List<ArenaActivity> activity = List.of(new ArenaActivity(arenas));
        Aergia.inst().getGroupFinder().register(Hecate.getInstance(), () -> activity);
    }

    static void started(Collection<UUID> players) {
        Aergia.inst().getGroupFinder().started(players);
    }

    @Override
    public @NotNull String id() {
        return "arena";
    }

    @Override
    public @NotNull Component name() {
        return Component.translatable("hecate.arena.board.name");
    }

    @Override
    public @NotNull BoardPicture picture() {
        return BoardPicture.ARENA;
    }

    /** The team sizes there are arenas for. Without any, the board does not offer this. */
    @Override
    public @NotNull List<Option> options() {
        return arenas.getArenas().stream().filter(arena -> arena.getTeamSize() > 1 && arena.isUsableFor(null, arena.getTeamSize()))
                .map(ArenaDefinition::getTeamSize).distinct().sorted()
                .map(size -> new Option(String.valueOf(size), Component.translatable("hecate.arena.board.size", Component.text(size)), size)).toList();
    }
}
