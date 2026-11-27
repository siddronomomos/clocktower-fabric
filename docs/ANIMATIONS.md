# Executions, deaths in the night, revivals, and the animation pack

Every show has two halves:

- **The server stages it.** It puts the props and figures in place, moves them about, and makes the sounds and
  particles. This is plain Minecraft (commands and vanilla entities), and it decides everything that happens and when.
- **The animation pack acts it.** How the executioner swings, how the condemned kneels and loses their head, how wings
  beat: that is the *Clocktower Animations* resource pack, with the client mods **Entity Model Features** and
  **Entity Texture Features**. Each figure plays its part by itself on every player's computer, so it moves smoothly
  however busy the server is.

**The shows are made for the pack.** Without it they still run, and nothing breaks, but the figures stand stiff, the
crows are grey, the angel has no wings or halo, and a beheaded body keeps its head. See
[the pack](#the-clocktower-animations-resource-pack) for how to give it to your players.

## Every figure is a body model

No figure of a show is an armor stand. The executioner, the reaper and the angel are *mannequins*, which Minecraft
draws with the **player model**, each in a skin of the mod's own; a player's stand-in and their soul are mannequins
with the player's own skin. So every figure is shaped like the players, and moves like one: arms, legs, a head that
turns.

| Figure | What it is |
|---|---|
| The player's stand-in | A mannequin with their skin |
| A player's soul or ghost | The same again, afloat. The mod draws it **see-through** and pale blue on each player's computer, cape and all (players without the mod see it solid) |
| The executioner | A mannequin in the executioner's skin: a black hood with burning eyes, bare arms, leather bracers and boots. It holds an ordinary item: an axe, a lead, a torch, a bucket, a mace |
| The reaper | A mannequin in the reaper's skin: a skull in a ragged hood and robe with soul-blue trim. Its scythe is an item of the mod's own |
| The angel | A mannequin in the angel's skin: golden hair and a white robe with gold hems. The pack hangs a halo and two feathered wings on it |
| The shadow | A mannequin in the shadow's skin: a deep hood with nothing in it but darkness and two narrow red eyes, a ragged cloak, long pale hands. It pushes a player off the clock tower |
| The crows | Grey parrots that do nothing by themselves: the show flies them, and they beat their wings as birds in the air do. The pack paints them black |

The skins and the scythe are in the mod, so every player who has the mod sees them, with or without the pack.

Each figure's name is the part the pack makes it act (`ct.body.axe.dies`, `Executioner.rope.survives`, `ct.reaper`),
and Minecraft would show a named figure's name to anyone who looks straight at it from close by. The mod never draws
those names, so a spectator who flies up to a show doesn't read them (players without the mod still do). Nor the
crows' "Crow": a pet parrot someone names Crow keeps its name, since it goes about by itself.

**Coming up out of the floor.** Minecraft draws a prop in the light of the block it is in, so a gallows or a pyre
coming up out of the floor would be black until it was all the way up, and turn black again going back down. The
shows draw their props in the open sky's light while they come up and go down (as the floor around them is), and in
their own light once they are up. Props that glow keep their own.

**Lying down and getting up.** The shows lay a figure face down with Minecraft's own lying pose (the one for crawling
and swimming). Minecraft tips a body into it, or out of it, hinged at the feet at an even pace, and shifts it a block
along itself only while the pose lasts. So it jumps: a figure getting up leaps off the spot and swings up stiffly, as
if it floated up, and one lying down sinks into the floor first. The mod draws the shows' figures smoothly instead:
lying down, they fall forward over their feet, faster and faster; getting up, they rise, easing in and out, drawing
their feet in under them. They lie exactly where Minecraft lays them. (Players without the mod see Minecraft's own.)
The guillotine's survivor rises onto the plank as they get up, and pushes themselves up off it with both hands (the
pack's doing). A body that slumps out of its seat pitches forward out of the front of the chair, its legs unfolding
from sitting. A kneeling stand-in is lowered, and raised again, just as fast as the pack folds and unfolds its legs,
so its legs rest on the floor all the way.

## Every figure feels it

With the pack, nobody in a show stands there waiting for it. **The player's stand-in acts its fear**: it trembles,
flinches at each toll of the bell, stares up at the raised axe or the anvil overhead, looks at each nail before it goes
in, strains at the ropes, bangs on the glass as the water climbs, shakes its head, pleads; and then it dies its own way,
kicking, thrashing, fighting for air, or going limp. In a death in the night it wakes in its seat and sees what has come
for it. **Spared**, it sags with relief and throws both arms up. **The executioner** raises its bloody axe after the
stroke, or staggers back from the stroke that stopped, yanks the jammed rope, jabs its torch at logs that won't light,
throws its arms up as the tank bursts in its face. **The reaper** beckons; **the angel** guides the soul down; **a soul**
looks back at its body as it leaves. And the stand-ins in everyone else's chairs **watch uneasily**, leaning forward,
their heads turning, their hands restless in their laps.

## The player's stand-in

Every show is about one player, and that player's **stand-in** takes their place in it: a Minecraft *mannequin* with
their skin. It is the stand-in that is beheaded, hanged, drowned, burnt or flattened, so everyone sees it happen to
*them*.

- While the show runs, the real player is in **spectator mode**, put a few steps away, looking at it. They can fly
  around and watch their own death from anywhere.
- When it ends, the stand-in is gone, the player gets back the game mode they had (survival, adventure or creative),
  and is sat on their cushion again. If the Storyteller sent everyone home while it played, they go to their home
  instead, like everyone else.
- Nobody is left a spectator by accident. If the game is ended in the middle of a show, its player gets their game
  mode back at once. Someone who left the server during their show gets it back when they join again, whatever
  happened to the game meanwhile. A player who was already a spectator stays one.
- Other players can't hurt the stand-in or push it about, so nobody ends a show early with their fists.
- An offline player's stand-in still plays its part. A name Minecraft can't look a skin up for gets the default skin.

## Everyone watches

Every show (an execution, a death in the night, a revival, and the end of the game) is watched by **everyone in the
circle as a spectator**: each player is lifted up behind their own chair, looking at what happens, and can fly round
for a better look. A **stand-in** with their skin sits in each of their chairs meanwhile, so the circle never looks
empty; the chair of the player the show is about is left to the show's own figure of them. When the show is over the
stand-ins go and everyone sits down again, in the game mode they had. Shows that overlap are watched as one. Nobody
who is at home (after *Everyone home*) is fetched to watch what happens in the square.

## The execution styles

Every execution brings the stand-in to the middle of the circle (their name floats over it), tolls the bell three
times, then shows what happens to them, clears everything away and sits the player back on their cushion. It takes
about eight seconds. The voting clock, which lies at the centre, is out of sight until it's over.

| Style | What happens | If they die | If they survive |
|---|---|---|---|
| **Axe** | A block rises from the floor and they kneel at it, trembling, their neck across it; the executioner raises an axe with the first toll and holds it up, and they stare up at it, then look back down, praying | The axe falls: **their head comes off**, drops beyond the block and rolls away; the body sinks forward in a pool of blood; the executioner raises the bloody axe | The axe is stopped half way with a clang, trembling; they look up at it, unable to believe it, and get up again; the executioner staggers back, shaking its head |
| **Guillotine** | A dark-oak guillotine rises from the floor with them on its plank, face down, their neck held in the lunette (a board between the posts, its top bar down over their neck) and their head through it, kicking more and more wildly with each toll; the executioner reaches up for the rope that hangs from the top beam, and pulls it down | The blade falls: **their head drops out of the lunette and rolls away**; the legs jerk, and are still; the headless body sinks away with the guillotine | The blade jams half way: they shudder and go limp; the executioner yanks the rope twice more, and shrugs; the lunette's top bar lifts, they are slid back out of it, get up on the plank, and step down off it |
| **Pyre** | Logs and a stake rise around them, and they are tied to it, a rope round their chest and arms and one round their legs, straining at the ropes; the executioner raises a torch, which they stare at, shaking their head, and lowers it to the logs | They thrash in the flames, head thrown back, until only charred bones stand at the stake, still burning; the bones crumble to a heap of ash | The fire won't take: steam, and it goes out, though the executioner jabs the torch at the logs again; their head sags with relief, and they are untied |
| **Anvil** | An anvil hangs high above on a chain that goes up out of sight, and is let down a little with each toll; they stare up at it, trembling, their arms coming up and then over their head; then the chain runs out and it drops | They are flattened. The anvil is hauled up again to show what is left: a pancake with their face on it, in a wide pool of blood | The chain catches it with a jerk just above their head while they duck under it, bent double, and it is hauled away; they peek up at it, and straighten up |
| **Judgement** | A column of light comes down around them and lifts them off the ground, arms spread, head back; thunder, and they convulse | Their bones show through the flash, twice; then only charred bones hang there, fall, and crumble to ash | The light calms them and sets them down again, unharmed, head bowed |
| **Hanging** | A gallows rises from the floor with them standing on a stool, hands tied behind their back, the noose round their neck (its loop under their chin, its knot behind their head, the rope going straight up from it to the beam), trembling, looking down at the drop; the executioner kicks the stool away | They drop until the rope is taut, kick and writhe, less and less, and hang still, their head bowed, the body slowly turning on the rope (about it: the rope stays where it hangs) | The rope snaps, its end falling down their back: they land on their feet, gasp, cough, and, untied, put a hand to their neck and pull the noose off |
| **Drowning** | Glass walls rise around them, with an iron pump beside them whose copper pipe goes up and over the rim; the executioner works the pump's handle, water gushes from the spout, and it climbs with each toll: to their knees, their chest, over their head, while they press their hands to the glass and bang on it | They float up, thrash for air in a cloud of bubbles, and go limp, arms drifting | The glass bursts and the water runs away over the floor, the executioner letting go of the pump and throwing its arms up; they stand there coughing |
| **Crucifixion** | A cross rises behind them and lifts them, arms spread along its bar; the executioner drives a nail with each toll (a hand, the other hand, the feet), standing at each in turn, and the nail's head stays in, and they look at each before it goes in, and writhe | The hammer comes down on their legs: their head drops, and they hang there, bleeding | The last blow is stopped half way; they look up at it; the nails are drawn out, and they are let down |

**Spared.** When the condemned survives, they are shown to be spared the way a player is saved by a **totem of
undying**: as the danger passes, a glowing totem pops out of them, rocks from side to side as it rises, and bursts in
golden sparks with a chime; their name over the show turns gold, with *spared!* over it. They sag with relief, and as
they stand free they throw both arms up.

The style is a setting: one style, or *Random* (a different one each time). The Storyteller changes it with the
**settings gear** in the bottom-left corner of the grimoire. It's saved in `settings.json`:

```json
"execution": { "animation": true, "style": "random" }
```

`style` is `random`, `axe`, `guillotine`, `pyre`, `anvil`, `judgement`, `hanging`, `drowning` or `crucifixion`.
`"animation": false` turns the executions' and revivals' shows off.

The executioner (in every style but the anvil and judgement) is a body model with an axe, rope, torch, bucket or
hammer in its hand; at the cross it walks from nail to nail. The severed head is the player's own head as an item; the
charred bones are a body model in a scorched-bones skin (not a skeleton, so they also work on Peaceful). Everything is tagged `clocktower` and
`ct_exec`.

## Deaths in the night

At dawn, whoever died in the night is shown dying **in their own seat**, one after another (about five seconds each).
Their stand-in sits on their cushion; the player watches from a few steps inside the circle.

| Style | What happens |
|---|---|
| **Reaper** | A hooded reaper rises out of the ground behind the seat, its scythe upright before it like a staff; it swings the scythe up over its head and down through them. They die in their seat, slumping there, their head dropping to one side, and their soul (their own body again, see-through) rises out of it |
| **Crows** | Three crows circle down over the seat, beating their wings, dive, and peck: once, twice, and the third time they die, slumping in their seat |
| **Rising ghost** | They slump out of their seat, dead, and their ghost rises from it in a column of light and fades away |
| **Clock tower** | A small clock tower of dark stone rises out of the ground behind the seat with them standing on top, its minute hand ticking towards twelve. They look down at the drop, trembling; a **shadow** rises behind them, and they turn and plead. As the clock strikes twelve it **pushes them off**; as they fall past the clock, its golden minute hand swings out of the face and **runs them through**. They hang on it, bleeding, their soul leaves them, and the tower sinks back into the ground |

In each, they feel it coming: dozing as the day breaks, they wake, turn and see the reaper rising behind them, cover
their face and cower as the scythe comes down; they follow the circling crows with their eyes, then shield their head
and swat at them; their failing heart pounds faster and faster (the ghost) while they clutch their chest, gasping.

When it plays is a setting, *Shown* in the settings gear:

- **At dawn** (the default): it plays when the day begins. If everyone was sent home, it waits until the Storyteller
  calls everyone to the town square, so they see it.
- **By button**: it plays only when the Storyteller presses *Show night deaths* (under the circle by day). The
  drawer also has *Show night deaths again*.

Only deaths in the night count: a player killed by day, or executed, isn't shown again at the next dawn.

```json
"nightDeaths": { "automatic": true, "style": "random" }
```

`style` is `random`, `reaper`, `crows`, `ghost` or `clock`. The reaper is a body model named `ct.reaper`, and
the shadow on the clock tower one named `ct.shadow`; the crows are parrots named `Crow`; a soul is named `ct.soul`. The
clock tower is made of displays of blocks (deepslate, blackstone, a quartz face in a gold frame, gold and iron hands). Everything is tagged `clocktower` and `ct_night`, and removed when
the show ends (without a death scene: no figure falls over and puffs into smoke).

## Revivals

When the Storyteller revives a player, they come back to life **at their seat**, in about five seconds:

1. A column of golden light comes down on the seat.
2. An **angel** comes down beside it, beating its wings: a figure in white with golden hair, a halo, and two great
   feathered wings that fold as they beat.
3. The player's soul (their own body, see-through) floats down the light into the seat.
4. A burst of light: they sit in their seat again, alive. They gasp, look down at their hands, and up at the angel,
   raising their arms to it, and put their hands to their heart. The angel spreads its wings wide, raises both arms over
   them, and rises away.

The soul coming back is named `ct.soul.return`: it opens its arms to the light, and reaches down to its body as it
nears it.

The player watches as a spectator, like the other shows, and is back in their seat when it ends. The angel is a body
model named `ct.angel`. The show plays when `"execution": {"animation": true}` (the *Animation* switch in the settings
gear); with it off, a revived player is simply alive again.

## The end of the game: the grimoire's reveal

The end works as it does in the app, in the world, and grander. When the Storyteller says who won (*End the game…*,
or *Confirm win*):

- everyone becomes a spectator, free to fly round, with a stand-in in each chair, until the game is closed. Their
  screens say **"The game is over"** for a moment: not who won, yet;
- the clock goes, and **the grimoire itself comes up out of the floor** in the middle of the circle: a great book,
  shut, standing on its spine, with gold corners. It **falls open**. Light and letters pour out of it; there is
  writing on its pages, the mod's mark, and a red ribbon to keep the place;
- **the tokens fly out of the book**, one after another, each up and over to its place above a chair, face down, each
  to a note a step higher than the last, with its player's name under it when it gets there. A glint then runs round
  them twice;
- **Game result** shows who won (see [the result](#the-result));
- **a click on a player** in the grimoire reveals them (in any order, before the result or after it), and
  **Remaining players** reveals all the rest, one after another round the circle;
- when everyone has been revealed and the result shown, they all take their bow (see
  [the curtain call](#the-curtain-call));
- *Close the game* clears it all away and gives everyone their game mode back.

### A reveal

It happens at the player's seat, and takes five and a half seconds:

1. **The book turns a page**, and a spark flies from it to the player's token, to a roll of drums. A white light comes
   down on the chair, and the token turns on its edge.
2. The light lands in a burst of sparks. The token is **face up**: it swells large, showing the character's icon, and
   settles a little higher, with the **character's name** written under it, over the player's. (A Drunk who believed
   they were the Chef is shown as *Drunk (Chef)*.)
3. In the light, **the player's stand-in is on its feet** in front of its chair, holding what its character carries,
   in **a ring of sparks of its kind**: white for a Townsfolk, with a bell; sea green for an Outsider, with a chime;
   cloud for a Traveller; flames for a Minion; and for the Demon two rings of fire, smoke, thunder and a roar, while
   every other token shudders.
4. The light lifts, and the figure **acts its character out**: its *emote*, a little over two seconds long, with the
   character's own sounds and sparks on its three beats.
5. **Its side shows.** A light of its side's colour comes down on it (light blue for good, red for evil); the token's
   icon, the character's name and the figure's glow take that colour; **a plate of that colour spreads on the floor
   under it** (an eight-pointed star, which stays: the circle fills with blue and red); and the figure shows it too.
   The good open their arms to the light, look up, and stand with a hand on their heart. The evil hunch, rub their
   hands, and fold their arms with a slow look round. The Demon gets flames, a dragon's growl and soul fire on top.
6. The light lifts. The figure stays on its feet in front of its chair, glowing, under its token, until the game is
   closed. If everyone knows who won by then, it takes it as a winner or a loser does (below).

With *Remaining players*, each reveal starts two and a half seconds after the one before: a figure's light lands just
as the one before finishes its emote and shows its side. So every emote has its moment, and the eye is led round the
circle.

### The result

When the Storyteller presses **Game result**, light shoots up out of the book, and **"Good wins"** or **"Evil wins"**
rises out of it with the light and grows over the middle of the circle (and is on everyone's screen for a moment, with
the reason). **Ten rockets** go up from outside the ring of chairs, one after another, a different place each time,
and burst overhead in the winner's colours: blue, white and sea green for good, with bells; red, orange and black for
evil, with thunder, and **the book's pages turn red**.

**Everyone who has been revealed takes it**, and so does everyone revealed afterwards, as soon as their side has
shown:

| | Their figure | Their token |
|---|---|---|
| Good, and good won | Jumps for joy, both arms up and waving; then stands waving a hand | Rises and swells, in sea-green sparks |
| Evil, and evil won | Throws its head back and laughs, arms spread wide; then folds its arms, chin up, chuckling | Rises and swells, in orange sparks |
| Good, and evil won | Sinks to its knees with its face in its hands, and stays there | Sinks, shrinks and goes dull |
| Evil, and good won | Shakes a fist at the sky and stamps; then turns away, arms folded, tapping a foot | Sinks, shrinks and goes dull |

So when the result is shown first, each reveal ends in a cheer or a groan; and when it is shown last, the whole
circle reacts at once.

### The curtain call

When the last player has been revealed, and the result shown, and the last of it has had its moment: a roll of drums,
and **every figure bows to the middle**, an arm across its waist (the winners deeper; those on their knees get up for
it), while every token swells in a wave round the circle. As they are down, **eight rockets burst all round at once**.
When they are up again **the book shuts** on its spine, in a last breath of light and letters: that is the end.
Everyone goes back to how they were (the winners waving, the losers on their knees or sulking), and it all stays until
the game is closed.

### The emotes

**Every character has an emote of its own**: all 156 official ones that can sit in a chair. It
is what the character does, acted out. A few of them:

| Character | Holds | Its emote |
|---|---|---|
| Washerwoman | A cloth | Bent over the washboard, scrubbing with both hands, water splashing |
| Fortune Teller | A crystal | One hand holds the crystal out, the other circles over it; she starts at what she sees |
| Slayer | A loaded crossbow | Brings it up in both hands, steadies, and looses; the shot kicks |
| Drunk | A bottle | Sways on their feet, takes a swig, hiccups, and takes another |
| Spy | The grimoire | Crouched behind the open book, peeping over the top of it to one side and then the other |
| Imp | A trident | Thrusts it up, head thrown back, laughing, in flames |
| Tinker | A hammer and a pot | Taps at the pot three times; it blows up in their face; they cough |
| Marionette | Nothing | Hangs limp; an arm is jerked up, the other, the head, a knee: a puppet's dance; then the strings are cut |
| Boomdandy | A bomb and a flint | Lights the fuse, holds the bomb out at arm's length, nodding the seconds away; it goes off |
| Beggar | A bowl | On their knees, the bowl held out in both hands |

A character the mod has no emote for (one from a script of your own) gets its type's: a Townsfolk waves and bows, an
Outsider shrugs, a Minion makes a sweeping bow, a Demon throws its arms up, a Traveller looks round and waves.

How it is made: the tokens are the mod's own pictures, written in a font of its own (`clocktower:token`: the square
token's face, the mark on its back, and every character's icon). Each picture is placed by its own measure, so that
its drawing is exactly in the middle of the token at any size. What a figure holds, and its sounds, are the mod's
(`RevealEmotes.java`). Its acting is a clip of the animation pack, named after the character
(`ct.body.reveal.washerwoman`), and its side's flourish, how it takes the result, and its bow are in the same clip.
The clip reads them from the figure's health, which nothing shows and the mod sets: 20 for good and 10 for evil; one
less when its side has won, two less when it has lost; and three less still when it bows. A figure begins each of
those when the clip first sees it (a figure nobody is looking at begins when it is next looked at). The book, the
plates, the rockets and the lights are displays and particles: nothing is ever placed in the world.

## The Clocktower Animations resource pack

The pack is the acting half of every show. It needs two client mods, [Entity Model Features](https://modrinth.com/mod/entity-model-features)
and [Entity Texture Features](https://modrinth.com/mod/entitytexturefeatures), which let a resource pack give an
entity its own model, a texture that glows, and an animation.

**What it does**

- **Every figure's acting.** The server gives each figure a name that says which part it plays (`Executioner.axe.dies`,
  `Executioner.rope`, `ct.reaper`, `ct.angel`, `ct.soul` ...). The pack has a **clip** for each name: an animation of
  the player model that runs from the moment the figure appears, timed to the tolls of the bell. The executioner leans
  into its stroke from the hips; the reaper winds up and reaps; a soul floats with its arms adrift.
- **The stand-in's acting**, in every show (`ct.body.axe.dies`, `ct.body.pyre.survives`, `ct.body.night.clock`,
  `ct.body.revived`, `ct.body.watch` ...): it kneels, lies on the plank with its arms at its sides, kicks on the rope,
  thrashes under water, spreads its arms on the cross, and **stops drawing its head** at the very tick the server puts
  the severed head in the world; and through all of it, it shows its fear, its relief, and its joy (see
  [Every figure feels it](#every-figure-feels-it)).
- **The reveal's emotes** (`ct.body.reveal.washerwoman`, `ct.body.reveal.imp` ...): at the end of the game each
  revealed player's stand-in acts its character out, shows its side, takes the result as a winner or a loser does,
  and bows at the curtain call (see [The end of the game](#the-end-of-the-game-the-grimoires-reveal)). A clip for
  each of the 156 characters, and one for each type of character.
- **Capes.** Minecraft draws a player's cape as a model of its own, so when a clip bows, hunches or leans the
  stand-in, the pack moves the cape's model the same way: the cape stays on their back instead of standing upright
  where they were.
- **The angel's wings and halo.** Each wing is a feathered wing drawn flat, in two pieces: the outer half is hinged
  on the inner, and beats a little after it, so the wing folds as it goes. The gold of its leading edge glows.
- **The crows' feathers**, and the glow of every figure: the executioner's eyes and red trim, the reaper's soul blue,
  the angel's gold.

Only a mannequin with one of those names is touched: real players, and any other mannequin, keep the normal player
model. (Every name has a dot in it, which a player's name can never have.) Only parrots named `Crow` are painted black.

**What a player sees**

| A player has | What they see |
|---|---|
| The mod + the pack + Entity Model Features + Entity Texture Features | The shows as described above |
| The mod only | The same events with the same figures in their skins, standing stiff: no wings or halo, grey crows, and bodies that keep their heads. At the reveal: the book, the tokens, the lights, the plates, the rockets and the names, and each figure holding its character's things, with its sounds, but standing still (no emote, no cheer or groan, no bow) |
| Neither the mod nor the pack | As above, but the executioner, reaper and angel have no skin to wear, souls are solid, and the tokens over the chairs are empty boxes (their pictures are the mod's; the pack's zip has them too) |

Players with and without it can play together: the events, sounds and timing are the server's, and the same for
everyone.

The pack also has the voting clock's drawn hands and hub, the figures' skins and the scythe, for players without the
client mod (see [CIRCLE.md](CIRCLE.md)).

### Installing it

1. Install Entity Model Features and Entity Texture Features for Minecraft 26.3 (Fabric) on your client.
2. Get `clocktower-animations-<version>.zip` from `build/libs` (made by `gradlew build`).
3. Put it in your `resourcepacks` folder and switch it on in *Options → Resource Packs*.

**If something is missing, the mod says so.** The first time you are in a game after joining a world, it checks for
the two mods and the pack, and tells you in chat which of them it didn't find. Without them the shows still play, but
stiffly: the angel has no wings and a beheaded head stays on.

A server owner can offer it as the server's resource pack (`resource-pack=` in `server.properties`), so every player
is asked to take it when they join. They still need the two mods themselves.

### What's in it

| File | What it does |
|---|---|
| `assets/minecraft/optifine/cem/player.properties` | Which clip a mannequin plays, by its name. Slim skins have their own model in Minecraft, so there is a `player_slim.properties` with the same rules |
| `cem/player2.jem` to `player23.jem` | The stand-in's clips: each execution style dying and surviving, each death in the night, a revived player, and the watchers in the other seats. They change no shape: each only moves, or hides, the parts of the normal player model |
| `cem/player24.jem` to `player35.jem` | The executioner's clips: the axe, the rope, the torch, the kick, the pump and the hammer, each when the condemned dies and when they are spared |
| `cem/player36.jem` | The reaper's stroke |
| `cem/player37.jem`, `textures/entity/clocktower/angel_wings.png`, `angel_wings_e.png` | The angel: its halo and wings hung on the player model, and how they beat |
| `cem/player38.jem`, `player39.jem` | A soul, leaving its body and coming back to it |
| `cem/player40.jem` | The shadow on the clock tower |
| `cem/player41.jem` to `player224.jem` | The reveal's emotes: one for each type of character, then one for each character, each ending in its side's flourish, how it takes the result, and its bow |
| `cem/player_slim2.jem` to `player_slim224.jem` | The same clips again, for slim skins |
| `cem/player_cape.properties`, `player_cape2.jem` to `player_cape202.jem` | The capes of the stand-ins whose clips move the body: each moves the cape's model as its clip moves the body. Players and other mannequins keep the normal cape |
| `optifine/random/entity/parrot/parrot_grey.properties`, `parrot_grey2.png` | The crows: grey parrots named `Crow` are painted black |
| `assets/clocktower/...` (added when zipping) | From the mod: the figures' skins (`textures/entity/figure`), the scythe, the clock's drawn hands and hub, and the reveal's tokens (their font, `font/token.json`, and its pictures) |

The clips use the same times as the server's `Shows.java`; the mod's tests fail if the server gives a figure a name
the pack has no clip for.

## How it was checked

- `gradlew runWorldCheckPack` plays a short game in a real single-player world with the pack on, and films every
  show: each execution style dying (with a moment of the condemned's fear before it) and surviving (with the totem
  popping out of them, and their joy after), each death in the night (the clock tower from further off, higher up),
  two deaths in one night, a revival, and the player's own execution and revival through their own eyes. It checks that Minecraft accepts every command, that
  nothing of a show is left behind, and that the player is a spectator during their show and back in their game mode
  and their seat after it. It needs the two mods' jars in `run/worldcheck-pack/mods`; screenshots go to
  `run/worldcheck-pack/screenshots`. The pack was seen working with Entity Model Features 3.3.12 and Entity Texture
  Features 7.2.7, the glow by night too.
- `gradlew runWorldCheck` does the same without the pack (the figures stand stiff in their skins, as they do for a
  player without it): it is the check that the server's half works by itself.
- `gradlew runWorldCheckPlayers` does the same with six fake players from the
  [Carpet mod](https://modrinth.com/mod/carpet) in the other seats. They have bodies like real players, so the check
  also sees them seated, made spectators for their own shows, left alone while someone else's show plays, and given
  their game mode and seat back. It needs Carpet's jar in `run/worldcheck-players/mods`.

What these can't tell: how the sounds come across, and how the shows feel with real people watching.
