package me.fire.firediscord;

import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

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
        // Create plugins/FIREDISCORD/ (config.yml + commands folder) FIRST, so it always exists
        createDefaultFiles();

        this.commandManager = new CommandManager(this);
        this.commandManager.loadCommands();

        this.discordManager = new DiscordManager(this);
        this.discordManager.start();

        PluginCommand cmd = getCommand("firediscord");
        if (cmd != null) {
            cmd.setExecutor(new ReloadCommand(this));
        }
    }

    /**
     * Creates the FIREDISCORD data folder with config.yml and the commands folder
     * (with example command files). Done with plain file IO so it never throws
     * out of onEnable and the folder is created even if something else fails later.
     */
    private void createDefaultFiles() {
        try {
            File dataFolder = getDataFolder();
            if (!dataFolder.exists() && !dataFolder.mkdirs()) {
                getLogger().severe("Could not create folder: " + dataFolder);
                return;
            }
            File commandsFolder = new File(dataFolder, "commands");
            if (!commandsFolder.exists() && !commandsFolder.mkdirs()) {
                getLogger().severe("Could not create folder: " + commandsFolder);
                return;
            }
            saveFromJar("config.yml", new File(dataFolder, "config.yml"));
            saveFromJar("commands/giverank.yml", new File(commandsFolder, "giverank.yml"));
            saveFromJar("commands/tps.yml", new File(commandsFolder, "tps.yml"));
            getLogger().info("FIREDISCORD folder is ready: " + dataFolder.getPath());
        } catch (Exception e) {
            getLogger().severe("Error while creating FIREDISCORD files: " + e.getMessage());
        }
    }

    /** Copies a file from inside the jar to the target file, if the target does not exist yet. */
    private void saveFromJar(String resourcePath, File target) {
        if (target.exists()) {
            return;
        }
        try (InputStream in = getResource(resourcePath)) {
            if (in == null) {
                getLogger().warning("Resource '" + resourcePath + "' was NOT found inside the jar!");
                return;
            }
            Files.copy(in, target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            getLogger().warning("Could not write " + target.getName() + ": " + e.getMessage());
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
