# Changelog

## Unreleased
- `esp`: several box styles and animations, a colour per kind (players, monsters, animals, items, army) chosen from a palette (rainbow and health colours included). Core `Palette` and `Projection.boxCorners` (unit tested).
- `xray`: an overlay (no world rewriting, no mixins) that outlines ores seen through rock and walls: box, 3D box, glow or dot, a colour per ore, distance fade, pulse, 8 to 64 blocks. It reads only blocks the client already has; `ore-finder` shares its scanner (`OreScan`).
- `mace-pvp`: three modes. Smash (drop from above and hit while falling), Axe first (a raised shield is broken with an axe, then the mace), and Spear dive (spear charge, then the mace at the last moment). Core `MacePlan` (unit tested).
- `army` pathing: units walk over slabs and stairs, wade through shallow water, open wooden doors and gates, dig through natural walls when no way round exists (never next to water or lava), re-plan when they leave the route and escalate when stuck. At most 3 route plans per tick over all units.
- `army` weapons (`Arsenal`): a mace while falling onto the enemy, an axe against a raised shield, otherwise the best of sword, spear, axe and mace. `/army give <item> [count]` hands an item to every unit.
- 3D map: capsule outline around units, green footprint marks along the walking line of selected units, red attack lines to the nearest enemy.
- Game test group 17: obstacle course (dirt wall, stream, stone ridge, door), mace smash, weapon choice and the `mace-pvp` module.
- `auto-builder` walks to blocks out of reach (through `autopilot`). `pixel-art` gains `size` up to 256, `tile` and `part` for building large pictures in parts.
- New module: `pixel-art` (core `art/PixelArt`, builds PNG images as concrete floor art through `auto-builder`). Unit tested; client game test `VisudoRoadmapPixel`.
- New module: `survival-oracle` (core `survival/SurvivalOracle`, Monte Carlo advice only). Unit tested; client game test `VisudoRoadmapGameTest`.
- New modules: `combat-advisor` (core `combat/CombatAdvice`, advice only) and `net-jitter` (core `net/Jitter`, measurement only). Unit tested; client game test `VisudoRoadmapGameTest`.
- New modules: `crystal-solver` (core `combat/BlastGrid`, `combat/ChainPlanner`), `auto-trap` (core `combat/TrapPlan`), `threat-matrix` (core `combat/ThreatMatrix`). Unit tested; client game test `VisudoRoadmapGameTest`.
- New modules: `auto-builder` (core `schem/`, `build/BuildPlanner`, `/visudo build`), `collapse-map` (core `physics/Collapse`), `pearl-escape` (core `physics/Ballistics`). All unit tested; client game test `VisudoRoadmapGameTest`.
- New modules: `physics-twin` (core `sim/PhysicsTwin`), `tps-sync` (core `TickRate`, a mixin on the time packet), `portal-router` (core `route/`, `/visudo route`). Unit tests for them use JUnit 5 (older tests run on the vintage engine); client game test `VisudoRoadmapGameTest`.
- New modules: `auto-fish`, `auto-farm`, `auto-breed`, `light-overlay`, `tool-saver`. Core: `FishingPlan`, `Cooldowns`, `SpawnRisk`, `ToolWear` (unit tested); its own client game test (`VisudoLifeGameTest`).
- New modules: `coordinates`, `esp`, `nametags`, `waypoints` (+ `/visudo waypoint`), `ore-finder`, `nuker`, `vein-miner`, `stats`, `keystrokes`, `auto-armor`, `auto-replenish`, `inventory-sort`, `chat-macros` (+ `/visudo macro`), `profiler` (+ `/visudo profile`), `fps-boost`, `tracers`, `freecam`, `autopilot` (+ `/visudo goto`, `/visudo stop`).
- New `Combat` group. Modules: `kill-aura`, `surround`, `scaffold`, `crystal-aura`. Core: `Targeting`, `Weapons`, `Placement`, `Blast` (explosion damage), `CrystalPlan` (unit tested).
- `elytra-fly` (control or plain mode, auto take-off, crash guard, auto firework). Core: `ElytraPhysics` (the game's glide rules, solvable backwards), `ElytraControl`, `V3` (unit tested).
- `highway-builder` (digs, fills and walks a straight road) with core `HighwayPlan`; `notebot` (+ `/visudo notebot`) with core `NbsSong` (.nbs reader) and `NotePlan` (tuning and timing); all unit tested.
- `army`: a controllable bot army (soldiers, archers, workers) for single player. The units are real server-side players named `UFQ_<Role>_<N>` (tab list, inventory, health), not mobs. Orders and missions (clear, build, house, assault, guard) from the game (`/visudo army ...`, a stick wand) and from a web page on 127.0.0.1 protected by a random key. Core: `Scheduler` (a port of the Agent Hub job orchestrator with dependencies, retries and a reviewer), `Cmd`, `PlanJson`, `AiPlanner` (optional, you confirm every plan), `WebConsole`; unit tested, plus a real-client game test (group 14). Units never hurt each other, a dead unit is taken out of the player list, their join/advancement chat messages are hidden (setting `quiet`), and they count as asleep when you sleep so the night can be skipped. Game test group 15 covers bow, moving mob, follow, guard, patrol, death, module off/on, house, assault, guard post, the wand and sleeping. Workers walk the last steps by hand, retry cells they could not reach at first, and the reviewer does not re-clear cells a build job fills.
- `army` survival: units that start empty-handed and make their own tools and armour (wood, table, stone tools, furnace, iron, armour), tunnel to ore, fight back and explore. Core `Survival` (the planner, unit tested), game code `Survivor`; order `survive` and spawn option `survive`.
- `army`: a unit's bag and worn armour are saved in the mod's registry and given back when it rejoins (the game does not apply its own player file to these players).
- `army` web console rewritten: WebGL 3D map of the explored area (grows as units explore), units drawn as little players, RTS markers from far away, control groups, minimap, a Survival tab; the map is served in pages (`/api/map`). Game test group 16.
- `esp`, `nametags`, `tracers`, `ore-finder`: the range is a setting (8 to 256 blocks, default 128, only creatures the game has sent to the client can be seen) and only the nearest `count` targets (default 40) are drawn, a few rectangles each, so the frame cost stays small; shared `View`/`Fov`/`Overlay` helpers.
- `Pathfinder`: block-grid A* with step-up, drops, diagonals, hazards and best-effort partial routes.
- `Projection` (world direction to screen point) and anti-aliased `Canvas.line`.
- HUD: smooth glass cards and a compass bar; the watermark uses the same look.
- `ChoiceSetting` (pick one word out of a list), shown in the menu.
- Menu settings are saved when the menu closes.
- The build stops if two asset zips contain the same file.

## 0.1.0
- Engine: modules, settings, config with atomic saves, failure breaker.
- Menu drawn as one anti-aliased picture, adapts to every window size, keyboard and mouse.
- Modules: sprint, fullbright, zoom, flight, step, auto-walk, safe-walk, auto-respawn, auto-eat, auto-tool, watermark.
- Key binds per module.

successfully downloaded text file (SHA: b44049d3e7dff8270cc298e460ea5f5afe8e83dc)