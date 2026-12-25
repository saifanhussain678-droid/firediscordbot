# FIREDISCORD

Connect your **Discord bot** to your **Minecraft server**. Run Minecraft
commands straight from Discord!

- Works on **Minecraft 1.21.5 and newer** (Paper / Spigot / Purpur).
- Drop the jar in `plugins/`, restart, and the `FIREDISCORD` folder is created
  automatically (just like any normal plugin).

## How to use

### 1. Install
Put `FIREDISCORD.jar` into your server's `plugins` folder and start the server.
On first start it creates:

```
plugins/
 └── FIREDISCORD/
      ├── config.yml          <-- put your token / IDs here
      └── commands/           <-- one file per Discord command
           ├── giverank.yml
           └── tps.yml
```

### 2. Fill in `plugins/FIREDISCORD/config.yml`
```yaml
bot-token: "YOUR_BOT_TOKEN"   # Discord Developer Portal -> Bot -> Token
guild-id:  "YOUR_GUILD_ID"    # your Discord server ID (Developer Mode -> Copy Server ID)
client-id: "YOUR_CLIENT_ID"   # Application ID from the Developer Portal
```
Save, then run `/firediscord reload` in-game (or restart). The bot comes online.

### 3. Create Discord commands
Make a `.yml` file inside `plugins/FIREDISCORD/commands/` for every command.

**Example – `/giverank`** (give a LuckPerms rank):
```yaml
discord-command: giverank
description: Give a rank to a player
mc-command: lp user %user% parent set %rank%
args:
  user: The in-game name of the player
  rank: The rank to give
send-output: false
```
In Discord you type `/giverank fire elite` and the server runs
`lp user fire parent set elite`.

**Example – `/tps`** (show server TPS in the channel):
```yaml
discord-command: tps
description: Show the server TPS
mc-command: tps
send-output: true
```
`send-output: true` makes the bot post the command's output back in the channel.

### Placeholders
In `mc-command`, write `%name%`, `{name}` or `(name)` for each argument –
they all get replaced by what the user types in Discord.

### In-game command
`/firediscord reload` – reloads the config and command files and restarts the
bot (permission `firediscord.admin`, default: OP).

## Build it yourself
```bash
mvn clean package
```
The plugin is created at `target/FIREDISCORD.jar` (JDA is shaded inside, so it
works on any server – online or offline).
