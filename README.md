# Clocktower

<img src="src/main/resources/assets/clocktower/icon.png" width="96" alt="The Clocktower logo: a clock tower at night under a red moon">

A social deduction game mode for Minecraft (Fabric), run by a human Storyteller: hidden characters, night actions,
nominations and votes.

- Minecraft **26.3**, Fabric Loader **0.20.1+**, Fabric API **0.165.2+26.3**, Java **25**
- **Install it on the server and on every player's client** (with Fabric API) to get the grimoire screens: press
  **G** in game. Players without the client mod can still join and play through chat, but they don't get the screens.
  See [docs/GRIMOIRE.md](docs/GRIMOIRE.md).
- Optional: **Simple Voice Chat** on the server gives every home its own voice group and lets the Storyteller listen in
  and follow players between groups. See [docs/VOICECHAT.md](docs/VOICECHAT.md).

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

The official characters and the Trouble Brewing, Sects & Violets and Bad Moon Rising scripts come with the mod (a copy
of TPI's toolmaker data files): pick one with *Choose script…*. Newer files can be put in `config/clocktower/botc/`. See
[docs/SCRIPTS.md](docs/SCRIPTS.md#the-official-characters-and-base-scripts).

The grimoire shows a pixel-art icon for every character; reminder tokens show their character's icon. The icons are in
the mod's assets and can be replaced; see [docs/ICONS.md](docs/ICONS.md).

Optional: put a night order in `config/clocktower/night_order.json` and extra role packs in
`config/clocktower/packs/`. Then run `/clocktower reload` or restart. See [docs/SCRIPTS.md](docs/SCRIPTS.md).

## Use a script of your own

Any script in the standard script JSON format works: one exported from the official script tool, or a `.json` file
someone shares.

1. Put the file in `config/clocktower/scripts/` in the server's folder (in single-player, in the game's own `config`
   folder). The folder is made the first time the server starts with the mod.
2. The file's name becomes the script's key, keeping only letters and digits: `Night-Market.json` is `nightmarket`.
   A file can't take the key of a base edition (`tb`, `snv`, `bmr`).
3. Run `/clocktower reload`, or click *Reload config files* in the grimoire's cog menu, or restart the server. The
   reply says how many scripts the server has now and lists anything wrong with a file. A broken file is refused as a
   whole; the others still load.
4. In the Storyteller's grimoire, before the game starts, press **2** (*Edition*) or click *Choose script…*, and
   pick it.

What the mod takes from the file:

- **Official characters**, named by id. `"fortuneteller"`, `"Fortune_Teller"` and `"fortune-teller"` all mean the same.
- **Characters of the script's own**, with their ability text, reminders and night order, and cards, answers and other
  special features if the script gives them any. The Storyteller runs them by hand, unless the script gives them a
  `behaviour` (see [docs/ABILITIES.md](docs/ABILITIES.md)). They show their type's icon unless the server has one for
  them (see [docs/ICONS.md](docs/ICONS.md)).
- **Its Fabled and Loric**, which join the game when the script is chosen.
- **Its night order**, if it has one.
- **Its own rules** (the `bootlegger` list). The Storyteller is shown them when the script is chosen and again when
  the game starts; telling the players is up to them.

Pictures and links in the file (`image`, `logo`, `background`, `almanac`) are ignored. The format, and what makes a
file fail, are in [docs/SCRIPTS.md](docs/SCRIPTS.md).

## Play

Everything is done from the grimoire: press **G**. See **[docs/GRIMOIRE.md](docs/GRIMOIRE.md)** and
**[docs/CIRCLE.md](docs/CIRCLE.md)**. The short version, for the Storyteller:

1. Press **G** and *Start a new game*. Then choose the edition (**2**), the seats (**1**), the characters (**5**), the
   Demon's bluffs (BLUFFS tab: never chosen for you), and *Send characters*. (It says so first if anything is
   unusual: the wrong numbers, or no circle built yet.)
2. Once per world, press **3** for the **Town** screen: stand in the middle and press *Build circle here*, and set
   each seat's home and door, and the public places. They are kept with the world and belong to the seat numbers.
3. At night, the night order comes in your chat: each line has **[TP]** to go to that player and **[Message]** to show
   them something. Then *Dawn*.
4. By day, players talk, then *Start nominations*. Pick up the nominator (click them), click the nominee, and press
   *Countdown* (or *Start*) for the vote. *Dusk* executes the player marked for execution.
