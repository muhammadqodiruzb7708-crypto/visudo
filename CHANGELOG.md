# Changelog

## Unreleased
- New module `seed-map` and order `scout`: units recognise structures by sight, keep them in one file per world, work out the world seed (`core/SeedCracker`, unit tested) and from it the stronghold, the fortress and other places. Card, compass marks, a "Sid" tab and marks on the web map. The speedrun goes straight to the fortress and the stronghold when the seed is known, and digs directly to the portal room and the blaze spawners (`SeedMap.rooms`).
- Units get into places under water (`Sink`): breathe in, dive, dig three blocks down, close the hole above the head. In a flooded cave without a surface they make such an air pocket to breathe.
- Themes: eleven palettes, own colours, theme codes, light theme, automatic theme by dimension or time of day, smooth change; the menu, the HUD cards, the compass, the keys and the web page all follow (`menu/Theme`, `menu/Design`).
- Menu: pages (modules, design, profiles, one page per module), type an exact value, segmented buttons and colour swatches, favourites, changed-setting marks, reset per page, settings that hide when they do not apply, Uzbek setting names. Profiles save and restore everything.
- Settings of `army`, `autopilot`, `esp`, `xray`, `ore-finder`, `tracers`, `nametags`, `kill-aura`, `crystal-aura`, `mace-pvp`, `elytra-fly`, `highway-builder`, `blueprint` and `build-saver` are in groups.
- Fixed: a unit no longer falls through the world while the ground under it is still loading.
- `army` units know only what they see, hear and remember (`Sight`, `Scout`): no more ore positions from chunk data, no structure or biome search. They explore caves, mine at the right height, search the Nether for a fortress, and find the stronghold by throwing eyes of ender.
- `army` units take fall damage like players, sneak at edges and land with a water bucket; hearing through the game's vibration events, touch, doors opened and closed behind (`Gate`: wooden, copper, iron with a button or lever).
- Speedrun: the Nether portal is cast from lava and water buckets, no diamond pickaxe needed; crystals on wide towers from behind a two-block wall; the unit runs out of dragon breath and does not look endermen in the eye.
- Survival units really cook their meat now (the recipe was never planned before), prefer coal as fuel, pick up ore they pass, and leave flooded or collapsing shafts.
- Survival units look into the hole after mining ore and follow the vein, smelt iron in batches with the first three ingots going to the pickaxe, keep some building stone while underground, and do not wait out a witch in a shelter.
- `offline-bots` gather only blocks in view, nearest first, look around when there are none, and hand things over at your feet (what rolls away is picked up and given again).
- Lab orders `blocks` (all 1161 block types as obstacles) and `senses`.
- New module `offline-bots`: up to 10 real connections with offline accounts, for servers without the mod (vanilla included, `online-mode=false` only). Follow, stay, guard, gather, give; eat, hunt, armour, reconnect. Package `client/net`; game test `OfflineBotsGameTest` runs a real vanilla server.
- `army` survival units: real hunger (hunt, cook, eat), shelter, shield against creepers, breathing, getting out of lava, a tidy bag, rebirth at the world spawn with the order kept (`Care`).
- `army` in natural worlds: `Delver` travels by walking, digging, bridging and plugging fluids; `Pathfinder` got a weighted search, `near`, and options without gap jumps.
- `army` order `speedrun` (button, web tile): from nothing to the Ender Dragon, Nether and End included (`Runner`, `Dragon`).
- `army` units look and walk in different directions at once when they have to (before, a unit that looked at something walked towards it).
- `gradle runLab`: a headless natural-world lab for bots.
- Everything by module buttons: `ActionSetting` (a button in the menu), `ListSetting`, grouped settings; `army`, `autopilot` and `notebot` have buttons for what used to be commands, and results are shown on screen instead of the chat.
- New modules `build-saver`, `blueprint`, `bodyguard`, `body-swap`.
- `army`: workers gather, craft and smelt missing building material (`SupplyPlan`, unit tested; `Quartermaster`); orders `farm`, `fish`, `gear`, `spar`, `protect`; weapon tiers with shield, golden apples, mace and elytra; critical hits; ladders, swimming and elytra flight.
- Schematics: rotation, water and lava, chest contents, sign text, foundations on uneven ground, 128 blocks a side; three built-in farms.
- Web page: a home tab with big buttons, step into a unit's body, bodyguards, building thumbnails, rotation.
- `army` builds schematics: `/visudo army mission schematic <file>`, `/army schematic <file> [workers]` and "Chizma" on the web page, from `visudo/schematics/*.schem|*.litematic`. Exact block states, materials from the owner's inventory, temporary pillars for high places, continues a half-finished build. Core `Blueprint` (unit tested), game code `Mason` and `Blueprints`; game test `BlueprintGameTest`.
- `Schematic` reads Litematica `.litematic` files (several regions, negative sizes); `schematic-builder` takes `build.litematic` too.
- `esp`: several box styles and animations, a colour per kind (players, monsters, animals, items, army) chosen from a palette (rainbow and health colours included). Core `Palette` and `Projection.boxCorners` (unit tested).
- `xray`: an overlay (no world rewriting, no mixins) that outlines ores seen through rock and walls: box, 3D box, glow or dot, a colour per ore, distance fade, pulse, 8 to 64 blocks. It reads only blocks the client already has; `ore-finder` shares its scanner (`OreScan`).
- `mace-pvp`: three modes. Smash (drop from above and hit while falling), Axe first (a raised shield is broken with an axe, then the mace), and Spear dive (spear charge, then the mace at the last moment). Core `MacePlan` (unit tested).
- `army` pathing: units walk over slabs and stairs, wade through shallow water, open wooden doors and gates, dig through natural walls when no way round exists (never next to water or lava), re-plan when they leave the route and escalate when stuck. At most 3 route plans per tick over all units.
- `army` weapons (`Arsenal`): a mace while falling onto the enemy, an axe against a raised shield, otherwise the best of sword, spear, axe and mace. `/army give <item> [count]` hands an item to every unit.
- 3D map: capsule outline around units, green footprint marks along the walking line of selected units, red attack lines to the nearest enemy.
- Game test group 17: obstacle course (dirt wall, stream, stone ridge, door), mace smash, weapon choice and the `mace-pvp` module.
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