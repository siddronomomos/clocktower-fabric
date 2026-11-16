# The grimoire screens

Press **G** (changeable in Controls → Clocktower) to open your grimoire. You need the Clocktower mod installed on
your client. Players without it can still play through chat, but don't get the screens.

## The layout

The grimoire looks like one laid out on a table:

- **The circle** fills the screen: one round token per player, clockwise from the top, in seating order, on an oval that
  uses the width of the screen. Each token shows:
  - the character's icon (blue for good, red for evil, silver for guesses);
  - a parchment banner underneath with the player's **face** (from their skin) and name;
  - a coloured rim: the alignment, white when selected, yellow when awake, green when chosen for an ability;
  - a black **shroud** banner hanging over its top when the player is dead, and a small ghost token while they still have their ghost
    vote.
- **The middle** shows the phase, the day's timer, who is marked for execution, the vote count, and the voting clock:
  the short hand points at the nominator, the long hand at the nominee, then goes round while the votes are counted,
  stopping at each player. Each counted voter gets a green number (1, 2, 3 ...).
- **Reminder tokens** lie on the inner side of their seat, each showing its character's icon. Custom tokens are text
  notes under the name.
- **The drawer** on the right holds everything else: prompts, information, the vote, the game's buttons, and the latest
  messages at its bottom. Fold it away with the tab on its edge, or **Tab**. It opens by itself when something needs
  you; while it's folded, a red **!** on the tab says something is waiting, and the latest messages show small in the
  top-right corner.
- **The bar under the circle** has the next step of the game: *Start the game*, *Dawn*, *Start nominations*, *Dusk*,
  *Start the clock*, *Count now*, *Show night deaths*, *Raise my hand*...
- **Hover** anything for its full text: a token shows its character and what the mouse buttons do.

Every button, panel and token picture is a sprite in `assets/clocktower/textures/gui/sprites/`, painted for the mod.
A resource pack can replace them.

See [CIRCLE.md](CIRCLE.md) for the circle of cushions in the world and the voting clock, and [ICONS.md](ICONS.md) for
the icons.

## Storyteller's grimoire

**Mouse, on a player's token:**

| Click | What it does |
|---|---|
| Left | Selects the player (their character and ability show in the drawer). Click again to put them down. |
| Left, on another player | By day, with no vote open: **the selected player nominates this one.** |
| Left, on the top quarter | Puts the shroud on: by day the player dies; at night you first choose how (the "Dead" / "Killed" reminder tokens of the characters in play, or none). On a shroud, takes it off (revives). Hovering shows the shroud faintly first. |
| Right | The player's menu (below). |
| Middle | **Follow** the player: they glow for you, through walls. Again to stop. |

**The menu** has, depending on the phase:

- *Change character…*, *Believes they are…*, *Make good/evil*, *Add reminder token…*
  (the list of characters has tabs: the characters that are dealt in one, the Travellers in another)
