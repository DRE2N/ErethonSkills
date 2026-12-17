package de.erethon.hecate.commands;

import de.erethon.bedrock.command.ECommand;
import de.erethon.hecate.Hecate;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** Opens the trait window. */
public class TraitsCommand extends ECommand {

    public TraitsCommand() {
        setCommand("traits");
        setMinArgs(0);
        setMaxArgs(0);
        setHelp("/traits - choose the traits of your discipline");
        setPlayerCommand(true);
        setConsoleCommand(false);
        setRegisterSeparately(true);
    }

    @Override
    public void onExecute(String[] args, CommandSender sender) {
        Hecate.getInstance().getTraitDialog().open((Player) sender);
    }
}
