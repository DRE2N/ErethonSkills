package de.erethon.hecate.commands;

import de.erethon.bedrock.command.ECommand;
import de.erethon.hecate.Hecate;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class MountCommand extends ECommand {
    public MountCommand() {
        setCommand("mount");
        setAliases("mounts");
        setMinArgs(0);
        setMaxArgs(1);
        setHelp("/mount [wyrm|ray|strider|geode]");
        setPlayerCommand(true);
        setConsoleCommand(false);
        setRegisterSeparately(true);
    }

    @Override public void onExecute(String[] args, CommandSender sender) {
        if (!(sender instanceof Player player)) return;
        var dialog = Hecate.getInstance().getMasteryDialog();
        if (args.length == 2) dialog.call(player, args[1]);
        else dialog.stable(player);
    }
}