- at night: *Wake* / *Put to sleep*, *Their ability tonight*, *Show card…*
- by day: *Day ability…*, *Nominates themselves*, *Calls for an exile…* (then click the Traveller)
- *Execute (dies)*, *Execute (survives)*, *Kill* / *Revive*, *Give back ghost vote*
- *Follow*, *Tell…*, *Show grimoire…* (the whole grimoire as text, editable before it's sent), *Teleport to them*, *Set seat here*,
  *Set home here*, *Substitute…*, *Traveller leaves*, and in setup *Remove from game*
- with Simple Voice Chat on the server: *Join their voice group* and *Let someone into their group…* (see
  [VOICECHAT.md](VOICECHAT.md))

**Reminder tokens:** drag one to another seat to move it; right-click it to make it public (★, shown in everyone's
grimoire) or private again; shift-click it to remove it. The token picker lists the tokens of the characters in play,
then *Other…* for the rest of the script, then *Custom…*.

**The drawer:**

- **Warnings** (a second nomination of the same player, waking a dead player, …) with *Do it anyway* or *Cancel*.
- **Ability prompts:** click players in the circle to choose them (green rim), then *Work it out*. You then see the
  **true information** ("you should say: …", or the true answer and the things that may change it), with *Send this*
  or *Tell other…*, and **suggestions** (tokens, deaths, …), each with *Apply*
  or *Dismiss*. Nothing changes until you click.
- **The vote:** the live count; the clock's buttons are in the bar under the circle.
- **Winning:** *Confirm win* or *Dismiss* when a win condition is met; *Declare a winner…* ends the game by hand.
- **Setup:** choose a script, add everyone online or a single player, deal characters, pick bluffs, add Fabled and
  Travellers. *Reload config files* rereads the config folder.
- **The day:** *Set time…* changes the time left (`5`, `2:30`, `0` = no limit). *Timer name…* changes what the timer
  at the top of the screen is called (blank for the usual *Discussion* / *Nominations*); the name lasts until the
  next part of the day. The drawer lists who died last night, with *Show night deaths again* (see
  [ANIMATIONS.md](ANIMATIONS.md)).
- **Places:** *Everyone home*, *Town square*, *Build circle here*, *Seats on circle* (see [CIRCLE.md](CIRCLE.md)).
- *Announce…*, *Add Traveller…*, *Add Fabled…*, *End the game*. The Demon's bluffs and the Fabled in play are listed.
  *Add Fabled…* lists the Fabled in one tab and the Loric in another.

**Night sheet:** at night it's listed top-left. Click a character's line to select that player and open their ability
prompt. Players who won't wake tonight are greyed, with the reason; **TP** at the start of a line teleports you to that
player (see the night helper in [ABILITIES.md](ABILITIES.md)). **Right-click** a line to tick it off (✔) or back on; working out an ability, sending information, *Tell…*
and Minion/Demon info tick their step off by themselves. The ticks also show in the night row at the top of the screen. Click *Minion info*, *Demon info* or *Dawn* to do those.

**Settings:** the small gear in the bottom-left corner opens the server's settings: the clock's speed, the day's
timers, the clock's look (drawn, or blocks), the execution style, whether executions and revivals are shown
(*Animation*), how and when deaths in the night are shown, and the circle's size and cushions. They're saved to `settings.json` and
apply at once, also to a clock that is counting.

## Player's grimoire

- **Your token** shows the character you've been told, in your alignment's colour. Your ability is in the drawer.
- **Other tokens** show *your* guesses, or a faint "?" when you haven't guessed.
  - **Left-click** a player to guess their character (the Travellers are in a tab of their own).
  - **Right-click** for a menu: *Add reminder token…*, *Guess their character…*, *Clear guess*.
- **Your reminder tokens** show their character's icon; custom ones are text. Drag one to another player; right-click
  or shift-click one to remove it. Only you see your guesses and tokens, not even the Storyteller. They're kept on the
  server, so they're still there after a reconnect.
- **Public tokens** (★) are the ones the Storyteller has chosen to show everyone.
- **Votes:** when someone is nominated, *Raise my hand* / *Lower my hand* in the bar under the circle. Once the clock
  reaches you, your vote is locked in.
- **What you've been told:** your character, the cards and information the Storyteller has given you. New messages open
  the drawer.

Players can't follow others: the glow would show where people are talking privately.

## Outside the game

If you aren't in the game, **G** shows the lobby: who is running a game, how far along it is, and the circle (who sits
where; nothing secret). *Watch this game* lets you hear its public announcements. **Click a player** to follow them:
they glow for you. If you may host:

- *Start a new game* when none is running.
- *Take over as Storyteller* when the Storyteller is offline.
- *Reload config files*.

## At the top of the screen

Outside the grimoire, three rows sit at the top of the screen:

1. **The timer**, a boss bar, only while a timer is running: the day's discussion or nominations (green, then yellow),
   or the voting clock (red, with the votes so far). It is hidden at night, in setup, and when there's no time limit.
   The Storyteller can rename it (*Timer name…*). Players without the client mod see it too.
2. **T : O : M : D**, the setup count for everyone in a game: how many Townsfolk, Outsiders, Minions and Demons a game
   of this many players (Travellers not counted) has. It's the usual count, not the real one: a Baron's extra
   Outsiders are secret. It moves up to the timer's place when no timer runs. Players without the client mod get it
   in the timer's title instead.
3. **The night row**, for the Storyteller at night: one icon per step of tonight's night order, from dusk on the left
   to dawn on the right. Done steps are dimmed with a ✔, the next step has a gold frame, and dead players' steps are
   grey.

**H** hides or shows the timer and count, **J** the night row (change them in Controls → Clocktower, or use
`/clocktower hud` and `/clocktower hud night`). The choice is per person.

## Info cards

When the Storyteller shows you a card ("This is the Demon", "These characters are not in play", …), it appears in the
middle of your screen for a few seconds and is added to *What you've been told*. Without the client mod, cards appear
as an on-screen title instead.
