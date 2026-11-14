# The grimoire screens

Press **G** (changeable in Controls → Clocktower) to open your grimoire. You need the Clocktower mod installed on
your client. Players without it can still play through chat, but don't get the screens.

Both grimoires show the circle: one seat per player, clockwise from the top, in seating order, sized to fit the
number of players. Each seat shows the player's name at the top. Hover over a seat to see its full text. The bottom of
the right-hand panel shows recent replies and errors.

- **Dead players** are darkened with ☠ before their name, plus a small "v" badge while they still have a ghost vote.
- **The player marked for execution** has a red double outline and a ⚖ badge, and the middle of the circle says so.
- **Votes:** ✋ means a hand is up, ✔ means the clock counted it, "N" marks the nominee. While the clock runs, its golden
  hand moves around the circle in step with the hand in the world, and the middle shows the countdown, then the count.

See [CIRCLE.md](CIRCLE.md) for the circle of cushions in the world and the voting clock.

## Storyteller's grimoire

- **Seats** are coloured by alignment (blue good, red evil) and show the true character, plus the believed character in
  brackets. Awake players have a yellow outline.
- **Reminder tokens** are the chips under each seat:
  - **Drag** a token to another seat to move it.
  - **Right-click** it to make it public (★, shown in everyone's grimoire) or private again.
  - **Shift-click** it to remove it.
- **Night sheet:** at night it's listed top-left. Click a character's line to select that player and open their ability
  prompt. Click *Minion info*, *Demon info* or *Dawn* to do those.
- **Click a seat** to select it. The panel on the right then offers, depending on the phase:
  - character, believed character, alignment
  - wake / put to sleep and *Show card…* (generic info cards)
  - *Their ability tonight* or *Day ability…*
  - *Nominates…* and *Calls exile…* (then click the other player)
  - *Execute*, *Kill* / *Revive*, *Tell…*, *Add token…*
- **Ability prompts:** click players in the circle to choose them (green outline), then *Work it out*. You see:
  - **True information**, with *Send this* or *Tell other…*
  - **Suggestions** (tokens, deaths, …), each with *Apply* or *Dismiss*. Nothing changes until you click.
- **Warnings** (a second nomination of the same player, waking a dead player, …) appear at the top of the panel with
  *Do it anyway* or *Cancel*.
- **Votes:** see the live count, then *Start the clock* (countdown, then the hand goes round), *Count now* or
  *Cancel vote*.
- **The day:** the middle of the circle shows *Discussion* or *Nominations* and the time left. *Start nominations*
  ends the discussion early, *Set time…* changes the time left (`5`, `2:30`, `0` = no limit), and *Dusk: execute …*
  ends the day.
- **The circle:** *Build circle here* puts the circle of cushions where you stand; *Seat everyone* sits every player
  on their cushion.
- **Winning:** *Confirm win* or *Dismiss* when a win condition is met.
- **Setup:** choose a script, add everyone online or a single player, deal characters, pick bluffs, add Fabled and
  Travellers, then start the game. The panel lists the Demon's bluffs and the Fabled in play. *Reload config files*
  rereads the config folder.
- **People:** *Add Traveller…* (any time) asks for an online player, a Traveller character and an alignment.
  *Substitute…* gives a selected player's seat, with its character, to another online player.
- **Executions:** *Execute* or *Execute (survives)*, for abilities that survive an execution.
- **Show grimoire…** writes out the whole grimoire for a selected player (for characters that see it). You can edit
  the text before it's sent as a private message.
- **Declare a winner…** ends the game by hand, for wins the mod can't see.

## Player's grimoire

- **Your seat** shows the character you've been told, in your alignment's colour. Your ability is in the panel.
- **Other seats** show *your* guesses. Click a player to *Guess…* their character or *Add a note…*. Notes are green
  chips you can drag to another player; right-click or shift-click one to remove it. Only you see your guesses and
  notes, not even the Storyteller. They're kept on the server, so they're still there after a reconnect.
- **Public tokens** (★) are the ones the Storyteller has chosen to show everyone.
- **Votes:** when someone is nominated, *Raise my hand* / *Lower my hand*. Once the clock reaches you, your vote is
  locked in.
- **What you've been told:** your character, the cards and information the Storyteller has given you.

## Outside the game

If you aren't in the game, **G** shows the lobby: who is running a game and how far along it is. *Watch this game* lets
you hear its public announcements. If you may host:

- *Start a new game* when none is running.
- *Take over as Storyteller* when the Storyteller is offline.
- *Reload config files*.

## Info cards

When the Storyteller shows you a card ("This is the Demon", "These characters are not in play", …), it appears in the
middle of your screen for a few seconds and is added to *What you've been told*. Without the client mod, cards appear
as an on-screen title instead.
