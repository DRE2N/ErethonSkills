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
        setHelp("/mastery stable | /mastery ride <wyrm|ray|strider|geode> | /mastery point <player> <source> | /mastery reset <player> <mastery>");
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
        if (!args[1].equalsIgnoreCase("point") && !args[1].equalsIgnoreCase("reset")) {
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
        if (args[1].equalsIgnoreCase("point") && args.length == 4) {
            if (!MasteryConfig.SOURCE.matcher(args[3]).matches()) {
                MessageUtil.sendMessage(sender, "<red>Not a point, for example quest:first_flight.");
                return;
            }
            boolean given = manager.awardPoint(target, args[3]);
            MessageUtil.sendMessage(sender, given ? "<green>Gave " + target.getName() + " the point " + args[3] + "." : "<red>" + target.getName() + " already has it.");
        } else if (args[1].equalsIgnoreCase("reset") && args.length >= 4) {
            boolean removed = manager.revoke(target, args[3]);
            MessageUtil.sendMessage(sender, removed ? "<green>Reset." : "<red>" + target.getName() + " does not have " + args[3] + ".");
        } else {
            MessageUtil.sendMessage(sender, "<red>" + getHelp());
        }
    }
}
