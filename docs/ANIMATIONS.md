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
| A player's soul or ghost | The same again, afloat. The mod draws it **see-through** and pale blue on each player's computer (players without the mod see it solid) |
| The executioner | A mannequin in the executioner's skin: a black hood with burning eyes, bare arms, leather bracers and boots. It holds an ordinary item: an axe, a lead, a torch, a bucket, a mace |
| The reaper | A mannequin in the reaper's skin: a skull in a ragged hood and robe with soul-blue trim. Its scythe is an item of the mod's own |
| The angel | A mannequin in the angel's skin: golden hair and a white robe with gold hems. The pack hangs a halo and two feathered wings on it |
| The crows | Grey parrots that do nothing by themselves: the show flies them, and they beat their wings as birds in the air do. The pack paints them black |

The skins and the scythe are in the mod, so every player who has the mod sees them, with or without the pack.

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
| **Axe** | A block rises from the floor and they kneel at it, their neck across it; the executioner raises an axe with the first toll and holds it up | The axe falls: **their head comes off**, drops beyond the block and rolls away; the body sinks forward in a pool of blood | The axe is stopped half way with a clang, trembling; they flinch, and get up again |
| **Guillotine** | A dark-oak guillotine rises from the floor with them on its plank, face down, their head through the lunette; the executioner reaches up for the rope and pulls | The blade falls: **their head drops out of the lunette and rolls away**; the headless body sinks away with the guillotine | The blade jams half way |
| **Pyre** | Logs and a stake rise around them; the executioner raises a torch, and lowers it to the logs | They burn, until only charred bones stand at the stake, still burning; the bones crumble to a heap of ash | The fire won't take: steam, and it goes out |
| **Anvil** | An anvil appears high above and creeps down with each toll, then falls | They are flattened. The anvil lifts again to show what is left: a pancake with their face on it, in a wide pool of blood | It stops just above their head while they duck, and floats away |
| **Judgement** | A column of light comes down around them and lifts them off the ground; thunder | Their bones show through the flash, twice; then only charred bones hang there, fall, and crumble to ash | The light sets them down again, unharmed |
| **Hanging** | A gallows rises from the floor with them standing on a stool, hands tied behind their back, the noose round their neck; the executioner kicks the stool away | They drop until the rope is taut, kick, less and less, and hang still, their head to one side | The rope snaps: they land on their feet and shake their head clear |
| **Drowning** | Glass walls rise around them; the executioner pumps, and water climbs with each toll: to their knees, their chest, over their head | They float up, thrash for air in a cloud of bubbles, and go limp, arms drifting | The glass bursts and the water runs away over the floor; they stand there coughing |
| **Crucifixion** | A cross rises behind them and lifts them, arms spread along its bar; the executioner drives a nail with each toll (a hand, the other hand, the feet), standing at each in turn | The hammer comes down on their legs: their head drops, and they hang there, bleeding | The last blow is stopped half way; they are let down |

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
| **Reaper** | A hooded reaper rises out of the ground behind the seat, its scythe upright before it like a staff; it swings the scythe up over its head and down through them. They die in their seat, and their soul (their own body again, see-through) rises out of it |
| **Crows** | Three crows circle down over the seat, beating their wings, dive, and peck: once, twice, and the third time they die |
| **Rising ghost** | They slump out of their seat, dead, and their ghost rises from it in a column of light and fades away |
| **Candle snuffed** | A tall candle burns in front of the seat, gutters and goes out; as it does, they slump out of their seat, dead, and its smoke drifts up |

When it plays is a setting, *Shown* in the settings gear:

- **At dawn** (the default): it plays when the day begins. If everyone was sent home, it waits until the Storyteller
  calls everyone to the town square, so they see it.
- **By button**: it plays only when the Storyteller presses *Show night deaths* (under the circle by day). The
  drawer also has *Show night deaths again*.

Only deaths in the night count: a player killed by day, or executed, isn't shown again at the next dawn.

```json
"nightDeaths": { "automatic": true, "style": "random" }
```

`style` is `random`, `reaper`, `crows`, `ghost` or `candle`. The reaper is a body model named `ct.reaper`; the crows
are parrots named `Crow`; a soul is named `ct.soul`. Everything is tagged `clocktower` and `ct_night`, and removed when
the show ends (without a death scene: no figure falls over and puffs into smoke).

