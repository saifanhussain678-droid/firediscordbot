package me.fire.firediscord;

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
 * Every .yml file is read with one simple line-based parser, so the same
 * format works everywhere (multi_commands.yml or single files):
 * <p>
 *   dc-command = tp
 *   mc-command = tp %player% %x% %y% %z%
 *   prefix = !
 *   send-output = true
 * <p>
 * Both "=" and ":" work as the separator, keys are matched loosely
 * (dc-command / discord-command / dccommad ... all work), and lines
 * starting with # are comments.
 */
public class CommandManager {

    private static final Pattern VALID_NAME = Pattern.compile("^[a-z0-9_-]{1,32}$");
    private static final Pattern PLACEHOLDER = Pattern.compile("%([a-z0-9_-]+)%", Pattern.CASE_INSENSITIVE);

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
                parseFile(file);
            } catch (Exception e) {
                plugin.getLogger().warning("Could not load " + file.getName() + ": " + e.getMessage());
            }
        }
        if (commands.isEmpty()) {
            plugin.getLogger().warning("No commands loaded! Check plugins/FIREDISCORD/commands/multi_commands.yml");
        } else {
            plugin.getLogger().info("Loaded " + commands.size() + " command(s): " + String.join(", ", commands.keySet()));
        }
    }

    /** Parses one file. A new "dc-command" line starts a new command block. */
    private void parseFile(File file) throws IOException {
        List<String> lines = Files.readAllLines(file.toPath(), StandardCharsets.UTF_8);

        String dc = null, mc = null, desc = null, prefix = null;
        boolean sendOutput = true; // output is shown in Discord by default

        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) {
                continue;
            }
            int sep = separatorIndex(line);
            if (sep < 0) {
                continue; // not a "key value" line
            }
            String key = normalizeKey(line.substring(0, sep));
            String value = unquote(line.substring(sep + 1).trim());

            if (isDcKey(key)) {
                addConfig(file, dc, mc, desc, sendOutput, prefix); // save previous block
                dc = value;
                mc = null;
                desc = null;
                prefix = null;
                sendOutput = true;
            } else if (isMcKey(key)) {
                mc = value;
            } else if (isPrefixKey(key)) {
                prefix = value;
            } else if (isSendOutputKey(key)) {
                sendOutput = value.equalsIgnoreCase("true");
            } else if (isDescKey(key)) {
                desc = value;
            }
            // unknown keys (e.g. an old "args:" section) are simply ignored
        }
        addConfig(file, dc, mc, desc, sendOutput, prefix); // save last block
    }

    /** Validates and stores one command. Blank template blocks are ignored. */
    private void addConfig(File source, String dcName, String mcCommand, String description,
                           boolean sendOutput, String prefix) {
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

        Map<String, String> args = detectArgs(mc); // %placeholders% -> Discord options
        String pfx = (prefix == null || prefix.trim().isEmpty()) ? null : prefix.trim();

        if (commands.containsKey(name)) {
            plugin.getLogger().warning(source.getName() + ": command '" + name + "' is already defined, overriding it.");
        }
        commands.put(name, new CommandConfig(name, desc, mc, args, sendOutput, pfx, new ArrayList<>()));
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

    /** Index of the first "=" or ":", whichever comes first. -1 if neither. */
    private static int separatorIndex(String line) {
        int eq = line.indexOf('=');
        int colon = line.indexOf(':');
        if (eq < 0) {
            return colon;
        }
        if (colon < 0) {
            return eq;
        }
        return Math.min(eq, colon);
    }

    private static String normalizeKey(String key) {
        return key.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static boolean isDcKey(String n) {
        return n.equals("dccommand") || n.equals("dccommad")
                || n.equals("discordcommand") || n.equals("discordcommad");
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
