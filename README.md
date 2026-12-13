# visudo

Client mod for Minecraft 1.21.11 (Fabric). Single-player and own servers only. Author: MQAH.

Written from scratch: no code from Meteor Client or Horizon.

## Build
`gradle build` (Gradle 9.8+, JDK 21+). The jar is in `build/libs/`. GitHub Actions builds every push and keeps the jar as an artifact.

## Layout
- `src/main/java/dev/visudo/core` : engine with no Minecraft code (modules, settings, config, failure handling), unit tested.
- `src/main/java/dev/visudo/menu` : the menu with no Minecraft code (layout, input, a software `Canvas` it is drawn into), unit tested.
- `src/client/java/dev/visudo/client` : game side (events, commands, modules, the menu screen).
- Commands in game: `/visudo list`, `/visudo toggle <module>`, `/visudo set <module> <setting> <value>`, `/visudo info <module>`, `/visudo menu`.
- Menu: Right Shift, or `/visudo menu`. It adapts to every window size (strip mode on narrow windows).
- Key binds: open a module's settings in the menu, click "Tugma", press a key. Esc, Backspace or Delete clears it. Saved in `config/visudo.json`.
- Logo, mod icon and fonts: `visudo-assets*.zip` in the repo root are unpacked into the jar's resources by the build. The menu text is drawn with Fira Sans (SIL Open Font License, see `assets/visudo/fonts/OFL-FiraSans.txt`).

## How the menu is drawn
The whole menu is composed into one pixel buffer (anti-aliased shapes, icons and text rendered at the exact device size) and shown as a single texture, 1:1 on screen. That keeps it sharp at every window size and GUI scale, and independent of how the game orders its own draw calls.
