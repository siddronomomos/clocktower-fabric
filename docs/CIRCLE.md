# The circle and the voting clock

The game is played on a circle of cushions in the world. It's built from vanilla display entities, so players don't
need anything extra installed to see it.

## Placing the circle

As the Storyteller, stand where the middle of the circle should be, open your grimoire (**G**) and press
**Build circle here**. The position is saved in `config/clocktower/settings.json`, so the circle stays there for the
next games. Press it again to move the circle.

- One cushion per player, clockwise seen from above, starting north of the centre (the same order as the grimoire).
- Players are sat on their cushion when the game starts, when nominations open and at dusk. **Seat everyone** does it
  at any time. During nominations they're kept seated: anyone who stands up is sat down again within a second.
- In the middle lies a clock on the floor: a netherite hub with a short golden hand and a long one, drawn by the mod
  (pictures in its assets). When someone is nominated, the short hand points at the nominator and the long hand at
  the nominee. Players need the client mod or the animation pack to see the drawn clock; with `"clock": {"drawn":
  false}` it's made of gold and netherite blocks instead, which everyone sees. A text above shows the day, the
  timer, the nominee or the vote count. While an execution plays at the centre, the clock and its text are out of
  sight; they come back when it's over.
- A player a show is about (their execution, their death in the night, their revival) is left out of *Seat everyone*
  and of being kept seated until it ends: they are watching it as a spectator. See [ANIMATIONS.md](ANIMATIONS.md).
- When the game ends, the circle is removed.

## Any map: seats and homes where you want them

The circle is only the starting layout. Each seat can be anywhere: a bench, a balcony, a table in a hall.

- **Set seat here** (select a player in the grimoire): their seat moves to where you stand. The cushion, label and vote
  number go there. Players are seated there, and the clock's hands point at it from the town square.
- **Seats on circle** puts every seat back on the circle.
- **Set home here**: where that seat's player goes at night.
- **Everyone home** sends every player with a home to it; the others stay put, and you're told who. Nobody is pulled back
  to their seat until **Town square**, which seats everyone again. Nothing moves home on its own. With Simple Voice
  Chat, each player is also alone in their home's voice group until the town square (see [VOICECHAT.md](VOICECHAT.md)).
- **Build circle here** moves the town square, which is the centre of the circle and the clock.

Seats and homes are numbered by seat (seat 1 is the first player in the circle) and saved in `settings.json`
(`circle.seats` and `circle.homes`), so they stay for the next games. They must be in the same dimension as the town
square.

## What everyone can see

| In the world | In the grimoire | Meaning |
|---|---|---|
| Grey cushion, "☠ Dead" above the seat | Dark seat, ☠ before the name | Dead. "(ghost vote)" / a small "v" badge if they can still vote once |
| Glowing red cushion, "⚖ Marked for execution" | Red double outline, ⚖ badge, line in the middle | The player who will be executed at the end of the day if nothing changes |
| "✋ Hand raised" | Yellow ✋ badge | Hand up in the current vote (not counted yet) |
| A big green number over their head | A green number badge | Their vote was counted: 1 for the first vote, 2 for the second ... It stays until the next nomination or the end of the day |
| | "N" badge | The nominee |

## The day

1. **Discussion.** The day starts with a timer (5 minutes by default). Players can walk around and talk privately or
   publicly. The time left shows in the middle of the circle, in the world and in every grimoire. A note sounds 10
   seconds before the end.
2. **Nominations.** When the time is up (a bell rings), or when the Storyteller presses **Start nominations**, everyone is
   seated and kept seated, and the nomination timer starts (5 minutes by default). Recording a nomination during the
   discussion also opens nominations. When the nomination time is up, a bell rings. A later nomination is still possible,
   but asks the Storyteller to confirm.
3. **Dusk.** The Storyteller presses **Dusk: execute <name>** (or **Dusk (no execution)**). The player marked for
   execution, if any, is executed with the animation, and the night begins.

**Set time…** changes the time left of the current part: minutes like `5` or `2:30`, or `0` for no time limit.

## Voting

