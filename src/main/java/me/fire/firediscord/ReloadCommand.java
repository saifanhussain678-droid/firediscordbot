package me.fire.firediscord;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

/**
 * /firediscord reload - reloads config.yml, the command files and restarts the Discord bot.
 */
public class ReloadCommand implements CommandExecutor {

    private final FIREDISCORD plugin;

    public ReloadCommand(FIREDISCORD plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("reload")) {
            sender.sendMessage("§eReloading FIREDISCORD...");
            try {
                plugin.reloadEverything();
                sender.sendMessage("§aFIREDISCORD reloaded! " + plugin.getCommandManager().all().size() + " command(s) loaded.");
            } catch (Exception e) {
                sender.sendMessage("§cReload failed: " + e.getMessage());
            }
        } else {
            sender.sendMessage("§eUsage: /" + label + " reload");
        }
        return true;
    }
}