5. *Reveal Grimoire* (the cog's menu) ends the game and asks who won. Every token then lies face down: click a token
   to show everyone who that player was, and *Game result* to show who won.

Players press **G** to see their character, vote and keep notes.

## Compatibility

- **Commands:** the mod registers only `/clocktower`, so it can't collide with other mods' commands. See
  [docs/COMMANDS.md](docs/COMMANDS.md).
- **Permissions:** `clocktower:play` (everyone by default) and `clocktower:storyteller` (op level 2 by default). These
  work with any permission mod that supports the Fabric Permission API, and fall back to vanilla op levels.
- **Chat:** the mod doesn't touch normal chat. It only sends system messages to specific players, so chat mods and the
  **Essential** client mod are unaffected. Essential is a client-side mod; players can use it freely.
- **Entity Model Features / Entity Texture Features:** needed for the shows to look right. Every figure of a show is a
  body model (drawn with the player model, in a skin of the mod's own). With the *Clocktower Animations* resource pack
  those two mods make every figure act its part (the axe falls, the condemned kneels and loses their head), and give
  the angel its wings and halo. Without them the shows still run, with stiff figures. See
  [docs/ANIMATIONS.md](docs/ANIMATIONS.md).
- **Game modes:** everyone in the circle is in spectator mode while a show plays (an execution, an explosion, a death in
  the night, a revival, the end of the game), with a stand-in in their chair, and gets the game mode they had back when
  it ends. They see the show through its own camera, and with the mod through its own field of view (Minecraft's
  *Normal*, 70), whatever theirs is; it goes back to theirs when the show is over.
- **Time of day:** whoever is in a game sees a night sky while it is night in the game, and daylight while it is day.
  The world's own time isn't changed, so mobs, beds and other mods go by it as before.
- **Saving:** a game in progress isn't saved across server restarts yet.

## Not official

Clocktower is a community-made project. It isn't made, endorsed or supported by The Pandemonium Institute, the makers
of *Blood on the Clocktower*. The mod's art is original. The official characters' data
that comes with it is TPI's, published for community tools, and used subject to TPI's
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
| `gradlew runWorldCheckPack` | Development: the world check with the animation pack on (needs the EMF and ETF jars in `run/worldcheck-pack/mods`) |
| `gradlew runWorldCheckVoice` | Development: the world check with Simple Voice Chat running (needs its jar in `run/worldcheck-voice/mods`) |
| `gradlew runWorldCheckPlayers` | Development: the world check with six fake players from the Carpet mod, who sit, are executed and revived like real ones (needs Carpet's jar in `run/worldcheck-players/mods`) |
| `gradlew runWorldCheck` | Development: plays a short game in a real single-player world and checks the circle there; screenshots in `run/worldcheck/screenshots`, problems in `run/worldcheck/worldcheck-findings.txt` |

| Folder | What goes there |
|---|---|
| `src/main/java/dev/clocktower/core` | The game engine: plain Java, no Minecraft imports, fully unit tested |
| `src/main/java/dev/clocktower/core/script` | Script and role pack importer |
| `src/main/java/dev/clocktower/core/ability` | Ability behaviours and the runner that applies them |
| `src/main/java/dev/clocktower/server` | The server's game controller, permissions and message routing (plain Java, tested) |
| `src/main/java/dev/clocktower/grimoire` | What a click on a seat, the menus on a player and the Storyteller's keys do, and the night helper's buttons, worked out from the game's state (plain Java, tested) |
| `src/main/java/dev/clocktower/mc` | Minecraft glue: networking, the few `/clocktower` commands, chat formatting, server events |
| `src/main/resources/clocktower` | The official characters' data, and which behaviour runs each |
| `src/client/java` | Client-only code: the grimoire screens (`ui/` holds their widgets), info-card overlay, the HUD at the top of the screen, the G, Y and J keys, the follow glow and see-through souls (`mixin/`); never loaded on a dedicated server |
| `resourcepack/clocktower-animations` | The animation pack (for Entity Model Features and Entity Texture Features): the shows' figures and their acting |
| `src/test/java` | Unit tests |

## Documentation

- [docs/GRIMOIRE.md](docs/GRIMOIRE.md): the Storyteller's and players' grimoire screens
- [docs/CIRCLE.md](docs/CIRCLE.md): the circle of cushions, the voting clock, executions and `settings.json`
- [docs/VOICECHAT.md](docs/VOICECHAT.md): voice groups with Simple Voice Chat (optional)
- [docs/ICONS.md](docs/ICONS.md): character icons (also used by reminder tokens), and how to change them
- [docs/ANIMATIONS.md](docs/ANIMATIONS.md): executions, deaths in the night, revivals, and the optional resource pack
- [docs/COMMANDS.md](docs/COMMANDS.md): the few chat commands that remain, and permissions
- [docs/SCRIPTS.md](docs/SCRIPTS.md): script, role pack and night order files
- [docs/ABILITIES.md](docs/ABILITIES.md): how abilities work, behaviour kinds, the official characters the mod runs, and the night helper
- [docs/RULES-NOTES.md](docs/RULES-NOTES.md): every rule interpretation the engine makes
- [docs/GLOSSARY.md](docs/GLOSSARY.md): what the words mean that the screens, these pages and the code use
- [CREDITS.md](CREDITS.md): asset licenses
- [LICENSE](LICENSE): the MIT licence for the mod's code and original art. It doesn't cover the official game data
  and the art redrawn from the official emblems, which are The Pandemonium Institute's; see [CREDITS.md](CREDITS.md)
