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
- **Reactions** (to deaths, executions, nominations, dawn, dusk and the start of the game) also only make suggestions. That includes token
  expiry: at dawn and dusk the mod suggests removing the tokens that have run out. It includes wins an ability calls
  for (the Saint's execution, the Mayor's quiet day), and what one player's ability shows another (*Show P4: This
  character selected you, Exorcist, P1*).
- **One or the other.** Where an ability leaves a choice to the Storyteller (which of two players is drunk), each way
  is a suggestion, the later ones beginning *Or …*. Applying one takes the others away.
- **A kill that might not be a death is flagged, not withheld.** *Kill P3 (Soldier!)*, *Kill P5 (they are
  protected!)*, *Kill P2 (Tea Lady!)*: the word says what stands in the way, and the Storyteller decides who dies.
  An execution of such a player (by hand, or at dusk) is a warning with *Do it anyway*; to have them executed and
  live, use *Execute (survives)*.
- **Unusual actions are warnings.** Waking a dead player, acting twice in a night, or an unusual target (themselves,
  a dead player, the player they chose last night) shows a warning with *[Do it anyway]*.
- **An ability doesn't work** if its player is poisoned or drunk or really the Marionette, or while the Preacher's *No
  Ability* lies beside them and the Preacher's own ability works. An action also doesn't work if the player only
  *believes* they have the character. In that case effects don't happen, and for information the Storyteller still sees
  the true answer, flagged as "not working", and may show something else.
- Normally each player acts **once per night** and dead players don't act; the Storyteller can override both.
- Information uses each player's true character and alignment. A character that "might register as" something else
  (like the Recluse) is the Storyteller's call.

## Behaviour kinds

Night abilities take an optional `nights` setting: `"first"`, `"other"` or `"each"`. The default is shown below.

**Information**

| Kind | Settings | What it does |
|---|---|---|
| `neighbourEvil` | nights = each | Learn how many of your living neighbours are evil. |
| `evilPairs` | nights = first | Learn how many pairs of evil players sit next to each other. |
| `oneOfTwo` | **type** (townsfolk / outsider / minion / demon), nights = first | Learn two players, one of whom has a character of that type, and which character (or that there are none). |
| `sameTeam` | once = false, nights = each | Choose 2 players: learn whether they're on the same team. With `once`, once per game (and not themselves). |
| `executedType` | nights = other | Learn the character type of the player executed today (only if someone was). |
| `learnCharacter` | nights = each | Once per game, you may choose a player: learn their character. |
| `demonCheck` | nights = each | Choose 2 players: learn whether either is the Demon. A "Red Herring" token counts as the Demon. |
| `executedCharacter` | nights = other | Learn the character of the player executed today, if they died of it (only then do they wake). |
| `deathCharacter` | | If you die tonight, you wake: choose a player and learn their character. |
| `demonMinionDistance` | nights = first | Learn how many steps the Demon is from its nearest Minion. |
| `goodOrEvilCharacter` | nights = each | Choose a player (not you): learn their character and one of the other alignment from the script. |
| `isDemon` | nights = each | Choose a living player: learn whether they're the Demon (if so, you swap them in the grimoire). |
| `deadEvil` | nights = other | Learn how many dead players are evil. |
| `demonAmongTwo` | | If you die tonight (by the Demon), you wake: learn two players, one of whom is the Demon. |
| `demonVoted` | nights = other | Learn whether a Demon voted today. |
| `minionNominated` | nights = other | Learn whether a Minion nominated today. |
| `goodPlayerCharacter` | token (none), diesIfDemonKills = false, nights = first | Learn a good player (a Townsfolk or an Outsider) and their character. With `token`, a player is suggested for that reminder as the game starts, and the answer is whoever has it beside them (the Grandmother's "Grandchild"). With `diesIfDemonKills`, when the Demon's kill on that player is applied, your death is suggested (*Kill P1 (Grandmother)*). |
| `wokeTonight` | nights = each | Choose 2 living players (not you): learn how many woke tonight for their ability (counting what was worked out in the grimoire). |
| `charactersOfType` | **type**, killIfDiedToday = false, nights = first | Learn which characters of that type are in play. With `killIfDiedToday`, on the other nights after a day on which a character of that type died: choose a player, they die (the Godfather). |
| `seeGrimoire` | nights = each | See the Grimoire: when the Storyteller shows it, a copy of it opens on the player's screen (the Spy). |
| `countTokens` | **token**, onlyNight = 0, nights = each | Learn how many of this character's reminder tokens with that label the Storyteller has placed: the tally the tokens are for (the Mathematician's "Abnormal", the Juggler's "Correct"). `onlyNight`: on that night alone (the Juggler's 2). At dawn, taking them off again is suggested. |

