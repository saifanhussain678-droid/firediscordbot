package me.fire.firediscord;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Loads every .yml file from plugins/FIREDISCORD/commands/ into a CommandConfig.
 */
public class CommandManager {

    private static final Pattern VALID_NAME = Pattern.compile("^[a-z0-9_-]{1,32}$");

    private final FIREDISCORD plugin;
    private final Map<String, CommandConfig> commands = new LinkedHashMap<>();

    public CommandManager(FIREDISCORD plugin) {
        this.plugin = plugin;
    }

    public void loadCommands() {
        commands.clear();
        File dir = new File(plugin.getDataFolder(), "commands");
        if (!dir.isDirectory()) {
            return;
        }
        File[] files = dir.listFiles((d, name) -> name.toLowerCase(Locale.ROOT).endsWith(".yml"));
        if (files == null) {
            return;
        }
        for (File file : files) {
            try {
                loadFile(file);
            } catch (Exception e) {
                plugin.getLogger().warning("Could not load " + file.getName() + ": " + e.getMessage());
            }
        }
        plugin.getLogger().info("Loaded " + commands.size() + " Discord command(s) from the commands folder.");
    }

    private void loadFile(File file) {
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(file);

        String discordCommand = yml.getString("discord-command");
        if (discordCommand == null || discordCommand.trim().isEmpty()) {
            plugin.getLogger().warning(file.getName() + ": 'discord-command' is missing, skipping.");
            return;
        }
        discordCommand = discordCommand.trim().toLowerCase(Locale.ROOT);
        if (!VALID_NAME.matcher(discordCommand).matches()) {
            plugin.getLogger().warning(file.getName() + ": '" + discordCommand
                    + "' is not a valid Discord command name (lowercase letters, numbers, - and _ only, max 32 chars). Skipping.");
            return;
        }

        String mcCommand = yml.getString("mc-command");
        if (mcCommand == null || mcCommand.trim().isEmpty()) {
            plugin.getLogger().warning(file.getName() + ": 'mc-command' is missing, skipping.");
            return;
        }

        String description = yml.getString("description", "Runs: " + mcCommand.trim());
        if (description.length() > 100) {
            description = description.substring(0, 100);
        }

        Map<String, String> args = new LinkedHashMap<>();
        if (yml.isConfigurationSection("args")) {
            for (String key : yml.getConfigurationSection("args").getKeys(false)) {
                String argName = key.trim().toLowerCase(Locale.ROOT);
                if (!VALID_NAME.matcher(argName).matches()) {
                    plugin.getLogger().warning(file.getName() + ": invalid argument name '" + key + "', skipping it.");
                    continue;
                }
                args.put(argName, yml.getString("args." + key, argName));
            }
        }

        boolean sendOutput = yml.getBoolean("send-output", false);
        List<String> allowedRoles = yml.getStringList("allowed-roles");

        if (commands.containsKey(discordCommand)) {
            plugin.getLogger().warning(file.getName() + ": command '" + discordCommand
                    + "' is already defined in another file, overriding it.");
        }
        commands.put(discordCommand, new CommandConfig(discordCommand, description, mcCommand.trim(), args, sendOutput, allowedRoles));
    }

    public CommandConfig get(String name) {
        return commands.get(name);
    }

    public List<CommandConfig> all() {
        return new ArrayList<>(commands.values());
    }
}
