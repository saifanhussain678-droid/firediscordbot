# FIREDISCORD

Connect your **Discord bot** to your **Minecraft server**. Run Minecraft
commands straight from Discord — as **slash commands** (`/tps`) or with a
**prefix** (`!tps`, like normal bots).

- Works on **Minecraft 1.20+** (Paper / Spigot / Purpur), Java 17+.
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
      └── commands/
           └── multi_commands.yml   <-- ALL your commands go in this one file
```

### 2. Fill in `plugins/FIREDISCORD/config.yml`
```yaml
bot-token: "YOUR_BOT_TOKEN"   # Discord Developer Portal -> Bot -> Token
guild-id:  "YOUR_GUILD_ID"    # your Discord server ID (Developer Mode -> Copy Server ID)
client-id: "YOUR_CLIENT_ID"   # Application ID from the Developer Portal
```
Save, then run `/firediscord reload` in-game (or restart). The bot comes online.

### 3. Add commands in `commands/multi_commands.yml`
Just **copy these 2 lines** and paste as many times as you want:

```
dc-command = <name in Discord>
mc-command = <Minecraft command to run>
```

Example — a whole file with several commands:

```
dc-command = giverank
mc-command = lp user %user% parent set %rank%
prefix = !

dc-command = tps
mc-command = tps
prefix = !
send-output = true

dc-command = list
mc-command = list
prefix = !
send-output = true

dc-command = status
mc-command = status
prefix = !
send-output = true
```

- **dc-command** – the command name. Run it in Discord as `/name` (slash) or
  with the prefix below.
- **mc-command** – the command that runs on the server. Use `%word%` for
  arguments; each `%word%` becomes an option you fill in Discord.
  `mc-command = lp user %user% parent set %rank%` → `/giverank <user> <rank>`.
- **prefix** – *(optional)* a symbol so the command also works as a normal
  message, e.g. `prefix = !` → type `!tps` in Discord.
- **send-output** – *(optional)* the command's output is posted in the channel
  **by default**. Put `send-output = false` if you do NOT want the output shown.

Lines starting with `#` are comments, blank lines are ignored.

### ⚠️ Prefix commands need one extra setting
To use prefixes (`!tps`), enable the **MESSAGE CONTENT** intent:
Discord Developer Portal → your Application → **Bot** → **Privileged Gateway
Intents** → turn on **MESSAGE CONTENT INTENT** → Save.
(Without it, slash commands `/tps` still work, but `!tps` will not.)

### In-game command
`/firediscord reload` – reloads the config and commands and restarts the bot
(permission `firediscord.admin`, default: OP).

## Build it yourself
```bash
mvn clean package
```
The plugin is created at `target/FIREDISCORD.jar` (JDA is shaded inside, so it
works on any server – online or offline).
