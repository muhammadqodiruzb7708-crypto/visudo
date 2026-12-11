# visudo

Client mod for Minecraft 1.21.11 (Fabric). Single-player and own servers only. Author: MQAH.

Written from scratch: no code from Meteor Client or Horizon.

## Build
`gradle build` (Gradle 9.8+, JDK 21+). The jar is in `build/libs/`. GitHub Actions builds every push and keeps the jar as an artifact.

## Layout
- `src/main/java/dev/visudo/core` : engine with no Minecraft code (modules, settings, config, failure handling), unit tested.
- `src/client/java/dev/visudo/client` : game side (events, commands, modules).
- Commands in game: `/visudo list`, `/visudo toggle <module>`, `/visudo set <module> <setting> <value>`, `/visudo info <module>`, `/visudo menu`.
- Menu: Right Shift, or `/visudo menu`.
- Logo and mod icon: `visudo-assets.zip` in the repo root is unpacked into the jar's resources by the build. The logo is shown in the menu header, as the mod icon and in the `watermark` module (corner of the game screen).
