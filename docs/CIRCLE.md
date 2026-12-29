# The circle and the voting clock

The game is played on a circle of chairs in the world. It's built from vanilla entities (Minecraft's own cushions, on
chairs, labels and a clock drawn with display entities), so players don't need anything extra installed to see it.

## Placing the circle

As the Storyteller, stand where the middle of the circle should be, open your grimoire (**G**), press **3** for the
**Town** screen and press **Build circle here**. The position is kept **with the world** (see below), so the circle
stays there for the next games, whoever runs them. Press it again to move the circle.

- One seat per player, clockwise seen from above, starting north of the centre (the same order as the grimoire).
  Each is a high-backed wooden **armchair** facing the centre, its back on the outside of the circle: four legs, a seat
  at a chair's height, closed sides with an arm along each, and a tall back with a padded panel, a stepped crest and a
  brass knob on each post. The chair is drawn (display entities, which nobody can bump into or break); on its seat lies
  the cushion the player sits on, Minecraft's own, which nobody can break or carry off. The padded back is the colour
  of the cushion: grey when its player is dead, glowing red with it when they are marked.
  - Minecraft would drop a cushion with no block under it: the mod holds the circle's up on their chairs, so nothing is
    built in your world. It also draws a cushion turned exactly the way it faces, where Minecraft squares it to north,
    south, east or west, so each lies straight in its chair. (Players without the mod see the circle's cushions squared,
    a little askew in the chairs that face between the four directions; cushions placed by hand look as they always did.)
- Players are sat on their cushion when the game starts, when nominations open and at dusk. **Recall to the town
  square** (key **R**) does it at any time. Whoever is sitting in theirs already is left as they are. During nominations
  they're kept seated: anyone who stands up is sat down again within a second. Someone who joins a game under way (a
  Traveller, a substitute, someone taking an empty seat) is taken to their seat at once, or when the show is over if the
  seat's player was watching one; when that adds a seat, or the settings change the circle's size, the circle is laid
  again and whoever was sitting sits down again in their new cushion.
