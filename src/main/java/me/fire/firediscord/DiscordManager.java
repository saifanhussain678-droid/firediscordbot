package me.fire.firediscord;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.events.guild.GuildJoinEvent;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.events.session.ReadyEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import net.dv8tion.jda.api.requests.GatewayIntent;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Manages the Discord bot: connecting, registering slash commands,
 * handling slash commands and prefix (message) commands.
 *
 * v1.2.0: replies are now sent as rich EMBED boxes (green success / red
 * failure / green TPS), the {@code tps} command is special-cased via
 * reflection (Paper's /tps uses Brigadier feedback that cannot be captured),
 * and player / argument placeholders are validated so a command is never
 * dispatched with an empty value.
 * <p>
 * v1.2.1: prefix commands are matched case-insensitively (!Tps, !TPS ...),
 * slash commands are registered BOTH globally and in the configured guild
 * (plus re-registered when the bot joins a new server), and a global
 * {@code role-id} from config.yml can restrict command usage to members
 * with that role (Administrators always allowed).
 */
public class DiscordManager extends ListenerAdapter {

    // Embed colours
    private static final int COLOR_SUCCESS = 0x2ECC71; // green
    private static final int COLOR_FAILURE = 0xE74C3C; // red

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
            // Prefix (message) commands need the privileged MESSAGE_CONTENT intent.
            boolean anyPrefix = false;
            for (CommandConfig cc : plugin.getCommandManager().all()) {
                if (cc.hasPrefix()) {
                    anyPrefix = true;
                    break;
                }
            }
            JDABuilder builder = JDABuilder.createDefault(token.trim());
            if (anyPrefix) {
                builder.enableIntents(GatewayIntent.MESSAGE_CONTENT);
                plugin.getLogger().warning("FIREDISCORD: prefix commands are configured. You MUST enable the");
                plugin.getLogger().warning(" MESSAGE CONTENT intent in the Discord Developer Portal");
                plugin.getLogger().warning(" (Bot -> Privileged Gateway Intents), otherwise the bot will NOT connect.");
            }
            final JDA started = builder.addEventListeners(this).build();
            this.jda = started;
            plugin.getLogger().info("Connecting to Discord...");
            // If the connection fails (bad token, missing intent ...), JDA shuts itself down.
            // Check after 15 seconds and print a clear, actionable message.
            Bukkit.getScheduler().runTaskLaterAsynchronously(plugin, () -> {
                if (jda != started) {
                    return; // already restarted/reloaded
                }
                if (started.getStatus() == JDA.Status.SHUTDOWN
                        || started.getStatus() == JDA.Status.SHUTTING_DOWN) {
                    handleStartupError(new IllegalStateException("JDA status: " + started.getStatus()));
                }
            }, 300L);
        } catch (Exception e) {
            this.jda = null;
            plugin.getLogger().severe("Could not start the Discord bot: " + e.getMessage());
        }
    }

    /** Logs a clear, actionable message if the bot could not connect. */
    private void handleStartupError(Throwable t) {
        String msg = String.valueOf(t.getMessage()).toUpperCase(Locale.ROOT);
        if (msg.contains("401") || msg.contains("AUTHENTICATION") || msg.contains("TOKEN")) {
            plugin.getLogger().severe("FIREDISCORD: the bot-token is WRONG. Copy the token again from the Discord Developer Portal and run /firediscord reload.");
        } else if (msg.contains("DISALLOWED_INTENT") || msg.contains("PRIVILEGED")) {
            plugin.getLogger().severe("FIREDISCORD: prefix commands need the MESSAGE CONTENT intent. Enable it in the Discord Developer Portal (Bot -> Privileged Gateway Intents), then restart.");
        } else if (msg.contains("SHUTDOWN")) {
            plugin.getLogger().severe("FIREDISCORD: the bot disconnected during startup (wrong token, or the bot has no internet access).");
        } else {
            plugin.getLogger().severe("FIREDISCORD: Discord connection failed: " + t);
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

    /** When the bot is invited to a new server, register the commands there too. */
    @Override
    public void onGuildJoin(GuildJoinEvent event) {
        plugin.getLogger().info("FIREDISCORD: bot joined Discord server '" + event.getGuild().getName()
                + "' - registering slash commands there...");
        registerCommands();
    }

    /**
     * Registers ALL commands as slash commands in BOTH scopes:
     * <ul>
     *   <li><b>Guild</b> (if guild-id is set) - appears INSTANTLY in your server.</li>
     *   <li><b>Global</b> - fallback, works in every server the bot is in
     *       (Discord can take up to ~1 hour to show global commands).</li>
     * </ul>
     * Guild commands take precedence inside that server, so there are no duplicates.
     */
    private void registerCommands() {
        if (jda == null) {
            return;
        }
        List<SlashCommandData> list = new ArrayList<>();
        List<String> names = new ArrayList<>();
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
            names.add("/" + cc.getName());
        }
        if (list.isEmpty()) {
            plugin.getLogger().warning("FIREDISCORD: no commands to register! Check commands/multi_commands.yml");
            return;
        }
        plugin.getLogger().info("FIREDISCORD: registering " + list.size() + " slash command(s): " + String.join(", ", names));

        // 1) Global registration (fallback - works everywhere the bot is)
        jda.updateCommands().addCommands(list).queue(
                ok -> plugin.getLogger().info("FIREDISCORD: global slash commands registered (" + ok.size()
                        + "). NOTE: global commands can take up to ~1 hour to appear in Discord."),
                err -> plugin.getLogger().warning("FIREDISCORD: could not register global commands: " + err.getMessage()));

        // 2) Guild registration (instant in your server) if guild-id is set
        String guildId = plugin.getConfig().getString("guild-id");
        if (guildId != null && !guildId.isBlank()
                && !guildId.trim().toUpperCase(Locale.ROOT).startsWith("YOUR_GUILD_ID")) {
            try {
                long id = Long.parseLong(guildId.trim());
                Guild guild = jda.getGuildById(id);
                if (guild != null) {
                    registerGuildCommands(guild, list);
                } else {
                    plugin.getLogger().warning("FIREDISCORD: the bot is not in Discord server " + id
                            + " yet. Global commands are registered as fallback - invite the bot to that server,"
                            + " then run /firediscord reload.");
                    retryGuildRegistration(id, list, 1);
                }
            } catch (NumberFormatException e) {
                plugin.getLogger().warning("FIREDISCORD: guild-id '" + guildId
                        + "' is not a valid ID - using global commands only.");
            }
        } else {
            plugin.getLogger().info("FIREDISCORD: no guild-id set - slash commands registered globally"
                    + " (up to ~1 hour to appear). Set guild-id in config.yml for instant commands in your server.");
        }
    }

    private void registerGuildCommands(Guild guild, List<SlashCommandData> list) {
        guild.updateCommands().addCommands(list).queue(
                ok -> plugin.getLogger().info("FIREDISCORD: registered " + ok.size()
                        + " slash command(s) in your Discord server '" + guild.getName() + "' (instant)."),
                err -> plugin.getLogger().warning("FIREDISCORD: could not register commands in server '"
                        + guild.getName() + "': " + err.getMessage()
                        + " - make sure the bot is in that server and has permission to manage commands."));
    }

    private void retryGuildRegistration(long id, List<SlashCommandData> list, int attempt) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (jda == null) {
                return;
            }
            Guild guild = jda.getGuildById(id);
            if (guild != null) {
                registerGuildCommands(guild, list);
            } else if (attempt < 6) {
                retryGuildRegistration(id, list, attempt + 1);
            } else {
                plugin.getLogger().warning("FIREDISCORD: still not in Discord server " + id
                        + ". Use /firediscord reload after inviting the bot.");
            }
        }, 400L); // 20 seconds
    }

    /** Handles /name slash commands. */
    @Override
    public void onSlashCommandInteraction(SlashCommandInteractionEvent event) {
        CommandConfig cc = plugin.getCommandManager().get(event.getName());
        if (cc == null) {
            event.replyEmbeds(errorEmbed("❌ Unknown command", "Unknown command: /" + event.getName())).setEphemeral(true).queue();
            return;
        }
        if (!isAllowed(cc, event.getMember())) {
            event.replyEmbeds(noPermissionEmbed()).setEphemeral(true).queue();
            return;
        }
        Map<String, String> args = new LinkedHashMap<>();
        for (String argName : cc.getArgs().keySet()) {
            // Bug 1 fix: capture the option value exactly, never leave it null.
            String value = "";
            if (event.getOption(argName) != null && event.getOption(argName).getAsString() != null) {
                value = event.getOption(argName).getAsString();
            }
            args.put(argName, value);
        }
        event.deferReply().queue();
        execute(cc, args, embed -> event.getHook().editOriginalEmbeds(embed).queue());
    }

    /** Handles prefix messages like "!tps" or "!giverank fire elite". */
    @Override
    public void onMessageReceived(MessageReceivedEvent event) {
        if (event.getAuthor().isBot()) {
            return;
        }
        String content = event.getMessage().getContentRaw();
        if (content == null || content.isEmpty()) {
            return; // MESSAGE_CONTENT intent not enabled -> no content available
        }
        content = content.trim();
        for (CommandConfig cc : plugin.getCommandManager().all()) {
            if (!cc.hasPrefix()) {
                continue;
            }
            String trigger = cc.getPrefix() + cc.getName();
            // Case-insensitive match, so !Tps, !TPS, !tPs all work (not just !tps)
            if (!content.regionMatches(true, 0, trigger, 0, trigger.length())) {
                continue;
            }
            // the character right after the trigger must be a space or the end,
            // so "!tpsfoo" does not trigger "!tps"
            if (content.length() > trigger.length() && !Character.isWhitespace(content.charAt(trigger.length()))) {
                continue;
            }
            if (!isAllowed(cc, event.getMember())) {
                event.getChannel().sendMessageEmbeds(noPermissionEmbed()).queue();
                return;
            }
            // arguments = the words after the trigger, mapped to %placeholders% in order
            String argText = content.substring(trigger.length()).trim();
            String[] parts = argText.isEmpty() ? new String[0] : argText.split("\\s+");
            Map<String, String> args = new LinkedHashMap<>();
            int i = 0;
            for (String argName : cc.getArgs().keySet()) {
                args.put(argName, i < parts.length ? parts[i] : "");
                i++;
            }
            execute(cc, args, embed -> event.getChannel().sendMessageEmbeds(embed).queue());
            return; // only the first matching command
        }
    }

    /**
     * Builds the mc-command (replacing placeholders), validates the arguments,
     * runs it on the main thread and replies with a rich embed box.
     */
    private void execute(CommandConfig cc, Map<String, String> args, Consumer<MessageEmbed> reply) {
        String mcCommand = cc.getMcCommand();
        for (Map.Entry<String, String> arg : args.entrySet()) {
            String value = arg.getValue() == null ? "" : arg.getValue().replace("\n", " ").replace("\r", " ");
            mcCommand = replacePlaceholder(mcCommand, arg.getKey(), value);
        }
        final String finalCommand = mcCommand;

        plugin.getLogger().info("FIREDISCORD: executing /" + cc.getName()
                + " as console: " + finalCommand);

        // TPS special-case: Paper's /tps uses Brigadier feedback that can't be captured,
        // so read the TPS array directly via reflection. If that fails, fall back to
        // dispatching the command and showing whatever output we captured.
        if (isTpsCommand(cc, finalCommand)) {
            double[] tps = getServerTps();
            if (tps != null && tps.length >= 3) {
                reply.accept(buildTpsEmbed(cc, args, tps));
                return;
            }
            // fallback: run the command normally and capture its output
        }

        // Bug 1 fix: never dispatch a command with an empty required argument
        // (this is what produced the broken "lp user  parent set elite" command).
        List<String> missing = new ArrayList<>();
        for (Map.Entry<String, String> e : args.entrySet()) {
            if (e.getValue() == null || e.getValue().isBlank()) {
                missing.add(e.getKey());
            }
        }
        if (!missing.isEmpty()) {
            String human = missing.stream().map(this::prettyFieldName).collect(Collectors.joining(", "));
            reply.accept(buildEmbed(cc, args, finalCommand,
                    Collections.emptyList(), "Missing argument(s): " + human + "."));
            return;
        }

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
                reply.accept(buildEmbed(cc, args, finalCommand, output,
                        "Command failed: " + e.getMessage()));
                return;
            }
            reply.accept(buildEmbed(cc, args, finalCommand, output, null));
        });
    }

    /** Builds the reply embed (GREEN success / RED failure). */
    private MessageEmbed buildEmbed(CommandConfig cc, Map<String, String> args, String mcCommand,
                                    List<String> output, String error) {
        boolean failure = error != null;
        EmbedBuilder b = new EmbedBuilder();
        b.setColor(failure ? COLOR_FAILURE : COLOR_SUCCESS);
        b.setTitle((failure ? "❌ " : "✅ ") + cc.getName());

        // Fields (e.g. Player / Rank for giverank, Player/X/Y/Z for tp ...)
        for (Map.Entry<String, String> e : args.entrySet()) {
            String val = (e.getValue() == null || e.getValue().isBlank()) ? "—" : e.getValue();
            b.addField(prettyFieldName(e.getKey()), val, true);
        }

        if (failure) {
            b.setDescription("**Error:** " + error);
        } else if (!output.isEmpty()) {
            String text = String.join("\n", output).trim();
            if (text.length() > 1900) {
                text = text.substring(0, 1900) + "\n… (truncated)";
            }
            b.setDescription(text);
        } else {
            b.setDescription("Command executed successfully.\n`" + mcCommand + "`");
        }

        b.setFooter("FIREDISCORD");
        b.setTimestamp(Instant.now());
        return b.build();
    }

    /** Builds the TPS embed (GREEN) using the values read via reflection. */
    private MessageEmbed buildTpsEmbed(CommandConfig cc, Map<String, String> args, double[] tps) {
        String numbers = String.format(Locale.ROOT, "%.1f, %.1f, %.1f", tps[0], tps[1], tps[2]);
        EmbedBuilder b = new EmbedBuilder();
        b.setColor(COLOR_SUCCESS);
        b.setTitle("📊 TPS - " + numbers);
        b.setDescription(String.format(Locale.ROOT,
                "TPS from last 1m, 5m, 15m: %.1f, %.1f, %.1f", tps[0], tps[1], tps[2]));
        b.setFooter("FIREDISCORD");
        b.setTimestamp(Instant.now());
        return b.build();
    }

    /** Reads the server TPS array via reflection (no Brigadier capture needed). */
    private double[] getServerTps() {
        // 1) Bukkit.getTPS() (Paper / Spigot API) - directly gives the double[] array
        try {
            Method m = Bukkit.getServer().getClass().getMethod("getTPS");
            Object v = m.invoke(Bukkit.getServer());
            if (v instanceof double[] && ((double[]) v).length >= 3) {
                double[] t = (double[]) v;
                return new double[]{t[0], t[1], t[2]};
            }
        } catch (Throwable ignored) {
            // fall through to NMS / TpsManager lookups
        }
        // 2) org.spigotmc.TpsManager via NMS server field (classic Spigot/Paper on older versions)
        try {
            Object craftServer = Bukkit.getServer();
            Object nmsServer = craftServer.getClass().getMethod("getServer").invoke(craftServer);
            Object tpsManager = null;
            Field tmField = findField(nmsServer.getClass(), "tpsManager");
            if (tmField != null) {
                tpsManager = tmField.get(nmsServer);
            }
            if (tpsManager != null) {
                Field recent = findField(tpsManager.getClass(), "recentTps");
                if (recent != null) {
                    Object v = recent.get(tpsManager);
                    if (v instanceof double[] && ((double[]) v).length >= 3) {
                        return (double[]) v;
                    }
                }
            }
        } catch (Throwable ignored) {
            // fall through
        }
        // 3) plain NMS fields on the MinecraftServer object
        try {
            Object craftServer = Bukkit.getServer();
            Object nmsServer = craftServer.getClass().getMethod("getServer").invoke(craftServer);
            Field f = findField(nmsServer.getClass(), "recentTps", "tps");
            if (f != null) {
                Object v = f.get(nmsServer);
                if (v instanceof double[] && ((double[]) v).length >= 3) {
                    return (double[]) v;
                }
            }
        } catch (Throwable ignored) {
            // fall through
        }
        plugin.getLogger().warning("FIREDISCORD: could not read server TPS via reflection - trying the tps command output instead.");
        return null;
    }

    /** Finds a field (public or private) in the class or any superclass. */
    private static Field findField(Class<?> clazz, String... names) {
        Class<?> c = clazz;
        while (c != null && c != Object.class) {
            for (String name : names) {
                try {
                    Field f = c.getDeclaredField(name);
                    f.setAccessible(true);
                    return f;
                } catch (NoSuchFieldException ignored) {
                    // try next name
                }
            }
            c = c.getSuperclass();
        }
        return null;
    }

    private boolean isTpsCommand(CommandConfig cc, String finalCommand) {
        if (cc.getName().equalsIgnoreCase("tps")) {
            return true;
        }
        String c = finalCommand.trim();
        return c.equalsIgnoreCase("tps")
                || c.equalsIgnoreCase("/tps")
                || c.equalsIgnoreCase("minecraft:tps");
    }

    private MessageEmbed errorEmbed(String title, String description) {
        EmbedBuilder b = new EmbedBuilder();
        b.setColor(COLOR_FAILURE);
        b.setTitle(title);
        b.setDescription(description);
        b.setFooter("FIREDISCORD");
        b.setTimestamp(Instant.now());
        return b.build();
    }

    /** Turns an argument key into a nice field label (Player, Rank, X, Y, Z ...). */
    private String prettyFieldName(String key) {
        switch (key.toLowerCase(Locale.ROOT)) {
            case "player":
            case "user":
            case "target":
                return "Player";
            case "rank":
            case "group":
                return "Rank";
            case "x":
                return "X";
            case "y":
                return "Y";
            case "z":
                return "Z";
            case "world":
                return "World";
            default:
                return key.substring(0, 1).toUpperCase(Locale.ROOT) + key.substring(1);
        }
    }

    /**
     * Permission check for a command.
     * <p>
     * Rules (in order):
     * <ol>
     *   <li>Server owner / Discord Administrator -&gt; always allowed.</li>
     *   <li>If {@code role-id} is set in config.yml (one or more IDs, comma separated),
     *       the member MUST have at least one of those roles.</li>
     *   <li>If the command has its own allowed-roles list, the member must have one of those.</li>
     *   <li>Otherwise everyone is allowed.</li>
     * </ol>
     */
    private boolean isAllowed(CommandConfig cc, Member member) {
        // 1) Administrators / server owner always have access
        if (member != null && (member.isOwner()
                || member.hasPermission(Permission.ADMINISTRATOR))) {
            return true;
        }
        // 2) Global role-id from config.yml
        List<String> globalRoles = getConfiguredRoleIds();
        if (!globalRoles.isEmpty()) {
            if (member == null) {
                return false;
            }
            for (Role role : member.getRoles()) {
                if (globalRoles.contains(role.getId())) {
                    return true;
                }
            }
            return false; // role-id is set but the member does not have that role
        }
        // 3) Per-command allowed roles (optional)
        List<String> roles = cc.getAllowedRoles();
        if (roles != null && !roles.isEmpty()) {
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
        // 4) No restrictions configured
        return true;
    }

    /** Reads role-id / roleid / allowed-roles from config.yml (comma separated IDs allowed). */
    private List<String> getConfiguredRoleIds() {
        String raw = null;
        for (String key : new String[]{"role-id", "roleid", "role_id", "allowed-roles", "allowed-role"}) {
            String v = plugin.getConfig().getString(key);
            if (v != null && !v.isBlank()) {
                raw = v;
                break;
            }
        }
        List<String> ids = new ArrayList<>();
        if (raw == null) {
            return ids;
        }
        for (String part : raw.split("[,\\s]+")) {
            String id = part.trim();
            if (id.isEmpty() || id.equalsIgnoreCase("YOUR_ROLE_ID") || id.equalsIgnoreCase("0")) {
                continue;
            }
            // role id must be numeric (Discord snowflake)
            if (id.matches("\\d{5,25}")) {
                ids.add(id);
            } else {
                plugin.getLogger().warning("FIREDISCORD: role-id '" + id + "' in config.yml is not a valid Discord role ID.");
            }
        }
        if (ids.isEmpty() && raw != null && !raw.toUpperCase(Locale.ROOT).startsWith("YOUR_ROLE_ID")) {
            plugin.getLogger().warning("FIREDISCORD: role-id is set in config.yml but no valid numeric role ID was found"
                    + " - command permissions will be ignored.");
        }
        return ids;
    }

    /** Sends the "no permission" embed reply; ephemeral for slash commands. */
    private MessageEmbed noPermissionEmbed() {
        return errorEmbed("❌ No Permission", "You don't have permission to use this command.");
    }

    /** Replaces %name%, {name} and (name) (with optional inner spaces) with the value. */
    private static String replacePlaceholder(String command, String key, String value) {
        String quoted = Pattern.quote(key);
        String replacement = Matcher.quoteReplacement(value);
        command = Pattern.compile("%" + quoted + "%", Pattern.CASE_INSENSITIVE).matcher(command).replaceAll(replacement);
        command = Pattern.compile("\\{\\s*" + quoted + "\\s*\\}").matcher(command).replaceAll(replacement);
        command = Pattern.compile("\\(\\s*" + quoted + "\\s*\\)").matcher(command).replaceAll(replacement);
        return command;
    }
}
