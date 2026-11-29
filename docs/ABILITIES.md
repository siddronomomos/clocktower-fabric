# Abilities

Characters get working abilities from **behaviours**: built-in mechanics a role pack (or a script's custom character)
attaches with a `behaviour` field.

```json
{ "id": "beekeeper", "name": "Beekeeper", "team": "townsfolk", "ability": "...",
  "firstNight": 43, "firstNightReminder": "...",
  "behaviour": { "kind": "oneOfTwo", "type": "minion" } }
```

A character without a `behaviour` still works. The Storyteller runs it by hand using its ability text and reminders.

## How abilities run

- **The Storyteller decides everything.** They wake a player, open the prompt (what to ask, how many players to
  choose) and enter the player's choices. The mod works out the result:
  - **Information:** the Storyteller sees the true answer and tells the player that, or anything else.
  - **Effects** (poison, protection, kills, character changes): the mod makes **suggestions**, such as *Place
    "Poisoned" on P1 (until dusk)* or *Kill P3*. The Storyteller applies or dismisses each one. Nothing changes until
    they do.
- **Reactions** (to deaths, executions, nominations and setup) also only make suggestions. That includes token expiry:
  at dawn and dusk the mod suggests removing the tokens that have run out.
- **Unusual actions are warnings.** Waking a dead player, acting twice in a night, or an unusual target shows a warning
  with *[Do it anyway]*.
- **An ability doesn't work** if its player is poisoned or drunk. An action also doesn't work if the player only
  *believes* they have the character. In that case effects don't happen, and for information the Storyteller still sees
  the true answer, flagged as "not working", and may show something else.
- Normally each player acts **once per night** and dead players don't act; the Storyteller can override both.
- Information uses each player's true character and alignment. A character that "might register as" something else
  (like the Recluse) is the Storyteller's call.

## Behaviour kinds

Night abilities take an optional `nights` setting: `"first"`, `"other"` or `"each"`. The default is shown below.

| Kind | Settings | What it does |
|---|---|---|
| `neighbourEvil` | nights = each | Learn how many of your living neighbours are evil. |
| `evilPairs` | nights = first | Learn how many pairs of evil players sit next to each other. |
| `oneOfTwo` | **type** (townsfolk / outsider / minion / demon), nights = first | Learn two players, one of whom has a character of that type, and which character (or that there are none). |
| `sameTeam` | once = false, nights = each | Choose 2 players: learn whether they're on the same team. With `once`, once per game (and not themselves). |
| `executedType` | nights = other | Learn the character type of the player executed today (only if someone was). |
| `learnCharacter` | nights = each | Once per game, you may choose a player: learn their character. |
| `protect` | token = Protected, nights = other | Choose another player: the Demon can't kill them tonight. Ends at dawn. `token` names the reminder token (the Monk's is "Safe"). |
| `poison` | nights = each | Choose a player: poisoned tonight and tomorrow (until dusk). Ends early if you die. |
| `demonKill` | poisonNeighbours = false, outsiders = 0, nights = other | Choose a player: they die (not if protected). Optionally poisons their living neighbours until dusk. `outsiders` changes the setup like `setup` (Fang Gu +1, Vigormortis -1). |
| `demonCheck` | nights = each | Choose 2 players: learn whether either is the Demon. A "Red Herring" token counts as the Demon. |
| `executedCharacter` | nights = other | Learn the character of the player executed today, if they died (only then do they wake). |
| `deathCharacter` | | If you die tonight, you wake: choose a player and learn their character. |
| `demonMinionDistance` | nights = first | Learn how many steps the Demon is from its nearest Minion. |
| `goodOrEvilCharacter` | nights = each | Choose a player (not you): learn their character and one of the other alignment from the script. |
| `isDemon` | nights = each | Choose a living player: learn whether they're the Demon (if so, you swap them in the grimoire). |
| `deadEvil` | nights = other | Learn how many dead players are evil. |
| `demonAmongTwo` | | If you die tonight (by the Demon), you wake: learn two players, one of whom is the Demon. |
| `demonVoted` | nights = other | Learn whether a Demon voted today. |
| `minionNominated` | nights = other | Learn whether a Minion nominated today. |
| `goodPlayerCharacter` | nights = first | Learn a good player and their character. |
| `wokeTonight` | nights = each | Choose 2 living players (not you): learn how many woke tonight for their ability (counting what was worked out in the grimoire). |
| `charactersOfType` | **type**, nights = first | Learn which characters of that type are in play. |
| `killOnce` | nights = other | Once per game, you may choose a player: they die, even if protected. |
| `dayShot` | | Once per game, by day, publicly choose a player: if they're the Demon, they die. |
| `nominationTrap` | | The first time you're nominated, if the nominator is evil, they die. |
| `believesTownsfolk` | | You're drunk and believe you're a Townsfolk. Never dealt: a Townsfolk is dealt in its place, with this character's reminder token beside them (see RULES-NOTES #83). |
| `executionLoses` | | If you're executed and die, your team loses (proposed to the Storyteller). |
| `noGhostVote` | | You don't get a ghost vote when you die. |
| `inheritDemon` | minAlive = 5 | If the Demon dies with at least that many players alive (counting the Demon), you become the Demon. |
| `setup` | **outsiders** | The expected setup has that many more Outsiders and fewer Townsfolk (negative for fewer Outsiders). |

