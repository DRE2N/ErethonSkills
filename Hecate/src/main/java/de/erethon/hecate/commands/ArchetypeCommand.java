package de.erethon.hecate.commands;

import de.erethon.bedrock.chat.MessageUtil;
import de.erethon.bedrock.command.ECommand;
import de.erethon.hecate.Hecate;
import de.erethon.hecate.data.HCharacter;
import de.erethon.hecate.classes.HClass;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.util.StringUtil;

import java.util.ArrayList;
import java.util.List;

public class ArchetypeCommand extends ECommand {

    private final Hecate plugin = Hecate.getInstance();

    public ArchetypeCommand() {
        setCommand("archetype");
        setAliases("c");
        setMinArgs(1);
        setMaxArgs(2);
        setHelp("<red>Invalid syntax. Use /archetype <archetype/list> [player]");
        setPermission("hecate.class");
        setPlayerCommand(true);
        setConsoleCommand(false);
        setRegisterSeparately(true);
    }
    @Override
    public void onExecute(String[] args, CommandSender commandSender) {
        Player player = (Player) commandSender;
        HCharacter hCharacter = plugin.getDatabaseManager().getCurrentCharacter(player);
        if (args.length < 2) {
            MessageUtil.sendMessage(player, "<red>Invalid syntax. Use /archetype <archetype/list>");
            return;
        }
        if (args[1].equalsIgnoreCase("list")) {
            MessageUtil.sendMessage(player, "<green>Loaded archetypes (" + plugin.getHClasses().size() + "):");
            for (HClass hClass : plugin.getHClasses()) {
                MessageUtil.sendMessage(player, "<green>- <gray>" + hClass.getId());
            }
            return;
        }
        HClass hClass = plugin.getHClass(args[1]);
        if (hClass == null) {
            MessageUtil.sendMessage(player, "<red>Archetype " + args[1] + " not found.");
            return;
        }
        if (args.length < 3) {
            if (hCharacter == null) {
                MessageUtil.sendMessage(player, "<red>You have no active character.");
                return;
            }
            hCharacter.setHClass(hClass);
            MessageUtil.sendMessage(player, "<green>Archetype " + hClass.getDisplayName() + " set.");
            return;
        }
        Player targetPlayer = Bukkit.getPlayer(args[2]);
        if (targetPlayer == null) {
            MessageUtil.sendMessage(player, "<red>Player " + args[2] + " not found.");
            return;
        }
        HCharacter target = plugin.getDatabaseManager().getCurrentCharacter(targetPlayer);
        if (target == null) {
            MessageUtil.sendMessage(player, "<red>" + targetPlayer.getName() + " has no active character.");
            return;
        }
        target.setHClass(hClass);
        MessageUtil.sendMessage(player, "<green>Archetype " + hClass.getDisplayName() + " set for " + targetPlayer.getName() + ".");
    }

    /** args[0] is the command itself, for /archetype as well as /h archetype. */
    @Override
    public List<String> onTabComplete(CommandSender sender, String[] args) {
        List<String> options = new ArrayList<>();
        if (!senderHasPermissions(sender)) {
            return options;
        }
        if (args.length == 2) {
            plugin.getHClasses().forEach(hClass -> options.add(hClass.getId()));
            options.add("list");
        } else if (args.length == 3 && !args[1].equalsIgnoreCase("list")) {
            Bukkit.getOnlinePlayers().forEach(online -> options.add(online.getName()));
        }
        List<String> matches = StringUtil.copyPartialMatches(args[args.length - 1], options, new ArrayList<>());
        matches.sort(String.CASE_INSENSITIVE_ORDER);
        return matches;
    }
}
