# AI handoff notes

For any AI (or person) working on this repository. Add your own entry at the top of the log.

## Log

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