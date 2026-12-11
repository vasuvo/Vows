# Vows — Design Document

## Concept

Vows is a PaperMC plugin that lets each player individually opt in or out of PvP, wrapped in
roleplay flavor: players swear one of two vows.

- **Vow of Peace** — the player is a non-combatant. They cannot damage other players, and other
  players cannot damage them.
- **Vow of Conflict** — the player is a combatant. They can fight (and be fought by) other
  players who have also taken the Vow of Conflict.

The server runs with the `keepInventory` gamerule **on**. Vows deliberately punches one hole in
it: a Vow of Conflict player who is killed *by another player* drops their inventory and XP as if
`keepInventory` were off. PvP is therefore high-risk/high-reward, while every other kind of death
(mobs, falls, lava, suicide) stays low-stakes for everyone.

## Player Experience

### Taking vows

- `/vowofconflict` (alias `/conflict`) — swear the Vow of Conflict.
- `/vowofpeace` (alias `/peace`) — swear the Vow of Peace.
- `/vow` — show your current vow, and any pending grace period, peace-cooldown remaining, or
  active combat tag.

All players default to the **Vow of Peace** the first time they join. A player's vow persists
across logouts and server restarts.

### Peace → Conflict: the grace period

Switching to the Vow of Conflict is always allowed, but it does not take effect immediately:

1. The switch is **announced in server chat** the moment the command is run
   (e.g. *"Steve has sworn the Vow of Conflict!"*).
2. A **10-second grace period** (configurable) follows. During it the player is still fully
   peaceful — they can neither deal nor receive PvP damage. This gives nearby players time to
   notice and prepare.
3. When the grace period ends, the vow becomes **active**: the player can now fight other active
   Vow of Conflict players. The player gets a private confirmation message.

If the player logs out during the grace period, the pending switch is cancelled and they remain
on the Vow of Peace.

### Conflict → Peace: the cooldown and combat tag

Returning to peace is restricted so players can't flip to conflict for a quick kill and
immediately flip back to dodge retaliation:

- **30-minute cooldown** (configurable): the Vow of Peace cannot be re-sworn until 30 minutes
  have passed since the Vow of Conflict became active.
- **Combat tag**: the switch is also blocked while the player is "in combat" — within
  **30 seconds** (configurable) of last dealing PvP damage to, or receiving PvP damage from,
  another player. The tag refreshes on every hit. Death clears the tag.

When both restrictions are clear, the switch back to peace is **immediate** (no grace period)
and is announced in server chat. Attempting the switch while blocked shows the time remaining.

### Visual identification

Players under an **active** Vow of Conflict have their name colored **light red** above their
head and in the tab list. Vow of Peace players (and players still in their grace period) keep
the default name color. This makes combatants identifiable at a glance.

### Damage rules

| Attacker ↓ / Victim → | Peace (or in grace) | Conflict (active) |
|---|---|---|
| **Peace (or in grace)** | ✗ blocked | ✗ blocked |
| **Conflict (active)** | ✗ blocked | ✓ allowed |

Covered attack vectors: melee, projectiles (arrows, tridents, snowballs, etc.), harmful splash
and lingering potions, and fishing-rod hooks. When an attack is blocked, the attacker gets a
brief action-bar notice (rate-limited to avoid spam).

**Explicit non-goal:** indirect/environmental griefing (TNT traps, placed lava, pushed-off
cliffs, crushing, anvils, etc.) is *not* comprehensively defended against. Because
`keepInventory` is on, circumventing the system yields no loot — the victim just respawns with
their items. Only PvP-attributed kills of conflict players drop anything.

### Death and drops

On a player death, the plugin checks whether the death is **attributed to another player** — the
same attribution vanilla uses for the "slain by" chat message (`Player#getKiller()`), which
covers melee and projectile kills. If so, and the killer is not the victim themself:

- `keepInventory` is overruled for that death: the victim's **full inventory drops** at the death
  location, and **XP drops/resets** exactly as in vanilla no-keepInventory rules.

All other deaths (environment, mobs, self-inflicted) keep inventory and XP as normal.

## Announcements & Messages (summary)

| Event | Audience | Message intent |
|---|---|---|
| Conflict vow sworn (grace begins) | Server chat | "X has sworn the Vow of Conflict!" + warning it activates in 10s |
| Conflict vow active | Player | "Your Vow of Conflict is now in effect." |
| Peace vow sworn | Server chat | "X has sworn the Vow of Peace." |
| Switch to peace blocked | Player | Reason + time remaining (cooldown or combat tag) |
| Attack blocked | Attacker (action bar) | "That player is under the Vow of Peace." / "You are under the Vow of Peace." |
| PvP death | (vanilla chat) | Vanilla death message; drops handled silently |

All player-facing strings are configurable.

## Configuration (defaults)

| Setting | Default | Notes |
|---|---|---|
| Grace period before conflict activates | 10 seconds | |
| Cooldown before conflict → peace | 30 minutes | Measured from when conflict became *active* |
| Combat tag duration | 30 seconds | Refreshes on each PvP hit dealt or received |
| Conflict name color | light red (`RED`) | |
| Messages | see above | All templated |

## Admin

- `/vow set <player> <peace|conflict>` — force a player's vow instantly (skips grace, cooldown,
  and combat tag). Permission-gated.
- Permissions: `vows.use` (default: everyone) for the player commands; `vows.admin` (default:
  op) for `/vow set`.

## Out of Scope (v1)

- Protecting pets/tamed animals of peaceful players.
- Combat-logging penalties (logging out while combat-tagged is not punished; the tag simply
  persists in memory and is still checked on rejoin within the same server session).
- Anti-grief coverage of indirect kill methods (see non-goal above).
- Any economy, scoring, or stat tracking.