**Effects**

| Kind | Settings | What it does |
|---|---|---|
| `protect` | token = Protected, players = 1, self = false, all = false, drunk = false, nights = other | Choose that many players (not yourself, unless `self`): the Demon can't kill them tonight, or with `all` nothing can. Ends at dawn. `token` names the reminder token (the Monk's and the Innkeeper's are "Safe"). With `drunk`, one of them is drunk until dusk: which one is the Storyteller's choice (the Innkeeper). |
| `poison` | nights = each | Choose a player: poisoned tonight and tomorrow (until dusk). Ends early if you die. |
| `drinkWith` | nights = each | Choose a living player: you or they are drunk until dusk, and which is the Storyteller's choice. A kill or an execution of you is flagged (the Sailor). |
| `mark` | **token**, until = dusk (dawn / dusk / never), self = false, living = false, notAgain = false, savesFromExecution = false, stopsDemon = false, killsNominator = false, unlessAlive = 0, nights = each | Choose a player: this character's reminder token goes beside them. It does nothing by itself (the Butler's "Master"), unless the character has a special feature for its tokens (what a vote counts for: the Bureaucrat, the Thief; see [SCRIPTS.md](SCRIPTS.md#special-features)). While it lies there and its character's ability works: with `savesFromExecution`, that player's execution is flagged (the Devil's Advocate); with `stopsDemon`, a Demon is shown who chose them and doesn't wake tonight (the Exorcist); with `killsNominator`, if that player nominates, their death is suggested (the Witch). `notAgain`: not the player chosen last night. `unlessAlive`: no ability at all once that many players or fewer live (the Witch's 3). |
| `demonKill` | poisonNeighbours = false, outsiders = 0, players = 1, optional = false, threeAfterNone = false, ifNobodyDiedToday = false, looksDeadOnce = false, selfKillPasses = false, nights = other | Choose a player: they die (flagged if something stands in the way). `players`: that many (the Shabaloth's 2). `optional`: you may choose nobody; with `threeAfterNone`, the next time you choose, up to three (the Po). `ifNobodyDiedToday`: only after a day without a death (the Zombuul). `looksDeadOnce`: the first time you die, the Storyteller may have you live on, dead to everyone's eyes (the Zombuul). `selfKillPasses`: if you choose yourself and die of it, a living Minion becomes this Demon: one suggestion each, the Storyteller's choice, unless a Scarlet Woman takes over (the Imp). A new Demon doesn't act on the night they take over. `poisonNeighbours`: your 2 Townsfolk neighbours (the nearest Townsfolk each way, alive or dead) are poisoned while you live and your ability works: suggested as the game starts, again at a dawn after they have changed, and taken off when you die (the No Dashii). `outsiders` changes the setup like `setup` (Fang Gu +1, Vigormortis -1). |
| `poisonKill` | nights = each | Choose a player: they are poisoned until your next choice. Whoever carries your poison from before dies, then is healthy (the Pukka). |
| `drunkByChoice` | nights = each | Say yes or no: with a yes you are drunk until dusk (the Organ Grinder). |
| `killOnce` | nights = other | Once per game, you may choose a player: they die, even if protected. |
| `resurrect` | type = townsfolk, nights = other | Once per game, you may choose a dead player: if their character is of that type, they come back to life (the Professor). |
| `guessCharacter` | nights = other | Choose a player and a character: if it isn't theirs, you die (the Gambler). |
| `drunkCharacter` | days = 3, nights = each | Once per game, you may choose a character: whoever has it is drunk for that many days (chosen at night, the Courtier's three nights and three days). |
| `gainAbility` | token (none), nights = each | Once per game, you may choose a good character: you become it, and whoever had it is drunk. `token` is your own reminder (the Philosopher's "Is The Philosopher"). |
| `madness` | token = Mad, nights = each | Choose a player and a good character: the token goes beside them until dusk, and they are shown who chose them and which character (the Cerenovus). |
| `transform` | nights = other | Choose a player and a character: if it isn't in play (or is the Village Idiot, of whom there can be one more), they become it (the Pit-Hag). |
| `afterDeath` | drunk = false, swap = false | After you die, the Storyteller enters a player: the one you chose aloud by day, who dies that night if good (the Moonchild). With `drunk`, a player of the Storyteller's choice is drunk from then on (the Sweetheart). With `swap`, the two players the Demon chooses swap characters (the Barber). The character's step of the night only shows on that night. |
| `twin` | token = Twin | On the first night the Storyteller enters your twin, and each of you is shown the other. While you both live, good's win isn't proposed; if your twin is executed, your team's win is suggested (the Evil Twin). |
| `dayShot` | | Once per game, by day, publicly choose a player: if they're the Demon, they die. |
| `losingChoice` | | Once dead, by day, publicly choose a living player: if they're evil, your team loses (the Klutz). |
| `nominationTrap` | type (none), executed = false | The first time you're nominated, if the nominator is evil, they die. With `type`, if the nominator's character is of that type instead; with `executed`, they are executed there and then, as today's execution (the Virgin: `type` townsfolk, `executed`). |

**On their own**

| Kind | Settings | What it does |
|---|---|---|
| `believesTownsfolk` | | You're drunk and believe you're a Townsfolk. Never dealt: a Townsfolk is dealt in its place, with this character's reminder token beside them (see RULES-NOTES #83). |
| `executionLoses` | | If you're executed and die, your team loses (suggested to the Storyteller). |
| `explodes` | alive = 3 | If you are executed, whether or not you die of it, everyone dies at once but that many, not counting Travellers: the Storyteller picks who lives, with the Demon picked to begin with (if there is just one). Whatever would keep one of the others alive is flagged. Then having everyone point at who dies next is suggested. The day goes on until both are done or dismissed (the Boomdandy). |
| `noGhostVote` | | You don't get a ghost vote when you die. |
| `inheritDemon` | minAlive = 5 | If the Demon dies with at least that many players alive (counting the Demon, not Travellers), you become the Demon, before any other Minion. Telling you is the next suggestion. |
| `setup` | **outsiders** | The expected setup has that many more Outsiders and fewer Townsfolk (negative for fewer Outsiders, never fewer than none). |
| `safeFromDemon` | | The Demon's kill on you is flagged (the Soldier). |
| `safeByDay` | | Your execution is flagged, and any other death an ability would have you die by day (not one the Storyteller gives by hand). By the official jinxes also while the Preacher or the Courtier has your ability, but not your execution while you babysit Lil' Monsta. Your steps of the night are the Storyteller's own (the Vizier). |
| `noExecutionWins` | alive = 3, bounce = false | If a day ends with no execution and exactly that many players alive (Travellers count), your team's win is suggested as night falls. With `bounce`, a kill on you at night is flagged: who dies is the Storyteller's call (the Mayor). |
| `neighboursCantDie` | | While both your living neighbours are good, a kill or an execution of either is flagged (the Tea Lady). |
| `survivesOnce` | token = No Ability | The first time you would die is flagged, and beside the kill is your token, which says the ability is spent: one or the other. With the token beside you, you die like anyone (the Fool). |
| `everyoneDrunk` | type = minion, token = Everyone Is Drunk | When a character of that type dies by execution, your token is suggested: while it lies in the grimoire everyone else (but for Travellers) is drunk. It lasts until dusk the next day (the Minstrel). |
| `extraDay` | | If the Demon dies by execution and no Demon is left, playing one more day is suggested. On that day an execution is a win for the other team than the executed player's; with none, good wins (the Mastermind). |

**Bold** settings are required. Kind and setting names ignore case and underscores, and `behavior` is also accepted.
An unknown kind, an unknown or missing setting, or a bad value makes the role pack or script fail to load, with a
message saying which.

## The official characters and the night helper

The mod gives the official characters of Trouble Brewing, Sects &
Violets and Bad Moon Rising the behaviour that runs their ability, from its own file
`clocktower/official-behaviours.json` (inside the mod; the mod's own data, not the official text). A `behaviour` written
in `roles.json` wins. Characters that aren't mapped are run by the Storyteller by hand, as before: their prompt shows
the official reminder.

| Edition | Worked out | By hand |
|---|---|---|
| Trouble Brewing | 21 of 22: Washerwoman, Librarian, Investigator, Chef, Empath, Fortune Teller, Undertaker, Monk, Ravenkeeper, Virgin, Slayer, Soldier, Mayor, Butler, Drunk, Saint, Poisoner, Spy, Scarlet Woman, Baron, Imp; and, of its Travellers, the Bureaucrat and the Thief | Recluse |
| Bad Moon Rising | 20 of 25: Grandmother, Sailor, Chambermaid, Exorcist, Innkeeper, Gambler, Courtier, Professor, Minstrel, Tea Lady, Fool, Moonchild, Godfather, Devil's Advocate, Assassin, Mastermind, Zombuul, Pukka, Shabaloth, Po | Gossip, Pacifist, Goon, Tinker, Lunatic |
| Sects & Violets | 22 of 25: Clockmaker, Dreamer, Snake Charmer, Mathematician, Flowergirl, Town Crier, Oracle, Seamstress, Philosopher, Juggler, Sage, Sweetheart, Klutz, Barber, Evil Twin, Witch, Cerenovus, Pit-Hag, Fang Gu, Vigormortis, Vortox, No Dashii | Savant, Artist, Mutant |

Of the other official characters the mod works out the **Boomdandy**'s explosion, the **Organ Grinder**'s yes or no, and
that the **Vizier** can't die by day; and with the characters' own tools (see [RULES-NOTES.md](RULES-NOTES.md) #94 to
#98) what players decide by pointing for the Boomdandy, the **Fiddler** and **Lil' Monsta**, the Organ Grinder's secret
votes, and the **Wraith**'s eyes.

**Why those are by hand.** Their abilities are the Storyteller's own judgment, with nothing for the mod to work out:
how the Recluse registers (the helper names them over every answer); whether the Gossip spoke true, and who dies of
it; when the Tinker dies; whether the Pacifist saves an executed player; what the Savant and the Artist are told;
whether the Mutant broke madness. The Goon changes the ability of whoever chooses them before it is worked out, and
the Lunatic is a pretence the Storyteller plays (a player who *believes* they are a Demon is woken as one already, to
no effect).

**What stays the Storyteller's in the ones that are worked out:** where the Mayor's death goes instead, which dead
player the Shabaloth brings back, which Minion becomes the Imp after an Imp kills themself (one suggestion each), who
the Grandmother's grandchild is (one is suggested), who the Sweetheart makes drunk and who the Evil Twin's twin is
(the helper asks you for the player), and what breaks madness under the Cerenovus.

**The night helper** works with them. It never decides; the Storyteller still chooses what each player learns:

- **Who wakes.** The night order in the Storyteller's chat (and the night row at the top of the screen) greys out
  the players who won't wake tonight, with the reason: *dead*, *not tonight* (an Undertaker when nobody died by
  execution, a Ravenkeeper who didn't die tonight, a first-night character, a Zombuul after a day with a death, a
  Moonchild who is alive), *used up*, *on their own* (a Wraith opens its eyes when it likes), or the character that
  keeps them asleep (*Exorcist*). Their buttons still work.
  Minion or Demon info with *nobody to tell* is greyed out too.
- **A step at a time.** In the grimoire it is on one step of the night, with the next thing to do as its first
  button, and moves on when that step is done (see [GRIMOIRE.md](GRIMOIRE.md)). An ability that asks its player for
  no choice is worked out before you get to it; one that asks for a choice is worked out from the players (and the
  character) they answer your message with, or the ones you click. Until you send its answer, that choice can be made
  again. A few choices nobody is asked for tonight, and you enter them yourself: the player a dead Moonchild chose
  aloud, the two the Demon picked for the Barber.
- **The true answer** is what it shows, as it goes on a night card: a number, *Yes* or *No*, players, characters. In
  gold over it, in a few words, **what may change it**:
  - the player is poisoned or drunk (a *Poisoned*, *Drunk* or *Is The Drunk* token on them, whoever placed it; or the
    Minstrel's token that makes everyone drunk);
  - the player is the Marionette (its token is beside them);
  - the Vortox is alive (for a Townsfolk: not for the Drunk, who only holds one);
  - the Spy is alive;
  - the Recluse is alive;
  - Legion is alive.

  Over the Grimoire (the Spy's answer) it is what keeps them from seeing all of it: a Magician or a Poppy Grower at
  work, or that they are the Alchemist.

  Each is named and no more (*Vortox*, *Spy*, *Recluse*, *Legion*): what it does is yours to know. So is who else only
  believes they have their character (a Lunatic): the helper doesn't say.

  Before a choice is made only the first shows (what stops the ability working): who reads as what matters once
  there is an answer. Information is only ever sent with *Send* or from *Other…*. The helper never says what a
  character does: prompts and reminders name players and answers.
- **TP.** Each line of the night order in the chat has a **[TP]** button, and every player's menu *Teleport to them*:
  the Storyteller goes to where the player is, or to their home if they're offline, or to their seat. (The menu
  doesn't have it for an offline player with no home until the circle is built.)
