package de.erethon.hecate.commands;

import de.erethon.bedrock.chat.MessageUtil;
import de.erethon.bedrock.command.ECommand;
import de.erethon.hecate.Hecate;
import de.erethon.hecate.mastery.MasteryConfig;
import de.erethon.hecate.mastery.MasteryManager;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** Opens the mastery dialog. Admins can grant track XP or reset a mastery. */
public class MasteryCommand extends ECommand {

    public MasteryCommand() {
        setCommand("mastery");
        setAliases("masteries");
        setMinArgs(0);
        setMaxArgs(4);
        setHelp("/mastery stable | /mastery ride <wyrm|ray|strider|geode> | /mastery xp <player> <track> <amount> | /mastery reset <player> <mastery>");
        setPlayerCommand(true);
        setConsoleCommand(true);
        setRegisterSeparately(true);
    }

    @Override
    public void onExecute(String[] args, CommandSender sender) {
        Hecate plugin = Hecate.getInstance();
        MasteryManager manager = plugin.getMasteryManager();
        if (args.length < 2) {
            if (sender instanceof Player player) {
                plugin.getMasteryDialog().open(player);
            }
            return;
        }
        if (args[1].equalsIgnoreCase("ride") || args[1].equalsIgnoreCase("stable")) {
            if (sender instanceof Player player) {
                if (args.length == 3) plugin.getMasteryDialog().call(player, args[2]);
                else plugin.getMasteryDialog().stable(player);
            } else {
                MessageUtil.sendMessage(sender, "<red>Only players can open the stable.");
            }
            return;
        }
        if (!args[1].equalsIgnoreCase("xp") && !args[1].equalsIgnoreCase("reset")) {
            MessageUtil.sendMessage(sender, getHelp());
            return;
        }
        if (!sender.hasPermission("hecate.admin.mastery")) {
            MessageUtil.sendMessage(sender, "<red>No permission.");
            return;
        }
        Player target = args.length > 2 ? Bukkit.getPlayerExact(args[2]) : null;
        if (target == null) {
            MessageUtil.sendMessage(sender, "<red>Player not online.");
            return;
        }
        if (args[1].equalsIgnoreCase("xp") && args.length == 5) {
            MasteryConfig.Track track = manager.getConfig().tracks().get(args[3]);
            long amount;
            try {
                amount = Long.parseLong(args[4]);
            } catch (NumberFormatException e) {
                amount = -1;
            }
            if (track == null || amount <= 0) {
                MessageUtil.sendMessage(sender, "<red>Unknown track or invalid amount.");
                return;
            }
            manager.addTrackXp(target.getUniqueId(), track.id(), amount);
            MessageUtil.sendMessage(sender, "<green>Gave " + amount + " " + track.id() + " mastery XP to " + target.getName() + ".");
        } else if (args[1].equalsIgnoreCase("reset") && args.length >= 4) {
            boolean removed = manager.revoke(target, args[3]);
            MessageUtil.sendMessage(sender, removed ? "<green>Reset." : "<red>" + target.getName() + " does not have " + args[3] + ".");
        } else {
            MessageUtil.sendMessage(sender, "<red>" + getHelp());
        }
    }
}
