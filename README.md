# Clocktower

A social deduction game mode for Minecraft (Fabric), run by a human Storyteller: hidden characters, night actions,
nominations and votes.

- Minecraft **26.3**, Fabric Loader **0.20.1+**, Fabric API **0.165.2+26.3**, Java **25**
- **Install it on the server and on every player's client** (with Fabric API) to get the grimoire screens: press
  **G** in game. Players without the client mod can still join and play through chat, but they don't get the screens.
  See [docs/GRIMOIRE.md](docs/GRIMOIRE.md).

## Run a server on this PC

1. Install Java 25 (`winget install EclipseAdoptium.Temurin.25.JDK`).
2. Download the **Fabric server launcher** for Minecraft 26.3 from <https://fabricmc.net/use/server/> into an empty
   folder, for example `C:\ClocktowerServer`.
3. Create a `mods` folder there and put two files in it:
   - **Fabric API** for 26.3 (from Modrinth or CurseForge)
   - `clocktower-<version>.jar` (from `build/libs`, see *Build* below)
4. Start the server once: `java -Xmx2G -jar fabric-server-launch.jar nogui`. It stops and creates `eula.txt`. Read the
   Minecraft EULA, and if you agree, set `eula=true` in that file.
5. Start it again. Make yourself an operator in the server console with `op <your name>` (operators can be
   Storytellers).
6. Players connect to your PC's address (`localhost` on this PC; friends need your local or public IP, and possibly
   port 25565 forwarded on your router).

To play the official characters and the Trouble Brewing, Sects & Violets and Bad Moon Rising scripts, copy TPI's
toolmaker data files into `config/clocktower/botc/`. They aren't part of the mod. See
[docs/SCRIPTS.md](docs/SCRIPTS.md#the-official-characters-and-base-scripts).

Optional: put a night order in `config/clocktower/night_order.json`, extra role packs in `config/clocktower/packs/`,
and scripts in `config/clocktower/scripts/`. Then run `/clocktower st reload` or restart. See
[docs/SCRIPTS.md](docs/SCRIPTS.md).

## Play

See **[docs/COMMANDS.md](docs/COMMANDS.md)** for how to set up and run a game. The short version:

- `/clocktower st new tb`, then `/clocktower st addall`, `/clocktower st deal` and `/clocktower st start`
- Click through the night sheet, use `/clocktower st next` for dawn, and players use `/clocktower nominate` and
  `/clocktower vote yes`

## Compatibility

- **Commands:** the mod registers only `/clocktower`, so it can't collide with other mods' commands.
- **Permissions:** `clocktower:play` (everyone by default) and `clocktower:storyteller` (op level 2 by default). These
  work with any permission mod that supports the Fabric Permission API, and fall back to vanilla op levels.
- **Chat:** the mod doesn't touch normal chat. It only sends system messages to specific players, so chat mods and the
  **Essential** client mod are unaffected. Essential is a client-side mod; players can use it freely.
- **Saving:** a game in progress isn't saved across server restarts yet.

## Not official

Clocktower is a community-made project. It isn't made, endorsed or supported by The Pandemonium Institute, the makers
of *Blood on the Clocktower*. The mod's art is original. Official game data is only used
when a server owner supplies it, subject to TPI's
[Community Created Content Policy](https://bloodontheclocktower.com/pages/community-created-content-policy), which
among other things requires community content to be free and non-commercial.

## Develop

| Command | What it does |
|---|---|
| `gradlew build` | Builds `build/libs/clocktower-<version>.jar` and runs all tests |
| `gradlew test` | Runs the unit tests only |
| `gradlew runClient` | Opens Minecraft with the mod (single-player worlds with cheats on let you be Storyteller) |
| `gradlew runServer` | Runs a dev server in `run/` (accept the EULA in `run/eula.txt` first) |
| `gradlew test runUiScreenshots` | Development: screenshots of the grimoire screens with sample states, in `run/uitest/screenshots` |

| Folder | What goes there |
|---|---|
| `src/main/java/dev/clocktower/core` | The game engine: plain Java, no Minecraft imports, fully unit tested |
| `src/main/java/dev/clocktower/core/script` | Script and role pack importer |
| `src/main/java/dev/clocktower/core/ability` | Ability behaviours and the runner that applies them |
| `src/main/java/dev/clocktower/server` | The server's game controller, permissions and message routing (plain Java, tested) |
| `src/main/java/dev/clocktower/mc` | Minecraft glue: the `/clocktower` commands, chat formatting, server events |
| `src/main/resources/clocktower` | The mod's own data files |
| `src/client/java` | Client-only code: the grimoire screens, info-card overlay, G key; never loaded on a dedicated server |
| `src/test/java` | Unit tests |

## Documentation

- [docs/GRIMOIRE.md](docs/GRIMOIRE.md): the Storyteller's and players' grimoire screens
- [docs/CIRCLE.md](docs/CIRCLE.md): the circle of cushions, the voting clock, executions and `settings.json`
- [docs/COMMANDS.md](docs/COMMANDS.md): the chat commands (being replaced by the screens)
- [docs/SCRIPTS.md](docs/SCRIPTS.md): script, role pack and night order files
- [docs/ABILITIES.md](docs/ABILITIES.md): how abilities work, behaviour kinds
- [docs/RULES-NOTES.md](docs/RULES-NOTES.md): every rule interpretation the engine makes
- [CREDITS.md](CREDITS.md): asset licenses
