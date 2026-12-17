package de.erethon.hecate.commands;

import de.erethon.bedrock.command.ECommand;
import de.erethon.hecate.Hecate;
import de.erethon.hecate.hint.Hint;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** Opens the hint window. Team members can make an account see hints and tutorial again. */
public class HintsCommand extends ECommand {

    private static final String RESET_PERMISSION = "hecate.hints.reset";

    public HintsCommand() {
        setCommand("hints");
        setMinArgs(0);
        setMaxArgs(2);
        setHelp("/hints - read the hints you have seen again, or switch them off");
        setPlayerCommand(true);
        setConsoleCommand(false);
        setRegisterSeparately(true);
    }

    @Override
    public void onExecute(String[] args, CommandSender sender) {
        Player player = (Player) sender;
        Hecate plugin = Hecate.getInstance();
        if (args.length > 1 && args[1].equalsIgnoreCase("reset") && player.hasPermission(RESET_PERMISSION)) {
            Player target = args.length > 2 ? Bukkit.getPlayerExact(args[2]) : player;
            if (target == null) {
                player.sendRichMessage("<red>That player is not online.");
                return;
            }
            plugin.getHintManager().reset(target);
            player.sendRichMessage("<green>" + target.getName() + " will see all hints and the tutorial again.");
            return;
        }
        Hint hint = args.length > 1 ? Hint.byId(args[1]) : null;
        if (hint == null) {
            plugin.getHintDialog().open(player);
        } else {
            plugin.getHintDialog().open(player, hint);
        }
    }
}
