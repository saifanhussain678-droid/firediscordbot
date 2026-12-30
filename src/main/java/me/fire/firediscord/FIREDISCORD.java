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
            File config = new File(dataFolder, "config.yml");
            saveFromJar("config.yml", config);
            ensureRoleIdInConfig(config);
            File multi = new File(commandsFolder, "multi_commands.yml");
            saveFromJar("commands/multi_commands.yml", multi);
            ensureNewDefaults(multi);
            getLogger().info("FIREDISCORD folder is ready: " + dataFolder.getPath());
        } catch (Exception e) {
            getLogger().severe("Error while creating FIREDISCORD files: " + e.getMessage());
        }
    }

    /**
     * Older config.yml files did not have the role-id option. Add it (with a
     * comment explaining how it works) so the new permission feature is visible.
     */
    private void ensureRoleIdInConfig(File config) {
        try {
            if (!config.exists()) {
                return;
            }
            String text = new String(Files.readAllBytes(config.toPath()), java.nio.charset.StandardCharsets.UTF_8);
            if (text.toLowerCase(java.util.Locale.ROOT).contains("role-id")
                    || text.toLowerCase(java.util.Locale.ROOT).contains("roleid")) {
                return; // already present
            }
            String block = "\n# ============================================================\n"
                    + "#  COMMAND PERMISSION (ROLE)\n"
                    + "# ============================================================\n"
                    + "#  Discord role ID of members allowed to use the commands.\n"
                    + "#  - Members with this role  -> can use all commands\n"
                    + "#  - Administrators          -> always allowed\n"
                    + "#  - Everyone else           -> \"You don't have permission\"\n"
                    + "#  Leave as YOUR_ROLE_ID to allow everyone.\n"
                    + "role-id: \"YOUR_ROLE_ID\"\n";
            Files.write(config.toPath(), (text + block).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            getLogger().info("Added role-id option to config.yml");
        } catch (Exception e) {
            getLogger().warning("Could not update config.yml: " + e.getMessage());
        }
    }

    /**
     * Older versions of multi_commands.yml did not contain the ban / kill / mute
     * commands. If the user's file is missing them (and is otherwise the shipped
     * template), append the new default blocks so the commands work after update.
     * The user's own custom commands are never touched.
     */
    private void ensureNewDefaults(File multi) {
        try {
            if (!multi.exists()) {
                return;
            }
            String text = new String(Files.readAllBytes(multi.toPath()), java.nio.charset.StandardCharsets.UTF_8);
            StringBuilder add = new StringBuilder();
            if (!text.toLowerCase(java.util.Locale.ROOT).contains("dc-command = ban")) {
                add.append("\n# ---- Ban a player ----\n")
                        .append("dc-command = ban\n")
                        .append("mc-command = ban %player% %reason%\n")
                        .append("prefix = !\n")
                        .append("description = Ban a player\n\n");
            }
            if (!text.toLowerCase(java.util.Locale.ROOT).contains("dc-command = kill")) {
                add.append("# ---- Kill a player ----\n")
                        .append("dc-command = kill\n")
                        .append("mc-command = kill %player%\n")
                        .append("prefix = !\n")
                        .append("description = Kill a player\n\n");
            }
            if (!text.toLowerCase(java.util.Locale.ROOT).contains("dc-command = mute")) {
                add.append("# ---- Mute a player (Essentials) ----\n")
                        .append("dc-command = mute\n")
                        .append("mc-command = mute %player% %reason%\n")
                        .append("prefix = !\n")
                        .append("description = Mute a player\n\n");
            }
            if (add.length() > 0) {
                Files.write(multi.toPath(), (text + add).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                getLogger().info("Added new default commands (ban, kill, mute) to multi_commands.yml");
            }
        } catch (Exception e) {
            getLogger().warning("Could not update multi_commands.yml: " + e.getMessage());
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
