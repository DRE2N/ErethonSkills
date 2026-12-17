package de.erethon.hecate.commands;

import de.erethon.bedrock.chat.MessageUtil;
import de.erethon.bedrock.command.ECommand;
import de.erethon.hecate.Hecate;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** Opens the window for horse looks and trails. Admins can give one to a player. */
public class LooksCommand extends ECommand {

    public LooksCommand() {
        setCommand("looks");
        setMinArgs(0);
        setMaxArgs(3);
        setHelp("/looks - choose horse and trail looks | /looks give <player> <look>");
        setPlayerCommand(true);
        setConsoleCommand(true);
        setRegisterSeparately(true);
    }

    @Override
    public void onExecute(String[] args, CommandSender sender) {
        var looks = Hecate.getInstance().getTravelLooks();
        if (args.length == 4 && args[1].equalsIgnoreCase("give")) {
            if (!sender.hasPermission("hecate.admin.mastery")) {
                MessageUtil.sendMessage(sender, "<red>No permission.");
                return;
            }
            Player target = Bukkit.getPlayerExact(args[2]);
            if (target == null || !looks.getConfig().looks().containsKey(args[3])) {
                MessageUtil.sendMessage(sender, "<red>Player not online or unknown look.");
                return;
            }
            MessageUtil.sendMessage(sender, looks.unlock(target, args[3]) ? "<green>Given." : "<red>Already owned.");
            return;
        }
        if (sender instanceof Player player) {
            looks.open(player);
        }
    }
}
