# The grimoire screens

Press **G** (changeable in Controls → Clocktower) to open your grimoire, and **G** again to close it (**Esc** closes
it too; with a tab's sheet open, Esc closes the sheet first). You need the Clocktower mod installed on your client.
Players without it can still play through chat, but don't get the screens.

## The layout

The grimoire is laid out like the table of the game, and like the online app for it:

- **The table** fills the screen, on a background of its own for each edition (a block of the game, darkened):
  brick red for Trouble Brewing, honey for Bad Moon Rising, purple for Sects & Violets, sea green for anything else;
  the Storyteller can choose another. The pictures and tokens are as large as fit without touching their neighbours,
  for the size of the window and the number of seats. (With a few players in a small window that would put the tokens
  over the middle of the table: there they are smaller, down to half that size, so the phase keeps its line.)
- **Two rings**, as in the app. Outside, each player's **picture**: their face from their skin, in a purple frame
  (greyed when they are dead, dim while they are away; an empty seat shows a cushion), with their **name plate** across
  its outer edge (an empty seat's says "Click to claim" under its name). Further in, over the picture's inner side,
  their **token**: a square tile with the character's icon, the character's name along its bottom, and a frame in the
  alignment's colour (white when picked up, yellow when awake, green when chosen for an ability, gold with a hand up).
  A dead player has a black **shroud** hanging over their token and, once they have used their one vote, a purple
  **vote token** on the shroud: it goes on by itself when they use the vote. The Storyteller's tokens also carry
  their place in each night's order: a gold number on the left for the first night, a purple one on the right for the
  other nights.
- **Reminder tokens** lie on the inner side of their seat, each showing its character's icon. Custom tokens are text
  notes further in still. **To add one**, move the mouse near a player: a faint purple **+** token appears at the
  end of their row of tokens, towards the middle. Click it and choose the token. (It isn't in the Storyteller's menus.)
- **The middle** shows the script, the phase, the day's timer, who is marked for execution, and the voting clock, drawn
  with the same slender hands and gear as the clock in the world: the grey hand points at the nominator, the gold hand
  at the nominee, then goes round while the votes are counted. Each counted voter gets a green number (1, 2, 3 ...),
  what the vote has come to with them; the nominee's token carries a skull, and a raised hand shows as a hand on the
  token's corner.
- **A vote is run from a box under the clock**, as in the app: *Majority is N votes*, who nominated whom, and the hands
  so far. The Storyteller's box has **Countdown** (the clock, after a countdown), **Start** (the clock, at once),
  **Count now** (no clock) and **Cancel vote**. A player's has their two hands: **Down** and **Up**. The box is as wide
  as its words where the tokens leave it the room, and lies clear of them wherever it can. In a window too small for
  that (or at a large GUI scale) the buttons go under the table, whole, and the box keeps its two lines. The space bar
  presses the Storyteller's lit button, and raises or lowers a player's hand. While players **point** (below), the same
  box is for that.
- **In the top left corner:** the Storyteller, as the app shows them: their picture, and a plate with their name.
  **In the top right corner** the **cog** (the game's menu) and, beside it, the latest thing said to you.
- **Whoever is talking has an orange ring round their picture**, and their name in orange, as in the app (with Simple
  Voice Chat: see [VOICECHAT.md](VOICECHAT.md#who-is-talking)). The Storyteller's picture in the corner too.
- **The Storyteller's grimoire marks who is indoors**, with a little house on the outer edge of their picture, as
  they walk in and out: a small grey one while a player is **at home** at night; a gold one with the host's face in
  its window while they are in **someone else's home**; by day a gold one with the place's first letter while they
  are in a public place (a graveyard, a church). Hovering the seat says it in words: *At home*, *Inside Papa's home*,
  *Inside Graveyard*. Nothing is marked where being inside is not private (a home by day, a public place at night),
  and no player's grimoire shows any of it. (See [VOICECHAT.md](VOICECHAT.md) for homes, doors and places.)
- **The tabs' panels lie over the table**, as in the app, instead of pushing it aside: a left panel is a box beside its
  tab, as tall as what is in it; the right ones are parchment sheets with a red strip down their side. (Only INFO keeps
  room of its own.)
- **Down the left edge**, three tabs:
  - **TEXT**: everything that has been said to you.
  - **NPCS**: the Fabled and Loric in play, as tokens. Hover one to read it. The Storyteller's has a **+** to add
    one, and a click on one offers *Remove from the game* (and by day, on the Ferryman, *Give back every ghost vote*
    once a dead player has spent theirs; and on the Fiddler, *Start pointing…*).
  - **BLUFFS**: three character tokens that **only you see**. The Storyteller's are the Demon's bluffs, which are
    **never chosen for you**: click each place to choose one. A player's are their own notes (characters they were
    shown as not in play, or mean to claim). The tab opens by itself for the Demon.
- **A list that goes on below what is shown says so**, in the same small words everywhere: *▼ scroll for more* (the
  INFO panel, the town's list, the editions, and the boxes of characters and tokens to choose from).
- **Down the right edge:**
  - **INFO**, only when it has something: what needs doing now (warnings, prompts, information to send, suggestions),
    and the selected player. It opens by itself when something needs you; closed, a red **!** says something waits.
    **Tab** opens and closes it.
  - **CHARACTERS**: the script, by type (each type's name down the red strip). Hover a character for its ability.
  - **FIRST NIGHT** and **OTHER NIGHTS**: the order the script's characters wake in. One click shows the order, a
    second also what to do at each step, a third closes it. In the Storyteller's grimoire the characters in play have
    a dot on the red strip and their players' names under them, and on the night itself this is the **night
    helper**: done steps are ticked, players who won't wake are greyed with the reason, and clicking a line gives
    *Message…*, *Their ability tonight*, *Teleport to them* and *Done* (*Not done yet* on a step that is done).
- **In the bottom right corner:** the phase, how many are alive, and how many votes there are.
- **The bar under the table** has the next step of the game: *Dawn*, *Start nominations*, *Dusk*, *Show night deaths*...
  The one that comes next stands out: by day the night's deaths while they are still to be shown, then *Start
  nominations* while the town is talking, then *Dusk* (after a Boomdandy's execution *Explode…* and *Start pointing*
  come before it).
- **Hover** anything for its full text: a token shows its character, the reminders there was no room for beside it, and
  what the mouse buttons do.

Every button, panel and token picture is a sprite in `assets/clocktower/textures/gui/sprites/`, painted for the mod.
A resource pack can replace them.

See [CIRCLE.md](CIRCLE.md) for the circle of cushions in the world and the voting clock, and [ICONS.md](ICONS.md) for
the icons.

## Storyteller's grimoire

**Mouse, on a player's token:**

| Click | What it does |
|---|---|
| Left | Picks the player up and opens their short menu in the middle of the table. By day: *Change character…*, *Make evil* (or *Make good*) and, with no vote open, *Nominates themselves*. At night: *Message…*, *Change character…*, *Make evil* (or *Make good*), and *Show the Grimoire…* for a player whose character looks at it. They are the same things, by the same names, as on the right-click menu. A dead player also has *Mark ghost vote used* / *Give back ghost vote*. Click the table to put them down. |
| Left, on another player | By day, with no vote and no *Day ability…* open: **the player you picked up nominates this one** (the others carry a pointing hand while someone is picked up). It counts wherever on their token or name you click, also where the picked-up player's menu lies over them; the menu moves out of the players' way when it can. |
| Left, while an ability waits for players (the night helper's step, or *Day ability…*) | **Picks the player for it** (green rim), or unpicks them. It counts wherever on their token or name you click, so nobody is shrouded by mistake; once enough are picked, a click on anyone else does nothing. To kill or revive someone meanwhile, use the right-click menu. |
| Left, on the top quarter | Puts the shroud on: by day the player dies; at night you first choose how (the "Dead" / "Killed" reminder tokens of the characters in play, or none; a "Died Today" only notes a death by day, so it isn't among them). On a shroud, takes it off (revives). Hovering shows the shroud faintly first. |
| **Shift** + left, on the top quarter | The same, **silently**: no death or revival show, and nothing said to the town (at night, not one of "last night's deaths" either). For putting the grimoire right. Shroud off and on again this way gives a dead player their ghost vote back. |
| Left, on the middle of a dead player's shroud | Puts the vote token on (their ghost vote is spent), or takes it off (they have it back). Hovering shows the token faintly first. |
| Right | Everything else about the player (below). |
| Middle | **Follow** the player: they glow for you, through walls. Again to stop. |

**The right-click menu** has, depending on what the game takes just then:

- until the game is over: *Change character…*, *Make good/evil*
  (the list of characters has tabs: the characters that are dealt in one, the Travellers in another)
- at night: *Wake* / *Put to sleep*, *Their ability tonight*
- by night or day: *Message…*, to show or tell the player something (see below)
- by day: *Day ability…*, and *Mark for execution* / *Clear the mark* (the count of a vote marks by the rules; this is
  for when you decide otherwise)
- by day with no vote open: *Nominates themselves*, *Execute (dies)*, *Execute (survives)*, and with a Traveller in the
  circle *Calls for an exile…* (then click the Traveller, anywhere on their token); on the Boomdandy, *Start pointing*
- by night or day: *Kill* / *Revive*, and for a dead player *Mark ghost vote used* / *Give back ghost vote*
- *Follow*, *Tell…*, *Teleport to them*, *Town: seats, homes, doors…* (the Town screen, below), *Substitute…*, and in
  setup *Remove from game*. (*Substitute…* and *Add Traveller…* offer whoever is online and not in the game, to click;
  *Someone else…* takes a name.)
- for a Traveller, by night or day: *Traveller leaves* (not while the open vote is on them, or was called by them)
- an **empty seat** has only what can be done with one: *Seat a player here…* and the Town screen, and in setup *Change
  character…* and *Remove from game*
- **Show the Grimoire…**, at night: only for a player whose character looks at the Grimoire (the **Spy**, the
  **Widow**, an **Apprentice**, who may have the ability of one); nobody else has it. See below.
- with Simple Voice Chat on the server: *Join their voice group* and *Let someone into their group…* (see
  [VOICECHAT.md](VOICECHAT.md))

**A death in the night is yours alone until dawn.** Your grimoire has it at once. The town's grimoires, the seat in
the world, the count of the living and the votes needed stay as they were at nightfall; at dawn everyone learns who
died, and who came back to life, and their shows play one after another. (A silent change puts every grimoire right
at once: it was never the night's doing.)

**How an execution ends is yours alone until its show gets there.** Your grimoire has it at once, and at dusk you can go
on with the night. Everything the players see waits for the blow, nightfall too. What you show or tell one of them in
that night waits for the end of the show.

**A secret vote.** While an **Organ Grinder**'s ability works, a vote for an execution is secret by itself: at the end
of the box's first line *Secret* is ticked. A click switches it, for this vote, until you start the clock; every hand
comes down then, and everyone is told. Your grimoire shows the hands and the count as ever. The town has neither, in no
grimoire, in the chat, in the square or by a sound: each player learns only of their own hand. From the start of the
clock to its end their screen is dark, with their own hand on it. Whom the vote marked is yours alone until dusk (*Ann
is marked for execution (secret)*), and so is a ghost vote spent in it, which its player knows of. An exile is never
secret. A Butler's hand counts only with their master's up: your line in the chat says so when it doesn't.

**An explosion.** With a **Boomdandy** marked, dusk executes them, but the day goes on: the button under the table says
*Explode…* and opens the INFO panel. **Click who lives**, the Demon being picked already (if there is just one); whoever
would die has the shroud on them, faintly, and the panel names them, with whatever would normally keep one of them alive
(*Fay: Sailor*). *Explode* turns red once three are picked, and sets it off when the execution has been seen. (Anything
else than three, or a death something stands in the way of, is a warning; it goes when you change who lives.) With three
or fewer alive nobody else dies. Then *Start pointing* is next. *Dismiss* leaves either out, and *Dusk* asks first while
one is still to come. The day's timer is gone by then; *Set timer…* gives the town a time to talk, if you want one.

**Players pointing at players.** For three characters the others decide by pointing, all at once:

| Whose | Start it with | Who points, at whom | What comes of it |
|---|---|---|---|
| The **Boomdandy**, by day after the explosion | *Start pointing* under the table | Everyone, the dead too, at anyone | Whoever has the most fingers on them dies: *Ann dies*. With a tie, nobody |
| The **Fiddler**, by day | *Start pointing…* in the NPCS tab or the cog's menu; click the two, the Demon being picked already (if there is just one) | Everyone, at one of the two | The one with more wins it for their side: *Good won* or *Evil won*. A tie is evil's |
| **Lil' Monsta**, each night | *Start pointing* at its step | The Minions, at anyone, themselves too | When they agree, *Ann babysits*; else *Choose…* yourself |

It is run from the box in the middle: what they decide, how many point so far, and three buttons that stay in their
places. **Countdown** counts ten seconds down, for everyone who points to hear; **Freeze** ends it at once. Then nobody
can change their mind: the first button says what comes of it, *Point again* lets them go on (so does somebody they
point at leaving the game), and *Close* leaves it at that. (*Cancel*, before it is frozen, only calls it off: you can
start it again.) On every token is whom that player points at, and on whoever is pointed at, how many do. Meanwhile
there is no nominating, no execution, no dusk and no dawn. The Minions point on their own screens and nobody else learns
of it; once it is over they are told who babysits, and to close their eyes. Should you choose somebody else that night,
they are told again.

**A Wraith opens its eyes itself**, so its step of the night is greyed (*on their own*). While they are open or half
open, your grimoire has an eye on its token, and it sees what you show the others, and what they answer. Each player who
is shown something has one chance in ten of noticing, and you read it when one does: *[to Ann] You notice that Kat's
eyes are open.* When its ability doesn't work it is told, once a night, *You may not open your eyes.* (As night falls,
only once the tokens that lasted until then are off.)

**Keys** (while no text box is being typed in), the app's: **N** moves between day and night (dusk and dawn, with no
vote open, nobody pointing and no win waiting for you); **C** opens or closes the character sheet, **O** the night
order; **Q** opens the settings; **R** calls everyone back to the town square, once the circle is built; **Z** sets the
day's timer; **Tab** opens or closes the INFO panel; **3** opens the **Town** screen (where the app has its rules);
before the game, **1**, **2**, **4** and **5** are the setup screens (below; **4** works all game). The cog's menu shows
each row's key.

**Setting up** is done as in the app, from the bar under the table or with the keys:

- **1, Seats.** *Add seat* adds an empty seat; anyone on the server can take an empty seat by clicking it in their own
  grimoire ("Click to claim"), so players join at will. Drag a seat onto another to move it there; the cross on its
  name plate removes it; *Shuffle* mixes the seats up; *Clear empty* and *Clear all* remove the empty seats, or all of
  them. An empty seat is called by its place in the circle (*Seat 3* is the third). The game can't start round an
  empty seat.
  - **An empty circle says how to fill it**, in its middle: *Same players again (7)* seats whoever played the game
    before this one, as they sat (so everyone keeps their home); *Add everyone online*; or *Add seat*. (*Add
    player…*, one at a time, is in the cog's menu.)
- **2, Edition.** The scripts this server has, each with the tables it can be played on. Click a script to choose it
  with its own table, or a table to choose that script on that table.
- **3, Town.** Where the circle is built, and the homes and doors are set (the Town screen, below). Once for a world.
- **4, Fabled and Loric.** Tokens to pick from, the Fabled in one tab and the Loric in another.
- **5, Characters.** A box over the table, as the app's: the script's characters in rows for each type, with how many
  are chosen and how many a game of this size has ("3 / 5") beside them; a chosen one glows in its team's colour.
  A chosen character that changes the numbers changes them there too (with the Baron: two more Outsiders, two fewer
  Townsfolk). *Pass out N characters* deals the chosen ones to the players at random, *Shuffle* chooses a random set
  of the right numbers (never the Atheist or Legion, with whom the numbers are yours to choose), *Sort* puts each row
  in the order of the alphabet, *Clear* chooses none. Nobody is told anything yet.
  (The other boxes, the edition and the pickers, also open over the table; a click beside a box closes it.)
  - **The Drunk** is chosen like any Outsider, but **nobody is dealt it**: with it chosen, the Townsfolk row asks for
    one more. That Townsfolk is dealt in its place, and one of the Townsfolk gets the Drunk's **reminder token**: they
    are the Drunk, and are told they are the Townsfolk they hold. Drag the token to another Townsfolk if you would
    rather; choosing the Drunk for a player in *Change character…* puts the token beside their Townsfolk too, and
    takes it from whoever had it.
  - **The Marionette** is the same among the Minions: one more Townsfolk (or an Outsider, if you choose one instead),
    and its token goes beside a good player next to the Demon.
  - **Lil' Monsta** isn't dealt either: the Minion row asks for one more. It is in play all the same, with a line of its
    own in the night's order (a click on that line can take it out of the game again).
  - **The same character more than once:** a click on the Village Idiot or on Legion adds one more (**×2**), and a
    right-click takes one away. With the Atheist chosen, or the Pope in the game, so it is with any character.
  - **The Demon's bluffs are yours to choose** (BLUFFS tab, or *Demon bluffs…* in the cog): dealing never picks them.
    The list has the characters that aren't in play; those in play are kept apart, in a tab of their own, and choosing
    one is a warning. The Drunk is in play once its token is beside someone, and so is the Townsfolk they hold; so is
    any character a player only believes they are.
- Change any token by clicking it, as much as you like (that is the Gardener's way: you assign the characters). Then
  **Send characters**: everyone learns their character (a *You are* card on their screen, and a line in their chat)
  and the first night begins. What is unusual is said first, with *Do it anyway* or *Cancel*: the wrong number of a
  type, or no circle built in this world (nobody would be seated).

**The cog's menu** has three pages, as the app's, with tabs along its bottom: **New game** (the setup screens with their
keys, *Choose script…*, *Add everyone online*, *Add player…*, *Deal characters*, *Demon bluffs…*, *Add Traveller…*,
**Reveal Grimoire**, *Close the game*), **During game** (*Go to the night* / *Go to the day*, the character and night
order sheets; on the first night *Give Minion info*, *Give Demon info* and *Demon bluffs…*; at night *Night order to
chat*; by day *Set timer…*, *Timer name…*, *Start pointing…* with the Fiddler in the game, *Give back every ghost vote*
with the Ferryman in it (once a dead player has spent theirs) and, when someone died or came back in the night, *Show
night deaths again* (or *Show the revival again*); *Announce…*, *Recall to the town square*, *Everyone home*, *Seats on
circle*) and **Server** (*Settings…*, *Reload config files*, *Leave my voice group*). It opens on New game before the
game and on During game after; the page you pick is kept until the phase changes.

**The Town screen** (key **3**, or the cog) is where everything that is placed in the world is set, in one list:

- the **circle** (*Build circle here*: its middle is where you stand);
- for each seat, by its number: **its place** (when it should sit somewhere other than on the circle), its player's
  **home spot** (where *Everyone home* sends them, looking the way you looked when you set it) and that home's
  **door** (see [VOICECHAT.md](VOICECHAT.md));
- the **places** with a door of their own (a graveyard, a church...): *Add place here…*, *Door here*, *Remove*;
- **Show the doors**, which marks every door in the world for ten seconds.

Stand at the spot, open the screen, press its button: the spot is set and the screen closes, so you can walk on to the
next. A home spot keeps the way you are looking, for whoever is sent there: look into the room, or at the door, not at
a wall. A door takes the way you are looking as the side the house is on, and is as wide as its doorway (a double door
is one door). A green button shows where a spot is (hovering it also says which way a home spot looks); the **×**
beside it clears it. *More seats* shows more seat numbers, so a town can be laid out for more players than are seated.
**All of this is kept with the world** (in its save folder), not with the Storyteller: it is set once, and is the same
for every Storyteller who runs a game there. See [CIRCLE.md](CIRCLE.md).

**Showing the Grimoire** (the Spy, the Widow). The player gets **a copy** of it: every seat's character, alignment and
reminder tokens and the Demon's bluffs, as they are at that moment. It opens on their screen at once, and stays as you
sent it whatever you change afterwards. *Show*, in the night helper, sends it as it is. *Other…* there, and *Show the
Grimoire…* in the player's menu, open the copy for you to change first:

- click a player for another character; right-click them for *No character*, *Make evil* / *Make good* and their
  reminder tokens. Tokens are added and dragged as in your own grimoire; a right-click or a Shift-click takes one off.
- the Demon's bluffs are in the panel: click one for another, right-click it to take it out, or *Take the bluffs out*.
- **in gold, what may keep them from seeing all of it**: they are poisoned or drunk, or a Magician or a Poppy Grower is
  at work. With a Magician, one button takes out the Demon's and the Magician's characters, with nothing left to tell
  the two apart. Nothing is changed for you.
- *Show it to …* sends it; *Start again* goes back to the Grimoire as it is; *Cancel* sends nothing.

Only the copy changes: your own grimoire, and the game, stay as they are.

**The end of the game is the grimoire's reveal**, and works as it does in the app.

**Reveal Grimoire** (the cog's menu) warns that it ends the game, and asks **who won**: *Good won*, *Evil won*, or
*Cancel*. (A win the mod noticed asks the same with *Confirm win*.) Then, in everyone's grimoire:

- the phase is **Grimoire reveal**, the table darkens, and the tabs down both edges are away;
- **every token lies face down**, yours too: a token's back, with the mod's mark on it;
- in the world everyone watches as a spectator, the grimoire comes up in the middle of the circle as a great book and
  opens, and a token flies out of it to lie face down over every chair (see [ANIMATIONS.md](ANIMATIONS.md)).

If something is being shown (an execution, last night's deaths), only your own grimoire turns to the reveal at once. The
square, the chat and everyone else's grimoire wait until the last of it ends, so that nobody learns that the game is over
while they watch; and what you click of the reveal meanwhile waits with them.

Nothing has been shown yet. In the middle of your table is the reveal's box, as the app has it: *Reveal the game
result and each player by clicking on their token. You can mouse over the token to peek at their character.* with its
three buttons:

- **Click a token** to turn it over for everyone: in their grimoires, and at the seat, where the player's figure gets
  up and acts their character out, and then shows its side. It turns over in the grimoires at the moment it does over
  the seat: half a second after your click, when the reveal's light lands there. Clicked while the tokens are still on
  their way to the chairs, the players are shown once theirs is there, in the order you clicked them, two and a half
  seconds apart. Your mouse over a token that is still face down shows you (only you) what it is;
- **Game result** shows everyone who won: **GOOD** in blue or **EVIL** in orange-red, in great letters, with **HAS
  WON!** under it, in the middle of every table, across every screen and over the circle with rockets (and in the
  chat). It waits for the book there to lie open, and nobody reads it anywhere before that; only your own table has it
  at once. The reveal's box makes room for it: it is its row of buttons from then on, under the winner's name. Whoever
  has been revealed takes it as a winner or a loser does, and so does whoever is revealed afterwards;
- **Remaining players** turns over all the rest, one after another round the circle, in the grimoires as in the
  square, once every token lies over its chair, and after whoever you clicked before and still waits: a token every two
  and a half seconds, so that each player's moment at their seat is seen (the app turns one a second). When everyone
  has been shown, and who won, they all take a bow and the book shuts;
- the third button is **Cancel** until you click a token, *Game result* or *Remaining players*: it **takes the
  ending back** (a wrong click), and the game goes on from where it was (if the reveal was still waiting for an
  execution, nobody else learns that it was over). From then on it is **Close**, which closes the game. It asks first
  while anything is still hidden. (In the app Close only ends the reveal and leaves the tokens on the table for the
  next game; here a game that is closed is cleared away.)

A button that has done its work stays where it was, greyed. Where the tokens leave no room for the box in the middle
of the table (a small window, a crowded table, or the winner's name in the way), its three buttons are in the bar
under the table instead.

**Only what you click is shown.** Nobody's character is ever written in the chat: a reveal is seen at the seat and in
the grimoires. Closing the game reveals nobody more: whoever you didn't click stays hidden for good, and you alone are
reminded of how many that was. What the chat does say is what the app's log says: *The game has ended.*, and, as the
result is shown (or when you close the game without having shown it), *The Good team has won!* or *The Evil team has
won!*

*Close the game* in the cog's menu closes a game that is being played, with no winner and no reveal; it asks first.

**The day has no timer of its own.** Discussion begins untimed; *Set timer…* (key **Z**; `5`, `2:30`, `0` = no limit)
starts one when you want one, and *Start nominations* opens nominations. A discussion timer that runs out opens them by
itself (a bell rings, and everyone is called to their seat); when the nominations' time is up only the bell rings. What
is left of a day after a Boomdandy's execution has no time limit either until you set one (*Time left 2:59*), and then
too only the bell rings.

**Reminder tokens:** drag one to another seat to move it; right-click it to make it public (★, shown in everyone's
grimoire) or private again; shift-click it to remove it. The token picker lists the tokens of the characters in play,
then *Other…* for the rest of the script, then *Custom…*.

**The INFO panel** (right edge):

- **Warnings** (a second nomination of the same player, waking a dead player, executing a player who wouldn't normally
  die of it, …) with *Do it anyway* or *Cancel*. Only the last one waits. It goes with *Cancel*, with the next thing you
  do that could bring one, once you pick other players, or when you dismiss something the mod suggested.
- **At night, the night helper** (below).
- **By day, an ability a player announces** (*Day ability…* in their menu): click the players they choose in the circle
  (green rim), then *Work it out*. A true answer comes with *Send* or *Other…*; anything it would change is under
  **To apply** (tokens, deaths, …), each with *Apply* or *Dismiss*. Nothing changes until you click.
- **Winning:** *Confirm win* or *Dismiss* when a win condition is met. Dawn and dusk wait for your answer.
- **The selected player:** their character and ability, "Not told yet" with *Tell them who they are*, *Lower their
  hand*, and each of their tokens with *Make public* / *Remove*.

**The night helper** is the INFO panel at night. It takes you through the night a step at a time, and the next thing
to do is its first button. A warning, or a win to confirm, comes before it: while one waits, the helper has no first
button. It names players and answers; it doesn't explain what a character does. Nothing is told to a player, and
nothing changes in your grimoire, unless you press a button for it.

- **On top, the step it is on**: the first of tonight's order that isn't done and wakes tonight. When that step is
  done it is on the next by itself.
  - **Someone who learns something without choosing** (an Empath, a Washerwoman, an Undertaker): their true answer is
    there already, written large: a number, *Yes* or *No*, or the players and characters to show. *Send* shows it to
    them as a night card and their step is done; *Other…* opens the message with that answer on it, to change
    before you send it (or to show something else altogether).
  - **Someone who chooses** (a Poisoner, a Fortune Teller, the Demon): *Ask* shows them a *Make a choice* card. The
    players they answer with are taken as their choice and worked out at once. Or click the players in the circle
    yourself (they said it aloud) and press *Work it out*. What they learn is then there to *Send*; what it does is
    under **To apply**, each with *Apply* or *Dismiss*. Until they answer, the step says *Asked*, with *Ask again*,
    whichever card asked them (*Use your ability?*, *Make a choice*).
  - **A wrong click is easy to put right.** While the answer still waits, open *Their ability tonight* (in the
    player's menu): the choice is there again. Click the right players, or *Ask* again, and *Work it out*: the new
    answer takes the place of the old one. Until then the old answer is out of sight and can't be sent; click their
    line in the list below to get it back. A choice with nothing to tell (a Poisoner's, a Monk's, a Professor's) can be
    worked out again the same way: what the first one left under **To apply** goes. Once you have applied or
    dismissed some of it, or told them, it says that they have acted already and waits for *Do it anyway*; what you
    applied stays.
    For someone who doesn't choose, *Their ability tonight* works their answer out afresh, after you have changed
    something it depends on.
  - **Someone who chooses a character** (a Gambler, a Courtier, a Pit-Hag): the same, and their answer needs the
    character on it too. To enter it yourself, *Character…* picks it.
  - **A choice nobody is asked for tonight** (who a dead Moonchild chose by day, who the Sweetheart makes drunk, the
    Evil Twin's twin, the two the Demon picked for the Barber): it says *Pick 1* and has no *Ask*. Click the players
    and press *Work it out*, or *Nobody*.
  - **The Spy**: *The Grimoire*. *Show* opens it on their screen, and *Other…* opens the copy, to change first (see
    above). With anything in gold over it, neither is the first button: it takes a click.
  - **A character you run by hand** (the mod has no behaviour for it): *Message…* and *Done*, and no first button: the
    mod can't know what comes next. The Widow's step also has *Show* and *Other…* for the Grimoire, until she has been
    shown it.
  - **A player whose character you changed without telling them** is woken as the one they believe they are. Who
    they really are is yours to remember. Once a *You are* card tells them, their new character's step comes in its
    own place in the night.
  - **Minion info, Demon info**: *Give*. They get it in one message (*This is the Demon* and *The other Minions*;
    *These are your Minions* and *These characters are not in play*; Legion are shown each other), and as a line in
    their chat. *Other…* opens that message first, for you to change. With nobody to tell there is only *Skip*.
    In gold is whoever makes it different tonight: a Magician at work is shown to both sides (*With Dan (Magician)*);
    a Marionette is told nothing and left out, and the Demon gets a card for them (*And Bob (Marionette)*), as for a
    Lunatic, but not with that Magician about (*Without Bob (Marionette)*); a Minion of the good team, or one who hasn't
    been told what they are, isn't told (*Not Eve (not told yet)*). With fewer than three bluffs chosen, or with a Poppy
    Grower, Tor or Lil' Monsta, it says so first and waits for *Do it anyway*.
  - **Someone who says yes or no** (the Organ Grinder: *Drunk until dusk?*): *Ask* shows them the question, and their
    *Yes* or *No* is taken as it; or press *Yes* or *No* yourself.
  - **Lil' Monsta** has a step and no player: the Minions wake for it. *Start pointing* has them point at who babysits
    (above), and with *Choose…* you click the player yourself (for a dead one it asks first: good wins then); its *Is
    The Demon* token goes beside them, and off whoever had it, and *Done* is the first button from then on. Showing them
    who they are is then under **To apply**. *Message…* is to the Minions. With a Magician or a Poppy Grower at work,
    who is named in gold, neither is the first button.
  - *Go to them* takes you to the player; *Skip* ticks the step off with nothing told.
- **In gold, what may change it**, in a few words: *Poisoned (Poisoner)*, *Drunk*, *Marionette*, *Vortox*, *Spy*,
  *Recluse*, *Legion*. The answer shown is always the true one; what you tell them is yours to decide.
- **To apply** comes first in the panel: the answer of a later step may depend on it (who the Demon killed), so that
  answer isn't worked out until you have applied or dismissed what waits.
  - A line that begins *Or …* is another way of the one before it (the Sailor is drunk, *or* the player they chose;
    the Fool dies, *or* their token says their one time is spent): applying one takes the others away.
  - *Kill P3 (Soldier!)*: something stands in the way of that death, named in a word. It is still yours to apply or
    dismiss.
  - *Show P4: …* shows that player a night card (the Demon, who the Exorcist is); *Tell P3 who they are* is the
    "You are" card after their character was changed.
- **Under it, the whole night**, a line a step: done (✔), the one it is on (▶), and greyed with the reason whoever
  won't wake (*dead*, *not tonight*, *used up*). Click any line to turn to that step, in any order; a step you turn
  back to keeps its tick.
- **The space bar** presses the first button (while players point, the lit one in the middle): *Apply* while something
  waits under **To apply**, otherwise the step's own (*Send*, *Show*, *Ask*, *Work it out*, *Give*), or, when the helper
  is on no step, the *Send* (or *Show*) of the first answer still waiting, in seat order. A choice that is yours to
  enter has no first button until you have clicked the players. Once pressed, it does nothing more until your grimoire
  has the server's answer, or a second has passed: pressed twice, it sends once. In the box in the middle, and where *Do
  it anyway* has just come up, a button takes no press for half a second after its words have changed, by the key or by
  a click.
- **The space bar never ends the game, and a warning or a win stops it.** While what waits to be applied would end it
  (*Evil wins: The Saint was executed*, or what a contest has come to), and while a warning or a win to confirm waits,
  the space bar does nothing: click *Apply* or *Dismiss*, *Do it anyway* or *Cancel*, *Confirm win* or *Dismiss*
  yourself.

**The night order in chat.** The same order comes in your chat when a night begins (and again with *Night order to
chat*), for when you are walking the town and not in your grimoire: a line for each step, with **[TP]**, **[Message]**
and **[Done]**, and **[Give]** for *Minion info* and *Demon info*, with what is different in them. The ticks also show
in the night row at the top of the screen.

**A message** (*Message…* in a player's menu, or **[Message]** in the chat) is what you show a player you have woken:
one card or several, sent together. From the top down:

- **Whom it wakes.** The sign beside their name sends it to more players: click them at the table, or *Everyone*. Each
  gets the same message, and none of them is told of the others. What was filled in for one player is filled in anew
  for the next.
- **What is in it so far**: each card, then what is on it, in order. Click a box to take it out (a card goes with all
  that is on it); the bin empties it.
- In gold, what may change what they are told, and under it what the night sheet says to do with that character tonight.
- **Signs to show**: *Got it*, *Yes*, *No*, *Good*, *Evil*, a number from *Zero* to *Five*; and *Player* (then click one
  at the table), *Character* and *Custom* to add one of those. The Shugenja also has *Clockwise* and *Anticlockwise*,
  and the General *Neutral*. What you pick goes on the last card.
- In orange, **what only their character is shown**: *The Grimoire…* (the Spy, the Widow), and the cards a script gives
  a character of its own (see [SCRIPTS.md](SCRIPTS.md)).
- **The cards.** Picking one puts it in the message and greys it; picked again, it is taken out. Some fill in what your
  grimoire knows:
  - *Use your ability?*, *Make a choice*: the card alone.
  - *These characters are not in play*: the Demon's bluffs, once you have chosen them.
  - *This is the Demon*, for a Minion or an evil Traveller, and *These are your Minions*, for the Demon: the same
    players as at Minion and Demon info.
  - *You are*: that player's alignment and character.
  - *This player is*: asks for a player, then a character. *This character selected you*: asks for a character.
- **What has passed between you tonight.** The wheel scrolls it; a Grimoire you sent opens again.

*Send* shows it to them, and wakes them if they weren't awake. It stays on your screen until it has been taken: if
something in it can't be sent, the reason is said over the buttons and nothing is lost. By day a message wakes nobody.
Whoever is away gets it when they are back, and whoever is watching a show once that is over: you are told so.
Player boxes are red or blue by their alignment in your grimoire (the player you send it to sees them all alike).

**On the player's side** it opens on their screen: all of tonight's cards in a row, oldest first, with what is on each
under it and their own answers between. What is new is in full colour. Under the row is their answer, put together from
the same signs, with the same way to pick a player at the table. A script may give a character answers of its own: they
are in orange over the signs. Their answer comes to your chat with **[Message]** and **[TP]**, and is kept with what
they have been told.

- If they are in the middle of something (choosing, typing, their inventory, a show), it opens once they are back.
- They close it when they like, and can bring it back until morning with *Night cards* in their grimoire (*Cards*, for
  what they are sent by day).
- When day comes the night's cards are gone, and the Grimoire with them.

**Changes are quiet.** Changing a player's character or alignment in your grimoire tells them nothing: their own
screen goes on showing what they knew, and your grimoire says "Not told yet". They learn of it when you send them a
*You are* card (with the character, or *Good* / *Evil*), or press *Tell them who they are*.

**Raised hands.** Everyone in a game carries three items: a **hand** (raises or lowers their hand: to speak, or to vote
while a vote is open; while players point by day it points at whoever they look at), the **grimoire** (opens it, like G)
and a **bell** (pings another player or you: "… wants to talk to you"). A hand raised to speak shows over the seat by
day, and by day or night gets a gold ring in your grimoire and a line in your chat with **[TP]**; it comes down when you
lower it, when a vote opens, or at dusk. You carry the grimoire item. The items are given when the game starts (and at
once to whoever joins later: a Traveller, a substitute, someone taking an empty seat), never replace anything a player
carries, and are taken back when it ends or when someone leaves it (from someone who wasn't on the server then, when
they come back). They can't be thrown away: one that is dropped comes straight back to the hand.

**Settings:** *Settings…* in the cog's menu (key **Q**) opens the server's settings: the clock's speed, the day's
timers, the clock's look (drawn, or blocks), the execution style, whether executions, explosions and revivals are shown
(*Animation*), how and when deaths in the night are shown, and the circle's size and cushions (their colours are
picked from the sixteen dyes: click to go through them). They're saved to `settings.json` and apply at once, also to a
clock that is counting. If a box holds a wrong number, *Save* saves nothing and the screen stays open as you left it:
each wrong box is red, with the numbers it takes under its label. An empty box leaves its setting as it is. What you
have typed stays when the window changes size.

## Player's grimoire

- **Your token** shows the character you've been told, in your alignment's colour. Your ability is in the INFO panel.
- **Other tokens** show *your* guesses, or a faint "?" when you haven't guessed. A guess has no side's colour, unless it
  came with a copy of the Grimoire.
  - **Left-click** a player to guess their character (the Travellers are in a tab of their own).
  - **Right-click** for a menu: *Guess their character…*, *Clear guess*, *Add a reminder token…*.
  - **The faint purple + beside a player** adds one of your own reminder tokens there.
- **Your reminder tokens** show their character's icon; custom ones are text. Drag one to another player; right-click
  or shift-click one to remove it. Only you see your guesses and tokens, not even the Storyteller. They're kept on the
  server, so they're still there after a reconnect.
- **Public tokens** (★) are the ones everyone sees: those the Storyteller makes public, and a few characters' own (the
  God of Ug's hat). They are the Storyteller's to move.
- **Votes:** when someone is nominated, the box in the middle of the table has your two hands, **Down** and **Up**
  (under the table in a small window; your hand item does the same). Once the clock reaches you, your vote is locked in.
  Dead, you are told that this is your one vote: it is spent if your hand is up when the clock reaches you. The space
  bar raises and lowers your hand too.
- **A secret vote** is dark: from when the clock starts until it is over all you see is your own hand. Click it, or
  press the space bar, to raise or lower it, until the clock has passed you.
- **When you are asked to point**, the box in the middle says what is decided. Click a player to point at them, yourself
  too, and again to point at nobody; you see whom everyone else points at, and may change your mind until it is frozen.
  Until it is over a click on a token is for nothing else. It costs no vote, and the dead point too. (In your seat your
  hand item points at whoever you look at.) A Minion asked at night finds their grimoire open for it.
- **A show closes your grimoire** as it begins (an execution, an explosion, a death at dawn, a revival, the end of the
  game), with any box over it, so that you see it. Open it again when you like: it stays open then, though another show
  may follow at once.
- **The cog** has what your hotbar items do: *Raise or lower my hand* (not while players point), *Ping a player…*, and
  *Night cards* while you have any.
- **BLUFFS** (left edge) are three tokens of your own: click one to choose a character, right-click to empty it.
- **After the game** every token lies face down, yours too, and the Storyteller reveals the players one at a time:
  each one's token then turns over and shows who they were, in their side's colour (a Drunk is the Drunk, with the
  Townsfolk they held as a smaller icon). When the Storyteller shows the result, the winner's name is written in the
  middle of your table.
- **If you are the Spy or the Widow**, the Storyteller can show you the Grimoire, with the Demon's bluffs. It opens on
  your screen as it was sent, and a click on its card brings it back until morning. **Copy to my grimoire** puts it into
  your own: everyone's character and side in place of your guesses, its reminder tokens (in place of those of an earlier
  copy), and its bluffs. Your own reminder tokens stay. If you have guesses or bluffs of your own, it asks first.
- **If you are the Wraith**, three buttons under your table at night say how far your eyes are open: **Eyes closed**,
  **Half open** (you see who is shown something, and who answers) and **Open** (you read it too). It comes in the chat
  and in TEXT, which opens with your eyes; an eye at the right edge of the screen says that they are open. Meanwhile you
  may whisper to anyone. Whoever is shown something may notice you.
- **What you've been told:** your character, the cards and information the Storyteller has given you, and what you
  answered. New messages open the INFO panel (not while you point, or have your eyes open).

Players can't follow others: the glow would show where people are talking privately.

## Outside the game

If you aren't in the game, **G** shows the lobby: who is running a game, how far along it is, and the circle (who sits
where; nothing secret). **Click an empty seat** ("Click to claim") to take it and join. *Watch this game* lets you hear
its public announcements. **Click a player** to follow them: they glow for you. If you may host:

- *Start a new game* when none is running, or when the one running is over. The game that is over is closed first:
  its town hears who won, and the items and the voice groups go.
- *Take over as Storyteller* when the Storyteller is offline.
- *Reload config files*.

## At the top of the screen

Outside the grimoire, three rows sit at the top of the screen:

1. **The timer**, a boss bar: the day's discussion, nominations or *Time left*, while one is timed (green, but yellow
   for the nominations); how to point, and then what it came to, while players point by day (red); or the voting clock
   (red, with the votes so far, but for a secret vote). It is hidden at night, in setup, and when there's no time limit.
   The Storyteller can rename it (*Timer name…*). Players without the client mod see it too.
2. **T : O : M : D**, the setup count for everyone in a game: how many Townsfolk, Outsiders, Minions and Demons a game
   of this many players (Travellers not counted) has. It's the usual count, not the real one: a Baron's extra
   Outsiders are secret. It moves up to the timer's place when no timer runs, and both sit under any boss bar that
   isn't the mod's (a map's data pack, another mod). Players without the client mod get it in the timer's title
   instead.
3. **The night row**, for the Storyteller at night: one icon per step of tonight's night order, from dusk on the left
   to dawn on the right. Done steps are dimmed with a ✔, the step the night helper is on has a gold frame, and dead
   players' steps are grey.

**Y** hides or shows the timer and count, **J** the night row (change them in Controls → Clocktower, or use
`/clocktower hud` and `/clocktower hud night`). The choice is per person.

## Info cards

When the Storyteller shows you a card ("This is the Demon", "These characters are not in play", …), it opens on your
screen (see *On the player's side* above) and is added to *What you've been told*. If you are busy in another screen, it
opens once you are back. Without the client mod, cards appear as an on-screen title instead, and the Grimoire can't be
shown (the Storyteller is told so). Who you are comes as a card too, when the game starts; the chat says each thing
once.

## Whispers

During a game, Minecraft's `/msg` (and `/tell`, `/w`) only reaches **the player sitting on either side of you**, and
only while **both of you sit in your seats**; anything else is refused with the reason. The Storyteller can whisper to
anyone and be whispered to by anyone. A Wraith with open eyes can whisper to anyone in the game at night, and they can
answer until dawn. People who aren't in the game whisper among themselves as ever, but not with
players. Before the game starts and after it ends, whispers are Minecraft's own again.
