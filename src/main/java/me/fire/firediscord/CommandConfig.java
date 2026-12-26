package me.fire.firediscord;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * One Discord command mapped to one Minecraft command.
 * It can be triggered two ways:
 *  - as a slash command:  /name
 *  - as a prefix message:  <prefix>name   (e.g. "!tps"), if a prefix is set
 */
public class CommandConfig {

    private final String name;
    private final String description;
    private final String mcCommand;
    private final Map<String, String> args;
    private final boolean sendOutput;
    private final String prefix;
    private final List<String> allowedRoles;

    public CommandConfig(String name, String description, String mcCommand,
                         Map<String, String> args, boolean sendOutput, String prefix,
                         List<String> allowedRoles) {
        this.name = name;
        this.description = description;
        this.mcCommand = mcCommand;
        this.args = Collections.unmodifiableMap(args);
        this.sendOutput = sendOutput;
        this.prefix = prefix;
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

    /** Argument name -> description, in the order they appear in the mc-command. */
    public Map<String, String> getArgs() {
        return args;
    }

    /** If true, the bot sends the command's output back to the Discord channel. */
    public boolean isSendOutput() {
        return sendOutput;
    }

    /** Prefix for the message trigger (e.g. "!"). Null/empty = slash command only. */
    public String getPrefix() {
        return prefix;
    }

    public boolean hasPrefix() {
        return prefix != null && !prefix.isEmpty();
    }

    /** Discord role IDs that are allowed to run this command. Empty = everyone. */
    public List<String> getAllowedRoles() {
        return allowedRoles;
    }
}
