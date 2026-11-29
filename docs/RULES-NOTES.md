# Rule decisions

Where the rules leave room for interpretation, or where a tabletop habit has to become a fixed rule in code, this file
records what the engine does. Each entry names the code that implements it. The Storyteller can always override an
outcome by hand (kill, revive, execute, change a character or alignment, or declare a winner).

Entries marked **(check)** are the ones most worth confirming by someone who knows the tabletop rules well.

## Setup

1. **Player counts.** 5–15 players who aren't Travellers, using the standard Townsfolk/Outsider/Minion/Demon numbers.
   Travellers are extra, up to 20 seats in total. (`Distribution`, `Game.MAX_SEATS`)
2. **Counts that differ from the standard numbers produce a warning, not an error**, because some characters change the
   setup. A game with no Demon is refused. (`Game.start`)
3. **The same character held twice** produces a warning, not an error. (`Game.start`)
4. **Demon bluffs** are normally up to 3 different good characters (Townsfolk or Outsiders) that nobody holds. Anything
   else is a warning the Storyteller can confirm (#46). **The mod never chooses them**: dealing, at random or the
   chosen characters, leaves them to the Storyteller. (`Game.setDemonBluffs`, `Dealer`)

## Information

5. **Characters a player is misled about.** Each seat has a *true* character and a *believed* character. Players are
   only ever told, and woken as, the believed one. (`Seat.shownRole`, `NightOrder`)
6. **Alignment.** A player is told their alignment explicitly only if they're a Traveller, or if their alignment differs
   from the one their true character normally has. Otherwise it's implied by the character they're told.
   (`Game.toldTeam`)
7. **Minion and Demon info** is given when the Storyteller triggers that step. It's on the night sheet only on the
   first night with 7 or more players (not counting Travellers); giving it at another time or with fewer players is a
   warning (#46). Minions and Demons are identified by their *true* character type. If a
   player falsely believes they're evil, the Storyteller sends them fake info by hand. (`Game.giveMinionInfo`,
   `Game.giveDemonInfo`)
8. **Traveller characters are public; Traveller alignments are secret.** (`PlayerView.PublicSeat`)
9. **Reminder tokens are Storyteller-only unless made public** (#49). A player's death is shown by their alive/dead
   state, not by a reminder token. (`ReminderToken`, `Seat.isAlive`)

## Night

10. **Night order** comes from a *night sheet*: a `firstNight` list and an `otherNight` list of character ids with the
    markers `dusk`, `minioninfo`, `demoninfo` and `dawn`. Characters act where the sheet places them. Entries after
    `dawn` act after dawn. A character missing from the sheet but with its own night-order number wakes just before
    dawn, ordered by that number. The same character held twice follows seat order. The server's default sheet is loaded
    from `config/clocktower/night_order.json` (or `botc/nightsheet.json`). A script with its own
    `firstNight`/`otherNight` lists replaces it for that game (#30). The sheet is validated: it must start with `dusk` and contain
    `dawn`, the first night must contain `minioninfo` and `demoninfo`, other nights must not, and there can be no
    duplicates. (`NightOrderSheet`, `NightOrder`)
11. **Dead players stay on the night sheet, flagged as dead.** Whether they act is the Storyteller's call, because some
    abilities work after death. (`NightStep.seatDead`)
12. **Night deaths are announced together at dawn; day deaths are announced immediately.** (`Game.kill`, `Game.dawn`)

## Nominations and voting

13. Normally only **living** players nominate, and each player nominates once per day and is nominated once per day.
    Breaking any of these is a warning the Storyteller can confirm (#46). **Self-nomination is allowed.** **Dead
    players can be nominated.** (`Game.nominate`, `Game.nominationWarnings`)
14. **Vote threshold:** at least half the living players, rounded up. **Living Travellers count** toward this.
    (`Game.voteThreshold`)
15. **About to die:** a nomination that reaches the threshold and gets *more* votes than any earlier nomination that day
    puts its nominee about to die. **Equalling** the highest count means nobody is about to die, and a later nomination
    must beat that count. (`Game.closeVote`)
16. **Ghost votes:** a dead player has one vote for the rest of the game. It's spent when the vote is counted with their
    hand up. Raising and then lowering a hand doesn't spend it. A revived player gets their ghost vote back for their
    next death. (`Game.closeVote`, `Game.revive`) **(check revival)**
17. **One execution per day.** After an execution, a further nomination or execution that day is a warning the
    Storyteller can confirm (#46). Executing a dead player is
    allowed, counts as the day's execution, and they stay dead. An execution may be marked as not killing (for
    abilities that survive execution); it still counts. (`Game.execute`)
18. **End of day:** whoever is about to die when the Storyteller moves to night is executed. If nobody is about to die,
    there is no execution. (`Game.dusk`)
19. **Cancelling a vote** leaves nothing changed, but the nominator and nominee are still used up for the day.
    (`Game.cancelVote`)

## Travellers and exile

20. **Anyone, alive or dead, may call for a Traveller's exile**, once per Traveller per day. Everyone may vote, and dead
    players don't spend their ghost vote. The threshold is the same as for executions. An exiled Traveller dies (if
    alive). An exile is **not** an execution and doesn't affect who is about to die. (`Game.callForExile`,
    `Game.closeVote`) **(check)**
21. **Travellers can also be nominated for execution** like any other player. (`Game.nominate`) **(check)**
22. A Traveller may **leave** at any time without dying. Any hand they had raised is removed. Other players can't leave
    mid-game; a substitute takes over their seat instead. (`Game.travellerLeaves`, `Game.substitutePlayer`)

## Winning

23. **Win conditions:** good when no Demon is alive; evil when only two players (not counting Travellers) are alive while
    a Demon lives. If one death causes both (the Demon dies leaving two alive), good. These are checked right after
    every death and execution. (`Game.checkWin`)
24. **The Storyteller confirms every win.** A met condition is only *proposed*, privately, to the Storyteller. The game
    ends when they confirm it. If they dismiss it (because an ability prevents or delays it), the game carries on and
    conditions are checked again at the next death or execution. While a win is waiting, the phase can't advance. If
    the dusk execution meets a win, the day stays open until the Storyteller decides. Ability hooks still run before
    the check, so an ability that, for example, makes a Minion the new Demon means no win is proposed at all. A hook
    that crashes is skipped and reported to the Storyteller. (`Game.confirmWin`, `Game.dismissWin`, `GameListener`)
25. Character-specific win conditions are suggested by their ability and proposed with `Game.proposeWinner`, which the
    Storyteller confirms the same way. `Game.declareWinner` (*Declare a winner…* in the grimoire) ends the game at once
    and is for the Storyteller only.

## Robustness

26. **Disconnects never change the game.** The seat, character and votes are kept, and private messages wait in the
    player's inbox until they return. (`Game.setConnected`)
27. **Any refused action changes nothing.** Every action checks all its rules before modifying state. (`GameRuleException`)

## Scripts

28. **Characters, bluffs and believed characters off the script are allowed but flagged** to the Storyteller when the
    game starts. Some setups legitimately use them. (`Game.start`)
29. **Fabled and Loric characters on a script are put into play automatically** when the script is chosen.
    (`Game.useScript`)
30. **A script's night order wins** over the server's for the nights it lists. Missing markers are added: `dusk` first,
    `minioninfo` and `demoninfo` straight after it, `dawn` last. `minioninfo` and `demoninfo` are dropped from other
    nights. (`ScriptImporter`, `Script.nightOrderSheet`)
31. **A script may redefine a role pack character.** Its version is used for that script, and the pack's jinxes for
    that character no longer apply. (`ScriptImporter`)
32. **Jinxes** apply only when both characters are on the script. At the start of a game, the Storyteller is told about
    every jinx whose two characters are both in play. (`Game.activeJinxes`)

## Abilities

33. **A broken ability does nothing.** An ability is broken when its player is poisoned or drunk, and (for night and
    day actions) when the player only believes they have that character. Information abilities still show the
    Storyteller the true answer, flagged, and the Storyteller decides what the player sees. (`AbilityRunner`,
    `AbilityContext`)
34. **Information is suggested, never sent automatically.** The Storyteller always decides what a player is shown,
    because registration and broken abilities are their judgement. (`AbilityResult.suggestedInfo`)
35. **Actions run for the believed character; reactions run for the true character.** A player who believes they're
    the Slayer is woken and prompted as the Slayer, but their shot never works. A Saint's loss condition depends on
    them really being the Saint. (`AbilityRunner`)
36. **Normally one action per player per night, and dead players don't act.** Acting twice, or for a dead player, is a
    warning the Storyteller can confirm (#46). Choosing nobody, where allowed, counts as tonight's action but doesn't use up a once-per-game
    ability. (`AbilityRunner.resolveNight`)
37. **Protection** stops the Demon's kill only; it lasts until dawn. A "kill even if protected" ability ignores it.
    Executions ignore it. (`ActionAbilities.protect`, `demonKill`, `killOnce`)
38. **Poison** lasts tonight and the following day, ending at dusk. A poisoner's poison also ends as soon as the
    poisoner dies. (`ActionAbilities.poison`)
39. **Becoming the Demon** (`inheritDemon`) counts the players alive at the moment the Demon died, including the Demon
    and excluding Travellers. It happens before the win check, so no win is proposed. It doesn't happen if the inheritor
    is dead, poisoned, or another Demon is still alive. (`PassiveAbilities.inheritDemon`) **(check the count)**
40. **A first-nomination trap** is spent by the first nomination of its player, even if the nominator was good or the
    ability was broken. (`ActionAbilities.nominationTrap`)
41. **"If executed, your team loses"** only triggers for a death by execution, and is proposed to the Storyteller like
    any win. (`PassiveAbilities.executionLoses`)
42. **Setup-changing characters** adjust the numbers that game start checks against, so a correct setup with them
    gives no warning. (`PassiveAbilities.setup`, `GameListener.adjustDistribution`)
43. **Random choices in suggested information** (which two players to show) are made by the mod, but the Storyteller
    can always show something else. (`InfoAbilities.oneOfTwo`)

## Storyteller control

44. **The Storyteller decides everything.** Abilities never change the game on their own. Everything in #33–43 that
    "happens" (tokens, deaths, ghost votes, a Minion becoming the Demon, an ability winning the game, tokens expiring at
    dawn or dusk) is a **suggestion** the Storyteller applies or dismisses. Applying "becomes the Demon" also dismisses
    the waiting "the Demon is dead" win. (`AbilityRunner.apply`, `Suggestion`)
45. **Information is never sent by the mod.** The Storyteller sees the true answer and sends it, or anything else they
    choose. (`Controller.act`, `sendInfo`, `tell`)
46. **Rules on Storyteller actions are warnings, not blocks.** The action waits and the Storyteller can click *[Do it
    anyway]*. This covers:
    - nominating after an execution
    - a dead nominator
    - a second nomination by or of the same player
    - a second exile call for a Traveller
    - a second execution in a day
    - evil info outside the first night or with fewer than 7 players
    - unusual bluffs
    - waking or acting for a dead player
    - acting twice in a night
    - a player choosing themselves when they normally can't
    - a dead target where a living one is normal

    Things that can't make sense stay errors: a vote already in progress, the wrong number of choices, or killing
    someone already dead. (`RuleWarning`)
47. **Nominations and exile calls are entered by the Storyteller** from what players say in voice chat. Players only
    raise and lower their own hands; the Storyteller counts the vote. (`Controller.nominate`, `vote`, `closeVote`)
48. **Waking and info cards.** The Storyteller wakes and puts to sleep players, and shows them generic cards ("This is
    the Demon", "These characters are not in play", "You learn", custom text…) so any character, including custom ones,
    can be run by hand. Cards are kept in the player's notes, like any private information. Everyone awake goes back to
    sleep at dawn and dusk. (`Controller.wake`, `showCard`, `InfoCard`)
49. **Reminder tokens are private unless the Storyteller makes one public.** Making a token public announces it, and
    every player then sees it in their grimoire. (`Game.setReminderPublic`)

## The voting clock and the circle

50. **The clock counts clockwise, starting with the player after the nominee and ending with the nominee.** After a
    countdown (3 seconds by default), the long hand moves to each player (0.6 s by default) and stops there (0.4 s).
    When it reaches a player, their hand as it is then is locked in: raised counts, lowered doesn't, and it can't change afterwards. A
    hand raised after the clock has passed doesn't count. (`VoteClock`, `Game.lockHand`)
51. **When the hand is back at the nominee, the vote is counted automatically**, with the usual rules (#14–16). The
    Storyteller can still *Count now* without the clock, or cancel the vote at any time. (`Controller.tick`)
52. **Seats in the world go clockwise seen from above, starting north of the centre**, the same order as the grimoire
    screens, so the hand points at the same player in both. Players are seated when the game starts, at every
    nomination and at dusk, and the Storyteller can *Seat everyone* at any time. (`CircleStage`)
53. **Only public things are shown in the world:** dead players (grey cushion, ☠, whether they still have a ghost vote),
    the player marked for execution (glowing red cushion, ⚖), raised and counted hands, and the vote count. Characters
    and tokens never appear there. (`CircleStage.label`)
54. **The execution animation is only a show.** The game state (death, ghost vote) changes when the Storyteller clicks
    *Execute* or goes to dusk; the bell, the blow and the soul fire follow. A player who survives gets a totem effect
    instead. The same goes for deaths in the night and revivals: the game has already changed when the show starts.
55. **The day has two parts: discussion, then nominations.** Each has a timer the Storyteller sets (defaults in
    `settings.json`; 0 = no limit). When the discussion time is up, nominations open by themselves; the Storyteller can
    open them early, and recording a nomination opens them too. (`Controller.DayPart`)
56. **During nominations everyone stays seated.** Once a second, anyone not riding their own seat is sat back down.
    A player a show is about (they are watching it as a spectator) is left alone until it ends.
    (`CircleStage.keepSeated`)
57. **When the nomination time is up nothing happens on its own** except a bell: the Storyteller decides when to go to
    dusk. A nomination after the time is up is a warning the Storyteller can confirm.
58. **Dusk executes the player marked for execution** (#18), and the execution animation plays for them.

## Screens and people

59. **Everything the Storyteller does is in the grimoire.** Chat only carries announcements, private information and a
    log. The few commands left are for players without the client mod, and `reload`. (`ActionDispatcher`,
    `ClocktowerCommands`)
60. **People outside the game see only public facts about it:** who the Storyteller is and whether they're online, the
    phase, the number of players and the script. (`Snapshots.lobby`)
61. **Taking over needs the Storyteller to be offline**, permission to host, and not being a player in that game. The
    previous Storyteller returns as someone outside the game. (`Controller.takeOver`)
62. **A substitute gets the seat as it is:** character, alignment, alive or dead, votes and the private messages the seat
    has received. The person who left keeps nothing. The Storyteller can't be a substitute. Private guesses and notes
    belong to a person, so the substitute starts with none. (`Controller.substitute`)
63. **The Grimoire is shown on screen, and only to a character that looks at it** (its ability says "Grimoire": the
    Spy, the Widow). The player sees the Storyteller's grimoire, read-only: every seat's character, alignment, deaths
    and reminder tokens, as they are, following the Storyteller's changes. Not the Demon's bluffs, nor the
    Storyteller's own work (prompts, suggestions, cards). It goes when the Storyteller takes it away or day comes.
    (`Controller.showGrimoire`, `Snapshots.shownGrimoire`, `ShownGrimoireScreen`)

## Art

64. **Character icons are the mod's assets.** A server's `config/clocktower/icons` adds icons for homebrew characters;
    it sends them once to each client, which checks them again (PNG, at most 64 pixels a side, 16 KB each, 2,000
    icons). (`Icons`, `IconPack`)
65. **An icon's colour never tells a player anything new.** The Storyteller's grimoire colours icons by true alignment.
    A player sees their own icon in their own alignment, and every guess in the neutral version. (`PlayerScreen.seatTeam`)
66. **A character with no icon uses its type's icon**, then the generic one. (`IconPack.candidates`)
67. **Every reminder token belongs to a character and shows its icon**, in its usual colours. A custom token belongs to
    no character and shows as text. A token the Storyteller makes public shows its character's icon to everyone, as
    the physical token would on the table: making a token public reveals which character it comes from.
    (`Icons.drawToken`, `Snapshots.token`)
68. **The shows' figures are body models named for the part they play.** The executioner, the reaper and the angel
    are mannequins (drawn with the player model) in skins of the mod's own, named "Executioner.axe.dies", "ct.reaper",
    "ct.angel" ...; a soul is the player's own body model again, named "ct.soul" and drawn see-through by the mod; the
    stand-in of an execution is named for its part too ("ct.body.axe.dies" ...). No figure is an armor stand; the
    crows are parrots. The server decides and times every event; the animation pack acts each part by its name. So
    players with and without the pack see the same events, but without it the figures stand stiff and a beheaded
    stand-in keeps its head. (`Shows`, `client/mixin/SoulTintMixin`, and the pack in `resourcepack/`)
69. **The clock's short hand points at the nominator and its long hand at the nominee** as soon as the nomination is
    recorded. Each counted voter gets a number over their head (1 for the first vote counted, 2 for the second ...), kept
    until the next nomination or dusk, so everyone can see who voted. (`CircleStage.moveHands`, `Controller.voteNumbers`)
70. **The clock's speed is a server setting** (`settings.json`). The Storyteller changes it, and the other settings, with
    the settings gear, which saves the file; a running clock uses the new speed from the hand's next move. Only the
    Storyteller of a running game can change settings, and the circle's position only moves with *Build circle here*.
    (`Controller.updateSettings`, `Settings.with`, `VoteClock.setTiming`)
71. **Every execution style shows the same events:** the player at the centre, three tolls, death or survival, back to
    their seat. Only how it looks differs; *Random* picks one each time. (`ExecutionStyle`, `Shows.execution`)
72. **The token picker shows the characters that matter first:** for the Storyteller those in play, for a player those
    in their own grimoire (theirs and their guesses). *Other…* has every other character on the script; *Custom…* is a
    token with any text, belonging to no character. A player's tokens are private, like their notes. (`TokenPicker`)
73. **Seats and homes go anywhere.** A seat placed by hand replaces its place on the circle; everything about that seat
    (cushion, label, vote number, seating, the clock's hands) uses its real place. Homes are only used when the
    Storyteller sends everyone home; players at home aren't pulled back to their seats until the town square.
    (`Settings.Circle`, `CircleStage.seatPlace`, `Controller.everyoneHome`)
74. **A spent ghost vote can be given back** by the Storyteller, publicly. (`Game.giveGhostVote`)
75. **The night helper works from true characters and alignments.** Registering (the Spy as good, the Recluse as
    evil), the Vortox's false information, and broken abilities (poisoned, drunk, or only believing a character) are
    never applied by the mod: they are named in a few words over the true answer, and the Storyteller chooses what
    is told. An answer that needs no choice is worked out ahead, with dice of its own, and recorded only when it is
    sent; it waits while anything is still to be applied (a kill it may depend on). (`core/NightHelper`,
    `AbilityRunner.previewNight`, `Controller.advanceNight`)
76. **Who wakes is a guide, not a rule.** A player is greyed out on the night sheet when they're dead (unless their
    ability works on the night they die: the Ravenkeeper, the Sage), when their ability has nothing to do tonight, or
    when it's used up. Characters the mod can't run are assumed to wake if alive. Greyed players can still be woken.
    (`AbilityRunner.wakeTonight`)
77. **The official characters' behaviours are the mod's own reading of their abilities** (`official-behaviours.json`),
    for the three base editions. Choices worth knowing:
    - The Fortune Teller's Red Herring is any token labelled "Red Herring" on the player.
    - The Undertaker wakes only if the player executed today died.
    - The Dreamer is shown the true character and a random one of the other alignment from the script.
    - The Sage wakes on the night they die; whether the Demon killed them is the Storyteller's call.
    - The Chambermaid counts the players whose ability was worked out in the grimoire tonight (players woken by hand
      for an ability the mod doesn't run aren't counted).
    - The Flowergirl counts a Demon's raised hand in any of today's votes; the Town Crier any nomination by a Minion.
    - No Dashii poisons both living neighbours (the official ability poisons the nearest Townsfolk on each side).
    - The Godfather's behaviour is only its first-night information; its setup change (one more or one fewer
      Outsider) is left to the Storyteller.
78. **TP takes the Storyteller to the player**, wherever they stand; if they're offline, to their home, else to their
    seat. (`Controller.teleportTo`)
79. **In a show, a stand-in takes the player's place, and the player watches as a spectator.** The stand-in is a
    mannequin with their skin; it is what gets struck, beheaded or burnt. The player's game mode is remembered with a
    tag on the player (`ct_gm_<mode>`), which survives leaving and server restarts, and is given back when the show
    ends, when the game ends, when they are next seated, or when they join the server again. Someone who was already
    a spectator stays one. While it plays, *Seat everyone* and *Everyone home* leave them watching; when it ends they
    are seated, or sent home if everyone went home meanwhile. Other players can't hurt or push the stand-in, and the
    voting clock at the centre is hidden during an execution. (`Shows.toSpectator`, `Shows.fromSpectator`,
    `CircleStage.playerJoined`, `CircleStage.tick`)
80. **A revival is shown at the player's seat**, with the same *Animation* switch as executions. Reviving someone
    who is alive shows nothing. When two shows about one player overlap (revived, then executed at once), only the
    last one sits them down. (`Controller.revive`, `Shows.revive`, `CircleStage.seatAfter`)
81. **Icons are 16×16 pixel art and nothing else.** A screen draws one larger only at a size where every pixel of
    the art covers a whole number of screen pixels, so it never blurs. (`Icons.crispSize`)
82. **A hand-designed icon shows its alignment by its outline:** blue for good, red for evil, near-black for neutral.
    The object inside keeps its own colours. This is the mod's choice, and #65 still holds: a player sees their own
    icon in their own alignment and every guess in the neutral version. The few thin lines drawn as *ink* (a wheel's
    spokes, steam, a pair of scales' chains) take the outline's colour too. (The icons in `textures/character`.)
83. **The Drunk is never dealt.** A character that only believes it is a Townsfolk (`believesTownsfolk`: the Drunk)
    is chosen like an Outsider, but nobody is handed its token: one more Townsfolk is dealt,
    and one of the Townsfolk gets its reminder token. That player holds the Townsfolk, is told they are it, and their
    ability is broken (the token is drunk). The setup counts them as the Outsider, and true information (an
    Undertaker, a Ravenkeeper, a Washerwoman's pair) names them as the Drunk. Choosing the Drunk for a player who holds
    a Townsfolk puts the token beside them; there is one such token at a time. (`Dealer`, `Game.characterOf`,
    `Controller.assign`)
84. **A Fabled or Loric can be taken out again**, also mid-game (announced then), with its reminder tokens.
    (`Game.removeFabled`)
85. **What is placed in the world belongs to the world and to seat numbers.** The circle, each seat's own place, home
    spot and door, and the public places are kept in the world's save folder (`clocktower-town.json`), the same for
    every Storyteller there. Seat 3's home is the home of whoever sits in seat 3: moving or substituting a player
    gives them that seat's home, and its voice group is "Seat 3's home". (`Controller.attachWorld`, `Settings.worldJson`,
    `Controller.homeGroup`)
86. **Everyone watches a show as a spectator**, with a stand-in in their chair; players at home aren't fetched. The
    player a show is about has the show's own figure instead. (`CircleStage.audience`)
87. **The end of the game is the Storyteller's to tell**, as in the app. A win (noticed by the mod and confirmed, or
    declared) ends the game and shows nothing: everyone is told the game is over, not who won, and nobody is revealed.
    The Storyteller shows the result, and reveals each player with a click (or the rest, one after another), in any
    order. Only what they click is shown: a reveal is seen at the seat and in the grimoires, never written in the
    chat, and closing the game reveals nobody more (only the Storyteller is reminded of how many were left hidden).
    The chat says what the app's log says: that the game has ended, and, with the result (or when the game is
    closed), which team won. Until anything has been shown the Storyteller can take the ending back, and the game
    goes on from the phase it was in. (`Controller.gameOver`, `Controller.showResult`, `Controller.reveal`,
    `Controller.cancelReveal`, `Controller.endGame`; `Game.announceResult`, `Game.cancelEnding`)
