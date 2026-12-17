package de.erethon.hecate.commands;

import de.erethon.bedrock.chat.MessageUtil;
import de.erethon.bedrock.command.ECommand;
import de.erethon.hecate.Hecate;
import de.erethon.hecate.mastery.TravelPlaces;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/** Sets up grapple anchors and no-fly areas in the world. */
public class PlacesCommand extends ECommand {

    private static final String USAGE = "<gray>/h places anchor <dark_gray>- the block you look at becomes a grapple anchor<br>"
            + "<gray>/h places anchor remove<br>"
            + "<gray>/h places nofly (name) (radius) <dark_gray>- nobody glides within that distance of you<br>"
            + "<gray>/h places nofly remove (name)<br>"
            + "<gray>/h places list";

    public PlacesCommand() {
        setCommand("places");
        setMinArgs(0);
        setMaxArgs(3);
        setHelp("/h places - grapple anchors and no-fly areas");
        setPermission("hecate.admin.mastery");
        setPlayerCommand(true);
        setConsoleCommand(false);
    }

    @Override
    public void onExecute(String[] args, CommandSender sender) {
        Player player = (Player) sender;
        TravelPlaces places = Hecate.getInstance().getTravelPlaces();
        switch (args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "") {
            case "anchor" -> anchor(player, places, args.length > 2 && args[2].equalsIgnoreCase("remove"));
            case "nofly" -> noFly(player, places, args);
            case "list" -> list(player, places);
            default -> MessageUtil.sendMessage(player, USAGE);
        }
    }

    private static void anchor(Player player, TravelPlaces places, boolean remove) {
        Block block = player.getTargetBlockExact(32);
        if (block == null) {
            MessageUtil.sendMessage(player, "<red>Look at a block.");
        } else if (remove) {
            MessageUtil.sendMessage(player, places.removeAnchor(block) ? "<green>Anchor removed." : "<red>That block is no anchor.");
        } else {
            MessageUtil.sendMessage(player, places.addAnchor(block)
                    ? "<green>Anchor set. <gray>Players reach it from 32 blocks away if nothing is in between."
                    : "<red>That block already is an anchor.");
        }
    }

    private static void noFly(Player player, TravelPlaces places, String[] args) {
        if (args.length != 4) {
            MessageUtil.sendMessage(player, USAGE);
            return;
        }
        if (args[2].equalsIgnoreCase("remove")) {
            MessageUtil.sendMessage(player, places.removeNoFly(args[3].toLowerCase(Locale.ROOT))
                    ? "<green>Area removed." : "<red>No area with that name.");
            return;
        }
        String name = args[2].toLowerCase(Locale.ROOT);
        int radius;
        try {
            radius = Integer.parseInt(args[3]);
        } catch (NumberFormatException e) {
            radius = 0;
        }
        if (!name.matches("[a-z0-9_-]+") || radius < 5 || radius > 500) {
            MessageUtil.sendMessage(player, "<red>The name may use a-z, 0-9, _ and -. The radius must be 5 to 500.");
            return;
        }
        places.setNoFly(name, player.getLocation(), radius);
        MessageUtil.sendMessage(player, "<green>Nobody glides within " + radius + " blocks of here now.");
    }

    private static void list(Player player, TravelPlaces places) {
        MessageUtil.sendMessage(player, "<gold>Anchors: <white>" + places.anchors().size()
                + "<gold>, no-fly areas: <white>" + places.noFly().size());
        for (TravelPlaces.Anchor anchor : places.anchors()) {
            MessageUtil.sendMessage(player, "<gray>Anchor " + at(anchor.x(), anchor.y(), anchor.z()));
        }
        for (TravelPlaces.NoFlyArea area : places.noFly()) {
            MessageUtil.sendMessage(player, "<gray>" + area.name() + " (" + (int) area.radius() + ") "
                    + at((int) area.x(), (int) area.y(), (int) area.z()));
        }
    }

    private static String at(int x, int y, int z) {
        return "<click:run_command:'/tp " + x + " " + y + " " + z + "'><white>" + x + " " + y + " " + z + "</white></click>";
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, String[] args) {
        Stream<String> options = switch (args.length) {
            case 2 -> Stream.of("anchor", "nofly", "list");
            case 3 -> Stream.of("remove");
            case 4 -> Hecate.getInstance().getTravelPlaces().noFly().stream().map(TravelPlaces.NoFlyArea::name);
            default -> Stream.empty();
        };
        return options.filter(option -> option.startsWith(args[args.length - 1].toLowerCase(Locale.ROOT))).toList();
    }
}
