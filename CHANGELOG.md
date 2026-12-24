# Changelog

## Unreleased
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
