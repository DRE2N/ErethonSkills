package de.erethon.hecate.commands;

import de.erethon.bedrock.chat.MessageUtil;
import de.erethon.bedrock.command.ECommand;
import de.erethon.hecate.Hecate;
import de.erethon.hecate.web.WebAccountService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.net.InetSocketAddress;
import java.util.List;
import java.util.logging.Level;

public class WebAccountCommand extends ECommand {

    public WebAccountCommand() {
        setCommand("web");
        setMinArgs(0);
        setMaxArgs(1);
        setPlayerCommand(true);
        setConsoleCommand(false);
        setHelp("/web - Logs you in on the website, /web logout - Logs you out on all devices");
        setRegisterSeparately(true);
    }

    @Override
    public void onExecute(String[] args, CommandSender commandSender) {
        Player player = (Player) commandSender;
        WebAccountService service = Hecate.getInstance().getWebAccountService();
        String action = args.length < 2 ? "" : args[1].toLowerCase();
        switch (action) {
            case "confirm" -> confirm(player, service);
            case "logout" -> service.logout(player.getUniqueId()).whenComplete((done, error) -> {
                if (error != null) {
                    fail(player, error);
                } else {
                    player.sendMessage(text(player, "You are logged out on all devices.", "Du bist auf allen Ger\u00e4ten abgemeldet.", NamedTextColor.GREEN));
                }
            });
            default -> login(player, service);
        }
    }

    private void login(Player player, WebAccountService service) {
        String url = Hecate.getInstance().getWebLoginUrl();
        if (url.isBlank()) {
            player.sendMessage(text(player, "This server has no website to log in to.", "Zu diesem Server geh\u00f6rt keine Website.", NamedTextColor.RED));
            return;
        }
        service.createLoginCode(player.getUniqueId()).whenComplete((code, error) -> {
            if (error != null) {
                fail(player, error);
                return;
            }
            String shown = code.substring(0, code.length() / 2) + "-" + code.substring(code.length() / 2);
            Component link = text(player, "[Log in on the website]", "[Auf der Website anmelden]", NamedTextColor.AQUA)
                    .decorate(TextDecoration.BOLD)
                    .clickEvent(ClickEvent.openUrl(url + "/go?code=" + code))
                    .hoverEvent(HoverEvent.showText(text(player, "Opens your browser", "\u00d6ffnet deinen Browser", NamedTextColor.GRAY)));
            Component copy = Component.text(shown, NamedTextColor.GOLD).clickEvent(ClickEvent.copyToClipboard(shown))
                    .hoverEvent(HoverEvent.showText(text(player, "Click to copy", "Klicken zum Kopieren", NamedTextColor.GRAY)));
            player.sendMessage(link);
            player.sendMessage(text(player, "On another device: ", "Auf einem anderen Ger\u00e4t: ", NamedTextColor.GRAY)
                    .append(Component.text(url.replaceFirst("^https?://", "") + "/login", NamedTextColor.WHITE))
                    .append(text(player, ", code ", ", Code ", NamedTextColor.GRAY)).append(copy));
            int minutes = WebAccountService.LOGIN_CODE_MINUTES;
            player.sendMessage(text(player, "Works once within " + minutes + " minutes. Never give it to anybody, it is your account.",
                    "Gilt einmal und " + minutes + " Minuten lang. Gib ihn niemandem, sonst hat er deinen Account.", NamedTextColor.GRAY));
        });
    }

    private void confirm(Player player, WebAccountService service) {
        InetSocketAddress address = player.getAddress();
        String ip = address == null ? "" : address.getAddress().getHostAddress();
        WebAccountService.ConfirmResult result = service.confirmSetup(player, ip);
        MessageUtil.sendMessage(player, result.success() ? "<green>" + result.message() : "<red>" + result.message());
    }

    private static void fail(Player player, Throwable error) {
        Hecate.getInstance().getLogger().log(Level.WARNING, "Web login of " + player.getName() + " failed", error);
        player.sendMessage(text(player, "That did not work. Please try again later.", "Das hat nicht geklappt. Bitte versuch es sp\u00e4ter noch einmal.", NamedTextColor.RED));
    }

    private static Component text(Player player, String english, String german, NamedTextColor color) {
        return Component.text(player.locale().getLanguage().equals("de") ? german : english, color);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, String[] args) {
        return args.length == 2 ? List.of("logout") : List.of();
    }
}
