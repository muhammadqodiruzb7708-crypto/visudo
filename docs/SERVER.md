# visudo on a server (Aternos and other hosts)

The same jar works in two places: in your game (client) and in the server's `mods` folder. On the server it runs the
army (the units that join as players, their survival, the map they explore). In your game it gives you the web console
and the other modules.

## Install

1. Server software: **Fabric**, version **1.21.11** (on Aternos: Software tab, Fabric, then the version).
2. Upload two jars to the server's **Mods** tab: `fabric-api` (for 1.21.11) and the visudo jar.
3. Start the server and make yourself operator (`/op <your name>` in the server console, or the Aternos Players tab).
4. Put the same visudo jar and Fabric API in your own game's `mods` folder and join the server.

## Use

In chat on the server (operators only):

- `/army start` turns the army on. You are its owner; the units follow and obey you.
- `/army spawn worker 2`, `/army spawn soldier 3`, `/army spawn archer 2` create units.
- `/army survive worker 2 [wood|stone|iron|explore]` creates workers that play survival by themselves.
- `/army status`, `/army disband`, `/army stop`.

Or from your game with the visudo client: switch on the `army` module. It starts the army on the server and opens the web
console on your computer (the link is copied; open it in a browser). The page and the commands talk to the server over
the game connection, so nothing has to be opened on the host. The 3D map is drawn from the game's own textures.

## Limits

- Use it on your own server. Units are ordinary players (`UFQ_...`) as far as the server is concerned.
- Without the mod on the server the `army` module says so and does not start.
- The wand (right-click with a stick) works in singleplayer and on a LAN host; on a remote server use the web page or `/army`.
- Tested in the automatic game test (an integrated server with the same packets). Not tested on a real hosted server yet.
