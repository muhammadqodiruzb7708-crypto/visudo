# visudo

Client mod for Minecraft 1.21.11 (Fabric). Single-player and own servers only. Author: MQAH.

Written from scratch: no code from Meteor Client or Horizon. See [CHANGELOG.md](CHANGELOG.md) for what changed.

## Modules

| Group | Module | What it does |
| --- | --- | --- |
| Movement | `sprint`, `flight`, `step`, `auto-walk`, `safe-walk` | Movement helpers |
| Movement | `elytra-fly` | Elytra: in `Boshqarish` mode the movement keys steer the glide (forward goes where you look, back/left/right, jump = up, sneak = down, no key = hover) with smooth acceleration and a crash guard that eases to a stop 1.5 blocks before a wall; in `Oddiy` mode the vanilla physics stay and a firework rocket is used by itself when you are slow. Both start the glide for you. Works by giving the game the start-of-tick velocity that makes its own glide rules move you by the wanted step (no teleporting). Your own world or server |
| World | `highway-builder` | Builds a straight road in the direction you face: a floor, rails on both sides and free space above (`width`, `height`, `rails`, `length`). Digs what is in the way with a hotbar pickaxe, puts blocks from the hotbar like a right click, and walks forward when the stretch ahead is done. Ordinary digging and clicking within reach only |
| Misc | `notebot` | Plays a `.nbs` song (Note Block Studio, versions 0 to 5) on note blocks within reach: tunes them with right clicks, then hits them in time. Put songs in `visudo/songs/`; `/visudo notebot list`, `play <name>`, `stop`. Survival only (a hit breaks a block in creative) |
| Movement | `scaffold` | Lays a block under your feet as you walk (bridging); clicks on a neighbouring block like a right click, one step ahead of you |
| Combat | `kill-aura` | Turns towards and hits creatures near you at the right moment of the attack cooldown. Reach never exceeds the game's own; needs line of sight; leaves tamed pets and armor stands alone |
| Combat | `crystal-aura` | End crystal fighting for crystal PvP: places crystals on obsidian/bedrock and breaks them where they hurt the target most. Damage is worked out like the game does (distance, blocks in the way, difficulty, armor, toughness, protection); skips a crystal that would hurt you more than `max-self` or leave you at a heart; always takes a kill; `face-place` for low targets; offhand or hotbar. Normal reach, no turning |
| Combat | `surround` | Puts a block (obsidian first) on each of the four sides of your feet and puts back a broken one |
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
| Player | `auto-armor` | Wears the best armor in your inventory (material and wear, not enchantments) |
| Player | `auto-replenish` | Tops up a low hotbar stack from your bag |
| Player | `inventory-sort` | Merges and sorts the bag by item name, then switches itself off |
| World | `waypoints` | Saved places on the compass bar, death point; one file per world |
| World | `ore-finder` | Ores around you on a card and on the compass bar (reads loaded blocks only; no x-ray drawing) |
| World | `nuker` | Digs the blocks around you nearest first, with ordinary dig steps |
| World | `vein-miner` | Dig one ore or trunk, the connected rest is dug too while you hold the button |
| Botlar | `autopilot` | Walks you to a point, a saved place, a distance ahead, after a player or an animal, or round a patrol, with A* routes and the movement keys. Everything is on buttons in the module's page (go, queue, follow, patrol, pause, save place); nothing has to be typed |
| Botlar | `build-saver` | Frames a building (found automatically from the block you look at, or set by two corners) and saves it to `visudo/schematics/<name>.schem` with chest contents and sign text |
| Botlar | `blueprint` | Shows a saved building as a frame in the world, turns it by 90 degrees, and sends workers to build it there, also in another world |
| Botlar | `bodyguard` | A squad that stays with you and fights every mob that threatens you; fallen guards are replaced. Never attacks players |
| Botlar | `body-swap` | You step into a unit's body and play as it (its place, bag, health, effects), jump from unit to unit with the arrow keys, and come back; your own body is kept safe meanwhile |
| Botlar | `offline-bots` | Up to 10 players with offline accounts join the server you are on, through the ordinary login, so they also work on a vanilla server without the mod. They follow, guard you from mobs, eat, hunt, wear armour, gather the block you look at and bring it to you. See [Offline bots](#offline-bots) |
| Botlar | `seed-map` | Bots scout an area, recognise ships, portals, villages, temples and mineshafts by sight, work out the world seed from them, and the card then shows the nearest stronghold, fortress and other places. See [Seed map](#seed-map) |
| Autopilot | `army` | A controllable bot army (soldiers, archers, workers) in the style of an RTS: select units, give orders, start building and mining missions. Controlled from the game (a stick wand and `/visudo army ...`) and from a web page on your own computer. Single player only, see [Army](#army) |
| Misc | `watermark` | Logo badge in the corner |
| Misc | `chat-macros` | Sends a saved chat line or command when its key is pressed |
| Misc | `profiler` | Card with the time each module takes per tick |

## Use

- Menu: Right Shift, or `/visudo menu`. It adapts to every window size (strip mode on narrow windows).
- Key binds: open a module's settings in the menu, click "Tugma", press a key. Esc, Backspace or Delete clears it. Saved in `config/visudo.json`.
- Pages: "Modullar" (the columns), "Dizayn" (themes, colours, shape, HUD cards), "Profillar" (up to 12 saved sets of modules, settings and theme). "Barcha sozlamalar" under a module opens a page of its own with one column per group. See [Design](#design).
- Settings: drag a slider, or click its number and type the exact value. Right click puts a setting back; a small dot marks what was changed, and the tooltip tells the original value. `F` or the star keeps a module at the top of its column. `/` searches modules or, on a page, its settings.
- Commands: `/visudo list`, `/visudo toggle <module>`, `/visudo set <module> <setting> <value>`, `/visudo info <module>`, `/visudo menu`.
- Waypoints: `/visudo waypoint add <name> [x y z]`, `remove <name>`, `list`, `clear`. Saved in `visudo/waypoints/<world>.json`.
- Macros: `/visudo macro add <name> <key> <text...>` (key like `G`, `F6`, `num1`, or `yoq` for none), `run <name>`, `remove <name>`, `list`. Saved in `visudo/macros.json`. Keys work with the `chat-macros` module on.
- Combat and building modules press the same buttons you do (attack, right click). They never extend reach and never send anything the game would not send itself.
- Autopilot: `/visudo goto <x> <y> <z>`, `/visudo goto xz <x> <z>` (any height), `/visudo goto waypoint <name>`, `/visudo stop`. It switches itself off when it arrives, cannot find a way or gets stuck.
- Profile: `/visudo profile` lists the time per tick of every switched-on module.

<a id="design"></a>
## Design

- Eleven themes (`menu/Theme`): the original violet one and ten made from the owner's palette pictures (Shafaq, Tong, Olov, O'rmon, Grafit, Lavanda, Ametist, Yoqut, Anor, Tokio tuni). Lavanda is a light theme.
- A theme is five colours; every other colour (borders, quiet text, text on the accent) is worked out from them with a contrast rule, so text stays readable with any choice. Pick your own with hue, saturation and brightness sliders, take a random set that goes together, or share a theme as a short code (`VT1-...`) through the clipboard.
- Shape: background (coloured, dark or none), opacity, corners, shadow, row height, menu size, animation speed. The cards on the game screen have their own opacity, size, corners and shadow.
- The theme can change by itself with the dimension or with day and night. The web page takes the colours of the game's theme.
- "Belgilar rangi" sets the colours of players, monsters, animals, items and your own units for `esp`, `tracers` and `nametags` together.

## Offline bots

The `offline-bots` module opens ordinary connections from your computer to the server you are playing on, each with an offline account name (`<ismi>_1`, `<ismi>_2`, ...). The server sees normal players; nothing has to be installed on it.

- Settings: how many (`soni`, 1 to 10), the name (`ismi`), guard (`himoya`), and `ruxsatim-bor` ("I have permission"), which has to be on for any server that is not on your own network. Buttons: follow, stay, gather the block I look at, bring me the things.
- They need a server with `online-mode=false`. Where the server checks accounts, asks for `/login`, has a whitelist or a ban, the bots leave and say why; there is no way round any of that, on purpose. They do not hide what they are: the client name sent to the server is the real one (`fabric`).
- They join one at a time and come back after a kick or a restart of the server (after 5, 15, 45, 120 and 300 seconds), except after a ban, whitelist, account check or a kick that says bots are not allowed.
- They fight mobs only, never players. They gather only blocks they can see, and look around for them when there are none in view. They follow, guard, gather and give; building, farming and the speedrun are for `army` units, which live on a server with the mod.
- Tested against the real vanilla 1.21.11 server in a natural world with 3 bots (`OfflineBotsGameTest`, `-Dvisudo.vanilla=<server.jar>`): join, follow, gather and deliver, guard, eat, return after death and a kick, leave. Not tested: Paper and other server software, proxies, protocol translators.

## Army

Units are real players: each one joins the game with a name (`UFQ_Soldier_1`, `UFQ_Archer_2`, `UFQ_Worker_3`), a tab-list entry, a skin slot, an inventory, health and hunger, like anyone else. They are server-side players without a network connection (the same idea as carpet-style fake players), driven from inside the game: they walk with ordinary player movement (walk, sprint, jump), hit with the ordinary attack (3 blocks, with the game's attack cooldown), shoot a real bow with real arrows, and take damage, die and drop things as a player does. They only obey you and never attack you. By default soldiers carry a stone sword and iron armour, archers a bow and leather armour, workers an iron pickaxe, shovel and axe; the setting `aslaha` (basic, iron, diamond, netherite) gives fighters better weapons, a shield, golden apples, and from diamond up an elytra with rockets (netherite: a mace too). Turn the module on (`/visudo toggle army`, or any `/visudo army ...` command does it) and the game prints and copies a link like `http://127.0.0.1:8765/#t=...`. It works in single player only (the units live on the integrated server). Turning the module off takes the units out of the game and turning it on lets them join again; their bag, worn armour and position are kept in the mod's own file (`visudo/army/<world>.json`, refreshed every few seconds), because the game's own player file is not applied to these players (found in the game test). Side effects of being players: they show up in the tab list and in `@a` (their joining and advancement messages are hidden from your chat, setting `quiet`), units never hurt each other (an arrow that hits a friend does nothing), and when you go to bed they count as asleep with you, so the night is skipped as usual (tested). Their skin is the game's default one (a real skin needs an online profile).

**From the module's page (no typing).** The `army` module has a button for everything common: create units, follow, go or attack where I look, guard here, farm, fish, get geared up, spar with me, survive, stop, open the web page, disband. Results are shown on the screen, not in the chat.

- *Gear up* (`gear`): a unit starts from what it has and works its way to a shield, iron and then diamond tools and armour, gathering, crafting and smelting by the game's recipes.
- *Speedrun* (`speedrun`): from an empty bag to the Ender Dragon: tools, food, iron armour, a Nether portal cast from lava and water buckets, the fortress, blaze rods, ender pearls, the stronghold (found by throwing eyes of ender), the End portal, the crystals, the dragon. Times per stage are shown on the screen. See [Speedrun](#speedrun).
- *Fish* (`fish`): casts into open water near the point, reels in when a fish bites, and puts the catch in a chest nearby.
- *Farm* (`farm`): harvests ripe crops, plants them again, and carries the harvest to a chest nearby.
- *Spar* (`spar`): a soldier fights you with everything it knows; the fight ends when one of you is weak, and both are healed.
- Units climb ladders and vines, swim across deep water, and with an elytra and rockets fly to places farther than 48 blocks or after you when you fly (the chestplate goes back on after landing).

**From the game**
- `/visudo army spawn <soldier|archer|worker> [count]`, `list`, `select all|none|soldier|archer|worker|<id...>`, `disband [all]`.
- Orders: `move <x> [y] <z>` (`~` is your own position), `attackmove ...`, `guard <x> <z> [radius]`, `patrol <x1> <z1> <x2> <z2> ...`, `follow`, `stop`.
- Missions for workers: `mission clear <x1 y1 z1 x2 y2 z2> [workers]`, `mission build <box> <block> [solid|hollow|walls|floor|roof] [workers]`, `mission house <box> [wall] [floor] [roof]`, `mission schematic <file> [x y z] [workers] [noclear]` (see [Schematics](#schematics)); for fighters: `mission assault <x y z> [soldiers] [archers]`, `mission guard <x y z> [radius] [seconds]`. `cancel <mission>` stops one.
- Wand (a stick; setting `wand`: stick, blaze_rod, bone, feather or off), right click: on the ground = move, Shift = attack-move, on an enemy = attack, on your own unit = select, in the air = select all, Shift in the air = clear the selection.

**From the web page** (a 3D map of the world the units and you have seen, drawn in the browser with WebGL; no libraries): the terrain looks like blocks and gets more detailed as you zoom in, units are drawn as little players (skin, name, health, held tool, armour), and from far away they turn into RTS markers. The map grows: every chunk the owner or a unit has been near is added (a few at a time, nothing is stored on disk yet). Click or drag a box to select, double click = select every unit of that role, right click = move or attack, right drag = turn the camera, middle button or space + drag = pan, wheel = zoom, `Q`/`E` rotate, `T` tilt, `C` centre, `N` names, `H` fog; `A` attack-move, `M` move, `G` guard, `P` patrol (Enter finishes), `F` follow, `V` survival, `S` stop, `1 2 3` select by role (or recall a control group), `Ctrl+1..9` save a control group; there is a minimap (click or drag to jump). On a phone: one finger pans, two fingers zoom and turn, a long press gives an order. The "Survival" tab shows the selected unit's stage, bag and the ladder it has climbed; "Missiya" draws a work area on the map and starts building, clearing or house missions; "Jurnal" lists what happened.

**Survival units.** A unit created with `survive` (checkbox on the page, `"survive": true` in the API) or ordered with `/visudo army order survive [auto|wood|stone|iron|explore]` joins with an empty bag and has to make its own things, following the game's own rules: it cuts a tree by hand (the time a block takes with the tool it holds, and a block only drops what the right tool allows), makes planks, sticks, a crafting table, wooden then stone then iron tools, a furnace, finds and mines stone and ore (it digs a 1x2 staircase tunnel towards ore it cannot reach), smelts iron and puts on iron armour; soldiers and archers fight back with the best sword they have. When there is nothing left to make it walks to unexplored ground. Crafting and smelting follow the real recipes but happen without opening a menu; wood or coal is used as fuel. Hunger is real for these units: they hunt, cook the meat, eat, and go looking for animals when nothing is near. They raise a shield against creepers, wall themselves in to heal, dig out of water and lava, and after a death they are born again at the world spawn, fetch what they dropped when that is possible, and go on with the order (up to 20 deaths).

**Natural worlds.** To reach a place in ordinary terrain a survival unit walks, digs and bridges (`Delver`): the route search counts the time to dig and to place blocks, holes next to lava or water are plugged, and it sneaks along edges. Only natural blocks are dug, apart from fortresses and strongholds during a speedrun.

<a id="senses"></a>**What a unit knows.** Only what a player in its place could see, hear or remember (`Sight`, `Scout`):

- *Sight.* A block counts as found when a line from the unit's eyes reaches one of its faces, up to 64 blocks away (20 in complete darkness). Ore inside rock, behind a wall or in a cave nobody has entered is unknown, also to the route planner, which takes unseen space for solid rock. What has been seen is remembered, so a unit goes back for ore it passed earlier.
- *Searching.* When nothing is in sight it explores caves towards the parts it has not seen, or digs a staircase to the height where that ore is common (a table players know, for example iron at 16) and then a level tunnel. Without a shield, or hurt, it stays out of caves. The Nether is searched region by region for a fortress; a bastion in view crosses that region off.
- *Stronghold.* It throws an eye of ender, watches which way it flies, walks aside, throws another and goes to where the two lines cross; inside it walks the corridors, opens doors and looks for the portal frame. The game's own seed is never read; a seed that the units worked out themselves (next point) spares the eyes.
- *Seed.* What units and you see goes into one shared notebook, see [Seed map](#seed-map).
- *Hearing.* Steps, doors, shots and explosions within 16 blocks reach it through the game's own vibration events (sneaking is silent). A mob behind a wall that keeps still is unknown to it. *Touch.* A unit that is bumped looks at who did it and makes way.
- *Doors and blocks.* Wooden and copper doors and gates are opened by hand and closed behind the unit, iron doors with the button or lever next to them. Every block type in the game (1161) was put in a unit's way in a test, and it got past each one unhurt.
- *Falls* hurt a unit like any player (hay, water and slime soften them). It sneaks at edges, and with a water bucket it lands in its own water and scoops it up again; fighters with iron gear and better carry one.

<a id="speedrun"></a>**Speedrun, what to expect.** The stages were measured on a headless server in natural worlds (game time, one unit):

| Start | Result |
| --- | --- |
| Empty bag | about a third of the long runs (25 to 60 minutes each, four seeds) got into the Nether, after 9 to 41 minutes, some after a death and a new start. The best run entered the Nether after 17 min 24 s without a death, found a fortress by itself after 20 minutes and died hunting blazes after 24. No run from an empty bag has reached the dragon yet |
| Given iron gear and food, in the Nether | fortress found in 1 min 20 s to 4 minutes; 7 blaze rods after 14 minutes in the run that finished that stage |
| Given iron gear, 7 blaze rods and 14 pearls, at the world spawn | two seeds, two runs each. First seed: stronghold about 1350 blocks away found with eyes, portal room, End, ten crystals and the dragon in one go, 28 min 46 s and 30 min 27 s, no deaths. Second seed: the End after 17 and 18 minutes, then died there with three and two crystals left (once thrown into the void by the dragon) |
| The same start, but scouts have worked out the seed first | two seeds, two runs each. First seed: in the End after 8 min 22 s and 8 min 39 s; once the dragon was dead after 22 min 6 s without a death, once the unit died in the dragon fight. Second seed, stronghold under a lake: in the End after 9 min 36 s and 9 min 51 s; once it died there in the dragon's breath, once the dragon was at 11 of 200 health when the test ended after 50 minutes (both causes were fixed afterwards) |
| Given iron gear, straight into the End | crystals and dragon in 13 minutes on one seed, no deaths; on another the dragon was at 14 of 200 health when the test ended after 30 minutes. Four later runs: dragon dead after about 19 and 28 minutes in two, thrown off the island by the dragon in the other two |

`SpeedrunGameTest` runs a part of it in an ordinary singleplayer world from the module's button (portal, Nether, the first crystals).

Not measured since units stopped using the game's hidden data: collecting the ender pearls to the end. Known weak points: ore under water (shafts flood), places with few animals, several skeletons at once, the blaze fight, being thrown off the End island by the dragon. Expect deaths on the way; the unit starts again by itself.

<a id="seed-map"></a>**Seed map.** The `seed-map` module (or the "Sid" tab of the web page) sends scouts (order `scout`) over an area of 200 to 6000 blocks around you. They spread out, and when one sees blocks that do not belong in nature it goes there, looks at the thing from several sides and dives if it is under water. What it sees is compared with the shapes of the game's own structures: shipwrecks, ocean ruins, desert pyramids, igloos, jungle temples, swamp huts, villages, ruined portals, fortresses, and the dirt-floored first room of a mineshaft. You count too: what you see on the way is added.

- Everything is kept in one file per world, `visudo/atlas/<world>.json`: the structures (what, where, who found it), the biomes the units stood in, the seed, and the places worked out from it.
- The place, the turn and the kind of a structure all follow from the seed, so four to seven structures are enough. The lower 48 bits are found by a search in steps (`core/SeedCracker`, seconds of work on a low-priority thread), one mistaken sighting is found and dropped, and the upper 16 bits come from the biomes (at least 16 notes).
- With the seed known the module's card, the compass and the web map show the nearest stronghold, fortress, bastion, villages, trial chambers, monuments and more, and a speedrun walks straight to the fortress and the stronghold. The rooms follow from the seed too: the unit digs directly to the portal room and to the blaze spawners. If the stronghold lies under a lake or the sea it dives to the bottom, digs three blocks down, closes the hole above its head and goes on in dry rock.
- Measured with six empty-handed units, radius 1500: the exact seed after 6 min 49 s of game time on one world and 19 min 8 s on another, from five structures each. In a check with units brought next to 54 structures in two worlds 32 were recognised, 22 were missed (mostly portals and ruins under the ground or deep in the sea) and none was taken for something else; the seed came out exact in both.
- Nothing is taken from the game's own seed, `/seed` or `/locate`, and no command is used. It needs a natural world made by the normal generator (not superflat, not a data pack with other rules). It is meant for your own worlds: many servers forbid working out their seed.

**Missions and workers.** A mission is a list of jobs with dependencies (clear first, then build) run by a scheduler that is a Java port of the Agent Hub orchestrator (jobs wait for their dependencies, a unit that fails is replaced by another, a reviewer checks the finished work and adds repair jobs). A worker walks next to the block, swings, and after the time the block would take by hand it breaks; mined blocks go to your inventory. Building takes blocks from your inventory (setting `supply`: `inventory` or `unlimited`; creative mode is free). Bedrock, block entities (chests, spawners) and a few other blocks are never touched; work areas are limited to 20000 blocks and 160 blocks from you (`visudo/army.json`, `limits`).

<a id="schematics"></a>**Schematics.** Put a Sponge `.schem` or Litematica `.litematic` file in `visudo/schematics/` (in the game folder) and the workers build it: `/visudo army mission schematic house` (the lowest corner is two blocks from you, or give `x y z`), `/army schematic house 4` on a server, or "Missiya" > "Chizma" on the web page (use the page for file names with spaces). The place is cleared first (`noclear` skips that); blocks that already match the schematic are left alone, so the same command continues a cancelled or half-finished build. Block states are kept exactly: stairs, doors, beds, slabs, wall torches. The build goes up in bands of four layers. For high places a worker puts up a temporary pillar of coarse dirt next to the building, climbs onto it by jumping, and takes it down afterwards, also when the mission is cancelled or the worker dies. A worker that is closed in and finds no way out is moved outside as a last resort.
Materials come from your inventory (a double slab costs two, a door or bed one item; a chest or shulker box with something in it is never used up). With `material-topish` on, workers fetch what is missing themselves: they look for natural blocks, mine, craft and smelt, and bring it back; what cannot be found that way (or everything, with the setting off) is listed and waited for, five minutes at most. Turning by 90, 180 and 270 degrees, water, lava and waterlogged blocks (poured last; one water bucket is enough, lava takes a bucket each), chest contents (paid from your inventory, free in creative) and sign text (text only, no click commands) are supported. On uneven ground hills are cut away and gaps of up to 6 blocks under the floor are filled with earth. At the end the message says how many blocks are in place. Not built: blocks without an item, kelp, seagrass and coral, entities (item frames, armour stands), and the blocks an ordinary mission refuses too (spawners, command blocks, TNT...). Size: 128 blocks a side, 400000 blocks of volume.

**Ready-made farms.** Three original farms are written to `visudo/schematics/` on first use: `ferma-shakarqamish` (automatic sugar cane: observers, pistons, a water stream and hoppers into a chest), `ferma-dala` (a 9x9 field with water, light and a chest, worked by units with the farm order) and `ferma-tajriba` (a dark tower 28 high: mobs are washed into a shaft and land with about one heart left; put it away from caves, or light them up, or the mobs appear there instead). Any other farm works as a `.litematic` or `.schem` file you put in the folder.

**Safety of the web page.** The server listens on 127.0.0.1 only, every `/api` call needs the random key from the link (a wrong key is refused and slows down), and a request whose Host or Origin is not the server's own is refused, so another web page in your browser cannot drive the army. Setting `lan` opens it to the local network (the key is still needed, but the Host check cannot be done); leave it off unless you need a second device.

**AI (optional).** `army ai <text>` or the AI box on the page asks a language model for a plan (a list of jobs in a fixed JSON form). The plan is shown to you and nothing happens until you confirm it. Agents are set in `visudo/army.json` (a sample is written on first start); any endpoint that speaks the OpenAI chat format works, a local one (Ollama) or a hosted one; the key is read from an environment variable you name in `keyEnv`, never stored in the file. Nothing is sent anywhere unless you configure an agent.

**Limits (honest list).** Units need this mod on the world or server they play in; they cannot join a server without it. (For servers without the mod there is the separate `offline-bots` module, with fewer skills.) They never fight real players on their own (sparring with you, at your request, is the only exception). Measured in the test world with 24 units: 0.3 to 1.7 ms a tick standing and about 3.5 ms walking (two runs), out of the 50 ms a tick has. Route searching is held to about 4 ms a tick on average over all units. Tested in the CI game test (software rendering, singleplayer world): spawning as players (name, tab list), walking, a fight with a standing mob, archers killing a mob with a real bow, soldiers killing a mob that walks at them, follow (units sent 16 blocks away, the owner teleported 20 blocks the other way), guard, patrol between two points, a unit that dies (it leaves the game and the tab list, the army forgets it), going to bed at night with units in the game (the night is skipped), the module switched off (all bots leave) and on again (they rejoin where they stood), the web API (with key, without key, foreign Host, a command), a 3x3 stone platform built by two workers exactly once, a dirt patch dug with the drops in the inventory, a house (stone floor, cobblestone walls, planks roof), an assault, a guard post, the wand (air selects all, a click on a unit toggles it, the ground sends the selection there), disbanding and closing the web server. Survival (game test group 16, same limits): two workers join empty-handed, one makes wooden and stone tools from a tree, the other sees an iron ore on the side of a hill and follows the vein, with stone tools in its bag, the web page serves the 3D files and reports their bag and ladder, the explored map grows when the owner goes far away, and the units come back with their things after the module is switched off and on. Survival, digging and the speedrun were also run for many hours of game time in natural worlds on a headless server (`gradle runLab`, see Development). Not tested in game: many survival units at once in a natural world, the 3D page on a real GPU or a phone (it was run in a headless Chrome with software WebGL against a fake backend), closing and reopening the world with units, many mobs at once, LAN mode, AI with a real model, and workers inside covered or cramped places. Dedicated servers are not supported. A unit that cannot find a way gives up after a few tries and its job goes to another unit.

The army scheduler comes from the author's earlier Agent Hub project; the parts for running command line tools and driving browsers were left out on purpose.

## Build
`gradle build` (Gradle 9.8+, JDK 21+). The jar is in `build/libs/`. GitHub Actions builds every push, runs the unit tests and a real-client game test (singleplayer world, screenshots), and publishes the result to the `ci` branch.

`gradle runLab` starts a headless server with the mod in a natural world, with time running as fast as the machine allows, gives one bot an order and prints what it does. Settings: `-Dlab.order=gear|speedrun|survive|scout|blocks|senses|relics` (`scout`: seed finding in a natural world, `-Dlab.radius`; `relics`: are real structures recognised by sight, and is the seed right; `blocks`: every block type as an obstacle; `senses`: falls, sight, hearing, touch, doors), `-Dlab.ticks`, `-Dlab.count`, `-Dlab.every` (how often a line is printed), `-Dlab.setup`, `-Dlab.after` and `-Dlab.later` (server commands separated by `;`), `-Dlab.dir`. Put `eula.txt` and `server.properties` (seed, `online-mode=false`, `max-tick-time=-1`) into the run folder first.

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
   Settings: `BoolSetting`, `IntSetting`, `DoubleSetting` (`asPercent()` shows 0.82 as 82%), `ChoiceSetting` (`swatches` shows colours), `ColorSetting`, `ListSetting`, `ActionSetting` (a button). `group("Title", ...)` makes a group (a column on the module's page), `showIf(condition, ...)` hides settings that do not matter now, and Uzbek titles for English names live in `menu/Labels`. They show up in the menu, in `/visudo set`, and in the config file by themselves.
2. Add `add(new HelloModule());` in `ModuleList.registerAll()`.
3. Undo everything in `onDisable()` (restore what you changed). Exceptions in hooks are caught: a module that fails three times in a short time is switched off and reported, it never crashes the game.
4. Put logic that needs no game classes into `core` and test it in `src/test` (JUnit). Add the module to the game test in `src/gametest` if it can be checked in a real world.
5. Colours come from `Theme.now()`, never from constants. Text on a HUD: build it from `HudCard` or `CompassBar` (menu package) and show it from `gui/Hud`.
