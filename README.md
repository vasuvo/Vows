# Vows

A PaperMC plugin for per-player PvP opt-in, wrapped in roleplay flavor: every player swears
one of two vows.

- **Vow of Peace** — non-combatant. Cannot damage other players; cannot be damaged by them.
- **Vow of Conflict** — combatant. Can fight (and be fought by) other active Vow of Conflict
  players, and gains bonus maximum health (5 hearts by default) as a standing incentive.

The server runs with `keepInventory` **on**. Vows punches exactly one hole in it: a Vow of
Conflict player killed *by another player* drops their full inventory and XP as if the
gamerule were off. Every other death (mobs, falls, lava, suicide) keeps everything.

**Target server:** Paper **26.2** (post-1.21.11, year-based versioning). Requires Java 25.

## Commands

| Command | Alias | Permission | Effect |
|---|---|---|---|
| `/vowofconflict` | `/conflict` | `vows.use` | Swear the Vow of Conflict (10s grace period) |
| `/vowofpeace` | `/peace` | `vows.use` | Swear the Vow of Peace (gated, see below) |
| `/vow` | | `vows.use` | Show current vow, grace/cooldown/combat-tag status |
| `/vow set <player> <peace\|conflict>` | | `vows.admin` | Force a vow instantly (skips all gating) |

Permissions: `vows.use` defaults to everyone; `vows.admin` defaults to op.

## Rules

### Peace → Conflict
Always allowed, but not instant:
1. The switch is announced in server chat immediately.
2. A **10-second grace period** follows, during which the player is still fully peaceful.
3. When it ends the vow activates, the player gets a private confirmation, their name turns
   **red** above their head and in the tab list, and they gain the bonus max health.

The extra hearts are the non-PvP draw of the vow: a peaceful player might switch to Conflict
just for the tankier body — accepting the risk that another combatant could find and attack
them while they're out doing something else.

Logging out during grace cancels the pending switch.

### Conflict → Peace
Blocked until **both** clear:
- **30-minute cooldown** since the Vow of Conflict became active.
- **Combat tag** — within 30 seconds of dealing or receiving PvP damage (refreshes per hit;
  cleared by death).

When allowed, the switch is immediate and announced.

### Damage
Only two *active* Vow of Conflict players can hurt each other. Covered vectors: melee,
projectiles, harmful splash and lingering potions, fishing-rod hooks (plus player-primed TNT
as a freebie). Blocked attackers get a rate-limited action-bar notice.

### Death and drops
If a death is attributed to another player (`Player#getKiller()` — same attribution as the
vanilla "slain by" message, covering melee and projectiles), keepInventory is overruled: the
full inventory drops at the death location and XP drops/resets per vanilla no-keepInventory
rules. Items with Curse of Vanishing are not dropped.

## Configuration (`config.yml`)

| Key | Default | Meaning |
|---|---|---|
| `grace-period-seconds` | `10` | Delay before a sworn Vow of Conflict activates |
| `peace-cooldown-minutes` | `30` | Wait from conflict activation before peace may be re-sworn |
| `combat-tag-seconds` | `30` | Combat tag duration, refreshed per PvP hit |
| `conflict-name-color` | `red` | `NamedTextColor` name for combatant name coloring |
| `conflict-bonus-hearts` | `5` | Bonus max health (in hearts) while under an active Vow of Conflict; `0` disables |
| `messages.*` | see file | All player-facing message templates (`<player>`, `<seconds>`, `<time>` placeholders) |

## Known limitations (v1, by design)

- **Indirect/environmental griefing** (TNT traps beyond directly-primed TNT, placed lava,
  pushed-off cliffs, anvils, crushing) is not defended against. With keepInventory on,
  circumventing the system yields no loot — the victim respawns with their items.
- **Scoreboard teams:** name coloring uses a `vows_conflict` team on the main scoreboard. If
  another plugin manages scoreboard teams (e.g. TAB), the two can conflict.
- **Combat logging** is not punished; the tag persists in memory and is still checked on
  rejoin within the same server session (it does not survive a restart).
- Pets/tamed animals of peaceful players are not protected.

## Build

```bash
./gradlew :plugins:vows:build
# Output: plugins/vows/build/libs/Vows-1.0-SNAPSHOT.jar
```