**Bold** settings are required. Kind and setting names ignore case and underscores, and `behavior` is also accepted.
An unknown kind, an unknown or missing setting, or a bad value makes the role pack or script fail to load, with a
message saying which.

## The official characters and the night helper

The mod gives the official characters of Trouble Brewing, Sects &
Violets and Bad Moon Rising the behaviour that runs their ability, from its own file
`clocktower/official-behaviours.json` (inside the mod; the mod's own data, not the official text). A `behaviour` written
in `roles.json` wins. Characters that aren't mapped (the Mathematician, the Butler, the Pit-Hag, the Po...) are run by
the Storyteller by hand, as before: their prompt shows the official reminder.

| Edition | Characters the mod works out |
|---|---|
| Trouble Brewing | Washerwoman, Librarian, Investigator, Chef, Empath, Fortune Teller, Undertaker, Monk, Ravenkeeper, Slayer, Drunk, Saint, Poisoner, Scarlet Woman, Baron, Imp |
| Sects & Violets | Clockmaker, Dreamer, Snake Charmer, Oracle, Seamstress, Sage, Flowergirl, Town Crier, Fang Gu, Vigormortis, Vortox, No Dashii |
| Bad Moon Rising | Grandmother, Chambermaid, Godfather (its first-night information), Assassin |

**The night helper** works with them. It never decides; the Storyteller still chooses what each player learns:

- **Who wakes.** The night order in the Storyteller's chat (and the night row at the top of the screen) greys out
  the players who won't wake tonight, with the reason: *dead*, *not tonight* (an Undertaker when nobody was executed, a
  Ravenkeeper who didn't die tonight, a first-night character), *used up*. Their buttons still work.
- **A step at a time.** In the grimoire it is on one step of the night, with the next thing to do as its first button,
  and moves on when that step is done (see [GRIMOIRE.md](GRIMOIRE.md)). An ability that asks its player for no choice
  is worked out before you get to it; one that asks for a choice is worked out from the players they answer with on
  their night card, or the ones you click.
- **The true answer** is what it shows, as it goes on a night card: a number, *Yes* or *No*, players, characters. In
  gold over it, in a few words, **what may change it**:
  - the player is poisoned or drunk (a Poisoned or Drunk token on them, whoever placed it);
  - they only believe they have their character (the Drunk, a Lunatic, a Marionette);
  - the Vortox is alive (a Townsfolk's information must be false);
  - the Spy is alive (may register as good, and as a Townsfolk or an Outsider);
  - the Recluse is alive (may register as evil, and as a Minion or a Demon).

  Before a choice is made only the first two show (what stops the ability working): who reads as what matters once
  there is an answer. Information is only ever sent with *Send* or from *Other…*. The helper never says what a
  character does: prompts and reminders name players and answers.
- **TP.** Each line of the night order in the chat has a **[TP]** button, and every player's menu *Teleport to them*:
  the Storyteller goes to where the player is, or to their home if they're offline, or to their seat.
