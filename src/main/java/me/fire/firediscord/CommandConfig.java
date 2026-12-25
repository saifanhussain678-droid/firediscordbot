package me.fire.firediscord;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * One Discord slash command mapped to one Minecraft command.
 * Loaded from a .yml file inside plugins/FIREDISCORD/commands/
 */
public class CommandConfig {

    private final String name;
    private final String description;
    private final String mcCommand;
    private final Map<String, String> args;
    private final boolean sendOutput;
    private final List<String> allowedRoles;

    public CommandConfig(String name, String description, String mcCommand,
                         Map<String, String> args, boolean sendOutput, List<String> allowedRoles) {
        this.name = name;
        this.description = description;
        this.mcCommand = mcCommand;
        this.args = Collections.unmodifiableMap(args);
        this.sendOutput = sendOutput;
        this.allowedRoles = allowedRoles;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public String getMcCommand() {
        return mcCommand;
    }

    /** Argument name -> description, in the order they should appear in Discord. */
    public Map<String, String> getArgs() {
        return args;
    }

    /** If true, the bot sends the command's output back to the Discord channel. */
    public boolean isSendOutput() {
        return sendOutput;
    }

    /** Discord role IDs that are allowed to run this command. Empty = everyone. */
    public List<String> getAllowedRoles() {
        return allowedRoles;
    }
}
