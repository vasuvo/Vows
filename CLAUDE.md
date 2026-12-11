# Vows - Claude Code Instructions

## Project Overview
Vows is a Minecraft PaperMC plugin: per-player PvP opt-in via two "vows". Vow of Peace
players can't deal or receive PvP damage; Vow of Conflict players can fight each other. The
server runs `keepInventory=true`; the plugin overrides it for PvP-attributed deaths only
(full inventory + XP drop). See `DESIGN.md` for behavior and `TECHNICAL_SPEC.md` for the
original implementation spec.

## Technology Stack
- **API:** PaperMC `paper-api:26.2.build.60-beta` (Paper 26.2 — post-1.21.11 year-based
  versioning; `api-version: '26.2'` in plugin.yml)
- **Java toolchain:** 25 (required by Paper 26.x; auto-provisioned via the foojay resolver
  configured in `settings.gradle.kts`)
- **Package root:** `dev.vasuvo.vows`

## Project Structure
```
src/main/java/dev/vasuvo/vows/
├── VowsPlugin.java              ← Main class: wires managers/listeners/commands
├── Vow.java                     ← PEACE / CONFLICT enum
├── Messages.java                ← config.yml message templating + duration formatting
├── commands/
│   └── VowCommands.java         ← Brigadier: /vowofconflict, /vowofpeace (+aliases), /vow, /vow set
├── listeners/
│   ├── DamageListener.java      ← PvP interception (melee/projectile/potion/cloud/fishing) + combat-tag refresh
│   ├── DeathListener.java       ← keepInventory override on PvP-attributed deaths
│   └── ConnectionListener.java  ← join: load PDC state; respawn: restore health bonus; quit: cancel pending grace
└── managers/
    ├── VowManager.java          ← state map + PDC persistence, grace scheduling, cooldown gating
    ├── CombatTagManager.java    ← in-memory combat tags (lazy expiry, survive relog)
    ├── NameColorManager.java    ← `vows_conflict` team on main scoreboard (red names)
    └── HealthBonusManager.java  ← bonus max-health via transient MAX_HEALTH attribute modifier
```

## Key Design Points
- Persistence is **player PDC** (`vows:vow` STRING, `vows:conflict_since` LONG) — no data files.
- A player in the conflict grace period is still effectively PEACE (`vow` stays PEACE until
  the grace task fires); quitting cancels the pending task and nothing was persisted.
- `VowManager.canDamage(attacker, victim)` is the single PvP gate; self-damage always allowed.
- The conflict health bonus (`conflict-bonus-hearts`) is applied/removed alongside the name
  color at every conflict-active transition (activate, swear-peace, force-set, join). It uses a
  keyed **transient** MAX_HEALTH modifier, re-derived from the persisted vow on join since
  transient modifiers don't survive relog/restart, and stripped on disable. A death also wipes
  it (respawn copies only base attribute values), so it is re-applied one tick after respawn.
  Other plugins on ATDisc (Origins via Skript, ValhallaMMO) also change MAX_HEALTH; they set
  the base value or add their own modifiers, so all of them stack.
- Combat tags are in-memory only and deliberately not cleared on quit (rejoin keeps the tag
  within a server session); death clears them.
- `DeathListener` only fires its override when `getKeepInventory()` is true and
  `victim.getKiller()` is another player — vanilla attribution, no extension to TNT/lava.

## Build Commands
```bash
./gradlew build   # → build/libs/Vows-<version>.jar
```

Released from the vasuvo/Vows GitHub repo and deployed to ATDisc with the workspace's
`tools/release.sh` (see the ATDisc `plugins/README.md`). Bump `version` in `build.gradle.kts`
before each release.

Originally written in the EggHunt plugin workshop (connorpugh/EggHunt, `plugins/vows`, never
committed there); this repo is now the source of truth.

## Documentation
The shared Paper/Gradle/Brigadier reference docs mentioned in older notes live in the EggHunt
workspace (`C:\Users\conno\RiderProjects\EggHunt\docs`). Note those docs were written against Paper 1.21.x;
this module targets Paper 26.2, where the artifact versioning scheme changed
(`<mcversion>.build.<n>-<channel>`), but the Brigadier/lifecycle/PDC APIs used here are
unchanged.
