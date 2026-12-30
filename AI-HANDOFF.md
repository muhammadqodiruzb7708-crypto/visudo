# AI handoff notes

For any AI (or person) working on this repository. Add your own entry at the top of the log.

## Log

### Claude (chat), branch `ai/army-schematic`, fifth part: seed from sightings, themes, menu pages

- `Atlas` is the shared notebook (server thread; heavy work on its own low-priority thread, results come back through `inbox`). `Relics`
  recognises structures from seen blocks only. `SeedMap` turns a computed seed into places with the game's own structure sets: never feed
  it `level.getSeed()`. `RelicLab` and `ServerLab` may read the real seed to check, unit code may not.
- `SeedCracker.Clue.ways`: the random calls a structure's look implies, as (operation, bound, value). A structure gives its place and its look, so
  5 clues are usually enough. `Kind` holds spacing and salt of 1.21.11: check them when the game version changes.
- `SeedMap.rooms` builds the stronghold or fortress from the computed seed in memory and reads the portal room and spawner places from it;
  `RelicLab` compares them with the real world.
- `Sink` (dive to the bed, dig three down, close the hole) is used by `Stronghold.dive` under lakes and by `Care.breathe` in flooded caves. Dig only
  with the feet on the ground: floating makes digging five times slower. Layers with a hole in the wall do not count as closed.
- Portals and ruins under ground are often not recognised (too little in view), that is fine: nothing is guessed.
- `Theme` is the only source of colours. `Styled` applies corner and shadow settings to everything drawn; pass the unstyled `Gfx` to HUD
  cards drawn inside the menu. `Look.density` scales row heights: use `dens` for offsets in `MenuView`.
