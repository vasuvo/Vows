# ATDis Player Name Color Context

## Server

- Server name: **ATDis**
- HypeServ instance: **ATDisc**
- Software: **Paper**
- Current runtime at last inspection: **Minecraft/Paper 26.2**
- Public Java address: `atdisc.hype.surf`

Before making changes based on server state, inspect:

- `/logs/latest.log`
- `/plugins`
- Relevant plugin configuration directories

Do not assume an old plugin folder means the plugin is active. Confirm active plugins in the startup section of `/logs/latest.log`.

## Relevant active plugins

The current live startup log showed these relevant plugins enabled:

- **LuckPerms 5.5.32**
- **Vault 1.7.3**
- **PlaceholderAPI 2.12.3**
- **InteractiveChat 2026.1.1.0**
- **InteractiveChatDiscordSrvAddon 2026.1.1.0**
- **DiscordSRV 1.30.5**
- **ProtocolLib 5.4.0**
- **ViaVersion / ViaBackwards**
- **Geyser / Floodgate**
- **WorldGuard**
- **WorldGuardExtraFlagsPlus**
- **modern-essentials**
- Various Vane modules

Important confirmed integrations:

- LuckPerms registered its Vault permission and chat hook.
- InteractiveChat hooked into LuckPerms, DiscordSRV, Floodgate, ViaVersion, and PlaceholderAPI.
- DiscordSRV enabled its LuckPerms and PlaceholderAPI hooks.
- WorldGuardExtraFlagsPlus uses Minecraft scoreboard teams for its collision flag and explicitly lists **TAB** as a supported team-management plugin.

## Recommended architecture

Use one plugin for each responsibility:

| Component | Responsibility |
|---|---|
| LuckPerms | Store player/group prefixes, suffixes, and color metadata |
| TAB | Render colored player names in the Tab/player list |
| Chat formatter | Render LuckPerms metadata in in-game chat |
| InteractiveChat | Add item links, mentions, hover/click events, and packet processing |
| DiscordSRV | Bridge chat to Discord |
| WorldGuardExtraFlagsPlus | Region/collision behavior |

### Main recommendation

Install **TAB** for player-list formatting.

Use **LuckPerms as the single source of truth** for colors. Do not install another plugin that independently stores player colors or manages its own rank system.

Initially configure TAB only for the player list. Avoid enabling overhead nametags or TAB collision management until the player-list setup is confirmed working, because scoreboard-team ownership can conflict with other plugins.

For chat, use a lightweight formatter that explicitly supports the current Paper 26.x chat API and LuckPerms/Vault or PlaceholderAPI. InteractiveChat should process the formatted message afterward.

## LuckPerms color commands

LuckPerms prefixes can contain only a color code. This colors the following player name without showing a visible rank label.

### Group colors

```text
/lp group admin meta setprefix 100 "&c"
/lp group moderator meta setprefix 90 "&9"
/lp group member meta setprefix 10 "&7"
```

Examples:

- `&c` = red
- `&9` = blue
- `&7` = gray
- `&d` = light purple
- `&a` = green
- `&6` = gold

### Prefix with visible rank text

```text
/lp group admin meta setprefix 100 "&c[Admin] "
```

This displays the red `[Admin] ` prefix and usually leaves the player name red unless the display format resets the color.

### Individual player color

```text
/lp user PlayerName meta setprefix 200 "&d"
```

The priority number determines which prefix wins. Higher-priority prefixes normally take precedence.

### Remove a prefix

```text
/lp group admin meta removeprefix 100 "&c"
/lp user PlayerName meta removeprefix 200 "&d"
```

Use `/lp editor` when managing several groups or users is easier through the LuckPerms web editor.

## TAB configuration concept

TAB should consume LuckPerms metadata instead of maintaining separate colors.

Typical formatting concept:

```yaml
tabprefix: "%luckperms_prefix%"
customtabname: "%player_name%"
tabsuffix: "%luckperms_suffix%"
```

The exact file and key layout depends on the installed TAB version. Verify against that release's generated config.

A combined format may also be used:

```text
%luckperms_prefix%%player_name%%luckperms_suffix%
```

## Chat formatting concept

A compatible chat formatter should render something similar to:

```text
%luckperms_prefix%%player_name%%luckperms_suffix% &7» &f{message}
```

Or, in a MiniMessage/Adventure-based formatter:

```text
<luckperms_prefix><player_name><luckperms_suffix> <dark_gray>» <white><message>
```

Required characteristics:

- Supports current Paper 26.x chat events/components
- Supports LuckPerms directly, Vault, or PlaceholderAPI
- Preserves Adventure components
- Does not take ownership of scoreboard teams or player-list names
- Works alongside InteractiveChat rather than replacing it

## Existing InteractiveChat settings relevant to compatibility

Current configuration includes:

- Chat packet processing enabled
- Chat event priority: `HIGH`
- `UsePaperModernChatEvent: false`
- `UseBukkitDisplayName: true`
- `UseEssentialsNicknames: true`
- Player-name hover/click interactions enabled
- Player-name tooltip uses `%vault_prefix%%player_name%`

InteractiveChat is an augmentation layer, not the primary chat formatter.

## Compatibility cautions

- The server runs Paper/Minecraft **26.2**, so do not assume older 1.21.x chat plugins are compatible.
- ProtocolLib reports that 26.2 has not yet been tested.
- Several Vane modules are old 1.21.1 builds.
- WorldGuardExtraFlagsPlus can use scoreboard teams. TAB is specifically listed as supported.
- Avoid installing multiple plugins that all manage:
  - scoreboard teams
  - player-list names
  - display names
  - chat prefixes
  - nicknames

## Preferred implementation sequence

1. Verify the current startup log and active plugin list.
2. Install a Paper 26.x-compatible TAB build.
3. Restart the server fully.
4. Confirm TAB loads and enables in `/logs/latest.log`.
5. Configure TAB to display LuckPerms prefix + player name + suffix.
6. Set test colors using LuckPerms.
7. Verify player-list behavior.
8. Install/configure a compatible lightweight chat formatter.
9. Confirm InteractiveChat features and DiscordSRV bridging still work.
10. Only then consider overhead nametag formatting.

Do not use `/reload` for this setup. Perform a full restart after adding or replacing plugins.
