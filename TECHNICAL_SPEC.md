# Vows — Technical Specification

Companion to `DESIGN.md`. Target audience: the Claude instance implementing the plugin.
Read `DESIGN.md` first for behavior; this file specifies *how* to build it in this repo.

## Module Setup

This repo is a Gradle multi-module workspace (see root `CLAUDE.md`). Create the module exactly
like `plugins/dragonhunt`:

- Module path: `plugins/vows/`, registered in root `settings.gradle.kts` as
  `include("plugins:vows")`.
- Package root: `dev.vasuvo.vows`
- Plugin name: `Vows`; main class `dev.vasuvo.vows.VowsPlugin`.
- **Target server:** Paper **1.21.11 (build 113)** / the Minecraft **26.2**-era release the user
  runs. Before writing `build.gradle.kts`, use the **maven-tools MCP server** to look up the
  actual `io.papermc.paper:paper-api` artifact version string for this release (expected shape:
  `1.21.11-R0.1-SNAPSHOT` from repo `https://repo.papermc.io/repository/maven-public/`), and
  check the Paper docs if the release uses a newer API scheme. Do not blindly copy dragonhunt's
  version. Java toolchain 21 unless that Paper release requires newer.
- `plugin.yml`: `name: Vows`, `api-version` matching the target release, `main`, `version`,
  plus permission definitions (`vows.use` default `true`, `vows.admin` default `op`).
  Commands are registered via Brigadier (below), **not** declared in `plugin.yml`.
- Add `plugins/vows/CLAUDE.md` and `README.md` per repo convention.

## Class Layout

```
dev/vasuvo/vows/
├── VowsPlugin.java              // JavaPlugin: wires everything in onEnable/onDisable
├── Vow.java                     // enum: PEACE, CONFLICT
├── commands/
│   └── VowCommands.java         // Brigadier trees: /vowofpeace, /vowofconflict, aliases, /vow
├── listeners/
│   ├── DamageListener.java      // all PvP-damage interception
│   ├── DeathListener.java       // keepInventory override on PvP deaths
│   └── ConnectionListener.java  // join/quit: load state, cancel pending grace, apply team color
└── managers/
    ├── VowManager.java          // per-player vow state, grace scheduling, cooldown checks, persistence
    ├── CombatTagManager.java    // in-memory combat tags
    └── NameColorManager.java    // scoreboard-team-based name coloring
```

## State Model

Per player (keyed by `UUID`):

| Field | Type | Persisted? | Meaning |
|---|---|---|---|
| `vow` | `PEACE` \| `CONFLICT` | yes | Current *effective* vow. Stays `PEACE` during grace. |
| `conflictActiveSince` | epoch millis | yes | When conflict became active; drives the peace cooldown. |
| `pendingConflictTask` | `BukkitTask` | no | Scheduled grace-expiry task; cancelled on quit. |
| `combatTagExpiry` | epoch millis | no (in-memory map) | Last PvP hit time + tag duration. |

