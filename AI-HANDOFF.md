# AI handoff notes

For any AI (or person) working on this repository. Add your own entry at the top of the log.

## Log

### 2026-12-22, Claude, branch `claude/notices-autopilot-fixes`

Requested by the owner: show all mod messages outside chat (top right), fix the autopilot errors, add 140 features.

Done (NOT compiled or tested locally; check the CI result before merging):
- `core/Notices.java` (new): message queue, 8 s lifetime, wrapped at 44 characters.
- `Chat.info`, `Commands.reply` and `Commands.fail` now write to Notices. `gui/Hud.java` draws them top right.
  Not checked: messages sent from the army server side (`army` packages).
- Autopilot: dirt path and farmland count as floor; feet cell is right on low blocks; portals are avoided;
  unlit campfires are not; no replanning mid-jump; menu time no longer counts toward timeout; turning is not
  reported as stuck; 1 s wait between failed plans; goal height tolerance 0.75.
- Pathfinder: heuristic no longer overestimates drops.

Still open (autopilot bugs): slabs and stairs as floor; carpet and snow layers seen as walls; cells next to lava
or cactus are not avoided; search runs on the client tick (can freeze); placed blocks noticed only when stuck;
passed waypoints can pull the player back; unreachable or unloaded goals repeat full searches; partial routes can
loop; off-path check ignores water; `replans` counts the first plan.

## Feature backlog (the owner's numbered list; none done yet)

- 1-20 movement: swim, boat, horse, ladders, vines, scaffolding, doors, gates, trapdoors, gap and sprint jumps,
  diagonal up/down, crawl, sneak at edges, water bucket, water drop, ice braking, bubble columns, minecart.
- 21-35 pathfinding: bidirectional A*, chunk-level plan, smoothing, turn/dark/edge costs, prefer roads, dig,
  bridge, pillar, remember closed areas, incremental replan, saved chunk data, alternatives, fall limit by health.
- 36-47 safety: mobs, creepers, low health, eating, night shelter, air, fire, falling blocks, storm warning,
  tool wear, full inventory, void.
- 48-65 commands: pause, waypoint queue, patrol, return, death point, follow player, go to mob, bed, village,
  looked-at block, `~`, heading, Y level, Nether conversion, portals, no-go zones, record and replay route.
- 66-77 display: 3D route, beam, distance, ETA, progress, compass turn, minimap, sound, stop reason, debug cells,
  statistics, coordinate input in menu.
- 78-87 settings: fall height, water, jumping, blocked blocks, no timeout, profiles, per world, stop on key press,
  free camera, smooth turning.
- 88-100 code and tests: movement logic in `core`, state enum, heuristic test, slab/path tests, fuzz, benchmark,
  regression tests, maze game test, long-keyed map, time budget per tick, route export, shared pathfinder with
  army, end events.
- 101-124: named goals, trip history, repeat trip, clickable chat coordinates, other-dimension warning, best
  order of points, wander, spiral explore, wait at unloaded chunks, find biome, find structure, pick up items,
  wood, mine and return, unload to chest, harvest, spare crops, spare pets, avoid villagers, rails, pressure
  plates, sculk, endermen, piglin gold reminder.
- 125-140: soul sand speed, honey, slime, rain, night warning, torches, trail marks, food check, quit when done,
  command when done, macro start, web target, height map route, Uzbek and English texts, settings import/export,
  save failure state as JSON for tests.
