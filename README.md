# Clocktower

A social deduction game mode for Minecraft (Fabric), run by a human Storyteller.

- Minecraft **26.3**, Fabric Loader **0.20.1+**, Fabric API **0.165.2+26.3**
- Java **25** is required to build and to run the server.

## Build

From this folder:

```
gradlew build
```

The mod jar ends up in `build/libs/clocktower-<version>.jar` (ignore the `-sources` jar).

## Run the unit tests

```
gradlew test
```

## Try it in a development game

- `gradlew runClient` opens Minecraft with the mod loaded.
- `gradlew runServer` starts a local dedicated server in the `run/` folder. On the first run you must accept the
  Minecraft EULA by editing `run/eula.txt` (set `eula=true`).

In game, type `/clocktower` to check the mod is installed.

## Project layout

| Folder | What goes there |
|---|---|
| `src/main/java/dev/clocktower/core` | The game engine: plain Java, no Minecraft imports, fully unit tested |
| `src/main/java/dev/clocktower/core/script` | Script and role pack importer |
| `src/main/java/dev/clocktower/core/ability` | Ability behaviours and the runner that applies them |
| `src/main/resources/clocktower/packs` | Role packs shipped with the mod |
| `src/main/java/dev/clocktower` | Code that hooks the engine into Minecraft (commands, items, networking) |
| `src/client/java` | Client-only code (screens, rendering); never loaded on a dedicated server |
| `src/test/java` | Unit tests |

## Rules and scripts

- [docs/RULES-NOTES.md](docs/RULES-NOTES.md) lists every rule interpretation the engine makes and where it is implemented.
- [docs/SCRIPTS.md](docs/SCRIPTS.md) explains the script, role pack and night order file formats, and what makes an
  import fail.
- [docs/ABILITIES.md](docs/ABILITIES.md) explains how abilities run, and the behaviour kinds a role pack can use.

## Credits

See [CREDITS.md](CREDITS.md).