**Persistence: player PDC.** Store `vow` (as `STRING`) and `conflictActiveSince` (as `LONG`) in
the player's `PersistentDataContainer` under `NamespacedKey(plugin, "vow")` /
`NamespacedKey(plugin, "conflict_since")`. PDC survives restarts and needs no data files. Load
into an in-memory `Map<UUID, PlayerVowState>` on `PlayerJoinEvent`; write to PDC on every state
change (the player is necessarily online when their state changes). Missing PDC entry ⇒ default
`PEACE`. Remove from the in-memory map on quit (combat tags stay in their own map so relogging
doesn't clear them).

### Derived states

- **In grace:** `pendingConflictTask != null`. Effective vow is still `PEACE` for all damage
  checks; name color unchanged.
- **Active conflict:** `vow == CONFLICT`.
- **Combat-tagged:** `combatTagExpiry > now`. No scheduler needed — compare lazily on read.
  Clear the entry in `PlayerDeathEvent` (MONITOR).

## Core Logic

### VowManager

```java
public boolean canDamage(Player attacker, Player victim)
// true only if both are effective CONFLICT (not in grace) — and attacker != victim
// (always allow self-damage so ender pearls, own arrows etc. behave normally).
```

`swearConflict(player)`:
1. Reject if already CONFLICT or already in grace (message).
2. Broadcast announcement; schedule `runTaskLater(plugin, graceTicks)` storing the task.
3. On fire: clear task, set `vow = CONFLICT`, set `conflictActiveSince = now`, persist to PDC,
   apply name color, send private confirmation. (The task must re-check the player is online.)

`swearPeace(player)`:
1. Reject if already PEACE. If in grace: **do not** treat as cancel (design says grace is not
   cancellable) — reject with "your Vow of Conflict is pending" message.
2. Reject if `now - conflictActiveSince < cooldown` (message with remaining, formatted `Xm Ys`).
3. Reject if combat-tagged (message with seconds remaining).
4. Otherwise: set `vow = PEACE`, persist, remove name color, broadcast announcement.

### DamageListener

Follow PreventStabby's proven pattern: resolve every damage source to a *true attacking player*,
then run one `canDamage` check. All handlers `EventPriority.NORMAL`, `ignoreCancelled = true`.

Attacker resolution helper `@Nullable Player resolveAttacker(Entity damager)`:
- `Player` → itself.
- `Projectile` → `getShooter()` if a `Player` (covers arrows, tridents, snowballs, eggs,
  fireworks from crossbows, thrown potions hit-damage).
- `TNTPrimed` → `getSource()` if a `Player` (best-effort; explosions are a stated non-goal but
  this one is free).
- Anything else → `null` (not player-attributed; allow).

Handlers:
1. **`EntityDamageByEntityEvent`** — victim must be `Player`; resolve attacker; if non-null and
   `!canDamage(attacker, victim)` → `event.setCancelled(true)` + action-bar notice to attacker.
2. **`PotionSplashEvent`** — shooter is `Player` and potion has a harmful effect (negative
   `PotionEffectType`s: harm, poison, wither, slowness, weakness, mining fatigue, hunger,
   blindness, darkness, nausea): for each affected `Player` failing `canDamage`, call
   `event.setIntensity(victim, 0)`.
3. **`AreaEffectCloudApplyEvent`** — cloud `getSource()` is `Player`, harmful effect: remove
   failing `Player`s from `event.getAffectedEntities()`.
4. **`PlayerFishEvent`** (`state == CAUGHT_ENTITY`) — if caught entity is a `Player` failing
   `canDamage` → cancel.

On dealt+allowed PvP damage (a `MONITOR`, `ignoreCancelled=true` handler on
`EntityDamageByEntityEvent` where both resolved attacker and victim are players and damage > 0):
refresh `CombatTagManager` for **both** players.

Action-bar "blocked" notices: rate-limit per attacker (e.g. one per 2 seconds, in-memory map)
to avoid spam during click-spam melee.

### DeathListener — the keepInventory override

This is the subtle part. The server runs gamerule `keepInventory=true`, so in
`PlayerDeathEvent` the drops list arrives **empty** and `getKeepInventory()` is `true`. To make
a PvP death drop everything you must reconstruct vanilla behavior manually:

```java
@EventHandler(priority = EventPriority.HIGH)
public void onDeath(PlayerDeathEvent event) {
    Player victim = event.getEntity();
    Player killer = victim.getKiller();               // vanilla kill attribution
    if (killer == null || killer.equals(victim)) return;
    if (!event.getKeepInventory()) return;            // gamerule already off; nothing to do

    event.setKeepInventory(false);
    event.getDrops().clear();
    for (ItemStack item : victim.getInventory().getContents()) {
        if (item != null && !item.getType().isAir()) event.getDrops().add(item);
    }
    event.setKeepLevel(false);
    event.setNewLevel(0);
    event.setNewExp(0);
    event.setDroppedExp(Math.min(victim.getLevel() * 7, 100)); // vanilla player XP-drop formula
}
```

Notes:
- `getKiller()` matches chat attribution (melee + projectiles) — exactly the design's rule.
  Do **not** try to extend attribution to TNT/lava; that's a non-goal.
- Curse of Vanishing / other item flags: iterating raw inventory contents bypasses vanilla drop
  filtering. If simple to check (`item.containsEnchantment(Enchantment.VANISHING_CURSE)`), skip
  those items; otherwise acceptable v1 gap — note it in the README.
- Also clear the victim's combat tag here (or in a MONITOR handler).
- No vow check is needed on victim/killer: if a player-attributed kill happened, PvP was allowed,
  which already implies both were active CONFLICT. (Admin force-switch mid-fight is an accepted
  edge case.)

### NameColorManager

Use scoreboard teams on the **main scoreboard** (`Bukkit.getScoreboardManager().getMainScoreboard()`)
so the color shows above heads and in tab for all viewers:

- On enable: get-or-create team `vows_conflict`, `team.color(NamedTextColor.RED)`.
- `apply(player)` / `remove(player)`: add/remove `player.getName()` as team entry.
- On join, re-apply based on loaded vow (covers restarts where team entries were persisted or
  lost — make both operations idempotent).
- On disable: leave the team in place (harmless) or clear entries — clearing is cleaner.
- Caveat: if another plugin manages scoreboard teams, this can conflict; acceptable v1
  limitation, note in README.

### ConnectionListener

- **Join:** load state from PDC into the map; apply/remove name color to match.
- **Quit:** if a grace task is pending → cancel it and clear it (design: pending switch is
  cancelled; player stays PEACE — nothing was persisted yet, so nothing to roll back). Remove
  from the state map. Leave the combat-tag entry alone.

### Commands (Brigadier)

Register via `getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, ...)` per
`docs/commands-and-events.md`. Register four roots (Brigadier aliases are separate
registrations or use the `register(node, description, aliases)` overload):

- `/vowofconflict`, alias `/conflict` → `requires(vows.use)`, sender must be a player →
  `VowManager.swearConflict`.
- `/vowofpeace`, alias `/peace` → same shape → `swearPeace`.
- `/vow` → status: current vow; if in grace "activates in Ns"; if CONFLICT, peace-cooldown
  remaining and combat-tag remaining.
  - `/vow set <player> <peace|conflict>` → `requires(vows.admin)`. Instantly sets the vow:
    cancel any grace task, set state + `conflictActiveSince = 0` (so no cooldown surprise when
    forced to conflict? No — set it to `now` for conflict so the cooldown still applies
    normally; for forced peace just clear tag/cooldown state), persist, update name color,
    broadcast the normal announcement.
  - Player argument: `ArgumentTypes.player()` (Paper Brigadier); vow argument: two literals.

All return `Command.SINGLE_SUCCESS` on success.

### Config (`config.yml` via `saveDefaultConfig()`)

```yaml
grace-period-seconds: 10
peace-cooldown-minutes: 30
combat-tag-seconds: 30
conflict-name-color: "red"      # NamedTextColor name
messages:
  conflict-announced: "<player> has sworn the Vow of Conflict! It takes effect in <seconds> seconds."
  conflict-active: "Your Vow of Conflict is now in effect."
  peace-announced: "<player> has sworn the Vow of Peace."
  peace-blocked-cooldown: "You cannot return to peace yet. Time remaining: <time>."
  peace-blocked-combat: "You cannot swear the Vow of Peace while in combat (<seconds>s)."
  already-sworn: "You have already sworn that vow."
  pending-conflict: "Your Vow of Conflict is already pending."
  attack-blocked-victim-peaceful: "That player is under the Vow of Peace."
  attack-blocked-self-peaceful: "You are under the Vow of Peace."
```

Parse `<player>`, `<seconds>`, `<time>` placeholders with simple `String.replace`; build
components with Adventure (`Component.text(...)`, `NamedTextColor`). Announcements gold/red
themed; blocked-notices via `sendActionBar`.

## Implementation Order

1. Module scaffold (build file — verify Paper API version via maven-tools first — settings
   include, plugin.yml, empty `VowsPlugin`); confirm `./gradlew :plugins:vows:build` passes.
2. `Vow`, `VowManager` state + PDC persistence + `ConnectionListener`.
3. Commands with grace/cooldown/combat-tag gating (combat tag manager stubbed).
4. `DamageListener` + `CombatTagManager`.
5. `DeathListener` keepInventory override.
6. `NameColorManager`.
7. Config + messages polish; `README.md` + `CLAUDE.md`.

## Testing Checklist (manual, on local Paper server with `keepInventory=true`)

- [ ] New player defaults to PEACE; cannot hit or be hit by anyone.
- [ ] `/conflict` announces immediately; during 10s neither deals nor receives PvP damage;
      activates with confirmation; name turns red above head + tab.
- [ ] Two active-conflict players can melee and bow each other; peace players untouched by both.
- [ ] Arrow / splash harming potion / lingering potion / fishing rod from conflict → peace is
      blocked; conflict → conflict works.
- [ ] `/peace` blocked before 30 min (message shows remaining); blocked within 30s of a PvP hit
      (both dealer and receiver); allowed after both clear; name color removed.
- [ ] Conflict player killed by player: items + XP drop, vanilla death message. Killed by
      zombie/fall: keeps everything.
- [ ] Killed by another player's **arrow**: still drops (getKiller attribution).
- [ ] Log out during grace → still PEACE on rejoin. Restart server → vows and red names persist.
- [ ] `/vow` shows correct status in every state; `/vow set` works and respects permissions.
