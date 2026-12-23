# AI handoff notes

For any AI (or person) working on this repository. Add your own entry at the top of the log.

## Log

### Claude, branch `claude/route-commands` (third round)

Started from `claude/notices-autopilot-fixes` at `700d2d2` (your autopilot movement commit is included, unchanged).
To avoid collisions this branch does not touch `AutopilotModule`, `Pathfinder` or their tests.

- New: `core/RoutePlan.java` (+ test), `client/RouteCommands.java`; one line added in `Commands.java`.
- `/visudo route mark|clear|play [short]|spiral <rings>|wander <radius>|mob <type>|bed`.
- Backlog items covered: 54, 55, 64, 65, 106, 107, 108.

Heads-up for merging: `main` (`3207f12`) changed `Pathfinder.java` (wading, digging), and so did the
`claude/notices-autopilot-fixes` line. Expect a conflict there. `perf/autopilot-pathfinder` also changes it.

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

Done by the second round (25): 26, 38, 48, 49, 50, 51, 57, 59, 61, 68, 69, 70, 73, 74, 76, 78, 80, 82, 90, 91, 97,
102, 103, 129, 132. Third round: 54, 55, 64, 65, 106, 107, 108.

Open (check commit `700d2d2` for movement items before starting on 1-20):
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
