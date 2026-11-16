# Executions, deaths in the night, revivals, and the optional resource pack

## The player's stand-in

Every show is about one player, and that player's **stand-in** takes their place in it: a Minecraft *mannequin* with
their skin. It is the stand-in that is struck down, beheaded, burnt or flattened, so everyone sees it happen to *them*.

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
- No extra mods are needed: mannequins, player heads and everything else are plain Minecraft.

## The execution styles

Every execution brings the stand-in to the middle of the circle (their name over its head), tolls the bell three times,
then shows what happens to them, clears everything away and sits the player back on their cushion. It takes about
eight seconds. The voting clock, which lies at the centre, is out of sight until it's over.

| Style | What happens | If they die | If they survive |
|---|---|---|---|
| **Axe** | An iron cage drops over them, and lifts again for the blow; the executioner raises an axe with the tolls and strikes | They are struck down, fall on their face, and a pool of blood spreads | The axe is stopped half way with a clang; they flinch, and stand |
| **Guillotine** | A dark-oak guillotine rises from the floor; they are laid face down on its plank, their head through the lunette; the executioner pulls the rope and the blade falls | **Their head drops out of the lunette and rolls away across the floor**, leaving blood behind; the body sinks away with the guillotine | The blade jams half way |
| **Pyre** | Logs and a stake rise around them; the executioner lights the logs with a torch | They burn, until only charred bones stand at the stake, still burning; the bones crumble to a heap of ash | The fire won't take: steam, and it goes out |
| **Anvil** | An anvil appears high above and creeps down with each toll, then falls | They are flattened. The anvil lifts again to show what is left: a pancake with their face on it, in a wide pool of blood | It stops just above their head while they duck, and floats away |
| **Judgement** | A column of light comes down around them and lifts them off the ground; thunder | Their bones show through the flash, twice; then only charred bones hang there, fall, and crumble to ash | The light sets them down again, unharmed |

The style is a setting: one style, or *Random* (a different one each time). The Storyteller changes it with the
**settings gear** in the bottom-left corner of the grimoire. It's saved in `settings.json`:

```json
"execution": { "animation": true, "style": "random" }
```

`style` is `random`, `axe`, `guillotine`, `pyre`, `anvil` or `judgement`. `"animation": false` turns the executions'
and revivals' shows off.

The executioner (in the axe, guillotine and pyre styles) is a normal armor stand named `Executioner`, with a skull and
an axe, rope or torch, that the server poses step by step. The severed head is the player's own head as an item; the
charred bones are a small wither skeleton that does nothing and drops nothing. Everything is tagged `clocktower` and
`ct_exec`.

## Deaths in the night

At dawn, whoever died in the night is shown dying **in their own seat**, one after another (about five seconds each).
Their stand-in sits on their cushion; the player watches from a few steps inside the circle.

| Style | What happens |
|---|---|
| **Reaper** | A hooded reaper rises out of the ground behind the seat, raises a scythe and swings it through them. They die in their seat, and their soul (their own head on a pale, empty suit of clothes) rises out of the body |
| **Crows** | Three crows circle down over the seat, dive, and peck: once, twice, and the third time they die |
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

`style` is `random`, `reaper`, `crows`, `ghost` or `candle`. The reaper is an armor stand named `Reaper` (a wither skull,
black leather armour and a netherite hoe for a scythe); the crows are small armor stands named `Crow`. Everything is
tagged `clocktower` and `ct_night`, and removed when the show ends.

## Revivals

When the Storyteller revives a player, they come back to life **at their seat**, in about five seconds:

1. A column of golden light comes down on the seat.
2. An **angel** descends beside it, beating its wings: a figure in white with a halo, and two great feathers for wings.
3. The player's soul (their own head on a pale suit of clothes) floats down the light into the seat.
4. A burst of light: they sit in their seat again, alive. The angel raises its arms over them, and rises away.

The player watches as a spectator, like the other shows, and is back in their seat when it ends. The angel is an armor
stand named `Angel`. The show plays when `"execution": {"animation": true}` (the *Animation* switch in the settings
gear); with it off, a revived player is simply alive again.

## The Clocktower Animations resource pack

