# visudo

Client mod for Minecraft 1.21.11 (Fabric). Single-player and own servers only. Author: MQAH.

Written from scratch: no code from Meteor Client or Horizon. See [CHANGELOG.md](CHANGELOG.md) for what changed.

## Modules

| Group | Module | What it does |
| --- | --- | --- |
| Movement | `sprint`, `flight`, `step`, `auto-walk`, `safe-walk` | Movement helpers |
| Movement | `elytra-fly` | Elytra: in `Boshqarish` mode the movement keys steer the glide (forward goes where you look, back/left/right, jump = up, sneak = down, no key = hover) with smooth acceleration and a crash guard that eases to a stop 1.5 blocks before a wall; in `Oddiy` mode the vanilla physics stay and a firework rocket is used by itself when you are slow. Both start the glide for you. Works by giving the game the start-of-tick velocity that makes its own glide rules move you by the wanted step (no teleporting). Your own world or server |
| World | `highway-builder` | Builds a straight road in the direction you face: a floor, rails on both sides and free space above (`width`, `height`, `rails`, `length`). Digs what is in the way with a hotbar pickaxe, puts blocks from the hotbar like a right click, and walks forward when the stretch ahead is done. Ordinary digging and clicking within reach only |
| World | `pixel-art` | Turn it on and it reads the newest PNG in `visudo/pixelart/` and builds it as a floor of concrete blocks in front of you, through `auto-builder`. Each pixel becomes the nearest concrete colour; transparent pixels stay empty. Settings: `size` (longest side in blocks, up to 256; big pictures are scaled down), `tile` (side of one part in blocks, 0 = whole picture) and `part` (which part to build, counted from 0 row by row). The image moves to `done/` when it starts, and the module turns itself off |
| Misc | `net-jitter` | Measures your ping and its jitter (RFC 3550 style), shows a suggested buffer and warns when the connection is slow (200 ms or more). It does not change game timing |
| Misc | `notebot` | Plays a `.nbs` song (Note Block Studio, versions 0 to 5) on note blocks within reach: tunes them with right clicks, then hits them in time. Put songs in `visudo/songs/`; `/visudo notebot list`, `play <name>`, `stop`. Survival only (a hit breaks a block in creative) |
| Movement | `scaffold` | Lays a block under your feet as you walk (bridging); clicks on a neighbouring block like a right click, one step ahead of you |
| Combat | `kill-aura` | Turns towards and hits creatures near you at the right moment of the attack cooldown. Reach never exceeds the game's own; needs line of sight; leaves tamed pets and armor stands alone |
| Combat | `crystal-aura` | End crystal fighting for crystal PvP: places crystals on obsidian/bedrock and breaks them where they hurt the target most. Damage is worked out like the game does (distance, blocks in the way, difficulty, armor, toughness, protection); skips a crystal that would hurt you more than `max-self` or leave you at a heart; always takes a kill; `face-place` for low targets; offhand or hotbar. Normal reach, no turning |
| Combat | `surround` | Puts a block (obsidian first) on each of the four sides of your feet and puts back a broken one |
| Combat | `crystal-solver` | Plans a chain of 1 to 3 end crystals around the target (a 6×6×6 area), for example one blast to open a wall and the next to hit. Outlines the obsidian to use (green, yellow, red) and shows the damage: a lower bound for the target, an upper bound for you. With `execute` on (off by default) it carries the plan out, checking your own damage again before each step; it waits while `crystal-aura` is on |
| Combat | `auto-trap` | Follows a nearby opponent's movement and puts cobweb on their way and a wall ahead of them from your hotbar; with no web at their feet it drops sand, gravel or an anvil from above. Only players by default |
| Combat | `threat-matrix` | Ranks nearby opponents by weapon, health, armor, distance and approach speed, warns when two close in from opposite sides and shows the most open way out. It only advises, it never moves you |
| Player | `survival-oracle` | Advice only: from your health, hunger, food in the inventory, night, nearby hostiles and whether you are under open sky, suggests the next step (eat, build shelter, fight, look for food, wait). Runs a Monte Carlo estimate over short simulated futures, seeded so the same situation gives the same answer. It never acts for you |
| Combat | `combat-advisor` | Advice only: picks a mode from your health, totems, pearls, the nearest opponent (shield up, attack cooldown, distance, fire or lava): attack, keep distance and heal, break the shield, trap, leave, or hold. It never moves you or attacks |
| Render | `fullbright`, `zoom` | See in the dark, zoom the view |
| Render | `coordinates` | Card with XYZ, facing and Nether/Overworld conversion |
| Render | `stats` | Card with FPS, speed, real clock and tool durability |
| Render | `keystrokes` | W A S D and space keys that light up while pressed |
| Render | `fps-boost` | Lowers view distance, particles and entity distance (only lowers; your values are put back when it is off or the game closes) |
| Render | `esp` | Glow outline on players, hostile and passive mobs, items (your own copy of the entity; nothing is sent) |
| Render | `tracers` | Thin lines from the bottom of the screen to nearby creatures; a dot at the edge when one is off screen or behind you (a picture over the game, nothing is sent) |
| Render | `freecam` | Camera that flies free of your body (the body stands still; keys move the camera; client side only) |
| Render | `nametags` | Name and health above every mob (client side only) |
| Player | `auto-respawn`, `auto-eat`, `auto-tool` | Quality of life |
| Player | `tool-saver` | When the tool you are using has `uses` (default 10) or fewer left, takes it out of your hand (empty or other slot); if there is no safe slot it stops the action |
| Player | `auto-fish` | Hold a rod: casts, reels in when a fish bites and casts again (`recast`, `pause`, `keep-rod`) |
| World | `auto-farm` | Harvests ripe wheat, carrots, potatoes, beetroots and nether wart within reach and sows the same crop again from the hotbar (`replant`, `delay`) |
| World | `auto-breed` | Feeds grown animals next to you with their food from the hotbar; each is left alone for five minutes (`delay`, `keep`) |
| Render | `light-overlay` | Crosses on ground where hostile creatures can appear: red = any time, yellow = in the dark of night (`radius`, `count`, `night`, `through-walls`). Overworld rules |
| Render | `physics-twin` | Predicts where you will be if you keep the same keys down (vanilla walking, jumping and falling rules): a line, the landing point, time to land and fall damage (`ticks`, `line`, `card`). It gives up in water, lava, ladders, cobwebs, slime, on an elytra or while flying |
| Misc | `tps-sync` | Measures the server's real TPS from its time packets and stretches the waiting times of `auto-fish`, `auto-farm` and `auto-breed` to match; card with TPS, jitter and ping |
| World | `portal-router` | Remembers the Nether portals you go through and shows the quickest way to a target: `/visudo portal <x> <z>`, `portal nether <x> <z>`, `portal portals`, `portal clear`. Uses the vanilla portal linking distances and can suggest building portals when you carry obsidian. Distances are straight lines (terrain is not looked at) and it does not walk for you |
| World | `auto-builder` | Builds a `.schem` or `.litematic` file from `visudo/schematics/`: `/visudo build load <name> [x y z]`, `list`, `stop`. Works out the order from what rests on what, adds temporary supports for floating parts and removes them at the end. Cubes, logs and pillars, slabs and stairs are built; other blocks are counted as not supported. Places within reach only and does not walk: the card says where the next block is When a block is out of reach it walks there itself (through `autopilot`) and places it from there |
| World | `collapse-map` | Says how many blocks (sand, gravel, anvils, scaffolding) fall if the block you look at is broken, and outlines the block that would bring down the most. Breaks nothing |
| Movement | `pearl-escape` | Draws where a held ender pearl will land. With `auto` on: when your health is at `health` or less and a hostile creature is near, turns to a safe spot far from it and throws a pearl (short flights only, at most 16 blocks down, never through a mob or player). Without a pearl, without a good spot, or with 5 health or less (the pearl deals 5 damage) it switches `surround` on |
| Player | `auto-armor` | Wears the best armor in your inventory (material and wear, not enchantments) |
| Player | `auto-replenish` | Tops up a low hotbar stack from your bag |
| Player | `inventory-sort` | Merges and sorts the bag by item name, then switches itself off |
| World | `waypoints` | Saved places on the compass bar, death point; one file per world |
| World | `ore-finder` | Ores around you on a card and on the compass bar (reads loaded blocks only; no x-ray drawing) |
| World | `nuker` | Digs the blocks around you nearest first, with ordinary dig steps |
| World | `vein-miner` | Dig one ore or trunk, the connected rest is dug too while you hold the button |
| Autopilot | `autopilot` | Plans a walking route (A*) to a point and walks it with the movement keys. Steps up one block, drops up to three, walks around walls, avoids water, lava, fire, cactus. Does not break or place blocks, open doors, swim or climb stairs and slabs |
| Autopilot | `army` | A controllable bot army (soldiers, archers, workers) in the style of an RTS: select units, give orders, start building and mining missions. Controlled from the game (a stick wand and `/visudo army ...`) and from a web page on your own computer. Single player only, see [Army](#army) |
| Misc | `watermark` | Logo badge in the corner |
| Misc | `chat-macros` | Sends a saved chat line or command when its key is pressed |
| Misc | `profiler` | Card with the time each module takes per tick |

## Use

- Menu: Right Shift, or `/visudo menu`. It adapts to every window size (strip mode on narrow windows).
- Key binds: open a module's settings in the menu, click "Tugma", press a key. Esc, Backspace or Delete clears it. Saved in `config/visudo.json`.
- Commands: `/visudo list`, `/visudo toggle <module>`, `/visudo set <module> <setting> <value>`, `/visudo info <module>`, `/visudo menu`.
- Waypoints: `/visudo waypoint add <name> [x y z]`, `remove <name>`, `list`, `clear`. Saved in `visudo/waypoints/<world>.json`.
- Macros: `/visudo macro add <name> <key> <text...>` (key like `G`, `F6`, `num1`, or `yoq` for none), `run <name>`, `remove <name>`, `list`. Saved in `visudo/macros.json`. Keys work with the `chat-macros` module on.
- Combat and building modules press the same buttons you do (attack, right click). They never extend reach and never send anything the game would not send itself.
- Autopilot: `/visudo goto <x> <y> <z>`, `/visudo goto xz <x> <z>` (any height), `/visudo goto waypoint <name>`, `/visudo stop`. It switches itself off when it arrives, cannot find a way or gets stuck.
- Profile: `/visudo profile` lists the time per tick of every switched-on module.

## Army

Units are real players: each one joins the game with a name (`UFQ_Soldier_1`, `UFQ_Archer_2`, `UFQ_Worker_3`), a tab-list entry, a skin slot, an inventory, health and hunger, like anyone else. They are server-side players without a network connection (the same idea as carpet-style fake players), driven from inside the game: they walk with ordinary player movement (walk, sprint, jump), hit with the ordinary attack (3 blocks, with the game's attack cooldown), shoot a real bow with real arrows, and take damage, die and drop things as a player does. They only obey you and never attack you. Soldiers carry a stone sword and iron armour, archers a bow and leather armour, workers an iron pickaxe and shovel. Turn the module on (`/visudo toggle army`, or any `/visudo army ...` command does it) and the game prints and copies a link like `http://127.0.0.1:8765/#t=...`. It works in single player only (the units live on the integrated server). Turning the module off takes the units out of the game and turning it on lets them join again; their bag, worn armour and position are kept in the mod's own file (`visudo/army/<world>.json`, refreshed every few seconds), because the game's own player file is not applied to these players (found in the game test). Side effects of being players: they show up in the tab list and in `@a` (their joining and advancement messages are hidden from your chat, setting `quiet`), units never hurt each other (an arrow that hits a friend does nothing), and when you go to bed they count as asleep with you, so the night is skipped as usual (tested). Their skin is the game's default one (a real skin needs an online profile).

**From the game**
- `/visudo army spawn <soldier|archer|worker> [count]`, `list`, `select all|none|soldier|archer|worker|<id...>`, `disband [all]`.
- Orders: `move <x> [y] <z>` (`~` is your own position), `attackmove ...`, `guard <x> <z> [radius]`, `patrol <x1> <z1> <x2> <z2> ...`, `follow`, `stop`.
- Missions for workers: `mission clear <x1 y1 z1 x2 y2 z2> [workers]`, `mission build <box> <block> [solid|hollow|walls|floor|roof] [workers]`, `mission house <box> [wall] [floor] [roof]`; for fighters: `mission assault <x y z> [soldiers] [archers]`, `mission guard <x y z> [radius] [seconds]`. `cancel <mission>` stops one.
- Wand (a stick; setting `wand`: stick, blaze_rod, bone, feather or off), right click: on the ground = move, Shift = attack-move, on an enemy = attack, on your own unit = select, in the air = select all, Shift in the air = clear the selection.

**From the web page** (a 3D map of the world the units and you have seen, drawn in the browser with WebGL; no libraries): the terrain looks like blocks and gets more detailed as you zoom in, units are drawn as little players (skin, name, health, held tool, armour), and from far away they turn into RTS markers. The map grows: every chunk the owner or a unit has been near is added (a few at a time, nothing is stored on disk yet). Click or drag a box to select, double click = select every unit of that role, right click = move or attack, right drag = turn the camera, middle button or space + drag = pan, wheel = zoom, `Q`/`E` rotate, `T` tilt, `C` centre, `N` names, `H` fog; `A` attack-move, `M` move, `G` guard, `P` patrol (Enter finishes), `F` follow, `V` survival, `S` stop, `1 2 3` select by role (or recall a control group), `Ctrl+1..9` save a control group; there is a minimap (click or drag to jump). On a phone: one finger pans, two fingers zoom and turn, a long press gives an order. The "Survival" tab shows the selected unit's stage, bag and the ladder it has climbed; "Missiya" draws a work area on the map and starts building, clearing or house missions; "Jurnal" lists what happened.

**Survival units.** A unit created with `survive` (checkbox on the page, `"survive": true` in the API) or ordered with `/visudo army order survive [auto|wood|stone|iron|explore]` joins with an empty bag and has to make its own things, following the game's own rules: it cuts a tree by hand (the time a block takes with the tool it holds, and a block only drops what the right tool allows), makes planks, sticks, a crafting table, wooden then stone then iron tools, a furnace, finds and mines stone and ore (it digs a 1x2 staircase tunnel towards ore it cannot reach), smelts iron and puts on iron armour; soldiers and archers fight back with the best sword they have. When there is nothing left to make it walks to unexplored ground. Crafting and smelting follow the real recipes but happen without opening a menu, smelting takes the game's 10 seconds per ingot and uses wood or coal as fuel, and hunger is topped up (the units do not eat).

**Missions and workers.** A mission is a list of jobs with dependencies (clear first, then build) run by a scheduler that is a Java port of the Agent Hub orchestrator (jobs wait for their dependencies, a unit that fails is replaced by another, a reviewer checks the finished work and adds repair jobs). A worker walks next to the block, swings, and after the time the block would take by hand it breaks; mined blocks go to your inventory. Building takes blocks from your inventory (setting `supply`: `inventory` or `unlimited`; creative mode is free). Bedrock, block entities (chests, spawners) and a few other blocks are never touched; work areas are limited to 20000 blocks and 160 blocks from you (`visudo/army.json`, `limits`).

**Safety of the web page.** The server listens on 127.0.0.1 only, every `/api` call needs the random key from the link (a wrong key is refused and slows down), and a request whose Host or Origin is not the server's own is refused, so another web page in your browser cannot drive the army. Setting `lan` opens it to the local network (the key is still needed, but the Host check cannot be done); leave it off unless you need a second device.

**AI (optional).** `army ai <text>` or the AI box on the page asks a language model for a plan (a list of jobs in a fixed JSON form). The plan is shown to you and nothing happens until you confirm it. Agents are set in `visudo/army.json` (a sample is written on first start); any endpoint that speaks the OpenAI chat format works, a local one (Ollama) or a hosted one; the key is read from an environment variable you name in `keyEnv`, never stored in the file. Nothing is sent anywhere unless you configure an agent.

**Limits (honest list).** Tested in the CI game test (software rendering, singleplayer world): spawning as players (name, tab list), walking, a fight with a standing mob, archers killing a mob with a real bow, soldiers killing a mob that walks at them, follow (units sent 16 blocks away, the owner teleported 20 blocks the other way), guard, patrol between two points, a unit that dies (it leaves the game and the tab list, the army forgets it), going to bed at night with units in the game (the night is skipped), the module switched off (all bots leave) and on again (they rejoin where they stood), the web API (with key, without key, foreign Host, a command), a 3x3 stone platform built by two workers exactly once, a dirt patch dug with the drops in the inventory, a house (stone floor, cobblestone walls, planks roof), an assault, a guard post, the wand (air selects all, a click on a unit toggles it, the ground sends the selection there), disbanding and closing the web server. Survival (game test group 16, same limits): two workers join empty-handed, one makes wooden and stone tools from a tree, the other tunnels into a hill to buried iron with stone tools in its bag, the web page serves the 3D files and reports their bag and ladder, the explored map grows when the owner goes far away, and the units come back with their things after the module is switched off and on. Not tested in game: the whole ladder up to iron armour, fighting while surviving, caves and water, lava, dark mining, many survival units at once, the 3D page on a real GPU or a phone (it was run in a headless Chrome with software WebGL against a fake backend), closing and reopening the world with units, many mobs at once, rough ground and caves, LAN mode, AI with a real model, other dimensions, and workers inside covered or cramped places. Dedicated servers are not supported. A unit that cannot find a way gives up after a few tries and its job goes to another unit.

The army scheduler comes from the author's earlier Agent Hub project; the parts for running command line tools and driving browsers were left out on purpose.

## Build
`gradle build` (Gradle 9.8+ run on JDK 25; the jar targets Java 21). The jar is in `build/libs/`. GitHub Actions builds every push, runs the unit tests and a real-client game test (singleplayer world, screenshots), and publishes the result to the `ci` branch.

## Layout
- `src/main/java/dev/visudo/core`: engine with no Minecraft code (modules, settings, config, failure handling, ores, bearings, waypoints, veins), unit tested.
- `src/main/java/dev/visudo/army` and `.../web`: the army without Minecraft code (units, orders, the job scheduler, command and plan parsing, the AI planner, the local web server), unit tested; its web page is in `src/main/resources/assets/visudo/web`.
- `src/main/java/dev/visudo/menu`: the menu and the HUD cards with no Minecraft code (layout, input, a software `Canvas` they are drawn into), unit tested.
- `src/client/java/dev/visudo/client`: game side (events, commands, modules, the menu screen, HUD).
- `src/gametest`: the real-client game test.
- Logo, mod icon and fonts: `visudo-assets*.zip` in the repo root are unpacked into the jar's resources by the build (the build stops if two zips contain the same file). The text is drawn with Fira Sans (SIL Open Font License, see `assets/visudo/fonts/OFL-FiraSans.txt`).

## How it is drawn
The menu and the HUD cards are composed into pixel buffers (anti-aliased shapes, icons and text rendered at the exact device size) and shown as single textures, 1:1 on screen. That keeps them sharp at every window size and GUI scale, and independent of how the game orders its own draw calls.

## How to add a module
1. Write a class in `src/client/java/dev/visudo/client/modules/` that extends `dev.visudo.core.Module`:
   ```java
   public final class HelloModule extends Module {
       private final IntSetting times = add(new IntSetting("times", "How many times.", 3, 1, 10));

       public HelloModule() {
           super("hello", "Says hello.", Category.MISC);
       }

       @Override
       protected void onTick() {
           // runs 20 times a second while the module is on
       }
   }
   ```
   Settings: `BoolSetting`, `IntSetting`, `DoubleSetting`, `ChoiceSetting`. They show up in the menu, in `/visudo set`, and in the config file by themselves.
2. Add `add(new HelloModule());` in `ModuleList.registerAll()`.
3. Undo everything in `onDisable()` (restore what you changed). Exceptions in hooks are caught: a module that fails three times in a short time is switched off and reported, it never crashes the game.
4. Put logic that needs no game classes into `core` and test it in `src/test` (JUnit). Add the module to the game test in `src/gametest` if it can be checked in a real world.
5. Text on a HUD: build it from `HudCard` or `CompassBar` (menu package) and show it from `gui/Hud`.
