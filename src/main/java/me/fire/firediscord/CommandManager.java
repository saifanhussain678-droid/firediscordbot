package me.fire.firediscord;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Loads commands from plugins/FIREDISCORD/commands/
 * <p>
 * Two formats are supported:
 *  - multi_commands.yml : the simple "dc-command = x / mc-command = y" format
 *  - any other .yml file : one command per file (advanced, YAML format)
 */
public class CommandManager {

    private static final Pattern VALID_NAME = Pattern.compile("^[a-z0-9_-]{1,32}$");
    private static final Pattern PLACEHOLDER = Pattern.compile("%([a-z0-9_-]+)%", Pattern.CASE_INSENSITIVE);
    private static final String MULTI_FILE = "multi_commands.yml";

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

        // 1) the simple multi-command file
        File multi = new File(dir, MULTI_FILE);
        if (multi.isFile()) {
            try {
                parseMultiFile(multi);
            } catch (Exception e) {
                plugin.getLogger().warning("Could not load " + MULTI_FILE + ": " + e.getMessage());
            }
        }

        // 2) any other per-command .yml files (advanced format)
        File[] files = dir.listFiles((d, name) ->
                name.toLowerCase(Locale.ROOT).endsWith(".yml") && !name.equalsIgnoreCase(MULTI_FILE));
        if (files != null) {
            for (File file : files) {
                try {
                    loadYamlFile(file);
                } catch (Exception e) {
                    plugin.getLogger().warning("Could not load " + file.getName() + ": " + e.getMessage());
                }
            }
        }
        plugin.getLogger().info("Loaded " + commands.size() + " Discord command(s).");
    }

    /**
     * Parses the simple format:
     *   dc-command = tp
     *   mc-command = tp %player% %x% %y% %z%
     *   prefix = !
     *   send-output = true
     * Copy the lines to add more commands. Blank lines and # comments are ignored.
     */
    private void parseMultiFile(File file) throws IOException {
        List<String> lines = Files.readAllLines(file.toPath(), StandardCharsets.UTF_8);

        String dc = null, mc = null, desc = null, prefix = null;
        boolean sendOutput = false;

        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) {
                continue;
            }
            int eq = line.indexOf('=');
            if (eq < 0) {
                continue; // not a "key = value" line
            }
            String key = normalizeKey(line.substring(0, eq));
            String value = unquote(line.substring(eq + 1).trim());

            if (isDcKey(key)) {
                addConfig(file, dc, mc, desc, sendOutput, prefix, null, null); // save previous block
                dc = value;
                mc = null;
                desc = null;
                prefix = null;
                sendOutput = false;
            } else if (isMcKey(key)) {
                mc = value;
            } else if (isPrefixKey(key)) {
                prefix = value;
            } else if (isSendOutputKey(key)) {
                sendOutput = value.equalsIgnoreCase("true");
            } else if (isDescKey(key)) {
                desc = value;
            }
            // unknown keys are ignored
        }
        addConfig(file, dc, mc, desc, sendOutput, prefix, null, null); // save last block
    }

    /** Parses one advanced per-command YAML file. */
    private void loadYamlFile(File file) {
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(file);

        String dc = yml.getString("discord-command");
        if (dc == null || dc.trim().isEmpty()) {
            plugin.getLogger().warning(file.getName() + ": 'discord-command' is missing, skipping.");
            return;
        }
        String mc = yml.getString("mc-command");
        if (mc == null || mc.trim().isEmpty()) {
            plugin.getLogger().warning(file.getName() + ": 'mc-command' is missing, skipping.");
            return;
        }

        String desc = yml.getString("description", null);
        boolean sendOutput = yml.getBoolean("send-output", false);
        String prefix = yml.getString("prefix", null);
        List<String> roles = yml.getStringList("allowed-roles");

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
        addConfig(file, dc, mc, desc, sendOutput, prefix, args, roles);
    }

    /** Validates and stores one command. Empty dc/mc (blank template lines) are ignored. */
    private void addConfig(File source, String dcName, String mcCommand, String description,
                           boolean sendOutput, String prefix, Map<String, String> explicitArgs,
                           List<String> allowedRoles) {
        if (dcName == null || dcName.trim().isEmpty()) {
            return; // blank template block
        }
        String name = dcName.trim().toLowerCase(Locale.ROOT);
        if (!VALID_NAME.matcher(name).matches()) {
            plugin.getLogger().warning(source.getName() + ": '" + name
                    + "' is not a valid Discord command name (lowercase letters, numbers, - and _ only, max 32 chars). Skipping.");
            return;
        }
        if (mcCommand == null || mcCommand.trim().isEmpty()) {
            plugin.getLogger().warning(source.getName() + ": command '" + name + "' has no mc-command, skipping.");
            return;
        }
        String mc = mcCommand.trim();

        String desc = (description == null || description.trim().isEmpty()) ? ("Runs: " + mc) : description.trim();
        if (desc.length() > 100) {
            desc = desc.substring(0, 100);
        }

        Map<String, String> args;
        if (explicitArgs != null && !explicitArgs.isEmpty()) {
            args = explicitArgs;
        } else {
            args = detectArgs(mc); // auto-detect %placeholders% -> Discord options
        }

        String pfx = (prefix == null || prefix.trim().isEmpty()) ? null : prefix.trim();
        List<String> roles = (allowedRoles == null) ? new ArrayList<>() : allowedRoles;

        if (commands.containsKey(name)) {
            plugin.getLogger().warning(source.getName() + ": command '" + name + "' is already defined, overriding it.");
        }
        commands.put(name, new CommandConfig(name, desc, mc, args, sendOutput, pfx, roles));
    }

    /** Finds every %name% in the mc-command and turns it into a Discord option. */
    private Map<String, String> detectArgs(String mcCommand) {
        Map<String, String> args = new LinkedHashMap<>();
        Matcher m = PLACEHOLDER.matcher(mcCommand);
        while (m.find()) {
            String argName = m.group(1).toLowerCase(Locale.ROOT);
            if (VALID_NAME.matcher(argName).matches()) {
                args.putIfAbsent(argName, "Value for " + argName);
            }
        }
        return args;
    }

    private static String normalizeKey(String key) {
        return key.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static boolean isDcKey(String n) {
        return n.equals("dccommand") || n.equals("dccommad");
    }

    private static boolean isMcKey(String n) {
        return n.equals("mccommand") || n.equals("mccommad");
    }

    private static boolean isPrefixKey(String n) {
        return n.equals("prefix") || n.equals("prifix");
    }

    private static boolean isSendOutputKey(String n) {
        return n.equals("sendoutput");
    }

    private static boolean isDescKey(String n) {
        return n.equals("description");
    }

    /** Removes surrounding single/double quotes from a value, if present. */
    private static String unquote(String s) {
        if (s.length() >= 2) {
            char f = s.charAt(0), l = s.charAt(s.length() - 1);
            if ((f == '"' && l == '"') || (f == '\'' && l == '\'')) {
                return s.substring(1, s.length() - 1).trim();
            }
        }
        return s;
    }

    public CommandConfig get(String name) {
        return commands.get(name);
    }

    public List<CommandConfig> all() {
        return new ArrayList<>(commands.values());
    }
}