With the pack and two client mods, the mod's figures get their own models: the executioner becomes a hooded figure in a
dark robe with glowing red trim; the reaper a tall hooded figure in a ragged robe and cape with glowing soul-blue trim;
the crows black birds with red eyes that flap their wings; the angel a calm figure with golden hair in a white robe
with glowing gold trim and a halo. They do the same moves either way, because the pack only changes how those armor
stands are drawn. The players' stand-ins, their heads and their souls always look like the players, pack or not.

| A player has | The executioner | The reaper | The crows | The angel |
|---|---|---|---|---|
| Nothing extra | An armor stand with a skull | An armor stand in black with a skull and a scythe | Small wooden armor stands | An armor stand in white with a gold halo and feather wings |
| The pack + [Entity Texture Features](https://modrinth.com/mod/entitytexturefeatures) | A charred armor stand with glowing embers | A bone-white armor stand with soul sparks | Small black armor stands | A pale marble armor stand with gold sparks |
| The pack + Entity Texture Features + [Entity Model Features](https://modrinth.com/mod/entity-model-features) | The hooded executioner | The hooded reaper | Crows | The robed angel |

It's each player's own choice; players with and without it play together. Other armor stands are never changed. The
crows only look like crows with the pack.

The pack also has the voting clock's drawn hands and hub, for players without the client mod (see
[CIRCLE.md](CIRCLE.md)).

### Installing it

1. Install Entity Model Features and Entity Texture Features for Minecraft 26.3 (Fabric) on your client.
2. Get `clocktower-animations-<version>.zip` from `build/libs` (made by `gradlew build`).
3. Put it in your `resourcepacks` folder and switch it on in *Options → Resource Packs*.

A server owner can also offer it as the server's resource pack (`resource-pack=` in `server.properties`).

### What's in it

| File | What it does |
|---|---|
| `assets/minecraft/optifine/cem/armor_stand.properties` | Uses model 2 for armor stands named `Executioner` |
| `assets/minecraft/optifine/cem/armor_stand2.jem` | The hooded model on the armor stand's own parts, with a slow sway |
| `assets/minecraft/textures/entity/clocktower/executioner.png`, `executioner_e.png` | Its cloth, and the parts that glow |
| `assets/minecraft/optifine/random/entity/armorstand/armorstand.properties`, `armorstand2.png`, `armorstand2_e.png` | The charred armor stand used without Entity Model Features |
| `cem/armor_stand3.jem`, `textures/entity/clocktower/reaper.png`, `reaper_e.png` | The reaper (model 3, armor stands named `Reaper`) |
| `cem/armor_stand4.jem`, `textures/entity/clocktower/angel.png`, `angel_e.png` | The angel (model 4, armor stands named `Angel`) |
| `cem/armor_stand_small.properties`, `armor_stand_small2.jem`, `crow.png`, `crow_e.png` | The crow. Crows are *small* armor stands, which Minecraft draws with their own model, `armor_stand_small` |
| `random/entity/armorstand/armorstand3.png`, `armorstand4.png`, `armorstand5.png` (and `_e`) | The reaper, crows and angel with Entity Texture Features alone |
| `assets/clocktower/...` (added when zipping) | The clock's drawn hands and hub |

## How it was checked

- `gradlew runWorldCheck` plays a short game in a real single-player world and films every show: each execution style
  dying and surviving, each death in the night, two deaths in one night, a revival, and the player's own execution
  and revival through their own eyes. It checks that Minecraft accepts every command, that nothing of a show is left
  behind, and that the player is a spectator during their show and back in their game mode and their seat after it.
  Screenshots go to `run/worldcheck/screenshots`.
- `gradlew runWorldCheckPlayers` does the same with six fake players from the
  [Carpet mod](https://modrinth.com/mod/carpet) in the other seats. They have bodies like real players, so the check
  also sees them seated, made spectators for their own shows, left alone while someone else's show plays, and given
  their game mode and seat back. It needs Carpet's jar in `run/worldcheck-players/mods`.
- `gradlew runWorldCheckPack` does the same with the pack on; it needs the two mods' jars in
  `run/worldcheck-pack/mods`. The pack was seen working with Entity Model Features 3.3.12 and Entity Texture Features
  7.2.7, and with Entity Texture Features alone. The glow has only been seen in daylight.

What these can't tell: how the sounds come across, and how the shows feel with real people watching.
