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
- In the middle, a golden clock hand lies on the floor, and a text shows the day, the nominee or the vote count.
- When the game ends, the circle is removed.

## What everyone can see

| In the world | In the grimoire | Meaning |
|---|---|---|
| Grey cushion, "☠ Dead" above the seat | Dark seat, ☠ before the name | Dead. "(ghost vote)" / a small "v" badge if they can still vote once |
| Glowing red cushion, "⚖ Marked for execution" | Red double outline, ⚖ badge, line in the middle | The player who will be executed at the end of the day if nothing changes |
| "✋ Hand raised" | Yellow ✋ badge | Hand up in the current vote (not counted yet) |
| "✋ Vote counted" | Green ✔ badge | The clock passed them with their hand up |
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
3. The Storyteller presses **Start the clock**. A 3-second countdown ticks, then the hand starts at the nominee and moves
   clockwise, one player per second. Each player's vote locks in when the hand reaches them: a chime if it counted, a
   drum if not. The nominee votes last.
4. When the hand is back at the nominee, a bell rings and the vote is counted.

The Storyteller can also *Count now* (no clock) or *Cancel vote*.

## Executions

At dusk the player marked for execution is executed; the Storyteller can also press *Execute* on any player during
the day. The player is brought to the middle of the circle. An iron cage drops over them,
a bell tolls three times, then soul fire rises if they die (or a totem flash if they survive). The cage lifts and they
go back to their cushion, now grey if they died.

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
  "vote": { "secondsPerPlayer": 1.0, "countdownSeconds": 3 },
  "day": { "discussionMinutes": 5, "nominationMinutes": 5 },
  "execution": { "animation": true }
}
```

| Setting | What it does |
|---|---|
| `x`, `y`, `z`, `dimension` | The middle of the circle; `y` is the floor the cushions stand on. Set by *Build circle here*. |
| `radius` | Blocks from the middle to the cushions. `0` fits the number of players (at least 3). Up to 64. |
| `cushion`, `deadCushion` | Any block id, for living and dead players' cushions. |
| `secondsPerPlayer` | How long the hand takes from one player to the next (0.25–10). |
| `countdownSeconds` | Countdown before the hand moves (0–10). |
| `discussionMinutes`, `nominationMinutes` | Default length of each part of the day (0–60; 0 = no time limit). The Storyteller can change it during the day. |
| `execution.animation` | `false` to skip the execution animation. |

Edit the file and press *Reload config files* in the grimoire, or run `/clocktower reload`, or restart. Wrong values fall back to the defaults, and the server log
says which.

## How this was checked

`gradlew runWorldCheck` opens Minecraft, creates a single-player world and plays a short seven-player game through the
real game code. It checks that Minecraft accepts every command the circle runs, that the cushions, labels and clock
hand exist, that the player is seated and is put back after standing up during nominations, and that everything is
removed when the game ends. It saves screenshots of each stage. Six of its seven players are offline stand-ins, so it
doesn't replace a game with real players: several people being moved and seated at once, and the sounds, have only
been checked that way.

## Not yet

- The optional Entity Model Features / Entity Texture Features resource pack for fancier execution animations.
- Keeping players seated at night (they're seated at dusk, but can stand up).
