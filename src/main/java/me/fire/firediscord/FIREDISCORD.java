package me.fire.firediscord;

import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;

/**
 * FIREDISCORD - connects a Discord bot to your Minecraft server.
 * <p>
 * On first start it creates:
 * plugins/FIREDISCORD/config.yml          (bot token, guild id, client id)
 * plugins/FIREDISCORD/commands/*.yml      (one file per Discord command)
 */
public final class FIREDISCORD extends JavaPlugin {

    private CommandManager commandManager;
    private DiscordManager discordManager;

    @Override
    public void onEnable() {
        // Copies config.yml from the jar to plugins/FIREDISCORD/config.yml if it does not exist yet
        saveDefaultConfig();

        // First run: create the commands folder and put the example command files in it
        File commandsFolder = new File(getDataFolder(), "commands");
        if (!commandsFolder.exists()) {
            commandsFolder.mkdirs();
            saveResource("commands/giverank.yml", false);
            saveResource("commands/tps.yml", false);
            getLogger().info("Created example command files in plugins/FIREDISCORD/commands/");
        }

        this.commandManager = new CommandManager(this);
        this.commandManager.loadCommands();

        this.discordManager = new DiscordManager(this);
        this.discordManager.start();

        PluginCommand cmd = getCommand("firediscord");
        if (cmd != null) {
            cmd.setExecutor(new ReloadCommand(this));
        }
    }

    @Override
    public void onDisable() {
        if (discordManager != null) {
            discordManager.shutdown();
        }
        getServer().getScheduler().cancelTasks(this);
    }

    public CommandManager getCommandManager() {
        return commandManager;
    }

    public DiscordManager getDiscordManager() {
        return discordManager;
    }

    /** Reloads config.yml, the command files and restarts the Discord bot. */
    public void reloadEverything() {
        reloadConfig();
        commandManager.loadCommands();
        discordManager.shutdown();
        discordManager.start();
    }
}
