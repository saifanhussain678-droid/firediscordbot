package me.fire.firediscord;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.session.ReadyEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Manages the Discord bot: connecting, registering slash commands and handling them.
 */
public class DiscordManager extends ListenerAdapter {

    private final FIREDISCORD plugin;
    private JDA jda;

    public DiscordManager(FIREDISCORD plugin) {
        this.plugin = plugin;
    }

    /** Starts (or restarts) the bot using the token from config.yml. */
    public void start() {
        String token = plugin.getConfig().getString("bot-token");
        if (token == null || token.isBlank()
                || token.trim().toUpperCase(Locale.ROOT).startsWith("YOUR_BOT_TOKEN")) {
            plugin.getLogger().warning("=================================================");
            plugin.getLogger().warning(" FIREDISCORD: bot-token is not set!");
            plugin.getLogger().warning(" Open plugins/FIREDISCORD/config.yml, paste your");
            plugin.getLogger().warning(" Discord bot token, then run /firediscord reload.");
            plugin.getLogger().warning("=================================================");
            return;
        }
        try {
            this.jda = JDABuilder.createDefault(token.trim())
                    .addEventListeners(this)
                    .build();
            plugin.getLogger().info("Connecting to Discord...");
        } catch (Exception e) {
            this.jda = null;
            plugin.getLogger().severe("Could not start the Discord bot: " + e.getMessage());
        }
    }

    public void shutdown() {
        if (jda != null) {
            try {
                jda.shutdown();
            } catch (Exception ignored) {
                // ignore
            }
            jda = null;
        }
    }

    @Override
    public void onReady(ReadyEvent event) {
        plugin.getLogger().info("FIREDISCORD: Discord bot is ONLINE as " + event.getJDA().getSelfUser().getName() + "!");
        registerCommands();
    }

    private void registerCommands() {
        if (jda == null) {
            return;
        }
        List<SlashCommandData> list = new ArrayList<>();
        for (CommandConfig cc : plugin.getCommandManager().all()) {
            SlashCommandData data = Commands.slash(cc.getName(), cc.getDescription());
            List<OptionData> options = new ArrayList<>();
            for (Map.Entry<String, String> arg : cc.getArgs().entrySet()) {
                options.add(new OptionData(OptionType.STRING, arg.getKey(), arg.getValue(), true));
            }
            if (!options.isEmpty()) {
                data = data.addOptions(options);
            }
            list.add(data);
        }

        String guildId = plugin.getConfig().getString("guild-id");
        if (guildId != null && !guildId.isBlank()
                && !guildId.trim().toUpperCase(Locale.ROOT).startsWith("YOUR_GUILD_ID")) {
            try {
                long id = Long.parseLong(guildId.trim());
                Guild guild = jda.getGuildById(id);
                if (guild != null) {
                    guild.updateCommands().addCommands(list).queue(
                            ok -> plugin.getLogger().info("FIREDISCORD: registered " + list.size()
                                    + " command(s) in your Discord server."),
                            err -> plugin.getLogger().warning("FIREDISCORD: could not register commands in the Discord server: "
                                    + err.getMessage()));
                    return;
                }
                plugin.getLogger().warning("FIREDISCORD: the bot is not in Discord server " + id
                        + " yet. Invite the bot and the commands will be registered automatically.");
                retryGuildRegistration(id, list, 1);
                return;
            } catch (NumberFormatException e) {
                plugin.getLogger().warning("FIREDISCORD: guild-id '" + guildId + "' is not a valid ID.");
            }
        }
        // No valid guild id: register globally (can take up to 1 hour to appear in Discord)
        jda.updateCommands().addCommands(list).queue(
                ok -> plugin.getLogger().info("FIREDISCORD: registered " + list.size() + " global command(s)."),
                err -> plugin.getLogger().warning("FIREDISCORD: could not register global commands: " + err.getMessage()));
    }