- `ClientModel` builds its views once; `Model.page(id)` gives the columns of a page ("design", "profiles", "mod:<name>").
- Web page: the CSP forbids inline styles, also `style=` in the HTML. Colours are CSS variables from `/api/theme`.
- `Bot.tick` stands still while its chunk is not loaded (a real client does the same); before, units fell out of the world.
- Game test `DesignGameTest` (pages, HUD in several themes, the seed found by the owner's own eyes), unit tests `ThemeTest`, `MenuPagesTest`,
  `SeedCrackerTest`.

### Claude (chat), branch `ai/army-schematic`, fourth part: senses instead of hidden data

- Rule from the owner: a unit may use only what a player in its place could know. `Sight` is the only way to ask "where is ...": `find` (in view now),
  `recall` (seen before), `edge` (seen open space whose far side is unseen), `notices` (mobs). Do not add chunk scans, `findNearestMapStructure`,
  `structureManager`, `getBiome` of far places or the seed to unit code. `ServerLab.where` prints the truth for testers only.
- `Delver.Rock` treats cells the unit has not seen as solid rock. After digging into a cave the route is planned again.
- Fall damage: `Bot.tick` calls `doCheckFallDamage` (the server counts it from client packets, which bots lack). `Bot.sure` switches the
  edge guard off for a step that is known to be safe; without it a unit sneaks at any drop over three blocks and cannot jump there.
- `Bot.clutch` must never read a block far away: it once loaded a chunk every tick after a teleport.
- An eye of ender flies exactly from the thrower towards the stronghold, so two throws 170 blocks apart give the place to the block.
- Crystals: with an iron pickaxe obsidian takes 40 s a block, so on wide towers the unit stands on top behind a wall (`Runner.State.wide`).
- `Scout.prospect` caps the ore height under the local surface (it once built stairs 30 blocks into the sky in a flat world) and digs towards a dry side.
- Without building stone the route planner cannot bridge and a unit freezes on a cave ledge: `Runner.quarry` refills underground.
- `Nav` moves on to the next node of a step up only after landing; steering in the air made units miss the block and fall.
- `ServerLab` prints the last two seconds before every long drop (`LAB drop`) and fall (`LAB trail`).
- Weakest links now: fights with several skeletons in caves, blazes, water in shafts, pearls (not measured to the end).

### Claude (chat), branch `ai/army-schematic`, third part: offline accounts, natural worlds, speedrun

- `client/net` (client source set): protocol bots with offline profiles. `NetBot` (login, configuration, play packets), `NetWorld`
  (chunks from packets), `NetBody` (movement), `NetBrain` (orders), `NetSquad` (joining, reconnecting). Servers that check accounts,
  ask for `/login`, whitelist or ban are left with a message. Keep it that way: no login automation, no evasion, no PvP.
- `client/army` (common source set): `Delver` (travel through terrain), `Care` (self-care of survival units), `Runner` (speedrun stage
  machine, chosen every tick from where the unit is and what it carries, so it recovers after losses), `Dragon` (End).
- Things found the hard way: an enderman that is stared at stands still, so look away once it is angry; `lookAt` used to turn the
  walking direction too; an eye of ender must be counted down in the same tick (`State.missing`); obsidian needs the diamond pickaxe
  in the hotbar (`Care.arrange`); a bot that eats drops the food when a target is set or a shield is up; junk that is thrown away
  must not be looted again (`Delver.junk`).
- Lab: `gradle runLab` (see README). Run several seeds after any change to `Delver`, `Care` or `Runner`.
- (Replaced in the fourth part: structure search, ore positions from chunks, no fall damage.)
- Lab results are in README ("Speedrun, what to expect"). Not reached: the dragon from an empty bag in one run. Weakest links, in
  order: food before and in the Nether, the blaze fight, ender pearls (time), strongholds under water, the dragon fight is slow.
- Not covered: several units speedrunning together, other server software for `offline-bots`, long runs on the integrated server.

### Claude (chat), branch `ai/army-schematic` (on top of `claude/fix-boat-clutch`, PR #7)

Army workers build `.schem` / `.litematic` files from `visudo/schematics/`. Merge PR #7 first.

- Core: `army/Blueprint.java`, `Missions.schematic`, `JobSpec.blueprint`; `Schematic` reads `.litematic`. Unit tests: `LitematicTest`, `BlueprintTest`.
- Game: `client/army/Mason.java` (the worker: reach, pillars, ladders onto roofs, waiting for items), `Blueprints.java`
  (files, block states, cost). `Worker` hands a job with a blueprint to `Mason`; ordinary build jobs run the old code.
- `Nav.keep`: cells a unit may not dig through (the building under construction). `Bot.hop`, `Mover.halt`, slow final steps.
- Commands: `/visudo army mission schematic`, `/army schematic`; web page: "Missiya" > "Chizma".
- Game test `BlueprintGameTest`: a two-storey house (door, bed, chest, stairs, slabs, wall torch, sand) with exact states and
  exact item use, waiting for missing glass, a 13-high tower cancelled half way and continued, no pillar left behind.
- Tried by hand in the same test world, not kept as a test: a 17x16x15 house with a gable roof and a room without a door,
  1292 of 1292 blocks with 4 workers in about 6800 ticks (under 6 minutes).

Second part, same branch: everything by module buttons, and an army that supplies itself.

- Menu: `ActionSetting` (button), `ListSetting`, `Module.group`. New modules `build-saver`, `blueprint`, `bodyguard`, `body-swap`;
  buttons in `army`, `autopilot`, `notebot`. Results go to on-screen notices, not to the chat.
- Supplies: `army/SupplyPlan` (pure, unit tested) and `Quartermaster` (gather, craft, smelt; natural blocks only; gives up after
  2400 ticks without seeing the block). Orders `farm` (`Farmer`), `fish`, `gear`, `spar` (`Skills`), `protect` (`Guardian`).
- Moving: `Nav` climbs, swims and spends at most about 4 ms a tick on route searches over all units (`Nav.debt`; before this, one
  worker that could not get back made the server fall behind by minutes); units take turns. `Wings`: elytra flight.
- Schematics: rotation, fluids last (`JobSpec.wet`), chest and sign contents, `Blueprints.onGround` (earth under the floor),
  `SchematicFile` (saving), `Farms` (three original farms).
- Bots can never hurt a real player (`ServerLivingEntityEvents.ALLOW_DAMAGE` in `ArmyHub`), except the owner while sparring;
  archers also step aside when someone stands in the line of fire. A test caught an archer killing the owner. Keep it that way.
- Game test `CorpsGameTest`, 13 phases; `-Dvisudo.phase=a+b` runs some of them.

Not covered: a real dedicated server and sending a schematic to it from the client, `/army schematic` itself, real files saved by
the Litematica or WorldEdit mods (the tests write their own), other dimensions, a natural (not flat) world for `gear` and
gathering, fighting while flying, the web page on a phone.

### Claude, committed straight to `main` (owner's instruction), army, ESP, X-ray, mace-pvp, 3D map

CI on commit `7a86bcc`: build (with unit tests) success, gametest success (all groups, including the new group 17).

- Army on servers: the engine is in the common source set (`dev.visudo.client.army`), the client talks to it over a custom
  payload (`ArmyNet`), `/army ...` commands exist on the server side (`ArmyServerCommands`). Checked only on the
  integrated server in CI.
- Army pathing (`Nav`): slabs and stairs, wading, wooden doors and gates, digging through natural walls (never next to
  fluids), re-planning, stall escalation, at most 3 plans per tick for all units. `Pathfinder.Terrain` has `wet`, `extra`, `diggable`.
- Army weapons (`Arsenal`): mace while falling, axe against a raised shield, otherwise the best of sword, spear, axe, mace.
  `Bot.trackFall` counts the fall distance (a bot sends no movement packets, so the game kept it at 0). `/army give <item> [count]`.
- `esp` styles, animations and colours, `xray` overlay, `mace-pvp` (3 modes), `OreScan` shared with `ore-finder`.
- 3D map (`web/map3d.js`): capsule outlines, footprints, red attack lines.
- Game test group 17 (`CombatGroup`): obstacle course, mace smash, weapons, `mace-pvp`: all four phases pass.

Not covered by tests: a real dedicated server (Aternos), a real GPU or phone for the 3D page, how ESP and X-ray look on
screen, the shield-blocking branch for bots (only `MacePlan` unit tests), the spear charge (bots use the spear as a plain
melee weapon), bots taking no fall damage (unchanged). The CI world has the time frozen and runs on software GL.
### Claude (chat), task `tps-meter`, branch `ai/tps-meter`

In progress.
### Claude (chat), branch `claude/route-on-main`

Route commands on top of `main` at `5847cc2`. CI on commit `8e9d2a5`: build (with unit tests) success, gametest
success. Merge THIS branch for the route work; `claude/route-commands` is the older copy of the same files.

- New: `core/RoutePlan.java` (+ test), `client/RouteCommands.java`; one line added in `Commands.java`.
- `/visudo route mark|clear|play [short]|spiral <rings>|wander <radius>|mob <type>|bed`.
- Backlog items covered: 54, 55, 64, 65, 106, 107, 108.
- Not tried in a real game. The owner wants new code comments in Uzbek.
### Claude (chat), branch `ai/fun-modules`

Added at the owner's request: `particle-aura`, `hit-effects`, `treasure-hunt`, `build-challenge`, `speedrun-timer`,
then `auto-hit`, `auto-shield`, `auto-face`, `auto-totem-hotbar`, `arrow-dodge`. `auto-hit`, `auto-face` and
`arrow-dodge` act on mobs only, on purpose: keep it that way (no automatic combat against players).

No draft PR: the owner could not submit the PR form. Not merged into main. None of these was tried in a game.
`main` has moved on since this branch started, so expect to merge `ModuleList.java` by keeping every line.
`ai/merge-new-modules` exists (a copy of `claude/new-modules`), but the merge was not started; the owner postponed it,
so the task is free.

### Claude, branch `claude/notices-autopilot-fixes` (second round)

CI on commit `ebd24e8`: build (with unit tests) success, gametest success.

- All 19 autopilot bugs from the review are addressed: slabs/stairs/dirt path, carpet and thin snow, feet cell,
  portals, lava/cactus neighbours (extra cost, not forbidden), drop heuristic, search spread over ticks,
  no replanning mid-jump, menu time, turning vs stuck, retry delay, partial-route loops, goal height,
  blocks placed on the route, passed waypoints, unloaded goals, water off-path, unlit campfire, replan count.
- New `core/Trips.java`; `Pathfinder` has `Options`, `Search`, and `Terrain.top` / `Terrain.penalty`.
- New commands: `goto add|ahead|look|other|back|again|pause|resume|patrol|status|history`.
- New settings: `max-fall`, `jump`, `min-health`, `sound`; `timeout` 0 means no limit.
- Test fix: the web check in `SurvivalGroup` allows the small `res.js` (it failed the gametest before).
- Mod messages are shown top right (`core/Notices.java`), not in chat.

Not covered by tests: the new commands, slabs in a real world, how the notices look. Army server-side messages
were not checked.

## Feature backlog (the owner's numbered list of 140)

Done (25): 26, 38, 48, 49, 50, 51, 57, 59, 61, 68, 69, 70, 73, 74, 76, 78, 80, 82, 90, 91, 97, 102, 103, 129, 132.
Route branch adds: 54, 55, 64, 65, 106, 107, 108.

Open (other commits, such as `700d2d2` and the new modules on `main`, cover some of these; check before starting):
- 1-20 movement: swim, boat, horse, ladders, vines, scaffolding, doors, gates, trapdoors, gap and sprint jumps,
  diagonal up/down, crawl, sneak at edges, water bucket, water drop, ice braking, bubble columns, minecart.
- 21-25, 27-35 pathfinding: bidirectional A*, chunk-level plan, smoothing, turn and dark costs, prefer roads,
  dig, bridge, pillar, remember closed areas, incremental replan, saved chunk data, alternatives, fall limit by health.
- 36, 37, 39-47 safety: mobs, creepers, eating, night shelter, air, fire, falling blocks, storm, tool wear,
  full inventory, void.
- 52, 53, 56, 58, 60, 62, 63 commands: death point, follow player, village, `~`, Y level, portals, no-go zones.
- 66, 67, 71, 72, 75, 77 display: 3D route, beam, compass turn, minimap, debug cells, coordinate input in menu.
- 79, 81, 83-87 settings: water, blocked blocks, profiles, per world, stop on key press, free camera, smooth turning.
- 88, 89, 92-96, 98-100 code: movement logic in `core`, state enum, fuzz, benchmark, regression tests, maze game
  test, long-keyed map, route export, shared pathfinder with army, end events.
- 101, 104, 105, 109-124: named goals, clickable chat coordinates, other-dimension warning, wait at unloaded
  chunks, find biome and structure, pick up items, wood, mine and return, unload to chest, harvest, spare crops
  and pets, avoid villagers, rails, pressure plates, sculk, endermen, piglin reminder.
- 125-128, 130, 131, 133-140: soul sand, honey, slime, rain, torches, trail marks, quit or run a command when done,
  macro start, web target, height map route, Uzbek and English texts, settings import/export, save failure state.

successfully downloaded text file (SHA: afec81c699ec4e034055c3f129032bf88757b953)