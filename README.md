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
| Autopilot | `autopilot` | Plans a walking route (A*) to a point and walks it with the movement keys. Steps up one block, drops up to three, walks around walls, avoids water, lava, fire, cactus. Does not break or place blocks, open doors, swim or climb stairs and slabs |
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

## Build
`gradle build` (Gradle 9.8+, JDK 21+). The jar is in `build/libs/`. GitHub Actions builds every push, runs the unit tests and a real-client game test (singleplayer world, screenshots), and publishes the result to the `ci` branch.

## Layout
- `src/main/java/dev/visudo/core`: engine with no Minecraft code (modules, settings, config, failure handling, ores, bearings, waypoints, veins), unit tested.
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