    private void retryGuildRegistration(long id, List<SlashCommandData> list, int attempt) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (jda == null) {
                return;
            }
            Guild guild = jda.getGuildById(id);
            if (guild != null) {
                guild.updateCommands().addCommands(list).queue(
                        ok -> plugin.getLogger().info("FIREDISCORD: registered " + list.size()
                                + " command(s) in your Discord server."),
                        err -> plugin.getLogger().warning("FIREDISCORD: could not register commands: " + err.getMessage()));
            } else if (attempt < 6) {
                retryGuildRegistration(id, list, attempt + 1);
            } else {
                plugin.getLogger().warning("FIREDISCORD: still not in Discord server " + id
                        + ". Use /firediscord reload after inviting the bot.");
            }
        }, 400L); // 20 seconds
    }

    @Override
    public void onSlashCommandInteraction(SlashCommandInteractionEvent event) {
        CommandConfig cc = plugin.getCommandManager().get(event.getName());
        if (cc == null) {
            event.reply("Unknown command: /" + event.getName()).setEphemeral(true).queue();
            return;
        }
        if (!isAllowed(cc, event.getMember())) {
            event.reply("You are not allowed to use this command.").setEphemeral(true).queue();
            return;
        }

        // Replace placeholders like %user%, {user} or (user) with what the user typed in Discord
        String mcCommand = cc.getMcCommand();
        for (Map.Entry<String, String> arg : cc.getArgs().entrySet()) {
            String value = "";
            if (event.getOption(arg.getKey()) != null && event.getOption(arg.getKey()).getAsString() != null) {
                value = event.getOption(arg.getKey()).getAsString().replace("\n", " ").replace("\r", " ");
            }
            mcCommand = replacePlaceholder(mcCommand, arg.getKey(), value);
        }

        final String finalCommand = mcCommand;
        event.deferReply().queue();

        // Minecraft commands must run on the main server thread
        Bukkit.getScheduler().runTask(plugin, () -> {
            List<String> output = new ArrayList<>();
            try {
                if (cc.isSendOutput()) {
                    CommandSender sender = CapturedSender.wrap(Bukkit.getConsoleSender(), output);
                    Bukkit.dispatchCommand(sender, finalCommand);
                } else {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), finalCommand);
                }
            } catch (Exception e) {
                event.getHook().editOriginal("Command failed: " + e.getMessage()).queue();
                return;
            }
            event.getHook().editOriginal(buildReply(cc, finalCommand, output)).queue();
        });
    }

    private String buildReply(CommandConfig cc, String mcCommand, List<String> output) {
        if (cc.isSendOutput() && !output.isEmpty()) {
            String text = String.join("\n", output).trim();
            if (text.length() > 1800) {
                text = text.substring(0, 1800) + "\n... (truncated)";
            }
            return "```\n" + text + "\n```";
        }
        if (cc.isSendOutput()) {
            return "Command executed: `" + mcCommand + "` (no output)";
        }
        return "Command executed: `" + mcCommand + "`";
    }

    private boolean isAllowed(CommandConfig cc, Member member) {
        List<String> roles = cc.getAllowedRoles();
        if (roles == null || roles.isEmpty()) {
            return true;
        }
        if (member == null) {
            return false;
        }
        for (Role role : member.getRoles()) {
            if (roles.contains(role.getId())) {
                return true;
            }
        }
        return false;
    }

    /** Replaces %name%, {name} and (name) (with optional inner spaces) with the value. */
    private static String replacePlaceholder(String command, String key, String value) {
        String quoted = Pattern.quote(key);
        String replacement = Matcher.quoteReplacement(value);
        command = Pattern.compile("%" + quoted + "%", Pattern.CASE_INSENSITIVE).matcher(command).replaceAll(replacement);
        command = Pattern.compile("\\{\\s*" + quoted + "\\s*\\}", Pattern.CASE_INSENSITIVE).matcher(command).replaceAll(replacement);
        command = Pattern.compile("\\(\\s*" + quoted + "\\s*\\)", Pattern.CASE_INSENSITIVE).matcher(command).replaceAll(replacement);
        return command;
    }
}
