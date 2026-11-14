# Abilities

Characters get working abilities from **behaviours**: built-in mechanics a role pack (or a script's custom character)
attaches with a `behaviour` field.

```json
{ "id": "investigator", "name": "Investigator", "team": "townsfolk", "ability": "...",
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
  (like the Butler) is the Storyteller's call.

## Behaviour kinds

Night abilities take an optional `nights` setting: `"first"`, `"other"` or `"each"`. The default is shown below.

| Kind | Settings | What it does |
|---|---|---|
| `neighbourEvil` | nights = each | Learn how many of your living neighbours are evil. |
| `evilPairs` | nights = first | Learn how many pairs of evil players sit next to each other. |
| `oneOfTwo` | **type** (townsfolk / outsider / minion / demon), nights = first | Learn two players, one of whom has a character of that type, and which character (or that there are none). |
| `sameTeam` | nights = each | Choose 2 players: learn whether they're on the same team. |
| `executedType` | nights = other | Learn the character type of the player executed today (only if someone was). |
| `learnCharacter` | nights = each | Once per game, you may choose a player: learn their character. |
| `protect` | nights = other | Choose another player: the Demon can't kill them tonight. Ends at dawn. |
| `poison` | nights = each | Choose a player: poisoned tonight and tomorrow (until dusk). Ends early if you die. |
| `demonKill` | poisonNeighbours = false, nights = other | Choose a player: they die (not if protected). Optionally poisons their living neighbours until dusk. |
| `killOnce` | nights = other | Once per game, you may choose a player: they die, even if protected. |
| `dayShot` | | Once per game, by day, publicly choose a player: if they're the Demon, they die. |
| `nominationTrap` | | The first time you're nominated, if the nominator is evil, they die. |
| `believesTownsfolk` | | You're drunk and believe you're a Townsfolk. The Storyteller sets which one. |
| `executionLoses` | | If you're executed and die, your team loses (proposed to the Storyteller). |
| `noGhostVote` | | You don't get a ghost vote when you die. |
| `inheritDemon` | minAlive = 5 | If the Demon dies with at least that many players alive (counting the Demon), you become the Demon. |
| `setup` | **outsiders** | The expected setup has that many more Outsiders and fewer Townsfolk (negative for fewer Outsiders). |

**Bold** settings are required. Kind and setting names ignore case and underscores, and `behavior` is also accepted.
An unknown kind, an unknown or missing setting, or a bad value makes the role pack or script fail to load, with a
message saying which.