## Revivals

When the Storyteller revives a player, they come back to life **at their seat**, in about five seconds:

1. A column of golden light comes down on the seat.
2. An **angel** comes down beside it, beating its wings: a figure in white with golden hair, a halo, and two great
   feathered wings that fold as they beat.
3. The player's soul (their own body, see-through) floats down the light into the seat.
4. A burst of light: they sit in their seat again, alive. The angel spreads its wings wide, raises both arms over
   them, and rises away.

The player watches as a spectator, like the other shows, and is back in their seat when it ends. The angel is a body
model named `ct.angel`. The show plays when `"execution": {"animation": true}` (the *Animation* switch in the settings
gear); with it off, a revived player is simply alive again.

## The end of the game

When the Storyteller says who won (*End the game…*, or *Confirm win*):

- everyone becomes a spectator, with a stand-in in each chair, until the game is closed;
- the clock goes, and **"Good wins"** or **"Evil wins"** grows over the middle of the circle and across everyone's
  screen: for good with fireworks and a burst of light, for evil with soul fire, smoke and thunder;
- then the Storyteller **reveals the players one at a time** by clicking them in the grimoire (or all the rest with
  *Reveal everyone*, one after another round the circle). Each reveal sends a beam of the player's side's colour
  (light blue for good, red for evil) down onto their chair; their stand-in glows in that colour, sparks fly (flames
  and smoke for evil, and a dragon's growl for the Demon), and the character's name rises over the chair, where it
  stays. Their token shows the character in everyone's grimoire too;
- *Close the game* clears it all away and gives everyone their game mode back.

## The Clocktower Animations resource pack

The pack is the acting half of every show. It needs two client mods, [Entity Model Features](https://modrinth.com/mod/entity-model-features)
and [Entity Texture Features](https://modrinth.com/mod/entitytexturefeatures), which let a resource pack give an
entity its own model, a texture that glows, and an animation.

**What it does**

- **Every figure's acting.** The server gives each figure a name that says which part it plays (`Executioner.axe.dies`,
  `Executioner.rope`, `ct.reaper`, `ct.angel`, `ct.soul` ...). The pack has a **clip** for each name: an animation of
  the player model that runs from the moment the figure appears, timed to the tolls of the bell. The executioner leans
  into its stroke from the hips; the reaper winds up and reaps; a soul floats with its arms adrift.
- **The stand-in's acting.** The stand-in of an execution has a clip too (`ct.body.axe.dies` ...): it kneels, lies on
  the plank with its arms at its sides, kicks on the rope, thrashes under water, spreads its arms on the cross, and
  **stops drawing its head** at the very tick the server puts the severed head in the world.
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
| The mod only | The same events with the same figures in their skins, standing stiff: no wings or halo, grey crows, and bodies that keep their heads |
| Neither the mod nor the pack | As above, but the executioner, reaper and angel have no skin to wear, and souls are solid |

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
| `cem/player2.jem` to `player11.jem` | The stand-in's clips. They change no shape: each only moves, or hides, the parts of the normal player model |
| `cem/player12.jem` to `player19.jem` | The executioner's clips (axe, stopped axe, rope, torch, kick, pump, hammer, stopped hammer) |
| `cem/player20.jem` | The reaper's stroke |
| `cem/player21.jem`, `textures/entity/clocktower/angel_wings.png`, `angel_wings_e.png` | The angel: its halo and wings hung on the player model, and how they beat |
| `cem/player22.jem` | A soul, afloat |
| `cem/player_slim2.jem` to `player_slim22.jem` | The same clips again, for slim skins |
| `optifine/random/entity/parrot/parrot_grey.properties`, `parrot_grey2.png` | The crows: grey parrots named `Crow` are painted black |
| `assets/clocktower/...` (added when zipping) | From the mod: the figures' skins (`textures/entity/figure`), the scythe, and the clock's drawn hands and hub |

The clips use the same times as the server's `Shows.java`; the mod's tests fail if the server gives a figure a name
the pack has no clip for.

## How it was checked

- `gradlew runWorldCheckPack` plays a short game in a real single-player world with the pack on, and films every
  show: each execution style dying and surviving, each death in the night, two deaths in one night, a revival, and
  the player's own execution and revival through their own eyes. It checks that Minecraft accepts every command, that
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
