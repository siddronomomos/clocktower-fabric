# Rule decisions

Where the rules leave room for interpretation, or where a tabletop habit has to become a fixed rule in code, this file
records what the engine does. Each entry names the code that implements it. The Storyteller can always override an
outcome by hand (kill, revive, execute, change a character or alignment, or declare a winner).

Entries marked **(check)** are the ones most worth confirming by someone who knows the tabletop rules well.

## Setup

1. **Player counts.** 5–15 players who aren't Travellers, using the standard Townsfolk/Outsider/Minion/Demon numbers.
   Travellers are extra, up to 20 seats in total. (`Distribution`, `Game.MAX_SEATS`)
2. **Counts that differ from the standard numbers produce a warning, not an error**, because some characters change the
   setup; so does a game with no Demon (#92). An empty seat, or a player with no character, is refused. The warning is
   said **before** the characters go out, with *Do it anyway* or *Cancel* (#46); so is a world with no circle built,
   where nobody would be seated. (`Game.startWarnings`, `Controller.startAsking`)
3. **The same character held twice** produces a warning, not an error. (`Game.startWarnings`)
4. **Demon bluffs** are normally up to 3 different good characters (Townsfolk or Outsiders) that aren't in play. A
   character is in play if a player has it or only believes they have it: with the Drunk's token beside the Chef, both
   the Drunk and the Chef are, for two players would claim the Chef. Anything else is a warning the Storyteller can
   confirm (#46). **The mod never chooses them**: dealing, at random or the chosen characters, leaves them to the
   Storyteller. (`Game.setDemonBluffs`, `Game.charactersInPlay`, `Dealer`)

## Information

5. **Characters a player is misled about.** Each seat has a *true* character and a *believed* character. Players are
   only ever told, and woken as, the believed one. (`Seat.shownRole`, `NightOrder`)
6. **Alignment.** A player is told their alignment explicitly only if they're a Traveller, or if their alignment differs
   from the one their true character normally has. Otherwise it's implied by the character they're told.
   (`Game.toldTeam`)
7. **Minion and Demon info** is given when the Storyteller triggers that step, in cards: what evil learns of each other
   goes by who the players *truly* are (#90). It's on the night sheet only on the first night with 7 or more players
   (not counting Travellers), or with the Toymaker; giving it at another time or with fewer players is a warning (#46).
   - Only those who know what they are get it: a Minion of the evil team, and a Demon, who believe they are one. Whoever
     falsely believes they're evil is sent made-up info by hand.
   - A Magician whose ability works is among the Demons to the Minions and among the Minions to the Demon, in the order
     of the circle. (Not with a Vizier in play: their jinx.)
   - A Marionette is told nothing, and the other Minions aren't told of them. The Demon is shown who they are, as they
     are shown who the Lunatic is, also in a game too small for the rest; but not who the Marionette is, with a Magician
     at work.
   - Legion are many, and each is shown who the others are (*This is the Demon*). A Magician at work is among them.
   - With a Poppy Grower at work, Tor, or Lil' Monsta (#92), it is normally skipped: giving it asks first.
   - The night helper passes over a step with nobody to tell, or with one Minion alone and no Demon to show them.

   What is out of the ordinary is named to the Storyteller before they give it. (`EvilInfo`, `NightMessages.evilInfo`)
8. **Traveller characters are public; Traveller alignments are secret.** (`TownView.PublicSeat`)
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
12. **Night deaths are announced together at dawn; day deaths are announced immediately.** Until dawn a death in the
    night is the Storyteller's alone: the town's grimoires, the seat in the world, the count of the living and the
    votes needed show the town as it was at nightfall. The same goes for someone brought back to life in the night:
    told and shown at dawn, after the deaths. Someone dead at dusk who is revived and killed again in the same night
    is none of the town's business. A silent kill or revival (the Storyteller putting the grimoire right) is seen by
    everyone at once. (`Game.kill`, `Game.dawn`, `Game.looksAlive`, `Controller.dawn`)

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
18. **End of day:** whoever is about to die when the Storyteller moves to night is executed, unless the day has had its
    execution. If nobody is about to die, there is no execution. (`Game.duskWouldExecute`, `Game.dusk`)
19. **Cancelling a vote** leaves nothing changed, but the nominator and nominee are still used up for the day.
    (`Game.cancelVote`)

## Travellers and exile

20. **Anyone, alive or dead, may call for a Traveller's exile**, once per Traveller per day. Everyone may vote, and dead
    players don't spend their ghost vote. An exile needs **half of all the players, the dead ones too** (an execution
    needs half of the living): with 8 players of whom 6 are alive, 4 votes exile and 3 execute. An exiled Traveller
    dies (if alive). An exile is **not** an execution and doesn't affect who is about to die. (`Game.callForExile`,
    `Game.exileThreshold`, `Game.closeVote`)
21. **Travellers can also be nominated for execution** like any other player. (`Game.nominate`) **(check)**
22. A Traveller may **leave** at any time without dying. Any hand they had raised is removed. Other players can't leave
    mid-game; a substitute takes over their seat instead. (`Game.travellerLeaves`, `Game.substitutePlayer`)

## Winning

23. **Win conditions:** good when no Demon is alive any more; evil when only two players (not counting Travellers) are
    alive. If one death causes both (the Demon dies leaving two alive), good. These are checked right after every death
    and execution. In a game that has had no Demon, see #92. (`Game.checkWin`)
24. **The Storyteller confirms every win.** A met condition is only *proposed*, privately, to the Storyteller. The game
    ends when they confirm it. If they dismiss it (because an ability prevents or delays it), the game carries on and
    conditions are checked again at the next death or execution. While a win is waiting, the phase can't advance. If
    the dusk execution meets a win, the day stays open until the Storyteller decides. Ability hooks run before the
    check, but an ability only suggests (#44): when the Demon dies and a Minion would become the Demon, the win is
    proposed all the same, and applying that suggestion dismisses it. A hook that crashes is skipped and reported to
    the Storyteller. (`Game.confirmWin`, `Game.dismissWin`, `GameListener`)
25. Character-specific win conditions are **suggestions** made by their ability, like any other (#44). The game goes
    on, and the phase can advance, until the Storyteller applies one: that ends the game at once, as *Reveal Grimoire*
    does once it is told who won. (`Suggestion.DeclareWin`, `Game.declareWinner`)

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

33. **A broken ability does nothing.** An ability is broken when its player is poisoned or drunk or really the
    Marionette, or the Preacher has taken it (#98), and (for night and day actions) when the player only believes they
    have that character. Information abilities still show the Storyteller the true answer, flagged, and the Storyteller
    decides what the player sees. (`AbilityRunner`, `AbilityContext`)
34. **Information is suggested, never sent automatically.** The Storyteller always decides what a player is shown,
    because registration and broken abilities are their judgement. (`AbilityResult.suggestedInfo`)
35. **Actions run for the believed character; reactions run for the true character.** A player who believes they're
    the Slayer is woken and prompted as the Slayer, but their shot never works. A Saint's loss condition depends on
    them really being the Saint. (`AbilityRunner`)
36. **Normally one action per player per night, and dead players don't act.** Acting twice, or for a dead player, is a
    warning the Storyteller can confirm (#46). Choosing nobody, where allowed, counts as tonight's action but doesn't use up a once-per-game
    ability. A player hasn't finished until they are told their answer, or the Storyteller applies or dismisses
    something their choice suggested: until then it can be made again with no warning, and the new answer takes the
    place of the old. A once-per-game ability is used up once they are told, or when the night is over. An ability
    worked out again also takes back what it suggested the last time and still waits; what was applied stays.
    (`AbilityRunner.resolveNight`, `NightHelper.open`)
37. **Protection** stops the Demon's kill only; it lasts until dawn. A "kill even if protected" ability ignores it.
    Executions ignore it. The Angel's "Protected" stops no death: it marks the players the Angel looks after.
    (`ActionAbilities.protect`, `demonKill`, `killOnce`, `TokenWords`)
38. **Poison** lasts tonight and the following day, ending at dusk. A poisoner's poison also ends as soon as the
    poisoner dies. (`ActionAbilities.poison`)
39. **Becoming the Demon** (`inheritDemon`) counts the players alive at the moment the Demon died, including the Demon
    and excluding Travellers. It is a suggestion: the Demon's death proposes good's win all the same, and applying the
    suggestion dismisses it (#44). It isn't suggested if the inheritor is dead, poisoned, or another Demon is still
    alive (one who only looks dead counts). Of an explosion, whoever died in the same moment counts as alive, and nobody
    who did takes the Demon's place. (`PassiveAbilities.inheritDemon`) **(check the count)**
40. **A first-nomination trap** is spent by the first nomination of its player, even if the nominator was good or the
    ability was broken. (`ActionAbilities.nominationTrap`)
41. **"If executed, your team loses"** only triggers for a death by execution. The other team's win is a suggestion
    (#25): the game ends when the Storyteller applies it. (`PassiveAbilities.executionLoses`)
42. **Setup-changing characters** adjust the numbers that game start checks against, so a correct setup with them
    gives no warning. Only Outsiders that are there are taken away: with the Vigormortis at 5, 7, 10 or 13 players
    (none there) the usual numbers stand, in the check as in a random deal and the Characters box.
    (`Abilities.setupWith`, `PassiveAbilities.setup`, `GameListener.adjustDistribution`)
43. **Random choices in suggested information** (which two players to show) are made by the mod, but the Storyteller
    can always show something else. (`InfoAbilities.oneOfTwo`)

## Storyteller control

44. **The Storyteller decides everything.** Abilities never change the game on their own. Everything in #33–43 that
    "happens" (tokens, deaths, ghost votes, a Minion becoming the Demon, an ability winning the game, tokens expiring at
    dawn or dusk) is a **suggestion** the Storyteller applies or dismisses. Applying "becomes the Demon" also dismisses
    the waiting "the Demon is dead" win. (`AbilityRunner.apply`, `Suggestion`)
45. **Information is never sent by the mod.** The Storyteller sees the true answer and sends it, or anything else they
    choose. (`Controller.workOut`, `sendInfo`, `tell`)
46. **Rules on Storyteller actions are warnings, not blocks.** The action waits and the Storyteller can click *[Do it
    anyway]*. Only the last one waits: until the next action that could bring one, until they pick other players, or
    until they dismiss a suggestion.
    This covers:
    - nominating after an execution
    - a dead nominator
    - a second nomination by or of the same player
    - a second exile call for a Traveller
    - a second execution in a day
    - evil info outside the first night, with fewer than 7 players, or with a Poppy Grower, Tor or Lil' Monsta
    - Demon info with fewer than three bluffs chosen
    - starting with unusual numbers, or with no circle built
    - unusual bluffs
    - waking or acting for a dead player
    - acting twice in a night
    - a player choosing themselves when they normally can't
    - a dead target where a living one is normal
    - executing somebody who wouldn't normally die of it
    - an explosion that leaves other than three alive, or kills the Demon or somebody who wouldn't normally die
    - dusk while an explosion, or the pointing after it, is still to come
    - pointing for a Boomdandy who hasn't exploded, or between two of the same side
    - a dead babysitter

    Things that can't make sense stay errors: a vote already in progress, the wrong number of choices, or killing
    someone already dead. The grimoire's menus leave out what would only be such an error just then (executing someone
    at night, killing after the game). (`RuleWarning`, `Gestures.seatMenu`)
47. **Nominations and exile calls are entered by the Storyteller** from what players say in voice chat. Players only
    raise and lower their own hands; the Storyteller counts the vote. (`Controller.nominate`, `vote`, `closeVote`)
48. **Waking and messages.** The Storyteller wakes and puts to sleep players, and sends them messages of one or more
    generic cards ("This is the Demon", "These characters are not in play", "You learn", custom text…) so any
    character, including custom ones, can be run by hand. A message is checked before any of it is sent: refused, it
    reaches nobody. It is kept in the player's notes, like any private information, and so is what the player answered.
    Who a player is (when the game starts), Minion info and Demon info are cards too. A message sent at night wakes the
    player; what the mod gives at the Storyteller's click (evil info, a suggestion) doesn't. Everyone awake goes back to
    sleep at dawn and dusk, and the night's messages are gone at dawn. (`Controller.wake`, `sendMessage`,
    `NightMessages`, `InfoCard`)
49. **Reminder tokens are private unless the Storyteller makes one public.** Every player sees a public one in their
    grimoire, and where it lies is announced when it is made public and when it is moved. A few characters' tokens are
    public from the start (the God of Ug's hat). Of one laid down before the game everyone is told as the game begins.
    (`Game.setReminderPublic`, `Game.placeReminder`)

## The voting clock and the circle

50. **The clock counts clockwise, starting with the player after the nominee and ending with the nominee.** After a
    countdown (3 seconds by default), the long hand moves to each player (0.6 s by default) and stops there (0.4 s).
    When it reaches a player, their hand as it is then is locked in: raised counts, lowered doesn't, and it can't change afterwards. A
    hand raised after the clock has passed doesn't count. (`VoteClock`, `Game.lockHand`)
51. **When the hand is back at the nominee, the vote is counted automatically**, with the usual rules (#14–16). The
    Storyteller can still *Count now* without the clock, or cancel the vote at any time. (`Day.tick`)
52. **Seats in the world go clockwise seen from above, starting north of the centre**, the same order as the grimoire
    screens, so the hand points at the same player in both. Players are seated when the game starts, at every nomination
    and at dusk, and whenever the Storyteller presses *Recall to the town square*. (`CircleStage`)
53. **Only public things are shown in the world:** dead players (grey cushion, ☠, and a vote token once their ghost
    vote is spent), the player marked for execution (glowing red cushion, ⚖), raised and counted hands, and the vote
    count. Characters and tokens never appear there. (`CircleStage.label`)
54. **The execution animation is only a show.** The game state (death, ghost vote) changes when the Storyteller clicks
    *Execute* or goes to dusk; the bell, the blow and the soul fire follow. A player who survives gets a totem effect
    instead. The same goes for deaths in the night and revivals: the game has already changed when the show starts.
55. **The day has two parts: discussion, then nominations.** Each has a timer the Storyteller sets (defaults in
    `settings.json`; 0 = no limit). When the discussion time is up, nominations open by themselves; the Storyteller can
    open them early, and recording a nomination opens them too. (What is left of a day after its execution, #95, is a
    third, with no time limit of its own.) (`Day`)
56. **During nominations everyone stays seated.** Once a second, anyone not riding their own seat is sat back down.
    Anyone watching a show (as a spectator) is left alone until it ends. (`CircleStage.keepSeated`)
57. **When the nomination time is up nothing happens on its own** except a bell: the Storyteller decides when to go to
    dusk. A nomination after the time is up is a warning the Storyteller can confirm.
58. **Dusk executes the player marked for execution** (#18), and the execution animation plays for them.

## Screens and people

59. **Everything the Storyteller does is in the grimoire.** Chat only carries announcements, private information and a
    log. The few commands left are for players without the client mod, for the buttons in the chat, `hud` (what the
    screen shows of the game) and `reload`. (`Action`, `ActionDispatcher`, `ClocktowerCommands`, `ChatCommands`)
60. **People outside the game see only public facts about it:** who the Storyteller is and whether they're online, the
    phase, the number of players and the script. (`Snapshots.lobby`)
61. **Taking over needs the Storyteller to be offline**, permission to host, and not being a player in that game. The
    previous Storyteller returns as someone outside the game. (`Controller.takeOver`)
62. **A substitute gets the seat as it is:** character, alignment, alive or dead, votes and the private messages the seat
    has received, tonight's among them (one that waited for whoever was away opens for them). The person who left keeps
    nothing. The Storyteller can't be a substitute. Private guesses and notes (also those copied from the Grimoire)
    belong to a person, so the substitute starts with none. (`Controller.substitute`)
63. **The Grimoire is shown on screen, and only to a character that looks at it** (the official data says so of the Spy,
    the Widow and the Apprentice), at night. What the player gets is a copy: every seat's character, alignment, deaths
    and reminder tokens, and the Demon's bluffs, as they were when it was sent, with whatever the Storyteller changed in
    it. Nothing of the Storyteller's own work (prompts, suggestions, messages) is in it, nor in what order the tokens
    were laid down. It can't be taken away; it goes at dawn. The official jinxes (the Magician, the Poppy Grower, being
    the Alchemist) are named to the Storyteller, who changes the copy or doesn't show it: nothing is taken out by
    itself. A player can copy it into their own grimoire; what they know of themselves stays.
    (`SpecialCards.looksAtGrimoire`, `Snapshots.grimoireCopy`, `GrimoireCopies`, `PlayerNotes.take`)

## Art

64. **Character icons are the mod's assets.** A server's `config/clocktower/icons` adds icons for homebrew characters;
    it sends them once to each client, which checks them again (PNG, at most 64 pixels a side, 16 KB each, 2,000
    icons). (`Icons`, `IconPack`)
65. **An icon's colour never tells a player anything new.** The Storyteller's grimoire colours icons by true alignment.
    A player sees their own icon in their own alignment, and every guess in the neutral version, but for what came with
    a copy of the Grimoire, which told them the side. (`SeatLook`)
66. **A character with no icon uses its type's icon**, then the generic one. (`IconPack.candidates`)
67. **Every reminder token belongs to a character and shows its icon**, in its usual colours. A custom token belongs to
    no character and shows as text. A token the Storyteller makes public shows its character's icon to everyone, as the
    physical token would on the table: making a token public reveals which character it comes from. (The note a player
    gets of eyes they have noticed, #97, is nobody's, and shows an open eye.) (`Icons.drawToken`, `Snapshots.tokens`)
68. **The shows' figures are body models named for the part they play.** The executioner, the reaper and the angel
    are mannequins (drawn with the player model) in skins of the mod's own, named "Executioner.axe.dies", "ct.reaper",
    "ct.angel" ...; a soul is the player's own body model again, named "ct.soul" and drawn see-through by the mod; the
    stand-in of an execution is named for its part too ("ct.body.axe.dies" ...). No figure is an armor stand; the
    crows are parrots. The server decides and times every event; the animation pack acts each part by its name. So
    players with and without the pack see the same events, but without it the figures stand stiff and a beheaded
    stand-in keeps its head. (`Show` and the classes made from it, `client/mixin/SoulTintMixin`, and the pack in `resourcepack/`)
69. **The clock's short hand points at the nominator and its long hand at the nominee** as soon as the nomination is
    recorded. Each counted voter gets a number over their head (1 for the first vote counted, 2 for the second ...), kept
    until the next nomination or dusk, so everyone can see who voted. (`SquareClock.moveHands`, `Day.voteNumbers`)
70. **The clock's speed is a server setting** (`settings.json`). The Storyteller changes it, and the other settings, with
    **Settings…** in the cog's menu (or key **Q**), which saves the file; a running clock uses the new speed from the
    hand's next move. A Save with a wrong number in a box changes nothing and leaves the screen open as it is, every
    wrong box in red with the numbers it takes. Only the Storyteller of a running game can change settings or move the
    circle, and the circle's position only moves with *Build circle here*. (`Controller.updateSettings`,
    `Controller.placeCircle`, `Settings.with`, `NumberSetting`, `VoteClock.setTiming`)
71. **Every execution style shows the same events:** the player at the centre, three tolls, death or survival, back to
    their seat. Only how it looks differs; *Random* picks one each time. (`ExecutionStyle`, `Execution.play`)
72. **The token picker shows the characters that matter first:** for the Storyteller those in play, for a player those
    in their own grimoire (theirs and their guesses). *Other…* has every other character on the script; *Custom…* is a
    token with any text, belonging to no character. A player's tokens are private, like their notes. (`TokenPicker`)
73. **Seats and homes go anywhere.** A seat placed by hand replaces its place on the circle; everything about that seat
    (cushion, label, vote number, seating, the clock's hands) uses its real place. Homes are only used when the
    Storyteller sends everyone home; players at home aren't pulled back to their seats until the town square.
    (`Settings.Circle`, `CircleStage.seatPlace`, `Controller.everyoneHome`)
74. **A spent ghost vote can be given back** by the Storyteller, publicly; with the Ferryman in the game, by day, all of
    them at once. (`Game.giveGhostVote`, `Game.giveGhostVotes`, `Gestures.ghostVotesBack`)
75. **The night helper works from true characters and alignments.** Registering (the Spy as good, the Recluse as evil,
    Legion as Minions too), the Vortox's false information, and broken abilities (poisoned, drunk) are never applied by
    the mod: they are named in a word or two over the true answer, and the Storyteller chooses what is told. So is a
    Marionette, whose ability never works. Who else only believes they have their character is the Storyteller's to
    remember: such a player is woken as that character, with no note and no step for the true one. An answer that needs
    no choice is worked out ahead, with dice of its own, and recorded only when it is sent; it waits while anything is
    still to be applied (a kill it may depend on).
    (`Caveats`, `AbilityRunner.previewNight`, `NightHelper.readyStep`)
76. **Who wakes is a guide, not a rule.** A player is greyed out on the night sheet when they're dead (unless their
    ability works on the night they die: the Ravenkeeper, the Sage), when their ability has nothing to do tonight, or
    when it's used up. Characters the mod can't run are assumed to wake if alive. Greyed players can still be woken.
    (`AbilityRunner.wakeTonight`)
77. **The official characters' behaviours are the mod's own reading of their abilities** (`official-behaviours.json`),
    for the three base editions. Choices worth knowing:
    - The Fortune Teller's Red Herring is any token labelled "Red Herring" on the player.
    - The Undertaker wakes only if the player executed today died of it.
    - The Dreamer is shown the true character and a random one of the other alignment from the script.
    - The Sage wakes on the night they die; whether the Demon killed them is the Storyteller's call.
    - The Chambermaid counts the players whose ability was worked out in the grimoire tonight (players woken by hand
      for an ability the mod doesn't run aren't counted).
    - The Flowergirl counts a Demon's raised hand in any of today's votes; the Town Crier any nomination by a Minion.
    - The No Dashii's poison is two "Poisoned" tokens with no end, on the nearest Townsfolk each way round the circle
      (other characters are passed by; a dead Townsfolk still counts). They are suggested as the game starts; at a
      dawn after its Townsfolk neighbours have changed (a character changed, a new No Dashii, the No Dashii drunk or
      sober again) the mod suggests where they go and where they come off, once; when it dies, taking them off.
    - The Imp who chooses themself and dies is followed by one suggestion for each living Minion to become the Imp,
      the Storyteller's choice, and then by telling them. A Scarlet Woman with five or more alive (Travellers not
      counted) takes over instead, and then no other Minion is offered. A Demon who takes over in the night doesn't
      wake to kill until the next night.
    - The Grandmother's grandchild is the player with her "Grandchild" token: one good player (a Townsfolk or an
      Outsider) is suggested for it as the game starts, unless she is drunk, and her answer names whoever has it. Her
      death is suggested when the Demon's kill on them is applied from *To apply*; a death the Storyteller gives by
      hand, an execution or another character's kill doesn't count.
    - The Godfather learns the Outsiders on the first night, and on a later night wakes to kill only if an Outsider
      died during that day (a death in the night doesn't count). Its setup change (one more or one fewer Outsider) is
      left to the Storyteller.
    - A kill that an ability stands in the way of is suggested all the same, with the reason beside it: a token that
      protects (the Monk's against the Demon, the Innkeeper's against any death that night), the Soldier, the Mayor
      (whose death may be someone else's: who is the Storyteller's call), a sober Sailor, the Fool's first death, a Tea
      Lady's good neighbour, and by day the Vizier. The same reasons, and a Devil's Advocate's token, are a warning
      before an execution.
    - The Mayor's win is suggested as night falls, after a day with no execution and exactly three players alive,
      Travellers among them.
    - A Townsfolk who nominates the Virgin is executed on the Storyteller's click: it is the day's execution, and the
      vote on the Virgin isn't counted. Whoever nominates her first spends her ability; a Drunk is no Townsfolk.
    - The Spy's information is the Grimoire itself, shown on their screen (#63).
    - The Sailor: a Townsfolk they chose is suggested first as the drunk one, otherwise the Sailor.
    - The Devil's Advocate's and the Exorcist's tokens are what the mod goes by: while the token lies beside a player
      and its character lives and is sober, the execution is warned of, and the Demon's step is passed over (also
      after the Exorcist dies later that night).
    - The Po chooses up to three after choosing nobody, even if they were drunk then; a night they didn't act at all
      doesn't count as choosing nobody.
    - The Pukka's poison is its "Poisoned" token, with no end: at the Pukka's next choice whoever carries it is
      suggested to die and the token to go. A drunk or poisoned Pukka changes nothing that night.
    - The Shabaloth's two kills are suggested; bringing a dead player back is left to the Storyteller.
    - The Zombuul wakes only after a day on which nobody died. Its first death, while its ability works, comes with a
      suggestion that it lives on: applied, the player stays dead to everyone's eyes, still wakes to kill, and counts as
      alive for the win conditions; executed or killed again, it is dead, and abilities hear of it as of any Demon's
      death (the Mastermind's extra day, the Scarlet Woman taking over, the Evil Twin's "good can't win while both
      twins live").
    - The Minstrel's drunkenness is one token on the Minstrel ("Everyone Is Drunk"): while it lies in the grimoire
      everyone else but the Travellers is drunk. It lasts until dusk on the day after the execution.
    - The Mastermind: playing on is a suggestion made when the Demon is executed and none is left. On the extra day an
      execution (whether or not it kills) is suggested as a win for the other team than the executed player's; with no
      execution, as a win for good.
    - The Courtier's drunkenness is one "Drunk" token for three days from the night it is chosen, not three that count
      down.
    - The Moonchild's, the Sweetheart's and the Barber's steps show only on the night that follows their death, and the
      Storyteller enters the players: nobody is asked.
    - The Mathematician's number is the count of their "Abnormal" tokens in the grimoire, and the Juggler's (on the
      second night) of their "Correct" tokens: the tallies the Storyteller keeps with those tokens. Removing them is
      suggested at dawn.
    - The Witch has no ability once three players or fewer live.
    - The Philosopher becomes the character they choose in the grimoire (their token "Is The Philosopher" says who they
      truly are: #90); the drunkenness of a player who had it already has no end, and is the Storyteller's to remove.
    - The Pit-Hag changes a character, never an alignment. After a change by the Pit-Hag, the Barber or the
      Philosopher, telling the player who they are is the next suggestion.
    - Of the two who swap for the Barber, a Philosopher hands on the Philosopher, not the character they gained; a Drunk
      hands on the character they hold.
    - The Evil Twin's twin is the player the Storyteller enters on the first night (the "Twin" token). While both live
      and the Evil Twin is sober, the Demon's death isn't proposed as a win.
78. **TP takes the Storyteller to the player**, wherever they stand; if they're offline, to their home, else to their
    seat. (`Town.visit`)
79. **In a show, a stand-in takes the player's place, and the player watches as a spectator.** The stand-in is a
    mannequin with their skin; it is what gets struck, beheaded or burnt. The player's game mode is remembered with a
    tag on the player (`ct_gm_<mode>`), which survives leaving and server restarts, and is given back a moment after the
    show ends, when the game is closed, when they are next seated, or when they join the server again. Someone who was
    already a spectator stays one. While it plays, *Recall to the town square* and *Everyone home* leave them watching;
    when it ends they are seated, or sent home if everyone went home meanwhile. If their seat was emptied or given to a
    substitute while it played, they only get their game mode back, where they are, and whoever holds the seat by then
    is seated in it (left where they are if everyone is at home and the seat has a home: whoever takes a seat then is
    sent to its home at once). Other players can't hurt or push the stand-in, and the voting clock at the centre is
    hidden while a show plays. (`Show.toSpectator`, `Show.fromSpectator`, `CircleStage.playerJoined`,
    `CircleStage.ended`, `CircleStage.seenAgain`)
80. **A revival is shown at the player's seat**, with the same *Animation* switch as executions. Reviving someone who is
    alive shows nothing. There is one show at a time: with two about one player (revived, then executed at once) the
    second begins a moment after the first, and only the last one sits them down and brings back the name over their
    seat. (`Controller.revive`, `Revival.play`, `CircleStage.inTurn`, `CircleStage.over`)
81. **Icons are 16×16 pixel art and nothing else.** A screen draws one larger only at a size where every pixel of
    the art covers a whole number of screen pixels, so it never blurs. (`Icons.crispSize`)
82. **A hand-designed icon shows its alignment by its outline:** blue for good, red for evil, near-black for neutral.
    The object inside keeps its own colours. This is the mod's choice, and #65 still holds: a player sees their own
    icon in their own alignment and every guess of their own in the neutral version. The few thin lines drawn as *ink*
    (a wheel's spokes, steam, a pair of scales' chains) take the outline's colour too. (The icons in
    `textures/character`.)
83. **The Drunk is never dealt.** A character that only believes it is a Townsfolk (`believesTownsfolk`: the Drunk)
    is chosen like an Outsider, but nobody is handed its token: one more Townsfolk is dealt,
    and one of the Townsfolk gets its reminder token. That player holds the Townsfolk, is told they are it, and their
    ability is broken (the token is drunk, and so is an "Is The Drunk" placed by hand). The setup counts them as the
    Outsider, and true information (an Undertaker, a Ravenkeeper, a Washerwoman's pair) names them as the Drunk, and
    so does their reveal after the game, however the token got there, on any script or on none. Choosing the Drunk for
    a player who holds a Townsfolk puts the token beside them and takes it from anyone else, also one placed by hand:
    there is one such token at a time (but see #93). (`Dealer`, `Game.makeSecretly`, `Game.characterOf`,
    `TokenWords.effect`, `Controller.assign`)
    - **Nor is the Marionette**: chosen like a Minion, it asks for one more Townsfolk too, and its token goes beside a
      good player next to the Demon. If neither of the Demon's neighbours is one, one of them swaps characters with a
      player who is. (An Outsider chosen instead of that Townsfolk is the one who gets the token.) Before the game
      nobody can be given it as their own character; later a player can become the Marionette outright.
84. **A Fabled or Loric can be taken out again**, also mid-game (announced then), with its reminder tokens.
    (`Game.removeFabled`)
85. **What is placed in the world belongs to the world and to seat numbers.** The circle, each seat's own place, home
    spot and door, and the public places are kept in the world's save folder (`clocktower-town.json`), the same for
    every Storyteller there. Seat 3's home is the home of whoever sits in seat 3: moving or substituting a player
    gives them that seat's home, and its voice group is "Seat 3's home". (`Controller.attachFiles`, `Settings.worldJson`,
    `Town.homeOf`)
86. **Everyone watches a show as a spectator**, with a stand-in in their chair; players at home aren't fetched, but the
    player a show is about is, and watches it alone. The end of the game is everyone's: whoever is at home is brought
    back to their seat for it. The player a show is about has the show's own figure instead. (`CircleStage.inTurn`,
    `CircleStage.endingWatched`)
87. **The end of the game is the Storyteller's to tell**, as in the app. A win (noticed by the mod and confirmed, or
    declared) ends the game and shows nothing: everyone is told the game is over, not who won, and nobody is revealed.
    While something is being shown only the Storyteller knows it: the town learns it, from the chat and from their
    grimoires, as the end of the game begins in the square after it. The Storyteller shows the result, and reveals each
    player with a click (or the rest, one after another), in any order; those clicked before the tokens are over the
    seats are shown in the order of the clicks, as far apart as the rest. Only what they click is shown: a reveal is
    seen at the seat and in the grimoires, never written in the chat, and closing the game reveals nobody more (only the
    Storyteller is reminded of how many were left hidden). The chat says what the app's log says: that the game has
    ended, and which team won, as the result is shown (or when the game is closed): nobody reads it in the chat or in
    their grimoire before the book in the square lies open. Until anything of it has been clicked the Storyteller can
    take the ending back, and the game goes on from the phase it was in (the town hears of neither if it hadn't seen the
    end begin); so who died in the night a game ends in comes out with that first click. A host who starts a new game
    over one that is over closes it first, as its Storyteller would. (`Controller.gameOver`, `Controller.showResult`,
    `Controller.reveal`, `Controller.cancelReveal`, `Controller.endGame`, `Controller.newGame`; `Game.announceResult`,
    `Game.townHasSeen`, `Game.cancelEnding`)
88. **The sky follows the game**, over the people of the game only: night while it is night in the game, and noon by
    day and for the ending. The world's own time isn't touched, so nothing in the world changes with it and nothing is
    left to put right after a crash. The sun waits for the end of an execution shown at dusk. Every night in the game is
    the next one in the sky, so the moon changes. (`Sky`)
89. **The town learns how an execution ends from its show**, and from nothing else first. Until the show gets there,
    what everyone is told, their grimoires (and one they are shown, but for the tokens and characters in it), the lobby,
    the seats in the square, the votes needed, the public tokens, the hands up to speak, the last vote's numbers, the
    day's timer (which stands still), the sky and the homes' voice groups all stay as they were before it, the
    condemned's mark with them: whether they die or are spared, whether night falls or a win waits for the Storyteller,
    it all looks the same. The Storyteller's grimoire has it at once, and they can go on with the night: whom they wake,
    and what they show or tell a player in it, reaches that player as the show ends for them. Whoever joins, leaves or
    changes seats meanwhile does so at once. With no show there is nothing to wait for. The same holds for whoever dies
    of an explosion, or of the pointing after it. (`Game.townWatches`, `Game.townView`, `Stage.outcomeUnseen`,
    `Controller.putBefore`)
90. **Who a player truly is goes by a token beside them, for four characters who hold another's:** the Drunk, the
    Marionette, the Philosopher and the Alchemist. Their *Is the …* token makes them that character for the setup's
    numbers, for true information, for what evil learns of each other and for the reveal ("Philosopher (Dreamer)"). It
    counts only beside a character they can hold (a good one for the Marionette and the Philosopher, a Townsfolk for
    the Drunk, a Minion for the Alchemist): left beside someone who has become something else, it says nothing. A
    Marionette is evil and an Alchemist good: the token takes the player over to that side, quietly, and taking it off
    takes them back. The Drunk and the Marionette don't know: nothing tells them, and their ability never works. Told
    who they are, an evil Marionette is told they are good; a Drunk who has turned evil is told that they are evil.
    Making a player with a good character the Marionette puts the token beside them, as for the Drunk (#83). When the
    game is over, every grimoire shows who they truly were, with the character they held as a smaller icon.
    (`Game.characterOf`, `Game.sideToTell`, `Game.isGivenAsAToken`, `RoleDefinition.isNamedBy`,
    `TokenEffect.MARIONETTE`, `Snapshots.revealed`)
91. **A vote can count for more or less than one** by a token beside the voter: three with the Bureaucrat's *3 Votes*,
    one fewer with the Thief's *Negative Vote*, and with both three fewer; two with the God of Ug's *Hat*. The count
    goes on from what it had come to, on the clock, over the voters' heads and in every grimoire, and can go below
    nothing; until the hand has passed a voter nothing says that theirs is different. The token counts for nothing once
    every player with its character is dead, poisoned or drunk; a Traveller who leaves takes the tokens of their
    character along. An exile is no matter of abilities: there every hand is one vote, and neither the Flowergirl nor
    the Town Crier learns of it; nor does the Flowergirl of a vote that was cancelled. Any token of such a character
    does it, whatever its words, as in the app. (`Game.votesOf`, `Game.runningCount`, `Game.travellerLeaves`,
    `Game.cancelVote`)
92. **A game can have no Demon among its players.** Starting one is a warning, like any other number that is unusual
    (the Atheist's game). *The Demon is dead* is proposed only where there has been one, who died or became someone
    else; and with none, two players left alive are still evil's win. **Lil' Monsta** is in play and nobody's: one more
    Minion is dealt in its place, it has its own line in every night's order, and Minion and Demon info are normally
    skipped. Whoever its *Is The Demon* token lies beside is the Demon: to the abilities that look for one (a Fortune
    Teller, a Slayer), and their death is the Demon's. Two go by the character a player holds, so with a babysitter they
    are the Storyteller's by hand: the Scarlet Woman (who babysits in their place if they die with five or more alive)
    and the Exorcist. Shown *You are* with Lil' Monsta, whoever babysits keeps their own character and their own step of
    the night. (`Featured.dealtInItsPlace`, `Game.nobodys`, `Game.isTheDemon`, `Game.hasLostItsDemon`,
    `NightMessages.tellThemWhoTheyAre`)
93. **The same character twice** is a warning when the game starts, but not one that can be there more often: the
    Village Idiot and Legion; any good or evil character with the Atheist or the Pope. With the Pope a character in play
    is no unusual bluff either, and there can be more than one Drunk, each with a token of their own. A reminder token
    says whose character it belongs to, not whose player: of two Grandmothers, the mod takes the same Grandchild for
    both. With the Atheist or Legion the usual numbers don't hold, so neither ever comes up in a random set: they are
    chosen by hand. (`Bag.canRepeat`, `Bag.shuffle`, `Game.setDemonBluffs`)
94. **Players point at players** for the Boomdandy (who dies), the Fiddler (which of two wins) and Lil' Monsta (who
    babysits), once the Storyteller asks them to, and until they freeze it. By day everyone points, the dead too; for
    Lil' Monsta only the Minions who have been told that they are one, dead ones as well. They may point at anyone, at
    themselves, and at someone dead; for the Fiddler only at the two of the contest. While anyone points nothing else of
    the day or the night goes on. What comes of it is suggested, once it is frozen: with a tie nobody dies of the
    Boomdandy's; a tie, or nobody pointing at either, is evil's win of the Fiddler's; the Minions must all who point
    point at the same player, else the Storyteller chooses. A babysitter who is dead means that good wins, which it
    warns of. There is one babysitter at a time: the *Is The Demon* token put beside one comes off the other. Whoever
    pointed hears who it is. Somebody who comes into the circle meanwhile points too. Once it is frozen it stands,
    though one who pointed leaves; if somebody they pointed at does, they may point again, and whoever has left points
    at nobody any more. The end of the game ends it without a word; taken back, that is still to come. (`Pointing`,
    `Game.startPointing`, `BlastAndPointing`, `PointingHelper`)
95. **The day goes on after a Boomdandy's execution** until the explosion and the pointing after it are done or
    dismissed, though there is no other execution that day. It explodes whether or not it dies of the execution, but not
    if its ability doesn't work, or if it was dead already. Whoever doesn't live through it dies at once, together:
    abilities hear of the deaths once everyone has fallen, so that nobody who dies in it takes the Demon's place. A win
    is looked for once, after all of them: with the Demon among them good wins, also when only two are left, unless an
    ability keeps good from winning (the Evil Twin's, or the Mastermind's extra day). Whoever can't die, or not by day
    (a Vizier), is the Storyteller's to spare. A pointing that is called off before it is frozen is still to come. It
    explodes once a day, though its execution is put right afterwards.
    (`Game.blast`, `GameListener.dayGoesOn`, `BlastAndPointing`)
96. **A vote is secret while an Organ Grinder's ability works**, from the nomination on; the Storyteller may switch it
    for each vote, until the clock starts. The town knows that there was a vote, on whom, and that it is over. It
    doesn't learn how many voted, or who is about to die, before dusk; once one secret vote was counted that day, that
    is so whatever follows. Whoever spends their ghost vote in it knows, and the town at dusk. By their official jinx
    the vote is open when an Alchemist with this ability and the Organ Grinder are both at work. A Butler votes for real
    only if their master's hand is up too, which nobody else could tell; the Flowergirl learns whether the Demon voted
    all the same. (`Game.votesAreSecret`, `TownView.Vote`, `Game.dusk`)
97. **A Wraith's eyes** are its own to open and close, at night, while its ability works. It sees every message of the
    Storyteller's and every answer that passes while they are open, but not what is on a copy of the Grimoire. Killed in
    the night, it isn't to learn of it by its eyes shutting: they do at dawn, as everyone's. Nor is one that may not
    open them to learn by them that whoever did that to it (the Preacher, the Courtier, ...) has died tonight, or that
    the Preacher is drunk or poisoned: they stay shut until everyone knows of the death, or you take the token off by
    hand. Whoever is shown something has one chance in ten of noticing, each for themself, and once a night. By their
    official jinx an Alchemist with this ability has none while a Wraith is in play. (`OpenEyes`,
    `Game.worksAsFarAsTheyKnow`)
98. **What the Preacher takes comes back** when the Preacher dies, or is drunk or poisoned: the *No Ability* token keeps
    a Minion from their ability only while the Preacher's own works. By their official jinxes a **Vizier** who has lost
    theirs to the Preacher or the Courtier still can't die by day; but one who babysits Lil' Monsta dies when executed.
    (`Game.abilityIsBroken`, `PassiveAbilities.safeByDay`)
