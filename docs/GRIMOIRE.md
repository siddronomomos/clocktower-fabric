# The grimoire screens

Press **G** (changeable in Controls → Clocktower) to open your grimoire. You need the Clocktower mod installed on
your client. Players without it can still play through chat, but don't get the screens.

## The layout

The grimoire is laid out like the table of the game, and like the online app for it:

- **The table** fills the screen, on a background of its own for each edition (a block of the game, darkened):
  brick red for Trouble Brewing, honey for Bad Moon Rising, purple for Sects & Violets, sea green for anything else;
  the Storyteller can choose another.
- **Two rings**, as in the app. Outside, each player's **picture**: their face from their skin, in a purple frame
  (greyed when they are dead, dim while they are away; an empty seat shows a cushion), with their **name plate** across
  its outer edge (an empty seat's says "Click to claim" under its name). Further in, over the picture's inner side,
  their **token**: a square tile with the character's icon, the character's name along its bottom, and a frame in the
  alignment's colour (white when picked up, yellow when awake, green when chosen for an ability, gold with a hand up).
  A dead player has a black **shroud** hanging over their token and, while they still have their vote, a small vote
  token on it. The Storyteller's tokens also carry their place in each night's order: a gold number on the left for
  the first night, a purple one on the right for the other nights.
- **Reminder tokens** lie on the inner side of their seat, each showing its character's icon. Custom tokens are text
  notes further in still. **To add one**, move the mouse near a player: a faint purple **+** token appears at the
  end of their row of tokens, towards the middle. Click it and choose the token. (It isn't in any menu.)
- **The middle** shows the script, the phase, the day's timer, who is marked for execution, and the voting clock, drawn
  with the same slender hands and gear as the clock in the world: the grey hand points at the nominator, the gold hand
  at the nominee, then goes round while the votes are counted. Each counted voter gets a green number (1, 2, 3 ...);
  the nominee's token carries a skull, and a raised hand shows as a hand on the token's corner.
- **A vote is run from a box under the clock**, as in the app: *Majority is N votes*, who nominated whom, and the hands
  so far. The Storyteller's box has **Countdown** (the clock, after a countdown), **Start** (the clock, at once),
  **Count now** (no clock) and **Cancel**. A player's has their two hands: **Down** and **Up**.
- **In the top left corner:** who you are, as the app shows it: your picture, and a plate with your name and what you
  are. **In the top right corner** the **cog** (the game's menu) and, beside it, the latest thing said to you.
- **The tabs' panels lie over the table**, as in the app, instead of pushing it aside: a left panel is a box beside its
  tab, as tall as what is in it; the right ones are parchment sheets with a red strip down their side. (Only INFO keeps
  room of its own.)
- **Down the left edge**, three tabs:
  - **TEXT**: everything that has been said to you.
  - **NPCS**: the Fabled and Loric in play, as tokens. Hover one to read it. The Storyteller's has a **+** to add
    one, and a click on one offers *Remove from the game*.
  - **BLUFFS**: three character tokens that **only you see**. The Storyteller's are the Demon's bluffs, which are
    **never chosen for you**: click each place to choose one. A player's are their own notes (characters they were
    shown as not in play, or mean to claim). The tab opens by itself for the Demon.
- **Down the right edge:**
  - **INFO**, only when it has something: what needs doing now (warnings, prompts, information to send, suggestions),
    and the selected player. It opens by itself when something needs you; closed, a red **!** says something waits.
    **Tab** opens and closes it.
  - **CHARACTERS**: the script, by type (each type's name down the red strip). Hover a character for its ability.
  - **FIRST NIGHT** and **OTHER NIGHTS**: the order the script's characters wake in. One click shows the order, a
    second also what to do at each step, a third closes it. In the Storyteller's grimoire the characters in play have
    a dot on the red strip and their players' names under them, and on the night itself this is the **night
    helper**: done steps are ticked, players who won't wake are greyed with the reason, and clicking a line gives
    *Night card…*, *Their ability tonight*, *Teleport to them* and *Done*.
- **In the bottom right corner:** the phase, how many are alive, and how many votes there are.
- **The bar under the table** has the next step of the game: *Dawn*, *Start nominations*, *Dusk*, *Show night
  deaths*...
- **Hover** anything for its full text: a token shows its character and what the mouse buttons do.

Every button, panel and token picture is a sprite in `assets/clocktower/textures/gui/sprites/`, painted for the mod.
A resource pack can replace them.

See [CIRCLE.md](CIRCLE.md) for the circle of cushions in the world and the voting clock, and [ICONS.md](ICONS.md) for
the icons.

## Storyteller's grimoire

**Mouse, on a player's token:**

| Click | What it does |
|---|---|
| Left | Picks the player up and opens their short menu in the middle of the table. By day: *Change Character*, *Change Alignment*, *Nominate Self*. At night: *Night card…*, *Change Character*, *Change Alignment*. A dead player also has *Remove vote token* / *Give back vote token*. Click the table to put them down. |
| Left, on another player | By day, with no vote open: **the player you picked up nominates this one** (the others carry a pointing hand while someone is picked up). It counts wherever on their token or name you click, also where the picked-up player's menu lies over them; the menu moves out of the players' way when it can. |
| Left, on the top quarter | Puts the shroud on: by day the player dies; at night you first choose how (the "Dead" / "Killed" reminder tokens of the characters in play, or none). On a shroud, takes it off (revives). Hovering shows the shroud faintly first. |
| **Shift** + left, on the top quarter | The same, **silently**: no death or revival show, and nothing said to the town (at night, not one of "last night's deaths" either). For putting the grimoire right. Shroud off and on again this way gives a dead player their vote token back. |
| Left, on a dead player's vote token | Takes the vote token (their ghost vote is spent), or gives it back. Where it is spent you still see its place, faintly. |
| Right | Everything else about the player (below). |
| Middle | **Follow** the player: they glow for you, through walls. Again to stop. |

**The right-click menu** has, depending on the phase:

- *Change character…*, *Make good/evil*
  (the list of characters has tabs: the characters that are dealt in one, the Travellers in another)
- at night: *Wake* / *Put to sleep*, *Their ability tonight*
- *Night card…*: what to show a player you have woken (see below)
- by day: *Day ability…*, *Nominates themselves*, *Calls for an exile…* (then click the Traveller)
- by day: *Mark for execution* / *Clear the mark* (the count of a vote marks by the rules; this is for when you decide
  otherwise)
- *Execute (dies)*, *Execute (survives)*, *Kill* / *Revive*, and for a dead player *Remove vote token* / *Give back vote token*
- *Follow*, *Tell…*, *Teleport to them*, *Seat, home and door…* (opens the Town screen, below), *Substitute…*,
  *Traveller leaves*, and in setup *Remove from game*
- **Show the Grimoire** / *Take the Grimoire away*: only for a player whose character looks at the Grimoire (the
  **Spy**, the **Widow**); nobody else has it. See below.
- with Simple Voice Chat on the server: *Join their voice group* and *Let someone into their group…* (see
  [VOICECHAT.md](VOICECHAT.md))

**Keys** (while no text box is being typed in), the app's: **N** moves between day and night (dusk and dawn); **C**
opens or closes the character sheet, **O** the night order; **Q** opens the settings; **R** calls everyone back to the
town square; **Z** sets the day's timer; **Tab** opens or closes the INFO panel; **3** opens the **Town** screen (where
the app has its rules); before the game, **1**, **2**, **4** and **5** are the setup screens (below; **4** works all
game). The cog's menu shows each row's key.

**Setting up** is done as in the app, from the bar under the table or with the keys:

- **1, Seats.** *Add Seat* adds an empty seat; anyone on the server can take an empty seat by clicking it in their own
  grimoire ("Click to claim"), so players join at will. Drag a seat onto another to move it there; the cross on its
  name plate removes it; *Shuffle Seats*, *Clear Empty* and *Clear All* do what they say. (*Add everyone online* and
  *Add player…* are still in the cog's menu.) The game can't start round an empty seat.
- **2, Edition.** The scripts this server has, each with the tables it can be played on. Click a script to choose it
  with its own table, or a table to choose that script on that table.
- **4, Fabled and Loric.** Tokens to pick from, the Fabled in one tab and the Loric in another.
- **5, Characters.** A box over the table, as the app's: the script's characters in rows for each type, with how many
  are chosen and how many a game of this size has ("3 / 5") beside them; a chosen one glows in its team's colour.
  *Pass out N characters* deals the chosen ones to the players at random, *Shuffle* chooses a random set of the right
  numbers, *Sort* puts each row in the order of the alphabet, *Clear* chooses none. Nobody is told anything yet.
  (The other boxes, the edition and the pickers, also open over the table; a click beside a box closes it.)
  - **The Drunk** is chosen like any Outsider, but **nobody is dealt it**: with it chosen, the Townsfolk row asks for
    one more. That Townsfolk is dealt in its place, and one of the Townsfolk gets the Drunk's **reminder token**: they
    are the Drunk, and are told they are the Townsfolk they hold. Drag the token to another Townsfolk if you would
    rather; choosing the Drunk for a player in *Change Character* puts the token beside their Townsfolk too.
  - **The Demon's bluffs are yours to choose** (BLUFFS tab, or *Demon bluffs…* in the cog): dealing never picks them.
- Change any token by clicking it, as much as you like (that is the Gardener's way: you assign the characters). Then
  **Send characters**: everyone learns their character and the first night begins.

**The cog's menu** has three pages, as the app's, with tabs along its bottom: **New game** (the setup screens with
their keys, *Choose script…*, *Add everyone online*, *Add player…*, *Deal characters*, *Demon bluffs…*, *Add
Traveller…*, *End the game…*), **During game** (*Go to the night* / *Go to the day*, the character and night order
sheets; at night *Give Minion info*, *Give Demon info*, *Night order to chat*; by day *Set timer…*, *Timer name…*;
*Announce…*, *Recall to the town square*, *Everyone home*, *Seats on circle*, *Declare a winner…*) and **Server**
(*Settings*, *Reload config files*, *Leave my voice group*). It opens on New game before the game and on During game
after; the page you pick is kept until the phase changes.

**The Town screen** (key **3**, or the cog) is where everything that is placed in the world is set, in one list:

- the **circle** (*Build circle here*: its middle is where you stand);
- for each seat, by its number: **its place** (when it should sit somewhere other than on the circle), its player's
  **home spot** (where *Everyone home* sends them) and that home's **door** (see [VOICECHAT.md](VOICECHAT.md));
- the **places** with a door of their own (a graveyard, a church...): *Add a place here…*, *Door here*, *Remove*;
- **Show the doors**, which marks every door in the world for ten seconds.

Stand at the spot, open the screen, press its button; a door also takes the way you are looking as the side the house
is on. A green button shows where a spot is; the **×** beside it clears it. *More seats* shows more seat numbers, so a
town can be laid out for more players than are seated. **All of this is kept with the world** (in its save folder),
not with the Storyteller: it is set once, and is the same for every Storyteller who runs a game there. See
[CIRCLE.md](CIRCLE.md).

**Showing the Grimoire** (the Spy, the Widow). *Show the Grimoire* in that player's menu opens **your grimoire on
their screen**, to look at: every player's character, alignment and reminder tokens, as they are (it follows your
changes while it is open). Nothing in it can be clicked, and the Demon's bluffs aren't in it. It stays until you choose
*Take the Grimoire away*, or day comes; while it is shown they can bring it back with *See the Grimoire* in their own.

**The end of the game** works as in the app. *End the game…* asks **who won**: *Good won*, *Evil won*, or *Nobody:
close the game*. (A win the mod noticed asks the same with *Confirm win*.) With a winner the game is over: everyone
watches as a spectator, the grimoire comes up in the middle of the circle as a great book and opens, and a token flies
out of it to lie face down over every chair (see [ANIMATIONS.md](ANIMATIONS.md)). Nothing is shown yet. **Who won, and who was who, are yours to show**, in any order, with the three buttons under the circle:

- **Game result** shows everyone who won: across their screens, over the circle with rockets, and in their grimoires.
  Until then only you know. Whoever has been revealed takes it as a winner or a loser does, and so does whoever is
  revealed afterwards;
- players still hidden are ringed in gold in your grimoire. **Click a player to show everyone who they were**: their
  token turns over at their seat, their figure gets up and acts their character out, and then shows its side. A line
  in the chat and their token in everyone's grimoire say it too. **Remaining players** shows all the rest, one after
  another round the circle. When everyone has been shown, and who won, they all take a bow and the book shuts;
- **Close the game** when you are done. Whatever you didn't show (who won, whoever you didn't reveal) is said in the
  chat then, so nobody is left wondering.

**The day has no timer of its own.** Discussion begins untimed; *Set timer…* (key **Z**; `5`, `2:30`, `0` = no limit) starts one
when you want one, and *Start nominations* opens nominations.

**Reminder tokens:** drag one to another seat to move it; right-click it to make it public (★, shown in everyone's
grimoire) or private again; shift-click it to remove it. The token picker lists the tokens of the characters in play,
then *Other…* for the rest of the script, then *Custom…*.

**The INFO panel** (right edge):

- **Warnings** (a second nomination of the same player, waking a dead player, …) with *Do it anyway* or *Cancel*.
- **Ability prompts:** click players in the circle to choose them (green rim), then *Work it out*. You then see the
  **true information** ("you should say: …", or the true answer and the things that may change it), with *Send this*
  or *Tell other…*, and **suggestions** (tokens, deaths, …), each with *Apply*
  or *Dismiss*. Nothing changes until you click.
- **Winning:** *Confirm win* or *Dismiss* when a win condition is met.
- **The selected player:** their character and ability, "Not told yet" with *Tell them who they are*, *Lower their
  hand*, and each of their tokens with *Make public* / *Remove*.

**The night order** comes in the Storyteller's chat when a night begins (and again with *Night order to chat*): a
line for each step, in order. A player's line has three buttons: **[TP]** takes you to them, **[Card]** opens their
night card, **[Done]** ticks the step off. Players who won't wake tonight say why (see the night helper in
[ABILITIES.md](ABILITIES.md)); *Minion info* and *Demon info* have a **[Give]** button. Working out an ability, sending
information and *Tell…* tick their step off by themselves. The ticks show in the night row at the top of the screen.

**The night card** (*Night card…* in a player's menu, or **[Card]** in the chat) is what you show a player you have
woken:

- **Message:** along the top, what you are about to show: the card, then everything added to it, in order. Click a
  box to take it off again; the bin empties the message.
- In gold: what the night sheet says to do with that character tonight.
- Things to show: *Got it*, *Yes*, *No*, *Good*, *Evil*, a number from *Zero* to *Five*; and *Player*, *Character*,
  *Custom* to add one of those.
- The cards. Picking one puts it in the message and greys it; some fill in what your grimoire knows:
  - *Use your ability?*, *Make a choice*, *These characters are not in play*: the card alone.
  - *This is the Demon*: the Demon, if there is one. *These are your Minions*: the Minions.
  - *You are*: that player's alignment and character.
  - *This player is*: asks for a player, then a character. *This character selected you*: asks for a character.
- Player boxes are red or blue by their alignment in your grimoire (the player you send it to sees them all alike).
- *Send* shows it to the player, and wakes them if they weren't awake. Under the cards you see tonight's exchange
  with that player: what you showed, and what they answered.

**On the player's side** the card opens on their screen: the card itself, what is on it, tonight's earlier cards and
answers, and the same things to answer with (*Got it*, *Yes*, *No*, a number, a player, a character, words). Their
answer comes to your chat with **[Card]** and **[TP]**. They close the card when they like and can bring it back all
night with *Night cards* in their grimoire. When day comes, the night's cards are gone.

**Changes are quiet.** Changing a player's character or alignment in your grimoire tells them nothing: their own
screen goes on showing what they knew, and your grimoire says "Not told yet". They learn of it when you send them a
*You are* card (with the character, or *Good* / *Evil*), or press *Tell them who they are*.

**Raised hands.** Everyone in a game carries three items: a **hand** (raises or lowers their hand: to speak, or to
vote while a vote is open), the **grimoire** (opens it, like G) and a **bell** (pings another player or you: "… wants
to talk to you"). A hand raised to speak shows over the seat, gets a gold ring in your grimoire and a line in your
chat with **[TP]**; it comes down when you lower it, when a vote opens, or at dusk. You carry the grimoire item.
The items are given when the game starts, never replace anything a player carries, and are taken back when it ends.

**Settings:** *Settings* in the cog's menu (key **Q**) opens the server's settings: the clock's speed, the day's
timers, the clock's look (drawn, or blocks), the execution style, whether executions and revivals are shown
(*Animation*), how and when deaths in the night are shown, and the circle's size and cushions. They're saved to `settings.json` and
apply at once, also to a clock that is counting.

## Player's grimoire

- **Your token** shows the character you've been told, in your alignment's colour. Your ability is in the INFO panel.
- **Other tokens** show *your* guesses, or a faint "?" when you haven't guessed.
  - **Left-click** a player to guess their character (the Travellers are in a tab of their own).
  - **Right-click** for a menu: *Guess their character…*, *Clear guess*.
  - **The faint purple + beside a player** adds one of your own reminder tokens there.
- **Your reminder tokens** show their character's icon; custom ones are text. Drag one to another player; right-click
  or shift-click one to remove it. Only you see your guesses and tokens, not even the Storyteller. They're kept on the
  server, so they're still there after a reconnect.
- **Public tokens** (★) are the ones the Storyteller has chosen to show everyone.
- **Votes:** when someone is nominated, the box in the middle of the table has your two hands, **Down** and **Up**
  (your hand item does the same). Once the clock reaches you, your vote is locked in.
- **The cog** has what your hotbar items do: *Raise or lower my hand*, *Ping a player…*, and at night *Night cards*.
- **BLUFFS** (left edge) are three tokens of your own: click one to choose a character, right-click to empty it.
- **After the game** the Storyteller reveals the players one at a time: each one's token then shows who they were, in
  their side's colour, in your grimoire too.
- **If you are the Spy or the Widow**, the Storyteller can show you the Grimoire: it opens on your screen, and *See
  the Grimoire* brings it back while it is being shown.
- **What you've been told:** your character, the cards and information the Storyteller has given you. New messages open
  the INFO panel.

Players can't follow others: the glow would show where people are talking privately.

## Outside the game

If you aren't in the game, **G** shows the lobby: who is running a game, how far along it is, and the circle (who sits
where; nothing secret). **Click an empty seat** ("Click to claim") to take it and join. *Watch this game* lets you hear
its public announcements. **Click a player** to follow them: they glow for you. If you may host:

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

When the Storyteller shows you a card ("This is the Demon", "These characters are not in play", …), it opens on your
screen (see *On the player's side* above) and is added to *What you've been told*. If you are busy in another screen,
a line at the top of the screen says a card is waiting. Without the client mod, cards appear as an on-screen title
instead.

## Whispers

During a game, Minecraft's `/msg` (and `/tell`, `/w`) only reaches **the player sitting on either side of you**, and
only while **both of you sit in your seats**; anything else is refused with the reason. The Storyteller can whisper to
anyone and be whispered to by anyone. People who aren't in the game whisper among themselves as ever, but not with
players. Before the game starts and after it ends, whispers are Minecraft's own again.