1. The Storyteller records the nomination (*Nominates…*, then click the nominee). A bell rings.
2. Players raise or lower their hand in their grimoire.
3. The Storyteller presses **Start the clock**. A 3-second countdown ticks, then the long hand goes clockwise from the
   player after the nominee. It moves to each player, stops there for a moment, and moves on. When it stops at a player,
   their vote locks in: a chime and a number over their head if their hand was up, a drum if not. The nominee votes last.
4. When the hand has stopped at the nominee, a bell rings and the vote is counted.

The Storyteller can also *Count now* (no clock) or *Cancel vote*.

How long the hand takes to reach each player and how long it stops there are settings (`vote.moveSeconds`,
`vote.pauseSeconds`, 0.6 s and 0.4 s by default). The Storyteller changes them with the **settings gear** in the
bottom-left corner of the grimoire, or by editing `settings.json` and reloading. A clock that is counting takes the new
speed from the hand's next move.

## Executions

At dusk the player marked for execution is executed; the Storyteller can also press *Execute* on any player during
the day. The player is brought to the middle of the circle, the bell tolls three times, and they die (soul fire) or
survive (a totem flash) in one of eight styles: axe, guillotine, pyre, anvil, judgement, hanging, drowning or
crucifixion. Then they go back to their cushion, now grey if they died. The style (or *Random*) is a setting, changed
with the **settings gear**. See [ANIMATIONS.md](ANIMATIONS.md), which also covers the animation pack that the shows'
figures need to act their parts.

## settings.json

```json
{
  "circle": {
    "placed": true,
    "dimension": "minecraft:overworld",
    "x": 100.5, "y": 64.0, "z": -20.5,
    "radius": 0.0,
    "cushion": "minecraft:red_wool",
    "deadCushion": "minecraft:gray_wool"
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
| `x`, `y`, `z`, `dimension` | The middle of the circle; `y` is the floor the cushions stand on. Set by *Build circle here*. |
| `seats` | Seats placed by hand, by seat number: `{"x": .., "y": .., "z": ..}` or `null` (on the circle). Set by *Set seat here*. |
| `homes` | Each seat's home, the same way. Set by *Set home here*. |
| `radius` | Blocks from the middle to the cushions. `0` fits the number of players (at least 3). Up to 64. |
| `cushion`, `deadCushion` | Any block id, for living and dead players' cushions. |
| `moveSeconds` | How long the long hand takes to reach the next player (0.1–10). |
| `pauseSeconds` | How long it stops at each player (0–10). Older files with `secondsPerPlayer` still work. |
| `countdownSeconds` | Countdown before the hand moves (0–10). |
| `discussionMinutes`, `nominationMinutes` | Default length of each part of the day (0–60; 0 = no time limit). The Storyteller can change it during the day. |
| `execution.animation` | `false` to skip the shows of executions and revivals (see [ANIMATIONS.md](ANIMATIONS.md)). |
| `execution.style` | `random`, `axe`, `guillotine`, `pyre`, `anvil`, `judgement`, `hanging`, `drowning` or `crucifixion`: the default for new games. |
| `nightDeaths.automatic` | `true`: deaths in the night are shown at dawn (or at the town square). `false`: only with *Show night deaths*. |
| `nightDeaths.style` | `random`, `reaper`, `crows`, `ghost` or `candle`. See [ANIMATIONS.md](ANIMATIONS.md). |
| `clock.drawn` | `true`: the mod's drawn hands and hub. `false`: gold and netherite blocks, for servers where players don't have the client mod. |

The Storyteller can change everything except the circle's position with the **settings gear** in the bottom-left
corner of the grimoire (hosts also have it in the lobby). It checks the values, saves `settings.json` and applies them
at once. You can also edit the file and press *Reload config files*, run `/clocktower reload`, or restart. Wrong values fall back to the defaults, and the server log
says which.

## How this was checked

`gradlew runWorldCheck` opens Minecraft, creates a single-player world and plays a short seven-player game through the
real game code. It checks that Minecraft accepts every command the circle runs, that the cushions, labels and clock
hand exist, that the player is seated and is put back after standing up during nominations, and that everything is
removed when the game ends. It saves screenshots of each stage. Six of its seven players are offline stand-ins, so it
doesn't replace a game with real players: several people being moved and seated at once, and the sounds, have only
been checked that way.

## Not yet

- Keeping players seated at night (they're seated at dusk, but can stand up).