- In the middle lies a clock on the floor: a netherite hub, a long golden hand and a grey one nearly as long, drawn by
  the mod (pictures in its assets). The whole clock is in proportion to the circle: a bigger circle has broader hands
  and a bigger hub. **While nobody is nominated it ticks like any clock**, a step a second. When someone is nominated,
  both hands go round clockwise to their places: the grey one to the nominator, the golden one to the nominee. After the
  vote they tick on from there. Players need the client mod or the animation pack to see the drawn clock; with `"clock":
  {"drawn": false}` it's made of gold, iron and netherite blocks instead, which everyone sees. A text above shows the
  day, the timer, the nominee or the vote count. While a show plays (an execution at the centre, an explosion, a death
  in the night, a revival, the end of the game), the clock and its text are out of sight (the hand that goes round after
  an explosion is the show's own); they come back when it is over.
- **Everyone watches a show as a spectator** (an execution, an explosion, a death in the night, a revival, the end of
  the game): they see it through the show's own camera, close by and in front of it, and can fly off and look from
  anywhere else. A **stand-in** with their skin sits in their chair meanwhile, so the circle never looks empty. As the
  show ends they are back in their seat, and a moment later in their own game mode. Nobody at home is fetched to watch
  but the player the show is about, who watches it alone, then goes home again (or sits down, if their seat has no home
  spot); for the end of the game, everyone is. See [ANIMATIONS.md](ANIMATIONS.md).
- When the game is closed, the circle is removed, and everyone stands where their chair was, even if a show was still
  playing.

## Any map: seats and homes where you want them

The circle is only the starting layout. Each seat can be anywhere: a bench, a balcony, a table in a hall.

All of it is set in the **Town** screen (key **3** in the grimoire, the cog, or *Town: seats, homes, doors…* in a
player's menu): a row for each seat number, with a button for each spot. Stand at the spot and press its button; the
**×** beside a spot clears it.

- **Its place**: the seat moves to where you stand. The cushion, chair, label and vote number go there. Players are
  seated there, and the clock's hands point at it from the town square. While everyone is at home, neither this nor
  *Build circle here* seats anyone, and a player still sitting in the circle (their seat has no home spot) gets up as
  the circle is laid again.
- **Seats on circle** (cog) puts every seat back on the circle.
- **Home spot**: where that seat's player is sent at night (and where you land when you teleport to them at home).
  It keeps the way you look when you set it, and the player arrives looking that way: so look into the room, or at
  the door, not at a wall.
- **Door**: their home's door, apart from that spot. Stand in the doorway and look into the house. With Simple Voice
  Chat, whoever walks through it at night is in that home's private voice group (see [VOICECHAT.md](VOICECHAT.md),
  which also covers the public places: a graveyard, a church..., in the same screen).
- **Everyone home** (in the cog's menu once a seat has a home) sends every player with a home to it; the others stay
  put, and you're told who. Nobody is pulled back to their seat until **Recall to the town square** (key **R**), *Seats
  on circle*, nominations or a vote, which seat everyone again, or the end of the game, which brings everyone to watch
  it. Nothing moves home on its own. With Simple Voice Chat, at night each player is also alone in their home's voice
  group, until they walk out of its door or the town square (see [VOICECHAT.md](VOICECHAT.md)).
- Minecraft's own **locator bar** (the dots where the experience bar is) shows every player which way the others are,
  through walls: at night it gives away who visits whom, and who you go to. While it is on, the first *Everyone home*
  of a game tells you so; clicking that line puts `/gamerule minecraft:locator_bar false` in your chat box. It is a rule
  of the world, so it stays off.
- **Build circle here** moves the town square, which is the centre of the circle and the clock.

Seats, homes and doors are numbered by seat (seat 1 is the first player in the circle), so a town can be laid out
before anyone sits down (*More seats* shows more numbers). They must be in the same dimension as the town square.

**They belong to the world.** The circle, the seats, the homes, their doors and the places are saved in the world's
own save folder, in `clocktower-town.json`: they are the same for every Storyteller who runs a game in that world, and
another world starts with nothing placed. Set them once. (A town an older version kept in `settings.json` moves into
the first world that is opened, once.)

## What everyone can see

| In the world | In the grimoire | Meaning |
|---|---|---|
| Grey cushion, "☠ Dead" above the seat | Greyed token under a black shroud | Dead, with one vote left for the rest of the game |
| The same, and beside "☠ Dead" a purple vote token | The same, and the purple vote token on the shroud | Dead, and that one vote is spent. The token comes by itself when they use the vote |
| Glowing red cushion, "⚖ Marked for execution" | Red double outline, ⚖ badge, line in the middle | The player who will be executed at the end of the day if nothing changes |
| "✋ Hand raised" | Yellow ✋ badge | Hand up in the current vote (not counted yet) |
| A big green number over their head | A green number badge | Their vote was counted: 1 for the first vote, 2 for the second ... A vote that counts for more or less (a Bureaucrat's, a Thief's) takes the number on by as many. It stays until the next nomination or the end of the day |
| | "N" badge | The nominee |
| A small gold hand before the seat, "☞ Kat" over it | "☞ Kat" along the bottom of the token | They point at Kat (while players point) |
| A gold number over their head | A gold number badge | How many point at them |

**The sky.** When the game goes to the night, the sun goes down over everyone in the game (the Storyteller, the players
and whoever is watching), and it comes up again with the day, in four seconds. An execution at dusk is watched in
daylight first, and so is the end of the game, even one that comes in the night. Only the people of the game see this
sky, with or without the client mod: the world's own time doesn't change (so beds, mobs and crops go by it as ever), and
they see it again when the game is closed.

## The day

1. **Discussion.** The day starts with no timer: players walk around and talk privately or publicly for as long as
   the Storyteller lets them. When the Storyteller wants one, **Set timer…** (in the cog's menu, or key **Z**) starts a timer; it
   offers the settings' discussion time (5 minutes by default). The time left then shows in the middle of the circle,
   in the world and in every grimoire, and a note sounds 10 seconds before the end.
2. **Nominations.** When the time is up (a bell rings), or when the Storyteller presses **Start nominations**, everyone is
   seated and kept seated, and the nomination timer starts (5 minutes by default). Recording a nomination during the
   discussion also opens nominations. When the nomination time is up, a bell rings. A later nomination is still possible,
   but asks the Storyteller to confirm.
3. **Dusk.** The Storyteller presses **Dusk** (**Dusk: execute <name>** once a player is marked for execution). That
   player, if there is one, is executed with the animation, and the night begins (or, after a Boomdandy's execution,
   with the next *Dusk*: see below).

**Set timer…** changes the time left of the current part: minutes like `5` or `2:30`, or `0` for no time limit.

When something is still to come of the day's execution (a Boomdandy's explosion; see [GRIMOIRE.md](GRIMOIRE.md)), the
day goes on after it. Nothing is timed then, unless the Storyteller sets a timer: *Time left 2:59*, and nothing happens
on its own when it runs out. While players point it stands still.

## Voting

1. The Storyteller records the nomination (click the nominator, then the nominee). A bell rings. The clock's two
   slender hands swing round: the grey one (with a ring near its tip) to the nominator, the gold one to the nominee.
2. Players raise or lower their hand: with the two hands in the middle of their grimoire, or their hand item.
3. The Storyteller starts the clock from the box in the middle of their grimoire: **Countdown** (a 3-second countdown
   ticks first) or **Start** (at once). The gold hand then goes clockwise from the player after the nominee. It moves to each player, stops there for a moment, and moves on. When it stops at a player,
   their vote locks in: a chime and a number over their head if their hand was up, a drum if not. The nominee votes last.
4. When the hand has stopped at the nominee, a bell rings and the vote is counted.

The Storyteller can also *Count now* (no clock) or *Cancel vote*, from the same box. The count marks a player for
execution by the rules; *Mark for execution* / *Clear the mark* in a player's right-click menu is for when the
Storyteller decides otherwise.

How long the hand takes to reach each player and how long it stops there are settings (`vote.moveSeconds`,
`vote.pauseSeconds`, 0.6 s and 0.4 s by default). The Storyteller changes them with **Settings…** in the cog's menu (or key **Q**)
(top right of the grimoire), or by editing `settings.json` and reloading. A clock that is counting takes the new
speed from the hand's next move.

**A secret vote** (with an Organ Grinder; see [GRIMOIRE.md](GRIMOIRE.md)) shows nothing in the square: no hand, no
number, no sound for a hand or for the clock reaching anyone, and nobody's hand goes up. Over the clock it says *Secret
vote*. Whom it marked for execution is on no seat until dusk.

**While players point** (see [GRIMOIRE.md](GRIMOIRE.md)) the big clock's hands are out of sight, and before each chair
there is a **small gold hand**, turned to whoever that player points at, with *☞* and their name over it (with the mod,
not over your own); there is none while they point at nobody. In a wide circle the hands and the names are larger. Over
whoever is pointed at is a gold number, how many do. To point from your seat, look at someone and use your hand item;
look at them and use it again to point at nobody. The one nearest to where you look is meant, and nobody when you look
past everyone, at the floor or at the sky. The line over your hotbar says whom you point at.

## Executions

At dusk the player marked for execution is executed; the Storyteller can also press *Execute* on any player during
the day. The player is brought to the middle of the circle, the bell tolls three times, and they die (soul fire) or
survive (a totem flash) in one of fourteen styles: axe, guillotine, pyre, anvil, judgement, hanging, drowning,
crucifixion, gas chamber, firing squad, electrocution, impalement, boiling or burial. Then they go back to their
cushion, now grey if they died. The style (or *Random*) is a setting, changed
with **Settings…** in the cog's menu (or key **Q**). See [ANIMATIONS.md](ANIMATIONS.md), which also covers the animation pack that the shows'
figures need to act their parts.

## settings.json and clocktower-town.json

What is placed in the world is in the world's save folder, `clocktower-town.json` (for a single-player world,
`saves/<world>/clocktower-town.json`; on a server, next to `level.dat`):

```json
{
  "circle": {
    "placed": true,
    "dimension": "minecraft:overworld",
    "x": 100.5, "y": 64.0, "z": -20.5,
    "seats": [null, {"x": 110.5, "y": 66.0, "z": -12.5}],
    "homes": [{"x": 140.5, "y": 70.0, "z": 12.5}],
    "doors": [{"x": 140.5, "y": 70.0, "z": 9.5, "inside": "south", "width": 1}]
  },
  "places": [{"name": "Graveyard", "door": {"x": -12.5, "y": 64, "z": 30.5, "inside": "east", "width": 2}}]
}
```

Everything else is the server's, in `config/clocktower/settings.json`:

```json
{
  "circle": {
    "radius": 0.0,
    "cushion": "red",
    "deadCushion": "gray"
  },
  "vote": { "moveSeconds": 0.6, "pauseSeconds": 0.4, "countdownSeconds": 3 },
  "day": { "discussionMinutes": 5, "nominationMinutes": 5 },
  "execution": { "animation": true, "style": "random" },
  "nightDeaths": { "automatic": true, "style": "random" },
  "clock": { "drawn": true }
}
```

| Setting | What it does |
|---|---|
| `x`, `y`, `z`, `dimension` (world) | The middle of the circle; `y` is the floor the chairs stand on. Set by *Build circle here*. |
| `seats` (world) | Seats placed by hand, by seat number: `{"x": .., "y": .., "z": ..}` or `null` (on the circle). Set by *Its place* in the Town screen. |
| `homes` (world) | Each seat's home spot, the same way. Set by *Home spot*. |
| `doors` (world) | Each seat's home door: `{"x": .., "y": .., "z": .., "inside": "north", "width": 1}`, or `null`. Set by *Door*. See [VOICECHAT.md](VOICECHAT.md). |
| `places` (world, beside `circle`) | The public places with a door: `[{"name": "Graveyard", "door": {..}}]`. Set by *Add place here…*. |
| `radius` | Blocks from the middle to the cushions. `0` fits the number of players (at least 3). Up to 64. |
| `cushion`, `deadCushion` | The colour of living and dead players' cushions: one of Minecraft's sixteen (`red`, `light_blue`, `gray` ...). An older file's block (`minecraft:red_wool`) is read as its colour. |
| `moveSeconds` | How long the long hand takes to reach the next player (0.1–10). |
| `pauseSeconds` | How long it stops at each player (0–10). Older files with `secondsPerPlayer` still work. |
| `countdownSeconds` | Countdown before the hand moves (0–10). |
| `discussionMinutes`, `nominationMinutes` | Default length of each part of the day (0–60; 0 = no time limit). The Storyteller can change it during the day. |
| `execution.animation` | `false` to skip the shows of executions, explosions and revivals (see [ANIMATIONS.md](ANIMATIONS.md)). |
| `execution.style` | `random`, `axe`, `guillotine`, `pyre`, `anvil`, `judgement`, `hanging`, `drowning`, `crucifixion`, `gas_chamber`, `firing_squad`, `electrocution`, `impalement`, `boiling` or `burial`: the default for new games. |
| `nightDeaths.automatic` | `true`: deaths in the night are shown at dawn (or at the town square). `false`: only with *Show night deaths*. |
| `nightDeaths.style` | `random`, `reaper`, `crows`, `ghost` or `clock`. See [ANIMATIONS.md](ANIMATIONS.md). |
| `clock.drawn` | `true`: the mod's drawn clock (slender hands, a small gear for a hub). `false`: thin bars of gold and iron and a netherite hub, for servers where players don't have the client mod. |

The Storyteller can change everything in `settings.json` with **Settings…** in the cog's menu (or key **Q**), top
right of the grimoire (hosts also have it in the lobby, while no game is being played). It checks the values, saves
the file and applies them at once. If a number is wrong, nothing is saved or changed: the screen stays open as you
left it, with every wrong box in red and the numbers it takes under its label. You can also edit either file and press
*Reload config files*, run `/clocktower reload`, or restart. Wrong values in the files fall back to the defaults (or,
in the world's file, are left out), and the server log says which.

## How this was checked

`gradlew runWorldCheck` opens Minecraft, creates a single-player world and plays a short seven-player game through the
real game code. It checks that Minecraft accepts every command the circle runs, that the cushions, labels and clock
hand exist, that the player is seated and is put back after standing up during nominations, and that everything is
removed when the game ends. It saves screenshots of each stage. A few things it does as a player does them, with real
key presses and mouse buttons: the grimoire item and the grimoire's key open and close the grimoire, a message
comes and its answer goes back, one of the game's items thrown away comes straight back, the player walks out of
their home's door and in again, and a character is chosen for the bag and taken out of it.

Six of its seven players are offline stand-ins. `gradlew runWorldCheckPlayers` (with the Carpet mod's jar in
`run/worldcheck-players/mods`) makes them Carpet's fake players instead: real players as far as the server can tell,
so seating, the shows and the game modes are checked on seven bodies. Neither replaces a game with real people.

Beyond those checks, whole games have been played through the screens with real clicks and key presses, from the
Storyteller's side and from a player's, on a flat world and on a built map with houses (double doors, doors up
steps, a public place), at 854x480 and 1280x720 and at interface sizes 2 and 3.

## Not yet

- Keeping players seated at night (they're seated at dusk, but can stand up).
